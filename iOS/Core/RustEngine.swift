// SPDX-License-Identifier: GPL-3.0-only
// Los relojes del motor compartido usan milisegundos internamente. La ABI
// de iOS usa segundos de archivo para interoperar con AVFoundation.
enum RustEngine {
    typealias Analysis = OndiaAnalysis
    typealias Mix = OndiaMix

    static var abi: UInt32 { ondia_ios_abi() }

    /// Ventana de 5 a 31 segundos de PCM mono. Ejecutar fuera del hilo de audio.
    static func analyze(_ mono: [Float], sampleRate: Int, start: Double = 0) -> Analysis {
        mono.withUnsafeBufferPointer {
            ondia_ios_analyze($0.baseAddress, $0.count, sampleRate, start)
        }
    }

    /// BPM por mayoría entre ventanas independientes. Cero indica un pulso incierto.
    static func consensus(_ readings: [Analysis]) -> Double {
        readings.withUnsafeBufferPointer { ondia_ios_consensus($0.baseAddress, $0.count) }
    }

    /// Ganancia en dB a partir de potencias medias por bloque y pico lineal.
    static func gain(_ blocks: [Double], peak: Double) -> Double {
        blocks.withUnsafeBufferPointer { ondia_ios_gain($0.baseAddress, $0.count, peak) }
    }

    /// Fases absolutas. Duración en segundos reales y límite en porcentaje.
    static func plan(
        outDuration: Double, inDuration: Double, position: Double = 0,
        rate: Double = 1, seconds: Double = 8, limit: Double = 8,
        outBPM: Double = 0, outPhase: Double = 0, inBPM: Double = 0, inPhase: Double = 0,
        wide: Bool = true
    ) -> Mix? {
        let mix = ondia_ios_plan(outDuration, inDuration, position, rate, seconds,
                                 limit, outBPM, outPhase, inBPM, inPhase, wide)
        return mix.end > mix.start ? mix : nil
    }

    /// Cero indica que conviene terminar la locución antes de lanzar la pista.
    static func djWindow(intro: Double, duration: Double, rate: Double = 1) -> Double {
        ondia_ios_dj_window(intro, duration, rate)
    }

    static func remaining(onset: Double, position: Double, rate: Double = 1) -> Double {
        ondia_ios_remaining(onset, position, rate)
    }
}

extension OndiaMix {
    /// Progreso de la curva según el reloj de la saliente, de 0 a 1.
    func progress(at position: Double) -> Double { ondia_ios_progress(self, position) }

    /// Corrección de deriva relativa a la velocidad de la saliente.
    func correctedRatio(at position: Double, incomingPosition: Double, limit: Double = 8,
                        inBPM: Double) -> Double {
        ondia_ios_compensate(self, position, incomingPosition, limit, inBPM)
    }
}
