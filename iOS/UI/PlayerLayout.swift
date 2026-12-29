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
    let inset, gap, side, total, play: CGFloat

    init(skin: String, size: CGSize, largeType: Bool, speaking: Bool) {
        let w = max(0,size.width), h = max(0,size.height)
        let style = Edition(rawValue:skin) ?? .cover
        edition = style
        compact = h < 630
        split = !largeType && w >= 570 && (w >= 890 || w > h * 1.10)
        inset = w < 360 || (split && compact) ? 14 : (w >= 650 ? 30 : 22)
        gap = compact ? 5 : h >= 790 ? 17 : 12
        total = min(max(0,w-inset*2),split ? 1090 : 532)
        let keys = [.tape,.signal,.rack].contains(style)
        play = keys ? 50 : compact ? 56 : 70
        let upNext: CGFloat = speaking ? 48 : 0
        let maxSide: CGFloat = style == .rack ? 272 : style == .arcade ? 340 : 520
        overlayTitle = style == .prism && !largeType && !split && h > 495
        if style == .wheel {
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
            let reserve: CGFloat = 44 + 60 + 46 + title + transport + 2*inset/3 + 5*gap + upNext + extra
            side = min(total,maxSide,max(128,h-reserve))
            previewQueue = !largeType && h >= side+reserve+gap+55
        }
    }
}
