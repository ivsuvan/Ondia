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
                withAnimation(smooth ? .linear(duration:min(0.2, delta)) : nil) { angle = now * degreesPerSecond }
            }
            .onChange(of:degreesPerSecond) { _,speed in angle = seconds * speed }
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

    @State private var owner = UUID()
    @State private var session: UInt64?
    @State private var turnState: VinylTurn?
    @State private var rejected = false
    @State private var press: Task<Void,Never>?
    @GestureState private var tracking = false

    private var period: Double { VinylTurn.seconds(r.settings.platterSpeed) }
    private var contact: Bool { session != nil }
    private var seconds: Double { live ? turnState?.position ?? clock.second : 0 }
    private var progress: Double { clock.duration > 0 ? min(1,max(0,seconds/clock.duration)) : 0 }
    private var d: CGFloat { max(0,diameter) }
    private var geometry: PlatterGeometry { PlatterGeometry(side:d) }
    private var visible: Bool {
        live && r.current?.id == track && phase == .active && !r.loading && r.playing
    }
    private var ready: Bool {
        visible && clock.duration > 0 && r.voice == nil && r.blend.fraction >= 1
    }
    private func label(_ rate: Double) -> String {
        let rpm = Int((abs(rate)*60/period).rounded())
        return rpm == 0 ? "FRENO" : "\(rate < 0 ? "−" : "")\(rpm) rpm"
    }

    var body: some View {
        ZStack {
            if live {
                platter.contentShape(Circle())
                    .gesture(turn)
                    .accessibilityElement(children:.ignore)
                    .accessibilityLabel("Plato de vinilo")
                    .accessibilityValue(seconds.clock)
                    .accessibilityHint("Durante la reproducción desliza hacia arriba o abajo para avanzar o retroceder una vuelta.")
                    .accessibilityAdjustableAction { direction in
                        guard ready else { return }
                        switch direction {
                        case .increment: r.seek(clock.second+period)
                        case .decrement: r.seek(clock.second-period)
                        @unknown default: break
                        }
                    }
                    .position(geometry.center)
            } else {
                platter.position(geometry.center).accessibilityHidden(true)
            }
            tonearm.allowsHitTesting(false).accessibilityHidden(true)
            if let state = turnState {
                TimelineView(.periodic(from:.now,by:0.05)) { tick in
                    Text(label(state.rate(at:tick.date.timeIntervalSinceReferenceDate)))
                }.font(.system(size:d*0.042,weight:.bold,design:.monospaced))
                    .foregroundStyle(Color(ink:0xffc48b)).padding(.horizontal,d*0.035).padding(.vertical,d*0.012)
                    .background(Color(ink:0x151515),in:Capsule())
                    .position(x:geometry.center.x,y:geometry.center.y+0.32*d)
                    .allowsHitTesting(false).accessibilityHidden(true)
            }
        }
        .frame(width:d,height:d)
        .coordinateSpace(name:owner)
        .onChange(of:visible,initial:true) { _,shown in
            if shown { r.deck.showPlatter(owner,track:track) }
            else { release(cancelled:true); r.deck.hidePlatter(owner) }
        }
        .onChange(of:tracking) { _,touching in if !touching { release(cancelled:true) } }
        .onChange(of:ready) { _,now in if !now { release(cancelled:true) } }
        .onChange(of:period) { _,_ in release(cancelled:true) }
        .onChange(of:d) { _,_ in release(cancelled:true) }
        .onDisappear { release(cancelled:true); r.deck.hidePlatter(owner) }
        .task(id:session) {
            guard let token = session else { return }
            // Un dedo inmóvil sigue sujetando el disco. Una tarea cancelada
            // deja caducar el gesto incluso si se perdió el final del toque.
            while !Task.isCancelled {
                do { try await Task.sleep(nanoseconds:400_000_000) } catch { return }
                guard token == session, let state = turnState else { return }
                guard tracking, ready, r.deck.movePlatter(owner,session:token,to:state.position) else {
                    release(cancelled:true)
                    return
                }
            }
        }
    }

    private var platter: some View {
        ZStack {
            Circle().fill(Color(ink:0x131316))
                .shadow(color:.black.opacity(0.30),radius:d*0.009,y:d*0.009)
            Circle().fill(AngularGradient(colors:[
                Color.clear,.white.opacity(0.04),.white.opacity(0.21),.white.opacity(0.05),.clear,
                .black.opacity(0.67),.clear,.white.opacity(0.17),.white.opacity(0.05),.clear,.black.opacity(0.42),.clear
            ],center:.center)).padding(d*0.009)
            Canvas { c,s in
                let outer = CGRect(origin:.zero,size:s).insetBy(dx:1,dy:1)
                c.stroke(Path(ellipseIn:outer),with:.color(.white.opacity(0.38)),lineWidth:0.8)
                // Los surcos son concéntricos. Al girar basta mover la etiqueta.
                // Limitamos la densidad al reducir la vista para evitar muaré.
                let scale = s.width / (2*PlatterGeometry.rim)
                let edge = (PlatterGeometry.rim-PlatterGeometry.outer)*scale
                let band = (PlatterGeometry.outer-PlatterGeometry.inner)*scale
                let lines = max(1,min(48,Int(band/2)))
                var grooves = Path(), dividers = Path()
                for n in 0...lines {
                    let inset = edge + band*CGFloat(n)/CGFloat(lines)
                    let groove = CGRect(origin:.zero,size:s).insetBy(dx:inset,dy:inset)
                    if n.isMultiple(of:9) { dividers.addEllipse(in:groove) }
                    else { grooves.addEllipse(in:groove) }
                }
                c.stroke(grooves,with:.color(.white.opacity(0.095)),lineWidth:0.55)
                c.stroke(dividers,with:.color(.black.opacity(0.48)),lineWidth:1)
            }
            Circle().fill(.black.opacity(0.64)).frame(width:d*0.45)
            Motor(seconds:seconds,degreesPerSecond:360/period,spinning:r.playing && live,manual:contact,
                  content:cover.frame(width:geometry.labelSize,height:geometry.labelSize).clipShape(Circle()))
            Circle().strokeBorder(.white.opacity(0.43),lineWidth:0.75).frame(width:geometry.labelSize)
            Circle().fill(Color(ink:0x121212)).frame(width:d*0.047)
            Circle().fill(LinearGradient(colors:[.white,.gray,.black],startPoint:.topLeading,endPoint:.bottomTrailing))
                .frame(width:d*0.027)
        }.frame(width:geometry.radius*2,height:geometry.radius*2)
    }

    private var tonearm: some View {
        Canvas { c,s in
            c.scaleBy(x:s.width/PlatterGeometry.canvas,y:s.height/PlatterGeometry.canvas)
            c.translateBy(x:PlatterGeometry.pivot.x,y:PlatterGeometry.pivot.y)
            let steel = GraphicsContext.Shading.linearGradient(
                Gradient(colors:[.gray,.white,Color(ink:0xbdb9ad),Color(ink:0x6a6b69)]),
                startPoint:CGPoint(x:-6,y:0),endPoint:CGPoint(x:6,y:0))
            c.fill(Path(ellipseIn:CGRect(x:-27,y:-27,width:54,height:54)),with:.color(Color(ink:0x363434)))
            c.stroke(Path(ellipseIn:CGRect(x:-26,y:-26,width:52,height:52)),with:.color(Color(ink:0xc2bdb2)),lineWidth:1.6)
            // La punta sigue un radio continuo entre el borde exterior y la etiqueta.
            c.rotate(by:.radians(PlatterGeometry.rotation(progress)))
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
        DragGesture(minimumDistance:0,coordinateSpace:.named(owner))
            .updating($tracking) { _,state,_ in state = true }
            .onChanged { value in
                let shape = geometry
                guard ready, !rejected, shape.acceptsScratch(value.startLocation) else { return }
                let sx = value.startLocation.x-shape.center.x, sy = value.startLocation.y-shape.center.y
                let start = hypot(sx,sy)
                let time = value.time.timeIntervalSinceReferenceDate
                if !contact {
                    // Toque breve y barrido radial quedan libres. Capturamos
                    // al girar el borde o al mantener el dedo durante 145 ms.
                    let dx = value.translation.width, dy = value.translation.height
                    let length = hypot(dx,dy)
                    let angle = atan2(Double(sy),Double(sx))
                    if length < 5 {
                        if press == nil {
                            press = Task { @MainActor in
                                do { try await Task.sleep(nanoseconds:145_000_000) } catch { return }
                                guard tracking, ready, !rejected else { return }
                                begin(angle:angle,time:Date.timeIntervalSinceReferenceDate)
                            }
                        }
                        return
                    }
                    press?.cancel()
                    press = nil
                    guard abs(dx*sy-dy*sx) >= 0.62*length*start else { rejected = true; return }
                    begin(angle:angle,time:time-1.0/60)
                }
                guard let session, var state = turnState else { return }
                let dx = value.location.x-shape.center.x, dy = value.location.y-shape.center.y
                let angle = hypot(dx,dy) > shape.radius*0.12 ? atan2(Double(dy),Double(dx)) : nil
                state.move(angle:angle,at:time)
                turnState = state
                if !r.deck.movePlatter(owner,session:session,to:state.position) {
                    release(cancelled:true)
                    rejected = true
                }
            }
            .onEnded { v in release(cancelled:false,at:v.time.timeIntervalSinceReferenceDate) }
    }

    private func begin(angle: Double,time: Double) {
        guard !contact, let hold = r.deck.holdPlatter(owner,track:track) else { rejected = true; return }
        session = hold.session
        turnState = VinylTurn(origin:hold.origin,duration:clock.duration,period:period,angle:angle,time:time)
    }

    private func release(cancelled: Bool,at time: Double = 0) {
        press?.cancel()
        press = nil
        rejected = false
        guard let token = session else { return }
        let velocity = cancelled ? 0 : turnState?.rate(at:time) ?? 0
        session = nil
        turnState = nil
        r.deck.releasePlatter(owner,session:token,velocity:velocity,cancelled:cancelled)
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
            // El casete entra recto en la pletina. El álbum se imprime
            // sobre su etiqueta, sin una segunda cubierta detrás.
            RoundedRectangle(cornerRadius:d*0.025)
                .fill(Color(ink:0x191c1e))
                .overlay {
                    Canvas { c,s in
                        let step = s.width/68
                        for i in 1..<68 {
                            c.fill(Path(CGRect(x:CGFloat(i)*step,y:0,width:step*0.35,height:s.height)),
                                   with:.color(.black.opacity(0.48)))
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius:d*0.025))
                }
                .overlay(RoundedRectangle(cornerRadius:d*0.025).strokeBorder(.gray.opacity(0.6)))
                .frame(width:d,height:d*0.94)
            cassette.scaleEffect(1.12)
        }.frame(width:d,height:d).accessibilityHidden(true)
    }

    private var cassette: some View {
        let ivory = Color(ink:0xf9ebcc)
        return ZStack {
            RoundedRectangle(cornerRadius:d*0.036).fill(Color(ink:0x222324))
                .overlay(RoundedRectangle(cornerRadius:d*0.036).strokeBorder(Color(ink:0x696b69),lineWidth:2))
            VStack(spacing:0) {
                HStack(spacing:d*0.02) {
                    cover.frame(width:d*0.073,height:d*0.073).clipped()
                    Text(title).lineLimit(1).font(.custom("Fraunces-Italic",fixedSize:d*0.042))
                        .frame(maxWidth:.infinity,alignment:.leading)
                    Text("A").font(.system(size:d*0.046,weight:.black))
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
