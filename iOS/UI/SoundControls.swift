// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct Level: View {
    @Environment(\.skin) private var skin
    let label: String
    @Binding var value: Double
    let range: ClosedRange<Double>
    let step: Double
    let unit: String

    // Las copias de otras plataformas pueden admitir valores fuera del recorrido de iOS.
    private var sliderValue: Binding<Double> {
        Binding(get: { min(range.upperBound, max(range.lowerBound, value)) }, set: { value = $0 })
    }

    private var reading: String {
        let places = step >= 1 ? 0 : 2
        let formatted = value.formatted(.number.precision(.fractionLength(places)).locale(Locale(identifier: "es_ES")))
        let sign = unit == "dB" && value > 0 ? "+" : ""
        return "\(sign)\(formatted) \(unit)"
    }

    var body: some View {
        VStack(spacing: 0) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .firstTextBaseline) {
                    Text(label).fixedSize()
                    Spacer(minLength: 4)
                    valueLabel
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(label)
                    valueLabel
                }.frame(maxWidth: .infinity, alignment: .leading)
            }.accessibilityHidden(true)
            Slider(value: sliderValue, in: range, step: step)
                .frame(minHeight: 44)
                .accessibilityLabel(label)
                .accessibilityValue(reading)
        }.padding(.top, 5)
    }

    @ViewBuilder private var valueLabel: some View {
        let text = Text(reading).monospacedDigit().foregroundStyle(skin.accent)
        if unit == "dB" && range.contains(0) {
            text.contentShape(Rectangle()).onTapGesture(count: 2) { value = 0 }
        } else {
            text
        }
    }
}

enum EQPreset: String, CaseIterable {
    case flat = "Plano", rock = "Rock", pop = "Pop", live = "Directo", classical = "Clásica"
    case dance = "Electrónica", bass = "Graves", speech = "Voces"

    // Adaptaciones de los perfiles de diez bandas a los cinco filtros de AVAudioEngine.
    var gains: [Double] {
        switch self {
        case .flat: return [0, 0, 0, 0, 0]
        case .rock: return [5, 1, -2, 4, 5]
        case .pop: return [-2, 3, 4, 0, -1]
        case .live: return [-3, 2, 4, 3, 1]
        case .classical: return [0, 0, 0, -1, -4]
        case .dance: return [5, 3, -2, 2, 3]
        case .bass: return [5, 3, 0, 0, 0]
        case .speech: return [-4, -2, 3, 4, 0]
        }
    }

    static func name(for gains: [Double]) -> String {
        allCases.first(where: { $0.gains == gains })?.rawValue ?? "Personalizado"
    }
}

struct SoundView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var typeSize
    private let bands = ["60 Hz", "230 Hz", "910 Hz", "3,6 kHz", "12 kHz"]
    private let short = ["60", "230", "910", "3,6k", "12k"]

    var body: some View {
        Form {
            eq
            Section {
                Toggle("Nivelar la música", isOn: $r.settings.normalize)
                if r.settings.normalize, let t = r.current, let m = r.db.measures[t.id] {
                    gainSummary(t, analysis: m)
                }
                Level(label: "Volumen del DJ", value: $r.settings.djDB, range: -24...18, step: 1, unit: "dB")
                Level(label: "Velocidad", value: $r.settings.speed, range: 0.7...1.4, step: 0.05, unit: "×")
            } header: {
                DeskHeading("Reproducción", 2)
            } footer: {
                if r.settings.normalize { Text("Ondia equilibra los temas al reproducirlos sin cambiar tus archivos.") }
            }.listRowBackground(skin.panel)
            Section {
                Toggle("Mezclar al cambiar de tema", isOn: $r.settings.mix)
                if r.settings.mix {
                    Level(label: "Fundido", value: $r.settings.mixSeconds, range: 1...30, step: 1, unit: "s")
                    Toggle("Combinar tempos muy distintos", isOn: $r.settings.wideMix)
                }
                Toggle("Aleatorio por estilos", isOn: $r.settings.grouping)
                Picker("Al terminar", selection: $r.settings.loop) {
                    Text("Parar al final de la cola").tag(0)
                    Text("Repetir la cola").tag(1)
                    Text("Repetir el tema").tag(2)
                }
            } header: {
                DeskHeading("Mezcla y cola", 3)
            } footer: {
                if r.settings.grouping { Text("En la próxima sesión aleatoria, Ondia agrupará canciones por estilo o tempo y alternará intérpretes.") }
            }.listRowBackground(skin.panel)
        }.deskSurface()
    }

    private func gainSummary(_ t: Track, analysis: Analysis) -> some View {
        HStack(spacing: 12) {
            Thumb(t: t).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Marquee(label: t.title).font(.subheadline.weight(.medium))
                let gain = analysis.gainDB.formatted(.number.precision(.fractionLength(1)).locale(Locale(identifier: "es_ES")))
                Text("Ajuste calculado de \(gain) dB").font(.footnote).foregroundStyle(skin.muted)
            }
        }.accessibilityElement(children: .combine)
    }

    private func band(_ i: Int) -> Binding<Double> {
        Binding(get: {
            r.settings.eq.indices.contains(i) ? min(12, max(-12, r.settings.eq[i])) : 0
        }, set: { v in
            var eq = Array((r.settings.eq + EQPreset.flat.gains).prefix(bands.count))
            eq[i] = v
            r.settings.eq = eq
        })
    }

    private var eq: some View {
        Section {
            Menu {
                ForEach(EQPreset.allCases, id: \.self) { preset in
                    Button { r.settings.eq = preset.gains } label: {
                        if r.settings.eq == preset.gains {
                            Label(preset.rawValue, systemImage: "checkmark")
                        } else { Text(preset.rawValue) }
                    }
                }
            } label: {
                HStack {
                    Text("Perfil").foregroundStyle(skin.ink)
                    Spacer()
                    Text(EQPreset.name(for: r.settings.eq))
                    Image(systemName: "chevron.up.chevron.down").font(.caption.bold())
                }.frame(minHeight: 38)
            }
            if typeSize.isAccessibilitySize {
                horizontalEQ
            } else {
                ViewThatFits(in: .horizontal) {
                    mixer.frame(minWidth: 232)
                    horizontalEQ
                }
            }
            Button("Restablecer ecualizador") { r.settings.eq = EQPreset.flat.gains }
                .disabled(r.settings.eq == EQPreset.flat.gains)
        } header: {
            DeskHeading("Ecualizador", 1)
        } footer: {
            if !typeSize.isAccessibilitySize {
                Text("Cada banda admite de −12 a +12 dB. Toca dos veces el valor de una banda para dejarla a cero.")
            }
        }.listRowBackground(skin.panel)
    }

    private var horizontalEQ: some View {
        VStack {
            ForEach(bands.indices, id: \.self) { i in
                Level(label: bands[i], value: band(i), range: -12...12, step: 1, unit: "dB")
            }
        }
    }

    private var mixer: some View {
        HStack(spacing: 0) {
            ForEach(bands.indices, id: \.self) { i in
                let value = Int(band(i).wrappedValue.rounded())
                VStack(spacing: 4) {
                    Text(value > 0 ? "+\(value)" : "\(value)")
                        .font(.subheadline.monospacedDigit().bold()).foregroundStyle(skin.accent)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .contentShape(Rectangle())
                        .onTapGesture(count: 2) { band(i).wrappedValue = 0 }
                        .accessibilityHidden(true)
                    Slider(value: band(i), in: -12...12, step: 1)
                        .frame(width: 142, height: 44)
                        .rotationEffect(.degrees(-90))
                        .frame(width: 44, height: 142)
                        .accessibilityLabel(bands[i])
                        .accessibilityValue("\(value) dB")
                        .accessibilityAction(named: "Restablecer banda") { band(i).wrappedValue = 0 }
                    Text(short[i]).font(.caption.monospacedDigit()).foregroundStyle(skin.muted)
                        .lineLimit(1).minimumScaleFactor(0.7).frame(minHeight: 44).accessibilityHidden(true)
                }
                .frame(maxWidth: .infinity)
            }
        }
        .background { Rectangle().fill(skin.muted.opacity(0.32)).frame(height: 1) }
    }
}
