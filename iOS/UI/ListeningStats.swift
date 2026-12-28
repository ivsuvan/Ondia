// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import AVFoundation

private func durationLabel(_ seconds: Double) -> String {
    let n = Int(max(0,min(seconds,1e12)))
    if n < 60 { return "\(n) s" }
    return "\(n / 3600) h \((n / 60) % 60) min"
}

struct ListeningStats: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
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
                Text("Se registra el tiempo real de escucha desde esta versión. Los saltos, las pausas y las emisoras en directo no cuentan.")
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
            .onChange(of:period,initial:true) { _,_ in refresh() }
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

private struct Wrapped: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    let summary: ListeningSummary
    @State private var page = 0
    @State private var paused = false
    @State private var music: AVAudioPlayer?
    @State private var shared: UIImage?
    @State private var muted = false
    @State private var inherited = false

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
        VStack(spacing:12) {
            HStack(spacing:6) {
                ForEach(pages.indices,id:\.self) { i in
                    Capsule().fill(.white.opacity(i <= page ? 1 : 0.24)).frame(height:4)
                }
                Button("Cerrar",systemImage:"xmark") { dismiss() }.labelStyle(.iconOnly).frame(width:44,height:44)
            }
            GeometryReader { geo in
                let scale = min(geo.size.width/360,geo.size.height/640)
                card.scaleEffect(scale).position(x:geo.size.width/2,y:geo.size.height/2)
                    .id(page).transition(.opacity)
                    .gesture(DragGesture(minimumDistance:28).onEnded { v in
                        if abs(v.translation.width) > abs(v.translation.height) { move(v.translation.width < 0 ? 1 : -1) }
                    })
            }
            HStack(spacing:18) {
                Button("Anterior",systemImage:"backward.end.fill") { move(-1) }.disabled(page == 0)
                Button(paused ? "Continuar" : "Pausar",systemImage:paused ? "play.fill" : "pause.fill") { paused.toggle() }
                Button("Siguiente",systemImage:"forward.end.fill") { move(1) }.disabled(page == pages.count-1)
                Button(muted ? "Activar música" : "Silenciar música",systemImage:muted ? "speaker.slash" : "speaker.wave.2") {
                    muted.toggle()
                    if inherited { r.toggle() }
                    else { music?.volume = muted ? 0 : 0.38 }
                }
                if let shared {
                    let picture = Image(uiImage:shared)
                    ShareLink(item:picture,preview:SharePreview("Mi Wrapped en Ondia",image:picture)) {
                        Label("Compartir esta pantalla",systemImage:"square.and.arrow.up")
                    }.simultaneousGesture(TapGesture().onEnded { paused = true })
                }
            }.labelStyle(.iconOnly).font(.title2).frame(minHeight:50)
        }.padding(.horizontal,16).background(Color.black.ignoresSafeArea()).foregroundStyle(.white).tint(.white)
            .onChange(of:page,initial:true) { _,_ in
                let output = ImageRenderer(content:card)
                output.scale = 3
                shared = output.uiImage
            }
            .task { await soundtrack() }
            .task(id:"\(page)-\(paused)") {
                guard !paused, !voiceOver, !reduce, page < pages.count-1 else { return }
                try? await Task.sleep(nanoseconds:6_000_000_000)
                if !Task.isCancelled { move(1) }
            }
            .onDisappear {
                music?.stop()
                if inherited && muted && !r.playing && !r.loading { r.toggle() }
            }
    }
    private var card: some View { StoryArt(data:pages[page],page:page).frame(width:360,height:640) }
    private func move(_ step: Int) {
        let next = page + step
        guard pages.indices.contains(next) else { return }
        withAnimation(reduce ? nil : .easeInOut(duration:0.35)) { page = next }
    }
    private func soundtrack() async {
        if r.playing || r.loading { inherited = true; return }
        let top = r.tracks(summary.songs.prefix(8).map(\.id))
        for song in top + Array(Track.demos.prefix(1)) {
            guard let url = await r.wrappedAudio(song), !Task.isCancelled,
                  let player = try? AVAudioPlayer(contentsOf:url) else { continue }
            do {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playback)
                try session.setActive(true)
                player.numberOfLoops = -1
                player.volume = muted ? 0 : 0.38
                if player.play() { music = player; return }
            } catch { continue }
        }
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
