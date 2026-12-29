import Foundation

@main
struct BackupTests {
    typealias Object = [String:Any]

    // Los tres generadores de prueba usan referencias y credenciales ficticias.
    static func sample() throws -> Data {
        var db = Library()
        db.settings.skin = "Winamp"
        db.settings.appearance = "Claro"
        db.settings.voice = "eleven"
        db.settings.writer = "openai"
        db.settings.endpoint = "https://custom.example.org/v1"
        db.settings.studioURL = "https://studio.example.org"
        db.settings.studioModel = "tts-1"
        db.settings.elevenID = "test"
        db.settings.soul = "Pocas palabras y mucha música."
        db.settings.persona = "Musical"
        db.settings.eq = [0,0,0,1,-1]
        db.settings.dj = false
        db.settings.djDB = 3
        db.settings.preload = 4
        db.settings.loop = 1
        db.server = Server(url:"https://music.example.org:8443",username:"test")
        db.tracks = [
            Track(id:"d1", title:"Demo", artist:"Ejemplo", duration:60, source:"demo", file:"1"),
            Track(id:"liOS",title:"Salto",artist:"Ejemplo",duration:238,file:"/never/music.mp3"),
            Track(id:"siOS",title:"Reloj",artist:"Artista desconocido",source:"subsonic",remoteID:"album/5",coverID:"art/4"),
            Track(id:"riOS",title:"Noche",artist:"Artista desconocido",source:"ondia",remoteID:"track-57",coverID:"track-57")
        ]
        db.queue = ["liOS","siOS","riOS"]
        db.favorites = ["liOS","siOS"]
        db.shelves = [Shelf(id:"uno",name:"Mi lista",ids:db.queue)]
        db.index = 1
        db.second = 17.298
        let keys = ["openai":"ficticia-openai", "gemini":"ficticia-gemini", "eleven":"ficticia-eleven",
                    "magnific":"ficticia-magnific", "custom":"credencial-privada-para-prueba",
                    "studio":"ficticia-estudio", "server":"ficticia-subsonic",
                    "portableRemote":#"{"url":"https://example.org/radio","token":"ficticia-remote","ai":true}"#,
                    "portableStudio":#"{"url":"https://studio.example.org","pin":"124625","phone":true,"ondia":false,"voiceStudio":false}"#]
        return try BackupPayload.encode(db, keys:keys)
    }

    static func verify(_ data: Data) throws {
        var (library, keys) = try BackupPayload.decode(data)
        precondition(library.shelves.count == 1 && library.shelves[0].name == "Mi lista")
        precondition(library.favorites.count == 2 && library.settings.skin == "Winamp")
        precondition(library.settings.soul == "Pocas palabras y mucha música." && library.settings.elevenID == "test")
        precondition(library.server.url == "https://music.example.org:8443" && keys["server"] == "ficticia-subsonic")
        precondition(keys["gemini"] == "ficticia-gemini" && keys["eleven"] == "ficticia-eleven")
        precondition(RemoteAccess.secondary(keys)?.token == "ficticia-remote")
        precondition(library.cloudAllowed != true && library.trips.isEmpty)
        let again = try BackupPayload.encode(library, keys:keys)
        let raw = try JSONSerialization.jsonObject(with:again) as! Object
        let credentials = raw["keys"] as! Object
        let studio = credentials["studio"] as! Object
        precondition(studio["pin"] as? String == "124625" && studio["phone"] as? Bool == true)
        precondition((credentials["remote"] as? Object)?["token"] as? String == "ficticia-remote")
        precondition(credentials["custom"] == nil)
        let references = raw["tracks"] as! [Object]
        precondition(references.contains { $0["subId"] as? String == "album/5" && $0["cover"] as? String == "art/4" })
        precondition(references.contains { $0["key"] as? String == "track-57" && $0["cover"] as? Bool == true })
        precondition(references.contains { $0["src"] as? String == "local" && $0["duration"] as? Int == 238_000 })
        let (reimported, _) = try BackupPayload.decode(again)
        precondition(reimported.queue == library.queue && reimported.pending == library.pending)
        library.add([
            Track(id:"server1",title:"Sub",artist:"A",source:"subsonic",remoteID:"album/5"),
            Track(id:"server2",title:"Rem",artist:"B",source:"ondia",remoteID:"track-57")
        ])
        library.reconcileQueue()
        precondition(library.queue == ["server1","server2"] && library.index == 0)
        precondition(library.exportSnapshot.queue.count == 3)
        library.add([Track(id:"new",title:"Salto",artist:"Ejemplo",duration:238)])
        precondition(library.queue == ["new","server1","server2"] && library.index == 1 && library.second == 17.298)
        precondition(library.shelves[0].ids == library.queue && library.favorites == ["new","server1"])

        // Cambiar la dirección del estudio no traslada el PIN de otro anfitrión.
        keys.removeValue(forKey:"studio")
        library.settings.studioURL = "https://new.example.org"
        let changed = try BackupPayload.encode(library, keys:keys)
        let (_, newKeys) = try BackupPayload.decode(changed)
        precondition(newKeys["portableStudio"] == nil && (newKeys["studio"] ?? "").isEmpty)
    }

    static func verifyCompatibility() throws {
        var db = Library()
        db.settings.writer = "custom"
        db.settings.endpoint = "https://private.example.org/v1"
        db.settings.soul = String(repeating:"🎧",count:601)
        db.shelves = [Shelf(name:String(repeating:"🎧",count:201),ids:[])]
        let data = try BackupPayload.encode(db,keys:["custom":"test-hide-me"])
        let object = try JSONSerialization.jsonObject(with:data) as! Object
        let opts = object["options"] as! Object
        precondition((opts["soul"] as? String)?.utf16.count == 1200)
        precondition(opts["writerProvider"] as? String == "local")
        let lists = (object["shelves"] as! Object)["lists"] as! [Object]
        precondition((lists[0]["name"] as? String)?.utf16.count == 400)
        let (own, keys) = try BackupPayload.decode(data)
        precondition(own.settings == db.settings && own.shelves == db.shelves && keys["custom"] == "test-hide-me")
        var other = object
        other["platform"] = "mac"
        let (foreign, portable) = try BackupPayload.decode(JSONSerialization.data(withJSONObject:other))
        precondition(portable["custom"] == nil && foreign.settings.writer == "local")

        db.settings.soul = "No compartas test-hide-me."
        let sensitive = try JSONSerialization.jsonObject(with:BackupPayload.encode(db,keys:keys)) as! Object
        precondition((sensitive["options"] as! Object)["soul"] as? String == "")
        var lost = try JSONSerialization.jsonObject(with:sample()) as! Object
        lost["keys"] = [:] as Object
        let missing = try JSONSerialization.data(withJSONObject:lost)
        precondition((try? BackupPayload.decode(missing)) == nil)
    }

    static func main() async throws {
        if CommandLine.arguments.count == 3 {
            let url = URL(fileURLWithPath:CommandLine.arguments[2])
            switch CommandLine.arguments[1] {
            case "--export-fixture": try sample().write(to:url)
            case "--check-fixture": try verify(Data(contentsOf:url))
            #if canImport(CryptoKit) || ONDIA_TEST_CIPHER
            case "--seal-fixture":
                let (library, keys) = try BackupPayload.decode(sample())
                let tmp = try await Backup.export(library, keys:keys, password:"Ensayo español 🎧")
                defer { try? FileManager.default.removeItem(at:tmp) }
                try Data(contentsOf:tmp).write(to:url,options:.withoutOverwriting)
            case "--open-fixture":
                let (library, keys) = try await Backup.read(url,password:"Ensayo español 🎧")
                try verify(BackupPayload.encode(library,keys:keys))
            #endif
            default: fatalError("Usa --export-fixture o --check-fixture y una ruta de archivo")
            }
            print("OK · \(url.lastPathComponent)")
            return
        }
        try verify(sample())
        try verifyCompatibility()
        var db = Library()
        db.settings.soul = "Historias cortas y pausas largas"
        db.settings.openVoice = "marin"
        db.server = Server(url: "https://music.example.org", username: "test")
        db.tracks = [Track(id: "old", title: "Luz", artist: "Prueba", source: "local",
                           file: "/never/share.mp3", coverID: "/never/share.jpg")]
        db.pending = [Track(id: "two", title: "Otra", artist: "Prueba")]
        db.favorites = ["old"]
        db.queue = ["old", "two"]
        db.index = 1
        db.second = 19.25
        db.shelves = [Shelf(name: "Viaje", ids: ["old"])]
        db.trips = [Trip(id: "trip", name: "Nunca", ids: ["old"], cues: [0:"/never/audio.wav"], duration: 1)]
        let keys = ["openai":"test-model", "studio":"test-studio", "server":"test-server",
                    "custom":"test-text", "eleven":"test-voice", "magnific":"test-mag"]
        let snapshot = try BackupPayload.encode(db, keys: keys)
        let raw = String(decoding: snapshot, as: UTF8.self)
        precondition(!raw.contains("never") && !raw.contains("Nunca"))
        let bundle = try JSONSerialization.jsonObject(with:snapshot) as! Object
        precondition(bundle["platform"] as? String == "ios" && bundle["tracks"] is [Object])
        precondition((bundle["keys"] as? Object)?["custom"] == nil)
        precondition((bundle["shelves"] as? Object)?["lists"] is [Object])
        precondition((bundle["queue"] as? Object)?["position"] as? Int == 19_250)
        var (copy, saved) = try BackupPayload.decode(snapshot)
        precondition(saved == keys && copy.settings == db.settings && copy.server == db.server)
        precondition(copy.trips.isEmpty && copy.pending.count == 2 && copy.tracks.isEmpty)
        precondition(copy.queue == db.queue && copy.index == db.index && copy.second == db.second)
        copy.add([Track(id: "new", title: "Luz", artist: "Prueba")])
        precondition(copy.favorites == ["new"] && copy.queue == ["new","two"])
        precondition(copy.shelves.count == 1 && copy.shelves.first?.ids == ["new"] && copy.pending.count == 1)

        // Formato de la primera compilación iOS, anterior al esquema portable.
        var old = try JSONSerialization.jsonObject(with:JSONEncoder().encode(db)) as! Object
        old["format"] = "ondia"
        old["version"] = 1
        old["platform"] = "ios"
        old["createdAt"] = 1720010191000
        old["keys"] = keys
        old["tracks"] = old["pending"]
        let (legacy, oldKeys) = try BackupPayload.decode(JSONSerialization.data(withJSONObject:old))
        precondition(legacy.server == db.server && legacy.pending == db.pending && oldKeys == keys)
        let fixture = #"""
        {"format":"ondia","platform":"mac","version":1,"createdAt":1720010191000,
         "keys":{"subsonic":{"mode":"token","url":"https://music.example.org","port":"8443","user":"test","secret":"test-server"},"eleven":"test-voice"},
         "options":{"theme":"light","skinId":"winamp","soul":"Saludos","engine":"eleven","elevenVoice":"example","rate":1.1,"enabled":false},
         "tracks":[{"id":"s1","src":"subsonic","subId":"abc","title":"Luz","duration":180000},{"id":"l1","src":"local","title":"Otra"}],
         "shelves":{"fav":["s1"],"lists":[{"id":"list","name":"Una","ids":["s1","l1"]}]},
         "queue":{"ids":["l1","s1"],"index":1,"position":17298,"repeat":1,"shuffle":true},"native":{}}
        """#
        for platform in ["mac","android"] {
            let portable = fixture.replacingOccurrences(of: "mac", with: platform)
            let visits = #"{"listeningV1":[{"visit":"153a201d-e783-4d35-a3b6-a48a73ed4e92","title":"A","artist":"B","genre":"C","id":"l1","at":1720010191000,"ms":6450}]}"#
            let history = portable.replacingOccurrences(of: #""native":{}"#, with:#""native":"# + visits)
            let (withHistory,_) = try BackupPayload.decode(Data(history.utf8))
            precondition(withHistory.listens?.first?.seconds == 6.45)
            let bytes = Data(portable.utf8)
            let (lib, tokens) = try BackupPayload.decode(bytes)
            precondition(lib.server.url == "https://music.example.org:8443" && tokens["server"] == "test-server")
            precondition(lib.settings.skin == "Winamp" && !lib.settings.dj && lib.settings.elevenID == "example")
            precondition(lib.second == 17.298 && lib.settings.shuffle && lib.pending[0].duration == 180)
            precondition(lib.pending[0].remoteID == "abc" && lib.shelves.first?.ids == ["s1","l1"])
        }
        let illegal = Data(fixture.replacingOccurrences(of: "s1", with: "../bad").utf8)
        precondition((try? BackupPayload.decode(illegal)) == nil)
        print("OK · Copias iOS, Mac y Android, referencias y listas")

        #if canImport(CryptoKit) || ONDIA_TEST_CIPHER
        let password = "Ensayo español 🎧"
        let url = try await Backup.export(db, keys: keys, password: password)
        defer { try? FileManager.default.removeItem(at: url) }
        let (again, secrets) = try await Backup.read(url, password: password)
        precondition(again.server == db.server && secrets == keys)
        do {
            _ = try await Backup.read(url, password: "contraseña incorrecta")
            fatalError("Se aceptó una contraseña incorrecta")
        } catch { }
        var damaged = try Data(contentsOf: url)
        damaged[40] ^= 1
        try damaged.write(to: url)
        do {
            _ = try await Backup.read(url, password: password)
            fatalError("Se aceptó una copia alterada")
        } catch { }
        // Archivo de prueba generado por Mac/backup-codec.cjs con contraseña
        // y datos ficticios. Verifica además codificación y orden de la cabecera.
        let fromMac = Data(base64Encoded: "T05ESUFCSwGGKX3tG5fGCzDrMMbMeDWG/KNORhVnXx0a8Liu3kkVe4zxUvrUxipJ1GSbMLlFjHJ5Q/eseHLwMccXXFVL/5YliBPW5JItefYAXuHSkWAwobW+uzcr0KVD6j9ce5j7qcaJANIbfQNyTU3PvAfs+GK3TiZx22DxCHsBPpUCCBjzrpe2jctRmWUi/SHDpCRAFsITNEEM4TZBcjynWwXeqViwZ6iHji0nEIErTVlMjZemVen19A6vPkpjUrScQxdczEIGPgmOu6S91jlYFY+TE2lNA6mkvG3XR3cesDFWwu1u88nSYWAVq8oRzamtb/6VOZ4GwioFMMjRlngPWNFpF962h+GM0EUiJ/X+EitB2ai/qeKUKTODtEHrm9UkX6z14kjKevGsmrIaZp9JZ6FwChx0Jl8TB4kXIp64ojj7pjz6TZ5oAkOM6tEWMZEgVe8woKmJGEGJCbRzKmGcYi5Kfk1/l7ATpU2+A3zMj3jNdMQtHs9vqmw7wnzSe7dxFI+51fg+lejV71mKkTNNLhtxVMIkkR2cf4ioZll4vf0nS+pR0vwnj1SCYfa9u1YLSUkGKNfrhc6+lXLvbbTAlKMXbCTYGwm7RoriBwH2aeBl+gmTD0cVOINaLuvPlKS0Gbk9MMWtenFfOO2o9+YMp5mGeQtD16VS3Jqdr/guBO2xcislZ1EKS/bo9MO6F539eQJhzyBiK9wEcwwxRD8niIu+6VJ7Y4bAgdq6wcK4rO5udvOwjJ+LpH5nETcdTbIV3eaI3ew05KoP4iqWtbNzaMdq+9NdqJWTTgeNyw392WdN5VRd0MiWJPKpJiWCG67YDOWfvX6tiFPCJa5WJWvRMML0O4b8KJI1wfkQmGMZfkBSJP74fENGs0eg/8PIuFR1h7XVUDhnjyRguBjCv20Ax2GT91+qLKmsgc8=")!
        try fromMac.write(to: url)
        let (portable, api) = try await Backup.read(url, password: password)
        precondition(portable.pending[0].remoteID == "abc" && api["eleven"] == "test-voice")
        print("OK · Cifrado, autenticación e interoperabilidad con Mac")
        #endif
    }
}
