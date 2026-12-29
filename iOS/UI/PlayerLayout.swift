// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// La geometría se mide sobre el espacio libre que deja TabView. Las letras
/// grandes conservan el desplazamiento vertical y nunca tapan el transporte.
struct PlayerLayout {
    enum Edition: String, CaseIterable {
        case cover = "Ondia", platter = "Surco", poster = "Pulso", prism = "Prisma"
        case tape = "Cinta", signal = "Cyberpunk", postcard = "Brisa", arcade = "8 bits"
        case chapter = "Linde", rack = "Winamp", wheel = "iPod Classic"
    }
    let edition: Edition
    let split, compact, overlayTitle, previewQueue: Bool
    let inset, gap, side, total, play, dial: CGFloat
    // El disco frontal ocupa todo el alto de la pila. El espacio lateral
    // queda para las dos fundas de la cola, sin bandas vacías arriba y abajo.
    static let jacketRatio: CGFloat = 0.86
    var artHeight: CGFloat { edition == .cover ? side * Self.jacketRatio : side }
    var shortConsole: Bool { edition == .cover && split && compact && !previewQueue }

    init(skin: String, size: CGSize, largeType: Bool, speaking: Bool) {
        let w = max(0,size.width), h = max(0,size.height)
        let style = Edition(rawValue:skin) ?? .cover
        edition = style
        compact = h < 630
        split = !largeType && w >= 570 && (w >= 890 || w > h * 1.10)
        inset = w < 360 || (split && compact) ? 14 : (w >= 650 ? 30 : 22)
        if style == .cover {
            gap = compact ? 4 : split || h >= 840 ? 16 : h >= 745 ? 12 : 8
        } else {
            gap = compact ? 5 : h >= 790 ? 17 : 12
        }
        total = min(max(0,w-inset*2),split ? 1090 : 532)
        let keys = [.tape,.signal,.rack].contains(style)
        play = keys || compact ? 50 : style == .cover ? 56 : 58
        dial = style == .wheel ? 44 : compact ? 62 : 74
        let upNext: CGFloat = speaking ? 48 : 0
        let maxSide: CGFloat = style == .rack ? 272 : style == .arcade ? 340 : 520
        overlayTitle = style == .prism && !largeType && !split && h > 495
        if style == .cover {
            if split {
                side = max(0,min(total*0.46,total-286,max(120,h-64-gap)/Self.jacketRatio))
                previewQueue = h >= 430
            } else {
                let info: CGFloat = largeType ? 134 : 86
                let reserved = 44 + info + dial + play + 44 + 2*inset/3 + 4*gap
                let row = 56 + gap/2
                // Dar prioridad al disco en los teléfonos bajos. La fila
                // inferior cambia a la intervención del DJ sin mover los mandos.
                previewQueue = !largeType && h >= reserved + row + min(260,total*0.76)
                let available = h - reserved - (previewQueue ? row : 0)
                side = min(total,max(128,available)/Self.jacketRatio)
            }
        } else if style == .wheel {
            side = compact ? 82 : 102
            previewQueue = false
        } else if split {
            side = max(0,min(maxSide,total*0.46,total-286,max(140,h-68-gap)))
            previewQueue = h > 470 + upNext
        } else {
            // Cabecera, créditos, tiempos, transporte y accesos rápidos.
            let title: CGFloat = overlayTitle ? 0 : (largeType ? 116 : 64)
            let transport: CGFloat = style == .arcade ? 136 : play
            let extra: CGFloat = style == .rack ? 24 : style == .chapter ? 16 : 0
            let reserve: CGFloat = 44 + dial + 48 + title + transport + 2*inset/3 + 5*gap + upNext + extra
            side = min(total,maxSide,max(128,h-reserve))
            previewQueue = !largeType && h >= side+reserve+gap+55
        }
    }
}

enum SleeveGesture: Equatable {
    case none, minimize, showQueue, previous, next

    static func resolve(_ delta: CGSize, predictedX: CGFloat, width: CGFloat,
                        scrolling: Bool, allowQueue: Bool) -> Self {
        let x = delta.width, y = delta.height
        if abs(y) > abs(x) {
            guard !scrolling else { return .none }
            if y > 48 { return .minimize }
            return allowQueue && y < -52 ? .showQueue : .none
        }
        guard width > 0, abs(x) > abs(y), abs(x) > 22,
              max(abs(x),abs(predictedX)*0.45) > min(70,width*0.19) else { return .none }
        return x < 0 ? .next : .previous
    }
}
