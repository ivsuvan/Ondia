// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import UIKit

struct DeskHeading: View {
    @Environment(\.skin) private var skin
    private let size: CGFloat = 17
    let title: String
    let index: Int

    init(_ title: String, _ index: Int) {
        self.title = title
        self.index = index
    }

    var body: some View {
        header.font(skin.heading(size)).foregroundStyle(skin.ink)
            .frame(maxWidth: .infinity, alignment: .leading)
            .multilineTextAlignment(.leading).textCase(nil)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(title).accessibilityAddTraits(.isHeader)
    }

    private var number: String { String(format: "%02d", index) }
    private var line: some View { Rectangle().fill(skin.accent.opacity(0.55)).frame(height: 1) }

    @ViewBuilder private var header: some View {
        switch skin.name {
        case "Surco":
            HStack(spacing: 10) {
                Text(number).monospacedDigit().foregroundStyle(skin.accent)
                Text(title).italic()
                line
            }
        case "Pulso":
            Text(title.uppercased()).font(skin.heading(size * 1.45)).tracking(-0.4)
        case "Prisma":
            Text(title).font(skin.heading(size * 1.22)).foregroundStyle(skin.accent)
        case "Cinta":
            HStack {
                Text(number).padding(.horizontal, 6).padding(.vertical, 3)
                    .foregroundStyle(skin.paper).background(skin.ink)
                Text(title.uppercased()).font(.subheadline.monospaced().bold())
            }
        case "iPod Classic":
            HStack { Text(title).bold(); Spacer(); Text(number).monospacedDigit() }
                .padding(6).background(LinearGradient(colors:[skin.panel,skin.muted.opacity(0.2)],startPoint:.top,endPoint:.bottom))
        case "Cyberpunk":
            HStack(spacing: 8) {
                Text(number).padding(5).foregroundStyle(skin.paper).background(skin.accent)
                Text(title.uppercased())
            }
        case "Brisa":
            HStack {
                Text(title).font(skin.heading(size * 1.2)).italic()
                ForEach(0..<8,id:\.self) { i in
                    Rectangle().fill(i%2 == 0 ? skin.muted : skin.accent).frame(width:5,height:7).rotationEffect(.degrees(28))
                }
            }
        case "8 bits":
            HStack(spacing: 8) {
                Image(systemName: "arrowtriangle.right.fill").font(.caption).foregroundStyle(skin.accent)
                Text(title.uppercased())
            }
        case "Linde":
            HStack(spacing: 10) {
                line
                Text(title).italic().layoutPriority(1)
                line
            }
        case "Winamp":
            HStack(spacing: 8) {
                VStack(spacing: 2) { line; line; line }
                Text(title.uppercased()).layoutPriority(1).font(.footnote.bold().monospaced())
                VStack(spacing: 2) { line; line; line }
            }
        default:
            Text(title)
        }
    }
}

private enum Destination: String, CaseIterable, Identifiable {
    case look = "Personalizar"
    case sound = "Sonido y mezcla"
    case timer = "Temporizador"
    case dj = "Emisión y personalidad"
    case voices = "Voces y claves"
    case connection = "Conexión y letras"
    case trips = "Nuevo viaje sin conexión"
    case space = "Almacenamiento"
    case backup = "Copias de seguridad"
    case support = "Apoyar a Ondia"
    case about = "Privacidad y créditos"

    var id: String { rawValue }
    var symbol: String {
        switch self {
        case .look: return "paintpalette"
        case .sound: return "slider.vertical.3"
        case .timer: return "moon.zzz"
        case .dj: return "mic"
        case .voices: return "waveform"
        case .connection: return "server.rack"
        case .trips: return "airplane"
        case .space: return "internaldrive"
        case .backup: return "lock.doc"
        case .support: return "cup.and.saucer"
        case .about: return "info.circle"
        }
    }
    var terms: String {
        switch self {
        case .look: return "tema claro oscuro sistema aspecto skin piel diseño carátula " + Skin.names.joined(separator: " ")
        case .sound: return "ecualizador eq volumen dj nivelar normalización velocidad fundido estilos crossfade bpm ritmo tempo repetir bucle"
        case .timer: return "dormir noche pausa minutos apagar descanso tiempo"
        case .dj: return "guionista api modelo humor soul.md frecuencia duración automática aleatorio intro intervenciones presentación"
        case .voices: return "voz API castellano ritmo tono locución OpenAI ElevenLabs Eleven Labs Magnific VoiceStudio VoxCPM2 TTS clave probar"
        case .connection: return "fuentes URL servidor Subsonic Nextcloud LRCLIB sincronización audio red streaming precarga caché puerto LRC"
        case .trips: return "offline descargar música viajes sesiones horas DJ"
        case .space: return "espacio disco vaciar caché memoria tamaño música letras datos aplicaciones voz modelo"
        case .backup: return "exportar importar copia restaurar cifrar contraseña favoritos listas API ajustes respaldo .ondia"
        case .support: return "propina donación donar café banner anuncio gratis compras contribución"
        case .about: return "acerca de versión licencia GPL código"
        }
    }

    @MainActor @ViewBuilder var screen: some View {
        switch self {
        case .look: AppearanceView()
        case .sound: SoundView().navigationTitle(rawValue)
        case .timer: SleepTimerView()
        case .dj: DJBoard(.schedule)
        case .voices: DJBoard(.voices)
        case .connection: ConnectionView()
        case .trips: TripsView()
        case .space: MediaUsage()
        case .backup: BackupsView()
        case .support: SupportView()
        case .about: About()
        }
    }
}

struct Preferences: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @State private var query = ""

    private struct Grouping: Identifiable {
        let id: Int
        let title: String
        let rows: [Destination]
    }

    private var groups: [Grouping] {
        let items: [Grouping] = [
            Grouping(id: 1, title: "Reproductor", rows: [.look, .sound, .timer]),
            Grouping(id: 2, title: "Mi DJ", rows: [.dj, .voices]),
            Grouping(id: 3, title: "Biblioteca", rows: [.connection, .trips, .space, .backup]),
            Grouping(id: 4, title: "Ondia", rows: [.support, .about])
        ]
        let words = query.split(whereSeparator: \.isWhitespace)
        if words.isEmpty { return items }
        return items.compactMap { group in
            let rows = group.rows.filter { row in
                let text = [row.rawValue, group.title, row.terms, detail(row)].joined(separator: " ")
                return words.allSatisfy { text.localizedStandardContains(String($0)) }
            }
            return rows.isEmpty ? nil : Grouping(id: group.id, title: group.title, rows: rows)
        }
    }

    var body: some View {
        NavigationStack {
            let results = groups
            List {
                ForEach(results) { group in
                    Section {
                        ForEach(group.rows) { item in
                            NavigationLink {
                                item.screen.navigationBarTitleDisplayMode(.inline)
                            } label: {
                                row(item)
                            }
                        }
                    } header: {
                        DeskHeading(group.title, group.id)
                    }.listRowBackground(skin.panel)
                }
            }
            .navigationTitle("Ajustes")
            .searchable(text: $query, prompt: "Buscar ajustes")
            .overlay {
                if results.isEmpty { ContentUnavailableView.search(text: query) }
            }
            .deskSurface()
        }
    }

    private func detail(_ item: Destination) -> String {
        let s = r.settings
        switch item {
        case .look: return "\(s.skin) · \(s.appearance)"
        case .sound: return s.mix ? "Fundido de \(Int(s.mixSeconds.rounded())) s · \(EQPreset.name(for: s.eq))" : "Sin fundido · \(EQPreset.name(for: s.eq))"
        case .timer: return r.sleepUntil.map { "Pausa a las " + $0.formatted(date: .omitted, time: .shortened) } ?? "Desactivado"
        case .dj: return s.dj ? "\(s.persona) · \(DJBoard.intervalName(s.interval))" : "DJ desactivado"
        case .voices: return DJBoard.voiceName(r.activeHost.voice)
        case .connection: return URLComponents(string: r.db.server.url)?.host ?? "Conectar un servidor"
        case .trips: return r.travelProgress ?? "Música y locuciones para el viaje"
        case .space: return "Música, caché y datos de Ondia"
        case .backup: return "Importar o exportar un archivo .ondia"
        case .support: return "Propinas voluntarias y banner"
        case .about:
            let info = Bundle.main.infoDictionary
            let version = info?["CFBundleShortVersionString"] as? String ?? ""
            let build = info?["CFBundleVersion"] as? String ?? ""
            return "Versión \(version) (\(build))"
        }
    }

    private func row(_ item: Destination) -> some View {
        HStack(spacing: item == .look ? 16 : 12) {
            if item == .look {
                Sleeve(song: Track.demos[1], image: Self.demoImage)
                    .frame(width: 64, height: 64)
                    .clipShape(RoundedRectangle(cornerRadius: min(12, skin.radius)))
                    .accessibilityHidden(true)
            } else {
                Image(systemName: item.symbol).frame(width: 24).foregroundStyle(skin.accent)
                    .accessibilityHidden(true)
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(item.rawValue)
                    .font(item == .look ? skin.heading(21) : .body.weight(.medium))
                    .foregroundStyle(skin.ink)
                Text(detail(item)).font(.subheadline).foregroundStyle(skin.muted).lineLimit(2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, item == .look ? 8 : 3)
        .accessibilityElement(children: .combine)
    }

    private static let demoImage: UIImage? = Bundle.main.url(forResource: "demo2", withExtension: "jpg")
        .flatMap { UIImage(contentsOfFile: $0.path)?.preparingThumbnail(of: CGSize(width: 180, height: 180)) }
}

extension View {
    func deskSurface() -> some View {
        scrollContentBackground(.hidden)
            .scrollDismissesKeyboard(.interactively)
            .ondiaScreen()
    }
}

private struct SleepTimerView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @State private var minutes = 30
    var body: some View {
        Form {
            if let date = r.sleepUntil {
                Section {
                    LabeledContent("Pausa a las") {
                        Text(date, style: .time).monospacedDigit()
                    }
                    Button("Cancelar temporizador", role: .destructive) { r.sleepUntil = nil }
                }.listRowBackground(skin.panel)
            }
            Section {
                Picker("Minutos", selection: $minutes) {
                    ForEach(1...180, id: \.self) { i in Text("\(i) min").tag(i) }
                }.pickerStyle(.wheel)
                Button(r.sleepUntil == nil ? "Iniciar temporizador" : "Cambiar temporizador") {
                    r.sleepUntil = Date().addingTimeInterval(TimeInterval(minutes * 60))
                }
            } header: {
                DeskHeading("Pausar la reproducción", 1)
            } footer: {
                Text("El temporizador se comprueba durante la reproducción de música.")
            }.listRowBackground(skin.panel)
        }.deskSurface().navigationTitle("Temporizador")
    }
}

private struct About: View {
    @Environment(\.skin) private var skin

    var body: some View {
        List {
            Section {
                Text("Los archivos importados se copian al dispositivo. El análisis del pulso, el volumen y el canto se ejecuta en local. Ondia no usa redes publicitarias ni analítica. El banner de la biblioteca es de Ondia y puedes quitarlo gratis. Apple tramita las propinas.")
                Text("El historial se guarda en el dispositivo y en la copia de seguridad. Las pantallas compartidas de Wrapped son imágenes sin audio.")
                Text("Al pedir listas al DJ, el guionista recibe títulos, artistas, géneros, etiquetas y personalidad. Traducir envía la letra al guionista. Radio Browser recibe los términos de búsqueda de emisoras. La emisora elegida recibe la conexión de audio.")
                Text("Si activas las letras, se consulta tu servidor y LRCLIB. Las API de voz reciben el guion y las de texto reciben también los datos musicales y la personalidad del DJ. Puedes eliminar las claves en Mi DJ.")
            } header: {
                DeskHeading("Tu música", 1)
            }.listRowBackground(skin.panel)
            Section {
                Text("Ondia · Swift y Rust · GPLv3. Las tres maquetas son instrumentales originales del proyecto.")
                document("Detector de voz", "VOCAL", "md")
                document("Licencia GPLv3", "GPL", "txt")
            } header: {
                DeskHeading("Créditos", 2)
            }.listRowBackground(skin.panel)
        }.deskSurface().navigationTitle("Privacidad y créditos")
    }

    @ViewBuilder private func document(_ title: String, _ name: String, _ ext: String) -> some View {
        if let file = Bundle.main.url(forResource: name, withExtension: ext) {
            NavigationLink(title) {
                ScrollView {
                    if let text = try? String(contentsOf: file, encoding: .utf8) {
                        Text(text).font(.footnote).padding().textSelection(.enabled)
                    }
                }.ondiaScreen().navigationTitle(title)
            }
        }
    }
}
