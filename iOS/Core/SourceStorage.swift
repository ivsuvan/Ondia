import Foundation

/// All paths inside the sandbox are derived from locally computed opaque IDs.
/// A restored library never gets to supply directories or absolute paths.
struct SourceStorage: Sendable {
    let imported: URL
    let artwork: URL
    let lyrics: URL
    let offline: URL
    let cache: URL
    let session: URL

    static let formats = ["mp3", "m4a", "flac", "wav", "aac", "aiff", "aif", "caf", "mp4", "m4b", "wave", "alac"]
    private var fm: FileManager { FileManager.default }

    init(support: URL, cache: URL, temporary: URL) {
        let media = support.appendingPathComponent("Ondia/Media", isDirectory: true)
        imported = media.appendingPathComponent("Imports", isDirectory: true)
        artwork = media.appendingPathComponent("Artwork", isDirectory: true)
        lyrics = media.appendingPathComponent("Lyrics", isDirectory: true)
        offline = media.appendingPathComponent("Offline", isDirectory: true)
        self.cache = cache.appendingPathComponent("Ondia/Media", isDirectory: true)
        session = temporary.appendingPathComponent("OndiaPlayback", isDirectory: true)
    }

    static func valid(_ track: Track) -> Bool {
        guard track.id.utf8.count == 33, track.id.dropFirst().utf8.allSatisfy({
            (48...57).contains($0) || (97...102).contains($0)
        }) else { return false }
        switch track.source {
        case "local": return track.id.hasPrefix("l") && formats.contains { track.file == track.id + "." + $0 }
        case "subsonic": return track.id.hasPrefix("s")
        case "ondia": return track.id.hasPrefix("r")
        default: return false
        }
    }

    func prepare(_ folder: URL) throws {
        do {
            try fm.createDirectory(at: folder, withIntermediateDirectories: true)
            #if os(iOS)
            // Redownloadable media must not inflate iCloud device backups.
            if [offline, artwork].contains(folder) {
                var url = folder
                var values = URLResourceValues()
                values.isExcludedFromBackup = true
                try url.setResourceValues(values)
            }
            #endif
        } catch { throw SourceIssue.storage }
    }

    func files(in folder: URL) -> [URL] {
        (try? fm.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.fileSizeKey, .contentModificationDateKey],
                                     options: [.skipsHiddenFiles])) ?? []
    }

    func bytes(_ folder: URL) -> Int64 {
        files(in: folder).reduce(0) { total, url in
            total + Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        }
    }

    func lookup(_ url: URL, touch: Bool = false) -> URL? {
        guard fm.fileExists(atPath: url.path) else { return nil }
        if touch { try? fm.setAttributes([.modificationDate: Date()], ofItemAtPath: url.path) }
        return url
    }

    func audio(_ track: Track, keepCache: Bool) -> URL? {
        guard Self.valid(track) else { return nil }
        if track.source == "local" { return lookup(imported.appendingPathComponent(track.file)) }
        for directory in [offline, keepCache ? cache : session] {
            for format in Self.formats {
                let url = directory.appendingPathComponent(track.id + "." + format)
                if let file = lookup(url, touch: directory != offline) { return file }
            }
        }
        return nil
    }

    func pin(_ url: URL, as name: String? = nil) throws -> URL {
        if url.deletingLastPathComponent() == offline { return url }
        try prepare(offline)
        let target = offline.appendingPathComponent(name ?? url.lastPathComponent)
        if let file = lookup(target) { return file }
        // Copy via a sibling first to ensure interrupted downloads do not appear in offline sessions.
        let staged = offline.appendingPathComponent("." + UUID().uuidString)
        defer { try? fm.removeItem(at: staged) }
        do {
            try fm.copyItem(at: url, to: staged)
            try fm.moveItem(at: staged, to: target)
            return target
        } catch { throw SourceIssue.storage }
    }

    func removeOffline(except ids: Set<String>) {
        for url in files(in: offline) where !ids.contains(url.deletingPathExtension().lastPathComponent) {
            try? fm.removeItem(at: url)
        }
    }

    @discardableResult
    func trim(_ folder: URL, bytes limit: Int64, preserving protected: URL?, maxSongs: Int = .max) -> Int64 {
        var total: Int64 = 0, count = 0
        let entries = files(in: folder).compactMap { url -> (URL, Date, Int64, Bool)? in
            guard let meta = try? url.resourceValues(forKeys: [.contentModificationDateKey, .fileSizeKey]) else { return nil }
            let size = Int64(meta.fileSize ?? 0)
            let song = Self.formats.contains(url.pathExtension)
            total += size
            if song { count += 1 }
            return (url, meta.contentModificationDate ?? .distantPast, size, song)
        }
        guard total > limit || count > maxSongs else { return total }
        for (url, _, size, song) in entries.sorted(by: { $0.1 < $1.1 }) {
            if let protected, url.lastPathComponent == protected.lastPathComponent,
               url.resolvingSymlinksInPath() == protected.resolvingSymlinksInPath() { continue }
            guard total > limit || count > maxSongs else { break }
            if total <= limit && !song { continue }
            do {
                try fm.removeItem(at: url)
                if song { count -= 1 }
                total -= size
            } catch { continue }
        }
        return total
    }
}
