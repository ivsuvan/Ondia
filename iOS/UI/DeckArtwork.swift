// SPDX-License-Identifier: GPL-3.0-only
import SwiftUI

/// El giro parte del reloj de la mesa. Las pausas y los saltos largos
/// fijan la nueva posición sin interpolar todas las vueltas intermedias.
private struct Motor<Content: View>: View {
    @Environment(\.accessibilityReduceMotion) private var reduce
    let seconds: Double
    let degreesPerSecond: Double
    let spinning: Bool
    let manual: Bool
    let content: Content
    @State private var angle = 0.0

    var body: some View {
        content.rotationEffect(.degrees(reduce && !manual ? 0 : angle))
            .onChange(of:seconds,initial:true) { old,now in
                let delta = now-old
                let smooth = !manual && spinning && !reduce && delta > 0 && delta < 0.6
                withAnimation(smooth ? .linear(duration:0.2) : nil) { angle = now * degreesPerSecond }
            }
    }
}

struct GroovedRecord<Cover: View>: View {
    @EnvironmentObject private var r: Radio
    @Environment(\.scenePhase) private var phase
    @ObservedObject var clock: ClockReadout
    let track: String
    let live: Bool
    let diameter: CGFloat
    let cover: Cover

    @State private var contact = false
    @State private var restore = false
    @State private var hand = 0.0
    @State private var angle: Double?
    @State private var lastMove = Date.distantPast
    @State private var lastSync = Date.distantPast
    @State private var rate = 0.0
    @State private var brake: Task<Void,Never>?
    @State private var inertia: Task<Void,Never>?
    @GestureState private var tracking = false

    private var seconds: Double { live ? (contact ? hand : clock.second) : 0 }
    private var progress: Double { clock.duration > 0 ? min(1,max(0,seconds/clock.duration)) : 0 }
    private var d: CGFloat { max(0,diameter) }
    private var ready: Bool {
        live && r.current?.id == track && clock.duration > 0 && !r.loading && r.voice == nil && r.blend.fraction >= 1
    }
    private var label: String {
        if rate == 0 { return "FRENO" }
        return "\(rate < 0 ? "−" : "")\(Int(abs(rate)*100/3)) rpm"
    }

    var body: some View {
        ZStack {
            if live {
                platter.contentShape(Circle())
                    .gesture(turn)
                    .accessibilityElement(children:.ignore)
                    .accessibilityLabel("Plato de vinilo")
                    .accessibilityValue(seconds.clock)
                    .accessibilityHint("Desliza hacia arriba o abajo para avanzar o retroceder una vuelta.")
                    .accessibilityAdjustableAction { direction in
                        guard ready else { return }
                        switch direction {
                        case .increment: r.seek(clock.second+1.8)
                        case .decrement: r.seek(clock.second-1.8)
                        @unknown default: break
                        }
                    }
            } else {
                platter.accessibilityHidden(true)
            }
            tonearm.allowsHitTesting(false).accessibilityHidden(true)
            if contact {
                Text(label).font(.system(size:d*0.042,weight:.bold,design:.monospaced))
                    .foregroundStyle(Color(ink:0xffc48b)).padding(.horizontal,d*0.035).padding(.vertical,d*0.012)
                    .background(Color(ink:0x151515),in:Capsule()).offset(y:0.32*d)
                    .allowsHitTesting(false).accessibilityHidden(true)
            }
        }
        .frame(width:d,height:d)
        .onChange(of:tracking) { _,touching in if !touching { release(glide:false) } }
        .onChange(of:phase) { _,state in if state != .active { release(glide:false); resetGlide() } }
        .onChange(of:ready) { _,now in if !now { release(glide:false); resetGlide() } }
        .onDisappear { release(glide:false); resetGlide() }
    }

    private var platter: some View {
        ZStack {
            Circle().fill(Color(ink:0x131316))
                .shadow(color:.black.opacity(0.30),radius:d*0.013,y:d*0.014)
            Circle().fill(AngularGradient(colors:[
                Color.clear,.white.opacity(0.04),.white.opacity(0.21),.white.opacity(0.05),.clear,
                .black.opacity(0.67),.clear,.white.opacity(0.17),.white.opacity(0.05),.clear,.black.opacity(0.42),.clear
            ],center:.center)).padding(d*0.009)
            Canvas { c,s in
                let edge = s.width
                for i in 0..<62 {
                    let inset = edge*(0.01+CGFloat(i)*0.0042)
                    let ring = CGRect(origin:.zero,size:s).insetBy(dx:inset,dy:inset)
                    let major = i.isMultiple(of:12)
                    c.stroke(Path(ellipseIn:ring),with:.color(.white.opacity(major ? 0.20 : 0.078)),lineWidth:major ? 0.9 : 0.45)
                }
                let outer = CGRect(origin:.zero,size:s).insetBy(dx:1,dy:1)
                c.stroke(Path(ellipseIn:outer),with:.color(.white.opacity(0.38)),lineWidth:0.8)
            }
            Circle().fill(.black.opacity(0.64)).frame(width:d*0.444)
            Motor(seconds:seconds,degreesPerSecond:200,spinning:r.playing && live,manual:contact,
                  content:cover.frame(width:d*0.417,height:d*0.417).clipShape(Circle()))
            Circle().strokeBorder(.white.opacity(0.43),lineWidth:0.75).frame(width:d*0.417)
            Circle().fill(Color(ink:0x121212)).frame(width:d*0.047)
            Circle().fill(LinearGradient(colors:[.white,.gray,.black],startPoint:.topLeading,endPoint:.bottomTrailing))
                .frame(width:d*0.027)
        }.frame(width:d*0.91,height:d*0.91)
    }

    private var tonearm: some View {
        Canvas { c,s in
            c.scaleBy(x:s.width/400,y:s.height/400)
            c.translateBy(x:360,y:42)
            let steel = GraphicsContext.Shading.linearGradient(
                Gradient(colors:[.gray,.white,Color(ink:0xbdb9ad),Color(ink:0x6a6b69)]),
                startPoint:CGPoint(x:-6,y:0),endPoint:CGPoint(x:6,y:0))
            c.fill(Path(ellipseIn:CGRect(x:-27,y:-27,width:54,height:54)),with:.color(Color(ink:0x363434)))
            c.stroke(Path(ellipseIn:CGRect(x:-26,y:-26,width:52,height:52)),with:.color(Color(ink:0xc2bdb2)),lineWidth:1.6)
            // El extremo de la cápsula recorre los surcos de radio 175 a 86.
            c.rotate(by:.degrees(live && (r.playing || contact) ? -10+progress*23 : -13.5))
            var arm = Path()
            arm.move(to:CGPoint(x:0,y:-16))
            arm.addLine(to:CGPoint(x:0,y:64))
            arm.addCurve(to:CGPoint(x:-16,y:177),control1:CGPoint(x:0,y:103),control2:CGPoint(x:-16,y:129))
            arm.addQuadCurve(to:CGPoint(x:-22,y:207),control:CGPoint(x:-16,y:197))
            arm.addLine(to:CGPoint(x:-41,y:229))
            c.stroke(arm,with:.color(.black.opacity(0.76)),lineWidth:14)
            c.stroke(arm,with:steel,lineWidth:11)
            c.fill(Path(ellipseIn:CGRect(x:-17,y:-17,width:34,height:34)),with:steel)
            c.fill(Path(ellipseIn:CGRect(x:-12,y:-12,width:24,height:24)),with:.color(Color(ink:0x252327)))
            c.fill(Path(ellipseIn:CGRect(x:-6,y:-6,width:12,height:12)),with:.color(Color(ink:0xa8a497)))
            c.translateBy(x:-39,y:227)
            c.rotate(by:.degrees(41))
            let head = Path(roundedRect:CGRect(x:-12,y:-19,width:24,height:40),cornerRadius:3)
            c.fill(head,with:.color(Color(ink:0x222225)))
            c.stroke(head,with:.color(.gray),lineWidth:1)
            for y in [CGFloat(-10),-5,0] {
                c.fill(Path(CGRect(x:-8,y:y,width:16,height:2)),with:.color(.gray))
            }
            c.fill(Path(CGRect(x:-8,y:8,width:16,height:13)),with:.color(Color(ink:0xe75c31)))
        }.shadow(color:.black.opacity(0.35),radius:2,x:1,y:3)
    }

    private var turn: some Gesture {
        DragGesture(minimumDistance:0,coordinateSpace:.local)
            .updating($tracking) { _,state,_ in state = true }
            .onChanged { value in
                let center = d*0.455
                let dx = Double(value.location.x-center), dy = Double(value.location.y-center)
                guard ready, center > 0 else { return }
                if !contact {
                    let start = value.startLocation
                    guard hypot(start.x-center,start.y-center) > center*0.28 else { return }
                    resetGlide()
                    contact = true
                    restore = r.playing
                    hand = clock.second
                    lastMove = value.time
                    lastSync = .distantPast
                    if restore { r.deck.pause() }
                }
                guard hypot(dx,dy) > Double(center)*0.12 else {
                    angle = nil
                    return
                }
                let current = atan2(dy,dx)
                if let previous = angle {
                    let delta = atan2(sin(current-previous),cos(current-previous))
                    let interval = min(0.12,max(0.005,value.time.timeIntervalSince(lastMove)))
                    let instant = min(5,max(-5,delta*1.8/(2*Double.pi*interval)))
                    rate = instant*rate < 0 ? instant : 0.38*rate + 0.62*instant
                    hand = min(max(0,clock.duration-0.05),max(0, hand+delta*1.8/(2*Double.pi)))
                    updateAudio(at:value.time)
                }
                angle = current
                lastMove = value.time
            }.onEnded { _ in release(glide:true) }
    }

    private func updateAudio(at time: Date) {
        // Durante el arrastre no se reprograma el motor en cada píxel.
        if time.timeIntervalSince(lastSync) >= 0.055 {
            if !r.playing || rate < 0 || abs(clock.second-hand) > 0.20 { r.seek(hand) }
            if restore {
                r.deck.scrubRate(min(2,max(0.25,abs(rate)/max(0.7,r.settings.speed))))
                if !r.playing { r.deck.resume() }
            }
            lastSync = time
        }
        brake?.cancel()
        brake = Task { @MainActor in
            do { try await Task.sleep(nanoseconds:95_000_000) } catch { return }
            guard contact, ready else { return }
            rate = 0
            if restore && r.playing { r.deck.pause() }
        }
    }

    private func resetGlide() {
        guard inertia != nil else { return }
        inertia?.cancel()
        inertia = nil
        r.deck.scrubRate(nil)
    }

    private func release(glide: Bool) {
        guard contact else { return }
        contact = false
        brake?.cancel()
        brake = nil
        let moved = angle != nil && lastSync != .distantPast
        angle = nil
        let boost = min(2,rate/max(0.7,r.settings.speed))
        rate = 0
        if moved && ready { r.seek(hand) }
        r.deck.scrubRate(nil)
        guard ready, phase == .active else { return }
        if restore && !r.playing { r.deck.resume() }
        guard glide, restore, boost > 1.05 else { return }
        inertia = Task { @MainActor in
            defer { if !Task.isCancelled { resetGlide() } }
            for step in 0..<18 {
                guard r.playing, ready, !Task.isCancelled else { return }
                let amount = 1 - Double(step)/18
                r.deck.scrubRate(1+(boost-1)*amount*amount)
                do { try await Task.sleep(nanoseconds:38_000_000) } catch { return }
            }
        }
    }
}

struct TapeEdition<Cover: View>: View {
    @ObservedObject var clock: ClockReadout
    let live: Bool
    let diameter: CGFloat
    let number: Int
    let title: String
    let cover: Cover
    private var d: CGFloat { max(0,diameter) }
    private var seconds: Double { live ? clock.second : 0 }
    private var progress: Double { clock.duration > 0 ? min(1,seconds/clock.duration) : 0 }

    var body: some View {
        ZStack {
            cover.frame(width:d*0.7,height:d*0.7).clipped()
                .clipShape(RoundedRectangle(cornerRadius:d*0.012))
                .shadow(color:.black.opacity(0.22),radius:d*0.018,y:d*0.018)
                .rotationEffect(.degrees(-5)).position(x:d*0.43,y:d*0.393)
            cassette.rotationEffect(.degrees(4)).position(x:d*0.55,y:d*0.692)
        }.frame(width:d,height:d).accessibilityHidden(true)
    }

    private var cassette: some View {
        let ivory = Color(ink:0xf9ebcc)
        return ZStack {
            RoundedRectangle(cornerRadius:d*0.036).fill(Color(ink:0x222324))
                .overlay(RoundedRectangle(cornerRadius:d*0.036).strokeBorder(Color(ink:0x696b69),lineWidth:2))
            VStack(spacing:0) {
                HStack(spacing:d*0.02) {
                    Text("A").font(.system(size:d*0.054,weight:.black))
                    Text(title).lineLimit(1).font(.custom("DMMono-Regular",fixedSize:d*0.037))
                        .frame(maxWidth:.infinity,alignment:.leading)
                }.foregroundStyle(Color(ink:0x201c17)).padding(.horizontal,d*0.024)
                    .frame(height:d*0.087).background(ivory)
                ZStack {
                    VStack(spacing:0) {
                        Color(ink:0xcc512c)
                        Color(ink:0xe19333).frame(height:d*0.035)
                        Color(ink:0x1d7169).frame(height:d*0.052)
                    }
                    tapeWindow
                }.frame(height:d*0.216)
                HStack {
                    Text(String(format:"Nº %02d",number))
                    Spacer()
                    Text(seconds.clock)
                }.font(.system(size:d*0.036,weight:.bold,design:.monospaced))
                    .foregroundStyle(Color(ink:0x201c17)).padding(.horizontal,d*0.024)
                    .frame(height:d*0.065).background(ivory)
            }.frame(width:d*0.714).clipShape(RoundedRectangle(cornerRadius:d*0.016)).offset(y:-d*0.032)
            Canvas { c,s in
                c.scaleBy(x:s.width/320,y:s.height/200)
                let foot = Path { p in
                    p.addLines([CGPoint(x:49,y:198),CGPoint(x:60,y:167),CGPoint(x:260,y:167),CGPoint(x:271,y:198)])
                    p.closeSubpath()
                }
                c.fill(foot,with:.color(Color(ink:0x343738)))
                c.stroke(foot,with:.color(.gray),lineWidth:0.8)
                for x in [CGFloat(77),106,214,243] {
                    c.fill(Path(ellipseIn:CGRect(x:x-6,y:179,width:12,height:12)),with:.color(.black))
                }
                for p in [CGPoint(x:11,y:11),CGPoint(x:309,y:11),CGPoint(x:11,y:189),CGPoint(x:309,y:189),CGPoint(x:160,y:170)] {
                    c.fill(Path(ellipseIn:CGRect(x:p.x-5,y:p.y-5,width:10,height:10)),with:.color(Color(ink:0x8e8f91)))
                    c.fill(Path(CGRect(x:p.x-3,y:p.y-1,width:6,height:2)),with:.color(.black))
                }
            }
        }.frame(width:d*0.84,height:d*0.525)
            .shadow(color:.black.opacity(0.36),radius:d*0.016,y:d*0.018)
    }

    private var tapeWindow: some View {
        ZStack {
            Capsule().fill(Color(ink:0x131518))
            HStack(spacing:d*0.016) {
                reel(fraction:1-progress)
                Canvas { c,s in
                    let center = s.height/2
                    c.fill(Path(CGRect(origin:.zero,size:s)),with:.color(Color(ink:0xada58a)))
                    let left = s.width*(0.55-0.40*CGFloat(progress))
                    let right = s.width*(0.15+0.40*CGFloat(progress))
                    for x in [left-s.width,2*s.width-right] {
                        let tape = CGRect(x:x-s.width,y:center-s.width,width:2*s.width,height:2*s.width)
                        c.fill(Path(ellipseIn:tape),with:.color(Color(ink:0x43332a)))
                    }
                    for i in 1...9 {
                        let h = s.height * (i == 5 ? 0.41 : 0.21)
                        let x = s.width*CGFloat(i)/10
                        c.fill(Path(CGRect(x:x,y:0,width:1,height:h)),with:.color(.white.opacity(0.9)))
                    }
                }.frame(width:d*0.21,height:d*0.079).clipped()
                reel(fraction:progress)
            }
        }.frame(width:d*0.56,height:d*0.154)
            .overlay(Capsule().strokeBorder(Color(ink:0xf4ddbd),lineWidth:d*0.006))
    }

    private func reel(fraction: Double) -> some View {
        let hub = ZStack {
            Circle().strokeBorder(Color(ink:0xebe6d3),lineWidth:d*0.015)
            ForEach(0..<6,id:\.self) { i in
                Rectangle().fill(Color(ink:0xebe6d3)).frame(width:d*0.013,height:d*0.024)
                    .offset(y:-d*0.032).rotationEffect(.degrees(Double(i)*60))
            }
        }.frame(width:d*0.102,height:d*0.102)
        return Motor(seconds:seconds,degreesPerSecond:132-46*fraction,spinning:live,manual:false,content:hub)
    }
}
