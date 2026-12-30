// SPDX-License-Identifier: GPL-3.0-only
import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// URLProtocol captura todo el tráfico de esta sesión. No se conectan cuentas ni se consume cuota.
private final class Fixtures: URLProtocol {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}
    override func startLoading() {
        let url = request.url!
        let status: Int
        let body: Data
        if url.host == "generativelanguage.googleapis.com" {
            precondition(request.value(forHTTPHeaderField:"x-goog-api-key") == "ai-fixture")
            precondition(request.value(forHTTPHeaderField:"Authorization") == nil && url.query == nil)
            status = 200
            if url.path == "/v1beta/models" {
                body = Data(#"{"models":[{"name":"models/gemini-3.8-flash"}]}"#.utf8)
            } else {
                precondition(url.path == "/v1beta/interactions" && request.httpMethod == "POST")
                body = Data(#"{"steps":[{"type":"model_output","content":[{"type":"text","text":"{\"lines\":[\"Sol\"]}"}]}],"usage":{"total_tokens":25}}"#.utf8)
            }
        } else {
            precondition(url.host == "api.grok.com")
            precondition(request.value(forHTTPHeaderField:"Authorization") == "Bearer grok-fixture")
            precondition(request.value(forHTTPHeaderField:"x-goog-api-key") == nil)
            if url.path == "/v1/tts" {
                body = Data([73,68,51,0,0,0])
                status = 200
            } else if url.path == "/v1/responses" {
                status = 200
                body = Data(#"{"output":[{"type":"message","content":[{"type":"output_text","text":"Vamos con el siguiente disco."}]}],"usage":{"total_tokens":31}}"#.utf8)
            } else {
                precondition(url.path == "/v1/models")
                status = 429
                body = Data("{}".utf8)
            }
        }
        let headers = status == 429 ? ["Retry-After":"120"] : ["x-ratelimit-remaining-requests":"12","x-ratelimit-limit-requests":"40"]
        let response = HTTPURLResponse(url:url,statusCode:status,httpVersion:"HTTP/1.1",headerFields:headers)!
        client?.urlProtocol(self,didReceive:response,cacheStoragePolicy:.notAllowed)
        client?.urlProtocol(self,didLoad:body)
        client?.urlProtocolDidFinishLoading(self)
    }
}

@main struct AIAccountsTests {
    static func main() async throws {
        try oauth()
        try providers()
        try realtime()
        try backup()
        try policy()
        try await integration()
        print("Cuentas OK · OAuth, modelos, guion, traducción, voz, cuotas, variedad y copias")
    }
    static func oauth() throws {
        let attempt = AILogin(provider:"chatgpt",previous:nil,redirect:"http://127.0.0.1:1888/auth/callback",
            host:"urn:uuid:demo",state:"abc",nonce:"test",verifier:"private",challenge:"proof",
            client:"dynamic_agent_client",revision:0)
        let url = try attempt.authorization()
        precondition(url.host == "auth.openai.com" && url.absoluteString.contains("S256") && !url.absoluteString.contains("private"))
        let head = "GET /auth/callback?state=abc&code=c%2B1&client_id=client HTTP/1.1\r\nHost: 127.0.0.1:1888\r\n\r\n"
        let callback = try attempt.loopback(head)
        let fields = try attempt.exchange(callback)
        precondition(fields["code"] == "c+1" && fields["client_id"] == "client" && fields["code_verifier"] == "private")
        for (old,new) in [("abc","xyz"),("abc","abc&state=abc"),("1888","1889"),("Host","other"),("/auth","/else")] {
            precondition((try? attempt.loopback(head.replacingOccurrences(of:old,with:new))) == nil)
        }
        let duplicate = URL(string:callback.absoluteString+"&code=otro")!
        precondition((try? attempt.exchange(duplicate)) == nil)
        var claims: [String:Any] = ["iss":AILogin.openAI,"sub":"1","aud":"client","nonce":"test","exp":Date().timeIntervalSince1970+45]
        let (subject,_) = try AILogin.claims(claims,issuer:AILogin.openAI,client:"client",nonce:"test",now:Date())
        precondition(subject == "1")
        for key in ["aud","iss","exp","sub","nonce"] {
            var broken = claims
            broken.removeValue(forKey:key)
            precondition((try? AILogin.claims(broken,issuer:AILogin.openAI,client:"client",nonce:"test",now:Date())) == nil)
        }
        claims["azp"] = "alien"
        precondition((try? AILogin.claims(claims,issuer:AILogin.openAI,client:"client",nonce:"test",now:Date())) == nil)
        var account = AIIdentity(provider:"chatgpt",client:"client",subject:"1",email:"")
        account.scopes = ["openid","email"]
        precondition(!account.authorized)
        account.scopes.append("chatgpt.tokens.use.direct")
        precondition(account.authorized)
    }
    static func providers() throws {
        let models = try AIDJ.catalog(["models":[["slug":"one","visibility":"list"],["slug":"two","visibility":"hidden"]]],"chatgpt")
        precondition(models.map(\.id) == ["one"])
        var s = Settings()
        s.writer = "chatgpt"
        let body = try AIDJ.script("Guion","Tema",s,model:"one")
        precondition(body["stream"] as? Bool == true && body["store"] as? Bool == false && body["model"] as? String == "one")
        s.voice = "chatgpt"
        precondition((try? AIDJ.narration("Texto",s)) == nil)
        let start = #"data: {"type":"response.output_text.delta","delta":"Hola"}"# + "\r\n\r\n"
        let end = #"data: {"type":"response.completed","response":{"status":"completed"}}"#
        precondition((try? AIDJ.stream(Data(start.utf8))) == nil)
        let reply = try AIDJ.stream(Data((start+end).utf8))
        precondition(reply["text"] as? String == "Hola")
        let blocked = #"data: {"type":"response.failed","response":{"error":{"code":"subscription_sharing_usage_limit_exceeded"}}}"#
        do { _ = try AIDJ.stream(Data(blocked.utf8)); preconditionFailure() }
        catch let issue as Notice { precondition(issue.id == AIDJ.quota.id) }
        precondition(Set(AIDJ.geminiVoices).count == 30 && Set(AIDJ.grokVoices).count == 28 && Set(AIDJ.openVoices).count == 10)
        s.voice = "gemini"
        s.geminiVoice = "Sulafat"
        let voice = try AIDJ.narration("Prueba",s)
        let config = voice["generation_config"] as! [String:[[String:String]]]
        precondition(config["speech_config"]?.first?["voice"] == "Sulafat")
        let audio = try AIDJ.content(["steps":[["type":"model_output","content":[["type":"audio","data":"test"]]]]],"gemini","audio")
        precondition(audio == "test")
        s.voice = "grok"
        s.grokVoice = "luna"
        let tts = try AIDJ.narration("Prueba",s)
        precondition(tts["voice_id"] as? String == "luna" && tts["language"] as? String == "es-ES")
    }
    static func realtime() throws {
        var s = Settings()
        s.voice = "openai"
        s.openVoice = "cedar"
        for transcript in ["¿Hola?", "Hasta pronto"] {
            var readout = AIReadout(text:"Hola",settings:s)
            let update = try readout.receive(["type":"session.created"])
            let create = try readout.receive(["type":"session.updated"])
            precondition(update?["type"] as? String == "session.update" && create?["type"] as? String == "response.create")
            let chunk = Data(repeating:0,count:4800)
            _ = try readout.receive(["type":"response.output_audio.delta","delta":chunk.base64EncodedString()])
            _ = try readout.receive(["type":"response.output_audio_transcript.done","transcript":transcript])
            let event: [String:Any] = ["type":"response.done","response":["status":"completed"]]
            if transcript.hasPrefix("¿") {
                _ = try readout.receive(event)
                precondition(readout.completed?.count == 4844 && readout.completed!.starts(with:"RIFF".utf8))
            } else {
                do { _ = try readout.receive(event); preconditionFailure() } catch { precondition(readout.completed == nil) }
            }
        }
    }
    static func backup() throws {
        var db = Library()
        db.settings.writer = "gemini"
        db.settings.voice = "grok"
        db.settings.geminiVoice = "Aoede"
        db.settings.grokVoice = "leo"
        db.settings.scriptVariety = "fresh"
        let encoded = try BackupPayload.encode(db,keys:["gemini":"ai-fixture","grok":"grok-fixture","chatgpt":"secret-one","google":"secret-two"])
        let (copy,keys) = try BackupPayload.decode(encoded)
        precondition(copy.settings == db.settings && !String(decoding:encoded,as:UTF8.self).contains("secret-"))
        precondition(keys["gemini"] == "ai-fixture" && keys["grok"] == "grok-fixture")
        let old = try JSONDecoder().decode(Settings.self,from:JSONEncoder().encode(Settings()))
        precondition(old.scriptVariety == nil && old.chatModel == nil && old.geminiVoice == nil)
    }
    static func policy() throws {
        var usage = AIUsage()
        let now = Date()
        precondition(ScriptVariety.auto.effective(usage) == .balanced)
        usage.limit = 100
        for (used,expected) in [(0,ScriptVariety.fresh),(39,.fresh),(40,.balanced),(79,.balanced),(80,.save),(101,.save)] {
            usage.scripts = used
            precondition(ScriptVariety.auto.effective(usage) == expected)
        }
        usage.scripts = 0
        usage.requestsLeft = 2
        usage.observed = now
        precondition(ScriptVariety.auto.effective(usage) == .save)
        precondition(ScriptVariety.auto.effective(usage,now:now.addingTimeInterval(61)) == .fresh)
        let response = HTTPURLResponse(url:URL(string:"https://example.org")!,statusCode:429,httpVersion:nil,headerFields:nil)!
        usage.record(response,now:now)
        precondition(usage.paused && (try? usage.reserve(voice:false,now:now)) == nil)
    }
    static func integration() async throws {
        let suite = "test-"+UUID().uuidString
        defer { UserDefaults().removePersistentDomain(forName:suite) }
        let meter = AIMeter(suite:suite)
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [Fixtures.self]
        let session = URLSession(configuration:config)
        defer { session.invalidateAndCancel() }
        let host = Host(session:session,meter:meter)
        var s = Settings()
        s.writer = "gemini"
        s.voice = "grok"
        s.endpoint = "https://example.org"
        let keys = ["gemini":"ai-fixture","grok":"grok-fixture"]
        let models = try await host.verifyAI("gemini",keys:keys)
        let lines = try await host.translateBatch(["Sun"],language:"es",settings:s,keys:keys)
        let gemini = await meter.snapshot("gemini")
        precondition(models.count == 1 && lines == ["Sol"] && gemini.scripts == 1 && gemini.tokens == 25)
        let mp3 = try await host.synthesize("Texto",s,keys)
        precondition(mp3.count == 6)
        s.writer = "grok"
        let track = Track(id:"one",title:"Cielo",artist:"Ada")
        s.scriptVariety = "save"
        let first = try await host.script(track,previous:nil,following:[],settings:s,keys:keys)
        let second = try await host.script(track,previous:nil,following:[],settings:s,keys:keys)
        let third = try await host.script(track,previous:nil,following:[],settings:s,keys:keys)
        precondition(first != second && first == third)
        s.scriptVariety = "fresh"
        let fourth = try await host.script(track,previous:nil,following:[],settings:s,keys:keys)
        precondition(fourth != third)
        let count = await meter.snapshot("grok")
        precondition(count.used == 3 && count.scripts == 2 && count.voices == 1 && count.requestsLeft == 12 && count.tokens == 62)
        await meter.limit("grok",3)
        do { _ = try await host.synthesize("Texto",s,keys); preconditionFailure() } catch {}
        await meter.limit("grok",0)
        do { _ = try await host.verifyAI("grok",keys:keys); preconditionFailure() } catch {}
        let after = await meter.snapshot("grok")
        precondition((after.retry ?? .distantPast) > Date() && after.used == 3)
        do { _ = try await host.synthesize("Texto",s,keys); preconditionFailure() } catch {}
    }
}
