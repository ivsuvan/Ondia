// SPDX-License-Identifier: GPL-3.0-only
// Enlazar Core/Vinyl*.swift y App/AudioScratch.swift con la ABI real de Ondia.
import Foundation

private func clip(_ value: Float? = nil) -> VinylPCM {
    let count = 16_000
    let samples = UnsafeMutablePointer<Float>.allocate(capacity: count)
    if let value { samples.initialize(repeating: value, count: count) }
    else {
        for i in 0..<count { (samples+i).initialize(to: Float(i-8_000)/8_000) }
    }
    return VinylPCM(taking: samples, count: count, rate: 8_000, start: 4)
}

private actor PendingReads {
    private var waiting: [URL:CheckedContinuation<VinylPCM?,Never>] = [:]

    func read(_ url: URL) async -> VinylPCM? {
        await withCheckedContinuation { waiting[url] = $0 }
    }

    func ready(_ url: URL) -> Bool { waiting[url] != nil }

    func finish(_ url: URL, with value: Float) {
        waiting.removeValue(forKey:url)!.resume(returning: clip(value))
    }
}

@main struct VinylTests {
    static func main() async {
        gesture()
        await decoding()
        await publications()
        print("OK · Surco, giro en ambos sentidos, freno, impulso, PCM tardío y render concurrente")
    }

    static func gesture() {
        precondition(VinylWindow(center: .nan, sampleRate: 44_100, length: 10) == nil)
        precondition(VinylWindow(center: 1, sampleRate: 192_001, length: 400_000) == nil)
        let short = VinylWindow(center: 0.1, sampleRate: 48_000, length: 5_000)!
        precondition(short.first == 0 && short.count == 5_000)
        let tail = VinylWindow(center: 59, sampleRate: 48_000, length: 60*48_000)!
        precondition(tail.first == 40*48_000 && tail.count == 20*48_000)
        for option: String? in [nil, "33", "45"] {
            let period = VinylTurn.seconds(option)
            var hand = VinylTurn(origin: 11, duration: 50, period: period, angle: 0, time: 0)
            for i in 1...40 {
                let t = Double(i)*Double.pi/20
                hand.move(angle: atan2(sin(t),cos(t)), at: Double(i)*0.02)
            }
            precondition(abs(hand.position - 11 - (option == "45" ? 4.0/3 : 1.8)) < 0.00001)
            precondition(hand.rate(at: 0.8) > 0 && hand.rate(at: 0.901) == 0)
            hand.move(angle: -0.5, at: 0.82)
            precondition(hand.velocity < 0)
            let before = hand.position
            hand.move(angle: nil, at: 0.84)
            hand.move(angle: .pi, at: 0.86)
            precondition(hand.position == before && hand.velocity == 0)
            for i in 1...90 { hand.move(angle: .pi + Double(i), at: 1+0.01*Double(i)) }
            precondition(hand.position == 19)
            for i in 1...130 { hand.move(angle: .pi + Double(90-i), at: 2+0.01*Double(i)) }
            precondition(hand.position == 3)
        }
        let boost = VinylLaunch(base: 0.7, velocity: 5, now: 3)!
        precondition(boost.multiplier(at: 3) == 2 && boost.multiplier(at: 3.75) == nil)
        precondition(abs(boost.multiplier(at: 3.37)! - 1.25) < 0.00001)
        precondition(VinylLaunch(base: 1, velocity: -3, now: 0) == nil)
        precondition(VinylLaunch(base: 1.4, velocity: 2, now: 0) == nil)
    }

    @MainActor static func decoding() async {
        let pending = PendingReads()
        let deck = AudioScratch { url,_ in await pending.read(url) }
        let a = URL(fileURLWithPath:"/A"), b = URL(fileURLWithPath:"/B")
        let stream = URL(string:"https://example.invalid/audio")!
        deck.prepare(stream, at: 5)
        let first = deck.begin(at: 5, now: 0)
        precondition(deck.move(session: first.session, to: 5.7, now: 0.02))
        var out = [Float](repeating: 1, count: 240)
        precondition(!deck.render.render(into: &out, frames: 240) && out.allSatisfy { $0 == 0 })
        let streamingRead = await pending.ready(stream)
        precondition(!streamingRead)
        deck.prepare(a, at: 5)
        while !(await pending.ready(a)) { await Task.yield() }
        deck.clear()
        deck.prepare(b, at: 5)
        let next = deck.begin(at: 5, now: 1)
        precondition(!deck.move(session: first.session, to: 2, now: 1.1))
        precondition(deck.move(session: next.session, to: 5.3, now: 1.1))
        while !(await pending.ready(b)) { await Task.yield() }
        await pending.finish(b, with: 0.75)
        for _ in 0..<500 {
            await Task.yield()
            if deck.render.render(into: &out, frames: 240) { break }
        }
        precondition(out.last! > 0.1)
        await pending.finish(a, with: -0.75)
        for _ in 0..<10 { await Task.yield() }
        precondition(deck.render.render(into: &out, frames: 240) && out.last! > 0.1)
        precondition(deck.end()?.position == 5.3)
        precondition(!deck.render.render(into: &out, frames: 240) && out.allSatisfy { $0 == 0 })
        deck.clear()
    }

    @MainActor static func publications() async {
        let engine = VinylRender()
        var out = [Float](repeating: 1, count: 960)
        let slope = clip()
        engine.publish(session: 1, origin: 5, target: 5.8, clip: slope)
        precondition(engine.render(into: &out, frames: 960) && out.last! > 0)
        engine.publish(session: 1, origin: 5, target: 4.2, clip: slope)
        for _ in 0..<5 { precondition(engine.render(into: &out, frames: 960)) }
        precondition(out.last! < -0.1)
        for _ in 0..<24 { precondition(engine.render(into: &out, frames: 960)) }
        precondition(out.allSatisfy { abs($0) < 0.0001 })
        engine.publish(session: 2, origin: 5, target: 5, clip: slope)
        precondition(engine.render(into: &out, frames: 960) && out.allSatisfy { $0 == 0 })

        // Un único consumidor como AVAudioSourceNode. Soltar y renovar con
        // frecuencia fuerza la reutilización de huecos durante la lectura.
        let consumer = Task.detached {
            var samples = [Float](repeating: 1, count: 128)
            for _ in 0..<15_000 {
                _ = engine.render(into: &samples, frames: 128)
                precondition(samples.allSatisfy { $0.isFinite && abs($0) <= 1 })
            }
        }
        for i in 0..<25_000 {
            if i % 19 == 0 { engine.silence() }
            engine.publish(session: UInt64(3+i/4), origin: 5, target: i%2 == 0 ? 4.5 : 5.5,
                           clip: i%3 == 0 ? slope : clip(0.6))
        }
        await consumer.value
        engine.silence()
    }
}
