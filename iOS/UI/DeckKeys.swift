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
