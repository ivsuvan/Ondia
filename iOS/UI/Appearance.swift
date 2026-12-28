// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct AppearanceSheet: View {
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            AppearanceView()
                .toolbar { ToolbarItem(placement:.confirmationAction) { Button("Listo") { dismiss() } } }
        }.ondiaSheet()
    }
}

struct AppearanceView: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @Environment(\.dynamicTypeSize) private var type
    @Environment(\.accessibilityReduceMotion) private var reduce
    @Namespace private var selection
    var body: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:22) {
                Picker("Aspecto",selection:$r.settings.appearance) {
                    ForEach(["Sistema","Claro","Oscuro"],id:\.self) { Text($0).tag($0) }
                }.pickerStyle(.segmented).padding(.top,12)
                let columns = [GridItem(.adaptive(minimum:type.isAccessibilitySize ? 245 : 142),spacing:14)]
                LazyVGrid(columns:columns,spacing:18) {
                    ForEach(Skin.names,id:\.self) { name in
                        let picked = name == skin.name
                        let look = Skin(name,dark:skin.dark)
                        Button {
                            withAnimation(reduce ? nil : .snappy(duration:0.28)) { r.settings.skin = name }
                        } label: {
                            VStack(alignment:.leading,spacing:8) {
                                SkinSample(song:r.current ?? Track.demos[0],url:r.current != nil ? r.artwork : Bundle.main.url(forResource:"demo1",withExtension:"jpg"))
                                    .environment(\.skin,look)
                                    .overlay {
                                        if picked {
                                            RoundedRectangle(cornerRadius:18,style:.continuous).strokeBorder(skin.accent,lineWidth:3)
                                                .matchedGeometryEffect(id:"selection",in:selection)
                                        }
                                    }
                                HStack(spacing:4) {
                                    Text(name).font(.subheadline.weight(.semibold))
                                    Spacer(minLength:0)
                                    if picked { Image(systemName:"checkmark.circle.fill").foregroundStyle(skin.accent) }
                                }.foregroundStyle(skin.ink).padding(.horizontal,4)
                            }
                        }.buttonStyle(.plain).accessibilityElement(children:.ignore).accessibilityLabel(name)
                            .accessibilityAddTraits(picked ? .isSelected : [])
                    }
                }
            }.padding(.horizontal,16).padding(.bottom,24).frame(maxWidth:870)
                .frame(maxWidth:.infinity)
        }.ondiaScreen().navigationTitle("Personalizar").navigationBarTitleDisplayMode(.inline)
    }
}

private struct SkinSample: View {
    @Environment(\.skin) private var skin
    let song: Track
    let url: URL?
    var body: some View {
        Color.clear.aspectRatio(0.82,contentMode:.fit)
            .background { StationPaper() }
            .overlay {
                GeometryReader { geo in
                    let d = min(geo.size.width*0.8,geo.size.height*0.66)
                    VStack(spacing:5) {
                        Art(song:song,url:url,interactive:false).frame(width:d,height:d)
                        Text(song.title).font(.custom(skin.displayFace,fixedSize:skin.name == "8 bits" ? 11 : 16))
                            .lineLimit(1).minimumScaleFactor(0.55).foregroundStyle(skin.ink)
                        if skin.name == "iPod Classic" {
                            Circle().strokeBorder(skin.muted,lineWidth:6).frame(width:22,height:22)
                        } else if skin.name == "Cinta" || skin.name == "Winamp" {
                            HStack(spacing:2) {
                                ForEach(0..<5,id:\.self) { n in
                                    Rectangle().fill(n == 2 ? skin.accent : skin.muted.opacity(0.5)).frame(width:15,height:6)
                                }
                            }
                        } else {
                            HStack(spacing:10) {
                                Image(systemName:"backward.end.fill")
                                Image(systemName:"play.fill").font(.system(size:12)).foregroundStyle(skin.accent)
                                Image(systemName:"forward.end.fill")
                            }.font(.system(size:9)).foregroundStyle(skin.ink)
                        }
                    }.padding(.horizontal,8).frame(width:geo.size.width,height:geo.size.height)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius:18,style:.continuous))
            .overlay { RoundedRectangle(cornerRadius:18,style:.continuous).strokeBorder(skin.ink.opacity(0.18)) }
            .allowsHitTesting(false)
    }
}
