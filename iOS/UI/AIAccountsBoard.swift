// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct AIAccountsBoard: View {
    @Environment(\.skin) private var skin
    @EnvironmentObject private var r: Radio
    @Binding var draft: Settings
    @State private var summary = [String:String]()

    var body: some View {
        Form {
            Section {
                ForEach(AIDJ.providers,id:\.self) { id in
                    NavigationLink {
                        AIProviderPanel(id:id,draft:$draft)
                    } label: {
                        VStack(alignment:.leading,spacing:6) {
                            HStack {
                                Text(AIDJ.names[id] ?? id).font(.headline)
                                Spacer()
                                if draft.writer == id { Image(systemName:"text.quote").accessibilityLabel("Guionista elegido") }
                                if draft.voice == id { Image(systemName:"mic.fill").accessibilityLabel("Voz elegida") }
                            }
                            Text(AIProviderPanel.roles(id)).font(.subheadline)
                            Text(summary[id] ?? "Consultar acceso").foregroundStyle(skin.muted).font(.footnote.monospacedDigit())
                        }.padding(.vertical,4)
                    }
                }
            } header: {
                DeskHeading("Proveedores",1)
            } footer: {
                Text("Elige por separado quién escribe y quién habla. Vuelve a Mi DJ para elegir la voz, permitir el uso de servicios externos y guardar. Las claves y los inicios de sesión se gestionan al momento.")
            }.listRowBackground(skin.panel)
        }
        .deskSurface()
        .navigationTitle("Cuentas y consumo")
        .task {
            for id in AIDJ.providers {
                let info: String
                if AIDJ.oauth(id) {
                    let result = try? await AIAccounts.shared.profiles(id)
                    let selected = result?.0.first { $0.id == result?.1 }
                    info = selected == nil ? "Sin sesión" : selected?.authorized == true ? "Conectada" : "Falta permiso"
                } else { info = (r.keys[id] ?? "").isEmpty ? "Sin clave" : "Clave guardada" }
                let usage = await AIMeter.shared.snapshot(id)
                summary[id] = "\(info) · \(usage.used) solicitudes hoy"
            }
        }
    }
}

struct AIProviderPanel: View {
    @Environment(\.skin) private var skin
    @EnvironmentObject private var r: Radio
    @StateObject private var login = OAuthLogin()
    let id: String
    @Binding var draft: Settings
    @State private var key = ""
    @State private var remove = false
    @State private var checking = false
    @State private var status = ""
    @State private var profiles = [AIProfile]()
    @State private var selected: String?
    @State private var models = [VoiceChoice]()
    @State private var usage = AIUsage()
    @State private var welcome = false
    @AppStorage("ai.chatgpt.welcome") private var welcomed = false

    static func roles(_ id: String) -> String {
        switch id {
        case "chatgpt": return "Solo guion · plan ChatGPT"
        case "google","gemini": return "Guion y voz · \(AIDJ.geminiVoices.count) voces"
        case "grok": return "Guion y voz · \(AIDJ.grokVoices.count) voces"
        default: return "Guion y voz · \(AIDJ.openVoices.count) voces"
        }
    }
    private var dashboard: String {
        switch id {
        case "chatgpt": return "https://chatgpt.com/settings/usage"
        case "google","gemini": return "https://aistudio.google.com/usage"
        case "grok": return "https://console.x.ai/"
        default: return "https://platform.openai.com/usage"
        }
    }
    private var setup: String {
        switch id {
        case "gemini": return "https://aistudio.google.com/apikey"
        case "grok": return "https://console.x.ai/"
        default: return "https://platform.openai.com/api-keys"
        }
    }
    private var terms: String {
        switch id {
        case "chatgpt": return "Los guiones, las listas y las traducciones usan el cupo o los créditos disponibles de tu plan de ChatGPT. Elige Apple u otro proveedor para la voz."
        case "google": return "Autoriza Gemini con tu cuenta de Google Cloud en el proyecto \(AILogin.project). Requiere permiso de uso de servicios en el proyecto y puede generar gastos en él."
        case "gemini": return "Puedes entrar con Google en AI Studio para obtener una clave. La API de Gemini tiene su propia cuota y facturación."
        case "grok": return "Entra en la consola de xAI y crea una clave con permisos de texto y voz. La facturación de la API es independiente de tu suscripción de Grok."
        default: return "Texto y voz Realtime se facturan a tu proyecto de API. Solo el acceso de ChatGPT utiliza tu plan de ChatGPT."
        }
    }
    private var hasKey: Bool { !(r.keys[id] ?? "").isEmpty }
    private var authorized: Bool {
        if AIDJ.oauth(id) { return profiles.contains { $0.id == selected && $0.signedIn && $0.authorized } }
        return hasKey
    }

    var body: some View {
        Form {
            access
            capabilities
            consumption
        }.deskSurface()
        .navigationTitle(AIDJ.names[id] ?? id)
        .sheet(item:$login.browser,onDismiss:{ login.dismissed() }) { browser in browser.ignoresSafeArea() }
        .alert("Ya puedes usar tu plan de ChatGPT",isPresented:$welcome) {
            Button("Entendido") { welcomed = true }
        } message: {
            Text("Al elegir ChatGPT, las solicitudes compatibles de Ondia consumirán tu plan. Puedes gestionar el uso y los límites en los ajustes de ChatGPT.")
        }
        .confirmationDialog("¿Borrar la clave del llavero?",isPresented:$remove,titleVisibility:.visible) {
            Button("Borrar clave",role:.destructive) { save(nil) }
            Button("Cancelar",role:.cancel) {}
        }
        .task { await reload() }
        .refreshable { await reload() }
        .onChange(of:login.finished) { _,_ in
            Task {
                await changed()
                if id == "chatgpt", authorized, !welcomed { welcome = true }
            }
        }
        .onDisappear { if login.browser == nil { login.cancel() } }
    }

    private var access: some View {
        Section {
            Text(terms).font(.subheadline)
            if AIDJ.oauth(id) {
                ForEach(profiles) { profile in account(profile) }
                if login.busy {
                    Button("Cancelar conexión") { login.cancel() }
                } else {
                    Button(id == "chatgpt" ? "Continuar con ChatGPT" : "Iniciar sesión con Google") {
                        status = ""
                        login.connect(id)
                    }.disabled(checking)
                }
                if !login.message.isEmpty { Text(login.message).font(.footnote) }
            } else {
                Link("Obtener una clave",destination:URL(string:setup)!)
                SecureField(hasKey ? "Clave guardada · cambiar" : "Clave de API",text:$key)
                    .autocorrectionDisabled().textInputAutocapitalization(.never)
                if !key.isEmpty {
                    Button("Guardar clave en el llavero") { save(key.trimmingCharacters(in:.whitespacesAndNewlines)) }
                } else if hasKey {
                    Button("Borrar clave",role:.destructive) { remove = true }
                }
            }
            if checking { ProgressView() }
            else {
                Button("Comprobar acceso al catálogo") { check() }
                    .disabled(!authorized || login.busy || !key.isEmpty)
            }
            if !status.isEmpty { Text(status).font(.footnote).foregroundStyle(skin.ink) }
        } header: {
            DeskHeading("Acceso",1)
        } footer: {
            Text("La comprobación consulta los modelos disponibles sin generar texto ni audio. Cada modelo puede exigir permisos adicionales. Las sesiones quedan en este dispositivo. Las claves de API entran en la copia cifrada de Ondia.")
        }.listRowBackground(skin.panel)
    }

    @ViewBuilder private func account(_ profile: AIProfile) -> some View {
        VStack(alignment:.leading,spacing:5) {
            Text(profile.label).font(.headline)
            Text(!profile.signedIn ? "Sesión cerrada" : !profile.authorized ? "Falta permiso" :
                    profile.id == selected ? "Conectada · en uso" : "Conectada").font(.caption).foregroundStyle(skin.muted)
        }
        Group {
            if profile.signedIn && profile.authorized && profile.id != selected {
                Button("Usar esta cuenta") {
                    Task {
                        do {
                            try await AIAccounts.shared.select(profile)
                            await AIMeter.shared.clearReport(id)
                            await changed()
                        } catch { status = error.localizedDescription }
                    }
                }
            }
            Button(profile.signedIn ? "Volver a autorizar" : "Volver a entrar") {
                status = ""
                login.connect(id,previous:profile)
            }
            if profile.signedIn {
                Button("Cerrar sesión",role:.destructive) {
                    checking = true
                    Task {
                        defer { checking = false }
                        do {
                            let revoked = try await AIAccounts.shared.signOut(profile)
                            await changed()
                            status = revoked ? "Sesión cerrada." : "Se retiró el acceso de este dispositivo. Revisa la revocación en la cuenta del proveedor."
                        } catch { status = error.localizedDescription }
                    }
                }
            }
        }.disabled(checking || login.busy)
    }

    private var capabilities: some View {
        Section {
            Toggle("Guion, listas y traducción",isOn:Binding(get:{ draft.writer == id },set:{ draft.writer = $0 ? id : "local" }))
            if id != "chatgpt" {
                Toggle("Voz del DJ",isOn:Binding(get:{ draft.voice == id },set:{ draft.voice = $0 ? id : "apple" }))
            } else if !models.isEmpty {
                Picker("Modelo",selection:Binding(get:{draft.chatModel ?? ""},set:{draft.chatModel = $0.isEmpty ? nil : $0})) {
                    Text("Primero disponible").tag("")
                    ForEach(models) { model in Text(model.name).tag(model.id) }
                    if let id = draft.chatModel, !models.contains(where:{ $0.id == id }) {
                        Text("\(id) · no disponible").tag(id)
                    }
                }
            }
        } header: {
            Text(Self.roles(id))
        } footer: {
            Text("Cada función admite un proveedor. Vuelve a Mi DJ y guarda los cambios para activarlos.")
        }.listRowBackground(skin.panel)
    }

    private var consumption: some View {
        Section {
            Link("Gestionar uso en el proveedor",destination:URL(string:dashboard)!)
            if usage.paused || (usage.retry ?? .distantPast) > Date() {
                if let until = usage.retry, until > Date() {
                    Text("En pausa hasta \(until.formatted(date:.abbreviated,time:.shortened)).")
                } else {
                    Text("El proveedor ha marcado un límite. Comprueba tu cuota antes de reanudar.")
                    Button("Reanudar solicitudes") {
                        Task { await AIMeter.shared.resume(id); await reload(); r.updateCue() }
                    }
                }
            }
            LabeledContent("Solicitudes de texto",value:String(usage.scripts))
            if id != "chatgpt" { LabeledContent("Solicitudes de voz",value:String(usage.voices)) }
            LabeledContent("Errores",value:String(usage.failures))
            if usage.measured > 0 {
                LabeledContent("Tokens en \(usage.measured) respuestas",value:String(usage.tokens))
            }
            if let date = usage.observed {
                Text("Último dato del proveedor · \(date.formatted(date:.abbreviated,time:.shortened))").font(.footnote)
                if let n = usage.requestsLeft {
                    LabeledContent("Solicitudes restantes",value:usage.requestsLimit.map { "\(n) de \($0)" } ?? String(n))
                }
                if let n = usage.tokensLeft { LabeledContent("Tokens restantes",value:String(n)) }
            }
            if draft.writer == id && (draft.scriptVariety ?? "auto") == "auto" {
                LabeledContent("Variedad automática",value:ScriptVariety.auto.effective(usage).label)
            }
            if usage.limit > 0 {
                ProgressView(value:Double(min(usage.used,usage.limit)),total:Double(usage.limit)) {
                    Text("\(usage.used) de \(usage.limit) solicitudes")
                }
            }
            Picker("Tope diario en Ondia",selection:Binding(get:{ usage.limit },set:{ n in
                usage.limit = n
                Task { await AIMeter.shared.limit(id,n) }
            })) {
                Text("Sin tope").tag(0)
                ForEach([1,5,10,20,50,100,200,500,1000],id:\.self) { n in Text(String(n)).tag(n) }
            }
            Button("Actualizar cifras") { Task { await reload() } }
        } header: {
            DeskHeading("Hoy en este dispositivo",2)
        } footer: {
            Text("El tope local suma intentos de texto y voz de todas las cuentas de este acceso. Se reinicia a medianoche. Las cifras restantes solo aparecen si el servicio las comunica y pueden corresponder a una ventana breve de uso.")
        }.listRowBackground(skin.panel)
    }

    private func reload() async {
        if AIDJ.oauth(id) {
            do { (profiles,selected) = try await AIAccounts.shared.profiles(id) }
            catch { status = error.localizedDescription }
        }
        usage = await AIMeter.shared.snapshot(id)
    }
    private func changed() async {
        status = ""
        models = []
        await r.host.resetScripts()
        if id == "chatgpt" { draft.chatModel = nil }
        await reload()
        r.updateCue()
    }
    private func save(_ value: String?) {
        if let value, value.isEmpty || value.utf8.count > 2048 || !value.utf8.allSatisfy({ (33...126).contains($0) }) {
            status = "Comprueba la clave antes de guardarla."
            return
        }
        do {
            var keys = r.keys
            keys[id] = value
            try r.storeKeys(keys)
            key = ""
            status = value == nil ? "Clave eliminada." : "Clave guardada."
            Task { await AIMeter.shared.clearReport(id); await reload() }
        } catch { status = error.localizedDescription }
    }
    private func check() {
        checking = true
        status = ""
        Task {
            defer { checking = false }
            do {
                models = try await r.host.verifyAI(id,keys:r.keys)
                status = "Catálogo accesible · \(models.count) modelos recibidos."
            } catch { status = error.localizedDescription }
            await reload()
        }
    }
}
