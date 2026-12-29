// SPDX-License-Identifier: GPL-3.0-only
import AVFoundation
import Foundation

extension AudioDeck {
    /// La cola en directo y las sesiones sin conexión comparten sintetizador.
    /// El CAF permite conocer la duración exacta antes de dar paso al cantante.
    static func renderVoice(_ item: VoiceItem, to destination: URL) async throws {
        try Task.checkCancellation()
        guard !item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              destination.isFileURL, destination.pathExtension.lowercased() == "caf"
        else { throw AudioProblem.emptySpeech }

        let synth = AVSpeechSynthesizer()
        let speech = AVSpeechUtterance(string: item.text)
        speech.voice = AVSpeechSynthesisVoice(identifier: item.voiceID)
            ?? AVSpeechSynthesisVoice(language: "es-ES")
        speech.pitchMultiplier = item.delivery.pitch
        speech.rate = min(AVSpeechUtteranceMaximumSpeechRate, max(AVSpeechUtteranceMinimumSpeechRate,
            AVSpeechUtteranceDefaultSpeechRate * Float(item.rate) * item.delivery.pace))
        let scratch = destination.deletingLastPathComponent().appendingPathComponent(UUID().uuidString + ".caf")
        let writer = SpeechWriter(url: scratch)
        let deadline = Task {
            try await Task.sleep(nanoseconds: 30_000_000_000)
            writer.fail(AudioProblem.speechTimeout)
        }
        defer {
            deadline.cancel()
            synth.stopSpeaking(at: .immediate)
            try? FileManager.default.removeItem(at: scratch)
        }
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                guard writer.start(continuation) else { return }
                synth.write(speech, toBufferCallback: { @Sendable buffer in writer.consume(buffer) })
            }
        } onCancel: {
            writer.fail(CancellationError())
        }
        try Task.checkCancellation()
        try FileManager.default.moveItem(at: scratch, to: destination)
    }
}

enum AudioProblem: LocalizedError {
    case emptySpeech, speechTimeout, unreadable

    var errorDescription: String? {
        switch self {
        case .emptySpeech: return "La voz de Apple no ha generado audio. Prueba otra voz."
        case .speechTimeout: return "La voz de Apple ha tardado demasiado en responder."
        case .unreadable: return "No se ha podido abrir el audio de esta pista."
        }
    }
}

/// Los fragmentos llegan en el hilo del sintetizador. El bloqueo impide
/// completar dos veces si coinciden el último fragmento y una cancelación.
private final class SpeechWriter: @unchecked Sendable {
    private let lock = NSLock()
    private let url: URL
    private var file: AVAudioFile?
    private var completion: CheckedContinuation<Void, Error>?
    private var finished = false

    init(url: URL) { self.url = url }

    func start(_ continuation: CheckedContinuation<Void, Error>) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard !finished else {
            continuation.resume(throwing: CancellationError())
            return false
        }
        completion = continuation
        return true
    }

    func consume(_ buffer: AVAudioBuffer) {
        lock.lock()
        defer { lock.unlock() }
        guard !finished else { return }
        guard let pcm = buffer as? AVAudioPCMBuffer, pcm.frameLength > 1 else {
            finish(file == nil ? AudioProblem.emptySpeech : nil)
            return
        }
        do {
            if file == nil {
                file = try AVAudioFile(forWriting: url, settings: pcm.format.settings,
                                       commonFormat: pcm.format.commonFormat,
                                       interleaved: pcm.format.isInterleaved)
            }
            try file?.write(from: pcm)
        } catch { finish(error) }
    }

    func fail(_ error: Error) {
        lock.lock()
        defer { lock.unlock() }
        if !finished { finish(error) }
    }

    private func finish(_ error: Error?) {
        file = nil
        finished = true
        if let error { completion?.resume(throwing: error) }
        else { completion?.resume() }
        completion = nil
    }
}

@MainActor
final class AudioCue {
    let source: VoiceItem
    private var job: Task<Void, Never>?
    private var scratch: URL?
    private(set) var file: AVAudioFile?
    private(set) var consumed = false
    var duration: Double {
        guard let file else { return 0 }
        return Double(file.length) / file.processingFormat.sampleRate
    }

    init(_ item: VoiceItem, report: @escaping (String) -> Void) {
        source = item
        job = Task { [weak self] in
            var temporary: URL?
            defer {
                if let temporary { try? FileManager.default.removeItem(at: temporary) }
            }
            do {
                let url: URL
                if let supplied = item.file {
                    url = supplied
                } else {
                    url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".caf")
                    temporary = url
                    try await AudioDeck.renderVoice(item, to: url)
                }
                try Task.checkCancellation()
                let file = try AVAudioFile(forReading: url)
                guard file.length > 0 else { throw AudioProblem.emptySpeech }
                guard let self, !self.consumed else { return }
                self.file = file
                self.scratch = temporary
                temporary = nil
            } catch {
                guard let self, !Task.isCancelled else { return }
                self.consumed = true
                report(error.localizedDescription)
            }
        }
    }

    func consume() {
        consumed = true
        job?.cancel()
    }

    deinit {
        job?.cancel()
        if let scratch { try? FileManager.default.removeItem(at: scratch) }
    }
}
