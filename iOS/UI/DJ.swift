// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import AVFoundation

struct DJView: View {
    var body: some View { NavigationStack { DJBoard(.schedule) } }
}

struct DJBoard: View {
    enum Tab: String, CaseIterable {
        case schedule = "Emisión", writing = "Guion", voices = "Voz"
    }
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var section: Tab
    @State private var draft = Settings()
    @State private var original = Settings()
    @State private var secrets: Keys = [:]
    @State private var choices: [VoiceChoice] = []
    @State private var voices: [VoiceChoice] = []
    @State private var lookup: Task<Void, Never>?
    @State private var pendingRemoval: String?
    @State private var saved = false
    @State private var initialized = false
    @State private var consent = false
    @State private var initialConsent = false

    init(_ tab: Tab) { _section = State(initialValue: tab) }

    static func intervalName(_ value: Int) -> String {
        switch value {
        case 0: return "Por estilos"
        case -1: return "Al azar"
        case 1: return "En cada tema"
        default: return "Cada \(value) temas"
        }
    }

    static func voiceName(_ id: String) -> String {
        switch id {
        case "openai": return "OpenAI"
        case "eleven": return "ElevenLabs"
        case "magnific": return "Magnific"
        case "studio": return "VoiceStudio"
        case "custom": return "API compatible"
        default: return "Voces de Apple"
        }
    }

    private var usesCloud: Bool { draft.writer != "local" || draft.voice != "apple" }
    private var edits: Bool {
        draft != original || initialConsent != consent || secrets.values.contains { !$0.isEmpty }
    }
    private var headline: String {
        if let voice = r.voice { return voice }
        if r.testingVoice { return "Preparando la prueba de voz…" }
        if !draft.dj { return "Solo música" }
        let name = Self.voiceName(consent ? draft.voice : "apple")
        return "\(name) · \(Self.intervalName(draft.interval))"
    }

    var body: some View {
        Form {
            Section {
                Toggle(isOn: $draft.dj) {
                    VStack(alignment: .leading, spacing: 5) {
                        Text("DJ de Ondia").font(.headline)
                        Text(headline).font(.subheadline).foregroundStyle(skin.muted).lineLimit(3)
                    }.padding(.vertical, 4)
                }
                NavigationLink { AskPlaylist() } label: { Label("Pedir una lista al DJ",systemImage:"music.note.list") }
                    .disabled(edits)
                testButton
                if let message = r.djIssue {
                    Text(message).font(.footnote).foregroundStyle(skin.muted)
                }
            }.listRowBackground(skin.panel)
            Section {
                if typeSize.isAccessibilitySize {
                    tabs.pickerStyle(.menu)
                } else {
                    tabs.pickerStyle(.segmented)
                }
            }
            .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            switch section {
            case .schedule: schedule
            case .writing: writing
            case .voices: sound
            }
            if section != .writing { levels }
            if usesCloud { services }
        }
        .deskSurface()
        .navigationTitle("Mi DJ")
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button(saved && !edits ? "Guardado" : "Guardar") { _ = apply() }
                    .disabled(!edits)
            }
        }
        .onAppear { load() }
        .onChange(of: r.settings) { _, current in
            if !edits { reload(current) }
            else if current.writer != original.writer || current.voice != original.voice ||
                        current.endpoint != original.endpoint || current.studioURL != original.studioURL {
                // Otra pestaña o una restauración ha cambiado el destino de las claves.
                secrets = [:]
                resetChoices()
                reload(current)
            }
        }
        .onChange(of: r.db.cloudAllowed) { _, allowed in
            if allowed != true { consent = false; initialConsent = false }
        }
        .onChange(of: draft.voice) { _, name in
            resetChoices()
            if name != original.voice { consent = false }
        }
        .onChange(of: draft.writer) { _, name in
            if name != original.writer { consent = false }
        }
        .onChange(of: draft.endpoint) { _, url in
            if url != original.endpoint { consent = false; secrets["custom"] = nil }
        }
        .onChange(of: draft.studioURL) { _, url in
            if url != original.studioURL { consent = false; secrets["studio"] = nil }
        }
        .confirmationDialog("¿Borrar la clave del llavero?", isPresented: Binding(
            get: { pendingRemoval != nil },
            set: { if !$0 { pendingRemoval = nil } }
        ), titleVisibility: .visible, presenting: pendingRemoval) { name in
            Button("Borrar clave de \(Self.voiceName(name))", role: .destructive) { removeKey(name) }
            Button("Cancelar", role: .cancel) {}
        } message: { _ in
            Text("Tendrás que volver a introducirla para usar este servicio.")
        }
    }

    private var tabs: some View {
        Picker("Configurar", selection: $section) {
            ForEach(Tab.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }
    }

    @ViewBuilder private var testButton: some View {
        if r.testingVoice || r.voice != nil {
            Button { r.cancelVoiceTest() } label: {
                HStack {
                    if r.testingVoice { ProgressView() } else { Image(systemName: "stop.fill") }
                    Text(r.testingVoice ? "Cancelar prueba" : "Interrumpir la voz")
                }
            }
        } else {
            Button {
                if apply() { r.tryVoice() }
            } label: {
                Label(edits ? "Guardar y probar la voz" : "Probar voz", systemImage: "play.fill")
                    .font(.subheadline.bold()).frame(maxWidth: .infinity, minHeight: 34)
            }
            .glassAction()
            .accessibilityHint(usesCloud && consent ? "El proveedor puede cobrar por esta prueba" : "Escucha una muestra de la voz")
        }
    }

    @ViewBuilder private var schedule: some View {
        Section {
            IntervalSelector(value: $draft.interval)
            Picker("Duración", selection: $draft.length) {
                ForEach(["Variable", "Breve", "Larga"], id: \.self) { Text($0).tag($0) }
            }
            Toggle("Hablar en la parte instrumental", isOn: $draft.overlap)
        } header: {
            DeskHeading("Intervenciones", 1)
        } footer: {
            if draft.interval == 0 {
                Text("El DJ suele intervenir cada tres a cinco temas. Si cambia el estilo, puede adelantarse.")
            } else if draft.interval == -1 {
                Text("El DJ deja pasar entre una y siete canciones por turno.")
            } else if draft.overlap {
                Text("Si el DJ necesita más tiempo, Ondia espera antes de dar paso al cantante.")
            }
        }.listRowBackground(skin.panel)
    }

    private var levels: some View {
        Section {
            Level(label: "Volumen del DJ", value: $draft.djDB, range: -24...18, step: 1, unit: "dB")
            if draft.voice != "magnific" {
                Level(label: "Ritmo de voz", value: $draft.rate, range: 0.75...1.2, step: 0.05, unit: "×")
            }
        } header: {
            DeskHeading("Locución", 2)
        } footer: {
            Text("El DJ prepara su próxima entrada mientras suena la canción. Guarda los cambios para aplicarlos.")
        }.listRowBackground(skin.panel)
    }

    @ViewBuilder private var writing: some View {
        Section {
            Picker("Guionista", selection: $draft.writer) {
                Text("Ondia en el dispositivo").tag("local")
                Text("OpenAI").tag("openai")
                Text("API compatible").tag("custom")
            }
            if draft.writer != "local" {
                if draft.writer == "custom" {
                    field("URL base acabada en /v1", text: $draft.endpoint).keyboardType(.URL)
                }
                field("Modelo", text: $draft.model)
                api(draft.writer)
            }
        } header: {
            DeskHeading("Guionista", 1)
        } footer: {
            Text("Puedes elegir un servicio para escribir el guion y otro para darle voz.")
        }.listRowBackground(skin.panel)
        Section {
            Picker("Estilo", selection: $draft.persona) {
                ForEach(["Cercana", "Nocturna", "Con humor", "Musical"], id: \.self) { Text($0).tag($0) }
            }
            if draft.writer != "local" {
                VStack(alignment: .leading, spacing: 8) {
                    TextField("Cómo habla, qué evita y cómo se dirige a ti", text: $draft.soul, axis: .vertical)
                        .accessibilityLabel("Instrucciones de personalidad")
                        .lineLimit(4...14)
                        .onChange(of: draft.soul) { _, v in
                            if v.count > 3000 { draft.soul = String(v.prefix(3000)) }
                        }
                    Text("\(draft.soul.count) / 3000").font(.caption.monospacedDigit())
                        .foregroundStyle(skin.muted).frame(maxWidth: .infinity, alignment: .trailing)
                }
            }
        } header: {
            DeskHeading("Personalidad · soul.md", 2)
        } footer: {
            if draft.writer == "local" {
                Text("El guionista local combina presentaciones y curiosidades de Ondia. Elige un servicio de IA para dar instrucciones propias.")
            } else {
                Text("El guionista recibe estas instrucciones en cada intervención. Evita incluir datos privados.")
            }
        }.listRowBackground(skin.panel)
    }

    @ViewBuilder private var sound: some View {
        Section {
            Picker("Proveedor", selection: $draft.voice) {
                ForEach(["apple", "openai", "eleven", "magnific", "studio"], id: \.self) { id in
                    Text(Self.voiceName(id)).tag(id)
                }
            }
            switch draft.voice {
            case "apple":
                voiceBrowser(items: [VoiceChoice(id: "", name: "Español de España")] + voices,
                             selection: $draft.appleID)
            case "openai":
                api("openai")
                Picker("Voz", selection: $draft.openVoice) {
                    ForEach(["marin", "cedar", "coral", "alloy", "ash", "ballad", "echo", "fable", "nova", "onyx", "sage", "shimmer", "verse"], id: \.self) {
                        Text($0.capitalized).tag($0)
                    }
                }
            case "studio":
                field("URL HTTPS del servidor sin /v1", text: $draft.studioURL).keyboardType(.URL)
                field("Modelo", text: $draft.studioModel)
                field("Perfil de voz", text: $draft.studioID)
                api("studio")
            default:
                networkVoices
            }
        } header: {
            DeskHeading("Voz del DJ", 1)
        } footer: {
            if draft.voice == "apple" {
                Text("Las voces disponibles dependen de las que tengas instaladas en este dispositivo.")
            } else if draft.voice == "eleven" || draft.voice == "magnific" {
                Text("Al consultar las voces, Ondia usa tu clave con el proveedor elegido. También puedes escribir el identificador de voz.")
            } else if draft.voice == "openai", draft.writer == "openai" {
                Text("La voz y el guionista comparten tu clave de OpenAI.")
            }
        }.listRowBackground(skin.panel)
    }

    @ViewBuilder private var networkVoices: some View {
        let selection = draft.voice == "eleven" ? $draft.elevenID : $draft.magID
        api(draft.voice)
        if lookup != nil {
            Button { resetChoices() } label: { HStack { ProgressView(); Text("Cancelar consulta") } }
        } else {
            Button(choices.isEmpty ? "Consultar mis voces" : "Actualizar mis voces") { fetch() }
        }
        if !choices.isEmpty { voiceBrowser(items: choices, selection: selection) }
        field("ID de la voz", text: selection)
    }

    private func voiceBrowser(items: [VoiceChoice], selection: Binding<String>) -> some View {
        NavigationLink {
            VoiceBrowser(items: items, selection: selection)
        } label: {
            LabeledContent("Voz") {
                Text(items.first(where: { $0.id == selection.wrappedValue })?.name ?? "Elegir voz")
                    .multilineTextAlignment(.trailing)
            }
        }
    }

    private var services: some View {
        Section {
            Toggle("Usar los servicios elegidos", isOn: $consent)
        } header: {
            DeskHeading("Servicios externos", 3)
        } footer: {
            Text(consent
                 ? "El guionista recibe los datos de las canciones y la personalidad. La voz recibe el guion. Generar locuciones y probar la voz puede tener coste."
                 : "Las pruebas y las emisiones usarán el guionista de Ondia y las voces de Apple hasta que autorices estos servicios y guardes los cambios.")
        }.listRowBackground(skin.panel)
    }

    private func field(_ label: String, text: Binding<String>) -> some View {
        TextField(label, text: text).autocorrectionDisabled().textInputAutocapitalization(.never).accessibilityLabel(label)
    }

    @ViewBuilder private func api(_ name: String) -> some View {
        let hasKey = !(r.keys[name] ?? "").isEmpty
        let hostChanged = (name == "custom" && draft.endpoint != r.settings.endpoint)
            || (name == "studio" && draft.studioURL != r.settings.studioURL)
        SecureField(hasKey && !hostChanged ? "Clave guardada · cambiar" : "Clave de API", text: Binding(
            get: { secrets[name] ?? "" },
            set: { secrets[name] = $0; if name == draft.voice { resetChoices() } }
        ))
        .accessibilityLabel("Clave de API de \(Self.voiceName(name))")
        .textInputAutocapitalization(.never).autocorrectionDisabled()
        if hasKey && !hostChanged {
            Button("Borrar clave del llavero", role: .destructive) { pendingRemoval = name }
        }
    }

    private func load() {
        if !initialized || !edits { reload(r.settings) }
        if !initialized {
            initialized = true
            voices = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("es") }
                .sorted { ($0.language != "es-ES" ? 1 : 0, $0.name) < ($1.language != "es-ES" ? 1 : 0, $1.name) }
                .map { VoiceChoice(id: $0.identifier, name: "\($0.name) · \($0.language)") }
        }
    }

    private func reload(_ settings: Settings) {
        draft = settings
        original = settings
        consent = r.db.cloudAllowed == true
        initialConsent = consent
    }

    // Los menús nativos conservan pestañas vivas. Guarda solo las propiedades
    // editadas para no revertir una mezcla, una piel o una cola recién cambiadas.
    private func changes() -> Settings {
        var next = r.settings
        func copy<T: Equatable>(_ key: WritableKeyPath<Settings, T>) {
            if draft[keyPath: key] != original[keyPath: key] { next[keyPath: key] = draft[keyPath: key] }
        }
        copy(\.dj); copy(\.interval); copy(\.length); copy(\.overlap)
        copy(\.persona); copy(\.soul); copy(\.writer); copy(\.model); copy(\.endpoint)
        copy(\.voice); copy(\.appleID); copy(\.openVoice); copy(\.elevenID); copy(\.magID)
        copy(\.studioURL); copy(\.studioModel); copy(\.studioID); copy(\.djDB); copy(\.rate)
        return next
    }

    private func apply() -> Bool {
        guard edits else { return true }
        do {
            let next = changes()
            if next.writer == "custom" { try check(next.endpoint) }
            if next.voice == "studio" { try check(next.studioURL) }
            if next.writer != "local" && next.model.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                throw Notice("Indica el modelo del guionista.")
            }
            var credentials = r.keys
            if next.endpoint != r.settings.endpoint { credentials.removeValue(forKey: "custom") }
            if next.studioURL != r.settings.studioURL { credentials.removeValue(forKey: "studio") }
            for (name, value) in secrets {
                let key = value.trimmingCharacters(in: .whitespacesAndNewlines)
                if !key.isEmpty {
                    if (name == "custom" && draft.endpoint != next.endpoint) ||
                        (name == "studio" && draft.studioURL != next.studioURL) {
                        throw Notice("Ha cambiado la dirección del servicio. Revisa la clave antes de guardar.")
                    }
                    credentials[name] = key
                }
            }
            if credentials != r.keys { try r.storeKeys(credentials) }
            let previousConsent = r.db.cloudAllowed
            r.db.cloudAllowed = consent && (next.voice != "apple" || next.writer != "local")
            r.settings = next
            if previousConsent != r.db.cloudAllowed || original.studioModel != next.studioModel { r.updateCue() }
            r.persist()
            secrets = [:]
            reload(next)
            saved = true
            return true
        } catch { r.report(error); return false }
    }

    private func check(_ text: String) throws {
        guard let url = URLComponents(string: text), url.scheme == "https", !(url.host ?? "").isEmpty,
              url.user == nil, url.password == nil, url.query == nil, url.fragment == nil else {
            throw Notice("Introduce una dirección HTTPS sin credenciales ni parámetros.")
        }
    }

    private func removeKey(_ name: String) {
        do {
            var keys = r.keys
            keys.removeValue(forKey: name)
            try r.storeKeys(keys)
            secrets[name] = nil
            if name == draft.voice { resetChoices() }
        } catch { r.report(error) }
    }

    private func resetChoices() {
        lookup?.cancel()
        lookup = nil
        choices = []
    }

    private func fetch() {
        guard lookup == nil else { return }
        let name = draft.voice
        var auth = r.keys
        if let key = secrets[name]?.trimmingCharacters(in: .whitespacesAndNewlines), !key.isEmpty {
            auth[name] = key
        }
        lookup = Task {
            defer { if !Task.isCancelled { lookup = nil } }
            do {
                let rows = try await r.host.voices(name, keys: auth)
                if !Task.isCancelled, draft.voice == name { choices = rows }
            } catch { r.report(error) }
        }
    }
}

private struct VoiceBrowser: View {
    @Environment(\.skin) private var skin
    @Environment(\.dismiss) private var dismiss
    let items: [VoiceChoice]
    @Binding var selection: String
    @State private var query = ""

    var body: some View {
        let matches = items.filter { query.isEmpty || $0.name.localizedStandardContains(query) || $0.id.localizedStandardContains(query) }
        List {
            ForEach(matches) { item in
                Button {
                    selection = item.id
                    dismiss()
                } label: {
                    HStack {
                        Text(item.name).foregroundStyle(skin.ink).multilineTextAlignment(.leading)
                        Spacer()
                        if selection == item.id { Image(systemName: "checkmark").foregroundStyle(skin.accent) }
                    }.frame(minHeight: 36).contentShape(Rectangle())
                }.accessibilityAddTraits(selection == item.id ? .isSelected : [])
            }.listRowBackground(skin.panel)
        }
        .overlay { if matches.isEmpty { ContentUnavailableView.search(text: query) } }
        .navigationTitle("Elegir voz")
        .searchable(text: $query, prompt: "Nombre, acento o identificador")
        .deskSurface()
    }
}
