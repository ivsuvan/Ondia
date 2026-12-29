// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// Contrato independiente de la biblioteca y las credenciales de cada plataforma.
enum HistoryExchange {
    static let maxBytes = 32 * 1024 * 1024
    static let maxFiles = 32
    private static let maxFolder = 128 * 1024 * 1024
    private static let maxVisits = 150_000
    private static let maxDate = 253_402_300_799_999
    private static let maxDuration = 31_557_600_000
    private static let invalid = Notice("Hay datos de escucha incompatibles. No se ha sustituido ningún archivo.")
    private static let tooLarge = Notice("El historial supera los límites de sincronización. No se ha sustituido ningún archivo.")

    private static func validID(_ value: String) -> Bool {
        (1...256).contains(value.utf8.count) && value.utf8.allSatisfy {
            switch $0 {
            case 45, 48...57, 65...90, 95, 97...122: return true
            default: return false
            }
        }
    }

    private static func uuid(_ value: String) throws -> UUID {
        guard value.utf8.count == 36, let id = UUID(uuidString:value),
              id.uuidString.lowercased() == value.lowercased() else { throw invalid }
        return id
    }

    // Los metadatos de un archivo sin etiquetar pueden ser su ruta o URL.
    // No exponer ese dato ni alterar la ficha guardada en la biblioteca local.
    private static func label(_ value: String) -> String {
        guard value.contains("/") || value.contains("\\") || value.contains(":") || value.contains("=") else { return value }
        let pattern = #"(?i)://|(?:^|\s)(?:/|~/|[a-z]:\\)|/(?:users|home|private|volumes|storage|sdcard)/|\b(?:api[_-]?key|token|password|authorization)\s*[:=]"#
        return value.range(of:pattern,options:.regularExpression) == nil ? value : ""
    }

    private struct Visit: Codable, Equatable {
        let visit: String
        let id: String
        let title: String
        let artist: String
        let genre: String
        let at: Int
        let ms: Int

        init(_ row: Listen) throws {
            let time = (row.date.timeIntervalSince1970 * 1000).rounded()
            let duration = (row.seconds * 1000).rounded()
            guard (1...Double(maxDate)).contains(time), row.seconds > 0, duration <= Double(maxDuration) else { throw invalid }
            visit = row.id.uuidString.lowercased()
            id = row.track
            title = label(row.title)
            artist = label(row.artist)
            genre = label(row.genre)
            at = Int(time)
            ms = max(1,Int(duration))
            try validate()
        }

        func validate() throws {
            guard validID(id), (1...maxDate).contains(at), (1...maxDuration).contains(ms),
                  title.utf16.count <= 8192, artist.utf16.count <= 8192, genre.utf16.count <= 8192 else { throw invalid }
        }

        func local() throws -> Listen {
            try validate()
            return Listen(id:try uuid(visit),date:Date(timeIntervalSince1970:Double(at)/1000),
                          track:id,title:title,artist:artist,genre:genre,seconds:Double(ms)/1000)
        }
    }

    // Antes de reservar memoria para las filas, comprobar el tamaño del array.
    private struct Visits: Codable, Equatable {
        let values: [Visit]

        init(_ rows: [Listen]) throws {
            guard rows.count <= maxVisits else { throw tooLarge }
            values = try rows.map(Visit.init)
        }
        init(from decoder: Decoder) throws {
            var list = try decoder.unkeyedContainer()
            guard let count = list.count, count <= maxVisits else { throw tooLarge }
            var result: [Visit] = []
            result.reserveCapacity(count)
            while !list.isAtEnd { result.append(try list.decode(Visit.self)) }
            values = result
        }
        func encode(to encoder: Encoder) throws {
            var list = encoder.unkeyedContainer()
            for item in values { try list.encode(item) }
        }
    }

    private struct Snapshot: Codable {
        let format: String
        let version: Int
        let device: String
        let visits: Visits
    }

    private struct Song: Hashable {
        let title: String
        let artist: String

        init?(_ title: String, _ artist: String) {
            self.title = title.trimmingCharacters(in:.whitespacesAndNewlines).lowercased()
            self.artist = artist.trimmingCharacters(in:.whitespacesAndNewlines).lowercased()
            if self.title.isEmpty || self.artist.isEmpty { return nil }
        }
    }

    // La identidad es la visita. Un dispositivo puede tener otra referencia
    // de pista para la misma canción o un contador de tiempo más reciente.
    private struct Union {
        var rows: [Listen] = []
        private var byID: [UUID:Int] = [:]
        private var localIDs = Set<String>()
        private var unique: [Song:String] = [:]

        init(tracks: [Track]) {
            for track in tracks where validID(track.id) && localIDs.insert(track.id).inserted {
                guard let song = Song(track.title,track.artist) else { continue }
                unique[song] = unique[song] == nil ? track.id : ""
            }
        }

        mutating func add(_ row: Listen) {
            if let i = byID[row.id] {
                if row.seconds > rows[i].seconds { rows[i].seconds = row.seconds }
                return
            }
            var mapped = row
            if !localIDs.contains(row.track), !unique.isEmpty, let song = Song(row.title,row.artist),
               let id = unique[song], !id.isEmpty {
                mapped.track = id
            }
            byID[row.id] = rows.count
            rows.append(mapped)
        }

        mutating func add(_ visits: Visits) throws {
            for visit in visits.values {
                add(try visit.local())
                guard rows.count <= maxVisits else { throw tooLarge }
            }
        }
    }

    static func merge(_ local: [Listen], _ incoming: [Listen], tracks: [Track]) -> [Listen] {
        var union = Union(tracks:tracks)
        for row in local { union.add(row) }
        for row in incoming { union.add(row) }
        return union.rows
    }

    static func encodeVisits(_ rows: [Listen]) throws -> Data {
        try JSONEncoder().encode(Visits(merge(rows,[],tracks:[])))
    }

    static func decodeVisits(_ data: Data) throws -> [Listen] {
        guard data.count <= maxBytes else { throw tooLarge }
        var union = Union(tracks:[])
        try union.add(JSONDecoder().decode(Visits.self,from:data))
        return union.rows
    }

    static func matches(_ name: String) -> Bool {
        let lower = name.lowercased()
        return lower.hasPrefix("ondia-listening-") && lower.hasSuffix(".ondia")
    }

    struct File: Equatable {
        let name: String
        let size: Int
    }
    struct Plan {
        let rows: [Listen]
        let name: String
        let payload: Data?
    }

    /// Solo devuelve algo publicable una vez autenticados y validados TODOS
    /// los archivos, incluidos los de conflicto y el anterior de este equipo.
    static func plan(device: UUID, local: [Listen], tracks: [Track], files: [File],
                     read: (File) throws -> Data) throws -> Plan {
        let key = device.uuidString.lowercased()
        let name = "Ondia-listening-\(key).ondia"
        let candidates = files.filter { matches($0.name) }
        guard candidates.count <= maxFiles else { throw tooLarge }
        var bytes = 0
        var own: File?
        for file in candidates {
            guard (53...maxBytes).contains(file.size) else { throw invalid }
            bytes += file.size
            if file.name.lowercased() == name.lowercased() {
                guard own == nil, file.name == name else { throw invalid }
                own = file
            }
        }
        guard bytes <= maxFolder, own != nil || candidates.count < maxFiles else { throw tooLarge }

        var union = Union(tracks:tracks)
        for row in local { union.add(row) }
        var prior: Visits?
        for file in candidates.sorted(by:{ $0.name < $1.name }) {
            var data = try read(file)
            defer { data.resetBytes(in:data.indices) }
            guard !data.isEmpty, data.count <= maxBytes - 52 else { throw invalid }
            let snapshot: Snapshot
            do { snapshot = try JSONDecoder().decode(Snapshot.self,from:data) }
            catch { throw invalid }
            guard snapshot.format == "ondia-listening", snapshot.version == 1 else { throw invalid }
            let origin = try uuid(snapshot.device)
            if file == own {
                guard origin == device else { throw invalid }
                prior = snapshot.visits
            }
            try union.add(snapshot.visits)
        }
        let visits = try Visits(union.rows)
        if prior == visits { return Plan(rows:union.rows,name:name,payload:nil) }
        let packet = Snapshot(format:"ondia-listening",version:1,device:key,visits:visits)
        let data = try JSONEncoder().encode(packet)
        guard data.count <= maxBytes - 52, bytes - (own?.size ?? 0) + data.count + 52 <= maxFolder else { throw tooLarge }
        return Plan(rows:union.rows,name:name,payload:data)
    }
}
