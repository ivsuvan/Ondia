// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct LibraryView: View {
    @EnvironmentObject var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.verticalSizeClass) private var height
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
    @State private var askList = false
    @State private var server = false
    @State private var name = ""
    @State private var requested: LibrarySelection?
    @State private var matches = MusicMatches()
    @State private var totalSeconds = 0.0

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
            if skin.name == "Ondia" && matches.songs.count <= 4 && query.isEmpty { return true }
            return ["Prisma","Brisa","Surco","8 bits"].contains(skin.name)
        }
    }

    private var home: Bool {
        section == .songs && query.isEmpty && origin == .all && !matches.songs.isEmpty
    }

    private var showRecent: Bool {
        home && order == .original && layout == .theme && !useGrid && height != .compact &&
        !type.isAccessibilitySize && matches.songs.count > 4 &&
        !["Winamp","Cinta","iPod Classic"].contains(skin.name)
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
                totalSeconds = durationOfSongs(result.songs)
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
            .onChange(of:section) { old,next in
                if !old.catalog || !next.catalog { query = "" }
            }
            .searchable(text:$query,placement:.navigationBarDrawer(displayMode:height == .compact ? .automatic : .always),prompt:prompt)
            .autocorrectionDisabled()
            .navigationDestination(isPresented:$server) { ConnectionView() }
            .navigationDestination(isPresented:$askList) { AskPlaylist() }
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
        return Text("Canción, artista, álbum o etiqueta")
    }

    @ViewBuilder private var activeFilters: some View {
        let source = origin == .all ? nil : origin.rawValue
        let sort = section.grouped || order == .original ? nil : order.rawValue
        if source != nil || sort != nil {
            Button {
                origin = .all
                if !section.grouped { order = .original }
            } label: {
                HStack(spacing:8) {
                    Text([source,sort].compactMap { $0 }.joined(separator:" · "))
                        .font(.subheadline.weight(.medium)).multilineTextAlignment(.leading)
                    Image(systemName:"xmark.circle.fill")
                }.foregroundStyle(skin.accent).frame(minHeight:44).contentShape(Rectangle())
            }.buttonStyle(.plain).accessibilityHint("Quitar filtros y ordenación")
        }
    }

    @ToolbarContentBuilder private var tools: some ToolbarContent {
        if !type.isAccessibilitySize {
            ToolbarItem(placement:.principal) {
                Text("Biblioteca").font(skin.heading(skin.name == "8 bits" ? 15 : 21)).lineLimit(1)
                    .minimumScaleFactor(0.75).foregroundStyle(skin.ink).accessibilityAddTraits(.isHeader)
            }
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
                    Image(systemName:origin == .all && (section.grouped || order == .original) && layout == .theme ? "line.3.horizontal.decrease.circle" : "line.3.horizontal.decrease.circle.fill")
                }.accessibilityLabel("Filtrar, ordenar y cambiar vista")
            }
        } else if section == .lists {
            ToolbarItem(placement:.topBarLeading) {
                Button("Pedir una lista al DJ",systemImage:"mic") { askList = true }
            }
        }
        ToolbarItem(placement:.topBarTrailing) {
            NavigationLink { ListeningStats() } label: { Image(systemName:"chart.bar.fill") }
                .accessibilityLabel("Estadísticas")
        }
        ToolbarItem(placement:.topBarTrailing) {
            Menu {
                Button("Pedir una lista al DJ",systemImage:"mic") { askList = true }
                Button("Añadir desde Archivos",systemImage:"folder") { files = true }.disabled(r.importing)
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
                Text(progress).frame(maxWidth:.infinity,alignment:.leading)
                Button("Cancelar") { r.travel?.cancel() }.frame(minHeight:44)
            }.font(.subheadline).padding(.horizontal,16)
        }
    }

    private var empty: some View {
        ScrollView {
            if r.db.tracks.isEmpty && query.isEmpty && (r.importing || r.connecting) {
                Spacer()
            } else if r.db.tracks.isEmpty && query.isEmpty {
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
                ContentUnavailableView {
                    Label("Sin favoritos",systemImage:"heart")
                } description: {
                    Text("Abre el menú de una canción y elige «Añadir a favoritos».")
                } actions: {
                    Button("Ver canciones") { section = .songs }.frame(minHeight:44)
                }
            } else {
                ContentUnavailableView {
                    Label("Sin coincidencias",systemImage:"magnifyingglass")
                } description: {
                    if origin != .all { Text("Buscando en \(origin.rawValue.lowercased()).") }
                } actions: {
                    Button("Quitar filtros") { query = ""; origin = .all; order = .original }.frame(minHeight:44)
                }
            }
        }.frame(maxWidth:.infinity,maxHeight:.infinity)
    }

    private var summary: some View {
        VStack(alignment:.leading,spacing:10) {
            if showRecent {
                ReturnShelf(tracks:matches.songs,browse:{ selectedGroup = $0 },page:$page)
            }
            activeFilters
            TracksHeader(tracks:matches.songs,duration:totalSeconds,page:$page)
            if home { CoffeeBanner { supporting = true } }
        }
    }

    private var columns: [GridItem] {
        let wide = skin.name == "Surco" || skin.name == "Brisa"
        let minimum: CGFloat = type >= .xxLarge ? 185 : wide ? 150 : 134
        let gutter: CGFloat = skin.hardEdges || skin.name == "Prisma" ? 10 : 16
        return [GridItem(.adaptive(minimum:minimum,maximum:255),spacing:gutter,alignment:.top)]
    }

    private var grid: some View {
        ScrollView {
            VStack(spacing:16) {
                summary
                LazyVGrid(columns:columns,alignment:.center,spacing:skin.hardEdges ? 14 : 22) {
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
            }.padding(.horizontal,16).padding(.top,10).padding(.bottom,20)
        }.scrollDismissesKeyboard(.immediately)
    }

    private var rows: some View {
        List {
            summary.listRowBackground(Color.clear).listRowSeparator(.hidden)
                .listRowInsets(EdgeInsets(top:10,leading:16,bottom:12,trailing:16))
            if section.grouped {
                ForEach(matches.groups) { group in
                    groupButton(group,tile:false).listRowBackground(Color.clear)
                }
            } else {
                ForEach(NumberedTracks(songs:matches.songs)) { item in
                    SongRow(t:item.track,number:item.number,browse:{ selectedGroup = $0 }) { start(item.track) }
                        .librarySwipes(item.track)
                }
            }
        }.listStyle(.plain).scrollContentBackground(.hidden).scrollDismissesKeyboard(.immediately)
    }

    private func groupButton(_ group: MusicGroup, tile: Bool) -> some View {
        Button { selectedGroup = group.id } label: {
            if tile {
                VStack(alignment:.leading,spacing:8) {
                    CatalogCover(song:group.representative,round:section == .artists)
                    groupInfo(group,centered:section == .artists)
                }
            } else {
                HStack(spacing:12) {
                    if skin.name != "Winamp" && !type.isAccessibilitySize {
                        CatalogCover(song:group.representative,round:section == .artists).frame(width:64,height:64)
                    }
                    groupInfo(group)
                    Image(systemName:"chevron.right").font(.caption).foregroundStyle(skin.muted)
                }.frame(minHeight:46).contentShape(Rectangle())
            }
        }.buttonStyle(.plain)
            .accessibilityLabel(group.title + ", " + group.subtitle)
            .accessibilityHint("Ver canciones")
    }

    private func groupInfo(_ group: MusicGroup, centered: Bool = false) -> some View {
        VStack(alignment:centered ? .center : .leading,spacing:3) {
            Text(group.title).font(type.isAccessibilitySize ? .headline : skin.heading(skin.name == "8 bits" ? 14 : 18))
                .foregroundStyle(skin.ink).lineLimit(type.isAccessibilitySize ? nil : 2)
            Text(group.subtitle).font(.footnote).foregroundStyle(skin.muted).lineLimit(type.isAccessibilitySize ? nil : 2)
        }.frame(maxWidth:.infinity,alignment:centered ? .center : .leading)
            .multilineTextAlignment(centered ? .center : .leading)
            .fixedSize(horizontal:false,vertical:true)
    }

    private func start(_ song: Track) {
        r.play(matches.songs,from:song)
        page = .playing
    }
}

private struct MusicTabs: View {
    @Environment(\.skin) private var skin
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Environment(\.dynamicTypeSize) private var type
    @Binding var section: MusicSection

    private var keys: Bool { ["Cinta","8 bits","Winamp","iPod Classic","Cyberpunk"].contains(skin.name) }
    private let sections: [MusicSection] = [.songs,.favorites,.albums,.artists,.lists,.styles,.trips]

    var body: some View {
        if type.isAccessibilitySize {
            Picker("Sección",selection:$section) {
                ForEach(sections,id:\.self) { Text($0.rawValue).tag($0) }
            }.pickerStyle(.menu).frame(maxWidth:.infinity,minHeight:44,alignment:.leading).padding(.horizontal,12)
        } else {
            tabs
        }
    }

    private var tabs: some View {
        ScrollViewReader { reader in
            ScrollView(.horizontal,showsIndicators:false) {
                HStack(spacing:keys ? 3 : 21) {
                    ForEach(sections,id:\.self) { tab in
                        let chosen = section == tab
                        Button { section = tab } label: {
                            Text(tab.rawValue)
                                .font(skin.heading(skin.name == "8 bits" ? 13 : keys ? 15 : 18))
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
            }.onAppear { reader.scrollTo(section,anchor:.center) }
            .onChange(of:section) { _,item in
                withAnimation(reduce ? nil : .easeInOut(duration:0.22)) { reader.scrollTo(item,anchor:.center) }
            }
        }
    }
}

// Conservar el identificador de la canción y el número de fila sin copiar todo el catálogo.
private struct NumberedTracks: RandomAccessCollection {
    struct Element: Identifiable {
        let number: Int
        let track: Track
        var id: String { track.id }
    }
    let songs: [Track]
    var startIndex: Int { songs.startIndex }
    var endIndex: Int { songs.endIndex }
    subscript(position: Int) -> Element {
        Element(number:position+1,track:songs[position])
    }
}

private func durationOfSongs(_ tracks: [Track]) -> Double {
    tracks.reduce(0) { total,song in
        total + (song.duration.isFinite && song.duration > 0 ? song.duration : 0)
    }
}

private struct TracksHeader: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    let tracks: [Track]
    let duration: Double
    @Binding var page: Page

    private var length: String {
        let seconds = Int(min(duration,1e12))
        if seconds < 60 { return "\(seconds) s" }
        let minutes = seconds / 60
        if minutes < 60 { return "\(minutes) min" }
        return minutes % 60 == 0 ? "\(minutes / 60) h" : "\(minutes / 60) h \(minutes % 60) min"
    }

    var body: some View {
        let layout = type.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment:.leading,spacing:10)) : AnyLayout(HStackLayout(spacing:10))
        layout {
            VStack(alignment:.leading,spacing:1) {
                Text(themeCount(tracks.count))
                    .font(type.isAccessibilitySize ? .headline : skin.heading(skin.hardEdges ? 16 : 21))
                    .foregroundStyle(skin.ink).accessibilityAddTraits(.isHeader)
                if duration > 0 {
                    Text(length).font(.subheadline.monospacedDigit()).foregroundStyle(skin.muted)
                }
            }.frame(maxWidth:.infinity,alignment:.leading)
            HStack(spacing:8) {
                Button {
                    r.play(tracks,shuffle:false)
                    page = .playing
                } label: {
                    Image(systemName:"play.fill").frame(minWidth:56,minHeight:44)
                        .foregroundStyle(skin.paper)
                        .background(skin.accent,in:RoundedRectangle(cornerRadius:skin.hardEdges ? 2 : 22))
                }.accessibilityLabel("Reproducir en orden")
                Button {
                    r.play(tracks,shuffle:true)
                    page = .playing
                } label: {
                    Image(systemName:"shuffle").frame(minWidth:48,minHeight:44)
                        .foregroundStyle(skin.accent)
                        .background(skin.accent.opacity(0.10),in:RoundedRectangle(cornerRadius:skin.hardEdges ? 2 : 22))
                }.accessibilityLabel("Mezclar")
            }.buttonStyle(.plain).font(.headline)
        }
    }
}

private struct MusicGroupView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.horizontalSizeClass) private var width
    @Environment(\.verticalSizeClass) private var height
    let key: MusicGroupID
    let origin: MusicOrigin
    @Binding var page: Page

    var body: some View {
        let tracks = r.db.tracks.filter { origin.matches($0) && MusicGroupID(key.section,$0) == key }
        List {
            if let first = tracks.first {
                let group = MusicGroup(id:key,tracks:tracks,first:first)
                let split = !type.isAccessibilitySize && (width == .regular || height == .compact)
                let layout = split ? AnyLayout(HStackLayout(spacing:22)) : AnyLayout(VStackLayout(spacing:14))
                layout {
                    CatalogCover(song:first,round:key.section == .artists)
                        .frame(maxWidth:height == .compact ? 128 : 212)
                    VStack(alignment:split ? .leading : .center,spacing:7) {
                        Text(group.title).font(type.isAccessibilitySize ? .title.bold() : skin.heading(skin.hardEdges ? 23 : 29))
                            .multilineTextAlignment(split ? .leading : .center)
                            .accessibilityAddTraits(.isHeader)
                        if key.section == .albums && !first.artist.isEmpty {
                            Text(first.artist).foregroundStyle(skin.muted)
                        }
                        TracksHeader(tracks:tracks,duration:durationOfSongs(tracks),page:$page).padding(.top,8)
                    }
                }
                .padding(.vertical,8)
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                ForEach(NumberedTracks(songs:tracks)) { item in
                    SongRow(t:item.track,number:item.number) {
                        r.play(tracks,from:item.track)
                        page = .playing
                    }.librarySwipes(item.track)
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
