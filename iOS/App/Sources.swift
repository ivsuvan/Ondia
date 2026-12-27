import Foundation

/// One actor owns the media stores. Playback, the next few tracks in the queue
/// and an offline session can await the same transfer without writing twice.
actor Sources {
    private let store: SourceStorage
    private var keepCache = true
    private var audioJobs = [String: Task<URL, Error>]()
    private var consumers = [String: Set<UUID>]()
    private var artJobs = [URL: Task<URL?, Never>]()
    private var lyricJobs = [String: Task<String?, Never>]()
    private var lastLookup = [String: Date]()
    private var cacheGeneration = 0
    private var sizeEstimates = [URL: Int64]()

    init() {
        let fm = FileManager.default
        store = SourceStorage(support: fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0],
                              cache: fm.urls(for: .cachesDirectory, in: .userDomainMask)[0],
                              temporary: fm.temporaryDirectory)
        try? fm.removeItem(at: store.session)
    }

    func importFiles(_ urls: [URL]) async throws -> [Track] {
        try await SourceImport.read(urls, into: store)
    }

    func catalog(_ server: Server, password: String) async throws -> [Track] {
        let connection = try SourcePlatform.endpoint(server, password: password)
        var catalog = SourceCatalog(connection: connection, fetch: SourceHTTP.fetch)
        return try await catalog.scan()
    }

    private func demo(_ track: Track, artwork: Bool = false) throws -> URL {
        guard let song = Track.demos.first(where: { $0.id == track.id }),
              let file = Bundle.main.url(forResource: artwork ? "demo" + song.file : song.file,
                                         withExtension: artwork ? "jpg" : "mp3") else { throw SourceIssue.missingFile }
        return file
    }

    /// The direct URL is for immediate use only. Never persist or log it.
    /// Key-based and bearer endpoints require POST or headers, so use the managed download.
    func stream(_ track: Track, server: Server, password: String) async throws -> URL {
        if track.source == "demo" { return try demo(track) }
        if let file = store.audio(track, keepCache: keepCache) { return file }
        guard track.source != "local" else { throw SourceIssue.missingFile }
        let connection = try SourcePlatform.endpoint(server, password: password)
        if connection.permitsDirectStreaming, let url = try connection.audioRequest(track).url { return url }
        return try await audio(track, server: server, password: password, offline: false)
    }

    func audio(_ track: Track, server: Server, password: String, offline: Bool, online: Bool = true) async throws -> URL {
        try Task.checkCancellation()
        if track.source == "demo" { return try demo(track) }
        guard SourceStorage.valid(track) else { throw SourceIssue.missingFile }
        let file: URL
        if let saved = store.audio(track, keepCache: keepCache) {
            file = saved
        } else {
            guard online, track.source != "local" else { throw SourceIssue.missingFile }
            let connection = try SourcePlatform.endpoint(server, password: password)
            try connection.check(track)
            file = try await sharedDownload(track, connection)
        }
        try Task.checkCancellation()
        guard offline, track.source != "local" else { return file }
        let pinned = try store.pin(file)
        if let art = await cover(track, server: server, password: password, online: online) {
            _ = try? store.pin(art, as: track.id + ".jpg")
        }
        try Task.checkCancellation()
        return pinned
    }

    private func sharedDownload(_ track: Track, _ connection: SourceEndpoint) async throws -> URL {
        let id = track.id
        let caller = UUID()
        let task: Task<URL, Error>
        if let existing = audioJobs[id] {
            task = existing
        } else {
            task = Task { try await self.download(track, connection) }
            audioJobs[id] = task
        }
        consumers[id, default: []].insert(caller)
        defer { detach(id, caller) }
        return try await withTaskCancellationHandler {
            try await task.value
        } onCancel: {
            Task { await self.detach(id, caller) }
        }
    }

    private func detach(_ id: String, _ caller: UUID) {
        guard consumers[id]?.remove(caller) != nil, consumers[id]?.isEmpty == true else { return }
        consumers[id] = nil
        audioJobs.removeValue(forKey: id)?.cancel()
    }

    private func download(_ track: Track, _ connection: SourceEndpoint) async throws -> URL {
        let dropped = cacheGeneration
        for transcode in (connection.isOndia ? [false] : [false, true]) {
            let req = try connection.audioRequest(track, transcode: transcode)
            let (tmp, response) = try await SourceHTTP.download(req, limit: 1024 * 1024 * 1024)
            defer { try? FileManager.default.removeItem(at: tmp) }
            try Task.checkCancellation()
            do {
                let ext = try SourceHTTP.audioFormat(response, at: tmp)
                let staged = tmp.appendingPathExtension(ext)
                try FileManager.default.moveItem(at: tmp, to: staged)
                defer { try? FileManager.default.removeItem(at: staged) }
                guard SourcePlatform.readableAudio(staged) else { throw SourceIssue.unsupported }
                // A download that finishes after Clear Cache can still serve the
                // current player, without silently repopulating persistent storage.
                let folder = keepCache && cacheGeneration == dropped ? store.cache : store.session
                try store.prepare(folder)
                let target = folder.appendingPathComponent(track.id + "." + ext)
                if let file = store.lookup(target, touch: true) { return file }
                try FileManager.default.moveItem(at: staged, to: target)
                trim(folder, preserving: target)
                return target
            } catch SourceIssue.unsupported {
                continue
            } catch {
                throw SourceIssue.storage
            }
        }
        throw SourceIssue.unsupported
    }

    private func trim(_ folder: URL, preserving url: URL) {
        let temporary = folder == store.session
        let cap: Int64 = temporary ? 1_073_741_824 : 2_000_000_000
        let added = Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        // Avoid a full directory scan per thumbnail while scrolling a large collection.
        let estimate = sizeEstimates[folder].map { $0 + added } ?? store.bytes(folder)
        if estimate > cap || (temporary && url.pathExtension != "jpg") {
            sizeEstimates[folder] = store.trim(folder, bytes: cap, preserving: url, maxSongs: temporary ? 6 : .max)
        } else { sizeEstimates[folder] = estimate }
    }

    func cover(_ track: Track, server: Server, password: String, online: Bool = true) async -> URL? {
        if track.source == "demo" { return try? demo(track, artwork: true) }
        guard SourceStorage.valid(track) else { return nil }
        if track.source == "local" { return store.lookup(store.artwork.appendingPathComponent(track.id + ".jpg")) }
        if let pinned = store.lookup(store.offline.appendingPathComponent(track.id + ".jpg")) { return pinned }
        guard !track.coverID.isEmpty,
              let connection = try? SourcePlatform.endpoint(server, password: password),
              (try? connection.check(track)) != nil else { return nil }
        let folder = keepCache ? store.cache : store.session
        let url = folder.appendingPathComponent(connection.artworkKey(track.coverID) + ".jpg")
        if let file = store.lookup(url, touch: true) { return file }
        guard online, !Task.isCancelled else { return nil }
        if let pending = artJobs[url] { return await pending.value }
        let generation = cacheGeneration
        let job = Task<URL?, Never> {
            do {
                let req = connection.isOndia
                    ? try connection.request("cover", ["id": track.remoteID])
                    : try connection.request("getCoverArt", ["id": track.coverID, "size": "960"])
                let data = try await SourceHTTP.fetch(req, 8 * 1024 * 1024)
                guard !Task.isCancelled, generation == cacheGeneration, let jpeg = SourcePlatform.thumbnail(data) else { return nil }
                try store.prepare(folder)
                try jpeg.write(to: url, options: .atomic)
                trim(folder, preserving: url)
                return url
            } catch { return nil }
        }
        artJobs[url] = job
        defer { artJobs[url] = nil }
        return await job.value
    }

    func lyrics(_ track: Track, online: Bool, server: Server? = nil, password: String = "") async -> String? {
        guard SourceStorage.valid(track) else { return nil }
        let file = store.lyrics.appendingPathComponent(track.id + ".lrc")
        let current = (try? Data(contentsOf: file)).flatMap(SourceLyrics.decode)
        guard online, !Task.isCancelled, !SourceLyrics.timed(current) else { return current }
        if let pending = lyricJobs[track.id] { return await pending.value }
        if let last = lastLookup[track.id], Date().timeIntervalSince(last) < 15 * 60 { return current }
        let job = Task<String?, Never> {
            var result: String?
            if track.source != "local", let server, let connection = try? SourcePlatform.endpoint(server, password: password) {
                result = try? await SourceLyrics.server(track, connection: connection, fetch: SourceHTTP.fetch)
            }
            if !SourceLyrics.timed(result), let found = await SourceLyrics.lookup(track, fetch: SourceHTTP.fetch) {
                if SourceLyrics.timed(found) || (current == nil && result == nil) { result = found }
            }
            if let result, current == nil || SourceLyrics.timed(result) {
                try? store.prepare(store.lyrics)
                try? Data(result.utf8).write(to: file, options: .atomic)
                return result
            }
            return current
        }
        lyricJobs[track.id] = job
        defer { lyricJobs[track.id] = nil; lastLookup[track.id] = Date() }
        return await job.value
    }

    func setCache(enabled: Bool) {
        guard enabled != keepCache else { return }
        keepCache = enabled
        if !enabled { clearCache() }
    }

    func clearCache() {
        cacheGeneration &+= 1
        sizeEstimates.removeAll()
        try? FileManager.default.removeItem(at: store.cache)
        try? FileManager.default.removeItem(at: store.session)
    }

    func cachedBytes() -> Int64 { store.bytes(store.cache) + store.bytes(store.session) }
    func offlineBytes() -> Int64 { store.bytes(store.offline) }
    func importedBytes() -> Int64 { store.bytes(store.imported) + store.bytes(store.artwork) }
    func lyricBytes() -> Int64 { store.bytes(store.lyrics) }
    func removeOffline(except ids: Set<String>) { store.removeOffline(except: ids) }
}
