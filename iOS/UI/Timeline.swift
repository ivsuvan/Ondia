// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct SeekBar: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @ObservedObject var clock: ClockReadout
    var mini = false
    @GestureState private var draft: Double? = nil
    @State private var drag: Double?
    var body: some View {
        let duration = max(1,clock.duration)
        let at = max(0,min(draft ?? drag ?? clock.second,duration))
        if mini { ProgressView(value:at,total:duration).progressViewStyle(.linear).accessibilityHidden(true) }
        else {
            VStack(spacing:0) {
                if drag == nil, let id = r.current?.id, let values = r.db.measures[id]?.envelope, !values.isEmpty {
                    GeometryReader { area in
                        WaveSeek(levels:values,progress:at/duration,active:draft != nil)
                            .contentShape(Rectangle())
                            .gesture(DragGesture(minimumDistance:0,coordinateSpace:.local)
                                .updating($draft) { v,s,_ in
                                    s = position(v.location.x,area.size.width,duration)
                                }.onEnded { v in
                                    if id == r.current?.id { r.seek(position(v.location.x,area.size.width,duration)) }
                                })
                    }.frame(height:44)
                    .accessibilityElement(children:.ignore).accessibilityLabel("Posición").accessibilityValue(at.clock)
                    .accessibilityAdjustableAction { direction in
                        switch direction {
                        case .increment: r.seek(at+10)
                        case .decrement: r.seek(at-10)
                        @unknown default: break
                        }
                    }
                } else {
                    Slider(value:Binding(get:{ at },set:{ drag = $0 }),in:0...duration) { editing in
                        if !editing, let value = drag { r.seek(value); drag = nil }
                    }.onDisappear { drag = nil }.frame(minHeight:44).accessibilityLabel("Posición").accessibilityValue(at.clock)
                }
                HStack {
                    Text(at.clock)
                    Spacer()
                    if let id = r.current?.id, let m = r.db.measures[id], let t = m.firstVocal, draft != nil && t > at {
                        Text("Voz en \((t-at).clock)").foregroundStyle(skin.accent)
                    }
                    Spacer()
                    Text(clock.duration.clock)
                }.font(.caption.monospacedDigit()).foregroundStyle(skin.muted)
            }.disabled(clock.duration <= 0 || r.loading)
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
            let n = min(levels.count,max(1,Int(w/(skin.hardEdges ? 4 : 3))))
            let step = w/CGFloat(n)
            let cursor = w*progress
            let spectrum = skin.name == "Winamp"
            for i in 0..<n {
                let x = CGFloat(i)*step
                let v = CGFloat(levels[levels.startIndex + i * levels.count/n]) / 255
                let amplitude = max(3,h*v*(active ? 0.94 : 0.70))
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
            let needle = CGRect(x:min(w-2,max(0,cursor-1)),y:1,width:active ? 3 : 2,height:h-2)
            ctx.fill(Path(roundedRect:needle,cornerRadius:1),with:.color(skin.ink))
        }
    }
}

struct Lyrics: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @ObservedObject var clock: ClockReadout
    @State private var follow = true
    @State private var translation = [Int:String]()
    @State private var original = true
    @State private var translate = false
    @State private var job: Task<Void,Never>?
    @State private var failure: String?
    private var index: Int? { r.lines.last(where:{ ($0.time ?? .infinity) <= clock.second })?.id }
    var body: some View {
        let active = index
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment:.leading,spacing:22) {
                    ForEach(r.lines) { line in
                        let current = active == line.id
                        Button {
                            if let t = line.time { r.seek(t); follow = true }
                        } label: {
                            Text(original ? line.text : translation[line.id] ?? line.text)
                                .font(skin.heading(skin.name == "8 bits" ? 16 : 26))
                                .multilineTextAlignment(.leading)
                                .foregroundStyle(current ? skin.accent : line.time == nil ? skin.ink : skin.muted)
                                .frame(maxWidth:.infinity,alignment:.leading)
                                .contentShape(Rectangle())
                        }.buttonStyle(.plain).disabled(line.time == nil).id(line.id)
                            .accessibilityAddTraits(current ? .isSelected : [])
                    }
                }.padding(.horizontal,24).padding(.vertical,40).frame(maxWidth:610)
            }
            .simultaneousGesture(DragGesture(minimumDistance:20).onChanged { _ in
                if active != nil { follow = false }
            })
            .onChange(of:r.current?.id) { _,_ in follow = true; reset() }
            .onChange(of:r.lines) { _,_ in reset() }
            .onDisappear { job?.cancel(); job = nil }
            .safeAreaInset(edge:.top) {
                if !r.lines.isEmpty {
                    VStack {
                        if job != nil {
                            Button("Cancelar traducción") { reset() }
                        } else {
                            HStack {
                                if !translation.isEmpty {
                                    Button(original ? "Ver traducción" : "Ver original") { original.toggle() }
                                }
                                Button("Traducir",systemImage:"character.bubble") { translate = true }
                                    .confirmationDialog("Se enviará la letra al guionista configurado",isPresented:$translate,titleVisibility:.visible) {
                                        ForEach(["Español","Inglés","Francés","Italiano","Alemán","Portugués","Catalán"],id:\.self) { target in
                                            Button(target) { begin(target) }
                                        }
                                        Button("Cancelar",role:.cancel) {}
                                    }
                            }
                        }
                        if let failure { Text(failure).font(.footnote).foregroundStyle(skin.muted) }
                    }.frame(maxWidth:.infinity).padding(10).background(.regularMaterial)
                }
            }
            .onChange(of:active,initial:true) { _,value in
                if let value, follow {
                    withAnimation(reduce ? nil : .easeInOut(duration:0.35)) { proxy.scrollTo(value,anchor:.center) }
                }
            }
            .safeAreaInset(edge:.bottom) {
                if !follow, let active {
                    Button("Seguir la letra",systemImage:"text.line.first.and.arrowtriangle.forward") {
                        follow = true
                        withAnimation(reduce ? nil : .snappy) { proxy.scrollTo(active,anchor:.center) }
                    }.glassAction().padding(8)
                }
            }
            .overlay {
                if r.lines.isEmpty {
                    ContentUnavailableView("Sin letra",systemImage:"text.quote",description:Text(r.current?.source == "demo" ? "La maqueta es instrumental." : "Importa un LRC junto al audio o activa las letras en Conexión."))
                }
            }
        }
    }

    private func reset() {
        job?.cancel()
        job = nil
        failure = nil
        translation = [:]
        original = true
    }
    private func begin(_ language: String) {
        reset()
        let rows = r.lines
        job = Task {
            defer { if !Task.isCancelled { job = nil } }
            do {
                let translated = try await r.host.translate(rows.map(\.text),language:language,settings:r.activeHost,keys:r.keys)
                guard !Task.isCancelled, rows == r.lines else { return }
                translation = Dictionary(uniqueKeysWithValues:zip(rows.map(\.id),translated))
                original = false
            } catch { if !Task.isCancelled { failure = error.localizedDescription } }
        }
    }
}
