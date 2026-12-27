import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

enum SourceLyrics {
    static let maxBytes = 512 * 1024

    static func decode(_ data: Data) -> String? {
        guard data.count <= maxBytes else { return nil }
        if data.starts(with: [0xff, 0xfe]) || data.starts(with: [0xfe, 0xff]) {
            return clean(String(data: data, encoding: .utf16))
        }
        return clean(String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1))
    }

    static func clean(_ raw: String?) -> String? {
        guard let raw, raw.utf8.count <= maxBytes else { return nil }
        let text = raw.trimmingCharacters(in: CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: "\u{FEFF}")))
        guard !text.isEmpty, !text.contains("\0"),
              text.range(of: #"^(?:<(!doctype|html|head|body|script|\?xml)\b|\[source:Unison\||\[?(no lyrics( found)?|not available|lyrics not found)\]?\.?$)"#,
                         options: [.regularExpression, .caseInsensitive]) == nil else { return nil }
        // Normalize common LRC variants for the player's line-based clock.
        return text.replacingOccurrences(of: #"\[(\d{1,4}:\d\d)[,:](\d{1,3})\]"#, with: "[$1.$2]", options: .regularExpression)
            .replacingOccurrences(of: #"<\d{1,4}:\d\d(?:[.,:]\d{1,3})?>"#, with: "", options: .regularExpression)
    }

    static func timed(_ text: String?) -> Bool {
        text?.range(of: #"\[\d{1,4}:\d\d(?:[.,:]\d{1,3})?\]"#, options: .regularExpression) != nil
    }

    /// Missing timestamps in an otherwise synchronized version must not silently hide lines.
    static func structured(_ list: [SourceRow]) -> String? {
        var best: String?
        var bestRank = -1
        for version in list.prefix(64) {
            let lines = SourceJSON.rows(version["line"])
            guard !lines.isEmpty, lines.count <= 5_000 else { continue }
            let entries = lines.map { row -> (start: Int?, text: String) in
                let ms = Int(SourceJSON.text(row["start"]))
                let value = SourceJSON.text(row["value"]).replacingOccurrences(of: "\n", with: " ").replacingOccurrences(of: "\r", with: " ")
                return ((0...86_400_000).contains(ms ?? -1) ? ms : nil, value)
            }
            guard entries.contains(where: { !$0.text.trimmingCharacters(in: .whitespaces).isEmpty }) else { continue }
            let sync = SourceJSON.yes(version["synced"]) && entries.allSatisfy { $0.start != nil || $0.text.isEmpty }
            var body = ""
            if sync, let offset = Int(SourceJSON.text(version["offset"])), offset != 0, (-3_600_000...3_600_000).contains(offset) {
                body += "[offset:\(offset)]\n"
            }
            for entry in entries {
                if sync, let ms = entry.start {
                    body += String(format: "[%02d:%02d.%03d]", ms / 60_000, (ms / 1000) % 60, ms % 1000)
                }
                body += entry.text + "\n"
            }
            guard let text = clean(body) else { continue }
            var rank = timed(text) ? 8 : 0
            if ["", "main"].contains(SourceJSON.text(version["kind"])) { rank += 4 }
            if ["es", "spa"].contains(SourceJSON.text(version["lang"]).lowercased()) { rank += 1 }
            if rank > bestRank { best = text; bestRank = rank }
        }
        return best
    }

    static func server(_ track: Track, connection: SourceEndpoint, fetch: SourceFetch) async throws -> String? {
        try connection.check(track)
        if connection.isOndia {
            return decode(try await fetch(connection.request("lyrics", ["id": track.remoteID]), maxBytes))
        }
        do {
            let response = try await connection.json("getLyricsBySongId", ["id": track.remoteID], fetch: fetch)
            let list = response["lyricsList"] as? SourceRow
            let text = structured(SourceJSON.rows(list?["structuredLyrics"]))
            if text != nil || SourceJSON.text(response["type"]).lowercased().contains("nextcloud") { return text }
        } catch let error as SourceIssue where error.methodUnavailable { }
        let response = try await connection.json("getLyrics", ["artist": track.artist, "title": track.title], fetch: fetch)
        guard let lyric = response["lyrics"] as? SourceRow else { return nil }
        for (key, expected) in [("artist", track.artist), ("title", track.title)] {
            let actual = SourceJSON.text(lyric[key])
            if !actual.isEmpty && normalized(actual) != normalized(expected) { return nil }
        }
        return clean(lyric["value"] as? String)
    }

    private static func normalized(_ value: String) -> String {
        value.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "es_ES"))
            .components(separatedBy: .alphanumerics.inverted).joined()
    }

    private static func safeField(_ value: String) -> Bool {
        !value.isEmpty && value.count <= 240 &&
            value.range(of: #"://|[\\@]|^(www\.|/)|\.\./|[\x00-\x1f\x7f]"#, options: [.regularExpression, .caseInsensitive]) == nil &&
            !["", "unknown", "unknownartist", "unknownalbum", "artistadesconocido", "sintitulo"].contains(normalized(value))
    }

    /// Only send musical tags to LRCLIB, never file paths, server IDs, or the user's credentials.
    static func lookup(_ track: Track, fetch: SourceFetch) async -> String? {
        guard safeField(track.title), safeField(track.artist) else { return nil }
        let tags = ["track_name": track.title, "artist_name": track.artist]
        var requests = [(String, [String: String])]()
        if safeField(track.album), (1...999_999).contains(track.duration) {
            var params = tags
            params["album_name"] = track.album
            params["duration"] = String(Int(track.duration.rounded()))
            requests.append(("get", params))
        }
        requests.append(("search", tags))
        var fallback: String?
        for (op, params) in requests {
            guard !Task.isCancelled,
                  let url = URL(string: "https://lrclib.net/api/\(op)?" + SourceEndpoint.form(params)) else { break }
            var req = URLRequest(url: url, timeoutInterval: 12)
            req.setValue("Ondia iOS (https://github.com/ivsuvan/Ondia)", forHTTPHeaderField: "User-Agent")
            do {
                let data = try await fetch(req, 2 * 1024 * 1024)
                let rows = SourceJSON.rows(try JSONSerialization.jsonObject(with: data))
                if let text = best(rows, for: track) {
                    if timed(text) { return text }
                    fallback = fallback ?? text
                }
            } catch SourceIssue.server(404) { continue }
              catch { break }
        }
        return fallback
    }

    static func best(_ rows: [SourceRow], for track: Track) -> String? {
        let title = normalized(track.title), artist = normalized(track.artist), album = normalized(track.album)
        var match: String?
        var bestScore = -Double.infinity
        for row in rows.prefix(100) {
            guard normalized(SourceJSON.text(row["trackName"])) == title,
                  normalized(SourceJSON.text(row["artistName"])) == artist,
                  !SourceJSON.yes(row["instrumental"]),
                  let candidate = clean(row["syncedLyrics"] as? String) ?? clean(row["plainLyrics"] as? String)
            else { continue }
            let duration = Double(SourceJSON.text(row["duration"])) ?? 0
            let delta = track.duration > 0 ? abs(duration - track.duration) : 0
            guard delta <= 3 else { continue }
            let sameAlbum = !album.isEmpty && normalized(SourceJSON.text(row["albumName"])) == album
            let score = (timed(candidate) ? 10.0 : 0.0) + (sameAlbum ? 2 : 0) - delta
            if score > bestScore { match = candidate; bestScore = score }
        }
        return match
    }
}
