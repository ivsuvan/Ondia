// SPDX-License-Identifier: GPL-3.0-only
// Solo para el simulador temporal de Ver-disenos.command. No lee la biblioteca.
import Foundation

@main struct SkinFixtures {
    static func main() throws {
        let themes = ["Ondia","Surco","Pulso","Prisma","Cinta","Cyberpunk","Brisa","8 bits","Linde","Winamp","iPod Classic"]
        let args = CommandLine.arguments
        guard args.count == 3, ["Oscuro","Claro"].contains(args[2]) else {
            throw Notice("Indica la carpeta temporal y el aspecto.")
        }
        let folder = URL(fileURLWithPath:args[1],isDirectory:true)
        var sample = Library()
        sample.cloudAllowed = false
        sample.tracks = Track.demos
        sample.queue = sample.tracks.map(\.id)
        // La escena oscura enseña los dos lados de la cola sin depender del bucle.
        sample.index = args[2] == "Oscuro" ? 1 : 0
        sample.settings.appearance = args[2]
        sample.settings.loop = 1
        sample.settings.dj = false
        sample.second = args[2] == "Oscuro" ? 18 : 31
        for (i,name) in themes.enumerated() {
            sample.settings.skin = name
            let bytes = try JSONEncoder().encode(sample)
            let url = folder.appendingPathComponent(String(format:"%02d-",i+1) + name + ".json")
            try bytes.write(to:url,options:.withoutOverwriting)
        }
    }
}
