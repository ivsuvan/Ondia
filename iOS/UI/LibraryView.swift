// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct LibraryView: View {
    @EnvironmentObject var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Binding var page: Page
    @Binding var files: Bool
    @State private var supporting = false
    @State private var section = MusicSection.songs
    @State private var origin = MusicOrigin.all
    @State private var order = MusicOrder.original
    @State private var layout = MusicLayout.theme
    @State private var query = ""
    @State private var selectedGroup: MusicGroupID?
    @State private var newList = false
    @State private var server = false
    @State private var name = ""
    @State private var requested: LibrarySelection?
    @State private var matches = MusicMatches()

    private var request: LibrarySelection {
        LibrarySelection(tracks:section.catalog ? r.db.tracks : [],
                         favorites:section == .favorites ? r.db.favorites : [],
                         section:section,origin:origin,order:order,query:query,tags:r.db.tags ?? [:])
    }

    private var useGrid: Bool {
        guard section.catalog && !type.isAccessibilitySize else { return false }
        switch layout {
        case .covers: return true
        case .rows: return false
        case .theme:
            if section.grouped { return !["Winamp","Cinta","Pulso"].contains(skin.name) }
            return ["Prisma","Brisa","Surco","8 bits"].contains(skin.name)
        }
    }

    var body: some View {
        let selection = request
        NavigationStack {
            VStack(spacing:0) {
                MusicTabs(section:$section)
                status
                if section == .lists {
                    SavedPlaylists(page:$page,query:query,newList:$newList)
                } else if section == .trips {
                    TripsLibrary(page:$page,query:query)
                } else if requested?.section != section || requested?.query != query ||
                            requested?.origin != origin || requested?.order != order {
                    ProgressView("Buscando música…").frame(maxWidth:.infinity,maxHeight:.infinity)
                } else if matches.songs.isEmpty {
                    empty
                } else if useGrid {
                    grid
                } else {
                    rows
                }
            }
            .task(id:selection) {
                if selection.query != requested?.query && !selection.query.isEmpty {
                    try? await Task.sleep(nanoseconds:100_000_000)
                }
                guard !Task.isCancelled, let result = await selection.calculate(), !Task.isCancelled else { return }
                matches = result
                requested = selection
            }
            .sheet(isPresented:$supporting) {
                NavigationStack {
                    SupportView()
                        .toolbar {
                            ToolbarItem(placement:.confirmationAction) {
                                Button("Listo") { supporting = false }
                            }
                        }
                }.presentationDetents([.fraction(0.62),.large]).ondiaSheet()
            }
            .navigationTitle("Biblioteca")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { tools }
            .onChange(of:r.station?.id) { _,station in if station != nil { page = .playing } }
            .searchable(text:$query,placement:.navigationBarDrawer(displayMode:.always),prompt:prompt)
            .navigationDestination(isPresented:$server) { ConnectionView() }
            .navigationDestination(item:$selectedGroup) { id in
                MusicGroupView(key:id,origin:origin,page:$page)
            }
            .ondiaScreen()
            .alert("Nueva lista",isPresented:$newList) {
                TextField("Nombre",text:$name)
                Button("Cancelar",role:.cancel) { name = "" }
                Button("Crear") {
                    let clean = name.trimmingCharacters(in:.whitespacesAndNewlines)
                    guard !clean.isEmpty else { return }
                    r.db.shelves.append(Shelf(name:clean,ids:[]))
                    r.persist()
                    name = ""
                    query = ""
                    section = .lists
                }.disabled(name.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
            }
        }
    }

    private var prompt: Text {
        if section == .lists { return Text("Buscar una lista") }
        if section == .trips { return Text("Buscar un viaje") }
        return Text("Tema, artista, estilo o etiqueta")
    }

    @ToolbarContentBuilder private var tools: some ToolbarContent {
        ToolbarItem(placement:.principal) {
            Text("Biblioteca").font(skin.heading(20)).lineLimit(1)
                .foregroundStyle(skin.ink).accessibilityAddTraits(.isHeader)
        }
        if section.catalog {
            ToolbarItem(placement:.topBarLeading) {
                Menu {
                    if let tags = r.db.tags, !tags.isEmpty {
                        Menu("Etiquetas") {
                            ForEach(Set(tags.values.flatMap { $0 }).sorted(),id:\.self) { tag in
                                Button(tag) { section = .songs; query = tag }
                            }
                        }
                    }
                    Picker("Fuente",selection:$origin) {
                        ForEach(MusicOrigin.allCases,id:\.self) { Text($0.rawValue).tag($0) }
                    }
                    if !section.grouped {
                        Picker("Ordenar por",selection:$order) {
                            ForEach(MusicOrder.allCases,id:\.self) { Text($0.rawValue).tag($0) }
                        }
                    }
                    Picker("Vista",selection:$layout) {
                        ForEach(MusicLayout.allCases,id:\.self) { Text($0.rawValue).tag($0) }
                    }
                } label: {
                    Image(systemName:origin == .all && order == .original ? "line.3.horizontal.decrease.circle" : "line.3.horizontal.decrease.circle.fill")
                }.accessibilityLabel("Filtrar, ordenar y cambiar vista")
            }
        }
        ToolbarItem(placement:.topBarTrailing) {
            NavigationLink { ListeningStats() } label: { Image(systemName:"chart.bar.fill") }
                .accessibilityLabel("Estadísticas")
        }
        ToolbarItem(placement:.topBarTrailing) {
            Menu {
                NavigationLink { StationDirectory() } label: { Label("Radio en directo",systemImage:"dot.radiowaves.left.and.right") }
                NavigationLink { AskPlaylist() } label: { Label("Pedir una lista al DJ",systemImage:"mic") }
                Button("Añadir desde Archivos",systemImage:"folder") { files = true }
                Button("Nueva lista",systemImage:"music.note.list") { newList = true }
                Button("Viajes sin conexión",systemImage:"airplane") { section = .trips; query = "" }
                Section {
                    Button("Conexión y servidor",systemImage:"externaldrive") { server = true }
                    if !r.db.server.url.isEmpty {
                        Button("Sincronizar servidor",systemImage:"arrow.clockwise") {
                            r.connect(r.db.server,password:r.password)
                        }.disabled(r.connecting || r.travel != nil)
                    }
                    Button("Añadir maquetas",systemImage:"waveform") { r.add(Track.demos) }
                }
            } label: { Image(systemName:"plus") }.accessibilityLabel("Añadir música y gestionar fuentes")
        }
    }

    @ViewBuilder private var status: some View {
        if r.importing { ProgressView("Importando música…").padding(.vertical,8) }
        if r.connecting { ProgressView("Sincronizando…").padding(.vertical,8) }
        if let progress = r.travelProgress {
            HStack {
                ProgressView()
                Marquee(label:progress)
                Button("Cancelar") { r.travel?.cancel() }.frame(minHeight:44)
            }.font(.subheadline).padding(.horizontal,16)
        }
    }

    private var empty: some View {
        ScrollView {
            if r.db.tracks.isEmpty && query.isEmpty {
                ContentUnavailableView {
                    Label("Tu biblioteca",systemImage:"music.note.list")
                } description: {
                    Text("Añade canciones del dispositivo o conecta tu servidor de música.")
                } actions: {
                    VStack {
                        Button("Añadir música",systemImage:"folder") { files = true }
                            .buttonStyle(.borderedProminent).controlSize(.large).foregroundStyle(skin.paper)
                        Button("Conectar un servidor",systemImage:"server.rack") { server = true }.frame(minHeight:44)
                        Button("Probar las maquetas",systemImage:"play") { r.demo(); page = .playing }.frame(minHeight:44)
                    }
                }
            } else if query.isEmpty && origin == .all && section == .favorites {
                ContentUnavailableView("Sin favoritos",systemImage:"heart",description:Text("Pulsa el corazón de una canción para guardarla aquí."))
            } else {
                ContentUnavailableView {
                    Label("Sin coincidencias",systemImage:"magnifyingglass")
                } description: {
                    if origin != .all { Text("Buscando en \(origin.rawValue.lowercased()).") }
                } actions: {
                    Button("Ver todo") { query = ""; origin = .all }.frame(minHeight:44)
                }
            }
        }.frame(maxWidth:.infinity,maxHeight:.infinity)
    }

    private var summary: some View {
        VStack(spacing:4) {
            TracksHeader(tracks:matches.songs,origin:origin,page:$page)
            if section == .songs && query.isEmpty && origin == .all && !matches.songs.isEmpty {
                CoffeeBanner { supporting = true }
            }
        }
    }

    private var grid: some View {
        ScrollView {
            VStack(spacing:8) {
                summary
                LazyVGrid(columns:[GridItem(.adaptive(minimum:134,maximum:224),spacing:16)],alignment:.leading,spacing:22) {
                    if section.grouped {
                        ForEach(matches.groups) { group in
                            groupButton(group,tile:true)
                        }
                    } else {
                        ForEach(matches.songs) { song in
                            CoverTrack(song:song,browse:{ selectedGroup = $0 }) { start(song) }
                        }
                    }
                }
            }.padding(.horizontal,16).padding(.bottom,20)
        }.scrollDismissesKeyboard(.immediately)
    }

    private var rows: some View {
        List {
            summary.listRowBackground(Color.clear).listRowSeparator(.hidden)
            if section.grouped {
                ForEach(matches.groups) { group in
                    groupButton(group,tile:false).listRowBackground(Color.clear)
                }
            } else {
                ForEach(Array(matches.songs.enumerated()),id:\.element.id) { index, song in
                    SongRow(t:song,number:index + 1,browse:{ selectedGroup = $0 }) { start(song) }
                        .librarySwipes(song)
                }
            }
        }.listStyle(.plain).scrollContentBackground(.hidden).scrollDismissesKeyboard(.immediately)
    }

    private func groupButton(_ group: MusicGroup, tile: Bool) -> some View {
        Button { selectedGroup = group.id } label: {
            if tile {
                VStack(alignment:.leading,spacing:8) {
                    CatalogCover(song:group.representative,round:section == .artists)
                    groupInfo(group)
                }
            } else {
                HStack(spacing:12) {
                    if skin.name != "Winamp" {
                        CatalogCover(song:group.representative,round:section == .artists).frame(width:64,height:64)
                    }
                    groupInfo(group)
                    Image(systemName:"chevron.right").font(.caption).foregroundStyle(skin.muted)
                }.frame(minHeight:46).contentShape(Rectangle())
            }
        }.buttonStyle(.plain)
    }

    private func groupInfo(_ group: MusicGroup) -> some View {
        VStack(alignment:.leading,spacing:3) {
            Marquee(label:group.title).font(skin.heading(18)).foregroundStyle(skin.ink)
            Marquee(label:group.subtitle).font(.footnote).foregroundStyle(skin.muted)
        }.frame(maxWidth:.infinity,alignment:.leading)
    }

    private func start(_ song: Track) {
        r.play(matches.songs,from:song)
        page = .playing
    }
}

private struct MusicTabs: View {
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Binding var section: MusicSection

    private var keys: Bool { ["Cinta","8 bits","Winamp","iPod Classic","Cyberpunk"].contains(skin.name) }

    var body: some View {
        ScrollViewReader { reader in
            ScrollView(.horizontal,showsIndicators:false) {
                HStack(spacing:keys ? 3 : 18) {
                    ForEach(MusicSection.allCases,id:\.self) { tab in
                        let chosen = section == tab
                        Button { section = tab } label: {
                            Text(tab.rawValue)
                                .font(skin.heading(keys ? 14 : 16))
                                .italic(chosen && ["Surco","Brisa","Linde"].contains(skin.name))
                                .foregroundStyle(chosen ? (keys ? skin.paper : skin.accent) : skin.muted)
                                .fixedSize().padding(.horizontal,keys ? 10 : 0)
                                .frame(minWidth:44,minHeight:44)
                                .background {
                                    if keys {
                                        RoundedRectangle(cornerRadius:skin.name == "Cinta" ? 4 : 0)
                                            .fill(chosen ? skin.accent : skin.panel)
                                    }
                                }.overlay(alignment:.bottom) {
                                    if chosen && !keys {
                                        Rectangle().fill(skin.accent).frame(height:skin.name == "Surco" ? 1 : 3)
                                    }
                                }.contentShape(Rectangle())
                        }.buttonStyle(.plain).id(tab)
                            .accessibilityAddTraits(chosen ? .isSelected : [])
                    }
                }.padding(.horizontal,16)
            }.onChange(of:section) { _,item in
                withAnimation(reduce ? nil : .easeInOut(duration:0.22)) { reader.scrollTo(item,anchor:.center) }
            }
        }
    }
}

private struct TracksHeader: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let tracks: [Track]
    let origin: MusicOrigin
    @Binding var page: Page

    var body: some View {
        HStack(spacing:6) {
            VStack(alignment:.leading,spacing:2) {
                Text(themeCount(tracks.count)).font(.subheadline.weight(.semibold))
                if origin != .all { Text(origin.rawValue).font(.caption) }
            }.foregroundStyle(skin.muted)
            Spacer(minLength:0)
            HStack(spacing:0) {
                Button {
                    r.play(tracks,shuffle:false)
                    page = .playing
                } label: { Image(systemName:"play.fill").frame(width:48,height:44) }
                    .accessibilityLabel("Reproducir en orden")
                Button {
                    r.play(tracks,shuffle:true)
                    page = .playing
                } label: { Image(systemName:"shuffle").frame(width:48,height:44) }
                    .accessibilityLabel("Mezclar")
            }.buttonStyle(.borderless).ondiaGlass(skin.hardEdges ? 5 : 22)
        }
    }
}

private struct MusicGroupView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let key: MusicGroupID
    let origin: MusicOrigin
    @Binding var page: Page

    var body: some View {
        let tracks = r.db.tracks.filter { origin.matches($0) && MusicGroupID(key.section,$0) == key }
        List {
            if let first = tracks.first {
                let group = MusicGroup(id:key,tracks:tracks,first:first)
                VStack(spacing:14) {
                    CatalogCover(song:first,round:key.section == .artists).frame(maxWidth:200)
                    Text(group.title).font(skin.heading(27)).multilineTextAlignment(.center)
                    if key.section == .albums { Text(first.artist).foregroundStyle(skin.muted) }
                    TracksHeader(tracks:tracks,origin:origin,page:$page)
                }
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                ForEach(Array(tracks.enumerated()),id:\.element.id) { i,song in
                    SongRow(t:song,number:i+1) { r.play(tracks,from:song); page = .playing }.librarySwipes(song)
                }
            } else {
                Text("Esta selección ya no está en la biblioteca.").listRowBackground(Color.clear)
            }
        }.listStyle(.plain).scrollContentBackground(.hidden).ondiaScreen()
            .navigationTitle(key.section.rawValue).navigationBarTitleDisplayMode(.inline)
    }
}

private struct LibrarySwipes: ViewModifier {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let song: Track
    func body(content: Content) -> some View {
        let saved = r.db.favorites.contains(song.id)
        content
            .swipeActions(edge:.leading) {
                Button(saved ? "Quitar de favoritos" : "Favorito",systemImage:saved ? "heart.slash" : "heart.fill") {
                    r.favorite(song)
                }.tint(skin.accent)
            }
            .swipeActions(edge:.trailing) {
                if r.trip == nil && r.current != nil {
                    Button("Después",systemImage:"text.insert") { r.playNext(song) }.tint(skin.accent)
                }
            }
    }
}

private extension View {
    func librarySwipes(_ t: Track) -> some View { modifier(LibrarySwipes(song:t)) }
}
