// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct AppearanceSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            AppearanceView()
                .toolbar {
                    ToolbarItem(placement:.confirmationAction) {
                        Button("Listo") { dismiss() }
                    }
                }
        }.ondiaSheet()
    }
}

struct AppearanceView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.accessibilityReduceMotion) private var reduce
    @ScaledMetric(relativeTo:.footnote) private var thumbnail: CGFloat = 94
    @State private var cached: (id:String, url:URL?)?

    private var song: Track { r.current ?? r.db.tracks.first ?? Track.demos[0] }
    private var cover: URL? {
        if let art = r.artwork, r.current?.id == song.id { return art }
        return cached?.id == song.id ? cached?.url : nil
    }
    private var index: Int { Skin.names.firstIndex(of:r.settings.skin) ?? 0 }
    private var selection: Binding<String> {
        Binding(get:{ Skin.names[index] },set:{ choose($0) })
    }

    var body: some View {
        GeometryReader { area in
            let w = area.size.width, h = area.size.height
            let split = w >= 620 && (w > h || w >= 840) && !type.isAccessibilitySize
            let compact = h < 570
            let side = split ? min(w * 0.41, max(172,h-126),416) : min(w-42,max(174,h * 0.43),405)
            let layout = split ? AnyLayout(HStackLayout(spacing:24)) : AnyLayout(VStackLayout(spacing:16))
            ScrollView {
                layout {
                    showcase(side:max(120,side))
                        .frame(maxWidth:split ? 480 : .infinity)
                    VStack(spacing:compact ? 12 : 20) {
                        navigation
                        if !type.isAccessibilitySize { strip }
                        if r.settings.skin == "Surco" { turntable }
                        mode
                        if type.isAccessibilitySize { largeChoices }
                    }.frame(maxWidth:split ? 470 : 560)
                }
                .frame(maxWidth:split ? 1000 : 560)
                .padding(.horizontal,16).padding(.vertical,compact ? 8 : 18)
                .frame(maxWidth:.infinity,minHeight:h)
            }.scrollBounceBehavior(.basedOnSize)
        }
        .ondiaScreen()
        .navigationTitle("Personalizar")
        .navigationBarTitleDisplayMode(.inline)
        .sensoryFeedback(.selection,trigger:r.settings.skin)
        .task(id:song.id) {
            // Si aún no hay cola, reaprovecha la primera portada local sin abrir una conexión.
            let track = song
            guard r.current == nil || r.artwork == nil else { return }
            let url = await r.cover(track,online:false)
            if !Task.isCancelled { cached = (track.id,url) }
        }
    }

    private func choose(_ name: String) {
        guard name != r.settings.skin, Skin.names.contains(name) else { return }
        r.settings.skin = name
    }

    private func step(_ delta: Int) {
        let next = index + delta
        guard Skin.names.indices.contains(next) else { return }
        choose(Skin.names[next])
    }

    private func showcase(side: CGFloat) -> some View {
        VStack(spacing:10) {
            TabView(selection:selection) {
                ForEach(Skin.names,id:\.self) { name in
                    EditionArtwork(song:song,url:cover,side:side)
                        .environment(\.skin,Skin(name,dark:skin.dark))
                        .frame(maxWidth:.infinity,maxHeight:.infinity)
                        .tag(name)
                }
            }
            .tabViewStyle(.page(indexDisplayMode:.never))
            .frame(height:side+16)
            .background { PlayerBackdrop(song:song,url:cover) }
            .clipShape(RoundedRectangle(cornerRadius:20,style:.continuous))
            .accessibilityHidden(true)

            VStack(spacing:3) {
                Text(song.title)
                    .font(skin.heading(skin.name == "8 bits" ? 16 : 23))
                    .foregroundStyle(skin.ink)
                if !song.artist.isEmpty {
                    Text(song.artist).font(.subheadline).foregroundStyle(skin.muted)
                }
            }
            .multilineTextAlignment(.center)
            .lineLimit(type.isAccessibilitySize ? nil : 2)
            .fixedSize(horizontal:false,vertical:true)
            .accessibilityElement(children:.combine)
        }
    }

    private var navigation: some View {
        HStack(spacing:8) {
            arrow(-1)
            VStack(spacing:3) {
                Text(skin.name).font(.title3.bold()).foregroundStyle(skin.ink)
                Text("\(index+1) de \(Skin.names.count)").font(.footnote.monospacedDigit()).foregroundStyle(skin.muted)
            }
            .multilineTextAlignment(.center)
            .fixedSize(horizontal:false,vertical:true)
            .frame(maxWidth:.infinity)
            .accessibilityElement(children:.ignore)
            .accessibilityLabel("Diseño")
            .accessibilityValue("\(skin.name), \(index+1) de \(Skin.names.count). \(skin.previewDescription)")
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: step(1)
                case .decrement: step(-1)
                @unknown default: break
                }
            }
            arrow(1)
        }
    }

    private func arrow(_ delta: Int) -> some View {
        Button {
            step(delta)
        } label: {
            Image(systemName:delta < 0 ? "chevron.backward" : "chevron.forward")
                .font(.body.weight(.semibold))
                .frame(minWidth:32,minHeight:32)
        }
        .buttonBorderShape(.circle).glassAction()
        .frame(minWidth:44,minHeight:44)
        .disabled(!Skin.names.indices.contains(index + delta))
        .accessibilityLabel(delta < 0 ? "Diseño anterior" : "Diseño siguiente")
    }

    private var strip: some View {
        ScrollViewReader { reader in
            ScrollView(.horizontal) {
                HStack(alignment:.top,spacing:12) {
                    ForEach(Skin.names,id:\.self) { name in
                        choice(name,side:min(160,max(88,thumbnail))).id(name)
                    }
                }.scrollTargetLayout()
            }
            .scrollIndicators(.hidden)
            .scrollTargetBehavior(.viewAligned)
            .onChange(of:r.settings.skin,initial:true) { old,name in
                withAnimation(reduce || old == name ? nil : .easeInOut(duration:0.22)) {
                    reader.scrollTo(name,anchor:.center)
                }
            }
        }
    }

    private var largeChoices: some View {
        VStack(spacing:12) {
            ForEach(Skin.names,id:\.self) { name in
                choice(name,side:74)
            }
        }
    }

    private func choice(_ name: String,side: CGFloat) -> some View {
        let look = Skin(name,dark:skin.dark)
        let active = name == Skin.names[index]
        let large = type.isAccessibilitySize
        let layout = large ? AnyLayout(HStackLayout(spacing:14)) : AnyLayout(VStackLayout(spacing:7))
        let shape = RoundedRectangle(cornerRadius:14,style:.continuous)
        return Button {
            choose(name)
        } label: {
            layout {
                EditionArtwork(song:song,url:cover,side:min(100,side * 0.84))
                    .frame(width:side,height:side)
                    .background { StationPaper() }
                    .environment(\.skin,look)
                    .clipShape(shape)
                    .overlay { shape.strokeBorder(active ? skin.accent : skin.ink.opacity(0.20),lineWidth:active ? 3 : 1) }
                    .overlay(alignment:.topTrailing) {
                        if active {
                            Image(systemName:"checkmark.circle.fill")
                                .font(.system(size:20,weight:.bold))
                                .symbolRenderingMode(.palette)
                                .foregroundStyle(skin.paper,skin.accent)
                                .background(skin.paper,in:Circle())
                                .padding(5)
                        }
                    }
                VStack(alignment:large ? .leading : .center,spacing:4) {
                    Text(name).font(large ? .headline : .footnote.weight(.semibold))
                        .foregroundStyle(active ? skin.accent : skin.ink)
                    if large {
                        Text(look.previewDescription).font(.subheadline).foregroundStyle(skin.muted)
                    }
                }
                .multilineTextAlignment(large ? .leading : .center)
                .frame(maxWidth:.infinity,alignment:large ? .leading : .center)
                .fixedSize(horizontal:false,vertical:true)
            }
            .frame(width:large ? nil : side)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children:.ignore)
        .accessibilityLabel(name)
        .accessibilityValue(look.previewDescription)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private var turntable: some View {
        let speed = Binding<String>(
            get:{ r.settings.platterSpeed == "45" ? "45" : "33" },
            set:{ r.settings.platterSpeed = $0 }
        )
        let choices = Picker("Giro del plato",selection:speed) {
            Text("33⅓ rpm").tag("33")
                .accessibilityLabel("33 y un tercio revoluciones por minuto")
            Text("45 rpm").tag("45")
                .accessibilityLabel("45 revoluciones por minuto")
        }
        return VStack(alignment:.leading,spacing:8) {
            Text("Giro del plato").font(.headline).foregroundStyle(skin.ink)
            if type >= .xxLarge {
                choices.pickerStyle(.menu).labelsHidden().frame(minHeight:44)
            } else {
                choices.pickerStyle(.segmented)
            }
            Text(speed.wrappedValue == "45" ? "Cada vuelta recorre 1,33 s de música." : "Cada vuelta recorre 1,8 s de música.")
            Text("Mantén el dedo en el borde para frenar. Gira en ambos sentidos y suelta con impulso para acelerar.")
        }
        .font(.footnote).foregroundStyle(skin.muted)
        .fixedSize(horizontal:false,vertical:true)
        .frame(maxWidth:.infinity,alignment:.leading)
    }

    @ViewBuilder private var mode: some View {
        let options = Picker("Aspecto",selection:$r.settings.appearance) {
            ForEach(["Sistema","Claro","Oscuro"],id:\.self) { Text($0).tag($0) }
        }
        if type >= .xxLarge {
            options.pickerStyle(.menu).labelsHidden().accessibilityLabel("Aspecto").frame(minHeight:44)
        } else {
            options.pickerStyle(.segmented)
        }
    }
}

private extension Skin {
    var previewDescription: String {
        switch name {
        case "Surco": return "Tocadiscos con vinilo y aguja"
        case "Pulso": return "Ritmo y tipografía de alto contraste"
        case "Prisma": return "Portada con reflejos de cristal"
        case "Cinta": return "Casete y funda del álbum"
        case "Cyberpunk": return "Panel digital y escala luminosa"
        case "Brisa": return "Postal de la costa"
        case "8 bits": return "Consola de píxeles"
        case "Linde": return "Arco con ramas y hojas"
        case "Winamp": return "Pantalla de fósforo verde"
        case "iPod Classic": return "Pantalla y rueda táctil"
        default: return "Carátula sobre los colores del álbum"
        }
    }
}

private struct EditionArtwork: View {
    @Environment(\.skin) private var skin
    let song: Track
    let url: URL?
    let side: CGFloat

    var body: some View {
        Group {
            if skin.name == "iPod Classic" { wheel }
            else { Art(song:song,url:url,interactive:false) }
        }
        .frame(width:side,height:side)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    // El iPod usa la carátula sin filtro. La rueda distingue su miniatura de la original.
    private var wheel: some View {
        let metal = skin.dark ? Color(ink:0x45464b) : Color(ink:0xc2c5ca)
        let radius = side * 0.055
        return VStack(spacing:side*0.045) {
            HStack(spacing:side*0.025) {
                Art(song:song,url:url,interactive:false).frame(width:side*0.29,height:side*0.29)
                VStack(alignment:.leading,spacing:side*0.022) {
                    Text(song.title).font(.system(size:side*0.049,weight:.bold))
                    Text(song.artist).font(.system(size:side*0.043))
                    Capsule().fill(Color(ink:0x1468d1)).frame(height:side*0.019)
                }.lineLimit(1).foregroundStyle(.black)
            }
            .frame(width:side*0.61).padding(side*0.03)
            .background(.white,in:RoundedRectangle(cornerRadius:radius*0.6))
            .overlay { RoundedRectangle(cornerRadius:radius*0.6).strokeBorder(.black,lineWidth:side*0.014) }
            ZStack {
                Circle().fill(skin.dark ? Color(ink:0x101112) : .white)
                Circle().fill(metal).frame(width:side*0.2)
                Image(systemName:"forward.end.fill").offset(x:side*0.18)
                Image(systemName:"backward.end.fill").offset(x:-side*0.18)
                Image(systemName:"playpause.fill").offset(y:side*0.18)
                Text("MENU").font(.system(size:side*0.034,weight:.semibold)).offset(y:-side*0.18)
            }.frame(width:side*0.46,height:side*0.46)
                .font(.system(size:side*0.044)).foregroundStyle(skin.dark ? Color.white : .gray)
        }
        .padding(side*0.05)
        .background(metal.gradient,in:RoundedRectangle(cornerRadius:radius,style:.continuous))
    }
}
