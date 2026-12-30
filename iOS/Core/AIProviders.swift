// SPDX-License-Identifier: GPL-3.0-only
import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Separar la autorización de ChatGPT de la clave de OpenAI evita cambios de facturación implícitos.
enum AIDJ {
    typealias Object = [String:Any]
    static let openVoices = "marin cedar alloy ash ballad coral echo sage shimmer verse".components(separatedBy:" ")
    static let geminiVoices = "Zephyr Puck Charon Kore Fenrir Leda Orus Aoede Callirrhoe Autonoe Enceladus Iapetus Umbriel Algieba Despina Erinome Algenib Rasalgethi Laomedeia Achernar Alnilam Schedar Gacrux Pulcherrima Achird Zubenelgenubi Vindemiatrix Sadachbia Sadaltager Sulafat".components(separatedBy:" ")
    static let grokVoices = "carina zagan helix orion luna iris altair zenith perseus helios lux kepler rigel cosmo celeste ursa sirius lumen castor naksh atlas aurora liora ara eve leo rex sal".components(separatedBy:" ")
    static let providers = ["chatgpt"] + (AILogin.googleReady ? ["google"] : []) + ["gemini","grok","openai"]
    static let names = ["chatgpt":"ChatGPT","google":"Gemini · Google","gemini":"Gemini · API","grok":"Grok · API","openai":"OpenAI · API"]
    static let unsupported = Notice("Configura el guionista en Mi DJ y permite el uso de IA en la nube.")
    static let failed = Notice("El servicio devolvió una respuesta incompleta o no válida.")
    static let quota = Notice("Límite del proveedor alcanzado. Consulta Cuentas y consumo en Mi DJ.")
    static let roots = ["google":"https://generativelanguage.googleapis.com/v1beta",
                        "gemini":"https://generativelanguage.googleapis.com/v1beta",
                        "grok":"https://api.grok.com/v1","chatgpt":AILogin.resource,"openai":AILogin.resource]
    static func usesGoogle(_ id: String) -> Bool { id == "google" || id == "gemini" }
    static func oauth(_ id: String) -> Bool { id == "google" || id == "chatgpt" }

    static func voice(_ s: Settings) -> String {
        if usesGoogle(s.voice) {
            if let voice = s.geminiVoice, geminiVoices.contains(voice) { return voice }
            return "Kore"
        }
        if s.voice == "grok" {
            if let voice = s.grokVoice, grokVoices.contains(voice) { return voice }
            return "eve"
        }
        return openVoices.contains(s.openVoice) ? s.openVoice : "marin"
    }

    static func narration(_ text: String, _ s: Settings) throws -> Object {
        if usesGoogle(s.voice) {
            let style = DJDirection.styles[s.persona]?.reading ?? "Tono conversacional."
            let part: Object = ["type":"text","text":text,"annotations":[["type":"speech_metadata","style":style]]]
            return ["model":"gemini-3.8-flash-tts","store":false,
                    "input":[["type":"user_input","content":[part]]],
                    "response_format":["type":"audio"],"generation_config":["speech_config":[["voice":voice(s)]]]]
        }
        guard s.voice == "grok" else { throw unsupported }
        return ["text":text,"language":"es-ES","voice_id":voice(s),"speed":min(1.5,max(0.7,s.rate))]
    }

    static func script(_ prompt: String, _ input: String, _ s: Settings, model: String) throws -> Object {
        let messages = [["role":"system","content":prompt],["role":"user","content":input]]
        switch s.writer {
        case "google","gemini":
            return ["model":"gemini-3.8-flash","input":input,"system_instruction":prompt,"store":false]
        case "chatgpt":
            guard !model.isEmpty else { throw unsupported }
            return ["model":model,"store":false,"stream":true,"instructions":prompt,
                    "input":[["role":"user","content":input]]]
        case "grok":
            return ["model":"grok-4.7","input":messages,"store":false]
        case "openai","custom":
            return ["model":s.model,"messages":messages]
        default: throw unsupported
        }
    }

    static func catalog(_ result: Object, _ provider: String) throws -> [VoiceChoice] {
        let key = provider == "chatgpt" || usesGoogle(provider) ? "models" : "data"
        guard let rows = result[key] as? [Object] else { throw failed }
        var seen = Set<String>()
        let ids = rows.compactMap { row -> VoiceChoice? in
            if provider == "chatgpt" && row["visibility"] as? String != "list" { return nil }
            let key = provider == "chatgpt" ? "slug" : usesGoogle(provider) ? "name" : "id"
            guard let id = row[key] as? String, !id.isEmpty, id.count < 200, seen.insert(id).inserted else { return nil }
            return VoiceChoice(id:id,name:row["display_name"] as? String ?? id)
        }
        guard !ids.isEmpty else { throw Notice("La cuenta no ofrece modelos disponibles.") }
        return ids
    }

    static func object(_ data: Data) throws -> Object {
        guard let obj = try? JSONSerialization.jsonObject(with:data) as? Object else { throw failed }
        return obj
    }

    static func content(_ result: Object, _ provider: String, _ type: String) throws -> String {
        if provider == "openai" || provider == "custom" {
            guard let choice = (result["choices"] as? [Object])?.first,
                  let message = choice["message"] as? Object,
                  let line = message["content"] as? String else { throw failed }
            return line
        }
        let google = usesGoogle(provider)
        guard (result["status"] as? String ?? "completed") == "completed",
              let rows = result[google ? "steps" : "output"] as? [Object] else { throw failed }
        let parts = rows.filter { $0["type"] as? String == (google ? "model_output" : "message") }
            .flatMap { $0["content"] as? [Object] ?? [] }
            .filter { $0["type"] as? String == (google ? type : "output_text") }
            .compactMap { $0[type == "audio" ? "data" : "text"] as? String }
        guard let last = parts.last else { throw failed }
        return type == "audio" ? last : parts.joined()
    }

    static func stream(_ data: Data) throws -> Object {
        var output = ""
        for line in String(decoding:data,as:UTF8.self).split(whereSeparator:\.isNewline) where line.hasPrefix("data:") {
            let raw = line.dropFirst(5).trimmingCharacters(in:.whitespaces)
            if raw == "[DONE]" { break }
            let event = try object(Data(raw.utf8))
            let response = event["response"] as? Object ?? event
            switch event["type"] as? String {
            case "response.output_text.delta": output += event["delta"] as? String ?? ""
            case "response.completed":
                var result = response
                if !output.isEmpty { result["text"] = output }
                return result
            case "error","response.failed","response.incomplete":
                let error = response["error"] as? Object ?? response
                if error["code"] as? String == "subscription_sharing_usage_limit_exceeded" { throw quota }
                throw failed
            default: break
            }
        }
        throw failed
    }

    static func wav(_ pcm: Data) throws -> Data {
        guard !pcm.isEmpty, pcm.count.isMultiple(of:2), pcm.count <= 3_000_000 else { throw failed }
        var data = Data("RIFF".utf8)
        func word(_ n: Int, bytes: Int = 4) {
            for i in 0..<bytes { data.append(UInt8(truncatingIfNeeded:n >> (8*i))) }
        }
        word(36+pcm.count)
        data.append(contentsOf:"WAVEfmt ".utf8)
        word(16); word(1,bytes:2); word(1,bytes:2)
        word(24000); word(48000); word(2,bytes:2); word(16,bytes:2)
        data.append(contentsOf:"data".utf8)
        word(pcm.count)
        data.append(pcm)
        return data
    }
}

/// Las cifras locales de generación son intentos, nunca un saldo de la suscripción.
struct AIUsage: Codable {
    var day = Calendar.current.startOfDay(for:Date())
    var scripts = 0
    var voices = 0
    var failures = 0
    var tokens = 0
    var measured = 0
    var limit = 0
    var requestsLimit: Int?
    var requestsLeft: Int?
    var tokensLeft: Int?
    var observed: Date?
    var retry: Date?
    var paused = false
    var used: Int { scripts + voices }

    mutating func reserve(voice: Bool, now: Date) throws {
        if paused || (retry ?? .distantPast) > now { throw AIDJ.quota }
        if limit > 0 && used >= limit { throw Notice("Has alcanzado el tope diario elegido en Mi DJ.") }
        if voice { voices += 1 } else { scripts += 1 }
    }
    mutating func record(_ response: HTTPURLResponse, now: Date) {
        let requests = response.value(forHTTPHeaderField:"x-ratelimit-remaining-requests").flatMap(Int.init)
        let tokens = response.value(forHTTPHeaderField:"x-ratelimit-remaining-tokens").flatMap(Int.init)
        if requests != nil || tokens != nil {
            requestsLimit = response.value(forHTTPHeaderField:"x-ratelimit-limit-requests").flatMap(Int.init)
            requestsLeft = requests
            tokensLeft = tokens
            observed = now
        }
        if response.statusCode == 429 {
            if let raw = response.value(forHTTPHeaderField:"Retry-After") {
                if let seconds = Double(raw), seconds.isFinite, seconds >= 0 {
                    retry = now.addingTimeInterval(seconds)
                } else {
                    let formatter = DateFormatter()
                    formatter.locale = Locale(identifier:"en_US_POSIX")
                    formatter.dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
                    retry = formatter.date(from:raw)
                }
            }
            paused = retry == nil || retry! <= now
        }
    }
}

actor AIMeter {
    static let shared = AIMeter()
    private let defaults: UserDefaults
    init(suite: String? = nil) {
        defaults = suite.flatMap { UserDefaults(suiteName:$0) } ?? .standard
    }
    func snapshot(_ provider: String) -> AIUsage {
        guard let data = defaults.data(forKey:"dj.usage."+provider),
              var count = try? JSONDecoder().decode(AIUsage.self,from:data) else { return AIUsage() }
        if !Calendar.current.isDateInToday(count.day) {
            var today = AIUsage()
            today.limit = count.limit
            today.paused = count.paused
            today.retry = count.retry
            count = today
        }
        return count
    }
    private func save(_ provider: String,_ count: AIUsage) {
        if let data = try? JSONEncoder().encode(count) { defaults.set(data,forKey:"dj.usage."+provider) }
    }
    func limit(_ provider: String,_ n: Int) {
        var count = snapshot(provider)
        count.limit = max(0,n)
        save(provider,count)
    }
    func clearReport(_ provider: String) {
        var count = snapshot(provider)
        count.requestsLimit = nil
        count.requestsLeft = nil
        count.tokensLeft = nil
        count.observed = nil
        count.paused = false
        count.retry = nil
        save(provider,count)
    }
    func resume(_ provider: String) {
        var count = snapshot(provider)
        count.paused = false
        count.retry = nil
        save(provider,count)
    }
    func reserve(_ provider: String, voice: Bool) throws {
        var count = snapshot(provider)
        try count.reserve(voice:voice,now:Date())
        save(provider,count)
    }
    func record(_ provider: String,_ response: HTTPURLResponse) {
        var count = snapshot(provider)
        count.record(response,now:Date())
        save(provider,count)
    }
    func realtime(remaining: Int?, total: Int?, tokens: Int?) {
        guard remaining != nil || tokens != nil else { return }
        var count = snapshot("openai")
        count.requestsLimit = total
        count.requestsLeft = remaining
        count.tokensLeft = tokens
        count.observed = Date()
        save("openai",count)
    }
    func finish(_ provider: String, tokens: Int? = nil, failed: Bool = false, pause: Bool = false) {
        var count = snapshot(provider)
        if failed { count.failures += 1 }
        if pause && (count.retry ?? .distantPast) <= Date() { count.paused = true }
        if let n = tokens, (0...100_000_000).contains(n) { count.tokens += n; count.measured += 1 }
        save(provider,count)
    }
}

extension Host {
    private func request(_ id: String, _ path: String, _ keys: Keys, body: Object? = nil) async throws -> URLRequest {
        guard let root = AIDJ.roots[id], var components = URLComponents(string:root + path) else { throw AIDJ.unsupported }
        if path.hasPrefix("/realtime?") { components.scheme = "wss" }
        guard let url = components.url else { throw AIDJ.unsupported }
        var request = URLRequest(url:url)
        let credential: String
        if AIDJ.oauth(id) {
            credential = try await AIAccounts.shared.access(id)
        } else {
            guard let key = keys[id]?.trimmingCharacters(in:.whitespacesAndNewlines), !key.isEmpty,
                  key.rangeOfCharacter(from:.controlCharacters) == nil else {
                throw Notice("Guarda la clave del proveedor en Mi DJ → Cuentas y consumo.")
            }
            credential = key
        }
        if id == "gemini" {
            request.setValue(credential,forHTTPHeaderField:"x-goog-api-key")
        } else {
            request.setValue("Bearer "+credential,forHTTPHeaderField:"Authorization")
            if id == "google" {
                request.setValue(AILogin.project,forHTTPHeaderField:"x-goog-user-project")
            }
        }
        if let body {
            request.httpMethod = "POST"
            request.setValue("application/json",forHTTPHeaderField:"Content-Type")
            if id == "chatgpt" { request.setValue("text/event-stream",forHTTPHeaderField:"Accept") }
            request.httpBody = try JSONSerialization.data(withJSONObject:body)
        }
        return request
    }

    private func perform(_ request: URLRequest, id: String) async throws -> Data {
        try Task.checkCancellation()
        let (data,reply) = try await session.data(for:request)
        try Task.checkCancellation()
        guard let response = reply as? HTTPURLResponse else { throw AIDJ.failed }
        await meter.record(id,response)
        switch response.statusCode {
        case 200...299:
            guard !data.isEmpty, data.count < 24*1024*1024 else { throw AIDJ.failed }
            return data
        case 401,403:
            if AIDJ.oauth(id) {
                if response.statusCode == 401 {
                    await AIAccounts.shared.requireAuthorization(id,bearer:request.value(forHTTPHeaderField:"Authorization"))
                    throw AILogin.expired
                }
                let problem = (try? AIDJ.object(data))?["error"] as? Object
                if problem?["code"] as? String == "subscription_sharing_user_not_eligible" {
                    await AIAccounts.shared.requireAuthorization(id,bearer:request.value(forHTTPHeaderField:"Authorization"))
                    throw Notice("La cuenta o el espacio de trabajo no admiten usar el plan ChatGPT en Ondia.")
                }
                throw Notice("El proveedor ha restringido el acceso. Comprueba los permisos del proyecto y la disponibilidad en tu región.")
            }
            throw Notice("Revisa la clave y los permisos del modelo en Mi DJ.")
        case 429: throw AIDJ.quota
        default:
            throw Notice("El proveedor no aceptó la solicitud (HTTP \(response.statusCode)). Comprueba el acceso al modelo.")
        }
    }

    /// Solo consulta el catálogo. Las pruebas de cuenta nunca generan una intervención.
    func verifyAI(_ provider: String, keys: Keys) async throws -> [VoiceChoice] {
        let query = try await request(provider,"/models",keys)
        let result = try AIDJ.object(try await perform(query,id:provider))
        return try AIDJ.catalog(result,provider)
    }

    private func count(_ id: String,_ result: Object) async {
        let usage = result["usage"] as? Object
        let n = usage?["total_tokens"] as? Int ?? usage?["total_token_count"] as? Int
        await meter.finish(id,tokens:n)
    }

    func write(_ prompt: String,_ input: String,_ s: Settings,_ keys: Keys) async throws -> String {
        let id = s.writer
        var model = s.model
        if id == "chatgpt" {
            // Evita consultar el catálogo si ya no se permite generar.
            var budget = await meter.snapshot(id)
            try budget.reserve(voice:false,now:Date())
            if let chosen = s.chatModel, !chosen.isEmpty { model = chosen }
            else {
                guard let first = try await verifyAI(id,keys:keys).first else { throw AIDJ.unsupported }
                model = first.id
            }
        }
        let body = try AIDJ.script(prompt,input,s,model:model)
        if id == "custom" {
            let base = s.endpoint.trimmingCharacters(in:CharacterSet(charactersIn:"/"))
            let data = try await get(base+"/chat/completions",keys["custom"] ?? "",body:body)
            return try AIDJ.content(AIDJ.object(data),id,"text").trimmingCharacters(in:.whitespacesAndNewlines)
        }
        let path = id == "openai" ? "/chat/completions" : AIDJ.usesGoogle(id) ? "/interactions" : "/responses"
        let query = try await request(id,path,keys,body:body)
        try await meter.reserve(id,voice:false)
        do {
            let data = try await perform(query,id:id)
            let result = try id == "chatgpt" ? AIDJ.stream(data) : AIDJ.object(data)
            let answer: String
            if id == "chatgpt", let text = result["text"] as? String { answer = text }
            else { answer = try AIDJ.content(result,id,"text") }
            await count(id,result)
            return answer.trimmingCharacters(in:.whitespacesAndNewlines)
        } catch {
            await meter.finish(id,failed:true,pause:(error as? Notice)?.id == AIDJ.quota.id)
            throw error
        }
    }

    func synthesize(_ text: String,_ s: Settings,_ keys: Keys) async throws -> Data {
        let id = s.voice
        let query: URLRequest
        if id == "openai" {
            query = try await request(id,"/realtime?model=gpt-realtime-2.1-mini",keys)
        } else {
            query = try await request(id,id == "grok" ? "/tts" : "/interactions",keys,body:AIDJ.narration(text,s))
        }
        try await meter.reserve(id,voice:true)
        do {
            if id == "openai" { return try await realtime(query,text,s) }
            let data = try await perform(query,id:id)
            if id == "grok" {
                guard data.starts(with:[73,68,51]) || (data.count > 2 && data[0] == 255 && data[1] & 224 == 224) else {
                    throw AIDJ.failed
                }
                return data
            }
            let result = try AIDJ.object(data)
            let encoded = try AIDJ.content(result,id,"audio")
            guard let audio = Data(base64Encoded:encoded), audio.count > 44,
                  audio.starts(with:"RIFF".utf8), audio[8..<12].elementsEqual("WAVE".utf8) else { throw AIDJ.failed }
            await count(id,result)
            return audio
        } catch {
            await meter.finish(id,failed:true,pause:(error as? Notice)?.id == AIDJ.quota.id)
            throw error
        }
    }

    private func realtime(_ query: URLRequest,_ text: String,_ s: Settings) async throws -> Data {
        let socket = session.webSocketTask(with:query)
        socket.maximumMessageSize = 1_048_576
        let timeout = Task {
            try await Task.sleep(nanoseconds:50_000_000_000)
            socket.cancel()
        }
        defer {
            timeout.cancel()
            socket.cancel(with:.normalClosure,reason:nil)
        }
        return try await withTaskCancellationHandler {
            try Task.checkCancellation()
            socket.resume()
            var voice = AIReadout(text:text,settings:s)
            while true {
                try Task.checkCancellation()
                let bytes: Data
                switch try await socket.receive() {
                case .data(let data): bytes = data
                case .string(let line): bytes = Data(line.utf8)
                @unknown default: throw AIDJ.failed
                }
                let event = try AIDJ.object(bytes)
                if event["type"] as? String == "rate_limits.updated", let rows = event["rate_limits"] as? [Object] {
                    let calls = rows.first { $0["name"] as? String == "requests" }
                    let tokens = rows.first { $0["name"] as? String == "tokens" }
                    await meter.realtime(remaining:calls?["remaining"] as? Int,total:calls?["limit"] as? Int,
                                         tokens:tokens?["remaining"] as? Int)
                }
                if let outgoing = try voice.receive(event) {
                    let body = try JSONSerialization.data(withJSONObject:outgoing)
                    try await socket.send(.string(String(decoding:body,as:UTF8.self)))
                }
                if let data = voice.completed {
                    await count("openai",event["response"] as? Object ?? [:])
                    return data
                }
            }
        } onCancel: { socket.cancel() }
    }
}

/// Estado de una sola lectura. No se conserva conversación ni se abre el micrófono.
struct AIReadout {
    typealias Object = [String:Any]
    let text: String
    let settings: Settings
    private var tuning = false
    private var sent = false
    private var pcm = Data()
    private var transcript = ""
    private(set) var completed: Data?
    init(text: String,settings: Settings) { self.text = text; self.settings = settings }
    private func normalized(_ line: String) -> String {
        String(line.lowercased().unicodeScalars.filter { CharacterSet.alphanumerics.contains($0) })
    }

    mutating func receive(_ event: Object) throws -> Object? {
        guard let kind = event["type"] as? String, completed == nil else { return nil }
        if kind == "error" {
            if let err = event["error"] as? Object, let code = err["code"] as? String,
               code == "rate_limit_exceeded" || code == "insufficient_quota" { throw AIDJ.quota }
            throw Notice("OpenAI rechazó la locución. Revisa el acceso a Realtime.")
        }
        if !sent {
            if kind == "session.created" && !tuning {
                tuning = true
                let output: Object = ["format":["type":"audio/pcm","rate":24000],"voice":AIDJ.voice(settings),
                                      "speed":min(1.5,max(0.5,settings.rate))]
                return ["type":"session.update","session":["type":"realtime","audio":["output":output]]]
            }
            guard kind == "session.updated", tuning else { return nil }
            sent = true
            let message: Object = ["type":"message","role":"user","content":[["type":"input_text","text":text]]]
            var actual = settings
            actual.openVoice = AIDJ.voice(settings)
            let response: Object = ["conversation":"none","output_modalities":["audio"],"input":[message],
                                    "max_output_tokens":1200,"instructions":DJDirection.reading(actual)]
            return ["type":"response.create","response":response]
        }
        switch kind {
        case "response.output_audio.delta":
            guard let encoded = event["delta"] as? String, let data = Data(base64Encoded:encoded),
                  pcm.count+data.count <= 3_000_000 else { throw AIDJ.failed }
            pcm.append(data)
        case "response.output_audio_transcript.done": transcript = event["transcript"] as? String ?? ""
        case "response.done":
            guard let result = event["response"] as? Object, result["status"] as? String == "completed",
                  pcm.count >= 4800 else { throw AIDJ.failed }
            if transcript.isEmpty, let rows = result["output"] as? [Object] {
                transcript = rows.flatMap { $0["content"] as? [Object] ?? [] }.compactMap { $0["transcript"] as? String }.joined()
            }
            guard !transcript.isEmpty, normalized(text) == normalized(transcript) else {
                throw Notice("La voz de OpenAI se desvió del guion.")
            }
            completed = try AIDJ.wav(pcm)
        default: break
        }
        return nil
    }
}

/// Las ventanas de cuota de algunos proveedores duran segundos. Solo se toma en
/// cuenta la última observación durante el minuto siguiente a recibirla.
enum ScriptVariety: String, CaseIterable {
    case auto, save, balanced, fresh
    var label: String {
        switch self {
        case .auto: return "Automática"
        case .save: return "Ahorro"
        case .balanced: return "Equilibrada"
        case .fresh: return "Máxima variedad"
        }
    }
    var detail: String {
        switch self {
        case .auto: return "Ajusta la variedad al margen de solicitudes conocido. Si falta ese dato, usa Equilibrada."
        case .save: return "Permite hasta cinco reutilizaciones del guion para el mismo tema y contexto."
        case .balanced: return "Permite una reutilización cuando han pasado varias intervenciones."
        case .fresh: return "Busca una presentación distinta en cada ocasión. Es la opción que más solicitudes de texto puede consumir."
        }
    }
    func effective(_ usage: AIUsage, now: Date = Date()) -> Self {
        guard self == .auto else { return self }
        if usage.paused || (usage.retry ?? .distantPast) > now { return .save }
        var margins = [Double]()
        if usage.limit > 0 {
            let left = usage.limit-usage.used
            if left <= 2 { return .save }
            margins.append(Double(left)/Double(usage.limit))
        }
        if let seen = usage.observed, (0...60).contains(now.timeIntervalSince(seen)), let left = usage.requestsLeft {
            if left <= 2 { return .save }
            if let total = usage.requestsLimit, total > 0 { margins.append(Double(left)/Double(total)) }
        }
        guard let ratio = margins.min() else { return .balanced }
        if ratio <= 0.2 { return .save }
        return ratio > 0.6 ? .fresh : .balanced
    }
    var memory: Int {
        switch self {
        case .save: return 1
        case .fresh: return 12
        default: return 4
        }
    }
}
