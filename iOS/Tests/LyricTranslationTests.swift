// SPDX-License-Identifier: GPL-3.0-only
import Foundation

@main struct LyricTranslationTests {
    static func main() async throws {
        func language(_ languages: [String], fallback: String = "en_US") -> String {
            LyricTranslation.target(preferred:languages,fallback:fallback)
        }
        precondition(language(["ca-ES","es-ES"]) == "ca-ES")
        precondition(language(["zh-Hant-HK","en-US"]) == "zh-Hant-HK")
        precondition(language(["pt_BR"]) == "pt-BR")
        precondition(language(["", "und","pl-PL"]) == "pl-PL")
        precondition(language([],fallback:"sr_Latn_RS") == "sr-Latn-RS")
        precondition(language(["ar-SA-u-ca-islamic"]) == "ar-SA")

        // Un verso repetido usa una traducción y mantiene cada marca propia.
        let timed = Line.parse("[offset:250]\n[00:02.50][00:13] Uno\n[00:04.25] Dos\n[00:06] Tres")
        let labels = try await LyricTranslation.captions(for:timed) { batch in
            precondition(batch == ["Uno","Dos","Tres"])
            return ["  One  ", " ( Two ) ", "Three"]
        }
        precondition(labels == [0:"(One)",1:"(Two)",2:"(Three)",3:"(One)"])
        precondition(timed.map(\.time) == [2.25,4.0,5.75,12.75])
        precondition(timed.map(\.text) == ["Uno","Dos","Tres","Uno"])

        // Sin marcas, la posición original sigue siendo la referencia.
        let plain = Line.parse("Uno\nDos\nTres\nCuatro\nCinco\nSeis\nSiete\nOcho")
        let subtitles = try await LyricTranslation.captions(for:plain) { _ in
            ["Uno","((Two))","   ","Cuatro","()","（六）","(Siete)", "  Lín.\n 8  "]
        }
        precondition(plain.allSatisfy { $0.time == nil })
        precondition(subtitles == [1:"(Two)",5:"(六)",7:"(Lín. 8)"])

        let blank = Line(id:101,time:10,text:" \n ")
        let skipped = try await LyricTranslation.captions(for:[blank]) { _ in fatalError("Línea vacía enviada") }
        precondition(skipped.isEmpty)
        let mixed = try await LyricTranslation.captions(for:[blank,Line(id:555,time:12,text:"A")]) { batch in
            precondition(batch == ["A"])
            return ["B"]
        }
        precondition(mixed == [555:"(B)"])

        let many = (0..<80).map { Line(id:$0,time:Double($0),text:"Fila \($0)") }
        var batchSizes = [Int]()
        let blocks = try await LyricTranslation.captions(for:many) { batch in
            batchSizes.append(batch.count)
            return batch.map { "Tr. " + $0 }
        }
        precondition(batchSizes == [36,36,8])
        precondition(blocks.count == many.count && blocks[79] == "(Tr. Fila 79)")
        do {
            _ = try await LyricTranslation.captions(for:timed) { _ in ["Un solo resultado"] }
            fatalError("Se aceptó una respuesta incompleta")
        } catch is Notice {}

        let interrupted = Task {
            try await LyricTranslation.captions(for:many) { batch in
                withUnsafeCurrentTask { $0?.cancel() }
                return batch.map { "B " + $0 }
            }
        }
        do {
            _ = try await interrupted.value
            fatalError("Se usó una traducción cancelada")
        } catch is CancellationError {}
        print("OK · idioma automático, LRC, texto libre, repeticiones, anotaciones, lotes y cancelación")
    }
}
