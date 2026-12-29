// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct NeighborArt: View {
    @EnvironmentObject private var r: Radio
    let song: Track
    @State private var url: URL?
    var body: some View {
        Art(song:song,url:url,interactive:false)
            .allowsHitTesting(false)
            .task(id:song) {
                url = nil
                let cover = await r.cover(song,online:r.trip == nil && r.travelProgress == nil)
                if !Task.isCancelled { url = cover }
            }
    }
}

private struct Passage: ViewModifier {
    let motion: TransitionPlan
    func body(content: Content) -> some View {
        content
            .scaleEffect(motion.zoom)
            .rotationEffect(.degrees(motion.tilt))
            .blur(radius:motion.blur)
            .opacity(motion.opacity)
            .visualEffect { view, area in
                view.offset(x:motion.x*area.size.width,y:motion.y*area.size.height)
            }
    }
}

struct SongLayers: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @ObservedObject var blend: BlendReadout
    let song: Track
    let drag: Double
    var caption = false

    private var style: Font {
        switch skin.name {
        case "8 bits": return skin.heading(18)
        case "Winamp", "Cinta": return skin.heading(20)
        case "Pulso", "Cyberpunk": return skin.heading(40)
        case "Linde": return skin.heading(35)
        case "Prisma": return skin.heading(33)
        default: return skin.heading(29)
        }
    }

    private func transform(_ phase: Double) -> Passage {
        Passage(motion:TransitionPlan(skin:skin.name,phase:phase,caption:caption,dragging:drag != 0,reduced:reduce))
    }

    private func words(_ t: Track) -> some View {
        let crt = skin.name == "Winamp"
        let centered = ["Linde","Brisa","Surco"].contains(skin.name)
        return VStack(alignment:centered ? .center : .leading,spacing:3) {
            credit(t.title,centered:centered).font(style)
                .foregroundStyle(crt ? Color(ink:0x9efd62) : skin.ink)
            credit(t.artist,centered:centered).font(crt ? .subheadline.monospaced() : .body.weight(.medium))
                .foregroundStyle(crt ? Color(ink:0xb0de9c) : skin.muted)
        }.accessibilityElement(children:.combine)
    }

    @Environment(\.dynamicTypeSize) private var fontSize
    @ViewBuilder private func credit(_ text: String,centered: Bool) -> some View {
        if fontSize.isAccessibilitySize {
            Text(text).fixedSize(horizontal:false,vertical:true)
                .multilineTextAlignment(centered ? .center : .leading)
                .frame(maxWidth:.infinity,alignment:centered ? .center : .leading)
        } else if centered {
            ViewThatFits(in:.horizontal) {
                Text(text).lineLimit(1).fixedSize()
                Marquee(label:text)
            }.frame(maxWidth:.infinity)
        } else { Marquee(label:text) }
    }

    var body: some View {
        let previous = blend.previous
        let blending = previous != nil && drag == 0
        let progress = blending ? 1-blend.fraction : drag
        ZStack {
            if drag != 0, let preview = r.neighbor(drag < 0 ? 1 : -1) {
                Group {
                    if caption { words(preview) }
                    else { NeighborArt(song:preview) }
                }.modifier(transform(drag + (drag < 0 ? 1 : -1)))
                    .accessibilityHidden(true).allowsHitTesting(false)
            } else if let last = previous {
                Group {
                    if caption { words(last) }
                    else { Art(song:last,url:blend.artwork,interactive:false) }
                }.modifier(transform(-blend.fraction))
                    .accessibilityHidden(true).allowsHitTesting(false)
            }
            Group {
                if caption { words(song) }
                else { Art(song:song,url:r.artwork) }
            }
            .id(song.id).transition(reduce || blending ? .identity : skin.change)
            .modifier(transform(progress))
        }
        .animation(reduce || blending || drag != 0 ? nil : .easeInOut(duration:0.36),value:song.id)
    }
}

struct Stage: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    let song: Track
    let drag: Double
    let drop: CGFloat

    var body: some View {
        GeometryReader { geo in
            let d = min(geo.size.width,geo.size.height)
            let floating = skin.name == "Ondia" || skin.name == "Brisa"
            let side = d * (floating ? 0.96 : 1)
            SongLayers(blend:r.blend,song:song,drag:drag)
                .frame(width:side,height:side)
                .shadow(color:.black.opacity(floating ? 0.16 : 0),radius:d*0.024,y:d*0.013)
                .frame(width:d,height:d)
                .scaleEffect(reduce ? 1 : max(0.62,1-drop/(2*d+1)))
                .offset(y:reduce ? 0 : drop*0.6)
                .opacity(1-min(0.7,Double(drop/200)))
                .position(x:geo.size.width/2,y:geo.size.height/2)
        }.aspectRatio(1,contentMode:.fit).clipped()
    }
}
