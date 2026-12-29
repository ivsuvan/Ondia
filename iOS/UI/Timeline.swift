// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct SeekBar: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @ObservedObject var clock: ClockReadout
    var mini = false
    @GestureState private var draft: Double? = nil

    var body: some View {
        let duration = max(1,clock.duration)
        let at = max(0,min(draft ?? clock.second,duration))
        if mini {
            GeometryReader { area in
                Capsule().fill(skin.ink.opacity(0.16))
                    .overlay(alignment:.leading) {
                        Capsule().fill(skin.accent).frame(width:area.size.width*at/duration)
                    }
            }.frame(height:2).accessibilityHidden(true)
        } else {
            let id = r.current?.id
            VStack(spacing:0) {
                GeometryReader { area in
                    Group {
                        if let id, let values = r.db.measures[id]?.envelope, !values.isEmpty {
                            WaveSeek(levels:values,progress:at/duration,active:draft != nil)
                        } else {
                            track(area.size.width,at/duration)
                        }
                    }
                    .frame(width:area.size.width,height:44)
                    .contentShape(Rectangle())
                    .gesture(DragGesture(minimumDistance:0,coordinateSpace:.local)
                        .updating($draft) { v,s,_ in
                            s = position(v.location.x,area.size.width,duration)
                        }.onEnded { v in
                            if id == r.current?.id { r.seek(position(v.location.x,area.size.width,duration)) }
                        })
                }.frame(height:44)
                .accessibilityElement(children:.ignore).accessibilityLabel("Posición")
                .accessibilityValue("\(at.clock) de \(clock.duration.clock)")
                .accessibilityAdjustableAction { direction in
                    switch direction {
                    case .increment: r.seek(at+10)
                    case .decrement: r.seek(at-10)
                    @unknown default: break
                    }
                }
                HStack(spacing:6) {
                    Text(at.clock).foregroundStyle(draft == nil ? skin.muted : skin.ink)
                    Spacer(minLength:0)
                    if !type.isAccessibilitySize {
                        if let id, let t = r.db.measures[id]?.firstVocal, draft != nil && t > at {
                            Text("Voz en \((t-at).clock)").foregroundStyle(skin.accent)
                        } else if draft == nil && skin.name == "Ondia" {
                            if r.settings.dj && r.trip == nil {
                                Label("Radio con DJ",systemImage:"mic.fill").lineLimit(1)
                            }
                        } else if draft == nil {
                            let bpm = id.flatMap { r.db.measures[$0]?.bpm } ?? 0
                            if bpm.isFinite && bpm > 0 && bpm < 1000 {
                                Text("\(Int(bpm.rounded())) BPM")
                            }
                            if skin.name != "iPod Classic" {
                                Text("\(r.db.index+1) / \(r.db.queue.count)").accessibilityLabel("Pista \(r.db.index+1) de \(r.db.queue.count)")
                            }
                        }
                    }
                    Spacer(minLength:0)
                    Text(clock.duration.clock)
                }.font(.caption.monospacedDigit()).foregroundStyle(skin.muted).lineLimit(1)
            }.disabled(clock.duration <= 0 || r.loading)
        }
    }

    private func track(_ width: CGFloat, _ progress: CGFloat) -> some View {
        let h: CGFloat = draft == nil ? 5 : 10
        let radius: CGFloat = skin.hardEdges ? 0 : h/2
        let x = width*progress
        return ZStack(alignment:.leading) {
            RoundedRectangle(cornerRadius:radius).fill(skin.ink.opacity(0.21)).frame(height:h)
            RoundedRectangle(cornerRadius:radius).fill(skin.accent).frame(width:x,height:h)
            RoundedRectangle(cornerRadius:skin.hardEdges ? 1 : 8).fill(skin.ink)
                .frame(width:h+5,height:h+5).offset(x:max(0,min(width-h-5,x-(h+5)/2)))
        }
    }
    private func position(_ x: CGFloat,_ w: CGFloat,_ duration: Double) -> Double {
        max(0,min(1,Double(x/max(1,w))))*duration
    }
}

private struct WaveSeek: View {
    @Environment(\.skin) private var skin
    let levels: Data
    let progress: Double
    let active: Bool

    var body: some View {
        Canvas { ctx, size in
            let w = size.width, h = size.height
            let n = min(levels.count,max(1,Int(w/(skin.hardEdges ? 5 : 4))))
            let step = w/CGFloat(n)
            let cursor = w*progress
            let spectrum = skin.name == "Winamp"
            let station = skin.name == "Ondia"
            // La envolvente se guarda con raíz cuarta. Recuperamos el
            // contraste entre pasajes solo al dibujar, sin alterar el audio.
            let peak = station ? CGFloat(max(1,levels.max() ?? 1)) : 255
            for i in 0..<n {
                let x = CGFloat(i)*step
                let v = CGFloat(levels[levels.startIndex + i * levels.count/n]) / peak
                let energy = station ? v*v*v*v : v
                let amplitude = max(3,h*energy*(active ? 0.90 : skin.name == "Pulso" ? 0.84 : 0.61))
                let played = x <= cursor
                let color = played ? skin.accent : skin.muted.opacity(0.47)
                if spectrum || skin.name == "8 bits" {
                    for j in 0..<max(1,Int(amplitude/4)) {
                        let top = spectrum && j > 5 && played
                        let block = CGRect(x:x,y:h-6-CGFloat(j)*4,width:max(1,step-1),height:3)
                        ctx.fill(Path(block),with:.color(top ? Color(ink:0xe98e35) : color))
                    }
                } else {
                    let rect = CGRect(x:x,y:(h-amplitude)/2,width:max(1,step-1),height:amplitude)
                    ctx.fill(Path(roundedRect:rect,cornerRadius:skin.hardEdges ? 0 : step*0.4),with:.color(color))
                }
            }
            let needle = CGRect(x:min(w-2,max(0,cursor-1)),y:active ? 1 : 5,width:active ? 3 : 2,height:h-(active ? 2 : 10))
            ctx.fill(Path(roundedRect:needle,cornerRadius:1),with:.color(skin.ink))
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
