import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Never forward the Subsonic query, Nextcloud POST body or bearer token on redirects.
private final class TransferPolicy: NSObject, URLSessionDownloadDelegate {
    private let limit: Int64
    init(_ limit: Int) { self.limit = Int64(limit) }

    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
                    completionHandler: @escaping @Sendable (URLRequest?) -> Void) {
        completionHandler(nil)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask,
                    didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        if totalBytesWritten > limit || totalBytesExpectedToWrite > limit { downloadTask.cancel() }
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        // URLSession.download(for:delegate:) owns the temporary file and hands it to the caller.
    }
}

enum SourceHTTP {
    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 25
        config.timeoutIntervalForResource = 15 * 60
        config.httpMaximumConnectionsPerHost = 5
        return URLSession(configuration: config)
    }()

    static func download(_ request: URLRequest, limit: Int) async throws -> (URL, URLResponse) {
        try Task.checkCancellation()
        guard request.url?.scheme == "https" else { throw SourceIssue.address }
        let tmp: URL, response: URLResponse
        do {
            (tmp, response) = try await session.download(for: request, delegate: TransferPolicy(limit))
        } catch {
            if Task.isCancelled { throw CancellationError() }
            if (error as? URLError)?.code == .cancelled { throw SourceIssue.tooLarge }
            throw SourceIssue.connection
        }
        do {
            try Task.checkCancellation()
            guard let http = response as? HTTPURLResponse else { throw SourceIssue.connection }
            guard http.statusCode == 200 else { throw SourceIssue.server(http.statusCode) }
            let size = try tmp.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
            guard size <= limit else { throw SourceIssue.tooLarge }
            guard size > 0 else { throw SourceIssue.incomplete }
            return (tmp, response)
        } catch {
            try? FileManager.default.removeItem(at: tmp)
            throw (error as? SourceIssue) ?? SourceIssue.connection
        }
    }

    static let fetch: SourceFetch = { request, limit in
        let (file, _) = try await download(request, limit: limit)
        defer { try? FileManager.default.removeItem(at: file) }
        guard let data = try? Data(contentsOf: file) else { throw SourceIssue.storage }
        return data
    }

    static func audioFormat(_ response: URLResponse, at file: URL) throws -> String {
        let mime = response.mimeType?.lowercased() ?? ""
        guard mime.hasPrefix("audio/") || ["", "application/octet-stream", "binary/octet-stream", "video/mp4"].contains(mime)
        else { throw SourceIssue.unsupported }
        let handle = try FileHandle(forReadingFrom: file)
        defer { try? handle.close() }
        let bytes = try handle.read(upToCount: 16) ?? Data()
        if bytes.starts(with: "fLaC".utf8) { return "flac" }
        if bytes.starts(with: "RIFF".utf8) { return "wav" }
        if bytes.starts(with: "FORM".utf8) { return "aiff" }
        if bytes.starts(with: "caff".utf8) { return "caf" }
        if bytes.dropFirst(4).starts(with: "ftyp".utf8) { return "m4a" }
        if bytes.starts(with: "ID3".utf8) { return "mp3" }
        let ext = ((response.suggestedFilename ?? "") as NSString).pathExtension.lowercased()
        if SourceStorage.formats.contains(ext) { return ext }
        switch mime {
        case "audio/aac", "audio/aacp": return "aac"
        case "audio/mp4", "audio/x-m4a", "video/mp4": return "m4a"
        case "audio/flac", "audio/x-flac": return "flac"
        default: return "mp3"
        }
    }
}
