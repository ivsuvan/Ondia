// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

/// La escala representa el tiempo real de la pista. Mientras llega el análisis
/// solo se dibujan las divisiones y la aguja. No hay un visualizador aleatorio.
struct DialTrace: View {
    @Environment(\.skin) private var skin
    @Environment(\.colorSchemeContrast) private var contrast
    let scale: DialScale
    let levels: Data?
    let active: Bool

    private var edition: PlayerLayout.Edition { .init(rawValue:skin.name) ?? .cover }

    var body: some View {
        let style = edition
        let ink: Color = style == .rack ? Color(ink:0x9efd62) : style == .tape ? Color(ink:0xeaffda) : skin.ink
        let accent: Color
        switch style {
        case .rack: accent = ink
        case .tape: accent = Color(ink:0xff9d60)
        case .prism: accent = Color(ink:skin.dark ? 0xffaec4 : 0x8e2365)
        case .postcard: accent = Color(ink:skin.dark ? 0xffbb88 : 0xaf3b1a)
        case .platter: accent = Color(ink:skin.dark ? 0xe9bc81 : 0x8c4c18)
        default: accent = skin.accent
        }
        let opacity: Double = contrast == .increased ? 0.62 : skin.dark ? 0.40 : 0.32
        return Canvas { c,s in
            guard s.width > 8, s.height > 8 else { return }
            let w = s.width-2*DialScale.inset, h = s.height
            let x = w*CGFloat(scale.fraction)
            c.translateBy(x:DialScale.inset,y:0)
            let density: CGFloat
            switch style {
            case .cover,.arcade: density = 5.3
            case .platter,.chapter: density = 3
            case .poster,.prism: density = 5
            case .postcard: density = 2.4
            default: density = 4
            }
            let bins = DialScale.columns(levels,limit:max(1,Int(w/density)))
            let hasAudio = !bins.isEmpty
            let plain = style.fullDial && style != .platter
            if plain && !hasAudio {
                let rail = CGRect(x:0,y:h/2-2,width:w,height:4)
                c.fill(Path(roundedRect:rail,cornerRadius:2),with:.color(ink.opacity(opacity)))
                if scale.duration > 0 {
                    let r: CGFloat = active ? 8 : 6
                    c.fill(Path(roundedRect:CGRect(x:0,y:rail.minY,width:x,height:4),cornerRadius:2),with:.color(accent))
                    let point = min(max(r,x),w-r)
                    c.fill(Path(ellipseIn:CGRect(x:point-r,y:h/2-r,width:r*2,height:r*2)),with:.color(accent))
                }
                return
            }
            var tickPath = Path()
            let baseline = hasAudio ? h-1 : h*0.68
            for tick in plain ? [] : scale.ticks(width:w) {
                let length: CGFloat = hasAudio ? (tick.major ? 7 : 3) : h*(tick.major ? 0.49 : 0.22)
                let width: CGFloat = tick.major ? 1.5 : 1
                tickPath.addRect(CGRect(x:tick.position-width/2,y:baseline-length,width:width,height:length))
            }
            c.fill(tickPath,with:.color(ink.opacity(opacity)))

            if hasAudio {
                let amp = max(3,h - (plain ? 8 : 14))
                let frame = CGRect(x:0,y:4,width:w,height:amp)
                let paths = trace(bins,frame,style)
                let filled = style == .tape ? ink : accent
                var head = c, tail = c
                head.clip(to:Path(CGRect(x:0,y:0,width:x,height:h)))
                tail.clip(to:Path(CGRect(x:x,y:0,width:w-x,height:h)))
                head.fill(paths.wave,with:.color(filled))
                tail.fill(paths.wave,with:.color(ink.opacity(opacity)))
                if !paths.tips.isEmpty {
                    let highlight = style == .rack ? Color(ink:0xffae40) : accent
                    head.fill(paths.tips,with:.color(highlight))
                    tail.fill(paths.tips,with:.color(ink.opacity(opacity)))
                }
            } else {
                c.fill(Path(CGRect(x:0,y:baseline,width:w,height:2)),with:.color(ink.opacity(0.18)))
                c.fill(Path(CGRect(x:0,y:baseline,width:x,height:2)),with:.color(accent))
            }
            guard scale.duration > 0 else { return }
            let needle = style == .rack ? Color(ink:0xffbf57) : accent
            let thickness: CGFloat = active ? 3.5 : 2
            let bar = CGRect(x:x-thickness/2,y:2,width:thickness,height:h-2)
            if plain {
                c.fill(Path(roundedRect:bar,cornerRadius:1),with:.color(needle))
                return
            }
            c.fill(Path(bar.insetBy(dx:-1,dy:0)),with:.color(style == .rack || style == .tape ? .black : skin.paper))
            c.fill(Path(bar),with:.color(needle))
            var tip = Path()
            if style == .chapter || style == .prism {
                tip.addLines([CGPoint(x:x,y:0),CGPoint(x:x+4,y:4),CGPoint(x:x,y:8),CGPoint(x:x-4,y:4)])
            } else if style == .arcade || style == .rack || style == .signal {
                tip.addRect(CGRect(x:x-3,y:0,width:6,height:5))
            } else {
                tip.addLines([CGPoint(x:x-4,y:0),CGPoint(x:x+4,y:0),CGPoint(x:x,y:6)])
            }
            tip.closeSubpath()
            c.fill(tip,with:.color(needle))
        }
    }

    private struct Stencil {
        var wave = Path()
        var tips = Path()
    }

    // Un solo trazado por tinta. Cada edición lee los mismos picos, incluso
    // al hacer scratch hacia atrás o al avanzar con la rueda.
    private func trace(_ bins:[CGFloat], _ box:CGRect, _ style:PlayerLayout.Edition) -> Stencil {
        var p = Stencil()
        let step = box.width/CGFloat(bins.count)
        let h = box.height, mid = box.midY
        let factor: CGFloat = active ? 1 : 0.90
        if style == .postcard {
            p.wave.move(to:CGPoint(x:0,y:box.maxY))
            var last = CGPoint(x:0,y:mid)
            for (i,v) in bins.enumerated() {
                let point = CGPoint(x:(CGFloat(i)+0.5)*step,y:box.maxY-max(2,v*h*factor))
                let half = CGPoint(x:(last.x+point.x)/2,y:(last.y+point.y)/2)
                p.wave.addQuadCurve(to:half,control:last)
                last = point
            }
            p.wave.addLine(to:last)
            p.wave.addLine(to:CGPoint(x:box.maxX,y:box.maxY))
            p.wave.closeSubpath()
            return p
        }

        for (i,v) in bins.enumerated() {
            let x = (CGFloat(i)+0.5)*step
            let amplitude = max(2,v*h*factor)
            let width = min(7,max(1,step-1.4))
            switch style {
            case .cover,.prism:
                let rect = CGRect(x:x-width/2,y:mid-amplitude/2,width:width,height:amplitude)
                p.wave.addRoundedRect(in:rect,cornerSize:CGSize(width:width/2,height:width/2))
            case .platter:
                let rect = CGRect(x:x-0.8,y:mid-amplitude/2,width:1.6,height:amplitude)
                p.wave.addRoundedRect(in:rect,cornerSize:CGSize(width:0.8,height:0.8))
            case .poster:
                let bar = CGRect(x:x-width/2,y:box.maxY-amplitude,width:width,height:amplitude)
                p.wave.addRoundedRect(in:bar,cornerSize:CGSize(width:2,height:2))
            case .tape:
                let y = box.maxY-amplitude
                p.wave.addRect(CGRect(x:x-width/2,y:y,width:width,height:amplitude))
                p.tips.addRect(CGRect(x:x-width/2,y:y,width:width,height:2))
            case .signal:
                p.wave.addRect(CGRect(x:x-width/2,y:mid-amplitude*0.7,width:width,height:amplitude*0.7))
                p.tips.addRect(CGRect(x:x-width/2,y:mid+1,width:width,height:amplitude*0.29))
            case .rack,.arcade:
                let stride: CGFloat = style == .rack ? 3 : 5
                let rows = max(1,Int(amplitude/stride))
                for j in 0..<rows {
                    let cell = CGRect(x:x-width/2,y:box.maxY-CGFloat(j+1)*stride,width:width,height:stride-1)
                    if style == .rack && j == rows-1 { p.tips.addRect(cell) }
                    else { p.wave.addRect(cell) }
                }
            case .chapter:
                p.wave.addLines([CGPoint(x:x,y:mid-amplitude/2),CGPoint(x:x+1.25,y:mid),
                                 CGPoint(x:x,y:mid+amplitude/2),CGPoint(x:x-1.25,y:mid)])
                p.wave.closeSubpath()
            case .wheel:
                p.wave.addRect(CGRect(x:x-width/2,y:mid-amplitude/2,width:width,height:amplitude))
            case .postcard: break
            }
        }
        return p
    }
}
