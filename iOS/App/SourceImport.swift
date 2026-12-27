import AVFoundation
import CryptoKit
import Foundation
import ImageIO
import UniformTypeIdentifiers

enum SourcePlatform {
    static func hex<S: Sequence>(_ bytes: S) -> String where S.Element == UInt8 {
        bytes.map { String(format: "%02x", $0) }.joined()
    }

    static func endpoint(_ server: Server, password: String) throws -> SourceEndpoint {
        try SourceEndpoint(server, password: password, fingerprint: { string in
            hex(SHA256.hash(data: Data(string.utf8)).prefix(16))
        }, challenge: { secret in
            let salt = hex((0..<16).map { _ in UInt8.random(in: .min ... .max) })
            // Classic Subsonic specifies this challenge. No password is put in the URL.
            let token = Insecure.MD5.hash(data: Data((secret + salt).utf8))
            return (salt, hex(token))
        })
    }

    static func readableAudio(_ url: URL) -> Bool {
        guard let file = try? AVAudioFile(forReading: url) else { return false }
        return file.length > 0 && file.processingFormat.channelCount > 0
    }

    /// Downsample at decode time. Store JPEGs without the original image's metadata.
    static func thumbnail(_ data: Data) -> Data? {
        guard data.count <= 16 * 1024 * 1024,
              let source = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 960
        ]
        let output = NSMutableData()
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
              let destination = CGImageDestinationCreateWithData(output, UTType.jpeg.identifier as CFString, 1, nil)
        else { return nil }
        CGImageDestinationAddImage(destination, image, [kCGImageDestinationLossyCompressionQuality: 0.88] as CFDictionary)
        return CGImageDestinationFinalize(destination) ? output as Data : nil
    }
}

enum SourceImport {
    private static let fm = FileManager.default
    private static let keys: Set<URLResourceKey> = [.isRegularFileKey, .isDirectoryKey, .isSymbolicLinkKey]
    private static func key(_ url: URL) -> String { url.lastPathComponent.precomposedStringWithCanonicalMapping.lowercased() }

    static func read(_ urls: [URL], into store: SourceStorage) async throws -> [Track] {
        try store.prepare(store.imported)
        try store.prepare(store.artwork)
        try store.prepare(store.lyrics)
        var tracks = [Track]()
        var ids = Set<String>()
        var lastFailure: SourceIssue = .unsupported
        let folders = Dictionary(grouping: urls.filter(\.isFileURL), by: { $0.deletingLastPathComponent() })
        // A selected file grants access to that file alone. Siblings are considered
        // only if selected explicitly or found inside a folder chosen by the user.
        for selected in folders.values {
            var queue = [selected]
            var opened = [URL]()
            defer { for url in opened { url.stopAccessingSecurityScopedResource() } }
            for url in selected where url.startAccessingSecurityScopedResource() { opened.append(url) }
            while let entries = queue.popLast() {
                try Task.checkCancellation()
                var songs = [URL]()
                var sidecars = [String: URL]()
                for url in entries {
                    guard let info = try? url.resourceValues(forKeys: keys), info.isSymbolicLink != true else { continue }
                    if info.isDirectory == true {
                        if let children = try? fm.contentsOfDirectory(at: url, includingPropertiesForKeys: Array(keys),
                                                                     options: [.skipsHiddenFiles, .skipsPackageDescendants]) {
                            queue.append(children)
                        } else { lastFailure = .missingFile }
                    } else if info.isRegularFile == true {
                        if SourceStorage.formats.contains(url.pathExtension.lowercased()) { songs.append(url) }
                        else { sidecars[key(url)] = url }
                    }
                }
                songs.sort { $0.lastPathComponent.localizedStandardCompare($1.lastPathComponent) == .orderedAscending }
                for song in songs {
                    try Task.checkCancellation()
                    do {
                        let track = try await ingest(song, sidecars: sidecars, store: store)
                        if ids.insert(track.id).inserted { tracks.append(track) }
                    } catch is CancellationError { throw CancellationError() }
                      catch let issue as SourceIssue { lastFailure = issue }
                      catch { lastFailure = .missingFile }
                }
            }
        }
        guard !tracks.isEmpty else { throw lastFailure }
        return tracks
    }

    /// NSFileCoordinator asks File Provider to materialize cloud-backed documents.
    private static func coordinated<T>(_ url: URL, read: (URL) throws -> T) throws -> T {
        var result: Result<T, Error>?
        var error: NSError?
        NSFileCoordinator(filePresenter: nil).coordinate(readingItemAt: url, options: .withoutChanges, error: &error) { file in
            result = Result {
                let info = try file.resourceValues(forKeys: keys)
                guard info.isRegularFile == true, info.isSymbolicLink != true else { throw SourceIssue.missingFile }
                return try read(file)
            }
        }
        guard let result, error == nil else { throw SourceIssue.missingFile }
        return try result.get()
    }

    private static func copy(_ input: URL, into staged: URL) throws -> String {
        try coordinated(input) { source in
            let reader = try FileHandle(forReadingFrom: source)
            defer { try? reader.close() }
            guard fm.createFile(atPath: staged.path, contents: nil) else { throw SourceIssue.storage }
            let writer = try FileHandle(forWritingTo: staged)
            defer { try? writer.close() }
            var hash = SHA256()
            while let block = try reader.read(upToCount: 512 * 1024), !block.isEmpty {
                try Task.checkCancellation()
                hash.update(data: block)
                do { try writer.write(contentsOf: block) } catch { throw SourceIssue.storage }
            }
            return "l" + SourcePlatform.hex(hash.finalize().prefix(16))
        }
    }

    private static func sidecar(_ url: URL?, limit: Int) -> Data? {
        guard let url else { return nil }
        return try? coordinated(url) { file -> Data in
            let reader = try FileHandle(forReadingFrom: file)
            defer { try? reader.close() }
            guard let data = try reader.read(upToCount: limit + 1), data.count <= limit else { throw SourceIssue.tooLarge }
            return data
        }
    }

    private static func ingest(_ input: URL, sidecars: [String: URL], store: SourceStorage) async throws -> Track {
        let ext = input.pathExtension.lowercased()
        let staged = store.imported.appendingPathComponent("." + UUID().uuidString + "." + ext)
        defer { try? fm.removeItem(at: staged) }
        let id = try copy(input, into: staged)
        guard SourcePlatform.readableAudio(staged) else { throw SourceIssue.unsupported }
        let asset = AVURLAsset(url: staged)
        let duration = (try? await asset.load(.duration))?.seconds ?? 0
        let common = (try? await asset.load(.commonMetadata)) ?? []
        let tags = (try? await asset.load(.metadata)) ?? []
        func label(_ items: [AVMetadataItem], _ identifiers: Set<AVMetadataIdentifier>, fallback: String = "") async -> String {
            for item in items {
                guard let identifier = item.identifier, identifiers.contains(identifier),
                      let text = try? await item.load(.stringValue) else { continue }
                let clean = SourceJSON.label(text)
                if !clean.isEmpty { return clean }
            }
            return fallback
        }
        let stem = input.deletingPathExtension().lastPathComponent
        let basename = key(input.deletingPathExtension())
        let title = await label(common, [.commonIdentifierTitle], fallback: String(stem.prefix(400)))
        let artist = await label(common, [.commonIdentifierArtist, .commonIdentifierAuthor], fallback: "Artista desconocido")
        let album = await label(common, [.commonIdentifierAlbumName])
        let genre = await label(tags, [.id3MetadataContentType, .iTunesMetadataUserGenre, .quickTimeMetadataGenre, .quickTimeUserDataGenre])
        try Task.checkCancellation()

        var art: Data?
        if let item = common.first(where: { $0.identifier == .commonIdentifierArtwork }),
           let picture = try? await item.load(.dataValue) { art = SourcePlatform.thumbnail(picture) }
        if art == nil {
            for name in [basename, "cover", "folder", "front", "portada", "albumart"] {
                let url = ["jpg", "jpeg", "png", "webp", "heic"].compactMap { sidecars[name + "." + $0] }.first
                if let image = sidecar(url, limit: 16 * 1024 * 1024), let jpeg = SourcePlatform.thumbnail(image) {
                    art = jpeg
                    break
                }
            }
        }
        let embedded = SourceLyrics.clean(try? await asset.load(.lyrics))
        let fileText = sidecar(sidecars[basename + ".lrc"] ?? sidecars[basename + ".txt"], limit: SourceLyrics.maxBytes)
            .flatMap(SourceLyrics.decode)
        let text = SourceLyrics.timed(embedded) && !SourceLyrics.timed(fileText) ? embedded : fileText ?? embedded
        try Task.checkCancellation()
        let name = id + "." + ext
        let target = store.imported.appendingPathComponent(name)
        if store.lookup(target) == nil {
            do { try fm.moveItem(at: staged, to: target) }
            catch { throw SourceIssue.storage }
        }
        if let art { try? art.write(to: store.artwork.appendingPathComponent(id + ".jpg"), options: .atomic) }
        if let text {
            let lyricFile = store.lyrics.appendingPathComponent(id + ".lrc")
            if SourceLyrics.timed(text) || store.lookup(lyricFile) == nil { try? Data(text.utf8).write(to: lyricFile, options: .atomic) }
        }
        return Track(id: id, title: title, artist: artist, album: album, genre: genre,
                     duration: duration.isFinite && duration > 0 ? duration : 0, file: name, coverID: art == nil ? "" : id)
    }
}
