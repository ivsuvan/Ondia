import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

typealias SourceRow = [String: Any]
typealias SourceFetch = @Sendable (URLRequest, Int) async throws -> Data

/// Some servers encode identifiers, booleans and durations as strings, others as numbers.
enum SourceJSON {
    static func text(_ value: Any?) -> String {
        if let n = value as? NSNumber { return n.stringValue }
        return value as? String ?? ""
    }

    static func label(_ value: Any?) -> String {
        String(text(value).split(whereSeparator: { $0.isWhitespace || $0.isNewline }).joined(separator: " ").prefix(400))
    }

    static func rows(_ value: Any?) -> [SourceRow] {
        if let one = value as? SourceRow { return [one] }
        return value as? [SourceRow] ?? []
    }

    static func yes(_ value: Any?) -> Bool {
        ["true", "1"].contains(text(value).lowercased())
    }

    static func response(_ data: Data, ondia: Bool) throws -> SourceRow {
        guard let json = (try? JSONSerialization.jsonObject(with: data)) as? SourceRow else {
            throw SourceIssue.incomplete
        }
        if ondia { return json }
        guard let result = json["subsonic-response"] as? SourceRow,
              let status = result["status"] as? String else { throw SourceIssue.incomplete }
        guard status == "ok" else {
            let code = (result["error"] as? SourceRow)?["code"]
            throw SourceIssue.server(Int(text(code)) ?? 0)
        }
        return result
    }
}

extension SourceEndpoint {
    func json(_ op: String, _ params: [String: String] = [:], fetch: SourceFetch) async throws -> SourceRow {
        try Task.checkCancellation()
        let data = try await fetch(request(op, params), (isOndia ? 32 : 8) * 1024 * 1024)
        return try SourceJSON.response(data, ondia: isOndia)
    }
}

/// A scan is isolated from the saved catalogue until it has finished successfully.
struct SourceCatalog {
    private let connection: SourceEndpoint
    private let fetch: SourceFetch
    private var tracks = [Track]()
    private var ids = Set<String>()
    private let limit = 100_000

    init(connection: SourceEndpoint, fetch: @escaping SourceFetch) {
        self.connection = connection
        self.fetch = fetch
    }

    mutating func scan() async throws -> [Track] {
        if connection.isOndia {
            let data = try await connection.json("library", fetch: fetch)
            guard let list = data["tracks"] as? [SourceRow] else { throw SourceIssue.incomplete }
            for row in list { try add(row) }
        } else {
            _ = try await connection.json("ping", fetch: fetch)
            try await pages(query: "")
            if tracks.isEmpty { try await pages(query: "*") }
            if tracks.isEmpty { try await pages(query: nil) }
            if tracks.isEmpty { try await directories() }
        }
        try Task.checkCancellation()
        guard !tracks.isEmpty else { throw SourceIssue.empty }
        return tracks
    }

    /// Keep requesting pages until empty. Several Nextcloud versions cap the
    /// number of results below songCount even when more songs remain.
    private mutating func pages(query: String?) async throws {
        var seen = Set<String>()
        var offset = 0
        while true {
            let response: SourceRow
            do {
                if let query {
                    response = try await connection.json("search3", [
                        "query": query, "artistCount": "0", "albumCount": "0",
                        "songCount": "250", "songOffset": String(offset)
                    ], fetch: fetch)
                } else {
                    response = try await connection.json("getAlbumList2", [
                        "type": "alphabeticalByName", "size": "250", "offset": String(offset)
                    ], fetch: fetch)
                }
            } catch let error as SourceIssue where offset == 0 && error.methodUnavailable { return }
            let key = query == nil ? "albumList2" : "searchResult3"
            if response[key] == nil && offset > 0 { throw SourceIssue.incomplete }
            let group = response[key] as? SourceRow
            let rows = SourceJSON.rows(group?[query == nil ? "album" : "song"])
            guard !rows.isEmpty else { return }
            let prior = seen.count
            for row in rows {
                let id = SourceJSON.text(row["id"])
                guard SourceEndpoint.validID(id, ondia: false) else { throw SourceIssue.incomplete }
                guard seen.insert(id).inserted else { continue }
                if query != nil {
                    try add(row)
                } else {
                    let result = try await connection.json("getAlbum", ["id": id], fetch: fetch)
                    guard let album = result["album"] as? SourceRow else { throw SourceIssue.incomplete }
                    let songs = SourceJSON.rows(album["song"])
                    let expected = max(Int(SourceJSON.text(row["songCount"])) ?? 0,
                                       Int(SourceJSON.text(album["songCount"])) ?? 0)
                    guard songs.count >= expected, !songs.isEmpty || album["songCount"] != nil
                    else { throw SourceIssue.incomplete }
                    for song in songs { try add(song, album: album) }
                }
            }
            guard seen.count > prior else { throw SourceIssue.incomplete }
            offset += rows.count
            guard offset <= limit else { throw SourceIssue.tooLarge }
        }
    }

    private mutating func directories() async throws {
        let response = try await connection.json("getIndexes", fetch: fetch)
        guard let index = response["indexes"] as? SourceRow else { throw SourceIssue.empty }
        var visited = Set<String>()
        var folders = [String]()
        func enqueue(_ rows: [SourceRow], forceFolder: Bool = false) throws {
            for row in rows {
                if forceFolder || SourceJSON.yes(row["isDir"]) {
                    let id = SourceJSON.text(row["id"])
                    guard SourceEndpoint.validID(id, ondia: false) else { throw SourceIssue.incomplete }
                    if visited.insert(id).inserted { folders.append(id) }
                    guard folders.count <= limit else { throw SourceIssue.tooLarge }
                } else { try add(row) }
            }
        }
        for item in SourceJSON.rows(index["index"]) { try enqueue(SourceJSON.rows(item["artist"]), forceFolder: true) }
        try enqueue(SourceJSON.rows(index["shortcut"]), forceFolder: true)
        try enqueue(SourceJSON.rows(index["child"]))
        var i = 0
        while i < folders.count {
            let result = try await connection.json("getMusicDirectory", ["id": folders[i]], fetch: fetch)
            guard let folder = result["directory"] as? SourceRow else { throw SourceIssue.incomplete }
            try enqueue(SourceJSON.rows(folder["child"]))
            i += 1
        }
    }

    private mutating func add(_ row: SourceRow, album: SourceRow = [:]) throws {
        try Task.checkCancellation()
        guard !SourceJSON.yes(row["isDir"]), !SourceJSON.yes(row["isVideo"]),
              !["video", "podcast"].contains(SourceJSON.text(row["type"]).lowercased()) else { return }
        let ondia = connection.isOndia
        let key = SourceJSON.text(row["id"])
        guard SourceEndpoint.validID(key, ondia: ondia) else { throw SourceIssue.incomplete }
        guard ids.insert(key).inserted else { return }
        guard ids.count <= limit else { throw SourceIssue.tooLarge }
        func field(_ name: String, fallback: String = "") -> String {
            for item in [row, album] {
                let text = SourceJSON.label(item[name])
                if !text.isEmpty { return text }
                let alternative = SourceJSON.label(SourceJSON.rows(item[name + "s"]).first?["name"])
                if !alternative.isEmpty { return alternative }
            }
            return fallback
        }
        let art = SourceJSON.text(row["coverArt"] ?? album["coverArt"])
        let cover = ondia ? (SourceJSON.yes(row["cover"]) || SourceJSON.text(row["cover"]) == "/v1/cover/" + key ? key : "")
            : (SourceEndpoint.validID(art, ondia: false) ? art : "")
        let seconds = (Double(SourceJSON.text(row["duration"])) ?? 0) / (ondia ? 1000 : 1)
        let track = Track(id: connection.trackID(key), title: field("title", fallback: "Sin título"),
                          artist: field("artist", fallback: "Artista desconocido"),
                          album: field("album", fallback: SourceJSON.label(album["name"])), genre: field("genre"),
                          duration: seconds.isFinite && seconds > 0 && seconds < 1_000_000 ? seconds : 0,
                          source: ondia ? "ondia" : "subsonic", remoteID: key, coverID: cover)
        tracks.append(track)
    }
}
