// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

enum Panel: String, Identifiable {
    case lyrics = "Letra", queue = "Cola", sound = "Sonido", appearance = "Personalizar"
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

    var body: some View {
        GeometryReader { geo in
            let viewport = geo.size.height
            let layout = PlayerLayout(skin:skin.name,size:geo.size,largeType:type.isAccessibilitySize,speaking:r.voice != nil)
            ScrollView {
                VStack(spacing:layout.gap) {
                    if layout.edition == .cover { stationHeader(layout) }
                    else { header }
                    if layout.edition == .cover {
                        stationPlayer(layout)
                    } else if layout.edition == .wheel {
                        ClassicConsole(clock:r.meter,song:song,split:layout.split,compact:layout.compact,side:layout.side,
                                       artwork:disc(side:layout.side),panel:$panel)
                        classicActions
                        tools
                    } else if layout.split {
                        HStack(spacing:24) {
                            disc(side:layout.side)
                                .offset(x:layout.edition == .platter ? -layout.inset : 0)
                            VStack(spacing:layout.gap) {
                                title
                                console(layout)
                                if layout.previewQueue { stationNext }
                            }.frame(maxWidth:510)
                        }
                    } else {
                        portrait(layout)
                        if layout.previewQueue { stationNext }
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
                }.presentationDetents(item == .lyrics || type.isAccessibilitySize ? [.large] : [.medium,.large]).ondiaSheet()
            }
        }
        .sensoryFeedback(.selection,trigger:loved)
    }

    // La edición principal comparte el transporte, las acciones y el reloj
    // con las demás. Solo cambia qué está junto a la carátula y en qué orden.
    private func stationHeader(_ layout: PlayerLayout) -> some View {
        HStack(spacing:2) {
            Button(action:minimize) {
                Image(systemName:"chevron.down").frame(width:44,height:44).contentShape(Rectangle())
            }.accessibilityLabel("Minimizar el reproductor")
            if !layout.previewQueue && r.voice != nil {
                narration
            } else {
                Button { panel = .appearance } label: {
                    HStack(spacing:8) {
                        Wordmark().dynamicTypeSize(...DynamicTypeSize.xxLarge)
                        Image(systemName:"paintpalette").font(.system(size:15)).foregroundStyle(skin.muted)
                    }.frame(minHeight:44).contentShape(Rectangle())
                }.accessibilityLabel("Personalizar Ondia").accessibilityValue(skin.name)
                Spacer(minLength:0)
            }
            AirPlay().frame(width:44,height:44).accessibilityLabel("Salida de audio")
            Button { panel = .queue } label: {
                Image(systemName:"music.note.list").frame(width:44,height:44).contentShape(Rectangle())
            }.accessibilityLabel("Cola").accessibilityValue("Pista \(r.db.index+1) de \(r.db.queue.count)")
        }
        .padding(.horizontal,-8)
        .buttonStyle(.plain).foregroundStyle(skin.ink).font(.system(size:19,weight:.medium))
    }

    @ViewBuilder private func stationPlayer(_ layout: PlayerLayout) -> some View {
        if layout.split {
            HStack(spacing:32) {
                disc(side:layout.side)
                stationControls(layout)
                    .frame(maxWidth:510)
            }
        } else {
            disc(side:layout.side)
                .padding(.vertical,layout.gap/2)
            stationControls(layout)
        }
    }

    private var recordLabel: some View {
        let album = song.album.isEmpty ? song.genre : song.album
        let context = r.trip?.name ?? album
        return HStack(spacing:10) {
            Text(String(format:"%02d  /  %02d",r.db.index+1,r.db.queue.count))
                .font(.caption.monospacedDigit().weight(.medium)).layoutPriority(1)
                .accessibilityLabel("Pista \(r.db.index+1) de \(r.db.queue.count)")
            Rectangle().fill(skin.ink.opacity(0.17)).frame(minWidth:12,maxWidth:.infinity)
                .frame(height:1).accessibilityHidden(true)
            if !context.isEmpty {
                if r.trip != nil { Image(systemName:"airplane").accessibilityLabel("Viaje") }
                Text(context).font(.footnote.weight(.medium)).lineLimit(type.isAccessibilitySize ? nil : 1)
                    .multilineTextAlignment(.trailing).layoutPriority(0.5)
            }
        }.foregroundStyle(skin.muted).accessibilityElement(children:.combine)
    }

    private func stationControls(_ layout: PlayerLayout) -> some View {
        let roomy = layout.split && !layout.compact
        let spacing = roomy ? layout.gap : layout.gap/2
        return VStack(spacing:0) {
            if r.trip != nil {
                recordLabel.padding(.bottom,5)
            }
            HStack(spacing:0) {
                SongLayers(blend:r.blend,song:song,drag:drag,caption:true)
                    .clipped().padding(.trailing,6)
                    .contentShape(Rectangle()).simultaneousGesture(swipe(side:width,onDisc:false))
                favorite(overCover:false)
                options
            }.foregroundStyle(skin.ink).buttonStyle(.plain)
            timeline(layout).padding(.top,roomy ? layout.gap : 0)
            buttons(layout).padding(.vertical,spacing)
            stationTools
            if layout.previewQueue {
                VStack(spacing:0) {
                    Divider().overlay(skin.ink.opacity(0.10))
                    Group {
                        if r.voice != nil { narration }
                        else { stationNext }
                    }.frame(minHeight:55)
                }.padding(.top,spacing)
            }
        }
    }

    private var stationNext: some View {
        let repeating = r.settings.loop == 2
        let next = repeating ? song : r.neighbor(1)
        return Button { panel = .queue } label: {
            HStack(spacing:11) {
                if let next {
                    Thumb(t:next,size:40).id(next.id)
                    VStack(alignment:.leading,spacing:2) {
                        Text(repeating ? "Se repite" : "Después")
                            .font(.caption).foregroundStyle(skin.muted)
                        Marquee(label:[next.title,next.artist].filter { !$0.isEmpty }.joined(separator:" · "))
                            .font(.subheadline.weight(.semibold))
                    }
                } else {
                    Image(systemName:"music.note.list").frame(width:40)
                    Text("Fin de la cola").font(.subheadline.weight(.medium))
                    Spacer(minLength:0)
                }
                if !type.isAccessibilitySize && r.trip == nil {
                    Text(String(format:"%02d / %02d",r.db.index+1,r.db.queue.count))
                        .font(.caption.monospacedDigit()).foregroundStyle(skin.muted)
                        .accessibilityLabel("Pista \(r.db.index+1) de \(r.db.queue.count)")
                }
                Image(systemName:"chevron.right").font(.footnote.weight(.semibold))
                    .foregroundStyle(skin.muted).frame(width:22)
            }.frame(maxWidth:.infinity,minHeight:55).contentShape(Rectangle())
        }.buttonStyle(.plain).foregroundStyle(skin.ink).accessibilityHint("Abre la cola")
    }

    private var stationTools: some View {
        let bpm = r.db.measures[song.id]?.bpm ?? 0
        let tempo = bpm.isFinite && bpm >= 1 && bpm < 1000 ? "\(Int(bpm.rounded())) BPM" : "Mezcla"
        return HStack(spacing:0) {
            stationTool("text.quote","Letra") { panel = .lyrics }
            stationTool("waveform.path",tempo,active:r.settings.mix) { r.settings.mix.toggle() }
                .accessibilityLabel("Mezclar canciones")
                .accessibilityValue(tempo + (r.settings.mix ? ", activado" : ", desactivado"))
            stationTool("slider.horizontal.3","Sonido") { panel = .sound }
        }.buttonStyle(.plain)
    }

    private func stationTool(_ icon: String,_ label: String,active: Bool = false,
                             action: @escaping () -> Void) -> some View {
        Button(action:action) {
            ViewThatFits(in:.horizontal) {
                HStack(spacing:6) {
                    Image(systemName:icon)
                    Text(label)
                }.font(.subheadline.weight(.medium)).fixedSize()
                Image(systemName:icon).font(.system(size:19,weight:.medium))
            }
            .frame(maxWidth:.infinity,minHeight:44).contentShape(Rectangle())
            .foregroundStyle(active ? skin.accent : skin.muted)
            .overlay(alignment:.bottom) {
                if active { Circle().fill(skin.accent).frame(width:4,height:4).padding(.bottom,2) }
            }
        }.accessibilityLabel(label)
    }

    @ViewBuilder private func portrait(_ layout: PlayerLayout) -> some View {
        switch layout.edition {
        case .platter:
            title
            // El corte cae en el borde de la mesa y no en el margen de los títulos.
            disc(side:layout.side)
                .frame(maxWidth:.infinity,alignment:.leading)
                .padding(.leading,-layout.inset)
            console(layout)
        case .tape:
            title
            disc(side:layout.side)
            console(layout)
        case .arcade:
            VStack(spacing:0) {
                timeline(layout).padding(.horizontal,10)
                disc(side:layout.side)
                credits(overCover:true).padding(.horizontal,10).padding(.vertical,4)
            }.frame(width:max(248,layout.side))
                .background(Color(ink:0x141333))
                .environment(\.skin,Skin("8 bits",dark:true))
                .overlay(Rectangle().strokeBorder(Color(ink:0x100e27),lineWidth:3).allowsHitTesting(false))
            narration
            tools
            ArcadeControls().frame(maxWidth:385)
        case .prism where layout.overlayTitle:
            // No agrandar el póster de una ventana compacta hasta perder
            // los extremos de la imagen. El título tiene su propio contraste.
            let span = max(layout.side,min(layout.total + 2*layout.inset,layout.side*1.25))
            ZStack(alignment:.bottom) {
                disc(side:span)
                    .frame(width:span,height:layout.side,alignment:.center).clipped()
                LinearGradient(colors:[.clear,.black.opacity(0.92)],startPoint:.top,endPoint:.bottom)
                    .frame(height:layout.side*0.60).allowsHitTesting(false)
                credits(overCover:true).environment(\.skin,Skin("Prisma",dark:true))
                    .padding(.horizontal,18).padding(.bottom,16)
            }.frame(width:span,height:layout.side)
                .mask(LinearGradient(stops:[.init(color:.clear,location:0),
                                            .init(color:.black,location:0.11),
                                            .init(color:.black,location:1)],
                                     startPoint:.top,endPoint:.bottom))
                .frame(width:layout.total)
            console(layout)
        case .rack:
            VStack(spacing:6) {
                disc(side:layout.side)
                title
                narration
                timeline(layout)
                buttons(layout)
            }.padding(9).background(skin.panel)
            .overlay(Rectangle().strokeBorder(skin.ink.opacity(0.4),lineWidth:1.5).allowsHitTesting(false))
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
                        Text(r.trip?.name ?? skin.name).font(skin.heading(16))
                    }.font(.caption.weight(.medium)).foregroundStyle(skin.ink)
                    Text(song.album.isEmpty ? song.artist : song.album).font(.caption.weight(.medium)).foregroundStyle(skin.muted)
                }
                .frame(maxWidth:.infinity,alignment:.leading).padding(.leading,4)
                .lineLimit(1).accessibilityElement(children:.combine)
                Button { panel = .appearance } label: {
                    Image(systemName:"paintpalette").frame(width:44,height:44).playingSurface()
                }.accessibilityLabel("Personalizar").accessibilityValue(skin.name)
                options
            }
            .font(.system(size:18,weight:.semibold)).buttonStyle(.plain).foregroundStyle(skin.ink)
        }
    }

    private var options: some View {
        Menu {
            Button("Cola",systemImage:"list.bullet") { panel = .queue }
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
            let glyph = Image(systemName:r.sleepUntil == nil ? "ellipsis" : "moon.fill")
                .frame(width:44,height:44).contentShape(Rectangle())
            if skin.name == "Ondia" { glyph.font(.system(size:20,weight:.semibold)) }
            else { glyph.playingSurface() }
        }.accessibilityLabel("Opciones y temporizador")
    }

    private func disc(side: CGFloat) -> some View {
        let height = skin.name == "Ondia" ? side * PlayerLayout.jacketRatio : side
        return Stage(song:song,drag:drag,drop:drop)
            .frame(width:side,height:height)
            .onChange(of:side,initial:true) { _,size in width = size }
            .contentShape(Rectangle())
            .simultaneousGesture(swipe(side:side))
            .simultaneousGesture(TapGesture(count:2).onEnded {
                if skin.name != "Surco" { r.favorite(song) }
            })
            .accessibilityAction(named:"Minimizar") { minimize() }
            .accessibilityAction(named:"Abrir la cola") { panel = .queue }
    }

    private func swipe(side: CGFloat, onDisc: Bool = true) -> some Gesture {
        DragGesture(minimumDistance:12,coordinateSpace:.local)
            .updating($slide) { v,s,_ in
                guard !onDisc || accepts(v.startLocation,side:side) else { return }
                s = v.translation
            }.onEnded { v in
                guard !onDisc || accepts(v.startLocation,side:side) else { return }
                let result = SleeveGesture.resolve(v.translation,predictedX:v.predictedEndTranslation.width,
                                                   width:side,scrolling:scrollable,
                                                   allowQueue:onDisc && skin.name == "Ondia")
                switch result {
                case .minimize: minimize()
                case .showQueue: panel = .queue
                case .previous, .next:
                    if let i = r.neighborIndex(result == .next ? 1 : -1) { r.jump(i) }
                case .none: break
                }
            }
    }
    private func accepts(_ point: CGPoint,side: CGFloat) -> Bool {
        guard skin.name == "Surco" else { return true }
        return PlatterGeometry(side:side).acceptsSwipe(point)
    }

    private var title: some View { credits(overCover:false) }

    private func credits(overCover: Bool) -> some View {
        let palette = overCover ? Skin(skin.name,dark:true) : skin
        let crt = skin.name == "Winamp" || skin.name == "Cinta"
        let stripe = skin.name == "Cyberpunk"
        let centered = ["Linde","Brisa","Prisma"].contains(skin.name) && !type.isAccessibilitySize
        return VStack(spacing:6) {
            if skin.name == "Linde" { Divider().overlay(skin.accent) }
            HStack(spacing:8) {
                if stripe { Rectangle().fill(skin.accent).frame(width:5,height:56) }
                if centered {
                    Text(String(format:"%02d",r.db.index+1)).monospacedDigit()
                        .font(.subheadline).foregroundStyle(palette.muted).frame(width:44)
                        .accessibilityLabel("Pista \(r.db.index+1)")
                }
                SongLayers(blend:r.blend,song:song,drag:drag,caption:true).clipped()
                favorite(overCover:overCover)
            }.padding(crt ? 9 : 0)
                .background(crt ? Color(ink:0x060b0a) : Color.clear)
                .overlay { if crt { Rectangle().strokeBorder(skin.muted,lineWidth:2).allowsHitTesting(false) } }
            if skin.name == "Linde" { Divider().overlay(skin.accent) }
        }.contentShape(Rectangle()).simultaneousGesture(swipe(side:width,onDisc:false))
    }

    private func favorite(overCover: Bool) -> some View {
        let palette = overCover ? Skin(skin.name,dark:true) : skin
        return Button { r.favorite(song) } label: {
            Image(systemName:loved ? "heart.fill" : "heart")
                .font(.system(size:24,weight:.medium)).frame(width:44,height:44)
                .foregroundStyle(["Winamp","Cinta"].contains(skin.name) ? Color(ink:0x9efd62) : loved ? palette.accent : palette.ink)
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

    private func timeline(_ layout: PlayerLayout) -> some View {
        SeekBar(clock:r.meter,height:layout.dial).id(song.id)
    }

    private func console(_ layout: PlayerLayout) -> some View {
        VStack(spacing:layout.gap) {
            narration
            if layout.edition == .arcade {
                timeline(layout)
                ArcadeControls().frame(maxWidth:385)
            } else {
                timeline(layout)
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
            .disabled(r.trip != nil).accessibilityLabel("Aleatorio")
            .accessibilityValue(r.settings.shuffle ? "Activo" : "Inactivo")
    }
    private var repeatButton: some View {
        Button { r.settings.loop = (r.settings.loop+1)%3 } label: {
            control(r.settings.loop == 2 ? "repeat.1" : "repeat",active:r.settings.loop != 0)
        }.accessibilityLabel("Repetir")
            .accessibilityValue(r.settings.loop == 0 ? "Desactivado" : r.settings.loop == 1 ? "Cola" : "Canción")
    }

    private func buttons(_ layout: PlayerLayout) -> some View {
        let edition = layout.edition
        let height = layout.play
        let mode = TransportKey(edition:edition,role:.mode,height:height)
        let skip = TransportKey(edition:edition,role:.skip,height:height)
        return GeometryReader { geo in
            let keys = edition.transport(width:geo.size.width,height:height)
            HStack(spacing:keys.gap) {
                shuffle.buttonStyle(mode).frame(width:keys.key)
                Button { r.previous() } label: { control("backward.end.fill") }
                    .buttonStyle(skip).frame(width:keys.key).accessibilityLabel("Anterior")
                Button { r.toggle() } label: {
                    if r.loading {
                        ProgressView()
                    } else {
                        Image(systemName:r.playing ? "pause.fill" : "play.fill")
                            .font(.system(size:min(height,keys.center)*0.43,weight:.bold))
                            .offset(x:r.playing ? 0 : 1)
                            .contentTransition(reduce ? .identity : .symbolEffect(.replace))
                    }
                }
                .buttonStyle(TransportKey(edition:edition,role:.play,height:height))
                .frame(width:keys.center)
                .accessibilityLabel(r.loading ? "Cancelar" : r.playing ? "Pausar" : "Reproducir")
                Button { r.next() } label: { control("forward.end.fill") }
                    .buttonStyle(skip).frame(width:keys.key)
                    .accessibilityLabel("Siguiente").disabled(r.neighbor(1) == nil)
                repeatButton.buttonStyle(mode).frame(width:keys.key)
            }
            .frame(width:geo.size.width,height:height)
        }.frame(height:height)
    }

    private func control(_ glyph: String, active: Bool? = nil) -> some View {
        let skip = active == nil && glyph != "speaker.slash"
        let ink = active.map { $0 ? skin.accent : skin.muted } ?? skin.ink
        return Image(systemName:glyph)
            .font(.system(size:skip ? 24 : 19,weight:.semibold))
            .foregroundStyle(ink)
            .frame(width:44,height:44)
            .overlay(alignment:.bottom) {
                if active == true {
                    Capsule().fill(ink).frame(width:10,height:2).padding(.bottom,3)
                }
            }.contentShape(Rectangle())
    }

}
