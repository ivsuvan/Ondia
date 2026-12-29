// SPDX-License-Identifier: GPL-3.0-only
import UIKit
import SwiftUI
import UniformTypeIdentifiers

enum Page: String, CaseIterable {
    case playing = "En el aire", dj = "Mi DJ", library = "Biblioteca", fm = "Radio FM", options = "Ajustes"
    var glyph: String {
        switch self {
        case .playing: return "waveform"
        case .fm: return "dot.radiowaves.left.and.right"
        case .library: return "music.note.list"
        case .dj: return "mic"
        case .options: return "gearshape"
        }
    }
}

struct OnAir: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.colorScheme) private var scheme
    @Environment(\.scenePhase) private var phase
    @State private var page: Page = .playing
    @State private var last: Page = .library
    @State private var files = false
    private var preferred: ColorScheme? {
        switch r.settings.appearance {
        case "Claro": return .light
        case "Oscuro": return .dark
        default: return nil
        }
    }
    private var skin: Skin { Skin(r.settings.skin,dark:(preferred ?? scheme) == .dark) }

    var body: some View {
        tabs
            .tint(skin.accent).environment(\.skin,skin).fontDesign(skin.design)
            .preferredColorScheme(preferred)
            .task(id:phase) {
                guard phase == .active else { return }
                while !Task.isCancelled {
                    await HistorySync.shared.automatic(r)
                    do { try await Task.sleep(for:.seconds(120)) } catch { return }
                }
            }
            .onChange(of:page) { old, new in
                if new == .playing && old != .playing { last = old }
            }
            .fileImporter(isPresented:$files,allowedContentTypes:[.folder,.audio,.image,.plainText,UTType(filenameExtension:"lrc") ?? .data],
                          allowsMultipleSelection:true) { result in
                do { let urls = try result.get(); page = .library; r.loadFiles(urls) }
                catch { r.report(error) }
            }
            .sheet(item:$r.tagging) { TagEditor(song:$0) }
            .alert(item:$r.issue) { notice in Alert(title:Text("Ondia"),message:Text(notice.text),dismissButton:.default(Text("Cerrar"))) }
    }

    @ViewBuilder private var tabs: some View {
        if #available(iOS 26.1,*) {
            modernTabs
                .tabViewBottomAccessory(isEnabled:r.displayed != nil && page != .playing) {
                    if let song = r.displayed {
                        EmbeddedMini(t:song) { page = .playing }
                    }
                }
                .tabBarMinimizeBehavior(.onScrollDown)
        } else if #available(iOS 18,*) {
            modernTabs
        } else {
            TabView(selection:$page) {
                ForEach(Page.allCases,id:\.self) { item in
                    section(item).tag(item).tabItem { Label(item.rawValue,systemImage:item.glyph) }
                }
            }
        }
    }

    @available(iOS 18,*)
    private var modernTabs: some View {
        TabView(selection:$page) {
            ForEach(Page.allCases,id:\.self) { item in
                Tab(item.rawValue,systemImage:item.glyph,value:item) { section(item) }
            }
        }.tabViewStyle(.sidebarAdaptable)
    }

    private func section(_ item: Page) -> some View {
        Group {
            switch item {
            case .playing:
                if let station = r.station { LiveStationPlayer(station:station,changeStation:{ page = .fm }) }
                else if let song = r.current { Player(song:song) { page = last } }
                else { Start(page:$page,files:$files) }
            case .fm: NavigationStack { StationDirectory(showPlayer:{ page = .playing }) }
            case .library: LibraryView(page:$page,files:$files)
            case .dj: DJView()
            case .options: Preferences()
            }
        }
        .safeAreaInset(edge:.bottom, spacing:0) {
            if #available(iOS 26.1,*) { EmptyView() }
            else if let t = r.displayed, item != .playing {
                MiniPlayer(t:t,embedded:false) { page = .playing }
                    .ondiaGlass(28).padding(.horizontal,12).padding(.vertical,4)
            }
        }
    }
}

struct Wordmark: View {
    @Environment(\.skin) private var skin
    var body: some View {
        HStack(spacing:6) {
            Wave()
            Text(skin.hardEdges ? "ONDIA" : "ondia")
                .font(skin.name == "Ondia" ? .custom(skin.displayFace,size:28,relativeTo:.title) :
                      skin.heading(skin.name == "8 bits" ? 17 : 28))
                .tracking(skin.hardEdges ? 0 : -1).lineLimit(1).minimumScaleFactor(0.7)
                .foregroundStyle(skin.ink)
        }.accessibilityElement(children:.combine).accessibilityLabel("Ondia")
    }
}

private struct Start: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Binding var page: Page
    @Binding var files: Bool
    @State private var choosing = false
    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let split = geo.size.width > 660 && geo.size.width > geo.size.height
                ScrollView {
                    let layout = split ? AnyLayout(HStackLayout(spacing:32)) : AnyLayout(VStackLayout(spacing:15))
                    layout {
                        showcase.frame(maxWidth:split ? min(geo.size.width*0.42,415) : min(410,max(150,geo.size.height-338)))
                        actions.frame(maxWidth:420)
                    }.padding(.horizontal,24).padding(.vertical,20)
                        .frame(maxWidth:.infinity,minHeight:geo.size.height)
                }.scrollBounceBehavior(.basedOnSize)
            }
            .background {
                if r.db.tracks.isEmpty {
                    PlayerBackdrop(song:Track.demos[0],url:Bundle.main.url(forResource:"demo1",withExtension:"jpg"))
                        .ignoresSafeArea()
                } else { StationPaper().ignoresSafeArea() }
            }
            .toolbar {
                ToolbarItem(placement:.topBarLeading) { Wordmark() }
                ToolbarItem(placement:.topBarTrailing) {
                    Button { choosing = true } label: { Label("Personalizar",systemImage:"paintpalette") }
                }
                ToolbarItem(placement:.topBarTrailing) { AirPlay().frame(width:44,height:44) }
            }
        }.sheet(isPresented:$choosing) { AppearanceSheet() }
    }

    private var showcase: some View {
        // El abanico de ejemplo solo pertenece a la bienvenida. Si la cola
        // ya ha arrancado, conservar los huecos sin vecino en cada extremo.
        let selection: [Track?]
        if let current = r.current, r.station == nil {
            selection = [current, r.neighbor(-1), r.neighbor(1)]
        } else if let station = r.station {
            selection = [station.item]
        } else {
            let tracks = r.db.tracks.isEmpty ? Track.demos : Array(r.db.tracks.prefix(3))
            selection = tracks.map { Optional($0) }
        }
        return Color.clear.aspectRatio(1.11,contentMode:.fit).overlay {
            GeometryReader { geo in
                let s = geo.size.height * 0.79
                ZStack {
                    ForEach(Array(selection.indices),id:\.self) { i in
                        if let song = selection[i], i == 0 || skin.name == "Ondia" {
                            let step: CGFloat = i == 0 ? 0 : i == 1 ? -1 : 1
                            NeighborArt(song:song).id(song.id)
                                .frame(width:s,height:s)
                                .rotationEffect(.degrees(Double(step)*10))
                                .offset(x:step*s*0.164,y:abs(step)*s*0.044)
                                .zIndex(-Double(i))
                        }
                    }
                }.frame(width:geo.size.width,height:geo.size.height)
            }
        }.accessibilityHidden(true)
    }

    private var actions: some View {
        VStack(alignment:.leading,spacing:13) {
            Text(r.db.tracks.isEmpty ? "Tu música, en el aire" : "Tu biblioteca")
                .font(skin.heading(skin.name == "8 bits" ? 23 : 36)).foregroundStyle(skin.ink)
            if r.db.tracks.isEmpty {
                Text("Escucha una sesión de tres temas con el DJ o añade tu música.")
                    .foregroundStyle(skin.muted).fixedSize(horizontal:false,vertical:true)
            } else {
                Text("\(r.db.tracks.count) temas").foregroundStyle(skin.muted)
            }
            Button {
                if r.db.tracks.isEmpty { r.demo() }
                else { r.play(r.db.tracks,shuffle:true) }
            } label: {
                Label(r.db.tracks.isEmpty ? "Probar la radio" : "Mezclar la biblioteca",systemImage:r.db.tracks.isEmpty ? "play.fill" : "shuffle")
                    .font(.headline).frame(maxWidth:.infinity,minHeight:38)
            }.glassPrimary().tint(skin.accent).foregroundStyle(skin.paper)
            Button { files = true } label: { Label("Añadir desde Archivos",systemImage:"folder.badge.plus").frame(minHeight:44) }
            Button { page = .fm } label: { Label("Radio FM",systemImage:"dot.radiowaves.left.and.right").frame(minHeight:44) }
            NavigationLink { ConnectionView() } label: { Label("Conectar un servidor",systemImage:"externaldrive.connected.to.line.below").frame(minHeight:44) }
            if r.connecting { ProgressView("Leyendo el catálogo…") }
        }
    }
}

struct Thumb: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let t: Track
    var size: CGFloat = 46
    @State private var coverURL: URL?
    var body: some View {
        Sleeve(song:t,image:nil,url:coverURL).frame(width:size,height:size)
            .clipShape(RoundedRectangle(cornerRadius:min(size/4,skin.radius)))
            .task(id:t) {
                coverURL = nil
                guard let url = await r.cover(t,online:r.trip == nil && r.travelProgress == nil), !Task.isCancelled else { return }
                coverURL = url
            }
    }
}

@available(iOS 26.1,*)
private struct EmbeddedMini: View {
    @Environment(\.tabViewBottomAccessoryPlacement) private var placement
    let t: Track
    let show: () -> Void
    var body: some View {
        MiniPlayer(t:t,embedded:true,inline:placement == .inline,show:show)
    }
}

private struct MiniPlayer: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let t: Track
    @Environment(\.dynamicTypeSize) private var type
    let embedded: Bool
    var inline = false
    let show: () -> Void
    private var tight: Bool { inline || (embedded && type >= .xLarge) }
    var body: some View {
        HStack(spacing:0) {
            Button(action:show) {
                HStack(spacing:9) {
                    if t.source == "radio" { Image(systemName:"dot.radiowaves.left.and.right") }
                    else if !inline { Thumb(t:t,size:embedded ? 33 : 40) }
                    VStack(alignment:.leading,spacing:2) {
                        Marquee(label:t.title).font(skin.heading(skin.name == "8 bits" ? 11 : 15))
                            .dynamicTypeSize(...(embedded ? DynamicTypeSize.xxxLarge : .accessibility5))
                        if !tight { Text(t.artist).font(.caption).lineLimit(1).foregroundStyle(skin.muted) }
                        if !tight && t.source != "radio" {
                            SeekBar(clock:r.meter,mini:true)
                        }
                    }
                }.frame(maxWidth:.infinity,minHeight:44,alignment:.leading).contentShape(Rectangle())
            }.accessibilityLabel("Abrir \(t.title), de \(t.artist)")
            Button { r.toggle() } label: {
                Group {
                    if r.loading { ProgressView() }
                    else { Image(systemName:r.playing ? "pause.fill" : "play.fill").contentTransition(.symbolEffect(.replace)) }
                }.frame(width:44,height:44).contentShape(Rectangle())
            }.accessibilityLabel(r.loading ? "Cancelar" : r.playing ? "Pausar" : "Reproducir")
            if !inline && t.source != "radio" && r.neighbor(1) != nil {
                Button { r.next() } label: { Image(systemName:"forward.end.fill").frame(width:44,height:44) }
                    .accessibilityLabel("Siguiente")
            }
        }.buttonStyle(.plain).foregroundStyle(skin.ink)
            .padding(.leading,embedded ? 8 : 10).padding(.trailing,4).padding(.vertical,embedded ? 0 : 5)
            .simultaneousGesture(DragGesture(minimumDistance:25).onEnded { v in
                if abs(v.translation.height) > abs(v.translation.width) {
                    if v.translation.height < -32 { show() }
                } else if t.source != "radio", v.translation.width < -60, r.neighbor(1) != nil { r.next() }
                else if t.source != "radio", v.translation.width > 60, let i = r.neighborIndex(-1) { r.jump(i) }
            })
    }
}
