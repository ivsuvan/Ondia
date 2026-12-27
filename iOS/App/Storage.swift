import Foundation
import Security

enum Vault {
    private static let query: [String:Any] = [
        kSecClass as String:kSecClassGenericPassword,
        kSecAttrService as String:(Bundle.main.bundleIdentifier ?? "es.ivsu.ondia") + ".keys",
        kSecAttrAccount as String:"Ondia"
    ]

    static func read() throws -> Keys {
        var q = query
        q[kSecReturnData as String] = true
        var item: CFTypeRef?
        let status = SecItemCopyMatching(q as CFDictionary,&item)
        if status == errSecItemNotFound { return [:] }
        guard status == errSecSuccess, let d = item as? Data else { throw Notice("Desbloquea el iPhone para acceder al llavero.") }
        return try JSONDecoder().decode(Keys.self,from:d)
    }

    static func write(_ keys: Keys) throws {
        let v = [kSecValueData as String:try JSONEncoder().encode(keys),
                 kSecAttrAccessible as String:kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly] as [String:Any]
        var status = SecItemUpdate(query as CFDictionary,v as CFDictionary)
        if status == errSecItemNotFound {
            status = SecItemAdd(query.merging(v) { _,b in b } as CFDictionary,nil)
        }
        guard status == errSecSuccess else { throw Notice("No se pudieron guardar las claves en el llavero.") }
    }
}

enum Store {
    static let root = FileManager.default.urls(for:.applicationSupportDirectory,in:.userDomainMask)[0].appendingPathComponent("Ondia")
    static let journal = root.appendingPathComponent("library.json")
    static let trips = root.appendingPathComponent("Sessions")
    static let temp = FileManager.default.temporaryDirectory.appendingPathComponent("OndiaCues")
    static let writer = DispatchQueue(label:"es.ivsu.ondia.library",qos:.utility)

    static func load() throws -> Library {
        try FileManager.default.createDirectory(at:root,withIntermediateDirectories:true)
        try? FileManager.default.removeItem(at:temp)
        try FileManager.default.createDirectory(at:temp,withIntermediateDirectories:true)
        if !FileManager.default.fileExists(atPath:journal.path) { return Library() }
        return try JSONDecoder().decode(Library.self,from:Data(contentsOf:journal))
    }

    static func save(_ value: Library, failure: @escaping () -> Void) {
        writer.async {
            do {
                let d = try JSONEncoder().encode(value)
                try d.write(to:journal,options:[.atomic,.completeFileProtectionUntilFirstUserAuthentication])
            } catch { DispatchQueue.main.async { failure() } }
        }
    }

    static func replace(_ value: Library, keys: Keys) throws {
        let bytes = try JSONEncoder().encode(value)
        let before = try Vault.read()
        try writer.sync {
            try Vault.write(keys)
            do { try bytes.write(to:journal,options:[.atomic,.completeFileProtectionUntilFirstUserAuthentication]) }
            catch {
                try Vault.write(before)
                throw Notice("No se pudo guardar la biblioteca. Se han recuperado las claves anteriores.")
            }
        }
    }

    static func size(_ folder: URL) async -> Int64 {
        await Task.detached(priority:.utility) {
            var total: Int64 = 0
            let files = FileManager.default.enumerator(at:folder,includingPropertiesForKeys:[.fileSizeKey])
            while let f = files?.nextObject() as? URL { total += Int64((try? f.resourceValues(forKeys:[.fileSizeKey]).fileSize) ?? 0) }
            return total
        }.value
    }
}
