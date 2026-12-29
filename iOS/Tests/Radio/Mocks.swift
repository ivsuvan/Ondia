import Foundation

protocol ObservableObject: AnyObject {}
@propertyWrapper struct Published<Value> {
    var wrappedValue: Value
    init(wrappedValue: Value) { self.wrappedValue = wrappedValue }
}
enum Vault {
    static var value: Keys = [:]
    static func read() throws -> Keys { value }
    static func write(_ keys: Keys) throws { value = keys }
}

@MainActor final class SystemPlayer {
    var shown: Track?
    func install(_ radio: Radio) {}
    func update(_ current: Track?, artwork: URL?, position: Double, duration: Double, rate: Double) {
        shown = current
    }
}

@MainActor final class AudioDeck {
    var onProgress: ((Double, Double) -> Void)?
    var onBlend: ((Double?) -> Void)?
    var blend: Double? { didSet { onBlend?(blend) } }
    var onTransition: ((String) -> Void)?
    var onEnded: (() -> Void)?
    var onPlaying: ((Bool) -> Void)?
    var onError: ((String) -> Void)?
    var onVoice: ((String?) -> Void)?
    static func renderVoice(_ item: VoiceItem, to destination: URL) async throws {}
    nonisolated static func analyze(_ url: URL) async -> Analysis {
        try? await Task.sleep(nanoseconds: 5_000_000)
        return Analysis(duration: 60)
    }
    var now: AudioItem?
    var hasItem: Bool { now != nil }
    var next: AudioItem?
    var failNext = false
    var lastSeek = -1.0
    var fakePlaying = false
    var calls = 0
    private(set) var spoken = 0
    func play(_ item: AudioItem, at seconds: Double) {
        calls += 1
        if failNext {
            failNext = false
            stop()
            onError?("fallo simulado")
            return
        }
        now = item
        lastSeek = seconds
        fakePlaying = true
        onProgress?(max(0, seconds), item.analysis.duration)
        onPlaying?(true)
    }
    func transition() {
        guard let incoming = next else { return }
        now = incoming
        next = nil
        onTransition?(incoming.id)
    }
    func replaceStream(_ item: AudioItem) { now = item }
    func stage(_ item: AudioItem?) { next = item }
    func pause() {
        fakePlaying = false
        onPlaying?(false)
    }
    func resume() {
        guard now != nil else { return }
        fakePlaying = true
        onPlaying?(true)
    }
    func stop() {
        silence()
        blend = nil
        now = nil
        next = nil
        fakePlaying = false
        onPlaying?(false)
    }
    func seek(_ seconds: Double) {
        blend = nil
        lastSeek = seconds
        onProgress?(seconds, now?.analysis.duration ?? 0)
    }
    func speak(_ item: VoiceItem) {
        spoken += 1
        onVoice?(item.text)
    }
    func silence() { onVoice?(nil) }
    func configure(_ value: Settings) {}
    var onNeedle: ((Double, Bool) -> Void)?
    var scratching = false
}

// Las pruebas de Radio usan los nombres de las demos con archivos vacíos.
// Jamás se conecta a un servidor ni se importan canciones del equipo.
enum SourcePlatform {
    static func endpoint(_ server: Server, password: String) throws -> SourceEndpoint {
        throw SourceIssue.connection
    }
    static func readableAudio(_ url: URL) -> Bool { false }
    static func thumbnail(_ data: Data) -> Data? { nil }
}

enum SourceImport {
    static func read(_ urls: [URL], into store: SourceStorage) async throws -> [Track] {
        throw SourceIssue.missingFile
    }
}
