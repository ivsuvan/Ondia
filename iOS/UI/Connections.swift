// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import UniformTypeIdentifiers

struct ConnectionView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @State private var draft = Server()
    @State private var port = ""
    @State private var secret = ""
    @State private var sent: Server?
    @State private var initialized = false
    @State private var cacheBytes: Int64?
    @State private var clear = false
    @State private var disable = false
    @State private var feedback: String?
    @State private var validation: String?

    private var needsUser: Bool { draft.kind == "subsonic" || draft.kind == "music" }
    private var passwordLabel: String {
        switch draft.kind {
        case "subsonic": return "Contraseña"
        case "ondia": return "Token de Ondia"
        default: return "Clave de Music"
        }
    }

    private func resolved() throws -> Server {
        let url = try SourceEndpoint.address(draft.url, ondia: draft.kind == "ondia")
        guard var parts = URLComponents(url: url, resolvingAgainstBaseURL: false) else { throw SourceIssue.address }
        if !port.isEmpty {
            guard port.utf8.allSatisfy({ (48...57).contains($0) }), let number = Int(port), (1...65535).contains(number)
            else { throw SourceIssue.address }
            parts.port = number == 443 ? nil : number
        }
        guard let address = parts.url?.absoluteString else { throw SourceIssue.address }
        let user = needsUser ? draft.username.trimmingCharacters(in: .whitespacesAndNewlines) : ""
        return Server(url: address, username: user, kind: draft.kind)
    }

    /// Never reuse a Keychain secret when the host, account or access method changes.
    private var canReuse: Bool { !r.password.isEmpty && (try? resolved()) == r.db.server }

    private func initialValues() {
        draft = r.db.server
        port = ""
        if var parts = URLComponents(string: draft.url), let number = parts.port {
            port = String(number)
            parts.port = nil
            draft.url = parts.string ?? draft.url
        }
        secret = ""
    }

    private func sync() {
        validation = nil
        feedback = nil
        do {
            let config = try resolved()
            let password = canReuse && secret.isEmpty ? r.password : secret
            _ = try SourcePlatform.endpoint(config, password: password)
            sent = config
            r.connect(config, password: password)
        } catch { validation = error.localizedDescription }
    }

    var body: some View {
        Form {
            serverSection
            buffering
            Section {
                Toggle("Buscar letras en internet", isOn: $r.settings.onlineLyrics)
                Link("Visitar LRCLIB", destination: URL(string: "https://lrclib.net")!)
            } header: {
                DeskHeading("Letras sincronizadas", 3)
            } footer: {
                Text("Si falta una letra sincronizada, Ondia puede consultar tu servidor y enviar a LRCLIB el título, artista, álbum y duración.")
            }.listRowBackground(skin.panel)
        }
        .navigationTitle("Conexión y letras")
        .deskSurface()
        .onAppear {
            if !initialized { initialValues(); initialized = true }
        }
        .onChange(of: r.connecting) { _, working in
            guard !working, let sent else { return }
            if r.issue == nil, r.db.server == sent {
                let count = r.db.tracks.filter { ["subsonic","ondia"].contains($0.source) }.count
                feedback = count == 1 ? "Una canción en la biblioteca de red." : "\(count) canciones en la biblioteca de red."
                initialValues()
            }
            self.sent = nil
        }
        .task(id: r.settings.keepCache) {
            await r.sources.setCache(enabled: r.settings.keepCache)
            await updateCache()
        }
        .refreshable { await updateCache() }
    }

    private func updateCache() async {
        let bytes = await r.sources.cachedBytes()
        if !Task.isCancelled { cacheBytes = bytes }
    }

    private var buffering: some View {
        Section {
            Picker("Precarga", selection: $r.settings.preload) {
                Text("Solo la mezcla").tag(0)
                Text("1 canción").tag(1)
                ForEach(2...8, id: \.self) { Text("\($0) canciones").tag($0) }
            }
            Toggle("Guardar lo que escucho", isOn: Binding(
                get: { r.settings.keepCache },
                set: { enabled in
                    if enabled { r.settings.keepCache = true }
                    else { disable = true }
                }
            ))
            .disabled(r.travel != nil)
            .confirmationDialog("¿Dejar de guardar y vaciar la caché?", isPresented: $disable, titleVisibility: .visible) {
                Button("Desactivar y vaciar", role: .destructive) { r.settings.keepCache = false }
                Button("Cancelar", role: .cancel) {}
            } message: { Text("Se conservarán los archivos importados y las sesiones sin conexión.") }
            NavigationLink {
                MediaUsage()
            } label: {
                LabeledContent("Caché y precarga") {
                    if let cacheBytes { Text(fileSize(cacheBytes)).monospacedDigit() }
                    else { ProgressView() }
                }
            }
            Button("Vaciar caché", role: .destructive) { clear = true }
                .disabled((cacheBytes ?? 0) == 0 || r.travel != nil)
                .confirmationDialog("¿Vaciar la caché de música?", isPresented: $clear, titleVisibility: .visible) {
                    Button("Vaciar caché", role: .destructive) {
                        Task { await r.sources.clearCache(); await updateCache() }
                    }
                    Button("Cancelar", role: .cancel) {}
                } message: { Text("Se conservarán tus archivos, letras y sesiones sin conexión.") }
        } header: {
            DeskHeading("Reproducción en red", 2)
        } footer: {
            if r.settings.keepCache {
                Text("Ondia guarda hasta 2 GB de música y carátulas para evitar descargas repetidas.")
            } else {
                Text("La reproducción usa archivos temporales. Los viajes se conservan hasta que los elimines.")
            }
        }.listRowBackground(skin.panel)
    }

    private var serverSection: some View {
        Section {
            Picker("Servidor", selection: $draft.kind) {
                Text("Subsonic").tag("subsonic")
                Text("Nextcloud Music · clave").tag("key")
                Text("Nextcloud Music · usuario y clave").tag("music")
                Text("Servidor Ondia").tag("ondia")
            }
            .onChange(of: draft.kind) { _, _ in secret = "" }
            VStack(alignment: .leading, spacing: 5) {
                Text("Dirección HTTPS").font(.footnote.weight(.medium)).foregroundStyle(skin.muted)
                TextField("https://", text: $draft.url)
                    .accessibilityLabel("Dirección HTTPS")
                    .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
            }
            LabeledContent("Puerto") {
                TextField("443", text: $port).keyboardType(.numberPad).multilineTextAlignment(.trailing)
                    .accessibilityLabel("Puerto")
            }
            if needsUser {
                TextField("Usuario", text: $draft.username)
                    .textContentType(.username).autocorrectionDisabled().textInputAutocapitalization(.never)
            }
            SecureField(canReuse ? "Guardada en el llavero" : passwordLabel, text: $secret)
                .accessibilityLabel(passwordLabel).textInputAutocapitalization(.never).autocorrectionDisabled()
            Button(action: sync) {
                if r.connecting { HStack { ProgressView(); Text("Leyendo biblioteca…") } }
                else {
                    Label(canReuse && secret.isEmpty ? "Sincronizar biblioteca" : "Conectar y guardar",
                          systemImage: canReuse && secret.isEmpty ? "arrow.triangle.2.circlepath" : "link")
                        .frame(maxWidth: .infinity, minHeight: 34)
                }
            }
            .glassAction()
            .disabled(r.travel != nil || draft.url.isEmpty)
            if let validation { Text(validation).foregroundStyle(.red).font(.footnote) }
            else if let feedback { Text(feedback).font(.footnote) }
        } header: {
            DeskHeading("Biblioteca en red", 1)
        } footer: {
            if draft.kind == "music" || draft.kind == "key" {
                Text("Copia la dirección de Subsonic y la clave de acceso desde los ajustes de Music en Nextcloud.")
            } else {
                Text("Puedes incluir la ruta del servidor. Las credenciales se guardan en el llavero al conectar.")
            }
        }
        .listRowBackground(skin.panel)
        .disabled(r.connecting)
    }
}

private func fileSize(_ bytes: Int64) -> String {
    ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
}

private struct UsagePart: Identifiable {
    let name: String
    let bytes: Int64
    let color: Color
    var id: String { name }
}

struct MediaUsage: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @State private var parts: [UsagePart] = []
    @State private var cache: Int64 = 0
    @State private var updating = false
    @State private var clear = false
    @State private var token = UUID()
    private var total: Int64 { parts.reduce(0) { $0 + $1.bytes } }

    var body: some View {
        List {
            Section {
                if parts.isEmpty {
                    ProgressView("Calculando espacio…")
                } else {
                    summary
                    ForEach(parts) { item in
                        HStack(alignment: .firstTextBaseline, spacing: 10) {
                            RoundedRectangle(cornerRadius: min(5, skin.radius))
                                .fill(item.color).frame(width: 10, height: 10)
                                .accessibilityHidden(true)
                            Text(item.name)
                            Spacer(minLength: 0)
                            Text(fileSize(item.bytes)).font(.callout.monospacedDigit())
                                .foregroundStyle(skin.muted).fixedSize(horizontal: false, vertical: true)
                        }.accessibilityElement(children: .combine)
                    }
                }
            } footer: {
                Text("Tamaños aproximados de los archivos de Ondia. Desliza hacia abajo para actualizar.")
            }
            .listRowBackground(skin.panel)
            Section {
                Button("Vaciar caché", role: .destructive) { clear = true }
                    .disabled(updating || cache == 0 || r.travel != nil)
                    .confirmationDialog("¿Vaciar la caché de música?", isPresented: $clear, titleVisibility: .visible) {
                        Button("Vaciar caché", role: .destructive) {
                            Task { await r.sources.clearCache(); await update() }
                        }
                        Button("Cancelar", role: .cancel) {}
                    } message: { Text("Se conservarán tus archivos, letras y sesiones sin conexión.") }
            } footer: {
                Text("La caché incluye las carátulas de red y la música precargada. Las locuciones temporales se eliminan al volver a abrir la app.")
            }.listRowBackground(skin.panel)
        }
        .deskSurface()
        .navigationTitle("Almacenamiento")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button { Task { await update() } } label: {
                    if updating { ProgressView() } else { Image(systemName: "arrow.clockwise") }
                }.accessibilityLabel("Actualizar espacio").disabled(updating)
            }
        }
        .task { await update() }
        .refreshable { await update() }
    }

    private var summary: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Espacio que ocupa Ondia").font(.subheadline).foregroundStyle(skin.muted)
            Text(fileSize(total)).font(skin.heading(34)).monospacedDigit().minimumScaleFactor(0.7)
            GeometryReader { proxy in
                HStack(spacing: 0) {
                    ForEach(parts) { item in
                        item.color.frame(width: proxy.size.width * CGFloat(item.bytes) / CGFloat(max(1, total)))
                    }
                }
            }
            .frame(height: 16)
            .clipShape(RoundedRectangle(cornerRadius: min(skin.radius, 8)))
            .accessibilityHidden(true)
        }
        .padding(.vertical, 8)
        .accessibilityElement(children: .combine)
    }

    private func update() async {
        let request = UUID()
        token = request
        updating = true
        defer { if token == request { updating = false } }
        let totalApp = await Store.size(Bundle.main.bundleURL)
        let modelURL = Bundle.main.url(forResource: "vocal", withExtension: "bin")
        let bytes = (try? modelURL?.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        let model = Int64(bytes)
        let imported = await r.sources.importedBytes()
        let lyrics = await r.sources.lyricBytes()
        let offlineAudio = await r.sources.offlineBytes()
        let offline = await Store.size(Store.trips) + offlineAudio
        let temporary = await Store.size(Store.temp)
        let catalog = Int64((try? Store.journal.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        let cached = await r.sources.cachedBytes()
        guard !Task.isCancelled, token == request else { return }
        cache = cached
        parts = [
            UsagePart(name: "Música importada", bytes: imported, color: skin.accent),
            UsagePart(name: "Viajes", bytes: offline, color: .teal),
            UsagePart(name: "Caché y precarga", bytes: cached, color: .indigo),
            UsagePart(name: "Letras", bytes: lyrics, color: .pink),
            UsagePart(name: "Locuciones temporales", bytes: temporary, color: .cyan),
            UsagePart(name: "Datos de la biblioteca", bytes: catalog, color: .purple),
            UsagePart(name: "Detector de voz", bytes: model, color: .orange),
            UsagePart(name: "Aplicación", bytes: max(0, totalApp - model), color: skin.muted)
        ].sorted { $0.bytes > $1.bytes }
    }
}

private struct BackupDocument: FileDocument {
    static let contentType = UTType(filenameExtension: "ondia", conformingTo: .data) ?? .data
    static var readableContentTypes: [UTType] { [contentType] }
    private let encrypted: Data
    init(_ encrypted: Data) { self.encrypted = encrypted }
    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents else { throw CocoaError(.fileReadCorruptFile) }
        encrypted = data
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: encrypted)
    }
}

struct BackupsView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @State private var restoring = false
    @State private var password = ""
    @State private var confirmation = ""
    @State private var picking = false
    @State private var selected: URL?
    @State private var saving = false
    @State private var document: BackupDocument?
    @State private var working = false
    @State private var review: (Library, Keys)?
    @State private var reviewing = false
    @State private var status: String?
    @State private var failure: String?

    private var valid: Bool {
        (8...1024).contains(password.utf16.count) &&
            (restoring ? selected != nil : password == confirmation) &&
            !r.importing && !r.connecting && r.travel == nil
    }

    var body: some View {
        Form {
            Picker("Operación", selection: $restoring) {
                Text("Exportar").tag(false)
                Text("Importar").tag(true)
            }
            .pickerStyle(.segmented)
            .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            .onChange(of: restoring) { _, _ in
                password = ""; confirmation = ""; status = nil; failure = nil; selected = nil
            }
            Section {
                if restoring {
                    Button { picking = true } label: {
                        Label(selected?.lastPathComponent ?? "Elegir copia de Ondia", systemImage: "folder")
                    }
                }
                SecureField(restoring ? "Contraseña de la copia" : "Contraseña nueva", text: $password)
                    .textContentType(restoring ? .password : .newPassword)
                if !restoring {
                    SecureField("Repetir contraseña", text: $confirmation).textContentType(.newPassword)
                    if !confirmation.isEmpty && password != confirmation {
                        Text("Las contraseñas no coinciden.").font(.footnote).foregroundStyle(.red)
                    }
                }
                Button(action: process) {
                    if working { ProgressView(restoring ? "Descifrando…" : "Cifrando…") }
                    else {
                        Label(restoring ? "Revisar copia" : "Guardar copia cifrada",
                              systemImage: restoring ? "doc.text.magnifyingglass" : "lock.doc")
                            .frame(maxWidth: .infinity, minHeight: 34)
                    }
                }
                .glassAction()
                .disabled(!valid)
                if let failure { Text(failure).foregroundStyle(.red).font(.footnote) }
                if let status { Text(status).font(.footnote) }
            } header: {
                DeskHeading(restoring ? "Abrir archivo .ondia" : "Proteger la copia", 1)
            } footer: {
                if restoring {
                    Text("Podrás revisar el contenido antes de sustituir tus ajustes. Abre solo archivos de confianza.")
                } else {
                    Text("Usa al menos ocho caracteres. Necesitarás la misma contraseña para recuperar tus datos.")
                }
            }.listRowBackground(skin.panel)
            Section {
                if !restoring {
                    let snapshot = r.db.exportSnapshot
                    LabeledContent("Favoritos", value: String(snapshot.favorites.count))
                    LabeledContent("Listas", value: String(snapshot.shelves.count))
                    LabeledContent("Temas en cola", value: String(snapshot.queue.count))
                }
                Text("El archivo .ondia sirve para iPhone, iPad, Android y Mac. Incluye los ajustes, las claves de API, los servidores, los favoritos, las listas y la cola.")
                    .font(.subheadline)
            } header: {
                DeskHeading(restoring ? "Compatibilidad" : "Qué se guarda", 2)
            } footer: {
                Text("La música y las sesiones sin conexión se quedan en el dispositivo. Para enlazar las canciones en otro equipo, vuelve a importar los archivos o sincroniza el servidor.")
            }.listRowBackground(skin.panel)
        }
        .navigationTitle("Copias de seguridad")
        .deskSurface()
        .disabled(working)
        .fileImporter(isPresented: $picking, allowedContentTypes: [.data]) { result in
            do { selected = try result.get(); failure = nil; status = nil }
            catch { showError(error) }
        }
        .fileExporter(isPresented: $saving, document: document, contentType: BackupDocument.contentType,
                      defaultFilename: "Ondia-" + Date.now.formatted(.iso8601.year().month().day())) { result in
            defer { document = nil }
            do { _ = try result.get(); status = "Copia guardada." }
            catch { showError(error) }
        }
        .alert("¿Restaurar esta copia?", isPresented: $reviewing) {
            Button("Cancelar", role: .cancel) { review = nil }
            Button("Sustituir datos", role: .destructive) {
                defer { review = nil }
                guard let (db, keys) = review else { return }
                do {
                    try r.restore(db, keys: keys)
                    let pending = r.db.pending.count
                    status = (pending == 0 ? "Copia restaurada." : "Copia restaurada. Referencias pendientes de enlazar: \(pending). Importa los archivos o sincroniza el servidor.") + " Revisa Mi DJ para autorizar el uso de IA externa."
                    selected = nil
                } catch { showError(error) }
            }
        } message: {
            if let (db, keys) = review {
                Text(summary(db,keys))
            }
        }
    }

    private func summary(_ db: Library, _ keys: Keys) -> String {
        let n = ["openai","eleven","magnific","gemini","grok","custom","studio"].filter { !(keys[$0] ?? "").isEmpty }.count
        let hosts = [db.server.url, RemoteAccess.secondary(keys)?.url ?? "", db.settings.studioURL,
                     db.settings.writer == "custom" ? db.settings.endpoint : ""].compactMap { URLComponents(string:$0)?.host }
        let sources = hosts.isEmpty ? "" : "\n" + hosts.joined(separator:" · ")
        return "\(db.favorites.count) favoritos, \(db.shelves.count) listas, \(db.queue.count) temas en cola y \(n) claves de API.\(sources)\n\nSe sustituirán los ajustes compatibles, las cuentas incluidas, los favoritos, las listas y la cola. Se conservan la música local y los viajes. Confirma solo si reconoces el origen de la copia."
    }

    private func process() {
        working = true
        status = nil
        failure = nil
        Task {
            defer { working = false }
            do {
                if restoring {
                    guard let selected else { return }
                    review = try await Backup.read(selected, password: password)
                    reviewing = true
                } else {
                    var snapshot = r.db.exportSnapshot
                    if r.db.waiting == nil { snapshot.second = r.meter.second }
                    let url = try await Backup.export(snapshot, keys: r.keys, password: password)
                    defer { try? FileManager.default.removeItem(at: url) }
                    let data = try await Task.detached(priority: .userInitiated) { try Data(contentsOf: url) }.value
                    document = BackupDocument(data)
                    saving = true
                }
                password = ""
                confirmation = ""
            } catch { showError(error) }
        }
    }

    private func showError(_ error: Error) {
        if (error as? CocoaError)?.code == .userCancelled { return }
        failure = (error as? Notice)?.text ?? "No se pudo leer o guardar la copia. Revisa el archivo y el espacio disponible."
    }
}
