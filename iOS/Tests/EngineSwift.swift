import Foundation

@main
struct EngineTests {
    static func checkScratch() {
        var mailbox: UInt64 = 0
        ondia_atomic_store(&mailbox, UInt64.max)
        precondition(ondia_atomic_load(&mailbox) == UInt64.max)
        var needle = OndiaNeedle(cursorMS: 33_500, speed: 0, amplitude: 0)
        let clip = [Float](repeating: 0.5, count: 44_100)
        var out = [Float](repeating: -1, count: 512)
        clip.withUnsafeBufferPointer { pcm in
            out.withUnsafeMutableBufferPointer { buffer in
                precondition(ondia_ios_scratch(&needle, pcm.baseAddress, pcm.count, 44_100,
                                               33_000, 33_850, 0.5, buffer.baseAddress, buffer.count))
            }
        }
        precondition(needle.cursorMS > 33_500 && needle.speed > 0 && needle.amplitude > 0)
        precondition(out.allSatisfy { $0 > 0 && $0 <= 0.25 })
    }

    static func main() {
        precondition(RustEngine.abi == 200)
        checkScratch()
        precondition(RustEngine.analyze([], sampleRate: -1).bpm == 0)
        precondition(RustEngine.gain([0.01], peak: 0.4) == 2)
        precondition(RustEngine.gain([], peak: 0.4) == 0)
        precondition(RustEngine.consensus([]) == 0)
        // Pulsos sintéticos a 120 BPM. El análisis empieza 24 s dentro del tema.
        let rate = 16_000
        var pcm = [Float](repeating: 0, count: 18 * rate)
        for start in stride(from: 2_720, to: pcm.count - 800, by: rate / 2) {
            for i in 0..<800 {
                let x = Double(i)
                pcm[start + i] = Float(exp(-x / 130) * sin(x * 0.07))
            }
        }
        let silence = VocalDetector.detect([Float](repeating: 0, count: rate * 3), sampleRate: rate)
        precondition(silence.first == nil && silence.last == nil)
        let beat = RustEngine.analyze(pcm, sampleRate: rate, start: 24)
        precondition(abs(beat.bpm - 120) < 0.1 && beat.confidence > 0.45)
        precondition(abs((beat.phase - 24.17).remainder(dividingBy: 0.5)) < 0.015)
        precondition(abs(RustEngine.consensus([beat, beat]) - 120) < 0.1)
        precondition(beat.gainDB.isFinite && beat.peak > 0)
        let mix = RustEngine.plan(outDuration: 180, inDuration: 130,
                                  outBPM: 120, inBPM: 119)!
        precondition(mix.pattern == 1 && abs(mix.ratio - 120.0 / 119) < 1e-8)
        precondition(mix.progress(at: mix.start - 1) == 0)
        precondition(mix.progress(at: mix.end + 1) == 1)
        precondition(mix.correctedRatio(at: mix.start + 1, incomingPosition: mix.ratio,
                                        inBPM: 119) == mix.ratio)
        precondition(RustEngine.plan(outDuration: 60, inDuration: 40, position: 59) == nil)
        precondition(RustEngine.djWindow(intro: 5, duration: 60, rate: 1.25) == 2.8)
        precondition(RustEngine.djWindow(intro: 0, duration: 60) == 0)
        precondition(RustEngine.remaining(onset: 10, position: 8.3) == 1)
        print("OK · Swift → C → Rust")
    }
}
