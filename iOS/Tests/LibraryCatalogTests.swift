// SPDX-License-Identifier: GPL-3.0-only
// swiftc -swift-version 5 Core/Models.swift UI/LibraryCatalog.swift Tests/LibraryCatalogTests.swift -o /tmp/catalog
import Foundation

@main
struct LibraryCatalogTests {
    static func main() async throws {
        let local = Track(id:"1",title:"Río azul",artist:"Ámbar",album:"Luz",genre:"Pop",duration:205)
        let sameRecord = Track(id:"2",title:"Órbita",artist:"Ámbar",album:"LUZ",genre:"pop",duration:185)
        let otherArtist = Track(id:"3",title:"Río",artist:"Otro",album:"Luz",genre:"Rock",duration:234,source:"subsonic")
        let untagged = Track(id:"4",title:"Sonido 10",artist:"Otro",source:"ondia")
        let demo = Track(id:"5",title:"Sonido 2",artist:"Otro",source:"demo")
        let all = [local,sameRecord,otherArtist,untagged,demo]

        func result(_ section: MusicSection, origin: MusicOrigin = .all, query: String = "") async -> MusicMatches {
            let input = LibrarySelection(tracks:all,favorites:["1","3"],section:section,origin:origin,order:.original,query:query)
            guard let output = await input.calculate() else { fatalError("Se canceló la búsqueda") }
            return output
        }
        let title = await result(.songs,query:"  AZUL   ambar   luz ")
        precondition(title.songs == [local])
        let favorite = await result(.favorites,origin:.server)
        precondition(favorite.songs == [otherArtist])
        let demos = await result(.songs,origin:.demo)
        precondition(demos.songs == [demo])
        let imported = await result(.songs,origin:.local)
        precondition(imported.songs == [local,sameRecord])
        let remote = await result(.songs,origin:.server)
        precondition(remote.songs == [otherArtist,untagged])
        let albums = await result(.albums)
        precondition(albums.groups.count == 3)
        precondition(Set(albums.groups.map(\.id)).count == 3)
        precondition(MusicGroupID(.albums,local) == MusicGroupID(.albums,sameRecord))
        precondition(MusicGroupID(.albums,local) != MusicGroupID(.albums,otherArtist))
        let artists = await result(.artists)
        precondition(artists.groups.count == 2)
        let styles = await result(.styles)
        precondition(styles.groups.count == 3)
        precondition(styles.groups.contains(where:{ $0.title == "Sin clasificar" }))
        let noMatches = await result(.songs,query:"zambomba")
        precondition(noMatches.songs.isEmpty)
        let many = await result(.styles,query:"pop")
        precondition(many.songs == [local,sameRecord] && many.groups.count == 1)
        precondition(MusicOrder.original.sorted(all) == all)
        precondition(MusicOrder.short.sorted(all).map(\.id) == ["2","1","3","4","5"])
        precondition(MusicOrder.long.sorted(all).map(\.id) == ["3","1","2","4","5"])
        precondition(MusicOrder.title.sorted([untagged,demo]) == [demo,untagged])
        let large = (0..<5000).map { i in Track(id:String(i),title:"Pista \(i)",artist:"Grupo \(i%12)",album:"Volumen \(i%50)") }
        let index = LibrarySelection(tracks:large,favorites:[],section:.artists,origin:.all,order:.original,query:"")
        let indexResult = await index.calculate()
        precondition(indexResult?.groups.count == 12 && indexResult?.songs.count == 5000)
        print("OK · búsqueda, fuentes, favoritos, agrupación por disco, artista y estilo, orden y catálogo de 5000 temas")
    }
}
