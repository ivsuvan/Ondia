// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// El reloj, la aguja y el gesto usan la misma posición, incluso si la pista
/// dura menos de un segundo. Sin duración conocida no hay nada que buscar.
struct DialScale {
    static let inset: CGFloat = 2
    let duration: Double
    let elapsed: Double
    var fraction: Double { duration > 0 ? elapsed / duration : 0 }
    var remaining: Double { (duration - elapsed).rounded(.up) }

    init(second: Double, duration: Double) {
        self.duration = duration.isFinite && duration > 0 && duration < 1e9 ? duration : 0
        elapsed = second.isFinite ? min(max(0,second),self.duration) : 0
    }

    func position(_ x: CGFloat, width: CGFloat) -> Double? {
        guard duration > 0, width.isFinite, width > 0, x.isFinite else { return nil }
        return max(0,min(1,Double(x / width))) * duration
    }

    func touch(_ x: CGFloat, width: CGFloat, translation: CGSize = .zero) -> Double? {
        guard translation.width.isFinite, translation.height.isFinite else { return nil }
        if abs(translation.height) > 6 && abs(translation.height) >= abs(translation.width) { return nil }
        return position(x - Self.inset, width:width - 2*Self.inset)
    }

    /// Subdivisiones de 1, 2, 5… segundos. Para podcasts se usan minutos y horas.
    func ticks(width: CGFloat) -> [(position: CGFloat, major: Bool)] {
        guard duration > 0, width.isFinite, width > 0 else { return [] }
        let count = max(1,min(128,Int(min(640,width)/5)))
        let steps: [Double] = [1,2,5,10,15,30,60,120,300,600,900,1800,3600,7200,18000,36000]
        let step = steps.first { duration / $0 <= Double(count) } ?? duration / Double(count)
        let every = [10.0, 600.0].contains(step) ? 6 : [15.0, 900.0].contains(step) ? 4 : 5
        var ticks: [(CGFloat,Bool)] = []
        for i in 0...count {
            let time = Double(i) * step
            if time >= duration { break }
            let x = width * CGFloat(time / duration)
            if i == 0 || width - x >= 3 { ticks.append((x,i.isMultiple(of:every))) }
        }
        ticks.append((width,true))
        return ticks
    }

    /// La envolvente de Analysis.summarize está comprimida con una raíz
    /// cuarta. La media conserva los silencios entre golpes y el pico evita
    /// que un ataque breve desaparezca por completo al reducir la anchura.
    static func columns(_ data: Data?, limit: Int) -> [CGFloat] {
        guard let data, !data.isEmpty, limit > 0, let peak = data.max(), peak != 0 else { return [] }
        let count = min(limit,data.count,256)
        let energy: [CGFloat] = (0..<count).map { i in
            let a = data.startIndex + i * data.count / count
            let b = data.startIndex + (i+1) * data.count / count
            var sum: CGFloat = 0, highest: CGFloat = 0
            for byte in data[a..<b] {
                let sample = CGFloat(byte) / CGFloat(peak)
                let power = sample * sample * sample * sample
                sum += power
                highest = max(highest,power)
            }
            return 0.75 * sum / CGFloat(b-a) + 0.25 * highest
        }
        guard let top = energy.max(), top > 0 else { return [] }
        return energy.map { $0/top }
    }
}
