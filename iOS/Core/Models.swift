import Foundation

struct Track: Identifiable, Codable, Hashable, Sendable {
    var id: String
    var title: String
    var artist: String
    var album = ""
    var genre = ""
    var duration: Double = 0
    var source = "local"
    var file = ""
    var remoteID = ""
    var coverID = ""
}

struct Server: Codable, Hashable, Sendable {
    var url = ""
    var username = ""
    var kind = "subsonic"
}

struct AudioItem: Sendable {
    let id: String
    let url: URL
    let analysis: Analysis
    let firstVocal: Double?
    let lastVocal: Double?
    let voice: VoiceItem?
}

struct ResolvedCover: Hashable {
    let track: String
    let url: URL?
}

struct VoiceItem: Sendable {
    let text: String
    let file: URL?
    let voiceID: String
    let rate: Double
    var persona = "Cercana"

    var delivery: (pace: Float, pitch: Float) {
        switch persona {
        case "Nocturna": return (0.94, 0.96)
        case "Con humor": return (1.04, 1.05)
        case "Musical": return (0.98, 1)
        default: return (1, 1)
        }
    }
}

struct Analysis: Codable, Equatable, Sendable {
    var bpm: Double = 0
    var gainDB: Double = 0
    var offset: Double = 0
    var confidence: Double = 0
    var duration: Double = 0
    var tailOffset: Double? = nil
    var audibleEnd: Double? = nil
    var firstVocal: Double? = nil
    var lastVocal: Double? = nil
    // Resumen de energía en el tiempo. Los análisis anteriores se leen sin esta clave.
    var envelope: Data? = nil

    static func summarize(_ powers: [Double], bins: Int = 112) -> Data? {
        let count = min(powers.count, min(256,bins))
        guard count > 0 else { return nil }
        var result = Data(capacity:count)
        for i in 0..<count {
            let range = (i*powers.count/count)..<((i+1)*powers.count/count)
            let energy = powers[range].reduce(0.0) { $0 + ($1.isFinite ? min(1,max(0,$1)) : 0) } / Double(range.count)
            result.append(UInt8((255 * sqrt(sqrt(energy))).rounded()))
        }
        return result
    }
}

struct Settings: Codable, Equatable, Sendable {
    var normalize = true
    var mix = true
    var wideMix = true
    var mixSeconds = 8.0
    var speed = 1.0
    var djDB = 6.0
    var overlap = true
    var eq: [Double] = [0,0,0,0,0]
    var dj = true
    var interval = 0 // 0 adapta los bloques al estilo, -1 sortea la frecuencia.
    var soul = ""
    var writer = "local"
    var endpoint = "https://api.openai.com/v1"
    var model = "gpt-4.1-mini"
    var voice = "apple"
    var appleID = ""
    var openVoice = "marin"
    var scriptVariety: String?
    var chatModel: String?
    var geminiVoice: String?
    var grokVoice: String?
    var elevenID = ""
    var magID = ""
    var studioURL = ""
    var studioID = "default"
    var studioModel = "voxcpm2"
    var elevenModel: String?
    var elevenDelivery: String?
    var expression: String?
    var dialect: String?
    var persona = "Cercana"
    var length = "Variable"
    var grouping = true
    var rate = 1.0
    var preload = 3
    var keepCache = true
    var onlineLyrics = false
    var skin = "Ondia"
    var platterSpeed: String? // Las bibliotecas anteriores reproducen a 33⅓ rpm.
    var appearance = "Sistema"
    var shuffle = false
    var loop = 0
}

struct Shelf: Identifiable, Codable, Equatable, Sendable {
    var id = UUID().uuidString
    var name: String
    var ids: [String]
}

struct Trip: Identifiable, Codable, Equatable, Sendable {
    var id: String
    var name: String
    var ids: [String]
    var cues: [Int: String]
    var duration: Double
}

struct Library: Codable, Sendable {
    // El permiso solo se concede en este dispositivo y no pertenece a la copia portable.
    var cloudAllowed: Bool? = nil
    var waiting: SavedQueue? = nil
    // Opcionales para abrir sin migración las bibliotecas de versiones anteriores.
    var tags: [String:[String]]?
    var listens: [Listen]?
    var stations: [WebStation]?
    var tracks: [Track] = []
    var favorites: Set<String> = []
    var shelves: [Shelf] = []
    var trips: [Trip] = []
    var server = Server()
    var settings = Settings()
    var measures: [String: Analysis] = [:]
    var queue: [String] = []
    var index = 0
    var second = 0.0
    var tripID: String?
    var pending: [Track] = []

    mutating func add(_ songs: [Track]) {
        var positions = Dictionary(tracks.enumerated().map { ($1.id, $0) }, uniquingKeysWith: { first,_ in first })
        for song in songs {
            if let i = positions[song.id] { tracks[i] = song }
            else { positions[song.id] = tracks.count; tracks.append(song) }
        }
        guard !pending.isEmpty else { return }
        var aliases: [String: String] = [:]
        let matches = Dictionary(grouping: tracks, by: \.matchingKey)
        pending.removeAll { old in
            guard var options = matches[old.matchingKey] else { return false }
            if let exact = options.first(where:{ $0.id == old.id }) {
                aliases[old.id] = exact.id
                return true
            }
            if old.source == "local" {
                options = options.filter { t in
                    t.source == "local" && (old.duration == 0 || t.duration == 0 || abs(old.duration - t.duration) <= 2)
                }
                if options.count > 1, !old.album.isEmpty {
                    options = options.filter { $0.album.localizedCaseInsensitiveCompare(old.album) == .orderedSame }
                }
            }
            guard options.count == 1, let t = options.first else { return false }
            aliases[old.id] = t.id
            return true
        }
        for (old,new) in aliases where old != new {
            if let values = tags?.removeValue(forKey:old) {
                let current = tags?[new] ?? []
                tags?[new] = CustomTags.parse((current + values).joined(separator:","))
            }
        }
        if !aliases.isEmpty, var history = listens {
            for i in history.indices { history[i].track = aliases[history[i].track] ?? history[i].track }
            listens = history
        }
        favorites = Set(favorites.map { aliases[$0] ?? $0 })
        for i in shelves.indices { shelves[i].ids = shelves[i].ids.map { aliases[$0] ?? $0 } }
        queue = queue.map { aliases[$0] ?? $0 }
        if var saved = waiting {
            saved.ids = saved.ids.map { aliases[$0] ?? $0 }
            waiting = saved
            reconcileQueue()
        }
    }
}

extension Track {
    var matchingKey: String {
        if source == "demo" { return "demo|" + id }
        if !remoteID.isEmpty { return source + "|" + remoteID }
        return [artist,title].joined(separator: "|").folding(options: [.diacriticInsensitive,.caseInsensitive], locale: Locale(identifier: "es_ES"))
    }
    static let demos = [
        Track(id: "d1", title: "La luz del patio", artist: "Sira Nilo", album: "Domingo de miel", genre: "Neo soul", duration: 60, source: "demo", file: "1"),
        Track(id: "d2", title: "Kilómetro azul", artist: "Doble Prisma", album: "Noche orbital", genre: "Electropop", duration: 55.556, source: "demo", file: "2"),
        Track(id: "d3", title: "Sal en el aire", artist: "Cala Ámbar", album: "Islas de papel", genre: "Electropop", duration: 57.049, source: "demo", file: "3")
    ]
}

struct Notice: LocalizedError, Identifiable {
    var id = UUID()
    var text: String
    init(_ text: String) { self.text = text }
    var errorDescription: String? { text }
}

extension Double {
    var clock: String {
        guard isFinite && self >= 0 && self < 1e9 else { return "0:00" }
        let s = Int(self)
        if s >= 3600 { return String(format: "%d:%02d:%02d", s/3600, s/60%60, s%60) }
        return String(format: "%d:%02d", s/60, s%60)
    }
}

struct SavedQueue: Codable, Sendable {
    var ids: [String]
    var index: Int
    var second: Double
}

extension Library {
    // Conservamos el orden completo mientras se vuelven a importar los archivos de otra plataforma.
    mutating func reconcileQueue() {
        let saved = waiting ?? SavedQueue(ids:queue,index:index,second:second)
        let ids = Set(tracks.map(\.id))
        let ready = saved.ids.filter { ids.contains($0) }
        let currentID = saved.ids.indices.contains(saved.index) ? saved.ids[saved.index] : nil
        queue = ready
        if let currentID, ids.contains(currentID) {
            index = saved.ids.prefix(saved.index).filter { ids.contains($0) }.count
            second = saved.second
        } else { index = 0; second = 0 }
        waiting = ready.count == saved.ids.count ? nil : saved
    }

    var exportSnapshot: Library {
        var result = self
        if let waiting { result.queue = waiting.ids; result.index = waiting.index; result.second = waiting.second }
        return result
    }
}

struct RemoteAccess: Codable {
    let url: String
    let token: String
    static func secondary(_ keys: [String:String]) -> RemoteAccess? {
        guard let raw = keys["portableRemote"] else { return nil }
        return try? JSONDecoder().decode(RemoteAccess.self,from:Data(raw.utf8))
    }
}

// Se conserva la ficha de cada escucha aunque el origen se desconecte después.
struct Listen: Codable, Equatable, Identifiable, Sendable {
    var id = UUID()
    var date = Date()
    var track: String
    var title: String
    var artist: String
    var genre: String
    var seconds: Double
}

struct ListeningSummary {
    struct Rank: Identifiable {
        let id: String
        let name: String
        let count: Int
        let seconds: Double
    }
    let songs: [Rank]
    let artists: [Rank]
    let genres: [Rank]
    let seconds: Double
    let history: [Listen]

    init(_ events: [Listen]) {
        let valid = events.filter { $0.seconds.isFinite && $0.seconds > 0 }
        history = valid.sorted { $0.date > $1.date }
        seconds = valid.reduce(0) { $0 + $1.seconds }
        func ranks(_ key: KeyPath<Listen,String>, _ title: (Listen) -> String) -> [Rank] {
            let grouped = Dictionary(grouping:valid) { $0[keyPath:key] }
            return grouped.compactMap { id, rows -> Rank? in
                guard let first = rows.first else { return nil }
                let label = title(first)
                return Rank(id:id,name:label.isEmpty ? "Sin clasificar" : label,
                            count:rows.count,seconds:rows.reduce(0) { $0 + $1.seconds })
            }.sorted {
                if $0.count != $1.count { return $0.count > $1.count }
                if $0.seconds != $1.seconds { return $0.seconds > $1.seconds }
                return $0.name < $1.name
            }
        }
        songs = ranks(\.track) { $0.title }
        artists = ranks(\.artist) { $0.artist }
        genres = ranks(\.genre) { $0.genre }
    }
}

struct ListeningClock {
    private var last: (position: Double, time: TimeInterval)?
    private(set) var run: Listen?
    mutating func reset() { last = nil; run = nil }
    mutating func anchor(_ position: Double, now: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        last = (position,now)
    }
    mutating func sample(_ track: Track, position: Double, now: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        defer { anchor(position,now:now) }
        guard let last, now > last.time else { return }
        let advance = position - last.position
        let elapsed = now - last.time
        // Los saltos de reproducción no son segundos de escucha.
        guard advance > 0, advance <= elapsed * 1.7 + 0.4 else { return }
        if run?.track != track.id {
            run = Listen(track:track.id,title:track.title,artist:track.artist,genre:track.genre,seconds:0)
        }
        run?.seconds += min(elapsed,advance / 0.7)
    }
}

struct WebStation: Identifiable, Codable, Hashable, Sendable {
    var name: String
    let address: String
    var favorite = false
    var id: String { address }
    var url: URL? {
        guard let url = URL(string:address), url.scheme?.lowercased() == "https",
              let host = url.host, !host.isEmpty, url.user == nil, url.password == nil else { return nil }
        return url
    }
    var item: Track { Track(id:"radio",title:name,artist:"En directo",source:"radio") }
}

enum CustomTags {
    static func parse(_ text: String) -> [String] {
        var seen = Set<String>()
        return text.components(separatedBy:CharacterSet(charactersIn:",;\n")).compactMap { raw in
            let name = String(raw.trimmingCharacters(in:.whitespacesAndNewlines).prefix(80))
            guard !name.isEmpty, seen.insert(name.lowercased()).inserted else { return nil }
            return name
        }
    }
}
