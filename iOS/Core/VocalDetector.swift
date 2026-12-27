// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// Modelo de canto de Ondia. El paquete contiene los pesos y sus créditos.
/// La inferencia se ejecuta en el análisis previo y no guarda el PCM.
enum VocalDetector {
    private static let weights: Data? = {
        guard let url = Bundle.main.url(forResource: "vocal", withExtension: "bin")
        else { return nil }
        return try? Data(contentsOf: url, options: .mappedIfSafe)
    }()

    /// Marcas en segundos respecto al principio de la ventana. Cero protege
    /// toda la entrada. Un valor nil permite consultar la letra sincronizada.
    static func detect(_ mono: [Float], sampleRate: Int) -> (first: Double?, last: Double?) {
        guard !Task.isCancelled, let weights else { return (nil, nil) }
        let cue = mono.withUnsafeBufferPointer { pcm in
            weights.withUnsafeBytes { bytes in
                ondia_ios_vocals(pcm.baseAddress, pcm.count, sampleRate,
                                 bytes.bindMemory(to: UInt8.self).baseAddress, bytes.count)
            }
        }
        return (cue.first < 0 ? nil : cue.first, cue.last < 0 ? nil : cue.last)
    }
}
