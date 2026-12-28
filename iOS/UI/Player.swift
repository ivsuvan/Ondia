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

    private var drag: Double {
        TransitionPlan.drag(slide,width:width,back:r.neighborIndex(-1) != nil,next:r.neighborIndex(1) != nil)
    }
    private var drop: CGFloat { slide.height > abs(slide.width) ? slide.height : 0 }
    private var loved: Bool { r.db.favorites.contains(song.id) }
    private var titleFirst: Bool { ["Pulso","Cyberpunk","Winamp"].contains(skin.name) }
    private var block: Bool { ["Cyberpunk","Cinta","Winamp"].contains(skin.name) }

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width, h = geo.size.height
            let split = w > 580 && (w > h * 1.12 || w > 900) && !type.isAccessibilitySize
            let compact = h < 620
            let padding: CGFloat = w < 360 ? 14 : 21
            ScrollView {
                VStack(spacing:compact ? 5 : 12) {
                    header
                    if skin.name == "iPod Classic" {
                        ClassicConsole(clock:r.meter,song:song,split:split,compact:compact,
                                       artwork:disc(side:compact ? 82 : 102),panel:$panel)
                        classicActions
                        tools
                    } else if split {
                        HStack(spacing:26) {
                            disc(side:min(w*0.42,max(165,h-88),500))
                            VStack(spacing:compact ? 3 : 16) {
                                title
                                console(compact:compact)
                                if h > 505 { nextRow }
                            }.frame(maxWidth:510)
                        }
                    } else {
                        if titleFirst { title }
                        let reservation: CGFloat = skin.name == "8 bits" ? (compact ? 398 : 442) : (compact ? 326 : 374)
                        disc(side:min(w-padding*2,max(164,h-reservation),516))
                        if !titleFirst { title }
                        console(compact:compact)
                        if h > 847 { nextRow }
                    }
                }
                .frame(maxWidth:split ? 1080 : 560)
                .padding(.horizontal,padding).padding(.vertical,compact ? 4 : 9)
                .frame(maxWidth:.infinity,minHeight:h,alignment:.center)
            }.scrollBounceBehavior(.basedOnSize)
        }
        .ondiaScreen()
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

    private var classicActions: some View {
        HStack(spacing:18) {
            Button { r.shuffleQueue() } label: { control("shuffle",active:r.settings.shuffle) }
                .disabled(r.trip != nil).accessibilityLabel("Aleatorio")
            Button { r.favorite(song) } label: { control(loved ? "heart.fill" : "heart",active:loved) }
                .accessibilityLabel("Favorito")
            if r.voice != nil {
                Button { r.deck.silence() } label: { control("speaker.slash") }.accessibilityLabel("Silenciar al DJ")
            }
            Button { r.settings.loop = (r.settings.loop+1)%3 } label: {
                control(r.settings.loop == 2 ? "repeat.1" : "repeat",active:r.settings.loop != 0)
            }.accessibilityLabel("Repetir")
        }.buttonStyle(.plain)
    }

    private var header: some View {
        HStack(spacing:5) {
            Button(action:minimize) {
                HStack(spacing:6) { Wordmark(); Image(systemName:"chevron.down").font(.caption.bold()) }
                    .frame(minHeight:44).contentShape(Rectangle())
            }.accessibilityLabel("Minimizar el reproductor")
            Spacer(minLength:0)
            HStack(spacing:1) {
                AirPlay().frame(width:44,height:44)
                Menu {
                    Button("Personalizar",systemImage:"paintpalette") { panel = .appearance }
                    Toggle(isOn:$r.settings.mix) { Label("Mezclar canciones",systemImage:"shuffle") }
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
                    Image(systemName:r.sleepUntil == nil ? "ellipsis" : "moon.fill").frame(width:44,height:44)
                }.accessibilityLabel("Opciones, aspecto y temporizador")
                Button { panel = .queue } label: {
                    Image(systemName:"text.line.first.and.arrowtriangle.forward").frame(width:44,height:44)
                }.accessibilityLabel("A continuación")
            }.padding(.horizontal,4).ondiaGlass(skin.hardEdges ? 8 : 24)
        }.font(.title3).buttonStyle(.plain).foregroundStyle(skin.ink)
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
                if y > 48 && y > abs(x) { minimize() }
                else if abs(x) > abs(y), abs(x) > 22, max(abs(x),abs(v.predictedEndTranslation.width)*0.45) > min(70,side*0.19),
                        let i = r.neighborIndex(x < 0 ? 1 : -1) { r.jump(i) }
            }
    }
    private func accepts(_ point: CGPoint,side: CGFloat) -> Bool {
        guard skin.name == "Surco" else { return true }
        return hypot(point.x-side/2,point.y-side/2) <= side*0.455*0.28
    }

    private var title: some View {
        let crt = skin.name == "Winamp"
        let stripe = skin.name == "Cyberpunk"
        return VStack(spacing:5) {
            if skin.name == "Linde" { Divider().overlay(skin.accent) }
            HStack(spacing:7) {
                Text("\(r.db.index+1) / \(r.db.queue.count)").monospacedDigit().layoutPriority(1)
                if let bpm = r.db.measures[song.id]?.bpm, bpm.isFinite && bpm > 0 && bpm < 1000 {
                    Text("·  \(Int(bpm.rounded())) BPM").layoutPriority(1)
                }
                Spacer(minLength:0)
                Text(song.album).truncationMode(.tail)
            }.font(.caption).lineLimit(1).foregroundStyle(skin.muted)
            HStack(spacing:8) {
                if stripe { Rectangle().fill(skin.accent).frame(width:5,height:56) }
                SongLayers(blend:r.blend,song:song,drag:drag,caption:true).clipped()
                Button { r.favorite(song) } label: {
                    Image(systemName:loved ? "heart.fill" : "heart").font(.title2).frame(width:44,height:44)
                        .foregroundStyle(crt ? Color(ink:0x9efd62) : loved ? skin.accent : skin.ink)
                        .symbolEffect(.bounce,value:reduce ? false : loved)
                }.buttonStyle(.plain).accessibilityLabel(loved ? "Quitar de favoritos" : "Añadir a favoritos")
            }.padding(crt ? 9 : 0)
                .background(crt ? Color(ink:0x060b0a) : Color.clear)
                .overlay { if crt { Rectangle().strokeBorder(skin.muted,lineWidth:2).allowsHitTesting(false) } }
            if ["Cinta","Linde"].contains(skin.name) { Divider().overlay(skin.accent) }
        }.contentShape(Rectangle()).simultaneousGesture(swipe(side:width,onDisc:false))
    }

    private func console(compact: Bool) -> some View {
        VStack(spacing:compact ? 1 : 8) {
            if let words = r.voice {
                Button { r.deck.silence() } label: {
                    HStack { Image(systemName:"waveform"); Marquee(label:words); Image(systemName:"speaker.slash") }
                        .frame(minHeight:36)
                }.font(.footnote).accessibilityLabel("Silenciar esta intervención").accessibilityValue(words)
            }
            if skin.name == "Cinta" { buttons(compact:compact) }
            SeekBar(clock:r.meter).id(song.id)
            if skin.name == "8 bits" {
                tools
                ArcadeControls().frame(maxWidth:385)
            } else {
                if skin.name != "Cinta" { buttons(compact:compact) }
                tools
            }
        }
    }

    private var tools: some View {
        let rounded = skin.hardEdges ? CGFloat(5) : 26
        return HStack(spacing:0) {
            Button { panel = .lyrics } label: {
                Label("Letra",systemImage:"text.quote").frame(maxWidth:.infinity,minHeight:44)
            }.accessibilityLabel("Letra")
            Button { r.settings.mix.toggle() } label: {
                Label("Mezcla",systemImage:"shuffle")
                    .foregroundStyle(r.settings.mix ? skin.accent : skin.muted)
                    .frame(maxWidth:.infinity,minHeight:44)
            }.accessibilityLabel("Mezcla").accessibilityValue(r.settings.mix ? "Activa" : "Inactiva")
            Button { panel = .sound } label: {
                Label("Sonido",systemImage:"slider.horizontal.3").frame(maxWidth:.infinity,minHeight:44)
            }.accessibilityLabel("Sonido")
        }
        .font(.subheadline.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.74)
        .buttonStyle(.plain).foregroundStyle(skin.ink).ondiaGlass(rounded)
    }

    private func buttons(compact: Bool) -> some View {
        let key = block
        let side: CGFloat = key ? 49 : compact ? 54 : 67
        let color = skin.name == "Brisa" ? Color(ink:skin.dark ? 0xffb48c : 0xb63c22) :
            (skin.name == "Ondia" ? skin.ink : skin.accent)
        return HStack(spacing:key ? 4 : 0) {
            Button { r.shuffleQueue() } label: {
                control("shuffle",active:r.settings.shuffle)
            }.disabled(r.trip != nil).accessibilityLabel("Aleatorio").accessibilityValue(r.settings.shuffle ? "Activo" : "Inactivo")
            if !key { Spacer(minLength:0) }
            Button { r.previous() } label: { control("backward.end.fill") }.accessibilityLabel("Anterior")
            if !key { Spacer(minLength:0) }
            Button { r.toggle() } label: {
                ZStack {
                    if r.loading { ProgressView().tint(skin.paper) }
                    else { Image(systemName:r.playing ? "pause.fill" : "play.fill").font(.title).contentTransition(.symbolEffect(.replace)) }
                }.frame(minWidth:side,maxWidth:key ? .infinity : side,minHeight:side)
                    .foregroundStyle(skin.name == "Linde" ? skin.accent : skin.paper)
                    .background {
                        if skin.name == "Linde" {
                            ChapterArch().stroke(skin.accent,lineWidth:1.6)
                            ChapterArch().stroke(skin.accent,lineWidth:0.8).padding(4)
                        } else if skin.name == "Cyberpunk" {
                            RoundedRectangle(cornerRadius:2).fill(color)
                        } else {
                            RoundedRectangle(cornerRadius:skin.hardEdges ? 2 : side/2).fill(color)
                        }
                    }
            }.accessibilityLabel(r.loading ? "Cancelar" : r.playing ? "Pausar" : "Reproducir")
            if !key { Spacer(minLength:0) }
            Button { r.next() } label: { control("forward.end.fill") }
                .accessibilityLabel("Siguiente").disabled(r.neighbor(1) == nil)
            if !key { Spacer(minLength:0) }
            Button { r.settings.loop = (r.settings.loop+1)%3 } label: {
                control(r.settings.loop == 2 ? "repeat.1" : "repeat",active:r.settings.loop != 0)
            }.accessibilityLabel("Repetir").accessibilityValue(r.settings.loop == 0 ? "Desactivado" : r.settings.loop == 1 ? "Cola" : "Canción")
        }.buttonStyle(.plain)
    }

    private func control(_ glyph: String,active: Bool? = nil) -> some View {
        let edge = block
        let ink = active.map { $0 ? skin.accent : skin.muted } ?? skin.ink
        return Image(systemName:glyph).font(active != nil || edge ? .title3 : .title)
            .foregroundStyle(ink)
            .frame(minWidth:44,maxWidth:edge ? .infinity : 44,minHeight:edge ? 48 : 44)
            .background(edge ? skin.panel : Color.clear)
            .overlay {
                if edge {
                    Rectangle().strokeBorder(skin.muted,lineWidth:1)
                    Rectangle().fill(skin.ink.opacity(0.22)).frame(height:4).frame(maxHeight:.infinity,alignment:.bottom)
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
