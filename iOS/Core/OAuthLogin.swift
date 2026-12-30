// SPDX-License-Identifier: GPL-3.0-only
import Foundation

extension AILogin {
    /// Se responde únicamente al callback del puerto y del intento que están activos.
    func loopback(_ head: String) throws -> URL {
        let lines = head.components(separatedBy:"\r\n")
        let path = lines[0].split(separator:" ")
        let hosts = lines.dropFirst().filter { $0.lowercased().hasPrefix("host:") }
        guard chat, let port = URL(string:redirect)?.port,
              path.count == 3, path[0] == "GET", path[1].hasPrefix("/auth/callback?"),
              path[2] == "HTTP/1.1", hosts.count == 1,
              hosts[0].dropFirst(5).trimmingCharacters(in:.whitespaces) == "127.0.0.1:\(port)",
              let url = URL(string:"http://127.0.0.1:\(port)"+path[1]),
              let parameters = URLComponents(url:url,resolvingAgainstBaseURL:false)?.queryItems,
              parameters.filter({$0.name == "state"}).map(\.value) == [state] else { throw Self.invalid }
        return url
    }
}

#if os(iOS)
import SwiftUI
import Network
import SafariServices
import AuthenticationServices

struct AIBrowser: UIViewControllerRepresentable, Identifiable {
    let url: URL
    let id = UUID()
    func makeUIViewController(context: Context) -> SFSafariViewController { SFSafariViewController(url:url) }
    func updateUIViewController(_ controller: SFSafariViewController, context: Context) {}
}

/// Safari gestiona las credenciales. Mientras está abierto el sistema no suspende el listener local.
@MainActor final class OAuthLogin: NSObject, ObservableObject, ASWebAuthenticationPresentationContextProviding {
    @Published var browser: AIBrowser?
    @Published private(set) var busy = false
    @Published private(set) var message = ""
    @Published private(set) var finished = 0

    private var web: ASWebAuthenticationSession?
    private var listener: NWListener?
    private var clients = [NWConnection]()
    private var pending: AILogin?
    private var task: Task<Void,Never>?
    private var timeout: Task<Void,Never>?
    private var turn = UUID()

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive }?.keyWindow ?? UIWindow()
    }

    func connect(_ provider: String, previous: AIProfile? = nil) {
        cancel()
        busy = true
        message = ""
        let id = turn
        timeout = Task { [weak self] in
            try? await Task.sleep(nanoseconds:240_000_000_000)
            guard !Task.isCancelled, self?.turn == id else { return }
            self?.cancel("Ha caducado el intento de conexión.")
        }
        if provider == "google" {
            begin(provider,previous:previous,redirect:AILogin.googleScheme+":/oauth2redirect")
            return
        }
        do {
            let parameters = NWParameters.tcp
            parameters.requiredInterfaceType = .loopback
            parameters.requiredLocalEndpoint = .hostPort(host:.ipv4(IPv4Address("127.0.0.1")!),port:.any)
            let server = try NWListener(using:parameters)
            listener = server
            server.stateUpdateHandler = { [weak self] state in
                Task { @MainActor in
                    guard let self, self.turn == id, let server = self.listener else { return }
                    switch state {
                    case .ready:
                        guard let port = server.port else { self.cancel("No hay un puerto disponible."); return }
                        self.begin(provider,previous:previous,redirect:"http://127.0.0.1:\(port.rawValue)/auth/callback")
                    case .failed: self.cancel("No se pudo abrir la conexión de retorno.")
                    default: break
                    }
                }
            }
            server.newConnectionHandler = { [weak self] connection in
                Task { @MainActor in
                    guard let self, self.turn == id, self.pending != nil, self.clients.count < 8 else {
                        connection.cancel()
                        return
                    }
                    self.clients.append(connection)
                    connection.start(queue:.main)
                    self.read(connection,head:Data())
                    DispatchQueue.main.asyncAfter(deadline:.now()+6) { [weak self] in self?.close(connection) }
                }
            }
            server.start(queue:.main)
        } catch { cancel("No se pudo abrir la conexión de retorno.") }
    }

    private func begin(_ provider: String,previous: AIProfile?,redirect: String) {
        let id = turn
        task = Task {
            do {
                let attempt = try await AIAccounts.shared.begin(provider,previous:previous,redirect:redirect)
                guard turn == id else { return }
                let url = try attempt.authorization()
                pending = attempt
                if attempt.chat { browser = AIBrowser(url:url); return }
                let agent = ASWebAuthenticationSession(url:url,callbackURLScheme:AILogin.googleScheme) { [weak self] url,_ in
                    Task { @MainActor in
                        guard let self, self.turn == id else { return }
                        guard let url else { self.cancel("Se canceló el inicio de sesión."); return }
                        self.complete(url)
                    }
                }
                web = agent
                agent.presentationContextProvider = self
                if !agent.start() { cancel("No se pudo abrir el inicio de sesión.") }
            } catch { if turn == id { cancel(error.localizedDescription) } }
        }
    }

    private func read(_ connection: NWConnection,head: Data) {
        connection.receive(minimumIncompleteLength:1,maximumLength:4096) { [weak self] data,_,done,error in
            Task { @MainActor in
                guard let self, self.clients.contains(where:{ $0 === connection }),
                      let data, error == nil, !data.isEmpty, head.count+data.count <= 16384,
                      let attempt = self.pending else { connection.cancel(); return }
                let bytes = head+data
                let head = String(decoding:bytes,as:UTF8.self)
                guard head.contains("\r\n\r\n") else {
                    if done { self.close(connection) } else { self.read(connection,head:bytes) }
                    return
                }
                let url = try? attempt.loopback(head)
                let ok = url != nil
                let status = ok ? "200 OK" : "400 Bad Request"
                let body = ok ? "Vuelve a Ondia para terminar." : "Solicitud no válida."
                let reply = "HTTP/1.1 \(status)\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: \(body.utf8.count)\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n\(body)"
                connection.send(content:Data(reply.utf8),completion:.contentProcessed { [weak self] _ in
                    Task { @MainActor in self?.close(connection) }
                })
                if let url { self.complete(url) }
            }
        }
    }
    private func close(_ connection: NWConnection) {
        connection.cancel()
        clients.removeAll { $0 === connection }
    }
    private func complete(_ callback: URL) {
        guard let attempt = pending else { return }
        let id = turn
        pending = nil
        browser = nil
        listener?.cancel()
        listener = nil
        task = Task {
            do {
                let profile = try await AIAccounts.shared.finish(attempt,callback:callback)
                guard id == turn else { return }
                await AIMeter.shared.clearReport(profile.provider)
                guard id == turn else { return }
                cancel(profile.authorized ? "Cuenta conectada." : "Cuenta conectada sin permiso de generación.")
                finished += 1
            } catch { if id == turn { cancel((error as? Notice)?.text ?? "No se pudo validar la conexión.") } }
        }
    }
    func dismissed() {
        if pending != nil { cancel("Se canceló el inicio de sesión.") }
    }
    func cancel(_ reason: String = "") {
        turn = UUID()
        pending = nil
        task?.cancel()
        task = nil
        timeout?.cancel()
        timeout = nil
        web?.cancel()
        web = nil
        listener?.cancel()
        listener = nil
        clients.forEach { $0.cancel() }
        clients.removeAll()
        browser = nil
        busy = false
        message = reason
    }
}
#endif
