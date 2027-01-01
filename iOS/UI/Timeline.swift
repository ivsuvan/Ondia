// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct SeekBar: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.scenePhase) private var phase
    @ObservedObject var clock: ClockReadout
    var mini = false
    var height: CGFloat = 74
    var wheelPreview: Double? = nil
    @GestureState private var draft: Double? = nil
    @State private var countdown = false

    private var classic: Bool { skin.name == "iPod Classic" }
    private var rack: Bool { skin.name == "Winamp" }
    private var tape: Bool { skin.name == "Cinta" }
    private var color: Color {
        if rack { return Color(ink:0x9efd62) }
        if tape { return Color(ink:0xeaffda) }
        return skin.ink
    }
    private var scale: DialScale {
        DialScale(second:draft ?? wheelPreview ?? clock.second,duration:clock.duration)
    }
    private var status: String {
        if r.loading { return "Cargando" }
        if draft != nil || wheelPreview != nil { return "Posición" }
        if countdown { return "Restante" }
        if !r.playing { return "En pausa" }
        if r.trip != nil { return "Viaje" }
        return r.settings.dj ? "Radio con DJ" : "En el aire"
    }

    var body: some View {
        let value = scale
        if mini {
            GeometryReader { area in
                Capsule().fill(skin.ink.opacity(0.16))
                    .overlay(alignment:.leading) {
                        Capsule().fill(skin.accent).frame(width:area.size.width*value.fraction)
                    }
            }.frame(height:2).accessibilityHidden(true)
        } else {
            let extended = type.isAccessibilitySize && !classic
            Group {
                if extended {
                    VStack(alignment:.leading,spacing:4) {
                        readout(value,large:true)
                        spectrum(value).frame(height:height)
                    }
                } else if height >= 88 && PlayerLayout.Edition(rawValue:skin.name)?.fullDial == true {
                    VStack(spacing:0) {
                        spectrum(value,wide:true).frame(height:height-44)
                        timeBand(value)
                    }
                } else {
                    GeometryReader { area in
                        let w = area.size.width
                        let digits = min(w*0.39,classic ? 74 : height*1.72)
                        HStack(spacing:classic ? 8 : 13) {
                            readout(value,large:false).frame(width:max(44,digits),alignment:.leading)
                            spectrum(value)
                        }
                    }.frame(height:height)
                }
            }
            .padding(.horizontal,rack || tape ? 9 : 0)
            .background(rack || tape ? Color(ink:0x060b0a) : Color.clear)
            .disabled(value.duration <= 0 || r.loading)
        }
    }

    private func readout(_ value: DialScale,large: Bool) -> some View {
        let digits = countdown ? "−" + value.remaining.clock : value.elapsed.clock
        let size: CGFloat = classic ? 27 : height * (skin.name == "8 bits" ? 0.41 : 0.68)
        let face: Font = skin.name == "Ondia" || classic
            ? .system(size:size,weight:.medium,design:.default)
            : .custom(skin.displayFace,fixedSize:size)
        return Button { countdown.toggle() } label: {
            VStack(alignment:.leading,spacing:0) {
                Text(verbatim:value.duration > 0 ? digits : "–:––")
                    .font(large ? .title.bold() : face)
                    .monospacedDigit().tracking(!large && skin.name == "Ondia" ? -size*0.05 : 0)
                    .foregroundStyle(draft == nil || rack || tape ? color : skin.accent)
                    .lineLimit(1).minimumScaleFactor(0.34)
                if !classic {
                    HStack(spacing:5) {
                        Circle().fill(r.playing && !r.loading ? skin.accent : color.opacity(0.48))
                            .frame(width:6,height:6)
                        Text(status.uppercased())
                            .font(large ? .caption : .system(size:10,weight:.medium,design:.monospaced))
                            .tracking(0.45).lineLimit(large ? nil : 1).minimumScaleFactor(0.75)
                    }.foregroundStyle(rack || tape ? color : skin.muted)
                }
            }.frame(maxWidth:.infinity,minHeight:44,alignment:.leading).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(countdown ? "Tiempo restante" : "Tiempo transcurrido")
        .accessibilityValue(digits)
        .accessibilityHint(countdown ? "Muestra el tiempo transcurrido" : "Muestra el tiempo restante")
    }

    /// Toda la banda responde al cambio de contador, aparte de los 44 puntos
    /// de búsqueda. El trazo usa la misma coordenada local al girar el móvil.
    private func timeBand(_ value: DialScale) -> some View {
        let digits = countdown ? "−" + value.remaining.clock : value.elapsed.clock
        let total = value.duration > 0 ? value.duration.clock : "–:––"
        let first = r.current.flatMap { r.db.measures[$0.id]?.firstVocal }
        return Button { countdown.toggle() } label: {
            HStack(spacing:6) {
                Text(verbatim:value.duration > 0 ? digits : "–:––")
                    .foregroundStyle(skin.ink).frame(maxWidth:.infinity,alignment:.leading)
                Group {
                    if draft != nil, let first, first.isFinite, first > value.elapsed, first <= value.duration {
                        Text("Voz en \((first-value.elapsed).clock)")
                    } else { Text(status) }
                }.font(.caption.weight(.medium))
                Text(verbatim:total).frame(maxWidth:.infinity,alignment:.trailing)
            }.font(.footnote.monospacedDigit().weight(.medium))
                .foregroundStyle(skin.muted).lineLimit(1).minimumScaleFactor(0.75)
                .environment(\.layoutDirection,.leftToRight)
                .frame(maxWidth:.infinity,minHeight:44).contentShape(Rectangle())
        }.buttonStyle(.plain)
            .accessibilityLabel(countdown ? "Tiempo restante" : "Tiempo transcurrido")
            .accessibilityValue("\(digits) de \(total), \(status)")
            .accessibilityHint(countdown ? "Muestra el tiempo transcurrido" : "Muestra el tiempo restante")
    }

    private func spectrum(_ value: DialScale,wide: Bool = false) -> some View {
        let id = r.current?.id
        let analysis = id.flatMap { r.db.measures[$0] }
        let label = value.duration > 0 ? value.duration.clock : "–:––"
        return GeometryReader { area in
            let width = area.size.width
            VStack(spacing:classic ? 0 : 2) {
                DialTrace(scale:value,levels:analysis?.envelope,active:draft != nil || wheelPreview != nil)
                if !wide {
                    HStack(spacing:4) {
                        if draft != nil, let first = analysis?.firstVocal, first.isFinite,
                           first > value.elapsed, first <= value.duration {
                            Text("Voz en \((first-value.elapsed).clock)").foregroundStyle(rack ? color : skin.accent)
                        } else if !classic {
                            Text(verbatim:"0:00")
                        }
                        Spacer(minLength:0)
                        if draft == nil, !classic, skin.name != "Ondia", width >= 148 {
                            ViewThatFits(in:.horizontal) {
                                if let bpm = analysis?.bpm, bpm.isFinite, bpm >= 1, bpm < 1000 {
                                    Text("\(Int(bpm.rounded())) BPM · \(r.db.index+1)/\(r.db.queue.count)").fixedSize()
                                }
                                Text("\(r.db.index+1) / \(r.db.queue.count)").fixedSize()
                                EmptyView()
                            }
                            Spacer(minLength:0)
                        }
                        Text(verbatim:label).layoutPriority(1)
                    }
                    .font(.system(size:classic ? 10 : 11,weight:.medium,design:.monospaced))
                    .lineLimit(1).foregroundStyle(rack || tape ? color : skin.muted)
                }
            }
            .frame(width:width,height:area.size.height)
            .environment(\.layoutDirection,.leftToRight)
            .contentShape(Rectangle())
            .simultaneousGesture(DragGesture(minimumDistance:0,coordinateSpace:.local)
                .updating($draft) { v,s,_ in
                    s = value.touch(v.location.x,width:width,translation:v.translation)
                }.onEnded { v in
                    guard phase == .active, let id, id == r.current?.id, !r.loading, r.station == nil,
                          let seconds = value.touch(v.location.x,width:width,translation:v.translation) else { return }
                    r.seek(seconds)
                })
        }
        .accessibilityElement(children:.ignore).accessibilityLabel("Posición")
        .accessibilityValue("\(value.elapsed.clock) de \(label)")
        .accessibilityAdjustableAction { direction in
            guard let id, id == r.current?.id, !r.loading, value.duration > 0 else { return }
            switch direction {
            case .increment: r.seek(min(value.elapsed+10,value.duration))
            case .decrement: r.seek(max(0,value.elapsed-10))
            @unknown default: break
            }
        }
    }
}

/// Todo el bloque comparte el instante y la acción del verso original.
private struct LyricPair: View {
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    let line: Line
    let caption: String?
    let current: Bool

    var body: some View {
        VStack(alignment:.leading,spacing:4) {
            Text(verbatim:line.text)
                .font(skin.heading(skin.name == "8 bits" ? 16 : 26))
                .foregroundStyle(current ? skin.accent : line.time == nil ? skin.ink : skin.muted)
            if let caption {
                Text(verbatim:caption)
                    .font(skin.name == "8 bits" ? .footnote : .callout)
                    .foregroundStyle(current ? skin.ink : skin.muted)
            }
        }
        .multilineTextAlignment(.leading)
        .fixedSize(horizontal:false,vertical:true)
        .scaleEffect(current || reduce ? 1 : 0.93,anchor:.leading)
        .animation(reduce ? nil : .easeInOut(duration:0.22),value:current)
        .frame(maxWidth:.infinity,alignment:.leading)
        .contentShape(Rectangle())
        .accessibilityElement(children:.combine)
        .accessibilityAddTraits(current ? .isSelected : [])
    }
}

struct Lyrics: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @ObservedObject var clock: ClockReadout
    @State private var follow = true
    @State private var translation = [Int:String]()
    @Environment(\.locale) private var locale
    @State private var showTranslation = false
    @State private var confirm = false
    @State private var job: Task<Void,Never>?
    @State private var failure: String?
    private var language: String { LyricTranslation.target(fallback:locale.identifier) }
    private var languageName: String { Locale(identifier:"es").localizedString(forIdentifier:language) ?? language }
    private var index: Int? { r.lines.last(where:{ ($0.time ?? .infinity) <= clock.second })?.id }
    var body: some View {
        let active = index
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment:.leading,spacing:22) {
                    ForEach(r.lines) { line in
                        let block = LyricPair(line:line,caption:showTranslation ? translation[line.id] : nil,
                                              current:active == line.id)
                        Group {
                            if let time = line.time {
                                Button {
                                    r.seek(time)
                                    follow = true
                                    withAnimation(reduce ? nil : .snappy) { proxy.scrollTo(line.id,anchor:.center) }
                                } label: { block }
                                .buttonStyle(.plain)
                            } else { block }
                        }.id(line.id)
                    }
                }.padding(.horizontal,24).padding(.vertical,44).frame(maxWidth:610)
            }
            .simultaneousGesture(DragGesture(minimumDistance:20).onChanged { _ in
                if active != nil { follow = false }
            })
            .onChange(of:r.current?.id) { _,_ in follow = true; reset() }
            .onChange(of:r.lines) { _,_ in reset() }
            .onChange(of:language) { _,_ in reset() }
            .onDisappear { reset() }
            .safeAreaInset(edge:.top) {
                if !r.lines.isEmpty { translationControls }
            }
            .onChange(of:showTranslation) { _,_ in
                // Cambia la altura de todas las filas, no el reloj de reproducción.
                if follow, let active { proxy.scrollTo(active,anchor:.center) }
            }
            .onChange(of:active,initial:true) { _,value in
                if let value, follow {
                    withAnimation(reduce ? nil : .easeInOut(duration:0.35)) { proxy.scrollTo(value,anchor:.center) }
                }
            }
            .safeAreaInset(edge:.bottom) {
                if let song = r.current, !r.lines.isEmpty {
                    VStack(spacing:8) {
                        if !follow, let active {
                            Button("Seguir la letra",systemImage:"text.line.first.and.arrowtriangle.forward") {
                                follow = true
                                withAnimation(reduce ? nil : .snappy) { proxy.scrollTo(active,anchor:.center) }
                            }.glassAction()
                        }
                        HStack(spacing:10) {
                            Thumb(t:song,size:40)
                            VStack(alignment:.leading,spacing:4) {
                                Marquee(label:song.title).font(.headline)
                                SeekBar(clock:clock,mini:true)
                            }
                            Button { r.toggle() } label: {
                                Image(systemName:r.loading ? "xmark" : r.playing ? "pause.fill" : "play.fill").frame(width:44,height:44)
                            }.accessibilityLabel(r.loading ? "Cancelar" : r.playing ? "Pausar" : "Reproducir")
                            Button { r.next() } label: {
                                Image(systemName:"forward.fill").frame(width:44,height:44)
                            }.disabled(r.neighbor(1) == nil).accessibilityLabel("Siguiente")
                        }.buttonStyle(.plain).foregroundStyle(skin.ink)
                            .padding(9).ondiaGlass(28)
                    }.padding(.horizontal,16).padding(.bottom,8).frame(maxWidth:610)
                }
            }
            .background {
                if let song = r.current { PlayerBackdrop(song:song,url:r.artwork).overlay(skin.paper.opacity(0.78)).ignoresSafeArea() }
                else { StationPaper().ignoresSafeArea() }
            }
            .overlay {
                if r.lines.isEmpty {
                    ContentUnavailableView("Sin letra",systemImage:"text.quote",description:Text(r.current?.source == "demo" ? "La maqueta es instrumental." : "Importa un LRC junto al audio o activa las letras en Conexión."))
                }
            }
        }
    }

    private var translationControls: some View {
        VStack(spacing:4) {
            if job != nil {
                Button("Cancelar traducción") { reset() }
            } else if !translation.isEmpty {
                Button(showTranslation ? "Ocultar traducción" : "Mostrar traducción",
                       systemImage:"character.bubble") { showTranslation.toggle() }
            } else {
                Button("Traducir",systemImage:"character.bubble") { confirm = true }
                    .confirmationDialog("Se enviará la letra al guionista configurado",isPresented:$confirm,titleVisibility:.visible) {
                        Button("Traducir") { begin() }
                        Button("Cancelar",role:.cancel) {}
                    } message: {
                        Text("Idioma de la traducción · \(languageName)")
                    }
            }
            if let failure { Text(failure).font(.footnote).foregroundStyle(skin.muted) }
        }.frame(maxWidth:.infinity).padding(.vertical,7).padding(.horizontal,10)
            .ondiaGlass(22).padding(.horizontal,20).padding(.top,5)
    }

    private func reset() {
        job?.cancel()
        job = nil
        confirm = false
        failure = nil
        translation = [:]
        showTranslation = false
    }

    private func begin() {
        reset()
        guard let track = r.current?.id, !r.lines.isEmpty else { return }
        let rows = r.lines
        let target = language
        let host = r.host, settings = r.activeHost, keys = r.keys
        job = Task {
            defer { if !Task.isCancelled { job = nil } }
            do {
                let captions = try await LyricTranslation.captions(for:rows) { batch in
                    try await host.translateBatch(batch,language:target,settings:settings,keys:keys)
                }
                guard !Task.isCancelled, track == r.current?.id, rows == r.lines, language == target else { return }
                translation = captions
                showTranslation = !captions.isEmpty
                if captions.isEmpty { failure = "No hay líneas nuevas que mostrar." }
            } catch {
                if !Task.isCancelled, track == r.current?.id, rows == r.lines, language == target {
                    failure = error.localizedDescription
                }
            }
        }
    }
}
