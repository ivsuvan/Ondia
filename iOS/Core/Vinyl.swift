// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// Un mismo reloj en segundos de archivo mueve la etiqueta, el brazo y el audio.
struct VinylTurn {
    static func seconds(_ rpm: String?) -> Double { rpm == "45" ? 4.0 / 3.0 : 1.8 }

    let origin: Double
    let period: Double
    private let lower: Double
    private let upper: Double
    private var angle: Double?
    private var time: Double
    private(set) var position: Double
    private(set) var velocity = 0.0

    init(origin: Double, duration: Double, period: Double, angle: Double, time: Double) {
        self.origin = origin
        self.period = period
        position = origin
        lower = max(0, origin - 8)
        upper = max(origin, min(duration - 0.05, origin + 8))
        self.angle = angle
        self.time = time
    }

    /// Al atravesar el centro se pierde la referencia angular. Recuperarla
    /// sin sumar el medio giro entre los dos extremos del diámetro.
    mutating func move(angle next: Double?, at now: Double) {
        defer { angle = next; time = now }
        guard let angle, let next else { velocity = 0; return }
        let delta = atan2(sin(next - angle), cos(next - angle))
        let moved = min(upper, max(lower, position + delta * period / (2 * .pi)))
        let dt = min(0.08, max(0.005, now - time))
        let instant = min(5, max(-5, (moved - position) / dt))
        velocity = instant * velocity < 0 || now - time >= 0.09 ? instant : 0.38 * velocity + 0.62 * instant
        position = moved
    }

    func rate(at now: Double) -> Double { now - time < 0.09 ? velocity : 0 }
}

struct VinylLaunch {
    let start: Double
    private let extra: Double

    init?(base: Double, velocity: Double, now: Double) {
        let peak = min(1.4, velocity)
        guard base > 0, velocity.isFinite, peak > base + 0.025 else { return nil }
        start = now
        extra = peak / base - 1
    }

    func multiplier(at now: Double) -> Double? {
        let left = min(1, 1 - (now - start) / 0.74)
        return left > 0 ? 1 + extra * left * left : nil
    }
}

/// 20 segundos como máximo. Adelantamos la primera ventana para cubrir
/// también los ocho segundos posteriores al siguiente refresco.
struct VinylWindow {
    let first: Int64
    let count: Int

    init?(center: Double, sampleRate: Double, length: Int64) {
        guard center.isFinite, center >= 0, length > 1, (8_000...192_000).contains(sampleRate),
              center < Double(length) / sampleRate else { return nil }
        let span = Int64(20 * sampleRate)
        first = max(0, min(length - span, Int64(max(0, center - 10) * sampleRate)))
        count = Int(min(length, span))
    }
}
