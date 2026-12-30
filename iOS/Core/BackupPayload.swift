import Foundation

/// Datos de la copia. Nunca deserializar Library completa desde un archivo
/// externo. Las referencias vuelven a enlazarse al importar o sincronizar.
enum BackupPayload {
    private typealias Object = [String: Any]
    private static let invalid = Notice("La copia contiene datos incompatibles con esta versión de Ondia.")
    private static let names = ["server", "studio", "openai", "custom", "gemini", "grok", "eleven", "magnific"]
    private struct Native: Decodable {
        var format = "ondia"
        var version = 1
        var platform = "ios"
        var createdAt = Int(Date().timeIntervalSince1970 * 1000)
        var keys: Keys
        var server: Server
        var settings: Settings
        var tracks: [Track]
        var favorites: Set<String>
        var shelves: [Shelf]
        var queue: [String]
        var index: Int
        var second: Double
    }

    private static let providers = ["openai","gemini","grok","eleven","magnific"]

    private static func milliseconds(_ seconds: Double) -> Int {
        guard seconds.isFinite, seconds > 0 else { return 0 }
        return Int(min((seconds * 1000).rounded(), Double(Int32.max)))
    }

    private static func encoded<T: Encodable>(_ value: T) throws -> Object {
        guard let object = try JSONSerialization.jsonObject(with: JSONEncoder().encode(value)) as? Object
        else { throw invalid }
        return object
    }

    // Java y JavaScript cuentan unidades UTF-16. Respetar los límites de los
    // lectores anteriores sin partir caracteres compuestos o pares sustitutos.
    private static func clipped(_ value: String, _ limit: Int) -> String {
        if value.utf8.count <= limit || value.utf16.count <= limit { return value }
        var result = "", used = 0
        for c in value {
            used += String(c).utf16.count
            if used > limit { break }
            result.append(c)
        }
        return result
    }

    private static func portableSoul(_ value: String, keys: Keys, credentials: Object) -> String {
        let short = clipped(value, 1200)
        let normalized = short.precomposedStringWithCompatibilityMapping
            .replacingOccurrences(of: #"\p{Cf}"#, with:"", options:.regularExpression)
            .replacingOccurrences(of: #"\s+"#, with:" ", options:.regularExpression)
        let pattern = #"(?i)://|www\.|/(users|private|volumes|storage|sdcard|tmp|home|var|data)/|[a-z]:\\|\b(sk[-_]|fp_|mgf_|AIza)[a-z0-9_-]{6,}|\bbearer\s+\S+|\S+@\S+\.\p{L}{2,}|(api[-_ ]?key|token|password|contrase[ñn]a|authorization|secreto?|clave)\s*[:=]|\b[a-z0-9_-]{32,}\b|[\x00-\x08\x0e-\x1f]"#
        if normalized.range(of:pattern,options:.regularExpression) != nil { return "" }
        var secrets = Array(keys.values)
        for (service, field) in [("studio","pin"),("remote","token")] {
            if let secret = (credentials[service] as? Object)?[field] as? String { secrets.append(secret) }
        }
        return secrets.contains { $0.count >= 6 && (normalized.contains($0) || short.contains($0)) } ? "" : short
    }

    private static func portableToken(_ token: String, for name: String) -> Bool {
        guard (1...2048).contains(token.utf8.count), token.utf8.allSatisfy({ (33...126).contains($0) }) else { return false }
        if name != "eleven" { return true }
        return (12...1024).contains(token.utf8.count) && !token.hasPrefix("sk-proj-")
            && !token.hasPrefix("sk-svcacct-") && !token.contains("://") && !token.contains("\"") && !token.contains("'")
    }

    private static func options(_ s: Settings, keys: Keys, credentials: Object) -> Object {
        let writer = ["openai","gemini","grok"].contains(s.writer) ? s.writer : "local"
        let mode = s.interval == 0 ? "auto" : (s.interval > 0 ? "fixed" : "random")
        let voice = ["openai":s.openVoice, "eleven":s.elevenID, "magnific":s.magID,
                     "studio":s.studioID, "grok":s.grokVoice ?? "eve", "gemini":s.geminiVoice ?? "Kore"][s.voice] ?? ""
        let skin = ["Surco":"surco","Pulso":"pulso","Prisma":"prisma","Cinta":"cinta","Cyberpunk":"cyber",
                    "Brisa":"brisa","8 bits":"pixel","Linde":"linde","iPod Classic":"ipod","Winamp":"winamp"][s.skin] ?? "classic"
        return [
            "levelMusic":s.normalize, "beatMix":s.mix, "wideMix":s.wideMix, "mixSeconds":Int(s.mixSeconds.rounded()),
            "speed":s.speed, "eq":s.eq, "enabled":s.dj, "djMuted":false, "djGain":Int(s.djDB.rounded()),
            "talkIntro":s.overlap, "mode":mode, "interval":s.interval > 0 ? s.interval : 3, "soul":portableSoul(s.soul,keys:keys,credentials:credentials),
            "scriptVariety":s.scriptVariety ?? "auto",
            "writerProvider":writer, "writer":writer != "local", "engine":["apple","google"].contains(s.voice) ? "system" : s.voice,
            "voice":clipped(voice,400), "elevenVoice":clipped(s.elevenID,400), "magVoice":clipped(s.magID,400),
            "studioServerVoice":clipped(s.studioID,400), "studioModel":clipped(s.studioModel,400), "studioMode":"server",
            "elevenModel":ElevenDirection.model(s),
            "expression":s.expression ?? "natural", "dialect":s.dialect ?? "es-ES",
            "style":["Con humor":"fun","Nocturna":"night","Musical":"music"][s.persona] ?? "close",
            "length":["Larga":"long","Breve":"short"][s.length] ?? "auto",
            "blockMode":s.grouping ? "style" : "mix", "rate":s.rate,
            "keepStreams":s.keepCache, "streamCache":s.preload, "skinId":skin,
            "platterSpeed":s.platterSpeed == "45" ? "45" : "33",
            "theme":["Claro":"light","Oscuro":"dark"][s.appearance] ?? "system"
        ]
    }

    static func encode(_ db: Library, keys: Keys) throws -> Data {
        guard db.settings.mixSeconds.isFinite, db.settings.djDB.isFinite,
              (0...30).contains(db.settings.mixSeconds), (-24...24).contains(db.settings.djDB) else { throw invalid }
        let tokens = keys.filter { providers.contains($0.key) && !$0.value.isEmpty }
        var credentials: Object = tokens.filter { portableToken($0.value,for:$0.key) }
        // El endpoint personalizado solo se entiende en iOS. Nunca reutilizar
        // su clave para OpenAI ni publicar su URL como servidor de música.
        var ios: Object = ["settings":try encoded(db.settings)]
        ios["custom"] = keys["custom"]
        let other = tokens.filter { credentials[$0.key] == nil }
        if !other.isEmpty { ios["unassignedKeys"] = other }
        let server = db.server
        if let password = keys["server"], !password.isEmpty, !server.url.isEmpty {
            if server.kind == "ondia" {
                credentials["remote"] = ["url":server.url, "token":password, "ai":false] as Object
            } else {
                let full = server.url.contains("://") ? server.url : "https://" + server.url
                guard var parts = URLComponents(string: full) else { throw invalid }
                let port = parts.port.map(String.init) ?? ""
                parts.port = nil
                guard let url = parts.string else { throw invalid }
                credentials["subsonic"] = ["url":url, "port":port, "user":server.username,
                    "account":server.username, "mode":server.kind == "subsonic" ? "token" : server.kind,
                    "secret":password]
            }
        } else {
            ios["server"] = try encoded(server)
        }
        // Segunda fuente en tránsito. La dirección y el token viajan juntos.
        if credentials["remote"] == nil, let packed = keys["portableRemote"] {
            credentials["remote"] = try remotePair(JSONSerialization.jsonObject(with: Data(packed.utf8)))
        }
        if !db.settings.studioURL.isEmpty {
            var studio: Object = ["url":db.settings.studioURL, "token":keys["studio"] ?? "",
                                  "pin":"", "ondia":false, "phone":false]
            if let packed = keys["portableStudio"],
               let info = try JSONSerialization.jsonObject(with: Data(packed.utf8)) as? Object,
               info["url"] as? String == db.settings.studioURL {
                for name in ["pin","ondia","phone","voiceStudio"] { studio[name] = info[name] }
            }
            credentials["studio"] = studio
        } else {
            ios["unassignedStudio"] = keys["studio"]
        }

        var rows: [Object] = [], seen = Set<String>(), aliases: [String:String] = [:]
        var deferred: [String:Object] = [:]
        let all = db.tracks + db.pending
        var occupied = Set(all.map(\.id))
        for t in all where seen.insert(t.id).inserted {
            var src = t.source == "ondia" ? "remote" : t.source
            var id = t.id
            if ["remote","subsonic"].contains(src), credentials[src] == nil {
                // Si la fuente se ha desconectado, la copia sigue llevando los
                // metadatos. Ninguna otra cuenta obtiene acceso a esa referencia.
                deferred[id] = ["source":t.source,"remoteID":t.remoteID]
                src = "local"
            }
            if (src == "local" && !id.hasPrefix("l")) || !portableID(id) {
                repeat { id = "l" + UUID().uuidString } while !occupied.insert(id).inserted
                aliases[t.id] = id
            }
            var row: Object = ["id":id, "src":src, "title":clipped(t.title,2048), "artist":clipped(t.artist,2048),
                               "album":clipped(t.album,2048), "genre":clipped(t.genre,2048),
                               "trackNumber":0, "duration":milliseconds(t.duration)]
            switch src {
            case "subsonic":
                guard validSubID(t.remoteID) else { throw invalid }
                row["subId"] = t.remoteID
                row["cover"] = validSubID(t.coverID) ? t.coverID : ""
            case "remote":
                guard validID(t.remoteID), t.remoteID.utf8.count <= 128 else { throw invalid }
                row["key"] = t.remoteID
                row["cover"] = !t.coverID.isEmpty
                row["hasLyrics"] = true
            case "demo": guard ["d1","d2","d3"].contains(id) else { throw invalid }
            case "local": break
            default: throw invalid
            }
            rows.append(row)
        }
        if let tags = db.tags { ios["tags"] = tags }
        if let history = db.listens { ios["listens"] = try JSONSerialization.jsonObject(with: JSONEncoder().encode(history)) }
        if let stations = db.stations { ios["stations"] = try JSONSerialization.jsonObject(with: JSONEncoder().encode(stations)) }
        if !aliases.isEmpty { ios["aliases"] = aliases }
        if !deferred.isEmpty { ios["deferred"] = deferred }
        func mapID(_ id: String) -> String { aliases[id] ?? id }
        var longNames = [String:String]()
        let lists: [Object] = db.shelves.map { shelf in
            let name = clipped(shelf.name,400)
            if name != shelf.name { longNames[shelf.id] = shelf.name }
            return ["id":shelf.id,"name":name,"ids":shelf.ids.map(mapID)]
        }
        if !longNames.isEmpty { ios["listNames"] = longNames }
        var shelves: Object = ["fav":db.favorites.sorted().map(mapID),"lists":lists]
        if let tags = db.tags {
            shelves["tags"] = Dictionary(tags.map { (mapID($0.key),$0.value) },uniquingKeysWith:{ _,b in b })
        }
        if let stations = db.stations {
            shelves["stations"] = stations.filter { $0.favorite && $0.url != nil }.map { ["name":$0.name,"url":$0.address] }
        }
        let queue: Object = ["ids":db.queue.map(mapID),"index":db.queue.indices.contains(db.index) ? db.index : 0,
                             "position":milliseconds(db.second),"repeat":db.settings.loop,"shuffle":db.settings.shuffle]
        let root: Object = ["format":"ondia","version":1,"platform":"ios",
                            "createdAt":Int(Date().timeIntervalSince1970*1000), "keys":credentials,
                            "tracks":rows,"shelves":shelves,"queue":queue,"options":options(db.settings,keys:keys,credentials:credentials),
                            "native":["ios":ios]]
        return try JSONSerialization.data(withJSONObject:root, options:[.sortedKeys])
    }

    private static func portableID(_ id: String) -> Bool {
        validID(id) && id.utf8.count <= 192 && !id.hasPrefix("_") && !id.hasPrefix("-")
            && !["constructor","prototype","toString","valueOf","hasOwnProperty"].contains(id)
    }

    private static func validSubID(_ id: String) -> Bool {
        !id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && id.utf16.count <= 1024 &&
        !id.hasPrefix("/") && !id.contains("://") && id.rangeOfCharacter(from:.controlCharacters) == nil
    }

    private static func remotePair(_ object: Any) throws -> Object {
        guard let row = object as? Object, let url = row["url"] as? String, let token = row["token"] as? String,
              !token.isEmpty, token.utf8.count <= 2048, token.utf8.allSatisfy({ (33...126).contains($0) }),
              !token.hasPrefix("sk-"), let u = URLComponents(string:url), ["http","https"].contains(u.scheme),
              !(u.host ?? "").isEmpty, u.user == nil, u.password == nil, u.query == nil, u.fragment == nil else { throw invalid }
        return ["url":url,"token":token,"ai":row["ai"] as? Bool ?? false]
    }

    static func decode(_ data: Data) throws -> (Library, Keys) {
        guard let root = try JSONSerialization.jsonObject(with: data) as? Object,
              root["format"] as? String == "ondia", root["version"] as? Int == 1,
              let platform = root["platform"] as? String else { throw invalid }
        var result = Library()
        var keys = Keys()
        switch platform {
        case "ios" where root["queue"] is [String]:
            let n = try JSONDecoder().decode(Native.self, from: data)
            result.server = n.server
            result.settings = n.settings
            result.pending = n.tracks
            result.favorites = n.favorites
            result.shelves = n.shelves
            result.queue = n.queue
            result.index = n.index
            result.second = n.second
            keys = n.keys.filter { names.contains($0.key) }
        case "mac", "android", "ios":
            try portable(root, db: &result, keys: &keys)
            if platform == "ios", let native = root["native"] as? Object, let extra = native["ios"] as? Object {
                try iosExtensions(extra, db: &result, keys: &keys)
            } else if let native = root["native"] as? Object, let rows = native["listeningV1"] {
                guard let array = rows as? [Any] else { throw invalid }
                result.listens = try HistoryExchange.decodeVisits(JSONSerialization.data(withJSONObject:array))
            }
        default: throw invalid
        }
        try validate(result, keys: keys)
        return (result, keys)
    }

    // Al abrir una exportación de iOS se recuperan únicamente las extensiones
    // de esa plataforma. Las credenciales de servicios portables siguen unidas
    // a la URL de keys. Una URL distinta en native no puede sustituirla.
    private static func iosExtensions(_ extra: Object, db: inout Library, keys: inout Keys) throws {
        if let tags = extra["tags"] as? [String:[String]] {
            db.tags = tags.filter { validID($0.key) }.mapValues { Array(CustomTags.parse($0.joined(separator:",")).prefix(64)) }
        }
        if let history = extra["listens"] as? [Any] {
            db.listens = try JSONDecoder().decode([Listen].self,from:JSONSerialization.data(withJSONObject:history))
                .filter { $0.seconds > 0 && $0.seconds < 1e9 }
        }
        if let stations = extra["stations"] as? [Any] {
            db.stations = try JSONDecoder().decode([WebStation].self,from:JSONSerialization.data(withJSONObject:stations))
                .filter { $0.url != nil }
        }
        if let obj = extra["settings"] as? Object {
            var s = try JSONDecoder().decode(Settings.self, from: JSONSerialization.data(withJSONObject: obj))
            s.studioURL = db.settings.studioURL
            s.loop = db.settings.loop
            s.shuffle = db.settings.shuffle
            db.settings = s
            keys["custom"] = extra["custom"] as? String
        }
        if let more = extra["unassignedKeys"] as? Keys {
            for name in providers where keys[name] == nil { keys[name] = more[name] }
        }
        if db.settings.studioURL.isEmpty, let token = extra["unassignedStudio"] as? String {
            keys["studio"] = token
        }
        if db.server.url.isEmpty, let obj = extra["server"] as? Object {
            db.server = try JSONDecoder().decode(Server.self, from: JSONSerialization.data(withJSONObject: obj))
        }
        var reverse: [String:String] = [:]
        for (old, mapped) in extra["aliases"] as? [String:String] ?? [:] {
            guard validID(old), validID(mapped), reverse.updateValue(old, forKey:mapped) == nil else { throw invalid }
        }
        func original(_ id: String) -> String { reverse[id] ?? id }
        let deferred = extra["deferred"] as? [String:Object] ?? [:]
        for i in db.pending.indices {
            let id = original(db.pending[i].id)
            db.pending[i].id = id
            if let missing = deferred[id] {
                guard db.pending[i].source == "local", let source = missing["source"] as? String,
                      let remoteID = missing["remoteID"] as? String,
                      ["subsonic","ondia"].contains(source) else { throw invalid }
                db.pending[i].source = source
                db.pending[i].remoteID = remoteID
            }
        }
        db.queue = db.queue.map(original)
        db.favorites = Set(db.favorites.map(original))
        let longNames = extra["listNames"] as? [String:String] ?? [:]
        for i in db.shelves.indices {
            db.shelves[i].ids = db.shelves[i].ids.map(original)
            if let name = longNames[db.shelves[i].id] { db.shelves[i].name = name }
        }
    }

    private static func validReference(_ track: Track) -> Bool {
        guard validID(track.id), track.file.isEmpty, track.duration.isFinite,
              (0...2_147_484).contains(track.duration) else { return false }
        switch track.source {
        case "demo": return ["d1","d2","d3"].contains(track.id) && track.remoteID.isEmpty && track.coverID.isEmpty
        case "local": return track.remoteID.isEmpty && track.coverID.isEmpty
        case "subsonic": return validSubID(track.remoteID) && (track.coverID.isEmpty || validSubID(track.coverID))
        case "ondia": return validID(track.remoteID) && track.remoteID.utf8.count <= 128 &&
            (track.coverID.isEmpty || track.coverID == track.remoteID)
        default: return false
        }
    }

    private static func pack(_ object: Object) throws -> String {
        String(decoding: try JSONSerialization.data(withJSONObject:object, options:[.sortedKeys]), as:UTF8.self)
    }

    private static func validID(_ id: String) -> Bool {
        (1...256).contains(id.utf8.count) && id.utf8.allSatisfy {
            (48...57).contains($0) || (65...90).contains($0) || (97...122).contains($0) || $0 == 45 || $0 == 95
        }
    }

    private static func validate(_ db: Library, keys: Keys) throws {
        let s = db.settings
        guard db.pending.count <= 300_000, db.queue.count <= 300_000,
              (db.queue.indices.contains(db.index) || (db.queue.isEmpty && db.index == 0)),
              (0...2_147_484).contains(db.second),
              db.queue.allSatisfy(validID), db.favorites.allSatisfy(validID),
              db.shelves.count <= 50_000, Set(db.shelves.map(\.id)).count == db.shelves.count,
              db.shelves.allSatisfy({ validID($0.id) && $0.name.count <= 512 && $0.ids.allSatisfy(validID) }),
              Set(db.pending.map(\.id)).count == db.pending.count,
              db.pending.allSatisfy(validReference),
              ["subsonic","key","music","ondia"].contains(db.server.kind),
              keys.values.allSatisfy({ $0.utf8.count <= 8192 && $0.rangeOfCharacter(from: .controlCharacters) == nil }),
              ["local","openai","custom","chatgpt","google","gemini","grok"].contains(s.writer),
              ["apple","openai","google","gemini","grok","eleven","magnific","studio"].contains(s.voice),
              (0.5...2).contains(s.speed), (0.5...2).contains(s.rate),
              (0...30).contains(s.mixSeconds), (-24...24).contains(s.djDB),
              (-1...30).contains(s.interval), (0...8).contains(s.preload), (0...2).contains(s.loop),
              s.eq.count == 5, s.eq.allSatisfy({ (-24...24).contains($0) }) else { throw invalid }
        for raw in [s.endpoint, s.studioURL, db.server.url] where !raw.isEmpty {
            let full = raw.contains("://") ? raw : "https://" + raw
            guard let u = URLComponents(string: full), ["http","https"].contains(u.scheme),
                  !(u.host ?? "").isEmpty, u.user == nil, u.password == nil, u.query == nil, u.fragment == nil
            else { throw invalid }
        }
    }

    private static func portable(_ root: Object, db: inout Library, keys: inout Keys) throws {
        guard let credentials = root["keys"] as? Object, let options = root["options"] as? Object,
              let rows = root["tracks"] as? [Object], let shelves = root["shelves"] as? Object,
              let favorites = shelves["fav"] as? [String], let lists = shelves["lists"] as? [Object],
              let queue = root["queue"] as? Object, let ids = queue["ids"] as? [String],
              let index = queue["index"] as? Int, let second = queue["position"] as? Int,
              let loop = queue["repeat"] as? Int, let shuffle = queue["shuffle"] as? Bool else { throw invalid }
        db.queue = ids
        db.index = index
        db.second = Double(second) / 1000
        if let tags = shelves["tags"] as? [String:[String]] {
            db.tags = tags.filter { validID($0.key) }.mapValues { Array(CustomTags.parse($0.joined(separator:",")).prefix(64)) }
        }
        if let stations = shelves["stations"] as? [[String:String]] {
            var seen = Set<String>()
            db.stations = stations.compactMap {
                guard let name = $0["name"], let url = $0["url"], seen.insert(url).inserted else { return nil }
                let station = WebStation(name:name,address:url,favorite:true)
                return station.url == nil ? nil : station
            }
        }
        db.favorites = Set(favorites)
        db.shelves = try lists.map { row in
            guard let name = row["name"] as? String, let ids = row["ids"] as? [String] else { throw invalid }
            return Shelf(id: row["id"] as? String ?? UUID().uuidString, name: name, ids: ids)
        }
        db.pending = try rows.map { row in
            guard let id = row["id"] as? String, let src = row["src"] as? String,
                  let title = row["title"] as? String else { throw invalid }
            let source = src == "remote" ? "ondia" : src
            var remoteID = "", coverID = ""
            if ["ondia","subsonic"].contains(source) {
                guard credentials[src] is Object, let remote = row[src == "remote" ? "key" : "subId"] as? String,
                      !remote.isEmpty else { throw invalid }
                remoteID = remote
                if src == "remote" {
                    coverID = row["cover"] as? Bool == true ? remote : ""
                } else if let cover = row["cover"] as? String, validSubID(cover) { coverID = cover }
            }
            return Track(id: id, title: title, artist: row["artist"] as? String ?? "",
                         album: row["album"] as? String ?? "", genre: row["genre"] as? String ?? "",
                         duration: (row["duration"] as? Double ?? 0) / 1000, source: source, remoteID: remoteID, coverID: coverID)
        }
        for key in providers { keys[key] = credentials[key] as? String }
        if let sub = credentials["subsonic"] as? Object {
            guard let url = sub["url"] as? String, let secret = sub["secret"] as? String,
                  var parts = URLComponents(string: url.contains("://") ? url : "https://" + url),
                  let mode = sub["mode"] as? String, ["token","key","music"].contains(mode)
            else { throw invalid }
            let port = sub["port"] as? String ?? (sub["port"] as? Int).map(String.init) ?? ""
            if !port.isEmpty {
                guard let n = Int(port), (1...65535).contains(n) else { throw invalid }
                parts.port = n
            }
            guard let server = parts.string else { throw invalid }
            let user = sub["user"] as? String ?? ""
            let account = mode == "key" ? (sub["account"] as? String ?? user) : user
            db.server = Server(url: server, username: account, kind: mode == "token" ? "subsonic" : mode)
            keys["server"] = secret
        }
        if let raw = credentials["remote"] {
            let remote = try remotePair(raw)
            guard let url = remote["url"] as? String, let token = remote["token"] as? String else { throw invalid }
            if db.server.url.isEmpty {
                db.server = Server(url: url, kind: "ondia")
                keys["server"] = token
            } else {
                keys["portableRemote"] = try pack(remote)
            }
        }
        db.settings = preferences(options)
        db.settings.shuffle = shuffle
        db.settings.loop = loop
        if let studio = credentials["studio"] as? Object {
            guard let url = studio["url"] as? String, !url.isEmpty,
                  let secret = studio["token"] as? String else { throw invalid }
            db.settings.studioURL = url
            keys["studio"] = secret
            let pin = studio["pin"] as? String ?? ""
            let phone = studio["phone"] as? Bool ?? false
            let ondia = studio["ondia"] as? Bool ?? false
            let voiceStudio = studio["voiceStudio"] as? Bool ?? false
            if !pin.isEmpty || phone || ondia || voiceStudio {
                guard pin.isEmpty || (pin.utf8.count == 6 && pin.utf8.allSatisfy({ (48...57).contains($0) }))
                else { throw invalid }
                keys["portableStudio"] = try pack(["url":url,"pin":pin,"ondia":ondia,"phone":phone,"voiceStudio":voiceStudio])
            }
        }
    }

    private static func preferences(_ o: Object) -> Settings {
        var s = Settings()
        func text(_ key: String) -> String { o[key] as? String ?? "" }
        s.normalize = o["levelMusic"] as? Bool ?? s.normalize
        s.mix = o["beatMix"] as? Bool ?? s.mix
        s.wideMix = o["wideMix"] as? Bool ?? s.wideMix
        s.speed = o["speed"] as? Double ?? s.speed
        s.mixSeconds = o["mixSeconds"] as? Double ?? s.mixSeconds
        s.dj = (o["enabled"] as? Bool ?? s.dj) && !(o["djMuted"] as? Bool ?? false)
        s.djDB = o["djGain"] as? Double ?? s.djDB
        s.overlap = o["talkIntro"] as? Bool ?? s.overlap
        s.soul = text("soul")
        s.voice = ["studio","openai","gemini","grok","eleven","magnific"].contains(text("engine")) ? text("engine") : "apple"
        s.writer = ["openai","gemini","grok"].contains(text("writerProvider")) ? text("writerProvider") : "local"
        s.scriptVariety = ScriptVariety(rawValue:text("scriptVariety"))?.rawValue
        if s.voice == "gemini", !text("voice").isEmpty { s.geminiVoice = text("voice") }
        if s.voice == "grok", !text("voice").isEmpty { s.grokVoice = text("voice") }
        if s.voice == "openai", !text("voice").isEmpty { s.openVoice = text("voice") }
        s.elevenID = text("elevenVoice")
        if ElevenDirection.models.contains(text("elevenModel")) {
            s.elevenModel = text("elevenModel")
            s.elevenDelivery = "account"
        }
        s.magID = text("magVoice")
        if s.voice == "eleven", s.elevenID.isEmpty { s.elevenID = text("voice") }
        if s.voice == "magnific", s.magID.isEmpty { s.magID = text("voice") }
        if !text("studioServerVoice").isEmpty { s.studioID = text("studioServerVoice") }
        if !text("studioModel").isEmpty { s.studioModel = text("studioModel") }
        if DJDirection.expressions[text("expression")] != nil { s.expression = text("expression") }
        if DJDirection.dialects[text("dialect")] != nil { s.dialect = text("dialect") }
        s.persona = ["fun":"Con humor","night":"Nocturna","music":"Musical"][text("style")] ?? s.persona
        s.length = ["short":"Breve","long":"Larga"][text("length")] ?? s.length
        s.rate = o["rate"] as? Double ?? s.rate
        s.interval = text("mode") == "random" ? -1 : (text("mode") == "fixed" ? o["interval"] as? Int ?? 3 : 0)
        s.eq = o["eq"] as? [Double] ?? s.eq
        if let mode = o["blockMode"] as? String { s.grouping = mode == "style" }
        s.keepCache = o["keepStreams"] as? Bool ?? s.keepCache
        s.preload = o["streamCache"] as? Int ?? s.preload
        s.appearance = ["light":"Claro","dark":"Oscuro"][text("theme")] ?? s.appearance
        if ["33","45"].contains(text("platterSpeed")) { s.platterSpeed = text("platterSpeed") }
        s.skin = ["surco":"Surco","pulso":"Pulso","prisma":"Prisma","cinta":"Cinta","cyber":"Cyberpunk",
                  "brisa":"Brisa","pixel":"8 bits","linde":"Linde","ipod":"iPod Classic","winamp":"Winamp"][text("skinId")] ?? s.skin
        return s
    }
}
