// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main struct CollectionTests {
    static func main() async throws {
        let local = Track(id:"l1",title:"Cielo",artist:"Ada",genre:"Pop")
        let remote = Track(id:"s2",title:"Mar",artist:"Ada",genre:"Rock",source:"subsonic",remoteID:"5")
        let tags = CustomTags.parse("playa, Viaje,PLAYA,  ; viaje ; Noche")
        precondition(tags == ["playa","Viaje","Noche"])
        var clock = ListeningClock()
        clock.anchor(0,now:0)
        clock.sample(local,position:1,now:1)
        clock.sample(local,position:150,now:2) // salto
        clock.sample(local,position:151,now:3)
        clock.anchor(151,now:30) // pausa
        clock.sample(local,position:152,now:31)
        precondition(clock.run?.seconds == 3)
        let first = clock.run!
        clock.reset()
        clock.anchor(0,now:40)
        clock.sample(remote,position:1,now:41)
        let other = clock.run!
        clock.reset()
        clock.anchor(0,now:42)
        clock.sample(local,position:1,now:43)
        let stats = ListeningSummary([first,other,clock.run!])
        precondition(stats.seconds == 5 && stats.history.count == 3)
        precondition(stats.songs.first?.name == "Cielo" && stats.songs.first?.count == 2)
        precondition(stats.artists.count == 1 && stats.genres.count == 2)
        let query = LibrarySelection(tracks:[local,remote],favorites:[],section:.songs,
                                     origin:.all,order:.original,query:"ada playa",tags:["l1":tags])
        let matches = await query.calculate()
        precondition(matches?.songs == [local])
        var db = Library()
        db.settings.skin = "iPod Classic"
        db.tracks = [local,remote]
        db.tags = ["l1":tags]
        db.listens = stats.history
        db.stations = [WebStation(name:"Ejemplo",address:"https://example.com/stream",favorite:true)]
        precondition(WebStation(name:"X",address:"file:///abc").url == nil)
        precondition(WebStation(name:"X",address:"https://u:p@example.com/").url == nil)
        let data = try BackupPayload.encode(db,keys:[:])
        var (decoded,_) = try BackupPayload.decode(data)
        precondition(decoded.tags == db.tags && decoded.stations == db.stations && decoded.listens == db.listens)
        precondition(decoded.settings.skin == "iPod Classic")
        var new = local
        new.id = "l3"
        decoded.add([new])
        precondition(decoded.tags?["l3"] == tags && decoded.tags?["l1"] == nil)
        precondition(decoded.listens?.filter { $0.track == "l3" }.count == 2)
        let formerly = try JSONEncoder().encode(Library())
        let restored = try JSONDecoder().decode(Library.self,from:formerly)
        precondition(restored.tags == nil && restored.listens == nil && restored.stations == nil)
        for i in 0...100 {
            let p = Double(i)/100
            let a = PlatterGeometry.rotation(p)
            let dx = -39.0 - 21.0*sin(41.0*Double.pi/180)
            let dy = 227.0 + 21.0*cos(41.0*Double.pi/180)
            let x = Double(PlatterGeometry.pivot.x-PlatterGeometry.axle.x)
            let y = Double(PlatterGeometry.pivot.y-PlatterGeometry.axle.y)
            let radius = hypot(x+cos(a)*dx-sin(a)*dy,y+sin(a)*dx+cos(a)*dy)
            let target = Double(PlatterGeometry.outer)*(1-p) + Double(PlatterGeometry.inner)*p
            precondition(abs(radius-target) < 0.0001)
        }
        print("OK · Escuchas, etiquetas, búsqueda, copia, radio y trayectoria de la aguja")
    }
}
