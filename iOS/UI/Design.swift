import UIKit
import SwiftUI
import AVKit

extension Color {
    init(ink n: Int) {
        self.init(red:Double(n >> 16 & 255)/255,green:Double(n >> 8 & 255)/255,blue:Double(n & 255)/255)
    }
}

struct Skin {
    let name: String
    let dark: Bool
    let paper: Color
    let accent: Color
    let design: Font.Design
    let radius: CGFloat
    static let names = PlayerLayout.Edition.allCases.map(\.rawValue)
    init(_ name: String = "Ondia", dark: Bool = false) {
        self.name = name
        self.dark = dark
        let p: (Int,Int,Int,Int,Font.Design,CGFloat)
        switch name {
        case "Surco": p = (0x201916,0xffac6c,0xf6ede0,0x96401d,.serif,22)
        case "Pulso": p = (0x071816,0x78efc8,0xe4f6ed,0x006350,.rounded,36)
        case "Prisma": p = (0x161030,0xc3acff,0xf1edff,0x632ab8,.default,8)
        case "Cinta": p = (0x172028,0xff9967,0xf1eee2,0xa53b16,.monospaced,6)
        case "Cyberpunk": p = (0x0d1010,0xc4ff47,0xe6eeed,0x356000,.monospaced,0)
        case "Brisa": p = (0x10344b,0x8ee6f3,0xfff8e6,0x005974,.serif,24)
        case "8 bits": p = (0x302969,0xffd25a,0xdfdeff,0x751958,.monospaced,0)
        case "Linde": p = (0x0c2928,0xebcb88,0xf4e9c9,0x784910,.serif,3)
        case "iPod Classic": p = (0x15191e,0x96cfff,0xeceff1,0x0757bb,.default,5)
        case "Winamp": p = (0x191b2b,0x96ff5a,0xe1e4ed,0x185323,.monospaced,1)
        default: p = (0x151312,0xff806b,0xfff9f2,0xbe3526,.default,18)
        }
        paper = Color(ink:dark ? p.0 : p.2)
        accent = Color(ink:dark ? p.1 : p.3)
        design = p.4
        radius = p.5
    }
    var ink: Color {
        switch name {
        case "Ondia": return Color(ink:dark ? 0xfcf8f3 : 0x201b19)
        case "Linde","Surco": return Color(ink:dark ? 0xfff3d9 : 0x271e16)
        case "Brisa": return Color(ink:dark ? 0xf3f6eb : 0x142b37)
        case "Winamp": return Color(ink:dark ? 0xf6f6ff : 0x13182c)
        default: return Color(ink:dark ? 0xfaf9f6 : 0x15161a)
        }
    }
    var muted: Color { ink.opacity(dark ? 0.72 : 0.70) }
    var panel: Color {
        switch name {
        case "Brisa": return Color(ink:dark ? 0x17435c : 0xfffdf5)
        case "iPod Classic": return Color(ink:dark ? 0x303743 : 0xfefeff)
        case "Winamp": return Color(ink:dark ? 0x2d3149 : 0xf5f6fc)
        case "Linde": return Color(ink:dark ? 0x113633 : 0xfff6de)
        case "Cyberpunk": return Color(ink:dark ? 0x161e20 : 0xf8fffc)
        case "Surco": return Color(ink:dark ? 0x312925 : 0xfff9ef)
        case "Cinta": return Color(ink:dark ? 0x263139 : 0xfffdf3)
        case "Pulso": return Color(ink:dark ? 0x112f29 : 0xf6fff9)
        case "Prisma": return Color(ink:dark ? 0x2b2148 : 0xfdfaff)
        case "8 bits": return Color(ink:dark ? 0x211b4d : 0xf6f1ff)
        default: return Color(ink:dark ? 0x272322 : 0xffffff)
        }
    }
    var displayFace: String {
        switch name {
        case "Surco": return "Fraunces-Bold"
        case "Pulso": return "BarlowCondensed-Bold"
        case "Prisma": return "Jost-Bold"
        case "Cinta","Winamp": return "DMMono-Regular"
        case "Cyberpunk": return "BebasNeue-Regular"
        case "Brisa": return "Fraunces-Italic"
        case "8 bits": return "OndiaChip"
        case "Linde": return "CormorantGaramond-Bold"
        default: return "SpaceGrotesk-Bold"
        }
    }
    func heading(_ size: CGFloat) -> Font {
        if name == "Ondia" || name == "iPod Classic" {
            let style: Font.TextStyle
            switch size {
            case ..<16: style = .subheadline
            case ..<19: style = .headline
            case ..<22: style = .title3
            case ..<26: style = .title2
            case ..<32: style = .title
            default: style = .largeTitle
            }
            return .system(style,design:.default,weight:name == "Ondia" ? .bold : .semibold)
        }
        return .custom(displayFace,size:size,relativeTo:size >= 26 ? .title : .headline)
    }
    var hardEdges: Bool { ["8 bits","Winamp","Cinta","Cyberpunk"].contains(name) }
    var change: AnyTransition {
        switch name {
        case "Surco": return .scale(scale:0.72).combined(with:.opacity)
        case "Pulso": return .push(from:.bottom)
        case "Prisma": return .scale(scale:1.15).combined(with:.opacity)
        case "Winamp": return .opacity
        case "8 bits": return .push(from:.top)
        case "Brisa": return .move(edge:.bottom).combined(with:.opacity)
        case "Linde": return .scale(scale:0.45).combined(with:.opacity)
        case "Cyberpunk": return .offset(x:70,y:-50).combined(with:.opacity)
        case "Cinta": return .push(from:.top)
        default: return .asymmetric(insertion:.move(edge:.trailing).combined(with:.opacity),removal:.move(edge:.leading).combined(with:.opacity))
        }
    }
}

private struct SkinKey: EnvironmentKey { static let defaultValue = Skin() }
extension EnvironmentValues {
    var skin: Skin { get { self[SkinKey.self] } set { self[SkinKey.self] = newValue } }
}

struct AirPlay: UIViewRepresentable {
    @Environment(\.skin) var skin
    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.prioritizesVideoDevices = false
        picker.tintColor = .label
        picker.activeTintColor = .systemOrange
        return picker
    }
    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = UIColor(skin.ink)
        uiView.activeTintColor = UIColor(skin.accent)
    }
}

struct Wave: View {
    @Environment(\.skin) var skin
    var body: some View {
        HStack(spacing:3) {
            ForEach(0..<5,id:\.self) { i in
                RoundedRectangle(cornerRadius:skin.radius == 0 ? 0 : 2).frame(width:4,height:CGFloat(28-abs(i-2)*9))
            }
        }.foregroundStyle(skin.accent).accessibilityHidden(true)
    }
}

struct Marquee: View {
    let label: String
    @Environment(\.accessibilityReduceMotion) var reduce
    @State private var width: CGFloat = 0
    @State private var start = Date()
    var body: some View {
        Text(label).lineLimit(1).hidden().frame(maxWidth:.infinity,alignment:.leading)
            .overlay {
                GeometryReader { area in
                    let gap = max(0,width-area.size.width)
                    if gap > 1 && !reduce {
                        TimelineView(.animation(minimumInterval:1.0/30)) { tick in
                            let span = Double(gap)/27
                            let phase = max(0,tick.date.timeIntervalSince(start)).truncatingRemainder(dividingBy:span*2+4)
                            let distance = min(span,max(0,min(phase-2,span*2+4-phase)))
                            content.offset(x:-CGFloat(distance*27))
                        }
                    } else { content }
                }
            }.clipped().onChange(of:label,initial:true) { _,_ in start = Date() }
            .accessibilityElement(children:.ignore).accessibilityLabel(label)
    }
    private var content: some View {
        Text(label).lineLimit(1).fixedSize().background {
            GeometryReader { proxy in Color.clear.onAppear { width = proxy.size.width }
                .onChange(of:proxy.size.width) { _,v in width = v } }
        }
    }
}
