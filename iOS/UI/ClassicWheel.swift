// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

struct ClassicConsole<Artwork: View>: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.skin) private var skin
    @ObservedObject var clock: ClockReadout
    let song: Track
    let split: Bool
    let compact: Bool
    let side: CGFloat
    let artwork: Artwork
    @Binding var panel: Panel?
    @State private var list = false
    @State private var selected = 0
    @State private var lastAngle: Double?
    @State private var distance = 0.0
    @State private var preview: Double?

    private var width: CGFloat { compact ? 186 : 229 }
    private var material: LinearGradient {
        let left = skin.dark ? 0x48494e : 0xe7e8eb
        let middle = skin.dark ? 0x202126 : 0xbfc4c8
        return LinearGradient(colors:[Color(ink:left),Color(ink:middle),Color(ink:left)],startPoint:.leading,endPoint:.trailing)
    }

    var body: some View {
        let layout = split ? AnyLayout(HStackLayout(spacing:18)) : AnyLayout(VStackLayout(spacing:16))
        layout {
            screen.frame(maxWidth:386)
            wheel.frame(width:width,height:width)
        }.padding(14).frame(maxWidth:split ? 720 : 418).background(material,in:RoundedRectangle(cornerRadius:23))
            .overlay(RoundedRectangle(cornerRadius:23).strokeBorder(.gray.opacity(0.65)))
            .onChange(of:song.id) { _,_ in reset() }
            .onChange(of:r.db.queue) { _,_ in reset() }
    }

    private func reset() { lastAngle = nil; list = false; preview = nil; selected = r.db.index }
    private var screenHeight: CGFloat { side + 64 }

    private var screen: some View {
        VStack(spacing:0) {
            HStack {
                Text(list ? "A continuación" : "Ahora suena").font(.subheadline.bold()).lineLimit(1)
                Spacer()
                if list { Text("\(selected+1) de \(r.db.queue.count)").font(.caption.monospacedDigit()) }
                Image(systemName:r.playing ? "play.fill" : "pause.fill").foregroundStyle(Color(ink:0x1354aa))
            }.padding(.horizontal,9).frame(height:30)
                .background(LinearGradient(colors:[.white,Color(ink:0xb8c3d2)],startPoint:.top,endPoint:.bottom))
            if list { queue }
            else {
                VStack(spacing:0) {
                    HStack(spacing:12) {
                        artwork.frame(width:side,height:side)
                            .rotation3DEffect(.degrees(9),axis:(x:0,y:1,z:0),perspective:0.28)
                            .shadow(color:.black.opacity(0.18),radius:3,y:3)
                        VStack(alignment:.leading,spacing:4) {
                            Text("Pista \(r.db.index+1) de \(r.db.queue.count)")
                                .font(.caption.weight(.semibold).monospacedDigit())
                                .lineLimit(1).minimumScaleFactor(0.8).foregroundStyle(Color(ink:0x0856b0))
                            Marquee(label:song.title).font(.headline)
                            Marquee(label:song.artist).font(.subheadline)
                            if !song.album.isEmpty {
                                Marquee(label:song.album).font(.caption).foregroundStyle(Color(ink:0x535f70))
                            }
                        }
                    }.padding(10)
                    SeekBar(clock:clock,height:44,wheelPreview:preview)
                        .environment(\.skin,Skin("iPod Classic",dark:true)).id(song.id)
                        .padding(.horizontal,9)
                        .background(Color(ink:0x105db7))
                }.frame(minHeight:screenHeight)
            }
        }.foregroundStyle(Color(ink:0x111923)).background(.white).environment(\.colorScheme,.light)
            .clipShape(RoundedRectangle(cornerRadius:6)).padding(6).background(.black,in:RoundedRectangle(cornerRadius:11))
    }
    private var queue: some View {
        let visible = max(1,Int(screenHeight/44))
        let start = min(max(0,selected-visible/2),max(0,r.db.queue.count-visible))
        return VStack(spacing:0) {
            ForEach(start..<min(start+visible,r.db.queue.count),id:\.self) { i in
                let t = r.tracks([r.db.queue[i]]).first
                Button { selected = i; choose() } label: {
                    HStack {
                        Text(t?.title ?? "").lineLimit(1)
                        Spacer()
                        if i == r.db.index { Image(systemName:"speaker.wave.2.fill") }
                    }.font(.subheadline).padding(.horizontal,8).frame(maxHeight:.infinity)
                        .background(selected == i ? Color(ink:0x1468d1) : .white)
                        .foregroundStyle(selected == i ? .white : .black)
                }.buttonStyle(.plain)
            }
        }.frame(height:screenHeight)
    }

    private var wheel: some View {
        ZStack {
            Circle().fill(skin.dark ? Color(ink:0x0d0e10) : .white)
                .overlay(Circle().strokeBorder(.black.opacity(0.35),lineWidth:1))
            Text("MENU").font(.system(size:14,weight:.bold)).offset(y:-width*0.371)
            Image(systemName:"backward.end.fill").offset(x:-width*0.37)
            Image(systemName:"forward.end.fill").offset(x:width*0.37)
            Image(systemName:"playpause.fill").offset(y:width*0.37)
            Circle().fill(material).overlay(Circle().strokeBorder(.gray.opacity(0.6)))
                .frame(width:width*0.40,height:width*0.40)
        }
        .font(.title2).foregroundStyle(skin.dark ? Color(ink:0xdbdce1) : Color(ink:0x73787f))
        .contentShape(Circle())
        .gesture(turn)
        .accessibilityElement(children:.ignore).accessibilityLabel("Rueda de control")
        .accessibilityValue(list ? "Pista \(selected+1)" : clock.second.clock)
        .accessibilityAdjustableAction { direction in
            let delta = direction == .increment ? 1 : -1
            if list { select(delta) } else { r.seek(clock.second+Double(delta)*10) }
        }
        .accessibilityAction(named:"Menú") { menu() }
        .accessibilityAction(named:"Seleccionar") { choose() }
        .accessibilityAction(named:"Reproducir o pausar") { r.toggle() }
        .accessibilityAction(named:"Anterior") { r.previous() }
        .accessibilityAction(named:"Siguiente") { r.next() }
    }

    private func choose() {
        if list { r.jump(selected); list = false }
        else { panel = .queue }
    }
    private func menu() { selected = r.db.index; list.toggle() }
    private func select(_ delta: Int) { selected = min(max(0,r.db.queue.count-1),max(0,selected+delta)) }
    private var turn: some Gesture {
        DragGesture(minimumDistance:0,coordinateSpace:.local)
            .onChanged { v in
                let x = Double(v.location.x-width/2), y = Double(v.location.y-width/2)
                guard hypot(x,y) > Double(width)*0.20 else { lastAngle = nil; return }
                let angle = atan2(y,x)
                defer { lastAngle = angle }
                guard let lastAngle else { return }
                let delta = atan2(sin(angle-lastAngle),cos(angle-lastAngle))
                distance += delta
                if list {
                    let step = Int(distance/0.32)
                    if step != 0 { select(step); distance -= Double(step)*0.32 }
                } else if abs(distance) > 0.07 || preview != nil {
                    preview = min(clock.duration,max(0,clock.second+distance*clock.duration/(4*Double.pi)))
                }
            }.onEnded { v in
                defer { lastAngle = nil; distance = 0; preview = nil }
                if let preview { r.seek(preview); return }
                guard hypot(v.translation.width,v.translation.height) < 10 else { return }
                let x = v.location.x-width/2, y = v.location.y-width/2
                if hypot(x,y) <= width*0.20 { choose() }
                else if abs(x) > abs(y) {
                    if list { select(x > 0 ? 1 : -1) }
                    else if x > 0 { r.next() } else { r.previous() }
                } else if y < 0 { menu() } else { r.toggle() }
            }
    }
}

struct ArcadeControls: View {
    @EnvironmentObject private var r: Radio
    var body: some View {
        HStack {
            ZStack {
                Rectangle().fill(Color(ink:0x17142d)).frame(width:44,height:132)
                Rectangle().fill(Color(ink:0x17142d)).frame(width:132,height:44)
                pad("backward.end.fill","Anterior") { r.previous() }.offset(x:-44)
                pad("forward.end.fill","Siguiente") { r.next() }.offset(x:44)
                pad("shuffle","Aleatorio",active:r.settings.shuffle) { r.shuffleQueue() }.offset(y:-44).disabled(r.trip != nil)
                pad(r.settings.loop == 2 ? "repeat.1" : "repeat","Repetir",active:r.settings.loop != 0) {
                    r.settings.loop = (r.settings.loop+1)%3
                }.offset(y:44)
            }.frame(width:132,height:132)
            Spacer()
            Button { r.toggle() } label: {
                Image(systemName:r.playing || r.loading ? "pause.fill" : "play.fill")
                    .font(.largeTitle).foregroundStyle(.white).frame(width:78,height:78)
                    .background(Color(ink:0xd3235f),in:Circle())
                    .overlay(Circle().strokeBorder(Color(ink:0xff899d),lineWidth:3))
                    .shadow(color:Color(ink:0x130f32),radius:0,y:5)
            }.accessibilityLabel(r.playing ? "Pausar" : "Reproducir")
        }.padding(.horizontal,18).buttonStyle(.plain)
    }
    private func pad(_ icon: String,_ name: String,active: Bool = false,action:@escaping () -> Void) -> some View {
        Button(action:action) {
            Image(systemName:icon).foregroundStyle(active ? Color(ink:0xffdb60) : .white)
                .frame(width:44,height:44).background(Color(ink:0x272147))
                .overlay(Rectangle().strokeBorder(Color(ink:0x514b7c),lineWidth:2))
        }.accessibilityLabel(name)
    }
}
