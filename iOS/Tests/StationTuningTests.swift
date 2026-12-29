// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main struct StationTuningTests {
    static func main() {
        let a = WebStation(name:"Radio 2",address:"https://radio.example.org/2",favorite:true)
        let b = WebStation(name:"Radio 10",address:"https://radio.example.org/10")
        let c = WebStation(name:"Radio 10",address:"https://radio.example.org/11")
        let bad = WebStation(name:"No disponible",address:"http://example.org")
        let blank = WebStation(name:" \n",address:"https://fm.example.org/live?token=private")
        precondition(blank.displayName == "fm.example.org" && a.displayName == "Radio 2")
        let empty = StationTuning(stations:[bad],current:nil)
        precondition(empty.channels.isEmpty && empty.selected == nil && empty.neighbor(1) == nil)
        let one = StationTuning(stations:[],current:b)
        precondition(one.channels == [b] && one.history.isEmpty)
        precondition(one.neighbor(1) == nil && one.neighbor(-1) == nil)
        precondition(one.target(at:50,width:300,translation:.zero) == nil)
        let removed = StationTuning(stations:[b],current:a)
        precondition(removed.history == [b] && removed.selected == 0 && !removed.channels[0].favorite)
        precondition(removed.neighbor(1) == b)

        let dial = StationTuning(stations:[b,c,a,b,bad],current:b)
        precondition(dial.history == [b,c,a] && dial.channels == [a,b,c])
        precondition(dial.index(of:a) == 0 && dial.selected == 1)
        precondition(dial.neighbor(-1) == a && dial.neighbor(1) == c)
        let changed = StationTuning(stations:[c,b,a],current:c)
        precondition(changed.channels == dial.channels && changed.neighbor(-1) == b && changed.neighbor(1) == nil)
        precondition(StationTuning.label(0) == "01" && StationTuning.label(109) == "110")
        precondition(dial.target(at:100,width:300,translation:CGSize(width:8,height:60)) == nil)
        precondition(dial.target(at:0,width:0,translation:.zero) == nil)
        precondition(dial.target(at:.nan,width:300,translation:.zero) == nil)
        precondition(dial.target(at:5,width:.infinity,translation:.zero) == nil)
        let bank = (1...30).map { WebStation(name:"Radio \($0)", address:"https://example.org/\($0)") }
        for i in bank.indices {
            let d = StationTuning(stations:Array(bank.reversed()),current:bank[i])
            precondition(d.selected == i)
            for w: CGFloat in [152,210,270,340,520] {
                let view = d.visible(width:w)
                precondition(view.contains(i) && view.count <= 5 && view.lowerBound >= 0 && view.upperBound <= bank.count)
                precondition(d.target(at:-1,width:w,translation:.zero) == view.first)
                precondition(d.target(at:w+1,width:w,translation:.zero) == view.last)
                for slot in view {
                    let center = w * (CGFloat(slot - view.lowerBound) + 0.5) / CGFloat(view.count)
                    precondition(d.target(at:center,width:w,translation:.zero) == slot)
                    precondition(d.target(at:center,width:w,translation:CGSize(width:40,height:8)) == slot)
                }
            }
        }
        print("OK · Radio FM, dial estable, favoritos, extremos, toques, arrastres y desplazamiento vertical")
    }
}
