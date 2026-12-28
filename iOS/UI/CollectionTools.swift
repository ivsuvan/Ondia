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

struct StationDirectory: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var name = ""
    @State private var address = ""
    @State private var response = [WebStation]()
    @State private var loading = false
    @State private var message: String?
    @State private var search: Task<Void,Never>?

    private var custom: WebStation {
        let url = address.trimmingCharacters(in:.whitespacesAndNewlines)
        let clean = name.trimmingCharacters(in:.whitespacesAndNewlines)
        return WebStation(name:clean.isEmpty ? (URL(string:url)?.host ?? "Radio") : clean,address:url)
    }
    var body: some View {
        let recent = r.db.stations ?? []
        Form {
            Section {
                TextField("Nombre de la emisora",text:$query).submitLabel(.search).onSubmit { find() }
                Button("Buscar en Radio Browser",systemImage:"magnifyingglass") { find() }
                    .disabled(query.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty || loading)
                if loading { ProgressView() }
                if let message { Text(message).foregroundStyle(.secondary) }
                ForEach(response) { row($0) }
            } header: { Text("Directorio") }
              footer: { Text("La búsqueda solo se envía al directorio cuando pulsas Buscar. Se muestran emisiones HTTPS.") }
            Section("Enlace directo") {
                TextField("Nombre opcional",text:$name)
                TextField("https://",text:$address).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                Button("Escuchar",systemImage:"play.fill") { play(custom) }.disabled(custom.url == nil)
            }
            if recent.contains(where:{ $0.favorite }) {
                Section("Favoritas") { ForEach(recent.filter(\.favorite)) { row($0) } }
            }
            if !recent.isEmpty {
                Section("Recientes") {
                    ForEach(recent.filter { !$0.favorite }) { value in
                        row(value).swipeActions {
                            Button("Quitar",role:.destructive) {
                                r.db.stations?.removeAll { $0.id == value.id }
                                r.persist()
                            }
                        }
                    }
                }
            }
        }.navigationTitle("Radio en directo").deskSurface().onDisappear { search?.cancel(); loading = false }
    }
    private func row(_ value: WebStation) -> some View {
        let loved = r.db.stations?.first(where:{ $0.id == value.id })?.favorite == true
        return HStack {
            Button { play(value) } label: {
                VStack(alignment:.leading) {
                    Text(value.name)
                    Text(value.url?.host ?? "").font(.caption).foregroundStyle(.secondary)
                }.frame(maxWidth:.infinity,alignment:.leading).contentShape(Rectangle())
            }
            Button { r.favoriteStation(value) } label: {
                Image(systemName:loved ? "heart.fill" : "heart").frame(width:44,height:44)
            }.accessibilityLabel(loved ? "Quitar de favoritas" : "Añadir a favoritas")
        }.buttonStyle(.borderless)
    }
    private func play(_ value: WebStation) { r.tune(value); if r.station != nil { dismiss() } }
    private func find() {
        let text = query.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        search?.cancel()
        response = []
        message = nil
        loading = true
        search = Task {
            defer { if !Task.isCancelled { loading = false } }
            do {
                let results = try await StationSearch.find(text)
                guard !Task.isCancelled else { return }
                response = results
                if results.isEmpty { message = "No se han encontrado emisiones HTTPS con ese nombre." }
            } catch {
                if !Task.isCancelled { message = "No se pudo consultar el directorio. Puedes pegar un enlace directo." }
            }
        }
    }
}

struct LiveStationPlayer: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    let station: WebStation
    var body: some View {
        let loved = r.db.stations?.first(where:{ $0.id == station.id })?.favorite == true
        NavigationStack {
            ScrollView {
                VStack(spacing:24) {
                    Image(systemName:"dot.radiowaves.left.and.right")
                        .font(.system(size:94,weight:.light)).foregroundStyle(skin.accent)
                    Text(station.name).font(skin.heading(32)).multilineTextAlignment(.center)
                    if r.loading { ProgressView("Conectando…") }
                    else { Text(r.playing ? "En directo" : "En pausa").font(.headline) }
                    HStack(spacing:32) {
                        Button { r.favoriteStation(station) } label: { Image(systemName:loved ? "heart.fill" : "heart") }
                            .accessibilityLabel(loved ? "Quitar de favoritas" : "Añadir a favoritas")
                        Button { r.toggle() } label: {
                            Image(systemName:r.playing || r.loading ? "pause.fill" : "play.fill").frame(width:68,height:68)
                        }.accessibilityLabel(r.playing || r.loading ? "Pausar" : "Escuchar en directo").glassPrimary()
                        AirPlay().frame(width:44,height:44)
                    }.font(.title2)
                    NavigationLink("Cambiar de emisora") { StationDirectory() }
                    Button("Salir de la radio") { r.stopStation() }
                }.padding(28).frame(maxWidth:.infinity)
            }.ondiaScreen().navigationTitle("Radio").navigationBarTitleDisplayMode(.inline)
        }
    }
}
