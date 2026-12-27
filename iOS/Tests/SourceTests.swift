// Run independently, without a network connection or Apple frameworks.
// swiftc -swift-version 5 Core/Models.swift Core/Source*.swift Tests/SourceTests.swift -o /tmp/source-tests
import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

@main
struct SourceTests {
    /// Fake credentials and a non-cryptographic identity for fixture routing only.
    static func endpoint(_ kind: String = "subsonic", account: String = "ana+radio") throws -> SourceEndpoint {
        let server = Server(url: "music.example.org:8443/cloud/apps/music/subsonic/rest/ping.view/", username: account, kind: kind)
        return try SourceEndpoint(server, password: "p+ñ&%", fingerprint: {
            String(format: "%032llx", UInt64(bitPattern: Int64($0.hashValue)))
        }, challenge: { _ in ("fixtureSalt", "fixtureToken") })
    }

    static func main() async throws {
        try requests()
        try await catalogue()
        try await lyrics()
        try cache()
        print("OK · Fuentes, autenticación, paginación, letras y archivos sin conexión")
    }

    static func requests() throws {
        for address in ["http://cloud.example", "https://u:abc@cloud.example", "https://x?auth=y",
                        "x:0", "x:65536", "x:99999999999999999999999", "x:", "x#fragment", "x/%2e%2e/music", "x/path%2fother", "x/../y",
                        "x\\y", "file:///local", "", "x/\u{1}"] {
            do {
                _ = try SourceEndpoint.address(address, ondia: false)
                preconditionFailure("Accepted an invalid server address")
            } catch SourceIssue.address {}
        }
        let classic = try endpoint()
        let req = try classic.request("stream", ["id": "test&a=b+c/ñ"])
        let url = req.url!
        precondition(url.host == "music.example.org" && url.port == 8443)
        precondition(url.path == "/cloud/apps/music/subsonic/rest/stream.view")
        precondition(req.httpMethod == "GET" && !url.absoluteString.contains("p+"))
        let fields = URLComponents(url: url, resolvingAgainstBaseURL: false)!.queryItems!
        precondition(fields.contains(URLQueryItem(name: "id", value: "test&a=b+c/ñ")))
        precondition(fields.contains(URLQueryItem(name: "t", value: "fixtureToken")))
        precondition(fields.contains(URLQueryItem(name: "s", value: "fixtureSalt")))
        precondition(url.absoluteString.contains("ana%2Bradio"))
        let nextcloud = try endpoint("key").request("ping")
        precondition(nextcloud.httpMethod == "POST" && nextcloud.url?.query == nil)
        precondition(String(decoding: nextcloud.httpBody!, as: UTF8.self).contains("apiKey=p%2B%C3%B1%26%25"))
        let music = try endpoint("music").request("ping")
        precondition(music.url?.query == nil && String(decoding: music.httpBody!, as: UTF8.self).contains("p=enc%3A702bc3b12625"))

        let ondia = try SourceEndpoint(Server(url: "https://radio.example/v1/", kind: "ondia"), password: "fixture",
                                       fingerprint: { _ in "fingerprint" }, challenge: { _ in ("", "") })
        let audio = try ondia.request("audio", ["id": "m_123"])
        precondition(audio.url?.path == "/v1/audio/m_123" && audio.value(forHTTPHeaderField: "Authorization") == "Bearer fixture")
        do { _ = try ondia.request("cover", ["id": "../library"]); preconditionFailure() } catch SourceIssue.incomplete {}
        let track = Track(id: classic.trackID("1"), title: "Test", artist: "A", source: "subsonic", remoteID: "1")
        do { try endpoint(account: "other").check(track); preconditionFailure() } catch SourceIssue.wrongAccount {}
    }

    static func fixture(_ params: String) -> Data {
        Data(#"{"subsonic-response":{"status":"ok","#.utf8) + Data(params.utf8) + Data("}}".utf8)
    }

    static func catalogue() async throws {
        let server = try endpoint()
        var scan = SourceCatalog(connection: server) { request, _ in
            if request.url?.lastPathComponent == "ping.view" { return fixture(#""version":"1.16.1""#) }
            let fields = URLComponents(url: request.url!, resolvingAgainstBaseURL: false)!.queryItems!
            switch fields.first(where: { $0.name == "songOffset" })?.value {
            case "0":
                return fixture(#""searchResult3":{"song":[{"id":21,"title":"Test","artist":"Ana","duration":"124.5","coverArt":6},{"id":22,"isVideo":true}]}"#)
            case "2":
                return fixture(#""searchResult3":{"song":[{"id":"23","title":"Test 2","artists":[{"name":"Pedro"}],"genres":[{"name":"Jazz"}]}]}"#)
            case "3": return fixture(#""searchResult3":{}"#)
            default: preconditionFailure("Unexpected pagination")
            }
        }
        let result = try await scan.scan()
        precondition(result.count == 2 && result[0].duration == 124.5 && result[0].coverID == "6")
        precondition(result[1].artist == "Pedro" && result[1].genre == "Jazz")
        try server.check(result[0])

        var repeated = SourceCatalog(connection: server) { _, _ in
            fixture(#""searchResult3":{"song":[{"id":"1"}]}"#)
        }
        do { _ = try await repeated.scan(); preconditionFailure() } catch SourceIssue.incomplete {}
        var albums = SourceCatalog(connection: server) { request, _ in
            switch request.url!.lastPathComponent {
            case "ping.view": return fixture(#""type":"Server""#)
            case "search3.view": throw SourceIssue.server(404)
            case "getAlbumList2.view":
                if request.url!.absoluteString.contains("offset=0") {
                    return fixture(#""albumList2":{"album":[{"id":5,"songCount":1}]}"#)
                }
                return fixture(#""albumList2":{}"#)
            case "getAlbum.view":
                return fixture(#""album":{"artist":"Ana","name":"Hoy","song":[{"id":1,"title":"Luna"}]}"#)
            default: preconditionFailure()
            }
        }
        let songs = try await albums.scan()
        precondition(songs.first?.album == "Hoy" && songs.first?.artist == "Ana")
        let bearer = try SourceEndpoint(Server(url: "radio.example", kind: "ondia"), password: "fixture",
                                        fingerprint: { _ in "fingerprint" }, challenge: { _ in ("", "") })
        var remote = SourceCatalog(connection: bearer) { request, _ in
            precondition(request.url?.path == "/v1/library")
            return Data(#"{"tracks":[{"id":"key","title":"A","duration":155000,"cover":"/v1/cover/key"}]}"#.utf8)
        }
        let tracks = try await remote.scan()
        precondition(tracks.first?.duration == 155 && tracks.first?.coverID == "key")
    }

    static func lyrics() async throws {
        let structured: [SourceRow] = [
            ["line": [["value": "A"], ["value": "B"]], "lang": "es"],
            ["line": [["value": "A", "start": 90120], ["value": "B", "start": 95000]], "synced": true, "offset": -90]
        ]
        let lyric = SourceLyrics.structured(structured)
        precondition(lyric == "[offset:-90]\n[01:30.120]A\n[01:35.000]B")
        precondition(SourceLyrics.decode(Data("<html>login".utf8)) == nil)
        precondition(SourceLyrics.decode(Data("\u{FEFF}[00:01.00]A".utf8)) == "[00:01.00]A")
        precondition(SourceLyrics.clean("[00:01,35]<00:01.35>A <00:02.03>B") == "[00:01.35]A B")
        let song = Track(id: "private-id", title: "Prueba", artist: "Iñigo", album: "Luna", duration: 150)
        let found = await SourceLyrics.lookup(song) { req, _ in
            precondition(req.url?.host == "lrclib.net" && !req.url!.absoluteString.contains("private-id"))
            if req.url!.path == "/api/get" { throw SourceIssue.server(404) }
            return Data(#"[{"trackName":"Prueba","artistName":"Iñigo","duration":182,"syncedLyrics":"[00:00.01]other"},{"trackName":"Prueba","artistName":"Inigo","duration":151,"syncedLyrics":"[00:02.07]A"}]"#.utf8)
        }
        precondition(found == "[00:02.07]A")
        var privateSong = song
        privateSong.title = "/private/file.mp3"
        _ = await SourceLyrics.lookup(privateSong) { _, _ in preconditionFailure("Private path leaked") }
    }

    static func cache() throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? fm.removeItem(at: root) }
        let store = SourceStorage(support: root, cache: root.appendingPathComponent("Caches"), temporary: root)
        try store.prepare(store.cache)
        let remote = Track(id: "s" + String(repeating: "1", count: 32), title: "T", artist: "A", source: "subsonic")
        let file = store.cache.appendingPathComponent(remote.id + ".mp3")
        try Data([1, 2, 3]).write(to: file)
        precondition(store.audio(remote, keepCache: true) == file && store.audio(remote, keepCache: false) == nil)
        let pinned = try store.pin(file)
        let extra = store.cache.appendingPathComponent("unused.jpg")
        try Data([0, 0, 0]).write(to: extra)
        store.trim(store.cache, bytes: 3, preserving: file)
        precondition(store.lookup(extra) == nil && store.lookup(file) != nil)
        try fm.removeItem(at: store.cache)
        precondition(store.bytes(store.offline) == 3 && store.audio(remote, keepCache: false) == pinned)
        store.removeOffline(except: [remote.id])
        precondition(store.lookup(pinned) != nil)
        store.removeOffline(except: [])
        precondition(store.lookup(pinned) == nil)
        var malicious = remote
        malicious.source = "local"
        malicious.id = "l" + String(repeating: "2", count: 32)
        malicious.file = "../other.mp3"
        precondition(!SourceStorage.valid(malicious))
    }
}
