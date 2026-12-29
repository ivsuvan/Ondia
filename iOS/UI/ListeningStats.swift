// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import AVFoundation
import UIKit
import Combine

private func durationLabel(_ seconds: Double) -> String {
    let n = Int(max(0,min(seconds,1e12)))
    if n < 60 { return "\(n) s" }
    if n < 3600 { return "\(n/60) min \(n%60) s" }
    return "\(n / 3600) h \((n / 60) % 60) min"
}

struct ListeningStats: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @ObservedObject private var sync = HistorySync.shared
    @State private var summary = ListeningSummary([])
    @State private var story = false
    @State private var period = 0

    var body: some View {
        List {
            Section {
                Picker("Periodo",selection:$period) {
                    Text("Todo").tag(0)
                    Text("Este año").tag(1)
                    Text("Este mes").tag(2)
                }.pickerStyle(.segmented)
                Text(durationLabel(summary.seconds)).font(skin.heading(34)).foregroundStyle(skin.accent)
                LabeledContent("Reproducciones",value:String(summary.history.count))
                LabeledContent("Temas distintos",value:String(summary.songs.count))
                if let song = summary.songs.first { LabeledContent("Más escuchado",value:song.name) }
                Button("Ver mi Wrapped",systemImage:"play.rectangle.fill") { story = true }
                    .disabled(summary.history.isEmpty)
            } footer: {
                Text("Se registra el tiempo real de escucha. Los saltos, las pausas y las emisoras en directo no cuentan.")
            }
            Section {
                NavigationLink { HistorySyncView() } label: {
                    Label("Sincronizar escuchas",systemImage:"icloud")
                }
            } footer: {
                if sync.errorText != nil { Text("Revisa la sincronización de tus escuchas.") }
                else if let folder = sync.folder { Text("Carpeta conectada · " + folder) }
            }
            if summary.history.isEmpty {
                ContentUnavailableView("Sin escuchas en este periodo",systemImage:"headphones")
            } else {
                Section("Clasificaciones") {
                    ranking("Canciones",summary.songs)
                    ranking("Artistas",summary.artists)
                    ranking("Géneros",summary.genres)
                }
                Section("Historial") {
                    ForEach(summary.history) { event in
                        VStack(alignment:.leading,spacing:4) {
                            Text(event.title).font(.headline)
                            Text(event.artist + " · " + durationLabel(event.seconds)).font(.subheadline)
                            Text(event.date.formatted(date:.abbreviated,time:.shortened)).font(.caption).foregroundStyle(skin.muted)
                        }
                    }
                }
            }
        }.deskSurface().navigationTitle("Estadísticas")
            .onChange(of:period) { _,_ in refresh() }
            .onChange(of:sync.lastSync) { _,_ in refresh() }
            .onAppear { refresh() }
            .fullScreenCover(isPresented:$story,onDismiss:refresh) { Wrapped(summary:summary) }
    }
    private func refresh() {
        let calendar = Calendar.current
        let now = Date()
        summary = ListeningSummary(r.history.filter {
            period == 0 || calendar.isDate($0.date,equalTo:now,toGranularity:period == 1 ? .year : .month)
        })
    }
    private func ranking(_ title: String, _ rows: [ListeningSummary.Rank]) -> some View {
        NavigationLink {
            List(rows) { row in
                VStack(alignment:.leading,spacing:6) {
                    Text(row.name).font(.headline)
                    if title == "Canciones", let artist = summary.history.first(where:{ $0.track == row.id })?.artist {
                        Text(artist).font(.subheadline)
                    }
                    ProgressView(value:Double(row.count),total:Double(rows.first?.count ?? 1))
                    Text("\(row.count) escuchas · \(durationLabel(row.seconds))").font(.caption)
                }
            }.deskSurface().navigationTitle(title)
        } label: { LabeledContent(title,value:String(rows.count)) }
    }
}

private struct StoryPage {
    var heading: String
    var value: String
    var footer: String
    var paper: Int
    var ink: Int
}

@MainActor private struct Wrapped: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    let summary: ListeningSummary
    @Environment(\.scenePhase) private var scene
    @State private var sound = WrappedSound()
    @State private var shared: WrappedPicture?
    private var page: Int { sound.page }

    private var pages: [StoryPage] {
        let top = summary.songs.first
        let artist = summary.artists.first
        let genre = summary.genres.first
        let name = summary.history.first { $0.track == top?.id }?.artist ?? ""
        return [
            StoryPage(heading:"Tiempo con música",value:durationLabel(summary.seconds),
                      footer:"\(summary.history.count) reproducciones",paper:0xffbd47,ink:0x30184b),
            StoryPage(heading:"Tu canción más escuchada",value:top?.name ?? "",
                      footer:"\(name) · \(top?.count ?? 0) escuchas",paper:0x142649,ink:0xb1fbea),
            StoryPage(heading:"Artista del periodo",value:artist?.name ?? "",
                      footer:durationLabel(artist?.seconds ?? 0),paper:0xfdb7c2,ink:0x460f37),
            StoryPage(heading:"El estilo que más sonó",value:genre?.name ?? "",
                      footer:"\(summary.genres.count) géneros en tu biblioteca escuchada",paper:0xd9ff56,ink:0x123923),
            StoryPage(heading:"Tus cinco primeras",value:summary.songs.prefix(5).enumerated().map { "\($0.offset+1)   \($0.element.name)" }.joined(separator:"\n"),
                      footer:"\(summary.songs.count) temas distintos",paper:0x472080,ink:0xffdfae)
        ]
    }
    var body: some View {
        VStack(spacing:8) {
            HStack(spacing:8) {
                WrappedProgress(sound:sound)
                control("Cerrar","xmark") {
                    sound.close(active:scene == .active)
                    dismiss()
                }
            }
            GeometryReader { geo in
                let scale = min(geo.size.width/360,geo.size.height/640)
                card.scaleEffect(scale).position(x:geo.size.width/2,y:geo.size.height/2)
                    .id(page).transition(.opacity)
                    .animation(reduce ? nil : .easeInOut(duration:0.25),value:page)
                    .gesture(DragGesture(minimumDistance:28).onEnded { v in
                        if abs(v.translation.width) > abs(v.translation.height) {
                            sound.move(v.translation.width < 0 ? 1 : -1)
                        }
                    })
            }
            HStack(spacing:8) {
                Image(systemName:sound.muted ? "speaker.slash" : "music.note")
                    .accessibilityHidden(true)
                Text(sound.credit).lineLimit(1).truncationMode(.tail)
                Spacer(minLength:4)
                Text("\(page+1) / \(pages.count)").monospacedDigit().foregroundStyle(.secondary)
            }.font(.subheadline)
            controls
        }
        .padding(.horizontal,16).background(Color.black.ignoresSafeArea()).foregroundStyle(.white).tint(.white)
        .onAppear {
            sound.manual = reduce || voiceOver
            sound.open(summary:summary,ids:Set(r.db.tracks.map(\.id)),output:StoryAudio(radio:r))
            if scene != .active { sound.interrupt() }
        }
        .onChange(of:reduce || voiceOver) { _, flag in sound.manual = flag }
        .onChange(of:scene) { _, phase in if phase != .active { sound.interrupt() } }
        .onChange(of:r.playing) { _, playing in if playing { sound.interrupt() } }
        .onChange(of:r.loading) { _, loading in if loading { sound.interrupt() } }
        .onChange(of:r.current?.id) { _, _ in sound.interrupt() }
        .onReceive(NotificationCenter.default.publisher(for:AVAudioSession.interruptionNotification).receive(on:RunLoop.main)) { note in
            if (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt) == AVAudioSession.InterruptionType.began.rawValue {
                sound.interrupt()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for:AVAudioSession.routeChangeNotification).receive(on:RunLoop.main)) { note in
            if (note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt) == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
                sound.interrupt()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for:AVAudioSession.mediaServicesWereResetNotification).receive(on:RunLoop.main)) { _ in
            sound.interrupt()
        }
        .onDisappear { sound.close(active:scene == .active) }
        .sheet(item:$shared) { item in WrappedShare(image:item.image) }
    }

    private var card: some View { StoryArt(data:pages[page],page:page).frame(width:360,height:640) }
    private var controls: some View {
        HStack(spacing:0) {
            control("Anterior","backward.end.fill") { sound.move(-1) }.disabled(page == 0)
            Spacer(minLength:0)
            control(sound.paused ? (sound.ended ? "Repetir" : "Continuar") : "Pausar",
                    sound.paused ? "play.fill" : "pause.fill") { sound.togglePause() }
            Spacer(minLength:0)
            control("Siguiente","forward.end.fill") { sound.move(1) }.disabled(page == pages.count-1)
            Spacer(minLength:0)
            control(sound.muted ? "Activar música" : "Silenciar música",
                    sound.muted ? "speaker.slash" : "speaker.wave.2") { sound.toggleMute() }
            Spacer(minLength:0)
            control("Compartir esta pantalla","square.and.arrow.up") {
                sound.pause()
                let output = ImageRenderer(content:card)
                output.scale = 3
                if let image = output.uiImage { shared = WrappedPicture(image:image) }
            }
        }.frame(maxWidth:380,minHeight:50)
    }

    private func control(_ title: String, _ symbol: String, action: @escaping () -> Void) -> some View {
        Button(action:action) {
            Image(systemName:symbol).font(.title2).frame(width:44,height:44).contentShape(Rectangle())
        }.accessibilityLabel(Text(title))
    }
}

@MainActor private struct WrappedProgress: View {
    let sound: WrappedSound
    var body: some View {
        HStack(spacing:5) {
            ForEach(0..<WrappedClips.count,id:\.self) { i in
                GeometryReader { geo in
                    let part = i == sound.page ? sound.elapsed/WrappedClips.duration : (i < sound.page ? 1.0 : 0.0)
                    Capsule().fill(.white.opacity(0.24))
                        .overlay(alignment:.leading) {
                            Capsule().fill(.white).frame(width:geo.size.width*CGFloat(part))
                        }
                }.frame(height:4)
            }
        }.accessibilityHidden(true)
    }
}

private struct WrappedPicture: Identifiable {
    let id = UUID()
    let image: UIImage
}

private struct WrappedShare: UIViewControllerRepresentable {
    let image: UIImage
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems:[image],applicationActivities:nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

@MainActor private final class StoryAudio: WrappedOutput {
    private let radio: Radio
    private var player: AVAudioPlayer?
    private var activated = false
    private var holdsDeck = false

    init(radio: Radio) { self.radio = radio }

    var busy: Bool {
        radio.loading || radio.playing || radio.testingVoice || (!holdsDeck && radio.voice != nil)
    }

    var queue: WrappedQueue? {
        guard radio.station == nil, radio.deck.hasItem, let id = radio.current?.id else { return nil }
        return WrappedQueue(ids:radio.db.queue,index:radio.db.index,current:id,
                            second:radio.meter.second,sleepUntil:radio.sleepUntil)
    }

    func pauseQueue() -> WrappedQueue? {
        guard radio.playing, !radio.loading, !radio.testingVoice, let previous = queue else { return nil }
        holdsDeck = true
        radio.deck.pause()
        return previous
    }

    func resumeQueue() { radio.deck.resume() }

    func play(id: String, page: Int, elapsed: TimeInterval) async -> String? {
        guard !busy, let song = radio.tracks([id]).first else { return nil }
        let demo = song.source == "demo" && Track.demos.contains { $0.id == song.id && $0.file == song.file }
        // El resolvedor solo admite archivos importados, de viaje, ya guardados
        // en caché o maquetas que realmente se hayan escuchado en este periodo.
        guard demo || SourceStorage.valid(song),
              let url = await radio.wrappedAudio(song), url.isFileURL,
              !Task.isCancelled, !busy, radio.tracks([id]).first == song,
              let file = try? url.resourceValues(forKeys:[.isRegularFileKey,.isSymbolicLinkKey]),
              file.isRegularFile == true, file.isSymbolicLink != true,
              let preview = try? AVAudioPlayer(contentsOf:url),
              preview.duration.isFinite, preview.duration >= 0.25 else { return nil }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback,mode:.default,policy:.longFormAudio,options:[])
            try session.setActive(true)
            activated = true
            let start = WrappedClips.start(length:preview.duration,page:page,elapsed:elapsed)
            let remaining = WrappedClips.duration-elapsed
            preview.numberOfLoops = max(0,Int(ceil((start+remaining)/preview.duration))-1)
            preview.volume = 0
            preview.currentTime = start
            guard preview.prepareToPlay(), preview.play() else { stop(); return nil }
            let db = radio.settings.normalize ? (radio.db.measures[id]?.gainDB ?? 0) : 0
            let gain = db.isFinite ? pow(10,min(12,max(-20,db))/20) : 1
            preview.setVolume(Float(min(0.95,0.55*gain)),fadeDuration:min(0.26,remaining/2))
            player = preview
            return [song.title,song.artist].filter { !$0.isEmpty }.joined(separator:" · ")
        } catch { stop(); return nil }
    }

    func fadeOut() { player?.setVolume(0,fadeDuration:WrappedClips.fade) }

    func stop(keepSession: Bool = false) {
        player?.stop()
        player = nil
        // Al pasar de tarjeta no dar paso un instante al audio de otra aplicación.
        if keepSession { return }
        if activated && !busy {
            try? AVAudioSession.sharedInstance().setActive(false,options:.notifyOthersOnDeactivation)
        }
        activated = false
    }
}

private struct StoryArt: View {
    let data: StoryPage
    let page: Int
    var body: some View {
        let ink = Color(ink:data.ink)
        ZStack {
            Color(ink:data.paper)
            Canvas { c,_ in
                for n in 0..<18 {
                    let k = CGFloat(n)
                    let ring = CGRect(x:-56+k*12,y:94+k*3,width:255-k*6,height:255-k*6)
                    switch page {
                    case 0:
                        c.stroke(Path(ellipseIn:ring),with:.color(ink),lineWidth:3)
                    case 1:
                        let height = 50 + abs(sin(k*0.83))*170
                        c.fill(Path(roundedRect:CGRect(x:8+k*20,y:207-height/2,width:14,height:height),cornerRadius:7),with:.color(ink))
                    case 2:
                        var line = Path()
                        line.move(to:CGPoint(x:0,y:110+10*k))
                        line.addCurve(to:CGPoint(x:360,y:205+8*k),control1:CGPoint(x:120,y:340-4*k),control2:CGPoint(x:235,y:5+13*k))
                        c.stroke(line,with:.color(ink),lineWidth:4)
                    case 3:
                        let tile = CGRect(x:-21+83*CGFloat(n%5),y:90+65*CGFloat(n/5),width:79,height:65)
                        c.fill(Path(ellipseIn:tile),with:.color(ink))
                    default:
                        c.fill(Path(CGRect(x:k*22,y:90,width:14,height:n%2==0 ? 74 : 46)),with:.color(ink))
                    }
                }
            }
            VStack(alignment:.leading,spacing:12) {
                HStack { Text("ondia").font(.title.bold()); Spacer(); Text("Wrapped").font(.headline) }
                Spacer()
                Text(data.heading).font(.headline)
                Text(data.value).font(.system(size:page == 4 ? 29 : 53,weight:.black,design:.rounded))
                    .minimumScaleFactor(0.39).lineLimit(page == 4 ? 10 : 3)
                Text(data.footer).font(.headline).lineLimit(2)
            }.padding(26).foregroundStyle(ink)
        }.clipped()
    }
}
