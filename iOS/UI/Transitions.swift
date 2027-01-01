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
    var showsNeighbors = false

    private var style: Font {
        switch skin.name {
        case "Ondia": return .custom(skin.displayFace,size:31,relativeTo:.title)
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
        let crt = skin.name == "Winamp" || skin.name == "Cinta"
        let centered = ["Linde","Brisa","Prisma"].contains(skin.name)
        let includeAlbum = skin.name == "Ondia" && !t.album.isEmpty && t.album != t.artist && r.trip == nil
        let byline = includeAlbum ? [t.artist,t.album].filter { !$0.isEmpty }.joined(separator:" · ") : t.artist
        let headline = skin.name == "Pulso" || skin.name == "Cyberpunk" ? t.title.localizedUppercase : t.title
        return VStack(alignment:centered ? .center : .leading,spacing:3) {
            credit(headline,centered:centered).font(style)
                .foregroundStyle(crt ? Color(ink:0x9efd62) : skin.ink)
            credit(byline,centered:centered).font(crt ? .subheadline.monospaced() : .body.weight(.medium))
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
            if drag != 0, !showsNeighbors, let preview = r.neighbor(drag < 0 ? 1 : -1) {
                Group {
                    if caption { words(preview) }
                    else { NeighborArt(song:preview) }
                }.modifier(transform(drag + (drag < 0 ? 1 : -1)))
                    .accessibilityHidden(true).allowsHitTesting(false)
            } else if drag == 0, let last = previous {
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
            .id(song.id).transition(reduce || blending ? .identity : showsNeighbors ? .opacity : skin.change)
            .modifier(transform(progress))
        }
        .animation(reduce || blending || drag != 0 ? nil : .easeInOut(duration:0.36),value:song.id)
    }
}

/// Las portadas laterales son las de la cola efectiva, incluido su orden
/// aleatorio y el salto entre extremos cuando se repite la cola.
private struct QueueSleeves: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.accessibilityReduceMotion) private var reduce
    @ObservedObject var blend: BlendReadout
    let song: Track
    let drag: Double
    let side: CGFloat

    var body: some View {
        let previous = r.neighbor(-1), next = r.neighbor(1)
        let pair = previous != nil || next != nil
        ZStack {
            if let previous { sleeve(previous, direction:-1) }
            if let next { sleeve(next, direction:1) }
            SongLayers(blend:blend,song:song,drag:drag,showsNeighbors:pair && !reduce)
                .frame(width:side,height:side)
                .shadow(color:.black.opacity(0.19),radius:side*0.034,y:side*0.017)
        }
        .frame(width:side,height:side)
        .accessibilityElement(children:.ignore)
        .accessibilityLabel("Portada de \(song.title), de \(song.artist)")
        .accessibilityActions {
            if let previous {
                Button("Anterior, \(previous.title), de \(previous.artist)") { play(-1,previous) }
            }
            if let next {
                Button("Siguiente, \(next.title), de \(next.artist)") { play(1,next) }
            }
        }
    }

    private func play(_ offset: Int,_ target: Track) {
        guard song.id == r.current?.id, target.id == r.neighbor(offset)?.id,
              let index = r.neighborIndex(offset) else { return }
        r.jump(index)
    }

    private func sleeve(_ track: Track,direction: Int) -> some View {
        let pose = SleevePose(direction:direction,drag:drag,reduced:reduce)
        // Al mezclar, SongLayers ya dibuja la pista saliente en movimiento.
        // Esperar al último tramo evita verla duplicada en el lado izquierdo.
        let reveal = blend.previous == nil || drag != 0 ? 1 : max(0,4*blend.fraction-3)
        return NeighborArt(song:track).id(track.id)
            .frame(width:side,height:side)
            .scaleEffect(pose.scale)
            .rotationEffect(.degrees(pose.tilt))
            .offset(x:side*pose.offset,y:side*pose.lift)
            .opacity(reveal*pose.opacity)
            .zIndex(pose.depth)
            .accessibilityHidden(true).allowsHitTesting(false)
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
            let floating = skin.name == "Brisa"
            let side = d * (floating ? 0.96 : 1)
            Group {
                if skin.name == "Ondia" {
                    QueueSleeves(blend:r.blend,song:song,drag:drag,side:d)
                } else {
                    SongLayers(blend:r.blend,song:song,drag:drag)
                        .frame(width:side,height:side)
                        .shadow(color:.black.opacity(floating ? 0.16 : 0),radius:d*0.024,y:d*0.013)
                }
            }
                .frame(width:d,height:d)
                .scaleEffect(reduce ? 1 : max(0.62,1-drop/(2*d+1)))
                .offset(y:reduce ? 0 : drop*0.6)
                .opacity(1-min(0.7,Double(drop/200)))
                .position(x:geo.size.width/2,y:geo.size.height/2)
        }
        .clipShape(Rectangle().inset(by:skin.name == "Ondia" ? -26 : 0))
    }
}
