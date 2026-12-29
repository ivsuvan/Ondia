// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

enum Panel: String, Identifiable {
    case lyrics = "Letra", queue = "A continuación", sound = "Sonido", appearance = "Personalizar"
    var id: String { rawValue }
}

struct Player: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.dynamicTypeSize) private var type
    let song: Track
    let minimize: () -> Void
    @State private var panel: Panel?
    @GestureState private var slide: CGSize = .zero
    @State private var width: CGFloat = 300
    @State private var scrollable = false

    private var drag: Double {
        TransitionPlan.drag(slide,width:width,back:r.neighborIndex(-1) != nil,next:r.neighborIndex(1) != nil)
    }
    private var drop: CGFloat { !scrollable && slide.height > abs(slide.width) ? slide.height : 0 }
    private var loved: Bool { r.db.favorites.contains(song.id) }
    private var block: Bool { ["Cyberpunk","Cinta","Winamp"].contains(skin.name) }

    var body: some View {
        GeometryReader { geo in
            let viewport = geo.size.height
            let layout = PlayerLayout(skin:skin.name,size:geo.size,largeType:type.isAccessibilitySize,speaking:r.voice != nil)
            ScrollView {
                VStack(spacing:layout.gap) {
                    header
                    if layout.edition == .wheel {
                        ClassicConsole(clock:r.meter,song:song,split:layout.split,compact:layout.compact,
                                       artwork:disc(side:layout.side),panel:$panel)
                        classicActions
                        tools
                    } else if layout.split {
                        HStack(spacing:24) {
                            disc(side:layout.side)
                            VStack(spacing:layout.gap) {
                                title
                                console(layout)
                                if layout.previewQueue { nextRow }
                            }.frame(maxWidth:510)
                        }
                    } else {
                        portrait(layout)
                        if layout.previewQueue { nextRow }
                    }
                }
                .frame(maxWidth:layout.total)
                .padding(.horizontal,layout.inset).padding(.vertical,layout.inset/3)
                .onGeometryChange(for:Bool.self) { $0.size.height > viewport + 1 } action: { scrollable = $0 }
                .frame(maxWidth:.infinity,minHeight:geo.size.height,alignment:.center)
            }.scrollBounceBehavior(.basedOnSize)
        }
        .background { PlayerBackdrop(song:song,url:r.artwork).ignoresSafeArea() }
        .sheet(item:$panel) { item in
            if item == .appearance { AppearanceSheet() }
            else {
                NavigationStack {
                    Group {
                        switch item {
                        case .lyrics: Lyrics(clock:r.meter)
                        case .queue: QueueView()
                        case .sound: SoundView()
                        case .appearance: EmptyView()
                        }
                    }
                    .navigationTitle(item.rawValue)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement:.confirmationAction) { Button("Listo") { panel = nil } }
                    }
                }.presentationDetents(item == .sound ? [.medium,.large] : [.large]).ondiaSheet()
            }
        }
        .sensoryFeedback(.selection,trigger:loved)
    }

    @ViewBuilder private func portrait(_ layout: PlayerLayout) -> some View {
        switch layout.edition {
        case .poster:
            title
            disc(side:layout.side)
            console(layout)
        case .prism where layout.overlayTitle:
            ZStack(alignment:.bottom) {
                disc(side:layout.side)
                LinearGradient(colors:[.clear,.black.opacity(0.86)],startPoint:.top,endPoint:.bottom)
                    .frame(height:layout.side*0.52).allowsHitTesting(false)
                credits(overCover:true).environment(\.skin,Skin("Prisma",dark:true))
                    .padding(.horizontal,16).padding(.bottom,16)
            }.frame(width:layout.side)
            .clipShape(RoundedRectangle(cornerRadius:skin.radius,style:.continuous))
            console(layout)
        case .signal:
            title
            HStack(spacing:8) {
                disc(side:min(layout.side,max(0,layout.total-54)))
                VStack(spacing:2) {
                    shuffle
                    repeatButton
                }.frame(width:46)
            }
            console(layout)
        case .rack:
            VStack(spacing:6) {
                disc(side:layout.side)
                title
                narration
                timeline
                buttons(layout)
            }.padding(9).background(skin.panel)
            .overlay(Rectangle().strokeBorder(skin.ink.opacity(0.4),lineWidth:1.5).allowsHitTesting(false))
            tools
        case .chapter:
            title
            disc(side:layout.side)
            console(layout)
        case .postcard:
            disc(side:layout.side)
            title
            narration
            buttons(layout)
            timeline
            tools
        default:
            disc(side:layout.side)
            title
            console(layout)
        }
    }

    private var classicActions: some View {
        HStack(spacing:18) {
            shuffle
            favorite(overCover:false)
            if r.voice != nil {
                Button { r.deck.silence() } label: { control("speaker.slash") }.accessibilityLabel("Silenciar al DJ")
            }
            repeatButton
        }.buttonStyle(.plain)
    }

    private var header: some View {
        PlayerGlassGroup {
            HStack(spacing:8) {
                Button(action:minimize) {
                    Image(systemName:"chevron.down").frame(width:44,height:44).playingSurface()
                }.accessibilityLabel("Minimizar el reproductor")
                VStack(alignment:.leading,spacing:2) {
                    HStack(spacing:5) {
                        Image(systemName:r.trip != nil ? "airplane" : r.settings.dj ? "mic.fill" : "waveform")
                            .foregroundStyle(skin.accent).accessibilityHidden(true)
                        Text(r.trip?.name ?? (r.settings.dj ? "Radio con DJ" : "En el aire"))
                    }.font(.caption.weight(.medium)).foregroundStyle(skin.ink)
                    Text(song.album.isEmpty ? song.artist : song.album).font(.subheadline.bold())
                }
                .frame(maxWidth:.infinity,alignment:.leading).padding(.leading,4)
                .lineLimit(1).accessibilityElement(children:.combine)
                Button { panel = .appearance } label: {
                    Image(systemName:"paintpalette").frame(width:44,height:44).playingSurface()
                }.accessibilityLabel("Personalizar").accessibilityValue(skin.name)
                Menu {
                    Button("A continuación",systemImage:"list.bullet") { panel = .queue }
                    Button("Personalizar",systemImage:"paintpalette") { panel = .appearance }
                    Toggle(isOn:$r.settings.mix) { Label("Mezclar canciones",systemImage:"waveform.path") }
                    if r.trip == nil {
                        Toggle(isOn:$r.settings.dj) { Label("DJ",systemImage:"mic") }
                    }
                    Menu {
                        if let end = r.sleepUntil {
                            Text("Hasta las \(end.formatted(date:.omitted,time:.shortened))")
                            Button("Cancelar temporizador",role:.destructive) { r.sleepUntil = nil }
                        }
                        ForEach([10,20,30,45,60,90],id:\.self) { minutes in
                            Button("\(minutes) minutos") { r.sleepUntil = Date().addingTimeInterval(Double(minutes*60)) }
                        }
                    } label: { Label("Temporizador",systemImage:"moon.zzz") }
                    Section { SongActions(song:song) }
                } label: {
                    Image(systemName:r.sleepUntil == nil ? "ellipsis" : "moon.fill").frame(width:44,height:44).playingSurface()
                }.accessibilityLabel("Opciones y temporizador")
            }
            .font(.system(size:18,weight:.semibold)).buttonStyle(.plain).foregroundStyle(skin.ink)
        }
    }

    private func disc(side: CGFloat) -> some View {
        Stage(song:song,drag:drag,drop:drop)
            .frame(width:side,height:side)
            .onChange(of:side,initial:true) { _,size in width = size }
            .contentShape(Rectangle())
            .simultaneousGesture(swipe(side:side))
            .simultaneousGesture(TapGesture(count:2).onEnded {
                if skin.name != "Surco" { r.favorite(song) }
            })
            .accessibilityAction(named:"Minimizar") { minimize() }
    }

    private func swipe(side: CGFloat, onDisc: Bool = true) -> some Gesture {
        DragGesture(minimumDistance:12,coordinateSpace:.local)
            .updating($slide) { v,s,_ in
                guard !onDisc || accepts(v.startLocation,side:side) else { return }
                s = v.translation
            }.onEnded { v in
                guard !onDisc || accepts(v.startLocation,side:side) else { return }
                let x = v.translation.width, y = v.translation.height
                if !scrollable && y > 48 && y > abs(x) { minimize() }
                else if abs(x) > abs(y), abs(x) > 22, max(abs(x),abs(v.predictedEndTranslation.width)*0.45) > min(70,side*0.19),
                        let i = r.neighborIndex(x < 0 ? 1 : -1) { r.jump(i) }
            }
    }
    private func accepts(_ point: CGPoint,side: CGFloat) -> Bool {
        guard skin.name == "Surco" else { return true }
        return hypot(point.x-side/2,point.y-side/2) <= side*0.455*0.28
    }

    private var title: some View { credits(overCover:false) }

    private func credits(overCover: Bool) -> some View {
        let crt = skin.name == "Winamp"
        let stripe = skin.name == "Cyberpunk"
        let centered = ["Linde","Brisa","Surco"].contains(skin.name) && !type.isAccessibilitySize
        return VStack(spacing:6) {
            if skin.name == "Linde" { Divider().overlay(skin.accent) }
            HStack(spacing:8) {
                if stripe { Rectangle().fill(skin.accent).frame(width:5,height:56) }
                if centered {
                    Text(String(format:"%02d",r.db.index+1)).monospacedDigit()
                        .font(.subheadline).foregroundStyle(skin.muted).frame(width:44)
                        .accessibilityLabel("Pista \(r.db.index+1)")
                }
                SongLayers(blend:r.blend,song:song,drag:drag,caption:true).clipped()
                favorite(overCover:overCover)
            }.padding(crt ? 9 : 0)
                .background(crt ? Color(ink:0x060b0a) : Color.clear)
                .overlay { if crt { Rectangle().strokeBorder(skin.muted,lineWidth:2).allowsHitTesting(false) } }
            if ["Cinta","Linde"].contains(skin.name) { Divider().overlay(skin.accent) }
        }.contentShape(Rectangle()).simultaneousGesture(swipe(side:width,onDisc:false))
    }

    private func favorite(overCover: Bool) -> some View {
        let palette = overCover ? Skin("Prisma",dark:true) : skin
        return Button { r.favorite(song) } label: {
            Image(systemName:loved ? "heart.fill" : "heart")
                .font(.system(size:24,weight:.medium)).frame(width:44,height:44)
                .foregroundStyle(skin.name == "Winamp" ? Color(ink:0x9efd62) : loved ? palette.accent : palette.ink)
                .symbolEffect(.bounce,value:reduce ? false : loved)
                .contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityLabel(loved ? "Quitar de favoritos" : "Añadir a favoritos")
    }

    @ViewBuilder private var narration: some View {
        if let words = r.voice {
            Button { r.deck.silence() } label: {
                HStack(spacing:10) {
                    Image(systemName:"waveform").foregroundStyle(skin.accent)
                    Marquee(label:words)
                    Image(systemName:"speaker.slash")
                }.font(.footnote.weight(.medium)).padding(.horizontal,15).frame(minHeight:44)
                    .playingSurface()
            }.buttonStyle(.plain).foregroundStyle(skin.ink)
                .accessibilityLabel("Silenciar esta intervención").accessibilityValue(words)
        }
    }

    private var timeline: some View { SeekBar(clock:r.meter).id(song.id) }

    private func console(_ layout: PlayerLayout) -> some View {
        VStack(spacing:layout.gap) {
            narration
            if layout.edition == .tape {
                buttons(layout)
                timeline
            } else if layout.edition == .arcade {
                timeline
                ArcadeControls().frame(maxWidth:385)
            } else {
                timeline
                buttons(layout)
            }
            tools
        }
    }

    private var tools: some View {
        HStack(spacing:0) {
            AirPlay().frame(width:44,height:44)
            Spacer(minLength:0)
            tool("quote.bubble","Letra") { panel = .lyrics }
            Spacer(minLength:0)
            tool("waveform.path","Mezclar canciones",active:r.settings.mix) { r.settings.mix.toggle() }
                .accessibilityValue(r.settings.mix ? "Activa" : "Inactiva")
            Spacer(minLength:0)
            tool("slider.horizontal.3","Sonido") { panel = .sound }
            Spacer(minLength:0)
            tool("list.bullet","A continuación") { panel = .queue }
                .accessibilityValue("Pista \(r.db.index+1) de \(r.db.queue.count)")
        }
        .buttonStyle(.plain).foregroundStyle(skin.ink)
        .padding(.horizontal,skin.hardEdges ? 5 : 10).frame(minHeight:48)
        .ondiaGlass(skin.hardEdges ? 4 : 26)
    }

    private func tool(_ icon: String,_ label: String,active: Bool = false,perform: @escaping () -> Void) -> some View {
        Button(action:perform) {
            Image(systemName:icon).font(.system(size:19,weight:.medium))
                .frame(width:44,height:44).contentShape(Rectangle())
                .foregroundStyle(active ? skin.accent : skin.ink)
                .overlay(alignment:.bottom) {
                    if active { Circle().fill(skin.accent).frame(width:4,height:4).padding(.bottom,3) }
                }
        }.accessibilityLabel(label)
    }

    private var shuffle: some View {
        Button { r.shuffleQueue() } label: { control("shuffle",active:r.settings.shuffle) }
            .buttonStyle(.plain).disabled(r.trip != nil).accessibilityLabel("Aleatorio")
            .accessibilityValue(r.settings.shuffle ? "Activo" : "Inactivo")
    }
    private var repeatButton: some View {
        Button { r.settings.loop = (r.settings.loop+1)%3 } label: {
            control(r.settings.loop == 2 ? "repeat.1" : "repeat",active:r.settings.loop != 0)
        }.buttonStyle(.plain).accessibilityLabel("Repetir")
            .accessibilityValue(r.settings.loop == 0 ? "Desactivado" : r.settings.loop == 1 ? "Cola" : "Canción")
    }

    private func buttons(_ layout: PlayerLayout) -> some View {
        let side = layout.play
        let separate = layout.edition == .signal && !layout.split
        return HStack(spacing:block ? 4 : 0) {
            if !separate { shuffle }
            if !block { Spacer(minLength:0) }
            Button { r.previous() } label: { control("backward.fill") }.accessibilityLabel("Anterior")
            if !block { Spacer(minLength:0) }
            Button { r.toggle() } label: {
                ZStack {
                    if r.loading { ProgressView().tint(skin.name == "Linde" ? skin.accent : skin.paper) }
                    else {
                        Image(systemName:r.playing ? "pause.fill" : "play.fill")
                            .font(.system(size:side*0.42,weight:.bold))
                            .offset(x:r.playing ? 0 : 1)
                            .contentTransition(.symbolEffect(.replace))
                    }
                }
                .frame(minWidth:side,maxWidth:block ? .infinity : side,minHeight:side)
                .foregroundStyle(skin.name == "Linde" ? skin.accent : skin.paper)
                .modifier(PlayFace(side:side))
            }.accessibilityLabel(r.loading ? "Cancelar" : r.playing ? "Pausar" : "Reproducir")
            if !block { Spacer(minLength:0) }
            Button { r.next() } label: { control("forward.fill") }
                .accessibilityLabel("Siguiente").disabled(r.neighbor(1) == nil)
            if !block { Spacer(minLength:0) }
            if !separate { repeatButton }
        }.buttonStyle(.plain)
    }

    private func control(_ glyph: String,active: Bool? = nil) -> some View {
        let edge = block
        let ink = active.map { $0 ? skin.accent : skin.muted } ?? skin.ink
        return Image(systemName:glyph).font(.system(size:active != nil || edge ? 20 : 26,weight:.semibold))
            .foregroundStyle(ink)
            .frame(minWidth:44,maxWidth:edge ? .infinity : 44,minHeight:edge ? 50 : 44)
            .background(edge ? skin.panel : Color.clear)
            .overlay {
                if edge {
                    Rectangle().strokeBorder(skin.muted,lineWidth:1)
                    Rectangle().fill(skin.ink.opacity(0.22)).frame(height:4).frame(maxHeight:.infinity,alignment:.bottom)
                }
                if active == true {
                    Circle().fill(ink).frame(width:4,height:4).frame(maxHeight:.infinity,alignment:.bottom).padding(.bottom,6)
                }
            }.contentShape(Rectangle())
    }

    @ViewBuilder private var nextRow: some View {
        if let next = r.neighbor(1) {
            Button { panel = .queue } label: {
                HStack(spacing:12) {
                    Thumb(t:next,size:42)
                    VStack(alignment:.leading,spacing:2) {
                        Text("A continuación").font(.caption).foregroundStyle(skin.muted)
                        Marquee(label:next.title + " · " + next.artist).font(.subheadline)
                    }
                    Image(systemName:"chevron.right").font(.caption)
                }.padding(.vertical,4).contentShape(Rectangle())
            }.buttonStyle(.plain).foregroundStyle(skin.ink)
        }
    }
}

private struct PlayFace: ViewModifier {
    @Environment(\.skin) private var skin
    let side: CGFloat
    func body(content: Content) -> some View {
        if skin.name == "Linde" {
            content.background {
                ChapterArch().stroke(skin.accent,lineWidth:1.6)
                ChapterArch().stroke(skin.accent,lineWidth:0.8).padding(4)
            }.contentShape(Rectangle())
        } else if skin.hardEdges {
            content.background(skin.accent,in:RoundedRectangle(cornerRadius:2))
                .overlay(alignment:.bottom) { Rectangle().fill(.black.opacity(0.27)).frame(height:4) }
        } else {
            content.playingSurface(radius:side/2,primary:true)
        }
    }
}
