import Foundation

@main struct DJTests {
    static func main() async throws {
        let legacy = try JSONEncoder().encode(Settings())
        var s = try JSONDecoder().decode(Settings.self, from: legacy)
        precondition(s.expression == nil && s.dialect == nil)
        s.voice = "openai"
        let original = DJDirection.reading(s)
        s.expression = "natural"
        s.dialect = "es-ES"
        precondition(original == DJDirection.reading(s))
        s.soul = "Preferencia privada de guion"
        var directions = Set<String>()
        for voice in DJDirection.voices.keys {
            s.openVoice = voice
            for style in DJDirection.styles.keys {
                s.persona = style
                for accent in DJDirection.dialects.keys {
                    s.dialect = accent
                    for expression in DJDirection.expressions.keys {
                        s.expression = expression
                        let text = DJDirection.reading(s)
                        precondition(!text.contains(s.soul))
                        directions.insert(text)
                    }
                }
            }
        }
        precondition(directions.count == 624)
        let saved = try JSONEncoder().encode(s)
        let restored = try JSONDecoder().decode(Settings.self, from: saved)
        precondition(s == restored)
        let host = Host()
        let track = Track(id:"1",title:"Cielo",artist:"Ada")
        s.voice = "apple"
        s.length = "Breve"
        var tones = Set<Float>()
        for style in DJDirection.styles.keys {
            s.persona = style
            var lines = Set<String>()
            for _ in 0..<3 {
                let line = try await host.script(track,previous:nil,following:[],settings:s,keys:[:])
                precondition(line.contains(track.title) && line.contains(track.artist))
                lines.insert(line)
                let item = try await host.speech(line,settings:s,keys:[:],destination:URL(fileURLWithPath:"/tmp/unused"))
                tones.insert(item.delivery.pace)
            }
            precondition(lines.count == 3)
        }
        precondition(tones.count == 4)
        s.length = "Larga"
        let earlier = Track(id:"0",title:"Ayer",artist:"Ada")
        let link = try await host.script(track,previous:earlier,following:[],settings:s,keys:[:])
        precondition(link.contains("Ada") && link.contains("Cielo"))
        s.voice = "eleven"
        s.elevenID = "my-test-voice"
        let script = "Llevo desde las once con esta canción en la cabeza."
        for model in ElevenDirection.models {
            s.elevenModel = model
            s.elevenDelivery = "account"
            s.rate = 1
            let standard = ElevenDirection.request(script,s)
            precondition(standard.count == 2 && standard["text"] as? String == script && standard["model_id"] as? String == model)
            for style in ["expressive","steady"] {
                s.elevenDelivery = style
                s.rate = 1.1
                let body = ElevenDirection.request(script,s)
                let options = body["voice_settings"] as! [String:Double]
                precondition((options["stability"]! < 0.5) == (style == "expressive"))
                precondition((options["speed"] != nil) == ElevenDirection.supportsRate(s))
                precondition(options["similarity_boost"] == nil && body["language_code"] == nil)
                precondition(body["text"] as? String == script && s.elevenID == "my-test-voice")
            }
        }
        s.elevenModel = nil
        s.elevenDelivery = nil
        precondition(ElevenDirection.model(s) == "eleven_multilingual_v2")
        let restoredVoice = try JSONDecoder().decode(Settings.self,from:JSONEncoder().encode(s))
        precondition(restoredVoice.elevenID == s.elevenID)
        let none = ResolvedCover(track:"2",url:nil)
        let pending: ResolvedCover? = nil
        precondition(none != pending && none.track != track.id)
        print("ElevenLabs OK · 4 modelos, 3 interpretaciones, identidad y ritmo")
        print("DJ OK · 624 combinaciones, 4 estilos locales y preferencias")
    }
}
