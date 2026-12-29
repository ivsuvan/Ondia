// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main
struct TransitionTests {
    static func main() throws {
        let themes = ["Ondia","Surco","Pulso","Prisma","Cinta","Cyberpunk","Brisa","8 bits","Linde","Winamp","iPod Classic"]
        for name in themes {
            for caption in [false,true] {
                for reduced in [false,true] {
                    var previous = 1.0
                    for frame in 0...100 {
                        let time = Double(frame)/100
                        let out = TransitionPlan(skin:name,phase:-time,caption:caption,dragging:false,reduced:reduced)
                        let into = TransitionPlan(skin:name,phase:1-time,caption:caption,dragging:false,reduced:reduced)
                        precondition(out.opacity <= previous && out.opacity >= 0)
                        precondition(out.opacity+into.opacity >= 0.99)
                        precondition(out.zoom > 0 && into.zoom > 0)
                        if frame == 0 { precondition(out.opacity == 1 && into.opacity == 0) }
                        if frame == 100 { precondition(out.opacity == 0 && into.opacity == 1) }
                        if reduced { precondition(out.x == 0 && out.y == 0 && out.tilt == 0 && out.blur == 0 && out.zoom == 1) }
                        previous = out.opacity
                    }
                }
            }
        }
        for i in 0...100 {
            let drag = Double(i)/100
            let right = SleevePose(direction:1,drag:-drag,reduced:false)
            let left = SleevePose(direction:-1,drag:drag,reduced:false)
            let out = SleevePose(direction:1,drag:drag,reduced:false)
            let still = SleevePose(direction:1,drag:-drag,reduced:true)
            precondition(right.scale == left.scale && right.tilt == -left.tilt)
            precondition(right.offset == -left.offset && right.opacity >= out.opacity)
            precondition(right.depth >= out.depth && right.scale <= 1 && right.scale >= 0.89)
            precondition(still.offset == 0.137 && still.tilt == 6 && still.scale == 0.89)
            if i == 100 {
                precondition(right.offset == 0 && right.scale == 1 && right.opacity == 1)
                precondition(right.tilt == 0 && out.opacity == 0 && still.opacity == 0)
            }
        }
        let drag = CGSize(width:-90,height:10)
        precondition(TransitionPlan.drag(drag,width:300,back:false,next:true) == -0.3)
        precondition(TransitionPlan.drag(drag,width:300,back:true,next:false) == 0)
        precondition(TransitionPlan.drag(CGSize(width:130,height:145),width:300,back:true,next:true) == 0)
        precondition(TransitionPlan.drag(CGSize(width:500,height:0),width:300,back:true,next:true) == 1)
        let energy = Analysis.summarize(Array(repeating:0.1,count:3000))
        precondition(energy?.count == 112)
        precondition(Analysis.summarize([]) == nil)
        precondition(Analysis.summarize([0,.nan,1,.infinity]) == Data([0,0,255,0]))
        let old = try JSONDecoder().decode(Analysis.self,from:Data(#"{"bpm":120,"gainDB":-2,"offset":0,"confidence":1,"duration":90}"#.utf8))
        precondition(old.envelope == nil && old.duration == 90)
        print("OK · movimiento y accesibilidad en 11 diseños, gestos y compatibilidad de análisis")
    }
}
