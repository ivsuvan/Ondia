// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// Una traducción es una anotación de cada fila, independiente del texto y
/// del reloj del LRC. Las repeticiones del estribillo tienen sus propios ID.
enum LyricTranslation {
    // Las preferencias de idioma del proceso respetan la elección por app
    // de iOS. Las localizaciones del bundle solo indican qué recursos existen.
    static func target(preferred: [String] = Locale.preferredLanguages, fallback: String) -> String {
        for raw in preferred + [fallback] {
            let code = raw.trimmingCharacters(in:.whitespacesAndNewlines)
            guard !code.isEmpty else { continue }
            let tag = Locale(identifier:code).identifier(.bcp47)
            guard let language = tag.split(separator:"-").first, language != "und",
                  (2...3).contains(language.count), language.allSatisfy({ $0.isASCII && $0.isLetter }) else { continue }
            // Las extensiones de calendario y las preferencias de formato
            // del dispositivo no forman parte del idioma de la petición.
            return tag.split(separator:"-").prefix(while:{ $0.count > 1 }).joined(separator:"-")
        }
        return Locale.current.language.languageCode?.identifier ?? fallback
    }

    /// Solo se envían líneas con texto. Una respuesta truncada invalida el lote
    /// completo para no desplazar las traducciones de las siguientes líneas.
    static func captions(for rows: [Line], request: ([String]) async throws -> [String]) async throws -> [Int:String] {
        let originals = rows.map { $0.text.trimmingCharacters(in:.whitespacesAndNewlines) }
        var seen = Set<String>()
        let unique = originals.filter { !$0.isEmpty && seen.insert($0).inserted }
        var byText = [String:String]()
        for start in stride(from:0,to:unique.count,by:36) {
            try Task.checkCancellation()
            let batch = Array(unique[start..<min(start+36,unique.count)])
            let result = try await request(batch)
            try Task.checkCancellation()
            guard result.count == batch.count else {
                throw Notice("La traducción perdió la sincronía. Inténtalo otra vez.")
            }
            for (source,translated) in zip(batch,result) {
                guard let text = caption(translated,original:source) else { continue }
                byText[source] = text
            }
        }
        var captions = [Int:String]()
        for (row,original) in zip(rows,originals) { captions[row.id] = byText[original] }
        return captions
    }

    private static func caption(_ translation: String, original: String) -> String? {
        var text = translation.split(whereSeparator:\.isWhitespace).joined(separator:" ")
        let source = original.split(whereSeparator:\.isWhitespace).joined(separator:" ")
        guard text != source else { return nil }
        // El guionista a veces ya devuelve el paréntesis o lo duplica.
        while (text.first == "(" && text.last == ")") || (text.first == "（" && text.last == "）") {
            text = text.dropFirst().dropLast().trimmingCharacters(in:.whitespacesAndNewlines)
        }
        guard !text.isEmpty, text != source, "(\(text))" != source else { return nil }
        return "(\(text))"
    }
}
