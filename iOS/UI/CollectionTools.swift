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

// Al escribir en el buscador o mover el dedo por el dial no se debe
// ordenar de nuevo el historial completo.
private struct StationFeed: ViewModifier {
    private struct Input: Equatable {
        let stations: [WebStation]?
        let current: WebStation?
    }
    @EnvironmentObject private var r: Radio
    @Binding var dial: StationTuning

    func body(content: Content) -> some View {
        let input = Input(stations:r.db.stations,current:r.station)
        return content.onChange(of:input,initial:true) { _,value in
            dial = StationTuning(stations:value.stations ?? [],current:value.current)
        }
    }
}

private enum StationSection: String, CaseIterable {
    case explore = "Explorar", saved = "Favoritas", direct = "Añadir URL"
}

struct StationDirectory: View {
    var showPlayer: (() -> Void)? = nil
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @State private var dial = StationTuning(stations:[],current:nil)
    @State private var section = StationSection.explore
    @State private var query = ""
    @State private var filter = ""
    @State private var submitted: String?
    @State private var response = [WebStation]()
    @State private var failure = false
    @State private var search: Task<Void,Never>?
    @FocusState private var typing: Bool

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
            case .explore: directory(dial)
            case .saved: favorites(dial)
            case .direct: DirectStation()
            }
        }
        .listStyle(.plain).scrollContentBackground(.hidden).scrollDismissesKeyboard(.immediately)
        .ondiaScreen().navigationTitle("Radio FM").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let showPlayer, let station = r.station {
                ToolbarItem(placement:.topBarLeading) {
                    Button(action:showPlayer) {
                        Image(systemName:"dot.radiowaves.left.and.right").frame(width:44,height:44)
                    }.accessibilityLabel("Abrir reproductor").accessibilityValue(station.displayName)
                }
            }
            ToolbarItem(placement:.principal) {
                Text("Radio FM").font(skin.heading(skin.name == "8 bits" ? 16 : 21))
                    .foregroundStyle(skin.ink).lineLimit(1).minimumScaleFactor(0.75)
                    .accessibilityAddTraits(.isHeader)
            }
            ToolbarItem(placement:.topBarTrailing) {
                AirPlay().frame(width:44,height:44).accessibilityLabel("Salida de audio")
            }
        }
        .modifier(StationFeed(dial:$dial))
        .onChange(of:query) { _,_ in reset() }
        .onChange(of:section) { _,_ in
            typing = false
            if search != nil { reset() }
        }
        .onDisappear { if search != nil { reset() } }
    }

    @ViewBuilder private func directory(_ dial: StationTuning) -> some View {
        let stations = dial.history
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
                ForEach(response) { value in StationLine(value:value,dial:dial,showPlayer:showPlayer) }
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
                    StationLine(value:value,dial:dial,showPlayer:showPlayer)
                        .swipeActions {
                            Button("Quitar",role:.destructive) { remove(value) }
                        }
                        .accessibilityAction(named:"Quitar de recientes") { remove(value) }
                }
            } else if stations.isEmpty && !typing && text.isEmpty {
                VStack(spacing:18) {
                    Image(systemName:"antenna.radiowaves.left.and.right")
                        .font(.largeTitle).foregroundStyle(skin.accent).accessibilityHidden(true)
                    Text("Escucha una emisora o guárdala en favoritas para añadirla al dial.")
                        .font(.subheadline).foregroundStyle(skin.muted).multilineTextAlignment(.center)
                }.frame(maxWidth:.infinity).padding(.vertical,24)
                    .listRowBackground(Color.clear).listRowSeparator(.hidden)
            } else if !stations.isEmpty && text.isEmpty {
                heading("Favoritas").listRowBackground(Color.clear).listRowSeparator(.hidden)
                ForEach(stations.prefix(5)) { value in StationLine(value:value,dial:dial,showPlayer:showPlayer) }
            }
        }
    }

    @ViewBuilder private func favorites(_ dial: StationTuning) -> some View {
        let saved = dial.history.filter(\.favorite)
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
            ForEach(found) { value in StationLine(value:value,dial:dial,showPlayer:showPlayer) }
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
    let dial: StationTuning
    let showPlayer: (() -> Void)?

    private var active: Bool { r.station?.id == value.id }
    private var running: Bool { active && (r.playing || r.loading) }
    private var ink: Color { active ? skin.paper : skin.ink }
    private var detail: String {
        if active { return r.loading ? "Conectando…" : r.playing ? "En directo" : "En pausa" }
        return value.url?.host ?? ""
    }

    var body: some View {
        let index = dial.index(of:value)
        let loved = index.map { dial.channels[$0].favorite } ?? false
        let layout = type.isAccessibilitySize ? AnyLayout(VStackLayout(alignment:.leading,spacing:4))
            : AnyLayout(HStackLayout(spacing:4))
        layout {
            Button {
                if active { r.toggle() } else { r.tune(value) }
            } label: {
                HStack(spacing:12) {
                    if let index, !type.isAccessibilitySize {
                        Text(StationTuning.label(index))
                            .font(skin.heading(skin.name == "8 bits" ? 14 : 26))
                            .monospacedDigit().lineLimit(1).minimumScaleFactor(0.55)
                            .frame(width:44).foregroundStyle(active ? skin.paper : skin.accent)
                    }
                    VStack(alignment:.leading,spacing:3) {
                        Text(value.displayName)
                            .font(type.isAccessibilitySize ? .headline : skin.heading(skin.hardEdges ? 15 : 18))
                        if value.displayName != detail {
                            Text(detail).font(.footnote).foregroundStyle(ink.opacity(0.78))
                        }
                    }
                    .lineLimit(type.isAccessibilitySize ? nil : 2)
                    .multilineTextAlignment(.leading).fixedSize(horizontal:false,vertical:true)
                    Spacer(minLength:0)
                    Image(systemName:running ? "pause.fill" : "play.fill")
                        .font(.body.weight(.semibold))
                }.foregroundStyle(ink).frame(maxWidth:.infinity,minHeight:44,alignment:.leading)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel((running ? "Pausar " : "Escuchar ") + value.displayName)
            .accessibilityValue(detail)
            Button { r.favoriteStation(value) } label: {
                HStack(spacing:8) {
                    Image(systemName:loved ? "heart.fill" : "heart")
                        .foregroundStyle(active ? skin.paper : loved ? skin.accent : skin.muted)
                        .frame(minWidth:44,minHeight:44)
                    if type.isAccessibilitySize {
                        Text(loved ? "Quitar de favoritas" : "Añadir a favoritas").font(.footnote).foregroundStyle(ink)
                    }
                }.contentShape(Rectangle())
            }.accessibilityLabel((loved ? "Quitar de favoritas " : "Añadir a favoritas ") + value.displayName)
            if active, let showPlayer {
                Button(action:showPlayer) {
                    HStack {
                        if type.isAccessibilitySize { Text("Abrir reproductor").font(.footnote) }
                        Image(systemName:"chevron.right").frame(width:44,height:44)
                    }.foregroundStyle(ink).contentShape(Rectangle())
                }.accessibilityLabel("Abrir reproductor")
            }
        }
        .buttonStyle(.plain)
        .padding(.leading,12).padding(.trailing,4).padding(.vertical,9)
        .background(active ? skin.ink : skin.panel,in:RoundedRectangle(cornerRadius:min(15,skin.radius)))
        .listRowInsets(EdgeInsets(top:3,leading:16,bottom:3,trailing:16))
        .listRowBackground(Color.clear).listRowSeparator(.hidden)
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

struct LiveStationPlayer: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @State private var choosing = false
    @State private var dial = StationTuning(stations:[],current:nil)
    let station: WebStation
    var changeStation: (() -> Void)? = nil

    var body: some View {
        NavigationStack {
            GeometryReader { area in
                let split = !type.isAccessibilitySize && area.size.width >= 620 &&
                    (area.size.width > area.size.height || area.size.width >= 900)
                let compact = area.size.height < (split ? 370 : 575)
                let edge: CGFloat = area.size.width < 355 || compact ? 14 : 22
                let width = min(max(0,area.size.width - edge*2),split ? 1040 : 510)
                let column = split ? (width-28)/2 : width
                let layout = split ? AnyLayout(HStackLayout(spacing:28)) : AnyLayout(VStackLayout(spacing:compact ? 14 : 28))
                ScrollView {
                    layout {
                        display(dial,compact:compact).frame(width:column)
                        controls(dial,width:column,compact:compact).frame(width:column)
                    }
                    .frame(width:width).padding(.vertical,compact ? 10 : 24)
                    .frame(maxWidth:.infinity,minHeight:area.size.height)
                }.scrollBounceBehavior(.basedOnSize)
            }
            .ondiaScreen().navigationTitle("Radio FM").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement:.topBarLeading) {
                    Button { choosing = true } label: { Image(systemName:"paintpalette") }
                        .accessibilityLabel("Personalizar la radio").accessibilityValue(skin.name)
                }
                ToolbarItem(placement:.topBarTrailing) {
                    Button("Salir de la radio",systemImage:"stop.fill") { r.stopStation() }
                }
            }
        }
        .modifier(StationFeed(dial:$dial))
        .sheet(isPresented:$choosing) { AppearanceSheet() }
    }

    private func display(_ dial: StationTuning, compact: Bool) -> some View {
        let letterpress = skin.name == "8 bits"
        let shape = RoundedRectangle(cornerRadius:min(28,skin.radius),style:.continuous)
        let size: CGFloat = compact ? 72 : 116
        let title: CGFloat = letterpress ? (compact ? 17 : 22) : (compact ? 32 : 46)
        return VStack(alignment:.leading,spacing:compact ? 9 : 18) {
            HStack(spacing:10) {
                if r.loading {
                    ProgressView().controlSize(.small).accessibilityHidden(true)
                } else if r.playing {
                    Circle().fill(skin.accent).frame(width:9,height:9)
                } else {
                    Image(systemName:"pause.fill").foregroundStyle(skin.accent)
                }
                Text(r.loading ? "Conectando…" : r.playing ? "En directo" : "En pausa")
                    .font(.subheadline.weight(.semibold))
            }.foregroundStyle(skin.ink).accessibilityElement(children:.combine)
            if let index = dial.selected {
                HStack(spacing:16) {
                    VStack(alignment:.leading,spacing:0) {
                        Text("CANAL").font(.caption.monospaced().weight(.medium)).tracking(1.3).foregroundStyle(skin.muted)
                        Text(StationTuning.label(index))
                            .font(.custom(skin.displayFace,fixedSize:letterpress ? size*0.55 : size))
                            .tracking(letterpress ? 0 : -size * 0.045)
                            .foregroundStyle(skin.accent)
                            .lineLimit(1).minimumScaleFactor(0.35)
                    }
                    .layoutPriority(1).accessibilityElement(children:.ignore).accessibilityLabel("Canal \(index+1)")
                    if !type.isAccessibilitySize {
                        StationGrille().frame(maxWidth:.infinity).frame(height:size)
                    }
                }
            }
            VStack(alignment:.leading,spacing:4) {
                Text(station.displayName)
                    .font(type.isAccessibilitySize ? .title.bold() : .custom(skin.displayFace,size:title,relativeTo:.title))
                    .tracking(skin.name == "Ondia" ? -1.2 : 0)
                    .foregroundStyle(skin.ink).lineLimit(type.isAccessibilitySize ? nil : 3)
                    .minimumScaleFactor(0.66).fixedSize(horizontal:false,vertical:true)
                    .accessibilityAddTraits(.isHeader)
                if let host = station.url?.host, host != station.displayName {
                    Text(host).font(.footnote.monospaced()).lineLimit(type.isAccessibilitySize ? nil : 1)
                        .truncationMode(.middle).foregroundStyle(skin.muted)
                }
            }
        }
        .frame(maxWidth:.infinity,alignment:.leading)
        .padding(compact ? 14 : 22)
        .background(skin.panel,in:shape)
        .overlay {
            if skin.hardEdges || skin.name == "iPod Classic" || skin.name == "Linde" {
                shape.strokeBorder(skin.ink.opacity(0.38),lineWidth:letterpress ? 3 : 1)
            }
        }
    }

    private func controls(_ dial: StationTuning, width: CGFloat, compact: Bool) -> some View {
        VStack(spacing:compact ? 10 : 20) {
            if dial.channels.count > 1 {
                ChannelScale(dial:dial) { other in
                    if r.station?.id == station.id && station.id != other.id { r.tune(other) }
                }
            } else {
                Text("Tus emisoras favoritas y recientes aparecerán en el dial.")
                    .font(.subheadline).multilineTextAlignment(.center).foregroundStyle(skin.muted)
            }
            transport(dial,width:width)
            Group {
                if let changeStation {
                    Button(action:changeStation) { browseLabel }
                } else {
                    NavigationLink { StationDirectory() } label: { browseLabel }
                }
            }.buttonStyle(.plain)
        }
    }

    private var browseLabel: some View {
        Label("Cambiar de emisora",systemImage:"list.bullet")
            .font(.body.weight(.medium)).foregroundStyle(skin.ink)
            .frame(maxWidth:.infinity,minHeight:44).contentShape(Rectangle())
    }

    private func transport(_ dial: StationTuning, width: CGFloat) -> some View {
        let key = max(44,min(54,(width-110)/4))
        let loved = dial.selected.map { dial.channels[$0].favorite } ?? false
        let running = r.playing || r.loading
        let bank = dial.channels.count > 1
        let split = bank && width < 255
        return VStack(spacing:7) {
            HStack(spacing:7) {
                if !split { favorite(loved).frame(width:key) }
                if bank { step(dial.neighbor(-1),forward:false).frame(width:key) }
                Button { r.toggle() } label: {
                    Image(systemName:running ? "pause.fill" : "play.fill")
                        .font(.system(size:24,weight:.bold))
                        .contentTransition(.symbolEffect(.replace))
                }
                .buttonStyle(DeckKeyStyle(primary:true,height:56))
                .accessibilityLabel(r.loading ? "Cancelar conexión" : r.playing ? "Pausar" : "Escuchar en directo")
                if bank { step(dial.neighbor(1),forward:true).frame(width:key) }
                if !split { output.frame(width:key) }
            }
            if split {
                HStack(spacing:7) {
                    favorite(loved)
                    output
                }
            }
        }.font(.system(size:18,weight:.semibold))
    }

    private func step(_ other: WebStation?, forward: Bool) -> some View {
        Button {
            if let other { r.tune(other) }
        } label: {
            Image(systemName:forward ? "forward.end.fill" : "backward.end.fill")
        }
        .buttonStyle(DeckKeyStyle(primary:false,height:56))
        .disabled(other == nil)
        .accessibilityLabel(forward ? "Emisora siguiente" : "Emisora anterior")
        .accessibilityValue(other?.displayName ?? "")
    }

    private func favorite(_ loved: Bool) -> some View {
        Button { r.favoriteStation(station) } label: {
            Image(systemName:loved ? "heart.fill" : "heart")
                .foregroundStyle(loved ? skin.accent : skin.ink)
        }
        .buttonStyle(DeckKeyStyle(primary:false,height:56))
        .accessibilityLabel(loved ? "Quitar de favoritas" : "Añadir a favoritas")
    }

    private var output: some View {
        AirPlay().modifier(DeckKeyFace(primary:false,height:56,pressed:false))
            .accessibilityLabel("Salida de audio")
    }
}

/// El nombre cambia durante el gesto. Solo se abre la señal al soltar.
private struct ChannelScale: View {
    @Environment(\.skin) private var skin
    @Environment(\.scenePhase) private var phase
    @GestureState private var draft: Int? = nil
    let dial: StationTuning
    let choose: (WebStation) -> Void

    var body: some View {
        if let selected = dial.selected {
            let cursor = draft.flatMap { dial.channels.indices.contains($0) ? $0 : nil } ?? selected
            VStack(spacing:8) {
                HStack(spacing:8) {
                    Text(draft == nil ? "Mi dial" : dial.channels[cursor].displayName)
                        .font(.subheadline.weight(.semibold)).foregroundStyle(skin.ink).lineLimit(1)
                    Spacer(minLength:0)
                    Text("\(cursor + 1) / \(dial.channels.count)")
                        .font(.footnote.monospacedDigit()).foregroundStyle(skin.muted)
                }
                GeometryReader { area in
                    let width = area.size.width
                    let range = dial.visible(width:width)
                    HStack(spacing:0) {
                        ForEach(range,id:\.self) { i in
                            mark(index:i,selected:cursor == i)
                        }
                    }
                    .frame(width:width,height:area.size.height).contentShape(Rectangle())
                    .environment(\.layoutDirection,.leftToRight)
                    .simultaneousGesture(DragGesture(minimumDistance:0,coordinateSpace:.local)
                        .updating($draft) { value, state, _ in
                            state = dial.target(at:value.location.x,width:width,translation:value.translation)
                        }
                        .onEnded { value in
                            guard phase == .active, let target = dial.target(at:value.location.x,width:width,
                                                                           translation:value.translation),
                                  target != selected else { return }
                            choose(dial.channels[target])
                        })
                }.frame(height:70)
            }
            .accessibilityElement(children:.ignore).accessibilityLabel("Sintonizar emisora")
            .accessibilityValue("\(dial.channels[selected].displayName), canal \(selected+1) de \(dial.channels.count)")
            .accessibilityAdjustableAction { direction in
                guard phase == .active else { return }
                switch direction {
                case .increment: if let other = dial.neighbor(1) { choose(other) }
                case .decrement: if let other = dial.neighbor(-1) { choose(other) }
                @unknown default: break
                }
            }
            .sensoryFeedback(.selection,trigger:cursor)
        }
    }

    private func mark(index: Int, selected: Bool) -> some View {
        let color = selected ? skin.accent : skin.muted
        return VStack(spacing:4) {
            Canvas { context,size in
                let step = size.width / 9
                for j in -4...4 {
                    let major = j == 0
                    let h: CGFloat = major ? (selected ? 38 : 28) : abs(j) == 2 ? 14 : 9
                    let thickness: CGFloat = major ? (selected ? 4 : 2) : 1
                    let x = size.width / 2 + CGFloat(j) * step - thickness / 2
                    let rect = CGRect(x:x,y:size.height-h,width:thickness,height:h)
                    let tick = Path(roundedRect:rect,cornerRadius:skin.hardEdges ? 0 : thickness/2)
                    context.fill(tick,with:.color(major ? color : skin.muted.opacity(0.52)))
                }
                if selected {
                    let tip = CGRect(x:size.width/2-3.5,y:0,width:7,height:7)
                    context.fill(skin.hardEdges ? Path(tip) : Path(ellipseIn:tip),with:.color(color))
                }
            }.frame(height:42)
            Text(StationTuning.label(index))
                .font(.system(size:16,weight:selected ? .bold : .medium,design:.monospaced))
                .lineLimit(1).minimumScaleFactor(0.55).foregroundStyle(color)
        }.frame(maxWidth:.infinity)
    }
}

/// Troquel fijo del altavoz. Solo depende del diseño, nunca simula niveles
/// de señal, volumen o frecuencia de una radio por internet.
private struct StationGrille: View {
    @Environment(\.skin) private var skin

    var body: some View {
        Canvas { context,size in
            guard size.width > 0, size.height > 0 else { return }
            let step = max(4,size.height / 15)
            let rows = Int(size.height/step), columns = Int(size.width/step)
            guard rows > 0, columns > 0 else { return }
            let midX = (CGFloat(columns)-1)/2, midY = (CGFloat(rows)-1)/2
            let edition = PlayerLayout.Edition(rawValue:skin.name) ?? .cover
            var holes = Path()
            var accent = Path()
            for row in 0..<rows {
                for col in 0..<columns {
                    let x = CGFloat(col)-midX, y = CGFloat(row)-midY
                    let dx = x / max(1,midX), dy = y / max(1,midY)
                    let radius = hypot(x,y) / max(1,midY)
                    var mark = false
                    var width = step * 0.47, height = width
                    switch edition {
                    case .cover:
                        // Las perforaciones se abren hacia el centro.
                        width *= 1.25 - min(1,radius) * 0.60
                        height = width
                        mark = abs(radius - 0.70) < 0.07
                    case .platter:
                        guard radius < 1.04 else { continue }
                        mark = radius < 0.36
                        if Int(radius*7) % 2 == 0 { height *= 0.65; width = height }
                    case .poster:
                        width = step * 0.4
                        height = step * 0.82
                        mark = abs(dx) < 0.16
                    case .prism:
                        guard abs(dx) + abs(dy) < 1.36 else { continue }
                        mark = abs(dx) + abs(dy) < 0.66
                    case .tape:
                        let spool = hypot(abs(dx)-0.50,dy*0.68)
                        if spool < 0.15 { continue }
                        mark = spool < 0.34
                    case .signal:
                        mark = (col + row/2) % 9 < 3
                        width = step * 0.73
                    case .postcard:
                        mark = dy > 0.33 * sin(dx*4)
                        if !mark { width *= 0.62; height = width }
                    case .arcade:
                        width = step * 0.80
                        height = width
                        mark = (col/3 + row/3).isMultiple(of:2)
                    case .chapter:
                        guard abs(dx) < 1 - pow(max(0,-dy),2) else { continue }
                        mark = abs(dx) + abs(dy) < 0.50
                        height *= 1.40
                    case .rack:
                        height = step*0.29
                        width = step*0.86
                        mark = row.isMultiple(of:4)
                    case .wheel:
                        guard radius < 1.02, radius > 0.32 else { continue }
                        mark = radius > 0.86
                    }
                    let box = CGRect(x:size.width/2+x*step-width/2,y:size.height/2+y*step-height/2,
                                     width:width,height:height)
                    let hole = skin.hardEdges ? Path(box) : Path(ellipseIn:box)
                    if mark { accent.addPath(hole) } else { holes.addPath(hole) }
                }
            }
            context.fill(holes,with:.color(skin.ink.opacity(0.58)))
            context.fill(accent,with:.color(skin.accent))
        }
        .accessibilityHidden(true).allowsHitTesting(false)
    }
}
