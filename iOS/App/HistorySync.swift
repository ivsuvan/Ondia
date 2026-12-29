// SPDX-License-Identifier: GPL-3.0-only
import Combine
import Foundation
import Security

// Acceso exclusivo de esta instalación. El secreto nunca entra en Keys,
// UserDefaults, Library ni sus copias exportables.
private struct HistoryLink: Codable, Sendable {
    let name: String
    let bookmark: Data
    let password: String
}

private enum HistoryVault {
    private static let locked = Notice("No se pudo acceder al llavero de sincronización. Desbloquea el dispositivo y vuelve a intentarlo.")

    private static func query(_ account: String) -> [String:Any] {
        [kSecClass as String:kSecClassGenericPassword,
         kSecAttrService as String:(Bundle.main.bundleIdentifier ?? "es.ivsu.ondia") + ".listening.v1",
         kSecAttrAccount as String:account]
    }

    private static func read(_ account: String) throws -> Data? {
        var request = query(account)
        request[kSecReturnData as String] = true
        var item: CFTypeRef?
        let status = SecItemCopyMatching(request as CFDictionary,&item)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess, let data = item as? Data else { throw locked }
        return data
    }

    private static func store(_ data: Data, account: String) throws {
        let request = query(account)
        let values = [kSecValueData as String:data,
                      kSecAttrAccessible as String:kSecAttrAccessibleWhenUnlockedThisDeviceOnly] as [String:Any]
        var status = SecItemUpdate(request as CFDictionary,values as CFDictionary)
        if status == errSecItemNotFound {
            status = SecItemAdd(request.merging(values) { _,b in b } as CFDictionary,nil)
        }
        guard status == errSecSuccess else { throw locked }
    }

    static func device() throws -> UUID {
        if let data = try read("device") {
            guard let uuid = UUID(uuidString:String(decoding:data,as:UTF8.self)) else { throw locked }
            return uuid
        }
        let id = UUID()
        try store(Data(id.uuidString.lowercased().utf8),account:"device")
        return id
    }

    static func link() throws -> HistoryLink? {
        guard let data = try read("folder") else { return nil }
        return try JSONDecoder().decode(HistoryLink.self,from:data)
    }

    static func store(_ link: HistoryLink) throws {
        try store(JSONEncoder().encode(link),account:"folder")
    }

    static func disconnect() throws {
        let status = SecItemDelete(query("folder") as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else { throw locked }
    }
}

private enum HistoryFolder {
    private static let unavailable = Notice("No se puede acceder a la carpeta. Comprueba en Archivos que sigue disponible.")
    private static let pending = Notice("Faltan archivos por descargar o hay conflictos en iCloud. Revisa la carpeta en Archivos y vuelve a intentarlo.")

    private struct Item: Equatable {
        let file: HistoryExchange.File
        let date: Date?
    }

    private static func contents(_ folder: URL) throws -> [Item] {
        let fm = FileManager.default
        let keys: Set<URLResourceKey> = [.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey,.contentModificationDateKey,
                                        .isUbiquitousItemKey,.ubiquitousItemDownloadingStatusKey,.ubiquitousItemHasUnresolvedConflictsKey]
        var items: [Item] = []
        for url in try fm.contentsOfDirectory(at:folder,includingPropertiesForKeys:nil) {
            let name = url.lastPathComponent
            // Algunos proveedores muestran el marcador oculto hasta descargar el documento.
            if name.hasPrefix("."), name.lowercased().hasSuffix(".icloud"),
               HistoryExchange.matches(String(name.dropFirst().dropLast(7))) { throw pending }
            guard HistoryExchange.matches(name) else { continue }
            let info = try url.resourceValues(forKeys:keys)
            guard info.isSymbolicLink != true else { throw unavailable }
            guard info.ubiquitousItemHasUnresolvedConflicts != true else { throw pending }
            if info.isUbiquitousItem == true, info.ubiquitousItemDownloadingStatus != .current {
                try? fm.startDownloadingUbiquitousItem(at:url)
                throw pending
            }
            guard info.isRegularFile == true, let size = info.fileSize else { throw unavailable }
            items.append(Item(file:.init(name:name,size:size),date:info.contentModificationDate))
        }
        return items.sorted { $0.file.name < $1.file.name }
    }

    private static func exchange(_ folder: URL, password: String, local: [Listen], tracks: [Track]) throws -> [Listen] {
        guard (8...1024).contains(password.utf16.count) else { throw Notice("Usa una contraseña de entre 8 y 1024 caracteres.") }
        let device = try HistoryVault.device()
        let coordinator = NSFileCoordinator(filePresenter:nil)
        var coordinationError: NSError?
        var outcome: Result<[Listen],Error>?
        coordinator.coordinate(writingItemAt:folder,options:[],error:&coordinationError) { directory in
            outcome = Result {
                let initial = try contents(directory)
                let plan = try HistoryExchange.plan(device:device,local:local,tracks:tracks,files:initial.map(\.file)) { item in
                    try Task.checkCancellation()
                    let data = try Backup.openPayload(directory.appendingPathComponent(item.name),password:password)
                    guard data.count + 52 == item.size else { throw pending }
                    return data
                }
                try Task.checkCancellation()
                if let payload = plan.payload {
                    let bytes = try Backup.seal(password:password) { payload }
                    guard try contents(directory) == initial else { throw pending }
                    try Task.checkCancellation()
                    try bytes.write(to:directory.appendingPathComponent(plan.name),options:.atomic)
                }
                return plan.rows
            }
        }
        guard coordinationError == nil, let outcome else { throw unavailable }
        return try outcome.get()
    }

    static func connect(folder: URL, password: String, local: [Listen], tracks: [Track]) throws -> [Listen] {
        guard folder.isFileURL, folder.startAccessingSecurityScopedResource() else { throw unavailable }
        defer { folder.stopAccessingSecurityScopedResource() }
        let bookmark = try folder.bookmarkData(options:.minimalBookmark,includingResourceValuesForKeys:nil,relativeTo:nil)
        let rows = try exchange(folder,password:password,local:local,tracks:tracks)
        try HistoryVault.store(HistoryLink(name:folder.lastPathComponent,bookmark:bookmark,password:password))
        return rows
    }

    static func update(local: [Listen], tracks: [Track]) throws -> [Listen] {
        guard let link = try HistoryVault.link() else { throw unavailable }
        var stale = false
        let folder = try URL(resolvingBookmarkData:link.bookmark,bookmarkDataIsStale:&stale)
        guard !stale, folder.isFileURL, folder.startAccessingSecurityScopedResource() else { throw unavailable }
        defer { folder.stopAccessingSecurityScopedResource() }
        return try exchange(folder,password:link.password,local:local,tracks:tracks)
    }
}

@MainActor final class HistorySync: ObservableObject {
    static let shared = HistorySync()
    @Published private(set) var folder: String?
    @Published private(set) var busy = false
    @Published private(set) var lastSync: Date?
    @Published private(set) var errorText: String?
    @Published private(set) var loaded = false

    private init() {}

    func load() async {
        guard !busy, !loaded else { return }
        busy = true
        defer { busy = false }
        do {
            folder = try await Task.detached(priority:.utility) { try HistoryVault.link()?.name }.value
            loaded = true
            errorText = nil
        } catch { failure(error) }
    }

    func automatic(_ radio: Radio) async {
        await load()
        guard folder != nil, !Task.isCancelled else { return }
        await sync(radio)
    }

    func sync(_ radio: Radio, selection: URL? = nil, password: String = "") async {
        guard loaded, !busy, selection != nil || folder != nil else { return }
        guard radio.canSyncHistory else {
            errorText = "No se ha podido abrir la biblioteca local. El historial de la carpeta se conserva intacto."
            return
        }
        busy = true
        defer { busy = false }
        let rows = radio.history
        let tracks = radio.db.tracks
        let task = Task.detached(priority:.utility) { () throws -> [Listen]? in
            try Task.checkCancellation()
            let combined: [Listen]
            if let selection {
                combined = try HistoryFolder.connect(folder:selection,password:password,local:rows,tracks:tracks)
            } else {
                combined = try HistoryFolder.update(local:rows,tracks:tracks)
            }
            return combined == rows ? nil : combined
        }
        do {
            let merged = try await withTaskCancellationHandler(operation:{ try await task.value },onCancel:{ task.cancel() })
            if let selection { folder = selection.lastPathComponent }
            // La escucha en curso puede haber avanzado desde que empezó la lectura.
            if let merged { radio.mergeHistory(merged) }
            lastSync = Date()
            errorText = nil
        } catch is CancellationError {
            return
        } catch { failure(error) }
    }

    func disconnect() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            try await Task.detached(priority:.utility) { try HistoryVault.disconnect() }.value
            folder = nil
            lastSync = nil
            loaded = true
            errorText = nil
        } catch { failure(error) }
    }

    private func failure(_ error: Error) {
        errorText = (error as? Notice)?.text ?? "No se ha podido sincronizar. Comprueba el acceso a la carpeta y el espacio disponible."
    }
}
