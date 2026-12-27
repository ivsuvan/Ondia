import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Error messages never contain URLs, server replies, file paths or credentials.
enum SourceIssue: LocalizedError, Equatable {
    case address, credentials, connection, wrongAccount, incomplete, empty, unsupported
    case missingFile, storage, tooLarge, server(Int)

    var errorDescription: String? {
        switch self {
        case .address: return "Usa la URL HTTPS del servidor, con el puerto si lo necesitas y sin claves ni parámetros."
        case .credentials, .server(10), .server(40...44), .server(401), .server(403):
            return "Acceso rechazado. Comprueba el tipo de servidor, el usuario y la clave."
        case .connection: return "No se pudo conectar. Comprueba la red, la dirección y el certificado del servidor."
        case .wrongAccount: return "Esta canción pertenece a otra conexión. Vuelve a sincronizar la biblioteca."
        case .incomplete: return "La respuesta del servidor está incompleta. Se conserva la biblioteca anterior."
        case .empty: return "No hay canciones disponibles. Revisa los permisos y la indexación del servidor."
        case .unsupported: return "No se pudo leer el audio. Comprueba el formato o la transcodificación del servidor."
        case .missingFile: return "No se pudo abrir el archivo. Vuelve a importarlo desde Archivos."
        case .storage: return "No se pudo guardar el archivo. Comprueba el espacio disponible."
        case .tooLarge: return "La respuesta del servidor es demasiado grande."
        case .server(300...399): return "El servidor redirige la petición. Introduce directamente la URL de destino."
        case .server(let code): return "El servidor devolvió un error (\(code)). Comprueba la dirección y el tipo de conexión."
        }
    }

    var methodUnavailable: Bool {
        guard case .server(let code) = self else { return false }
        return [0, 10, 20, 30, 50, 60, 70, 404, 405, 501].contains(code)
    }
}

/// A connection lives only for the lifetime of a request or a catalogue refresh.
/// The caller provides the platform implementations of SHA256 (first 16 bytes, hex)
/// and of the salted Subsonic challenge. Neither secrets nor signed URLs enter Track.
struct SourceEndpoint {
    typealias Fingerprint = @Sendable (String) -> String
    typealias Challenge = @Sendable (String) -> (salt: String, token: String)
    private let base: URL
    private let kind: String
    private let user: String
    private let secret: String
    private let scope: String
    private let digest: Fingerprint
    private let challenge: Challenge
    var isOndia: Bool { kind == "ondia" }
    var permitsDirectStreaming: Bool { kind == "subsonic" }

    init(_ server: Server, password: String, fingerprint: @escaping Fingerprint, challenge: @escaping Challenge) throws {
        kind = server.kind
        digest = fingerprint
        self.challenge = challenge
        base = try Self.address(server.url, ondia: kind == "ondia")
        user = ["music", "subsonic"].contains(kind) ? server.username.trimmingCharacters(in: .whitespacesAndNewlines) : ""
        secret = kind == "subsonic" ? password : password.trimmingCharacters(in: .whitespacesAndNewlines)
        guard ["key", "music", "subsonic", "ondia"].contains(kind),
              !user.isEmpty || ["key", "ondia"].contains(kind),
              !secret.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              user.count <= 512, secret.count <= 2048,
              (secret + user).rangeOfCharacter(from: .controlCharacters) == nil,
              kind != "ondia" || secret.utf8.allSatisfy({ (33...126).contains($0) })
        else { throw SourceIssue.credentials }
        // Keep identifiers stable when a named user changes password.
        scope = fingerprint(base.absoluteString + (user.isEmpty ? "\nkey\n" + secret : "\nuser\n" + user))
    }

    static func address(_ raw: String, ondia: Bool) throws -> URL {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let full = value.contains("://") ? value : "https://" + value
        let authority = full.dropFirst(8).prefix { $0 != "/" }
        guard !value.isEmpty, value.count <= 1600,
              value.range(of: #"[?#\\\x00-\x20\x7f]|%(?:2f|5c)"#, options: [.regularExpression, .caseInsensitive]) == nil,
              let decoded = value.removingPercentEncoding,
              decoded.rangeOfCharacter(from: .controlCharacters) == nil,
              !decoded.split(separator: "/").contains(where: { $0 == "." || $0 == ".." }),
              var parts = URLComponents(string: full),
              parts.scheme?.lowercased() == "https", let host = parts.host, !host.isEmpty,
              parts.user == nil, parts.password == nil, parts.query == nil, parts.fragment == nil,
              !authority.contains(":") || authority.hasSuffix("]") || parts.port != nil,
              (1...65535).contains(parts.port ?? 443) else { throw SourceIssue.address }
        parts.scheme = "https"
        parts.host = host.lowercased()
        if parts.port == 443 { parts.port = nil }
        var path = parts.percentEncodedPath
        while path.hasSuffix("/") { path.removeLast() }
        let suffix = ondia ? #"/v1$"# : #"/rest(?:/ping(?:\.view)?)?$"#
        parts.percentEncodedPath = path.replacingOccurrences(of: suffix, with: "", options: [.regularExpression, .caseInsensitive])
        guard let url = parts.url else { throw SourceIssue.address }
        return url
    }

    func trackID(_ id: String) -> String { (isOndia ? "r" : "s") + digest(scope + "\n" + id) }
    func artworkKey(_ id: String) -> String { digest(scope + "\nart\n" + id) }

    func check(_ track: Track) throws {
        guard track.source == (isOndia ? "ondia" : "subsonic"),
              Self.validID(track.remoteID, ondia: isOndia),
              track.id == trackID(track.remoteID) else { throw SourceIssue.wrongAccount }
    }

    static func validID(_ id: String, ondia: Bool) -> Bool {
        if ondia { return id.range(of: #"^[a-zA-Z0-9_-]{1,128}\z"#, options: .regularExpression) != nil }
        return !id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
            id.count <= 1024 && id.rangeOfCharacter(from: .controlCharacters) == nil
    }

    static func form(_ fields: [String: String]) -> String {
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        func encode(_ value: String) -> String { value.addingPercentEncoding(withAllowedCharacters: allowed) ?? "" }
        return fields.sorted { $0.key < $1.key }.map { encode($0.key) + "=" + encode($0.value) }.joined(separator: "&")
    }

    func request(_ method: String, _ parameters: [String: String] = [:]) throws -> URLRequest {
        // Only internal method names enter the path. Ondia IDs are validated separately.
        guard method.range(of: #"^[a-zA-Z0-9]+\z"#, options: .regularExpression) != nil else { throw SourceIssue.address }
        var req: URLRequest
        if isOndia {
            var url = base.appendingPathComponent("v1").appendingPathComponent(method)
            if let id = parameters["id"] {
                guard Self.validID(id, ondia: true) else { throw SourceIssue.incomplete }
                url.appendPathComponent(id)
            }
            req = URLRequest(url: url)
            req.setValue("Bearer " + secret, forHTTPHeaderField: "Authorization")
        } else {
            let url = base.appendingPathComponent("rest").appendingPathComponent(method + ".view")
            var fields = parameters
            fields["v"] = "1.16.1"
            fields["c"] = "Ondia"
            fields["f"] = "json"
            if kind == "key" {
                fields["apiKey"] = secret
            } else {
                fields["u"] = user
                if kind == "music" {
                    fields["p"] = "enc:" + secret.utf8.map { String(format: "%02x", $0) }.joined()
                } else {
                    let pair = challenge(secret)
                    fields["t"] = pair.token
                    fields["s"] = pair.salt
                }
            }
            if permitsDirectStreaming {
                var components = URLComponents(url: url, resolvingAgainstBaseURL: false)
                components?.percentEncodedQuery = Self.form(fields)
                guard let target = components?.url else { throw SourceIssue.address }
                req = URLRequest(url: target)
            } else {
                // Both Nextcloud variants transport API keys only in the POST body.
                req = URLRequest(url: url)
                req.httpMethod = "POST"
                req.setValue("application/x-www-form-urlencoded; charset=UTF-8", forHTTPHeaderField: "Content-Type")
                req.httpBody = Data(Self.form(fields).utf8)
            }
        }
        req.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        req.setValue("Ondia (iOS)", forHTTPHeaderField: "User-Agent")
        return req
    }

    func audioRequest(_ track: Track, transcode: Bool = false) throws -> URLRequest {
        try check(track)
        if isOndia { return try request("audio", ["id": track.remoteID]) }
        return try request("stream", ["id": track.remoteID, "format": transcode ? "mp3" : "raw"])
    }
}
