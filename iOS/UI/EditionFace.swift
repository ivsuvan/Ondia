// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct ChapterArch: Shape {
    func path(in r: CGRect) -> Path {
        var p = Path()
        p.move(to:CGPoint(x:r.minX,y:r.maxY))
        p.addCurve(to:CGPoint(x:r.midX,y:r.minY),control1:CGPoint(x:r.minX,y:r.midY),
                   control2:CGPoint(x:r.minX+r.width*0.08,y:r.minY+r.height*0.21))
        p.addCurve(to:CGPoint(x:r.maxX,y:r.maxY),control1:CGPoint(x:r.maxX-r.width*0.08,y:r.minY+r.height*0.21),
                   control2:CGPoint(x:r.maxX,y:r.midY))
        p.closeSubpath()
        return p
    }
}

private struct SignalMask: Shape {
    func path(in r: CGRect) -> Path {
        let corners: [(CGFloat,CGFloat)] = [(0.08,0),(0.80,0),(0.88,0.07),(1,0.07),(1,0.93),
                                          (0.78,0.93),(0.71,1),(0.08,1),(0,0.93),(0,0.08)]
        var p = Path()
        p.addLines(corners.map { CGPoint(x:r.minX+$0.0*r.width,y:r.minY+$0.1*r.height) })
        p.closeSubpath()
        return p
    }
}

struct EditionFace<Cover: View>: View {
    @Environment(\.skin) private var skin
    let side: CGFloat
    let progress: Double
    let cover: Cover
    var body: some View {
        Group {
            switch skin.name {
            case "Brisa": postcard
            case "Linde": arch
            case "Cyberpunk": signal
            default: arcade
            }
        }.frame(width:side,height:side)
    }

    private var signal: some View {
        ZStack {
            cover.frame(width:side*0.86,height:side*0.86).clipped()
                .clipShape(SignalMask()).offset(x:side*0.055)
            Canvas { c,s in
                c.scaleBy(x:s.width/400,y:s.height/400)
                let ink = GraphicsContext.Shading.color(Color(ink:skin.dark ? 0x6bf2ec : 0x00676b))
                for i in 0...40 {
                    let width: CGFloat = i%10 == 0 ? 36 : (i%5 == 0 ? 22 : 11)
                    c.fill(Path(CGRect(x:0,y:8+CGFloat(i)*9.5,width:width,height:2)),with:ink)
                }
                let y = CGFloat(progress)*369+8
                c.fill(Path(CGRect(x:0,y:y,width:65,height:14)),with:.color(skin.accent))
                for at in [CGPoint(x:51,y:203),CGPoint(x:351,y:339)] {
                    c.fill(Path(CGRect(x:at.x-16,y:at.y-1,width:32,height:2)),with:ink)
                    c.fill(Path(CGRect(x:at.x-1,y:at.y-16,width:2,height:32)),with:ink)
                }
                var border = Path()
                border.addLines([CGPoint(x:47,y:79),CGPoint(x:47,y:22),CGPoint(x:344,y:22),CGPoint(x:365,y:41),
                                 CGPoint(x:398,y:41),CGPoint(x:398,y:141)])
                border.addLines([CGPoint(x:398,y:259),CGPoint(x:398,y:380),CGPoint(x:69,y:380),CGPoint(x:47,y:357)])
                c.stroke(border,with:ink,lineWidth:2)
            }
        }
    }

    private var postcard: some View {
        ZStack {
            Canvas { c,s in
                c.scaleBy(x:s.width/400,y:s.height/400)
                c.fill(Path(CGRect(x:0,y:19,width:400,height:302)),with:.color(Color(ink:0x84cee6)))
                for x in [CGFloat(0),282] {
                    let y: CGFloat = x == 0 ? 75 : 126
                    for i in 0..<4 {
                        let top = y+CGFloat((i+1)%2)*21
                        c.fill(Path(ellipseIn:CGRect(x:x+CGFloat(i)*18,y:top,width:64,height:45)),with:.color(Color(ink:0xfffce9)))
                    }
                }
                c.fill(Path(CGRect(x:0,y:240,width:400,height:92)),with:.color(Color(ink:0x207e94)))
                var coast = Path()
                coast.move(to:CGPoint(x:0,y:283))
                coast.addCurve(to:CGPoint(x:400,y:281),control1:CGPoint(x:98,y:238),control2:CGPoint(x:238,y:314))
                coast.addLine(to:CGPoint(x:400,y:337))
                coast.addCurve(to:CGPoint(x:0,y:349),control1:CGPoint(x:254,y:383),control2:CGPoint(x:97,y:322))
                coast.closeSubpath()
                c.fill(coast,with:.color(Color(ink:0x73cdd3)))
                for i in 0..<6 {
                    let color = Color(ink:i%2 == 0 ? 0xfff5ce : 0xc5432f)
                    c.fill(Path(CGRect(x:362,y:179+CGFloat(i)*11,width:19,height:11)),with:.color(color))
                }
                c.fill(Path(CGRect(x:357,y:175,width:29,height:5)),with:.color(Color(ink:0x174e6c)))
                for x in [CGFloat(24),345] {
                    var bird = Path()
                    bird.move(to:CGPoint(x:x-13,y:65))
                    bird.addQuadCurve(to:CGPoint(x:x,y:72),control:CGPoint(x:x-4,y:65))
                    bird.addQuadCurve(to:CGPoint(x:x+13,y:65),control:CGPoint(x:x+4,y:65))
                    c.stroke(bird,with:.color(Color(ink:0x173d55)),lineWidth:2)
                }
            }
            cover.frame(width:side*0.68,height:side*0.68).clipped()
                .padding(side*0.023).background(Color(ink:0xfff9df))
                .shadow(color:.black.opacity(0.25),radius:3,y:4).rotationEffect(.degrees(-5))
            Rectangle().fill(Color(ink:0xffdd9b).opacity(0.85)).frame(width:side*0.22,height:side*0.08)
                .rotationEffect(.degrees(4)).offset(y:-side*0.36)
            Image(systemName:"sun.horizon").font(.system(size:side*0.11))
                .frame(width:side*0.20,height:side*0.20)
                .overlay(Circle().stroke(lineWidth:2)).padding(side*0.012).overlay(Circle().stroke(lineWidth:1))
                .foregroundStyle(Color(ink:0xa13822)).rotationEffect(.degrees(14)).offset(x:side*0.30,y:side*0.28)
        }
    }

    private var arcade: some View {
        ZStack {
            Color(ink:0x141333)
            cover.frame(width:side*0.90,height:side*0.85).clipped().offset(y:-side*0.037)
            Canvas { c,s in
                c.scaleBy(x:s.width/160,y:s.height/160)
                func rect(_ x: CGFloat,_ y: CGFloat,_ w: CGFloat,_ h: CGFloat) -> Path {
                    Path(CGRect(x:x,y:y,width:w,height:h))
                }
                let aqua = GraphicsContext.Shading.color(Color(ink:0x56dcd2))
                c.fill(rect(0,142,160,6),with:aqua)
                c.fill(rect(0,148,160,12),with:.color(Color(ink:0x443092)))
                for i in 0..<10 { c.fill(rect(CGFloat(i)*16,148,3,7),with:.color(Color(ink:0x141333))) }
                for x in [CGFloat(1),156] {
                    c.fill(rect(x,12,3,14),with:aqua)
                    c.fill(rect(x < 80 ? 1 : 149,10,10,3),with:aqua)
                    c.fill(rect(x < 80 ? 8 : 149,2,3,9),with:aqua)
                    c.fill(rect(x < 80 ? 8 : 136,1,16,3),with:aqua)
                }
                for x in [CGFloat(7),153] {
                    for y in [CGFloat(37),85,124] {
                        c.fill(rect(x-4,y-1,8,2),with:.color(.yellow))
                        c.fill(rect(x-1,y-4,2,8),with:.color(.yellow))
                    }
                }
                c.translateBy(x:(CGFloat(progress)*134).rounded(),y:118)
                let colors = [0x141333,0xffcf4f,0x93fbe4,0xe85279]
                let robot: [[CGFloat]] = [[11,0,4,7,0],[2,5,21,15,0],[5,7,15,9,1],[9,9,11,5,0],[11,10,2,2,2],
                                          [17,10,2,2,2],[5,16,15,2,3],[6,20,4,4,0],[16,20,4,4,0],[10,0,6,3,3]]
                for part in robot { c.fill(rect(part[0],part[1],part[2],part[3]),with:.color(Color(ink:colors[Int(part[4])]))) }
            }
        }.overlay(Rectangle().strokeBorder(Color(ink:0x110e2a),lineWidth:side*0.02))
    }

    private var arch: some View {
        ZStack {
            cover.frame(width:side*0.7,height:side*0.82).clipped().clipShape(ChapterArch())
                .overlay(ChapterArch().stroke(skin.accent,lineWidth:side*0.009))
            ChapterArch().stroke(skin.accent,lineWidth:side*0.004).frame(width:side*0.76,height:side*0.89)
            Canvas { c,s in
                c.scaleBy(x:s.width/400,y:s.height/400)
                let ink = GraphicsContext.Shading.color(skin.accent)
                for flip in [false,true] {
                    var branch = c
                    if flip { branch.translateBy(x:400,y:0); branch.scaleBy(x:-1,y:1) }
                    var stem = Path()
                    stem.move(to:CGPoint(x:32,y:376))
                    stem.addCurve(to:CGPoint(x:155,y:24),control1:CGPoint(x:55,y:289),control2:CGPoint(x:-30,y:82))
                    stem.move(to:CGPoint(x:38,y:252))
                    stem.addQuadCurve(to:CGPoint(x:8,y:142),control:CGPoint(x:32,y:153))
                    stem.move(to:CGPoint(x:6,y:380))
                    stem.addQuadCurve(to:CGPoint(x:173,y:386),control:CGPoint(x:87,y:348))
                    branch.stroke(stem,with:ink,lineWidth:2.4)
                    let positions: [(CGFloat,CGFloat,Double)] = [(27,338,0.58),(31,278,-0.54),(26,224,0.4),(14,187,-0.35),
                        (27,146,0.73),(48,112,0.13),(71,76,1.14),(88,53,0.4),(119,34,1.1),(73,376,1.85),(121,378,1.32)]
                    for (x,y,a) in positions {
                        var leaf = branch
                        leaf.translateBy(x:x,y:y)
                        leaf.rotate(by:.radians(a))
                        var path = Path()
                        path.move(to:.zero)
                        path.addQuadCurve(to:CGPoint(x:0,y:-35),control:CGPoint(x:-17,y:-19))
                        path.addQuadCurve(to:.zero,control:CGPoint(x:15,y:-17))
                        leaf.fill(path,with:ink)
                    }
                }
                c.stroke(Path(ellipseIn:CGRect(x:185,y:367,width:30,height:30)),with:ink,lineWidth:2)
                c.translateBy(x:200,y:382)
                c.rotate(by:.degrees(progress*360))
                c.fill(Path(CGRect(x:-6,y:-6,width:12,height:12)),with:ink)
            }
        }
    }
}
