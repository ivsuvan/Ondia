// SPDX-License-Identifier: GPL-3.0-only
import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
#if canImport(Security)
import Security
import CryptoKit
#endif

/// El registro de OAuth está separado de las claves de API de Vault y del formato .ondia.
struct AIIdentity: Codable, Equatable, Sendable, Identifiable {
    let provider: String
    let client: String
    let subject: String
    let email: String
    var access = ""
    var refresh = ""
    var idToken = ""
    var scopes = [String]()
    var expires = Date.distantPast
    var id: String { provider + ":" + client + ":" + subject }
    var authorized: Bool { scopes.contains(provider == "chatgpt" ? "chatgpt.tokens.use.direct" : AILogin.googleScope) }
    var signedIn: Bool { !access.isEmpty }
    var label: String {
        let detail = provider == "chatgpt" ? client : subject
        return (email.isEmpty ? "Cuenta guardada" : email) + " · " + detail.suffix(6)
    }
    var summary: AIProfile {
        AIProfile(id:id,label:label,provider:provider,signedIn:signedIn,authorized:authorized)
    }
}

struct AIProfile: Identifiable, Sendable {
    let id: String
    let label: String
    let provider: String
    let signedIn: Bool
    let authorized: Bool
}

struct AILogin: Sendable {
    static let openAI = "https://auth.openai.com"
    static let resource = "https://api.openai.com/v1"
    static let googleScope = "https://www.googleapis.com/auth/cloud-platform"
    static let googleClient = Bundle.main.object(forInfoDictionaryKey:"OndiaGoogleClientID") as? String ?? ""
    static let project = Bundle.main.object(forInfoDictionaryKey:"OndiaGoogleProject") as? String ?? ""
    static var googleReady: Bool {
        googleClient.range(of:#"^[a-zA-Z0-9._-]+\.apps\.googleusercontent\.com$"#, options:.regularExpression) != nil
        && project.range(of:#"^[a-z][a-z0-9-]{4,28}[a-z0-9]$"#, options:.regularExpression) != nil
    }
    static var googleScheme: String { googleClient.split(separator:".").reversed().joined(separator:".") }
    static let expired = Notice("La sesión ha caducado o se ha revocado. Vuelve a conectar la cuenta.")
    static let invalid = Notice("No se pudo verificar el inicio de sesión. Vuelve a conectar la cuenta.")
    let provider: String
    let previous: AIProfile?
    let redirect: String
    let host: String
    let state: String
    let nonce: String
    let verifier: String
    let challenge: String
    let client: String
    let revision: Int
    var chat: Bool { provider == "chatgpt" }

    static func encoded(_ data: Data) -> String {
        data.base64EncodedString().replacingOccurrences(of:"+",with:"-")
            .replacingOccurrences(of:"/",with:"_").replacingOccurrences(of:"=",with:"")
    }

    static func decoded(_ s: String) throws -> Data {
        guard !s.isEmpty, s.utf8.count < 64*1024,
              let d = Data(base64Encoded:s.replacingOccurrences(of:"-",with:"+")
                    .replacingOccurrences(of:"_",with:"/") + String(repeating:"=",count:(4-s.utf8.count%4)%4)) else { throw invalid }
        return d
    }

    static func form(_ fields: [String:String]) -> String {
        let safe = CharacterSet(charactersIn:"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")
        return fields.keys.sorted().map {
            ($0.addingPercentEncoding(withAllowedCharacters:safe) ?? "") + "=" +
            (fields[$0]!.addingPercentEncoding(withAllowedCharacters:safe) ?? "")
        }.joined(separator:"&")
    }

    func authorization() throws -> URL {
        var fields = ["client_id":client,"redirect_uri":redirect,"state":state,"nonce":nonce,
                      "response_type":"code","code_challenge":challenge,"code_challenge_method":"S256"]
        if chat {
            fields["scope"] = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"
            fields["resource"] = Self.resource
            fields["ext_agent_host_id"] = host
            if previous == nil { fields["agent_name_hint"] = "Ondia" }
            else if previous?.authorized != true { fields["prompt"] = "consent" }
        } else {
            fields["scope"] = "openid email " + Self.googleScope
            fields["access_type"] = "offline"
            fields["prompt"] = "consent"
        }
        let base = chat ? Self.openAI+"/api/accounts/authorize" : "https://accounts.google.com/o/oauth2/v2/auth"
        guard let url = URL(string:base+"?"+Self.form(fields)) else { throw Self.invalid }
        return url
    }

    func exchange(_ url: URL) throws -> [String:String] {
        let base = URL(string:redirect)!
        guard url.scheme == base.scheme, url.host == base.host, url.port == base.port,
              url.path == base.path, url.user == nil, url.password == nil, url.fragment == nil,
              let items = URLComponents(url:url,resolvingAgainstBaseURL:false)?.queryItems else { throw Self.invalid }
        var values = [String:String]()
        for item in items {
            guard values[item.name] == nil else { throw Self.invalid }
            values[item.name] = item.value ?? ""
        }
        guard values["state"] == state else { throw Self.invalid }
        if values["error"] != nil { throw Notice("Se canceló el inicio de sesión o el permiso de uso.") }
        guard let code = values["code"], !code.isEmpty else { throw Self.invalid }
        let issued = values["client_id"] ?? client
        guard !issued.isEmpty, issued != "dynamic_agent_client",
              (chat && previous == nil) || issued == client else { throw Self.invalid }
        if let issuer = values["iss"], issuer != (chat ? Self.openAI : "https://accounts.google.com") { throw Self.invalid }
        var fields = ["client_id":issued,"grant_type":"authorization_code","code":code,
                      "code_verifier":verifier,"redirect_uri":redirect]
        if chat { fields["resource"] = Self.resource }
        return fields
    }

    static func claims(_ payload: [String:Any], issuer: String, client: String, nonce: String?, now: Date) throws -> (String,String) {
        let audience = payload["aud"] as? [String] ?? [payload["aud"] as? String ?? ""]
        let party = payload["azp"] as? String
        guard payload["iss"] as? String == issuer, audience.contains(client),
              (party == nil && audience.count == 1) || party == client,
              let exp = payload["exp"] as? Double, exp > now.timeIntervalSince1970,
              (payload["nbf"] as? Double ?? 0) <= now.timeIntervalSince1970 + 60,
              nonce == nil || payload["nonce"] as? String == nonce,
              let sub = payload["sub"] as? String, !sub.isEmpty else { throw invalid }
        return (sub, payload["email"] as? String ?? "")
    }
}

private struct AIRegistrations: Codable {
    var host = "urn:uuid:"+UUID().uuidString.lowercased()
    var entries: [AIIdentity] = []
    var selected: [String:String] = [:]
    static let address = (Bundle.main.bundleIdentifier ?? "es.ivsu.ondia")+".oauth"

    #if canImport(Security)
    static var query: [String:Any] {
        [kSecClass as String:kSecClassGenericPassword,kSecAttrService as String:address,
         kSecAttrAccount as String:"Cuentas"]
    }
    static func read() throws -> Self {
        var q = query
        q[kSecReturnData as String] = true
        var item: CFTypeRef?
        let status = SecItemCopyMatching(q as CFDictionary,&item)
        if status == errSecItemNotFound { return Self() }
        guard status == errSecSuccess, let d = item as? Data,
              let stored = try? JSONDecoder().decode(Self.self,from:d) else {
            throw Notice("Desbloquea el iPhone para acceder a las cuentas.")
        }
        return stored
    }
    func save() throws {
        let v = [kSecValueData as String:try JSONEncoder().encode(self),
                 kSecAttrAccessible as String:kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly] as [String:Any]
        var status = SecItemUpdate(Self.query as CFDictionary,v as CFDictionary)
        if status == errSecItemNotFound { status = SecItemAdd(Self.query.merging(v) { _,b in b } as CFDictionary,nil) }
        guard status == errSecSuccess else { throw Notice("No se pudo guardar la cuenta en el llavero.") }
    }
    #else
    static func read() throws -> Self { throw AILogin.invalid }
    func save() throws { throw AILogin.invalid }
    #endif
}

/// Solo un canje de refresh_token por cuenta, incluso mientras se prepara un viaje.
actor AIAccounts {
    static let shared = AIAccounts()
    private var revisions = [String:Int]()
    private var disconnecting = Set<String>()
    private var renewing = [String:Task<AIIdentity,Error>]()
    private let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForResource = 25
        c.urlCache = nil
        c.httpCookieStorage = nil
        return URLSession(configuration:c,delegate:NoRedirect(),delegateQueue:nil)
    }()
    func profiles(_ provider: String) throws -> ([AIProfile],String?) {
        let db = try AIRegistrations.read()
        return (db.entries.filter { $0.provider == provider }.map(\.summary),db.selected[provider])
    }
    func select(_ profile: AIProfile) throws {
        var db = try AIRegistrations.read()
        guard !disconnecting.contains(profile.id), db.entries.contains(where:{ $0.id == profile.id && $0.signedIn }) else { throw AILogin.invalid }
        db.selected[profile.provider] = profile.id
        try db.save()
        revisions[profile.provider,default:0] += 1
    }
    #if canImport(Security)
    func begin(_ provider: String, previous: AIProfile?, redirect: String) throws -> AILogin {
        guard provider == "chatgpt" || (provider == "google" && AILogin.googleReady) else { throw AILogin.invalid }
        let db = try AIRegistrations.read()
        try db.save()
        let existing = db.entries.first { $0.provider == provider && $0.id == previous?.id }
        if let previous, existing == nil || disconnecting.contains(previous.id) { throw AILogin.invalid }
        func random() throws -> String {
            var bytes = [UInt8](repeating:0,count:32)
            guard SecRandomCopyBytes(kSecRandomDefault,bytes.count,&bytes) == errSecSuccess else { throw AILogin.invalid }
            return AILogin.encoded(Data(bytes))
        }
        let verifier = try random()
        revisions[provider,default:0] += 1
        return try AILogin(provider:provider,previous:existing?.summary,redirect:redirect,host:db.host,
                           state:random(),nonce:random(),verifier:verifier,
                           challenge:AILogin.encoded(Data(SHA256.hash(data:Data(verifier.utf8)))),
                           client:existing?.client ?? (provider=="chatgpt" ? "dynamic_agent_client" : AILogin.googleClient),
                           revision:revisions[provider,default:0])
    }
    #endif

    func finish(_ attempt: AILogin, callback: URL) async throws -> AIProfile {
        let fields = try attempt.exchange(callback)
        let updated = try await token(fields, provider:attempt.provider,nonce:attempt.nonce,old:nil)
        try Task.checkCancellation()
        guard revisions[attempt.provider] == attempt.revision, !disconnecting.contains(updated.id),
              attempt.previous == nil || updated.id == attempt.previous?.id else { throw AILogin.invalid }
        var db = try AIRegistrations.read()
        db.entries.removeAll { $0.id == updated.id }
        db.entries.append(updated)
        db.selected[attempt.provider] = updated.id
        try db.save()
        revisions[attempt.provider,default:0] += 1
        return updated.summary
    }

    func access(_ provider: String) async throws -> String {
        guard provider == "chatgpt" || (provider == "google" && AILogin.googleReady) else { throw AILogin.invalid }
        let db = try AIRegistrations.read()
        guard let id = db.selected[provider], !disconnecting.contains(id), let current = db.entries.first(where:{ $0.id == id }), current.signedIn else {
            throw Notice("Conecta la cuenta en Mi DJ → Cuentas y consumo.")
        }
        guard provider != "google" || current.client == AILogin.googleClient else { throw AILogin.invalid }
        guard current.authorized else { throw Notice("La cuenta está conectada sin permiso para generar contenido.") }
        if current.expires > Date().addingTimeInterval(90) { return current.access }
        guard !current.refresh.isEmpty else { throw Notice("Vuelve a iniciar sesión para renovar el permiso.") }
        let renewal: Task<AIIdentity,Error>
        if let task = renewing[id] { renewal = task }
        else {
            renewal = Task { try await self.refresh(current) }
            renewing[id] = renewal
        }
        let saved = try await renewal.value
        try Task.checkCancellation()
        let after = try AIRegistrations.read()
        guard !disconnecting.contains(id), after.selected[provider] == id, after.entries.contains(saved), saved.authorized else { throw AILogin.invalid }
        return saved.access
    }

    /// Una respuesta tardía de otra cuenta nunca puede desautorizar la sesión actual.
    func requireAuthorization(_ provider: String, bearer: String?) {
        guard var db = try? AIRegistrations.read(), let id = db.selected[provider],
              !disconnecting.contains(id), let i = db.entries.firstIndex(where:{ $0.id == id }),
              bearer == "Bearer "+db.entries[i].access else { return }
        db.entries[i].scopes.removeAll()
        try? db.save()
    }

    private func refresh(_ current: AIIdentity) async throws -> AIIdentity {
        defer { renewing[current.id] = nil }
        var fields = ["client_id":current.client,"grant_type":"refresh_token","refresh_token":current.refresh]
        if current.provider == "chatgpt" { fields["resource"] = AILogin.resource }
        let updated: AIIdentity
        do { updated = try await token(fields,provider:current.provider,nonce:nil,old:current) }
        catch let err as Notice where err.id == AILogin.expired.id {
            requireAuthorization(current.provider,bearer:"Bearer "+current.access)
            throw err
        }
        var db = try AIRegistrations.read()
        guard !disconnecting.contains(current.id), let i = db.entries.firstIndex(of:current), updated.id == current.id else { throw AILogin.invalid }
        db.entries[i] = updated
        try db.save()
        return updated
    }

    func signOut(_ profile: AIProfile) async throws -> Bool {
        guard let old = try AIRegistrations.read().entries.first(where:{ $0.id == profile.id }) else { return true }
        guard disconnecting.insert(profile.id).inserted else { throw AILogin.invalid }
        defer { disconnecting.remove(profile.id) }
        revisions[profile.provider,default:0] += 1
        renewing[profile.id]?.cancel()
        let confirmed = await revoke(old)
        var db = try AIRegistrations.read()
        guard let i = db.entries.firstIndex(of:old) else { throw AILogin.invalid }
        db.entries[i] = AIIdentity(provider:old.provider,client:old.client,subject:old.subject,email:old.email)
        if db.selected[old.provider] == old.id { db.selected[old.provider] = nil }
        try db.save()
        return confirmed
    }

    private func revoke(_ old: AIIdentity) async -> Bool {
        let chat = old.provider == "chatgpt"
        let address = chat ? AILogin.openAI+"/api/accounts/oauth/revoke" : "https://oauth2.googleapis.com/revoke"
        var fields = ["token":old.refresh]
        if chat { fields["client_id"] = old.client; fields["token_type_hint"] = "refresh_token" }
        guard !old.refresh.isEmpty else { return false }
        for retry in 0...1 {
            if retry > 0 { try? await Task.sleep(nanoseconds:750_000_000) }
            if let (_,code) = try? await post(address,fields) {
                if code < 500 { return code == 200 }
            }
        }
        return false
    }

    private func post(_ address: String, _ fields: [String:String]) async throws -> (Data,Int) {
        var request = URLRequest(url:URL(string:address)!)
        request.httpMethod = "POST"
        request.setValue("application/x-www-form-urlencoded",forHTTPHeaderField:"Content-Type")
        request.httpBody = Data(AILogin.form(fields).utf8)
        let (body,response) = try await session.data(for:request)
        return (body,(response as? HTTPURLResponse)?.statusCode ?? 0)
    }

    private func token(_ fields: [String:String], provider: String, nonce: String?, old: AIIdentity?) async throws -> AIIdentity {
        let chat = provider == "chatgpt"
        let address = chat ? AILogin.openAI+"/api/accounts/oauth/token" : "https://oauth2.googleapis.com/token"
        let (data,code) = try await post(address,fields)
        if code == 400, let rejection = try? JSONSerialization.jsonObject(with:data) as? [String:Any],
           rejection["error"] as? String == "invalid_grant" { throw AILogin.expired }
        guard code == 200, data.count <= 256*1024,
              let raw = try JSONSerialization.jsonObject(with:data) as? [String:Any],
              let access = raw["access_token"] as? String, !access.isEmpty,
              (raw["token_type"] as? String)?.lowercased() == "bearer",
              let seconds = raw["expires_in"] as? Double, seconds > 0, let client = fields["client_id"] else {
            throw Notice("Sesión no válida. Vuelve a conectar la cuenta en Mi DJ.")
        }
        var account: AIIdentity
        if let id = raw["id_token"] as? String {
            let (subject,email) = try await verify(id,chat:chat,client:client,nonce:nonce)
            account = AIIdentity(provider:provider,client:client,subject:subject,email:email)
            account.idToken = id
        } else if let old { account = old }
        else { throw AILogin.invalid }
        if let granted = raw["scope"] as? String {
            account.scopes = granted.split(separator:" ").map(String.init)
        } else { account.scopes = old?.scopes ?? [] }
        account.access = access
        account.refresh = raw["refresh_token"] as? String ?? old?.refresh ?? ""
        account.expires = Date().addingTimeInterval(seconds)
        return account
    }

    private func verify(_ jwt: String, chat: Bool, client: String, nonce: String?) async throws -> (String,String) {
        #if canImport(Security)
        let parts = jwt.components(separatedBy:".")
        guard parts.count == 3, let header = try JSONSerialization.jsonObject(with:AILogin.decoded(parts[0])) as? [String:Any],
              header["alg"] as? String == "RS256", let kid = header["kid"] as? String, !kid.isEmpty else { throw AILogin.invalid }
        let issuer = chat ? AILogin.openAI : "https://accounts.google.com"
        let url = chat ? issuer+"/.well-known/jwks.json" : "https://www.googleapis.com/oauth2/v3/certs"
        let (data,response) = try await session.data(from:URL(string:url)!)
        guard (response as? HTTPURLResponse)?.statusCode == 200, data.count < 512*1024,
              let keys = try JSONSerialization.jsonObject(with:data) as? [String:Any],
              let jwk = (keys["keys"] as? [[String:Any]])?.first(where: { $0["kid"] as? String == kid }),
              jwk["kty"] as? String == "RSA", let modulus = jwk["n"] as? String, let exponent = jwk["e"] as? String
        else { throw AILogin.invalid }

        // Security acepta una clave pública RSA PKCS#1. La firma siempre la verifica el sistema.
        func element(_ tag: UInt8, _ body: Data) -> Data {
            var data = Data([tag])
            let n = body.count
            if n < 128 { data.append(UInt8(n)) }
            else if n < 256 { data.append(contentsOf:[0x81,UInt8(n)]) }
            else { data.append(contentsOf:[0x82,UInt8(n>>8),UInt8(n&0xff)]) }
            data.append(body)
            return data
        }
        let n = try AILogin.decoded(modulus), e = try AILogin.decoded(exponent)
        guard (256...1024).contains(n.count), (1...8).contains(e.count) else { throw AILogin.invalid }
        func integer(_ value: Data) -> Data {
            element(2,value[value.startIndex] >= 128 ? Data([0])+value : value)
        }
        let der = element(0x30,integer(n)+integer(e))
        let attributes: [String:Any] = [kSecAttrKeyType as String:kSecAttrKeyTypeRSA,kSecAttrKeyClass as String:kSecAttrKeyClassPublic]
        let signature = try AILogin.decoded(parts[2])
        let signingInput = Data((parts[0]+"."+parts[1]).utf8)
        guard let key = SecKeyCreateWithData(der as CFData,attributes as CFDictionary,nil),
              SecKeyVerifySignature(key,.rsaSignatureMessagePKCS1v15SHA256,signingInput as CFData,signature as CFData,nil),
              let claims = try JSONSerialization.jsonObject(with:AILogin.decoded(parts[1])) as? [String:Any] else { throw AILogin.invalid }
        return try AILogin.claims(claims,issuer:issuer,client:client,nonce:nonce,now:Date())
        #else
        throw AILogin.invalid
        #endif
    }
}
