// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main struct HistoryExchangeTests {
    typealias Object = [String:Any]
    typealias File = HistoryExchange.File
    static let device = UUID(uuidString:"01A28974-303B-41AB-A055-163E05D3357C")!
    static let peer = UUID(uuidString:"7FFA1234-0306-440D-B1D3-5EE70C15918A")!
    static let visit = UUID(uuidString:"F49076DD-8B50-40A9-94A0-35CF2F995893")!
    static let own = "Ondia-listening-" + device.uuidString.lowercased() + ".ondia"
    static let conflict = "ONDIA-LISTENING-" + peer.uuidString + " (conflicto 1).ONDIA"
    static let track = Track(id:"local-1",title:"Océano",artist:"Ada",file:"/Users/local/secret")
    static let local = Listen(id:visit,date:Date(timeIntervalSince1970:1_750_000_000.123),
                              track:track.id,title:track.title,artist:track.artist,genre:"Pop",seconds:2.375)
    static let row: Object = ["visit":visit.uuidString.lowercased(),"id":"foreign_1","title":"  Oce\u{301}ano",
                              "artist":"ADA ","genre":"Pop","at":1_750_000_000_123,"ms":3_001]

    static func rejects(_ work: () throws -> Void) {
        do { try work(); preconditionFailure("Se aceptó un historial inválido") }
        catch {}
    }

    static func data(_ object: Any) throws -> Data {
        try JSONSerialization.data(withJSONObject:object)
    }

    static func packet(_ rows: [Object], origin: UUID = peer) throws -> Data {
        try data(["device":origin.uuidString,"format":"ondia-listening","version":1,"visits":rows] as Object)
    }

    static func merge() throws {
        var repeated = row
        repeated["visit"] = visit.uuidString
        repeated["ms"] = 1_000
        let rows = try HistoryExchange.decodeVisits(data([repeated,row]))
        precondition(rows.count == 1 && rows[0].seconds == 3.001 && rows[0].date == local.date)
        let merged = HistoryExchange.merge([local],rows,tracks:[track])
        precondition(merged.count == 1 && merged[0].track == track.id && merged[0].seconds == 3.001)
        precondition(HistoryExchange.merge(merged,rows,tracks:[track]) == merged)
        let linked = HistoryExchange.merge([],rows,tracks:[track])
        precondition(linked[0].track == track.id)
        var same = track
        same.id = "local-2"
        precondition(HistoryExchange.merge([],rows,tracks:[track,same]) == rows)
        var another = local
        another.id = UUID()
        let different = HistoryExchange.merge([another],rows,tracks:[track])
        precondition(different.count == 2 && ListeningSummary(different).songs.count == 1)
        var active = local
        active.seconds = 5.0001
        precondition(HistoryExchange.merge([active],merged,tracks:[track]) == [active])
    }

    static func bounds() throws {
        for (field,bad) in [
            ("visit","no-uuid" as Any), ("visit",visit.uuidString+" "), ("id",""), ("id","../tema"),
            ("id","a\n"), ("id","Ñ"), ("id",String(repeating:"0",count:257)), ("at",0), ("at",253_402_300_800_000),
            ("ms",false), ("ms",0), ("ms",1.3), ("ms",31_557_600_001), ("title",NSNull()),
            ("genre",String(repeating:"🎧",count:4_097)), ("artist",["a"])] {
            var broken = row
            broken[field] = bad
            rejects { _ = try HistoryExchange.decodeVisits(data([row,broken])) }
        }
        var edge = row
        edge["ms"] = 31_557_600_000
        edge["at"] = 253_402_300_799_999
        edge["id"] = String(repeating:"a",count:256)
        edge["title"] = String(repeating:"🎧",count:4_096)
        let items = try HistoryExchange.decodeVisits(data([edge]))
        let roundTrip = try HistoryExchange.decodeVisits(HistoryExchange.encodeVisits(items))
        precondition(items == roundTrip)
        var short = local
        short.seconds = 0.00001
        let shortVisit = try HistoryExchange.decodeVisits(HistoryExchange.encodeVisits([short]))
        precondition(shortVisit[0].seconds == 0.001)
        for seconds in [Double.nan,.infinity,-1,0,Double.greatestFiniteMagnitude] {
            short.seconds = seconds
            rejects { _ = try HistoryExchange.encodeVisits([short]) }
        }
        short = local
        short.date = Date(timeIntervalSince1970:.infinity)
        rejects { _ = try HistoryExchange.encodeVisits([short]) }
        let oversized = "[" + String(repeating:"{},",count:150_000) + "{}]"
        rejects { _ = try HistoryExchange.decodeVisits(Data(oversized.utf8)) }
    }

    static func privacy() throws {
        var unsafe = local
        unsafe.title = "https://example.invalid/path"
        unsafe.artist = "Ada /Users/test/song"
        unsafe.genre = "token=abc"
        let bytes = try HistoryExchange.encodeVisits([unsafe])
        let content = try JSONSerialization.jsonObject(with:bytes) as! [Object]
        precondition(Set(content[0].keys) == ["visit","id","title","artist","genre","at","ms"])
        for field in ["title","artist","genre"] { precondition(content[0][field] as? String == "") }
        precondition(unsafe.artist.hasPrefix("Ada"))
        unsafe.title = "AC/DC"
        unsafe.artist = "C:\\Music\\private.mp3"
        unsafe.genre = "R&B"
        let clean = try HistoryExchange.decodeVisits(HistoryExchange.encodeVisits([unsafe]))
        precondition(clean[0].title == unsafe.title && clean[0].artist.isEmpty && clean[0].genre == "R&B")
    }

    static func folder() throws {
        let remote = try packet([row])
        let otherFile = File(name:conflict,size:remote.count + 52)
        let skip = File(name:"Copia.ondia",size:10)
        let plan = try HistoryExchange.plan(device:device,local:[local],tracks:[track],files:[otherFile,skip]) { file in
            precondition(file == otherFile)
            return remote
        }
        precondition(plan.name == own && plan.rows.count == 1 && plan.rows[0].seconds == 3.001)
        let payload = plan.payload!
        let object = try JSONSerialization.jsonObject(with:payload) as! Object
        precondition(Set(object.keys) == ["version","format","device","visits"])
        precondition(object["device"] as? String == device.uuidString.lowercased())
        precondition(object["format"] as? String == "ondia-listening" && object["version"] as? Int == 1)
        let actual = (object["visits"] as! [Object])[0]
        precondition(actual["visit"] as? String == visit.uuidString.lowercased())
        precondition(actual["id"] as? String == track.id && actual["ms"] as? Int == 3_001)
        precondition(actual["at"] as? Int == 1_750_000_000_123)
        let ownFile = File(name:own,size:payload.count + 52)
        let unchanged = try HistoryExchange.plan(device:device,local:plan.rows,tracks:[track],files:[ownFile,otherFile]) { file in
            file == ownFile ? payload : remote
        }
        precondition(unchanged.payload == nil && unchanged.rows == plan.rows)
        let recovered = try HistoryExchange.plan(device:device,local:[],tracks:[track],files:[ownFile]) { _ in
            (Data(count:52) + payload).dropFirst(52)
        }
        precondition(recovered.rows == plan.rows)
        // Un fallo de autenticación en el último archivo impide publicar.
        var reads = 0
        rejects {
            _ = try HistoryExchange.plan(device:device,local:[local],tracks:[],files:[otherFile,ownFile]) { file in
                reads += 1
                if reads == 2 { throw Notice("Contraseña errónea") }
                return file == ownFile ? payload : remote
            }
        }
        precondition(reads == 2)
        rejects { _ = try HistoryExchange.plan(device:device,local:[],tracks:[],files:[ownFile]) { _ in remote } }
        for (key,value) in [("format","ondia" as Any),("version",2),("device","x"),("visits",NSNull())] {
            var broken = object
            broken[key] = value
            rejects { _ = try HistoryExchange.plan(device:device,local:[],tracks:[],files:[otherFile]) { _ in try data(broken) } }
        }
        for invalid in [[ownFile,ownFile],[File(name:own.uppercased(),size:payload.count + 52)],Array(repeating:otherFile,count:32),Array(repeating:otherFile,count:33),
                        [File(name:conflict,size:HistoryExchange.maxBytes+1)],Array(repeating:File(name:conflict,size:HistoryExchange.maxBytes),count:5)] {
            rejects { _ = try HistoryExchange.plan(device:device,local:[],tracks:[],files:invalid) { _ in fatalError() } }
        }
    }

    static func main() throws {
        try merge()
        try bounds()
        try privacy()
        try folder()
        print("OK · Historial portable, milisegundos, privacidad, unión, conflictos y validación antes de publicar")
    }
}
