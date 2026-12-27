import Foundation
@main struct Exchange {
    static func main() async throws {
        let folder = URL(fileURLWithPath:CommandLine.arguments[1],isDirectory:true)
        let password = "Una prueba con acento á 🪩"
        let producer = CommandLine.arguments[2]
        let (db, secrets) = try await Backup.read(folder.appendingPathComponent(producer+".ondia"),password:password)
        precondition(db.favorites.count == 2 && db.shelves.first?.ids.count == 3)
        precondition(db.queue.count == 3 && db.index == 1 && db.second == 17.298)
        precondition(secrets["eleven"] == "ficticia-eleven" && secrets["gemini"] == "ficticia-gemini")
        precondition(db.server.url.contains(":8443") && secrets["server"] == "ficticia-subsonic")
        precondition(RemoteAccess.secondary(secrets)?.url == "https://example.org/radio")
        precondition(db.pending.contains(where: { $0.remoteID == "album/5" }))
        if producer == "mac" {
            let path = try await Backup.export(db,keys:secrets,password:password)
            defer { try? FileManager.default.removeItem(at:path) }
            try FileManager.default.copyItem(at:path,to:folder.appendingPathComponent("ios.ondia"))
        }
        print("OK · \(producer) → iOS")
    }
}
