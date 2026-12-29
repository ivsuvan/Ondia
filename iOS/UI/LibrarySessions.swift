// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct SavedPlaylists: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Binding var page: Page
    let query: String
    @Binding var newList: Bool
    @State private var removing: Shelf?

    var body: some View {
        let search = MusicSearch(query)
        let lists = r.db.shelves.filter { search.matches($0.name) }
        List {
            Button("Nueva lista",systemImage:"plus") { newList = true }
                .frame(minHeight:44).listRowBackground(Color.clear)
            if lists.isEmpty {
                Text(query.isEmpty ? "Crea una lista para guardar tus canciones en el orden que prefieras." : "No se ha encontrado esa lista.")
                    .foregroundStyle(skin.muted).listRowBackground(Color.clear)
            }
            ForEach(lists) { shelf in
                NavigationLink {
                    Playlist(id:shelf.id,page:$page)
                } label: {
                    HStack(spacing:12) {
                        if let first = r.tracks(Array(shelf.ids.prefix(1))).first { Thumb(t:first) }
                        else { Image(systemName:"music.note.list").frame(width:46,height:46) }
                        VStack(alignment:.leading,spacing:4) {
                            Marquee(label:shelf.name).font(skin.heading(18))
                            Text(themeCount(shelf.ids.count)).font(.subheadline).foregroundStyle(skin.muted)
                        }
                    }
                }
                .listRowBackground(Color.clear)
                .swipeActions { Button("Eliminar",role:.destructive) { removing = shelf } }
                .contextMenu {
                    Button(role:.destructive) { removing = shelf } label: { Label("Eliminar lista",systemImage:"trash") }
                }
            }
        }
        .listStyle(.plain).scrollContentBackground(.hidden).scrollDismissesKeyboard(.immediately)
        .alert(item:$removing) { shelf in
            Alert(title:Text("¿Eliminar «\(shelf.name)»?"),message:Text("Las canciones seguirán en tu biblioteca."),
                  primaryButton:.destructive(Text("Eliminar")) {
                      r.db.shelves.removeAll { $0.id == shelf.id }
                      r.persist()
                  },secondaryButton:.cancel(Text("Cancelar")))
        }
    }
}

private struct Playlist: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let id: String
    @Binding var page: Page
    @State private var editing = false
    @State private var renaming = false
    @State private var draft = ""

    var body: some View {
        if let shelf = r.db.shelves.first(where:{ $0.id == id }) {
            let tracks = r.tracks(shelf.ids)
            let active = Set(tracks.map(\.id))
            let positions = shelf.ids.indices.filter { active.contains(shelf.ids[$0]) }
            List {
                Button("Elegir canciones",systemImage:"plus") { editing = true }
                    .frame(minHeight:44).listRowBackground(Color.clear)
                if tracks.count < shelf.ids.count {
                    Text("Quedan \(themeCount(shelf.ids.count - tracks.count)) por enlazar al importar la música.")
                        .font(.footnote).foregroundStyle(skin.muted).listRowBackground(Color.clear)
                }
                if !tracks.isEmpty {
                    HStack {
                        Button("Reproducir",systemImage:"play.fill") {
                            r.play(tracks,shuffle:false); page = .playing
                        }
                        Spacer()
                        Button("Mezclar",systemImage:"shuffle") {
                            r.play(tracks,shuffle:true); page = .playing
                        }
                    }.frame(minHeight:44).buttonStyle(.borderless).listRowBackground(Color.clear)
                }
                ForEach(tracks.indices,id:\.self) { i in
                    SongRow(t:tracks[i],number:i+1) { r.play(tracks,from:tracks[i]); page = .playing }
                }.onDelete { offsets in
                    guard let index = r.db.shelves.firstIndex(of:shelf) else { return }
                    let source = IndexSet(offsets.map { positions[$0] })
                    r.db.shelves[index].ids.remove(atOffsets:source)
                    r.persist()
                }.onMove { offsets,to in
                    guard let index = r.db.shelves.firstIndex(of:shelf) else { return }
                    // Los temas pendientes de una copia conservan su lugar mientras se edita la lista.
                    var available = tracks.map(\.id)
                    available.move(fromOffsets:offsets,toOffset:to)
                    var ids = shelf.ids
                    for (position, songID) in zip(positions,available) { ids[position] = songID }
                    r.db.shelves[index].ids = ids
                    r.persist()
                }
            }
            .toolbar {
                ToolbarItemGroup(placement:.topBarTrailing) {
                    Button("Renombrar",systemImage:"pencil") { draft = shelf.name; renaming = true }
                    EditButton()
                }
            }
            .listStyle(.plain).navigationTitle(shelf.name).navigationBarTitleDisplayMode(.inline)
            .scrollContentBackground(.hidden).ondiaScreen()
            .sheet(isPresented:$editing) { PlaylistEditor(id:id).ondiaSheet() }
            .alert("Nombre de la lista",isPresented:$renaming) {
                TextField("Nombre",text:$draft)
                Button("Cancelar",role:.cancel) {}
                Button("Guardar") {
                    if let index = r.db.shelves.firstIndex(where:{ $0.id == id }) {
                        r.db.shelves[index].name = draft.trimmingCharacters(in:.whitespacesAndNewlines)
                        r.persist()
                    }
                }.disabled(draft.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty)
            }
        }
    }
}

private struct PlaylistEditor: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dismiss) private var dismiss
    let id: String
    @State private var query = ""

    var body: some View {
        NavigationStack {
            if let shelf = r.db.shelves.first(where:{ $0.id == id }) {
                let selected = Set(shelf.ids)
                let search = MusicSearch(query)
                let songs = r.db.tracks.filter { search.matches($0) }
                List(songs) { song in
                    let added = selected.contains(song.id)
                    Button {
                        guard let i = r.db.shelves.firstIndex(where:{ $0.id == id }) else { return }
                        if added { r.db.shelves[i].ids.removeAll { $0 == song.id } }
                        else { r.db.shelves[i].ids.append(song.id) }
                        r.saveSoon()
                    } label: {
                        HStack(spacing:12) {
                            Thumb(t:song)
                            VStack(alignment:.leading,spacing:2) {
                                Marquee(label:song.title).font(.headline)
                                Marquee(label:song.artist).font(.subheadline).foregroundStyle(skin.muted)
                            }
                            Image(systemName:added ? "checkmark.circle.fill" : "circle")
                                .font(.title3).foregroundStyle(added ? skin.accent : skin.muted)
                        }.contentShape(Rectangle())
                    }.buttonStyle(.plain).listRowBackground(Color.clear)
                        .accessibilityAddTraits(added ? .isSelected : [])
                }
                .listStyle(.plain).scrollContentBackground(.hidden)
                .overlay {
                    if songs.isEmpty {
                        ContentUnavailableView(query.isEmpty ? "Biblioteca vacía" : "Sin coincidencias",systemImage:"music.note.list")
                    }
                }
                .searchable(text:$query,prompt:"Buscar música")
                .navigationTitle(shelf.name).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement:.confirmationAction) { Button("Listo") { dismiss() } } }
            }
        }
    }
}

struct QueueView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduce
    @State private var clearing = false
    @State private var editingTags: Track?

    var body: some View {
        let queue = r.db.queue
        let start = r.db.index + 1
        let locked = r.trip != nil
        ScrollViewReader { proxy in
            VStack(spacing:0) {
                if queue.indices.contains(r.db.index) {
                    positionBar {
                        withAnimation(reduce ? nil : .snappy) { proxy.scrollTo(r.db.index,anchor:.center) }
                    }
                }
                List {
                    // El índice distingue dos apariciones de la misma canción.
                    ForEach(queue.indices,id:\.self) { i in
                        row(queue,at:i,start:start,locked:locked)
                            .moveDisabled(locked || i < start || queue.count-start < 2)
                            .deleteDisabled(locked || i < start)
                    }
                    .onMove { offsets,to in
                        change(queue,start:start,offsets:offsets) {
                            $0.move(fromOffsets:offsets,toOffset:max(start,to))
                        }
                    }.onDelete { offsets in
                        change(queue,start:start,offsets:offsets) { $0.remove(atOffsets:offsets) }
                    }
                    if let trip = r.trip {
                        Text("\(trip.name) · El viaje conserva el orden de las intervenciones descargadas.")
                            .font(.footnote).foregroundStyle(skin.muted)
                            .listRowBackground(Color.clear).listRowSeparator(.hidden)
                    } else if start < queue.count {
                        Button("Vaciar la cola",role:.destructive) { clearing = true }
                            .frame(minHeight:44).listRowBackground(Color.clear).listRowSeparator(.hidden)
                    }
                }
                .listStyle(.plain).scrollContentBackground(.hidden)
                .onAppear { proxy.scrollTo(r.db.index,anchor:.center) }
            }
        }
        .ondiaScreen()
        .toolbar {
            if !locked && start < queue.count {
                ToolbarItem(placement:.topBarLeading) { EditButton() }
            }
        }
        .sheet(item:$editingTags) { TagEditor(song:$0) }
        .onChange(of:r.db.index) { _,_ in clearing = false }
        .onChange(of:r.db.queue) { _,_ in clearing = false }
        .confirmationDialog("¿Quitar los temas que quedan?",isPresented:$clearing,titleVisibility:.visible) {
            Button("Vaciar la cola",role:.destructive) { r.requeue([]) }
        } message: { Text("El tema actual seguirá sonando.") }
    }

    private func positionBar(locate: @escaping () -> Void) -> some View {
        let mode = r.settings.loop
        let position = Button(action:locate) {
            Text("Pista \(r.db.index+1) de \(r.db.queue.count)").font(.subheadline.bold().monospacedDigit())
                .frame(minHeight:44)
        }.foregroundStyle(skin.ink).accessibilityHint("Centrar la canción actual")
        let loop = Button {
            r.settings.loop = (r.settings.loop+1)%3
        } label: {
            Label(mode == 0 ? "Sin repetir" : mode == 1 ? "Repetir cola" : "Repetir tema",
                  systemImage:mode == 2 ? "repeat.1" : "repeat")
                .font(.subheadline).frame(minHeight:44)
        }.foregroundStyle(mode == 0 ? skin.muted : skin.accent)
            .accessibilityHint("Cambiar la repetición")
        return ViewThatFits(in:.horizontal) {
            HStack { position.fixedSize(); Spacer(minLength:12); loop.fixedSize() }
            VStack(alignment:.leading,spacing:0) { position; loop }
                .frame(maxWidth:.infinity,alignment:.leading)
        }.buttonStyle(.plain).padding(.horizontal,20)
    }

    @ViewBuilder private func row(_ queue: [String], at index: Int, start: Int, locked: Bool) -> some View {
        let active = index == start-1
        if let song = r.tracks([queue[index]]).first {
            Button {
                guard r.station == nil, r.db.index+1 == start, r.db.queue == queue else { return }
                if active { r.toggle() }
                else { r.jump(index); dismiss() }
            } label: {
                QueueLine(song:song,active:active,cued:r.trip?.cues[index] != nil)
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(active ? .isSelected : [])
            .accessibilityHint(active ? (r.loading ? "Cancelar" : r.playing ? "Pausar" : "Reproducir") : "Reproducir ahora")
            .listRowBackground(Color.clear).listRowSeparator(.hidden)
            .listRowInsets(EdgeInsets(top:0,leading:10,bottom:0,trailing:10))
            .contextMenu {
                if index < start {
                    SongActions(song:song,editTags:{ editingTags = $0 })
                } else {
                    Button("Reproducir ahora",systemImage:"play.fill") {
                        guard r.station == nil, r.db.index+1 == start, r.db.queue == queue else { return }
                        r.jump(index)
                        dismiss()
                    }
                    let offsets = IndexSet(integer:index)
                    if !locked && index > start {
                        Button("Reproducir después",systemImage:"arrow.up.to.line") {
                            change(queue,start:start,offsets:offsets) { $0.move(fromOffsets:offsets,toOffset:start) }
                        }
                    }
                    Button(r.db.favorites.contains(song.id) ? "Quitar de favoritos" : "Añadir a favoritos",systemImage:"heart") {
                        r.favorite(song)
                    }
                    if !locked {
                        Button(role:.destructive) {
                            change(queue,start:start,offsets:offsets) { $0.remove(atOffsets:offsets) }
                        } label: { Label("Quitar de la cola",systemImage:"trash") }
                    }
                }
            }
        }
    }

    private func change(_ expected: [String], start: Int, offsets: IndexSet, _ update: (inout [String]) -> Void) {
        // Mientras se arrastra una fila puede terminar la mezcla o cambiar el orden.
        guard r.trip == nil, r.station == nil, r.db.index+1 == start, r.db.queue == expected,
              offsets.allSatisfy({ $0 >= start && $0 < expected.count }) else { return }
        var songs = expected
        update(&songs)
        r.requeue(Array(songs.dropFirst(start)))
    }
}

private struct QueueLine: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    let song: Track
    let active: Bool
    let cued: Bool

    private var artist: String {
        let time = (active || type.isAccessibilitySize) && song.duration > 0 ? song.duration.clock : ""
        return [song.artist,time].filter { !$0.isEmpty }.joined(separator:" · ")
    }

    var body: some View {
        HStack(spacing:12) {
            if !type.isAccessibilitySize { Thumb(t:song,size:46) }
            VStack(alignment:.leading,spacing:3) {
                Group {
                    if type.isAccessibilitySize { Text(song.title).fixedSize(horizontal:false,vertical:true) }
                    else { Marquee(label:song.title) }
                }
                .font(skin.heading(skin.name == "8 bits" ? 14 : 17))
                .foregroundStyle(active ? skin.accent : skin.ink)
                HStack(spacing:4) {
                    if cued { Image(systemName:"mic.fill").accessibilityLabel("Incluye DJ") }
                    if r.db.favorites.contains(song.id) { Image(systemName:"heart.fill").accessibilityLabel("Favorito") }
                    Text(artist).lineLimit(type.isAccessibilitySize ? nil : 1)
                        .fixedSize(horizontal:false,vertical:true)
                }.font(.subheadline).foregroundStyle(skin.muted)
            }.frame(maxWidth:.infinity,alignment:.leading).multilineTextAlignment(.leading)
            if active {
                Image(systemName:r.loading ? "xmark" : r.playing ? "pause.fill" : "play.fill")
                    .font(.title3).foregroundStyle(skin.accent).frame(width:32,height:44)
                    .accessibilityLabel(r.loading ? "Cargando" : r.playing ? "En el aire" : "En pausa")
            } else if song.duration > 0 && !type.isAccessibilitySize {
                Text(song.duration.clock).font(.subheadline.monospacedDigit()).foregroundStyle(skin.muted)
                    .fixedSize()
            }
        }
        .padding(.horizontal,10).padding(.vertical,9)
        .background(active ? skin.accent.opacity(skin.dark ? 0.11 : 0.06) : Color.clear,
                    in:RoundedRectangle(cornerRadius:min(skin.radius,12),style:.continuous))
        .contentShape(Rectangle())
        .accessibilityElement(children:.combine)
    }
}

struct TripsLibrary: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Binding var page: Page
    let query: String
    @State private var removing: Trip?

    var body: some View {
        let search = MusicSearch(query)
        let trips = r.db.trips.filter { search.matches($0.name) }
        List {
            NavigationLink { TripsView() } label: {
                Label("Preparar un viaje",systemImage:"arrow.down.circle")
                    .foregroundStyle(skin.accent).frame(minHeight:44)
            }.listRowBackground(Color.clear)
            if trips.isEmpty {
                Text(query.isEmpty ? "Guarda horas de música con el DJ para escucharlas sin cobertura." : "No se ha encontrado ese viaje.")
                    .foregroundStyle(skin.muted).listRowBackground(Color.clear)
            }
            ForEach(trips) { trip in
                Button {
                    r.play(r.tracks(trip.ids),trip:trip)
                    page = .playing
                } label: {
                    HStack(spacing:12) {
                        if let first = r.tracks(Array(trip.ids.prefix(1))).first { Thumb(t:first) }
                        VStack(alignment:.leading,spacing:4) {
                            Marquee(label:trip.name).font(skin.heading(18))
                            Text("\(trip.duration.clock) · \(themeCount(trip.ids.count)) · \(cueCount(trip.cues.count))")
                                .font(.footnote).foregroundStyle(skin.muted)
                        }
                        Image(systemName:"play.fill").foregroundStyle(skin.accent)
                    }.contentShape(Rectangle())
                }
                .buttonStyle(.plain).listRowBackground(Color.clear)
                .swipeActions {
                    Button("Eliminar",role:.destructive) { removing = trip }.disabled(r.travel != nil)
                }
                .contextMenu {
                    Button(role:.destructive) { removing = trip } label: { Label("Eliminar viaje",systemImage:"trash") }
                        .disabled(r.travel != nil)
                }
            }
        }
        .listStyle(.plain).scrollContentBackground(.hidden)
        .alert(item:$removing) { trip in
            Alert(title:Text("¿Eliminar «\(trip.name)»?"),message:Text("Se borrará la descarga sin conexión de este viaje."),
                  primaryButton:.destructive(Text("Eliminar")) { r.removeTrip(trip) },secondaryButton:.cancel(Text("Cancelar")))
        }
    }
}

private func cueCount(_ count: Int) -> String {
    if count == 0 { return "Sin DJ" }
    return count == 1 ? "1 intervención" : "\(count) intervenciones"
}

private struct TravelPlan: Identifiable {
    let id = UUID()
    let tracks: [Track]
    let duration: Double
    let cues: Set<Int>
}

struct IntervalSelector: View {
    @Binding var value: Int
    var body: some View {
        Picker("Intervenciones",selection:$value) {
            Text("Según los cambios de estilo").tag(0)
            Text("Al azar").tag(-1)
            Text("En cada tema").tag(1)
            ForEach(2...30,id:\.self) { n in Text("Cada \(n) temas").tag(n) }
        }
    }
}

struct TripsView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dismiss) private var dismiss
    @State private var source = ""
    @State private var name = ""
    @State private var hours = 1
    @State private var dj = true
    @State private var interval = 0
    @State private var plan: TravelPlan?
    @State private var loaded = false

    var body: some View {
        Form {
            Section {
                TextField("Nombre del viaje",text:$name)
                Stepper(hours == 1 ? "1 hora" : "\(hours) horas",value:$hours,in:1...24)
                Picker("Música",selection:$source) {
                    Text("Toda la biblioteca").tag("")
                    Text("Favoritos").tag("fav")
                    ForEach(r.db.shelves) { s in Text(s.name).tag(s.id) }
                }
            } header: { DeskHeading("Sesión sin conexión",1) }
                .listRowBackground(skin.panel)
            Section {
                Toggle("Con DJ",isOn:$dj)
                if dj { IntervalSelector(value:$interval) }
            } header: {
                DeskHeading("Intervenciones",2)
            } footer: {
                Text("Se guardarán las canciones, las carátulas y las letras disponibles. Mantén Ondia abierta mientras se prepara el viaje.")
            }.listRowBackground(skin.panel)
            Section {
                Button("Revisar la sesión",systemImage:"music.note.list") { prepare() }
                    .disabled(r.travelProgress != nil || r.connecting)
            }.listRowBackground(skin.panel)
        }.scrollContentBackground(.hidden).ondiaScreen().navigationTitle("Nuevo viaje")
        .onAppear {
            if !loaded { interval = r.settings.interval; dj = r.settings.dj; loaded = true }
        }
        .sheet(item:$plan) { preview in
            TripPreview(plan:preview,withDJ:dj) { cues in
                let clean = name.trimmingCharacters(in:.whitespacesAndNewlines)
                r.makeTrip(songs:preview.tracks,duration:preview.duration,interventions:cues,
                           name:clean.isEmpty ? "Viaje · \(hours) h" : clean)
                plan = nil
                dismiss()
            }.ondiaSheet()
        }
    }

    private func prepare() {
        let songs: [Track]
        if source == "fav" { songs = r.db.tracks.filter { r.db.favorites.contains($0.id) } }
        else if let list = r.db.shelves.first(where:{ $0.id == source }) { songs = r.tracks(list.ids) }
        else { songs = r.db.tracks }
        do {
            let result = try r.travelPlan(hours:hours,interval:interval,dj:dj,list:songs)
            plan = TravelPlan(tracks:result.0,duration:result.1,cues:result.2)
        } catch { r.report(error) }
    }
}

private struct TripPreview: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dismiss) private var dismiss
    let plan: TravelPlan
    let withDJ: Bool
    let download: (Set<Int>) -> Void
    @State private var cues: Set<Int>

    init(plan: TravelPlan, withDJ: Bool, download: @escaping (Set<Int>) -> Void) {
        self.plan = plan
        self.withDJ = withDJ
        self.download = download
        _cues = State(initialValue:plan.cues)
    }

    var body: some View {
        NavigationStack {
            List {
                VStack(alignment:.leading,spacing:8) {
                    Text(plan.duration.clock).font(skin.heading(32)).monospacedDigit()
                    Text("\(themeCount(plan.tracks.count)) · \(cueCount(cues.count))")
                    if withDJ {
                        Text("Toca una canción para añadir o quitar la presentación del DJ. El uso de voces y guiones en la nube puede generar cargos.")
                            .font(.footnote).foregroundStyle(skin.muted)
                        if cues != plan.cues {
                            Button("Recuperar la propuesta inicial") { cues = plan.cues }
                                .buttonStyle(.borderless).frame(minHeight:44)
                        }
                    }
                }.listRowBackground(Color.clear)
                ForEach(plan.tracks.indices,id:\.self) { i in
                    let song = plan.tracks[i]
                    if withDJ {
                        Button {
                            if !cues.insert(i).inserted { cues.remove(i) }
                        } label: { entry(song,i) }
                            .buttonStyle(.plain)
                            .accessibilityLabel("\(song.title), de \(song.artist)")
                            .accessibilityValue(cues.contains(i) ? "Con presentación" : "Sin presentación")
                            .listRowBackground(Color.clear)
                    } else { entry(song,i).listRowBackground(Color.clear) }
                }
            }.listStyle(.plain).scrollContentBackground(.hidden)
                .navigationTitle("Revisar la sesión").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.cancellationAction) { Button("Volver") { dismiss() } }
                    ToolbarItem(placement:.confirmationAction) {
                        Button("Descargar") { download(cues) }.disabled(r.travelProgress != nil || r.connecting)
                    }
                }
        }
    }

    private func entry(_ song: Track, _ index: Int) -> some View {
        HStack(spacing:12) {
            Text("\(index+1)").monospacedDigit().foregroundStyle(skin.muted)
            VStack(alignment:.leading) {
                Marquee(label:song.title).font(.headline)
                Marquee(label:song.artist).font(.footnote).foregroundStyle(skin.muted)
            }
            if withDJ {
                Image(systemName:cues.contains(index) ? "mic.fill" : "mic.slash")
                    .foregroundStyle(cues.contains(index) ? skin.accent : skin.muted)
            }
        }.frame(minHeight:44).contentShape(Rectangle())
    }
}
