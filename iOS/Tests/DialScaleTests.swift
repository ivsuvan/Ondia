// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main struct DialScaleTests {
    static func main() {
        for duration: Double in [-5,0,.nan,.infinity,1e9] {
            let scale = DialScale(second:.nan,duration:duration)
            precondition(scale.fraction == 0 && scale.position(1,width:100) == nil)
            precondition(scale.ticks(width:200).isEmpty)
        }
        for length: Double in [0.2,1.9,55.556,60,208,599,3671.01,86400,540_000,9e8] {
            let scale = DialScale(second:length/4,duration:length)
            precondition(scale.fraction == 0.25 && scale.remaining == ceil(length*0.75))
            precondition(scale.position(1,width:0) == nil && scale.position(.nan,width:350) == nil)
            precondition(scale.touch(2,width:204) == 0 && scale.touch(202,width:204) == length)
            precondition(scale.touch(52,width:204) == scale.elapsed && scale.touch(2,width:3) == nil)
            precondition(scale.touch(52,width:204,translation:CGSize(width:1,height:14)) == nil)
            precondition(scale.touch(52,width:204,translation:CGSize(width:20,height:7)) == scale.elapsed)
            precondition(DialScale(second:length+2,duration:length).remaining == 0)
            for w: CGFloat in [1,44,130,240,580,1050] {
                precondition(scale.position(-3,width:w) == 0 && scale.position(w+3,width:w) == length)
                precondition(scale.position(w/4,width:w) == scale.elapsed)
                let ticks = scale.ticks(width:w)
                precondition(ticks.count <= 130 && ticks.first?.position == 0 && ticks.last?.position == w)
                for (a,b) in zip(ticks,ticks.dropFirst()) { precondition(a.position < b.position) }
            }
        }
        precondition(DialScale.columns(nil,limit:10).isEmpty)
        precondition(DialScale.columns(Data([0,0]),limit:3).isEmpty)
        let data = Data([250,0,20,40,0,80,10])[1...]
        let values = DialScale.columns(data,limit:2)
        precondition(values.count == 2 && values[0] > 0.0625 && values[0] < 0.07 && values[1] == 1)
        precondition(DialScale.columns(Data([40,40,80,80]),limit:2) == [0.0625,1])
        let attack = Data([0,0,0,200,200,200])
        precondition(DialScale.columns(attack,limit:2) == [0,1])
        // En el par [0,200], la media recuperada pesa 3/4 y el máximo 1/4.
        precondition(DialScale.columns(attack,limit:3) == [0,0.625,1])
        precondition(DialScale.columns(data,limit:1000).count == 6)
        print("OK · escalas de tiempo, gesto, podcasts, silencios y picos")
    }
}
