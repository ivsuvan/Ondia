// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI
import UniformTypeIdentifiers

struct HistorySyncView: View {
    @EnvironmentObject private var radio: Radio
    @ObservedObject private var sync = HistorySync.shared
    @State private var password = ""
    @State private var confirmation = ""
    @State private var picker = false
    @State private var pickerError = false

    private var valid: Bool { (8...1024).contains(password.utf16.count) && password.utf8.elementsEqual(confirmation.utf8) }

    var body: some View {
        Form {
            Section {
                Label("Historial compartido",systemImage:"icloud")
                    .font(.headline)
                Text("Elige la misma carpeta de iCloud Drive y la misma contraseña en tus dispositivos. Ondia reúne las escuchas sin duplicarlas.")
                Text("Solo se comparten los datos de escucha cifrados. Tu música, ajustes y claves de servicios se quedan en este dispositivo.")
                    .foregroundStyle(.secondary)
            }
            if sync.busy {
                Section { ProgressView("Comprobando el historial…") }
            }
            if let error = sync.errorText {
                Section {
                    Label(error,systemImage:"exclamationmark.triangle")
                    if !sync.loaded {
                        Button("Volver a intentar") { Task { await sync.load() } }
                        Button("Desconectar carpeta",role:.destructive) { Task { await sync.disconnect() } }
                    }
                }.disabled(sync.busy)
            }
            if let folder = sync.folder {
                Section {
                    LabeledContent("Carpeta",value:folder)
                    if let date = sync.lastSync {
                        LabeledContent("Última sincronización",value:date.formatted(date:.abbreviated,time:.shortened))
                    }
                    Button("Sincronizar ahora",systemImage:"arrow.triangle.2.circlepath") {
                        Task { await sync.sync(radio) }
                    }
                    Button("Desconectar carpeta",role:.destructive) { Task { await sync.disconnect() } }
                } footer: {
                    Text("Se sincroniza al abrir Ondia y cada dos minutos mientras la app está en primer plano. Al desconectar se conservan el historial local y los archivos de la carpeta.")
                }.disabled(sync.busy)
            } else if sync.loaded {
                Section {
                    SecureField("Contraseña",text:$password).textContentType(.password)
                    SecureField("Repite la contraseña",text:$confirmation).textContentType(.password)
                    if !confirmation.isEmpty && !password.utf8.elementsEqual(confirmation.utf8) {
                        Text("Las contraseñas no coinciden.").font(.footnote)
                    }
                    Button("Elegir carpeta y sincronizar",systemImage:"folder.badge.plus") {
                        pickerError = false
                        picker = true
                    }.disabled(!valid)
                    if pickerError { Text("No se pudo abrir la carpeta. Inténtalo de nuevo desde Archivos.") }
                } header: {
                    Text("Conectar una carpeta")
                } footer: {
                    Text("Usa al menos 8 caracteres. La contraseña y el permiso de acceso se guardan en el llavero de este dispositivo. Elige una carpeta dedicada en Archivos. Al conectarla se combinarán las escuchas y se guardará una copia cifrada.")
                }.disabled(sync.busy)
            }
        }
        .deskSurface()
        .navigationTitle("Sincronizar escuchas")
        .task { await sync.load() }
        .fileImporter(isPresented:$picker,allowedContentTypes:[.folder]) { result in
            switch result {
            case .success(let folder):
                let phrase = password
                password = ""
                confirmation = ""
                Task { await sync.sync(radio,selection:folder,password:phrase) }
            case .failure:
                pickerError = true
            }
        }
    }
}
