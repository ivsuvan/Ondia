// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import Foundation

struct TagEditor: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.dismiss) private var dismiss
    let song: Track
    @State private var names = ""
    var invalid: Bool {
        let tags = CustomTags.parse(names)
        return tags.count > 16 || tags.contains { $0.count > 40 }
    }
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Viajes, guitarra, para correr",text:$names,axis:.vertical)
                        .textInputAutocapitalization(.never).lineLimit(2...5)
                    if invalid { Text("Hasta 16 etiquetas de 40 caracteres.").foregroundStyle(.secondary) }
                } header: { Text(song.title) }
                footer: { Text("Separa las etiquetas con comas. Puedes buscarlas en la biblioteca.") }
                let existing = Set((r.db.tags ?? [:]).values.flatMap { $0 })
                if !existing.isEmpty {
                    Section("Mis etiquetas") {
                        ForEach(existing.sorted(),id:\.self) { tag in
                            let tags = CustomTags.parse(names)
                            let active = tags.contains(tag)
                            Button {
                                names = (active ? tags.filter { $0 != tag } : tags + [tag]).joined(separator:", ")
                            } label: {
                                Label(tag,systemImage:active ? "checkmark.circle.fill" : "plus.circle")
                            }
                        }
                    }
                }
            }.deskSurface().navigationTitle("Etiquetas").navigationBarTitleDisplayMode(.inline)
                .onAppear { names = r.db.tags?[song.id]?.joined(separator:", ") ?? "" }
                .toolbar {
                    ToolbarItem(placement:.cancellationAction) { Button("Cancelar") { dismiss() } }
                    ToolbarItem(placement:.confirmationAction) {
                        Button("Guardar") { r.setTags(names,on:song); dismiss() }.disabled(invalid)
                    }
                }
        }.ondiaSheet()
    }
}

struct AskPlaylist: View {
    @EnvironmentObject private var r: Radio
    @State private var request = ""
    @State private var count = 15
    @State private var result: Shelf?
    @State private var running: Task<Void,Never>?
    @State private var failure: String?
    @State private var saved = false

    var body: some View {
        Form {
            Section {
                TextField("Rock con guitarras para conducir al atardecer",text:$request,axis:.vertical)
                    .lineLimit(3...7)
                Stepper("\(count) canciones",value:$count,in:1...60)
                if running != nil {
                    HStack { ProgressView(); Spacer(); Button("Cancelar") { cancel() } }
                } else {
                    Button("Pedir una lista al DJ",systemImage:"music.note.list") { ask() }
                        .disabled(request.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty ||
                                  r.db.tracks.isEmpty || r.activeHost.writer == "local")
                }
            } header: { Text("¿Qué te apetece escuchar?") }
              footer: {
                if r.activeHost.writer == "local" { Text("Configura y guarda el guionista en Mi DJ → Guion. Activa el permiso para usar IA.") }
                else if r.db.tracks.isEmpty { Text("Añade primero música en la biblioteca.") }
                else { Text("Se enviarán al guionista la petición, la hora, la personalidad y los títulos, artistas, géneros y etiquetas de la biblioteca. Los catálogos grandes pueden requerir varias consultas de pago.") }
            }
            if let failure { Text(failure).foregroundStyle(.secondary) }
            if let result {
                let songs = r.tracks(result.ids)
                Section(result.name) {
                    Button("Escuchar en orden",systemImage:"play.fill") { r.play(songs,shuffle:false) }
                    Button(saved ? "Guardada en Listas" : "Guardar en Listas",systemImage:saved ? "checkmark" : "plus") {
                        r.db.shelves.append(result)
                        r.persist()
                        saved = true
                    }.disabled(saved)
                    ForEach(songs) { t in
                        HStack { Thumb(t:t); VStack(alignment:.leading) { Text(t.title); Text(t.artist).font(.caption).foregroundStyle(.secondary) } }
                    }
                }
            }
        }.deskSurface().navigationTitle("Lista del DJ").onDisappear { cancel() }
    }

    private func cancel() { running?.cancel(); running = nil }
    private func ask() {
        cancel()
        failure = nil
        result = nil
        saved = false
        running = Task {
            defer { if !Task.isCancelled { running = nil } }
            do {
                let answer = try await r.host.playlist(request:request,tracks:r.db.tracks,tags:r.db.tags ?? [:],
                                                       count:count,settings:r.activeHost,keys:r.keys)
                guard !Task.isCancelled else { return }
                result = answer
            } catch { if !Task.isCancelled { failure = error.localizedDescription } }
        }
    }
}

private enum StationSection: String, CaseIterable {
    case explore = "Explorar", saved = "Favoritas", direct = "Añadir URL"
}

struct StationDirectory: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @State private var section = StationSection.explore
    @State private var query = ""
    @State private var filter = ""
    @State private var submitted: String?
    @State private var response = [WebStation]()
    @State private var failure = false
    @State private var search: Task<Void,Never>?
    @FocusState private var typing: Bool

    private var stations: [WebStation] {
        var seen = Set<String>()
        return (r.db.stations ?? []).filter { $0.url != nil && seen.insert($0.id).inserted }
    }
    private var text: String { query.trimmingCharacters(in:.whitespacesAndNewlines) }
    private var choices: some View {
        Picker("Radio FM",selection:$section) {
            ForEach(StationSection.allCases,id:\.self) { Text($0.rawValue).tag($0) }
        }
    }

    var body: some View {
        List {
            Group {
                if type >= .xxLarge { choices.pickerStyle(.menu) }
                else { choices.pickerStyle(.segmented) }
            }
            .frame(maxWidth:.infinity,minHeight:44,alignment:.leading)
            .listRowBackground(Color.clear).listRowSeparator(.hidden)

            switch section {
            case .explore: directory
            case .saved: favorites
            case .direct: DirectStation()
            }
        }
        .listStyle(.plain).scrollContentBackground(.hidden).scrollDismissesKeyboard(.immediately)
        .ondiaScreen().navigationTitle("Radio FM").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement:.principal) {
                Text("Radio FM").font(skin.heading(skin.name == "8 bits" ? 16 : 21))
                    .foregroundStyle(skin.ink).lineLimit(1).minimumScaleFactor(0.75)
                    .accessibilityAddTraits(.isHeader)
            }
            ToolbarItem(placement:.topBarTrailing) {
                AirPlay().frame(width:44,height:44).accessibilityLabel("Salida de audio")
            }
        }
        .onChange(of:query) { _,_ in reset() }
        .onChange(of:section) { _,_ in
            typing = false
            if search != nil { reset() }
        }
        .onDisappear { if search != nil { reset() } }
    }

    @ViewBuilder private var directory: some View {
        VStack(alignment:.leading,spacing:9) {
            stationField("Buscar emisora",value:$query,online:true)
            Text("Al buscar, se envía el nombre a Radio Browser. Para escuchar una emisora necesitas internet.")
                .font(.footnote).foregroundStyle(skin.muted).fixedSize(horizontal:false,vertical:true)
        }.listRowBackground(Color.clear).listRowSeparator(.hidden)

        if let term = submitted {
            HStack(spacing:8) {
                heading(term.isEmpty ? "Populares" : "Resultados")
                Spacer(minLength:0)
                Button(search == nil ? "Cerrar" : "Cancelar") {
                    query = ""
                    reset()
                }.frame(minHeight:44).buttonStyle(.borderless)
            }.listRowBackground(Color.clear).listRowSeparator(.hidden)
            if search != nil {
                ProgressView("Buscando emisoras…").listRowBackground(Color.clear)
            } else if failure {
                ContentUnavailableView {
                    Label("Directorio no disponible",systemImage:"wifi.exclamationmark")
                } description: {
                    Text("Comprueba la conexión o usa el enlace directo de la emisora.")
                } actions: {
                    Button("Reintentar") { find(term) }.frame(minHeight:44)
                }.listRowBackground(Color.clear)
            } else if response.isEmpty {
                ContentUnavailableView("Sin emisiones HTTPS",systemImage:"antenna.radiowaves.left.and.right",
                                       description:Text("Prueba con otro nombre o añade el enlace directo."))
                    .listRowBackground(Color.clear)
            } else {
                ForEach(response) { value in StationLine(value:value) }
            }
        } else {
            if text.isEmpty {
                Button {
                    find("")
                } label: {
                    HStack {
                        Label("Explorar emisoras populares",systemImage:"chart.bar.fill")
                        Spacer(minLength:4)
                        Image(systemName:"chevron.right").font(.caption.weight(.bold))
                    }.frame(minHeight:44).contentShape(Rectangle()).foregroundStyle(skin.accent)
                }.buttonStyle(.plain).listRowBackground(Color.clear)
            }
            let recent = stations.filter { !$0.favorite }
            if !recent.isEmpty {
                heading("Recientes").listRowBackground(Color.clear).listRowSeparator(.hidden)
                ForEach(recent) { value in
                    StationLine(value:value)
                        .swipeActions {
                            Button("Quitar",role:.destructive) { remove(value) }
                        }
                        .accessibilityAction(named:"Quitar de recientes") { remove(value) }
                }
            } else if stations.isEmpty && !typing && text.isEmpty {
                VStack(spacing:18) {
                    RadioDial(tuned:false).frame(maxWidth:350)
                    Text("Tus últimas emisoras aparecerán aquí.")
                        .font(.subheadline).foregroundStyle(skin.muted).multilineTextAlignment(.center)
                }.frame(maxWidth:.infinity).padding(.vertical,24)
                    .listRowBackground(Color.clear).listRowSeparator(.hidden)
            } else if !stations.isEmpty && text.isEmpty {
                heading("Favoritas").listRowBackground(Color.clear).listRowSeparator(.hidden)
                ForEach(stations.prefix(5)) { value in StationLine(value:value) }
            }
        }
    }

    @ViewBuilder private var favorites: some View {
        let saved = stations.filter(\.favorite)
        if saved.isEmpty {
            ContentUnavailableView {
                Label("Sin favoritas",systemImage:"heart")
            } description: {
                Text("Toca el corazón de una emisora para guardarla aquí.")
            } actions: {
                Button("Explorar emisoras") { section = .explore }.frame(minHeight:44)
            }.listRowBackground(Color.clear)
        } else {
            stationField("Filtrar favoritas",value:$filter,online:false)
                .listRowBackground(Color.clear).listRowSeparator(.hidden)
            let selection = MusicSearch(filter)
            let found = saved.filter { selection.matches($0.name + " " + ($0.url?.host ?? "")) }
            if found.isEmpty {
                ContentUnavailableView.search(text:filter).listRowBackground(Color.clear)
            }
            ForEach(found) { value in StationLine(value:value) }
        }
    }

    private func stationField(_ title: String, value: Binding<String>, online: Bool) -> some View {
        HStack(spacing:4) {
            HStack(spacing:7) {
                if !type.isAccessibilitySize {
                    Image(systemName:"magnifyingglass").foregroundStyle(skin.muted).accessibilityHidden(true)
                }
                TextField(title,text:value)
                    .focused($typing).autocorrectionDisabled().textInputAutocapitalization(.never)
                    .submitLabel(online ? .search : .done)
                    .onSubmit {
                        if online && !text.isEmpty { find(text) }
                        else { typing = false }
                    }
                if !value.wrappedValue.isEmpty {
                    Button { value.wrappedValue = "" } label: {
                        Image(systemName:"xmark.circle.fill").foregroundStyle(skin.muted)
                            .frame(minWidth:44,minHeight:44)
                    }.accessibilityLabel("Borrar búsqueda")
                }
            }.padding(.leading,11).frame(minHeight:46)
                .background(skin.ink.opacity(0.065),in:RoundedRectangle(cornerRadius:min(14,skin.radius)))
            if online {
                Button { find(text) } label: {
                    Image(systemName:"arrow.right.circle.fill").font(.title)
                        .frame(minWidth:44,minHeight:44)
                }.disabled(text.isEmpty || search != nil).accessibilityLabel("Buscar en Radio Browser")
            }
        }.buttonStyle(.borderless)
    }

    private func heading(_ title: String) -> some View {
        Text(title).font(skin.heading(skin.hardEdges ? 15 : 21))
            .foregroundStyle(skin.ink).accessibilityAddTraits(.isHeader)
    }

    private func remove(_ value: WebStation) {
        r.db.stations?.removeAll { $0.id == value.id && !$0.favorite }
        r.persist()
    }

    private func reset() {
        search?.cancel()
        search = nil
        submitted = nil
        failure = false
        response = []
    }

    // El directorio ordena por votos. La consulta vacía solo sale al elegir «Explorar».
    private func find(_ name: String) {
        typing = false
        reset()
        submitted = name
        search = Task {
            defer { if !Task.isCancelled { search = nil } }
            do {
                let results = try await StationSearch.find(name)
                guard !Task.isCancelled else { return }
                response = results
            } catch {
                if !Task.isCancelled { failure = true }
            }
        }
    }
}

private struct StationLine: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    let value: WebStation

    var body: some View {
        let active = r.station?.id == value.id
        let running = active && (r.playing || r.loading)
        let loved = r.db.stations?.first(where:{ $0.id == value.id })?.favorite == true
        let name = value.name.isEmpty ? (value.url?.host ?? "Emisora") : value.name
        let detail = active ? (r.loading ? "Conectando…" : r.playing ? "En directo" : "En pausa") : (value.url?.host ?? "")
        let layout = type.isAccessibilitySize ? AnyLayout(VStackLayout(alignment:.leading,spacing:4))
            : AnyLayout(HStackLayout(spacing:4))
        layout {
            Button {
                if active { r.toggle() }
                else { r.tune(value) }
            } label: {
                HStack(spacing:12) {
                    Image(systemName:running ? "pause.fill" : "play.fill")
                        .font(.body.weight(.semibold))
                        .frame(minWidth:44,minHeight:44)
                        .foregroundStyle(active ? skin.paper : skin.accent)
                        .background(active ? skin.accent : skin.accent.opacity(0.10),
                                    in:RoundedRectangle(cornerRadius:skin.hardEdges ? 2 : 22))
                    VStack(alignment:.leading,spacing:3) {
                        Text(name).font(type.isAccessibilitySize ? .headline : skin.heading(skin.hardEdges ? 15 : 18))
                            .foregroundStyle(active ? skin.accent : skin.ink)
                        Text(detail).font(.footnote).foregroundStyle(skin.muted)
                    }.lineLimit(type.isAccessibilitySize ? nil : 2)
                        .multilineTextAlignment(.leading).fixedSize(horizontal:false,vertical:true)
                }.frame(maxWidth:.infinity,alignment:.leading).contentShape(Rectangle())
            }
            .accessibilityLabel((running ? "Pausar " : "Escuchar ") + name)
            .accessibilityValue(detail)
            Button { r.favoriteStation(value) } label: {
                HStack(spacing:12) {
                    Image(systemName:loved ? "heart.fill" : "heart")
                        .foregroundStyle(loved ? skin.accent : skin.muted)
                        .frame(minWidth:44,minHeight:44)
                    if type.isAccessibilitySize {
                        Text(loved ? "Quitar de favoritas" : "Añadir a favoritas").font(.footnote)
                    }
                }.contentShape(Rectangle())
            }.accessibilityLabel((loved ? "Quitar de favoritas " : "Añadir a favoritas ") + name)
        }.buttonStyle(.plain).padding(.vertical,4)
            .listRowBackground(Color.clear).listRowSeparatorTint(skin.ink.opacity(0.13))
    }
}

private struct DirectStation: View {
    private enum Field: Hashable { case address, name }
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @State private var name = ""
    @State private var address = ""
    @FocusState private var editing: Field?
    private var custom: WebStation {
        let url = address.trimmingCharacters(in:.whitespacesAndNewlines)
        let clean = name.trimmingCharacters(in:.whitespacesAndNewlines)
        return WebStation(name:clean.isEmpty ? (URL(string:url)?.host ?? "Radio") : clean,address:url)
    }
    var body: some View {
        let station = custom
        let saved = r.db.stations?.contains { $0.id == station.id && $0.favorite } == true
        let valid = station.url != nil && station.name.utf16.count <= 400 && station.address.utf16.count < 2048
        VStack(alignment:.leading,spacing:14) {
            Text("Enlace directo").font(skin.heading(21)).foregroundStyle(skin.ink).accessibilityAddTraits(.isHeader)
            TextField("https://",text:$address,axis:.vertical)
                .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                .accessibilityLabel("Enlace HTTPS de la emisión").lineLimit(1...4)
                .frame(minHeight:44).focused($editing,equals:.address)
            Divider()
            TextField("Nombre opcional",text:$name).frame(minHeight:44).focused($editing,equals:.name)
            Text(!address.isEmpty && !valid ? "Comprueba la dirección HTTPS y el nombre de la emisora." :
                    "Pega la dirección HTTPS del audio en directo. Evita enlaces que incluyan claves personales.")
                .font(.footnote).foregroundStyle(skin.muted)
            Button {
                editing = nil
                r.tune(station)
            } label: {
                Label("Escuchar",systemImage:"play.fill").font(.headline).frame(maxWidth:.infinity,minHeight:40)
            }.glassPrimary().foregroundStyle(skin.paper).disabled(!valid)
            Button(saved ? "Guardada en favoritas" : "Guardar en favoritas",systemImage:saved ? "heart.fill" : "heart") {
                editing = nil
                if valid && !saved { r.favoriteStation(station) }
            }.frame(maxWidth:.infinity,minHeight:44).buttonStyle(.borderless).disabled(!valid || saved)
        }.listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
}

// La aguja marca si hay una emisión sintonizada. Radio Browser no proporciona una frecuencia FM.
private struct RadioDial: View {
    @Environment(\.skin) private var skin
    let tuned: Bool
    var body: some View {
        Canvas { context,size in
            let mid = size.width / 2
            let count = max(6,Int(size.width / 18))
            for i in -count...count {
                let x = mid + mid * CGFloat(i) / CGFloat(count)
                let height = size.height * (i % 5 == 0 ? 0.62 : i % 2 == 0 ? 0.32 : 0.18)
                let mark = CGRect(x:x-0.65,y:(size.height-height)/2,width:1.3,height:height)
                context.fill(Path(mark),with:.color(skin.ink.opacity(0.55)))
            }
            let width: CGFloat = skin.hardEdges ? 5 : 3
            context.fill(Path(CGRect(x:mid-width/2,y:0,width:width,height:size.height)),
                         with:.color(tuned ? skin.accent : skin.muted))
        }
        .mask(LinearGradient(colors:[.clear,.black,.black,.black,.clear],startPoint:.leading,endPoint:.trailing))
        .frame(height:tuned ? 72 : 54).accessibilityHidden(true)
    }
}

struct LiveStationPlayer: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    let station: WebStation
    var changeStation: (() -> Void)? = nil

    var body: some View {
        NavigationStack {
            GeometryReader { area in
                ScrollView {
                    VStack(spacing:26) {
                        if area.size.height > 420 && !type.isAccessibilitySize {
                            RadioDial(tuned:r.playing)
                        }
                        VStack(spacing:12) {
                            if r.loading { ProgressView("Conectando…") }
                            else {
                                Label(r.playing ? "En directo" : "En pausa",systemImage:r.playing ? "dot.radiowaves.left.and.right" : "pause.fill")
                                    .font(.headline).foregroundStyle(skin.accent)
                            }
                            Text(station.name.isEmpty ? (station.url?.host ?? "Emisora") : station.name)
                                .font(type.isAccessibilitySize ? .title.bold() : skin.heading(skin.hardEdges ? 26 : 36))
                                .multilineTextAlignment(.center).foregroundStyle(skin.ink).accessibilityAddTraits(.isHeader)
                            if let host = station.url?.host {
                                Text(host).font(.subheadline).foregroundStyle(skin.muted)
                            }
                        }
                        transport
                        if let changeStation {
                            Button("Cambiar de emisora",systemImage:"antenna.radiowaves.left.and.right",action:changeStation)
                                .frame(minHeight:44)
                        } else {
                            NavigationLink("Cambiar de emisora") { StationDirectory() }
                        }
                    }
                    .frame(maxWidth:510).padding(.horizontal,22).padding(.vertical,20)
                    .frame(maxWidth:.infinity,minHeight:area.size.height)
                }.scrollBounceBehavior(.basedOnSize)
            }.ondiaScreen().navigationTitle("Radio FM").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.topBarTrailing) {
                        Button("Salir de la radio",systemImage:"stop.fill") { r.stopStation() }
                    }
                }
        }
    }

    private var transport: some View {
        let loved = r.db.stations?.first(where:{ $0.id == station.id })?.favorite == true
        let running = r.playing || r.loading
        let layout = type.isAccessibilitySize ? AnyLayout(VStackLayout(spacing:20)) : AnyLayout(HStackLayout(spacing:24))
        return layout {
            Button { r.favoriteStation(station) } label: {
                Image(systemName:loved ? "heart.fill" : "heart").frame(minWidth:44,minHeight:44)
            }.accessibilityLabel(loved ? "Quitar de favoritas" : "Añadir a favoritas")
            Button { r.toggle() } label: {
                Image(systemName:running ? "pause.fill" : "play.fill").frame(minWidth:64,minHeight:64)
            }.accessibilityLabel(running ? "Pausar" : "Escuchar en directo").glassPrimary().foregroundStyle(skin.paper)
            AirPlay().frame(width:44,height:44).accessibilityLabel("Salida de audio")
        }.font(.title2)
    }
}
