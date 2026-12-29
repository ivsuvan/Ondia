// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

extension View {
    func ondiaGlass(_ radius: CGFloat = 24) -> some View {
        modifier(GlassSurface(radius:radius))
    }
    func ondiaScreen() -> some View {
        background { StationPaper().ignoresSafeArea() }
    }
    func ondiaSheet() -> some View {
        modifier(StationSheet())
    }
    @ViewBuilder func glassAction() -> some View {
        if #available(iOS 26, *) { self.buttonStyle(.glass) }
        else { self.buttonStyle(.bordered).buttonBorderShape(.capsule) }
    }
    @ViewBuilder func glassPrimary() -> some View {
        if #available(iOS 26, *) { self.buttonStyle(.glassProminent) }
        else { self.buttonStyle(.borderedProminent).buttonBorderShape(.capsule) }
    }
}

private struct StationSheet: ViewModifier {
    @Environment(\.skin) var skin
    @Environment(\.accessibilityReduceTransparency) var solid
    func body(content: Content) -> some View {
        if #available(iOS 26,*), !solid {
            content.presentationDragIndicator(.visible).tint(skin.accent)
        } else {
            content.presentationBackground(skin.paper).presentationDragIndicator(.visible).tint(skin.accent)
        }
    }
}

private struct GlassSurface: ViewModifier {
    @Environment(\.skin) var skin
    @Environment(\.accessibilityReduceTransparency) var solid
    @Environment(\.colorSchemeContrast) var contrast
    let radius: CGFloat
    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius:max(0,radius),style:.continuous)
        if skin.name == "Cyberpunk" || skin.name == "Cinta" || skin.name == "Winamp" {
            content.background(skin.panel).overlay(Rectangle().strokeBorder(skin.accent.opacity(0.55)).allowsHitTesting(false))
        } else if skin.name == "8 bits" {
            content.background(skin.panel).overlay(Rectangle().strokeBorder(skin.ink.opacity(0.25),lineWidth:2).allowsHitTesting(false))
                .shadow(color:Color(ink:0x100e27).opacity(0.65),radius:0,y:3)
        } else if skin.name == "Linde" {
            content.background(skin.panel).overlay(Rectangle().strokeBorder(skin.accent.opacity(0.5)).allowsHitTesting(false))
        } else if skin.name == "iPod Classic" {
            content.background(LinearGradient(colors:[skin.panel,skin.muted.opacity(0.19)],startPoint:.top,endPoint:.bottom),in:RoundedRectangle(cornerRadius:6))
        } else if solid || contrast == .increased {
            content.background(skin.panel,in:shape).overlay { shape.strokeBorder(skin.ink.opacity(0.35)) }
        } else if #available(iOS 26,*) {
            content.glassEffect(.regular,in:shape)
        } else {
            content.background(.regularMaterial,in:shape)
                .overlay { shape.strokeBorder(skin.ink.opacity(0.12),lineWidth:0.6).allowsHitTesting(false) }
        }
    }
}

struct StationPaper: View {
    @Environment(\.skin) var skin
    var body: some View {
        ZStack {
            skin.paper
            Canvas { ctx, size in
                let w = size.width, h = size.height
                guard w > 0, h > 0 else { return }
                let line = skin.accent.opacity(skin.dark ? 0.095 : 0.11)
                switch skin.name {
                case "Surco":
                    let d = min(w,h)
                    for i in 0..<18 {
                        let r = d * (0.32 + CGFloat(i)*0.013)
                        let box = CGRect(x:w-r,y:-r,width:r*2,height:r*2)
                        ctx.stroke(Path(ellipseIn:box),with:.color(line),lineWidth:0.5)
                    }
                case "Pulso":
                    let step = max(10,h/90)
                    for i in 0..<Int(h/step) {
                        let width: CGFloat = i%5 == 0 ? 11 : 5
                        ctx.fill(Path(CGRect(x:w-width,y:CGFloat(i)*step,width:width,height:1)),with:.color(line))
                    }
                case "iPod Classic":
                    let tint = GraphicsContext.Shading.linearGradient(Gradient(colors:[.white.opacity(0.15),.clear,.gray.opacity(0.10)]),
                                                                    startPoint:.zero,endPoint:CGPoint(x:w,y:0))
                    ctx.fill(Path(CGRect(origin:.zero,size:size)),with:tint)
                case "Cyberpunk":
                    for i in 0..<15 {
                        let x = w - CGFloat(i)*9
                        var p = Path()
                        p.move(to:CGPoint(x:x,y:h))
                        p.addLine(to:CGPoint(x:x+72,y:h-115))
                        ctx.stroke(p,with:.color(line),lineWidth:4)
                    }
                case "8 bits":
                    let step: CGFloat = 16
                    for y in stride(from:0 as CGFloat,to:h,by:step) {
                        for x in stride(from:0 as CGFloat,to:w,by:step) {
                            ctx.fill(Path(CGRect(x:x,y:y,width:1.5,height:1.5)),with:.color(line))
                        }
                    }
                case "Brisa":
                    for i in 0..<3 {
                        let y = h * (0.18 - CGFloat(i)*0.04)
                        var p = Path()
                        p.move(to:.zero)
                        p.addLine(to:CGPoint(x:0,y:y))
                        p.addCurve(to:CGPoint(x:w,y:y*0.68),control1:CGPoint(x:w*0.34,y:y*0.5),control2:CGPoint(x:w*0.55,y:y*1.6))
                        p.addLine(to:CGPoint(x:w,y:0))
                        p.closeSubpath()
                        ctx.fill(p,with:.color(Color(ink:0x50a3c4).opacity(0.085)))
                    }
                case "Linde":
                    for x in [CGFloat(5),w-5] {
                        var p = Path()
                        p.move(to:CGPoint(x:x,y:0))
                        p.addLine(to:CGPoint(x:x,y:h))
                        ctx.stroke(p,with:.color(line))
                        for y in stride(from:CGFloat(32),to:h,by:72) {
                            ctx.fill(Path(ellipseIn:CGRect(x:x-2.5,y:y,width:5,height:9)),with:.color(line))
                        }
                    }
                case "Cinta","Winamp":
                    let step: CGFloat = skin.name == "Cinta" ? 6 : 3
                    for y in stride(from:0 as CGFloat,to:h,by:step) {
                        ctx.fill(Path(CGRect(x:0,y:y,width:w,height:0.5)),with:.color(skin.ink.opacity(0.045)))
                    }
                default: break
                }
            }
        }.accessibilityHidden(true).allowsHitTesting(false)
    }
}

/// El grupo es transparente en los sistemas que no tienen Liquid Glass.
struct PlayerGlassGroup<Content: View>: View {
    @ViewBuilder var content: () -> Content
    var body: some View {
        if #available(iOS 26, *) {
            GlassEffectContainer(spacing:4) { content() }
        } else { content() }
    }
}

extension View {
    func playingSurface(radius: CGFloat = 24, primary: Bool = false) -> some View {
        modifier(PlayingSurface(radius:radius,primary:primary))
    }
}

private struct PlayingSurface: ViewModifier {
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceTransparency) private var solid
    @Environment(\.colorSchemeContrast) private var contrast
    let radius: CGFloat
    let primary: Bool

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius:radius,style:.continuous)
        let tint = skin.name == "Ondia" ? skin.ink : skin.accent
        if skin.hardEdges || skin.name == "Linde" || skin.name == "iPod Classic" {
            content.ondiaGlass(5)
        } else if solid || contrast == .increased {
            content.background(primary ? tint : skin.panel,in:shape)
                .overlay { shape.strokeBorder(skin.ink.opacity(0.35)).allowsHitTesting(false) }
        } else if #available(iOS 26,*) {
            if primary {
                content.glassEffect(.regular.tint(tint).interactive(),in:shape)
            } else {
                content.glassEffect(.regular.interactive(),in:shape)
            }
        } else if primary {
            content.background(tint,in:shape)
        } else {
            content.background(.regularMaterial,in:shape)
                .overlay { shape.strokeBorder(skin.ink.opacity(0.12),lineWidth:0.6).allowsHitTesting(false) }
        }
    }
}
