import Foundation
@main struct ProgrammingTests {
    static func main() throws {
        let a = Line.parse("[offset:100]\n[00:02.30][00:06.51] Hola\n[00:04] Adiós\n[ar:Radio]")
        precondition(a.map(\.text) == ["Hola","Adiós","Hola"] && abs(a[0].time! - 2.2) < 0.001)
        precondition(Line.parse("A\nB").last?.time == nil)
        let tracks = (0..<50).map { Track(id:"\($0)",title:"Pista \($0)",artist:"\($0%4)",genre:"\($0/5)",duration:210) }
        for _ in 0..<40 {
            let session = Program.session(tracks, measures: [:])
            precondition(Set(session) == Set(tracks) && session.count == tracks.count)
            precondition(Program.cues(session, interval: 3) == Set(stride(from:0,to:50,by:3)))
            precondition(Program.cues(session, interval:0).contains(0))
        }
        let trip = try Program.travel(tracks, hours:1, settings:Settings(), measures:[:])
        precondition(trip.1 >= 3600 && trip.0.count == 18)
        precondition((try? Program.travel(tracks, hours:24, settings:Settings(), measures:[:])) == nil)
        var lib = Library()
        lib.favorites.insert("old")
        lib.pending = [Track(id:"old", title:"Pista 1",artist:"1")]
        lib.add(tracks)
        lib.add(tracks)
        precondition(lib.tracks.count == 50 && lib.favorites == ["1"])
        let data = try JSONEncoder().encode(lib)
        let restored = try JSONDecoder().decode(Library.self,from:data)
        precondition(restored.tracks == tracks)
        print("OK · letras, programación, duración, restauración y catálogo")
    }
}
