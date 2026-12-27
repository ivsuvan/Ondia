// SPDX-License-Identifier: GPL-3.0-only
import Accelerate
import AVFoundation
import Foundation

extension AudioDeck {
    /// Una sola lectura en segundo plano. Se guarda la ventana de ritmo actual
    /// y una potencia por cada 100 ms, incluso en grabaciones de varias horas.
    nonisolated static func analyze(_ url: URL) async -> Analysis {
        let work = Task.detached(priority: .utility) {
            (try? AudioScan.measure(url)) ?? Analysis()
        }
        return await withTaskCancellationHandler {
            await work.value
        } onCancel: {
            work.cancel()
        }
    }
}

private enum AudioScan {
    static func measure(_ url: URL) throws -> Analysis {
        guard url.isFileURL else { return Analysis() }
        let file = try AVAudioFile(forReading: url, commonFormat: .pcmFormatFloat32, interleaved: false)
        let format = file.processingFormat
        let frequency = format.sampleRate
        let channels = Int(format.channelCount)
        guard (8_000...384_000).contains(frequency), channels > 0, file.length > 0,
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(frequency / 10))
        else { return Analysis() }

        let duration = Double(file.length) / frequency
        var result = Analysis()
        let windows = duration >= 36 ? 3 : (duration >= 24 ? 2 : 1)
        let span = min(24.0, duration / Double(windows))
        let starts = (0..<windows).map { Double($0) * (duration - span) / Double(max(1, windows - 1)) }
        var readings = [RustEngine.Analysis]()
        var powers = [Double]()
        var peak: Float = 0
        var lastSound: Double = 0
        var mono = [Float]()
        var window = 0
        var start: Double = 0
        let windowFrames = Int(span * frequency)
        mono.reserveCapacity(windowFrames)

        while file.framePosition < file.length {
            try Task.checkCancellation()
            let frame = file.framePosition
            try file.read(into: buffer, frameCount: buffer.frameCapacity)
            let count = Int(buffer.frameLength)
            guard count > 0, let data = buffer.floatChannelData else { break }
            let n = vDSP_Length(count)
            var power = 0.0
            // Medimos los canales por separado. Una pista estéreo en contrafase
            // no debe normalizarse como si fuera silencio.
            for c in 0..<channels {
                var square: Float = 0
                var top: Float = 0
                vDSP_svesq(data[c], 1, &square, n)
                vDSP_maxmgv(data[c], 1, &top, n)
                peak = max(peak, top)
                power += Double(square)
            }
            power /= Double(count * channels)
            powers.append(power)
            if power > 1e-6 { lastSound = Double(frame + Int64(count)) / frequency }

            guard window < starts.count else { continue }
            guard Int(starts[window] * frequency) < Int(frame) + count else { continue }
            if channels > 1 {
                var half: Float = 0.5
                vDSP_vadd(data[0], 1, data[1], 1, data[0], 1, n)
                vDSP_vsmul(data[0], 1, &half, data[0], 1, n)
            }
            while window < windows {
                let lower = max(0, Int(starts[window] * frequency) - Int(frame))
                let size = min(count - lower, windowFrames - mono.count)
                guard size > 0 else { break }
                if mono.isEmpty { start = Double(frame + Int64(lower)) / frequency }
                mono.append(contentsOf: UnsafeBufferPointer(start: data[0] + lower, count: size))
                guard mono.count >= windowFrames || file.framePosition >= file.length else { break }
                readings.append(RustEngine.analyze(mono, sampleRate: Int(frequency), start: start))
                if window == 0 || window == windows - 1 {
                    try Task.checkCancellation()
                    let vocals = VocalDetector.detect(mono, sampleRate: Int(frequency))
                    if window == 0 { result.firstVocal = vocals.first }
                    if window == windows - 1 { result.lastVocal = vocals.last.map { start + $0 } }
                }
                mono.removeAll(keepingCapacity: true)
                window += 1
            }
        }

        result.duration = duration
        result.envelope = Analysis.summarize(powers)
        result.gainDB = RustEngine.gain(powers, peak: Double(peak))
        // Deja respirar el último golpe antes de retirar una cola en silencio.
        if lastSound > 0, duration - lastSound > 0.95 {
            result.audibleEnd = min(duration, lastSound + 0.35)
        }
        result.bpm = RustEngine.consensus(readings)
        if result.bpm > 0 {
            let agreed = readings.filter { abs($0.bpm - result.bpm) < 0.035 * result.bpm }
            result.offset = agreed.first?.phase ?? 0
            result.tailOffset = agreed.last?.phase
            result.confidence = agreed.map(\.confidence).reduce(0, +) / Double(max(1, agreed.count))
        }
        return result
    }
}
