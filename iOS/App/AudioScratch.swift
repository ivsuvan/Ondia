// SPDX-License-Identifier: GPL-3.0-only
import Foundation
#if canImport(AVFoundation)
import AVFoundation
import AudioToolbox

/// Crear el bloque fuera del MainActor. El formato de origen es siempre
/// mono a 48 kHz, aunque la ruta de salida del mezclador cambie.
func vinylNode(format: AVAudioFormat, render: VinylRender) -> AVAudioSourceNode {
    AVAudioSourceNode(format: format) { silent, _, frames, list in
        let buffer = list.pointee.mBuffers
        guard list.pointee.mNumberBuffers == 1, buffer.mNumberChannels == 1,
              Int(buffer.mDataByteSize) >= Int(frames) * MemoryLayout<Float>.stride,
              let data = buffer.mData?.assumingMemoryBound(to: Float.self) else {
            silent.pointee = true
            return kAudio_ParamError
        }
        let sound = render.render(into: data, frames: Int(frames))
        silent.pointee = ObjCBool(!sound)
        return noErr
    }
}

/// Lectura serial, con otro descriptor para no mover el del canal que suena.
private actor VinylDecoder {
    static let shared = VinylDecoder()

    func read(_ url: URL, at position: Double) throws -> VinylPCM? {
        try Task.checkCancellation()
        let file = try AVAudioFile(forReading: url, commonFormat: .pcmFormatFloat32, interleaved: false)
        let format = file.processingFormat
        let hz = format.sampleRate
        guard let window = VinylWindow(center: position, sampleRate: hz, length: file.length),
              (1...32).contains(format.channelCount),
              let chunk = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 8_192) else { return nil }
        // Descartar los primeros paquetes del decodificador al buscar en MP3.
        file.framePosition = max(0, window.first - Int64(hz * 0.15))
        guard file.framePosition <= window.first else { return nil }
        let samples = UnsafeMutablePointer<Float>.allocate(capacity: window.count)
        var written = 0
        do {
            while written < window.count {
                try Task.checkCancellation()
                let frame = file.framePosition
                let remaining = window.first + Int64(window.count) - frame
                guard remaining > 0 else { break }
                try file.read(into: chunk, frameCount: AVAudioFrameCount(min(8_192, remaining)))
                guard chunk.frameLength > 0, file.framePosition > frame,
                      let channels = chunk.floatChannelData else { break }
                let skip = max(0, Int(window.first - frame))
                let count = min(window.count - written, Int(chunk.frameLength) - skip)
                guard count > 0 else { continue }
                if format.channelCount == 1 {
                    (samples + written).initialize(from: channels[0] + skip, count: count)
                } else {
                    let left = channels[0] + skip, right = channels[1] + skip
                    for i in 0..<count {
                        (samples + written + i).initialize(to: (left[i] + right[i]) * 0.5)
                    }
                }
                written += count
            }
            guard written > 1 else { throw CocoaError(.fileReadCorruptFile) }
            return VinylPCM(taking: samples, count: written, rate: Int(hz.rounded()),
                            start: Double(window.first) / hz)
        } catch {
            samples.deinitialize(count: written)
            samples.deallocate()
            throw error
        }
    }
}
#endif

/// El control del gesto y el resultado de la precarga viven en el actor
/// principal. Tanto el gesto como la lectura tienen su propia generación.
@MainActor final class AudioScratch {
    struct Hold {
        let session: UInt64
        let origin: Double
        var position: Double
        var lastTouch: Double
    }

    let render = VinylRender()
    private(set) var hold: Hold?
    private var serial: UInt64 = 0
    private var pending: Task<Void, Never>?
    private var clip: VinylPCM?
    private var source: URL?
    private var center = 0.0
    private var requested = -Double.infinity
    private let decode: @Sendable (URL, Double) async -> VinylPCM?

    #if canImport(AVFoundation)
    convenience init() {
        self.init { url, position in try? await VinylDecoder.shared.read(url, at: position) }
    }
    #endif

    init(decode: @escaping @Sendable (URL, Double) async -> VinylPCM?) {
        self.decode = decode
    }

    deinit { pending?.cancel() }

    func prepare(_ url: URL, at position: Double, touching: Bool = false) {
        guard url.isFileURL, position.isFinite, position >= 0 else { return }
        let now = ProcessInfo.processInfo.systemUptime
        let changed = url != source
        if changed { clip = nil }
        let recent = now - requested < (touching ? 0.9 : 4.8)
        if !changed, abs(center - position) < (touching ? 1.7 : 6.4),
           pending != nil || clip != nil || recent { return }
        requested = now
        source = url
        center = position
        pending?.cancel()
        pending = Task { [weak self, decode] in
            let result = await decode(url, position)
            guard !Task.isCancelled, let self else { return }
            self.pending = nil
            if let result {
                self.clip = result
                self.publish()
            }
        }
    }

    func clear() {
        _ = end()
        pending?.cancel()
        pending = nil
        clip = nil
        source = nil
    }

    private func publish() {
        guard let hold else { return }
        render.publish(session: hold.session, origin: hold.origin, target: hold.position, clip: clip)
    }

    func begin(at position: Double, now: Double) -> Hold {
        serial &+= 1
        let touch = Hold(session: serial, origin: position, position: position, lastTouch: now)
        hold = touch
        publish()
        return touch
    }

    func move(session: UInt64, to position: Double, now: Double) -> Bool {
        guard let touch = hold, touch.session == session, position.isFinite else { return false }
        hold?.lastTouch = now
        if touch.position != position {
            hold?.position = max(0, min(touch.origin + 8, max(touch.origin - 8, position)))
            publish()
        }
        return true
    }

    func end() -> Hold? {
        let old = hold
        hold = nil
        render.silence()
        return old
    }
}
