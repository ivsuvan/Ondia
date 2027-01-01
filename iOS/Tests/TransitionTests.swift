// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main
struct TransitionTests {
    static func turntable() {
        let empty = PlatterGeometry(side:0)
        precondition(!empty.acceptsScratch(.zero) && !empty.acceptsSwipe(.zero))
        for side in [CGFloat(80),128,185,292,349,386,520] {
            let table = PlatterGeometry(side:side)
            let center = table.center, radius = table.radius
            precondition((0.30...0.34).contains(center.x/side) && center.y == side/2)
            precondition(center.x-radius < 0 && center.x+radius < side)
            precondition(center.y-radius > 0 && center.y+radius < side)
            precondition(center.x > table.labelSize/2)
            precondition(table.acceptsSwipe(center) && !table.acceptsScratch(center))
            let screenCenter = CGPoint(x:side/2,y:side/2)
            precondition(table.acceptsSwipe(screenCenter) && !table.acceptsScratch(screenCenter))
            let groove = CGPoint(x:center.x+radius*0.6,y:center.y)
            precondition(!table.acceptsSwipe(groove) && table.acceptsScratch(groove))
            precondition(!table.acceptsScratch(CGPoint(x:-1,y:center.y)))
            precondition(!table.acceptsScratch(CGPoint(x:side*0.91,y:center.y)))
            let pivot = PlatterGeometry.pivot
            precondition(pivot.x+27 < PlatterGeometry.canvas && pivot.y-27 > 0)
            var previous = radius
            for frame in 0...100 {
                let angle = PlatterGeometry.rotation(Double(frame)/100)
                // Extremo real del diamante y esquinas de la cápsula.
                let phi = 41.0*Double.pi/180
                func point(_ x: Double,_ y: Double) -> CGPoint {
                    let dx = -39.0 + x*cos(phi) - y*sin(phi)
                    let dy = 227.0 + x*sin(phi) + y*cos(phi)
                    return CGPoint(x:(pivot.x+CGFloat(dx*cos(angle)-dy*sin(angle)))*table.scale,
                                   y:(pivot.y+CGFloat(dx*sin(angle)+dy*cos(angle)))*table.scale)
                }
                let tip = point(0,21)
                let distance = table.distance(tip)
                precondition(distance < previous && distance > table.labelSize/2)
                precondition(table.acceptsScratch(tip) && !table.acceptsSwipe(tip))
                previous = distance
                for x in [-12.0,12.0] {
                    for y in [-19.0,21.0] {
                        precondition(CGRect(x:0,y:0,width:side,height:side).contains(point(x,y)))
                    }
                }
            }
        }
        precondition(PlatterGeometry.rotation(-1) == PlatterGeometry.rotation(0))
        precondition(PlatterGeometry.rotation(2) == PlatterGeometry.rotation(1))
    }

    static func main() throws {
        turntable()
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
