// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

/// La tecla de marcha siempre ocupa el centro, tanto en el dial de radio
/// como en la reproducción de una lista. El recorrido no mueve las demás.
struct DeckKeyStyle: ButtonStyle {
    let primary: Bool
    let height: CGFloat
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.modifier(DeckKeyFace(primary:primary,height:height,pressed:configuration.isPressed))
    }
}

struct DeckKeyFace: ViewModifier {
    @Environment(\.skin) private var skin
    @Environment(\.isEnabled) private var enabled
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.colorSchemeContrast) private var contrast
    let primary: Bool
    let height: CGFloat
    let pressed: Bool

    private var radius: CGFloat {
        switch skin.name {
        case "Surco": return primary ? 9 : height/2
        case "Pulso": return height/2
        case "Brisa": return primary ? height/2 : 18
        case "Linde": return 4
        case "Prisma": return 8
        case "iPod Classic": return 12
        case "Cinta": return 3
        case "8 bits","Cyberpunk","Winamp": return 0
        default: return primary ? 19 : 15
        }
    }

    private var face: Color {
        if primary {
            if skin.name == "Ondia" { return Color(ink:skin.dark ? 0xff7455 : 0xfa5b36) }
            return skin.accent
        }
        if skin.name == "Ondia" { return Color(ink:skin.dark ? 0x302e2e : 0xede8e0) }
        return skin.panel
    }

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius:radius,style:.continuous)
        let ink = primary ? (skin.name == "Ondia" ? Color(ink:0x1c1513) : skin.paper) : skin.ink
        let travel: CGFloat = skin.hardEdges ? 3 : 2
        let tactile = !reduce && pressed
        let border: Double = contrast == .increased ? 0.7 : skin.hardEdges ? 0.34 : 0.10
        content
            .frame(minWidth:44,maxWidth:.infinity)
            .frame(height:height)
            .foregroundStyle(ink)
            .background(face,in:shape)
            .overlay {
                ZStack {
                    shape.fill(ink.opacity(pressed ? 0.13 : 0))
                    shape.strokeBorder(ink.opacity(border),lineWidth:skin.name == "8 bits" ? 2 : 0.7)
                    if skin.name == "Linde" {
                        shape.inset(by:4).stroke(ink.opacity(0.5),lineWidth:0.75)
                    }
                    if skin.name == "Cinta" || skin.name == "Winamp" {
                        VStack(spacing:0) {
                            Rectangle().fill(.white.opacity(0.30)).frame(height:2)
                            Spacer()
                            Rectangle().fill(.black.opacity(0.25)).frame(height:2)
                        }.clipShape(shape)
                    }
                }.allowsHitTesting(false)
            }
            .contentShape(Rectangle())
            .shadow(color:.black.opacity(skin.dark ? 0.50 : 0.17),radius:0,y:tactile ? 0 : travel)
            .offset(y:tactile ? travel : 0)
            .opacity(enabled ? 1 : 0.42)
            .animation(reduce ? nil : .easeOut(duration:0.09),value:pressed)
    }
}

/// Las teclas del reproductor mantienen sus cinco áreas táctiles. Cada
/// edición viste esas áreas de acuerdo con su soporte (plato, pletina, etc.).
struct TransportKey: ButtonStyle {
    enum Role { case mode, skip, play }
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.colorSchemeContrast) private var contrast
    @Environment(\.isEnabled) private var enabled
    let edition: PlayerLayout.Edition
    let role: Role
    let height: CGFloat

    private var glyph: Color {
        switch edition {
        case .cover: return Color(ink:0x1e1411)
        case .prism: return skin.dark ? skin.paper : .white
        case .platter,.poster,.postcard,.signal: return Color(ink:0x201818)
        default: return skin.paper
        }
    }

    private var paint: Color {
        switch edition {
        case .cover: return Color(ink:skin.dark ? 0xff7754 : 0xfc633f)
        case .prism: return skin.ink
        case .signal: return Color(ink:0xff7754)
        case .poster: return Color(ink:0xd3ff34)
        case .postcard: return Color(ink:0xffbb88)
        default: return skin.accent
        }
    }

    func makeBody(configuration: Configuration) -> some View {
        let pressed = configuration.isPressed
        let punched = edition == .tape || edition == .rack
        let color = role == .play ? glyph : skin.ink
        configuration.label
            .foregroundStyle(color).tint(color)
            .frame(minWidth:44,maxWidth:.infinity)
            .frame(height:height)
            .background { face(pressed:pressed).allowsHitTesting(false) }
            .contentShape(Rectangle())
            .opacity(enabled ? (pressed ? 0.75 : 1) : 0.40)
            .scaleEffect(!reduce && pressed && !punched ? 0.94 : 1)
            .offset(y:!reduce && pressed && punched ? 2 : 0)
            .animation(reduce ? nil : .easeOut(duration:0.11),value:pressed)
    }

    @ViewBuilder private func face(pressed: Bool) -> some View {
        let key = role == .play
        let outline = skin.ink.opacity(contrast == .increased ? 0.8 : 0.30)
        switch edition {
        case .platter:
            if key {
                Circle().fill(LinearGradient(colors:[Color(ink:0xffdda6),Color(ink:0xc1965d)],
                                             startPoint:.top,endPoint:.bottom))
                    .overlay(Circle().strokeBorder(.white.opacity(0.35),lineWidth:1))
                    .overlay(Circle().stroke(outline,lineWidth:1).padding(-3))
            } else if role == .skip {
                Circle().strokeBorder(outline,lineWidth:1).padding(5)
            }
        case .chapter:
            if key {
                UnevenRoundedRectangle(topLeadingRadius:height/2,bottomLeadingRadius:4,
                                       bottomTrailingRadius:height/2,topTrailingRadius:4)
                    .fill(paint)
            }
        case .postcard:
            if key {
                Circle().fill(paint)
                    .overlay(Circle().stroke(skin.dark ? paint : skin.accent,lineWidth:1).padding(-3))
            }
        case .prism,.cover:
            if key { Circle().fill(paint) }
        case .poster:
            Rectangle().fill(key ? paint : skin.panel)
                .overlay(Rectangle().strokeBorder(outline,lineWidth:contrast == .increased ? 1 : 0))
        case .signal:
            if key { CutKey().fill(paint) }
            else if role == .skip { Rectangle().fill(skin.panel).overlay(Rectangle().strokeBorder(outline)) }
        case .rack,.tape:
            let shape = RoundedRectangle(cornerRadius:edition == .rack ? 0 : 4)
            let edge: CGFloat = edition == .rack ? 2 : 5
            shape.fill(key ? paint : skin.panel)
                .overlay {
                    VStack(spacing:0) {
                        Rectangle().fill(.white.opacity(pressed ? 0 : 0.36)).frame(height:1.5)
                        Spacer()
                        Rectangle().fill(.black.opacity(0.33)).frame(height:pressed ? 1 : edge)
                    }.clipShape(shape)
                }.overlay(shape.strokeBorder(outline,lineWidth:1))
        case .wheel,.arcade:
            EmptyView()
        }
    }
}

private struct CutKey: Shape {
    func path(in r: CGRect) -> Path {
        let d = min(r.width,r.height)*0.20
        var p = Path()
        p.addLines([CGPoint(x:r.minX,y:r.minY+d),CGPoint(x:r.minX+d,y:r.minY),
                    CGPoint(x:r.maxX,y:r.minY),CGPoint(x:r.maxX,y:r.maxY-d),
                    CGPoint(x:r.maxX-d,y:r.maxY),CGPoint(x:r.minX,y:r.maxY)])
        p.closeSubpath()
        return p
    }
}
