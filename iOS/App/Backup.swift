import Foundation
import CryptoKit
import Security

/// ONDIABK v1, igual que BackupCodec.java y backup-codec.cjs.
/// Cabecera autenticada = firma y versión (8), sal (16), nonce (12).
/// Solo los bytes cifrados se escriben en el archivo que se comparte.
enum Backup {
    private static let magic = Data("ONDIABK\u{1}".utf8)
    private static let limit = 32 * 1024 * 1024
    private static let invalid = Notice("Contraseña incorrecta o copia dañada.")

    private static func derive(_ password: String, salt: Data) throws -> SymmetricKey {
        guard (8...1024).contains(password.utf16.count) else {
            throw Notice("Usa una contraseña de entre 8 y 1024 caracteres.")
        }
        let count = password.utf8.count
        var output = [UInt8](repeating: 0, count: 32)
        defer { for i in output.indices { output[i] = 0 } }
        let saltBytes = [UInt8](salt)
        let status = password.withCString { text in
            CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), text, count, saltBytes, saltBytes.count,
                                  CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), 600_000, &output, 32)
        }
        guard status == kCCSuccess else { throw Notice("No se pudo preparar la clave de la copia.") }
        return SymmetricKey(data: output)
    }

    // La copia y el historial usan la misma envoltura autenticada. El llamante
    // elige el tipo de contenido y coordina el acceso a la URL correspondiente.
    static func seal(password: String, payload: () throws -> Data) throws -> Data {
        var salt = [UInt8](repeating: 0, count: 16)
        guard SecRandomCopyBytes(kSecRandomDefault, 16, &salt) == errSecSuccess else {
            throw Notice("No se pudo crear la copia.")
        }
        let key = try derive(password, salt: Data(salt))
        let nonce = AES.GCM.Nonce()
        let header = magic + Data(salt) + nonce.withUnsafeBytes { Data($0) }
        var plain = try payload()
        defer { plain.resetBytes(in:plain.indices) }
        guard plain.count <= limit - 52 else { throw Notice("La copia supera los 32 MB.") }
        let box = try AES.GCM.seal(plain, using: key, nonce: nonce, authenticating: header)
        return header + box.ciphertext + box.tag
    }

    static func openPayload(_ url: URL, password: String) throws -> Data {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        guard try handle.seekToEnd() <= UInt64(limit) else { throw Notice("La copia supera los 32 MB.") }
        try handle.seek(toOffset: 0)
        guard let data = try handle.read(upToCount: limit + 1), data.count <= limit,
              data.count > 52, data.starts(with: magic) else {
            throw Notice("Este archivo no es una copia válida de Ondia.")
        }
        let key = try derive(password, salt: data.subdata(in: 8..<24))
        do {
            let box = try AES.GCM.SealedBox(combined: data.dropFirst(24))
            return try AES.GCM.open(box, using: key, authenticating: data.prefix(36))
        } catch { throw invalid }
    }

    static func export(_ db: Library, keys: Keys, password: String) async throws -> URL {
        try await Task.detached(priority: .userInitiated) {
            let encrypted = try seal(password:password) { try BackupPayload.encode(db,keys:keys) }
            let url = FileManager.default.temporaryDirectory
                .appendingPathComponent("Ondia-\(UUID().uuidString).ondia")
            var options: Data.WritingOptions = [.atomic]
            #if os(iOS)
            options.insert(.completeFileProtection)
            #endif
            try encrypted.write(to: url, options: options)
            return url
        }.value
    }

    static func read(_ url: URL, password: String) async throws -> (Library, Keys) {
        try await Task.detached(priority: .userInitiated) {
            guard url.isFileURL else { throw invalid }
            let granted = url.startAccessingSecurityScopedResource()
            defer { if granted { url.stopAccessingSecurityScopedResource() } }
            var plain = try openPayload(url,password:password)
            defer { plain.resetBytes(in:plain.indices) }
            return try BackupPayload.decode(plain)
        }.value
    }
}
