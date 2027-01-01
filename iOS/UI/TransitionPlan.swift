// SPDX-License-Identifier: GPL-3.0-only
import Foundation

/// Fracciones de la caja de la portada o de los créditos. La mezcla de audio
/// proporciona el reloj, también al pausar y al cambiar la velocidad.
struct TransitionPlan {
    var x: CGFloat = 0
    var y: CGFloat = 0
    var zoom: CGFloat = 1
    var tilt: Double = 0
    var opacity: Double = 1
    var blur: CGFloat = 0

    init(skin: String, phase: Double, caption: Bool, dragging: Bool, reduced: Bool) {
        let p = max(-1,min(1,phase))
        let a = abs(p)
        opacity = 1-a
        guard !reduced, a > 0 else { return }
        if dragging {
            x = p
            opacity = 1-pow(a,3)
            return
        }
        let sign = p < 0 ? -1.0 : 1.0
        switch skin {
        case "Surco":
            if caption { y = p }
            else { tilt = 74*p; zoom = 1-a*0.42 }
        case "Cinta":
            y = -p
            opacity = 1-a*a
        case "Pulso":
            y = p
            zoom = 1-a*0.15
        case "Prisma":
            zoom = 1+p*(caption ? 0.1 : 0.26)
            blur = a*(caption ? 3 : 12)
        case "Cyberpunk":
            x = p * 0.75
            y = -p * 0.35
            opacity = 1-a*a
        case "Brisa":
            x = p*0.6
            y = -sin(a * .pi / 2) * (caption ? 0.3 : 0.15)
            tilt = caption ? 0 : -14*p
        case "8 bits":
            let step = (a*12).rounded() / 12
            x = sign*step
            opacity = 1-step*step
        case "Linde":
            zoom = 1-a*0.55
            y = p * 0.27
            tilt = caption ? 0 : p*6
        case "Winamp":
            opacity = a == 0.5 ? (p > 0 ? 1 : 0) : (a < 0.5 ? 1 : 0)
        default:
            x = p
            blur = a*(caption ? 2 : 5)
            opacity = 1-a*a
        }
    }

    static func drag(_ translation: CGSize, width: CGFloat, back: Bool, next: Bool) -> Double {
        guard width > 0, abs(translation.width) > abs(translation.height),
              translation.width < 0 ? next : back else { return 0 }
        return max(-1,min(1,translation.width/width))
    }
}

/// La funda que se aproxima al centro recupera su tamaño y orientación.
/// El movimiento lateral se expresa como fracción de la portada principal.
struct SleevePose {
    let offset, lift, scale: CGFloat
    let tilt, opacity, depth: Double

    init(direction: Int, drag: Double, reduced: Bool) {
        let sign: Double = direction < 0 ? -1 : 1
        let distance = min(2,max(0,1 + sign * drag))
        let position = reduced ? 1 : min(1,distance)
        offset = CGFloat(sign * 0.137 * position)
        lift = CGFloat(0.012 * position)
        scale = CGFloat(1 - 0.11 * position)
        tilt = sign * 6 * position
        opacity = (1 - 0.16 * position) * (reduced ? 1-abs(drag) : min(1,2-distance))
        depth = -distance
    }
}

/// El lienzo del plato, el brazo y los dos gestos usan el mismo eje.
/// La parte del disco fuera de la ventana se recorta después de la transición.
struct PlatterGeometry {
    static let canvas: CGFloat = 400
    static let axle = CGPoint(x:128,y:200)
    static let pivot = CGPoint(x:360,y:42)
    static let rim: CGFloat = 188
    static let label: CGFloat = 86
    static let outer: CGFloat = 182
    static let inner: CGFloat = 93
    let side: CGFloat
    var scale: CGFloat { side / Self.canvas }
    var center: CGPoint { CGPoint(x:Self.axle.x*scale,y:Self.axle.y*scale) }
    var radius: CGFloat { Self.rim*scale }
    var hub: CGFloat { labelSize/2 }
    var labelSize: CGFloat { 2*Self.label*scale }

    func distance(_ point: CGPoint) -> CGFloat {
        hypot(point.x-center.x,point.y-center.y)
    }

    func acceptsSwipe(_ point: CGPoint) -> Bool { side > 0 && distance(point) <= hub }

    func acceptsScratch(_ point: CGPoint) -> Bool {
        guard CGRect(x:0,y:0,width:side,height:side).contains(point) else { return false }
        let r = distance(point)
        return r > hub && r <= radius
    }

    /// La punta está a 21 puntos del centro de la cápsula girada 41 grados.
    /// La distancia al eje cambia de forma lineal aunque el brazo gire en arco.
    static func rotation(_ progress: Double) -> Double {
        let phi = 41.0 * Double.pi / 180
        let dx = -39.0 - 21.0 * sin(phi), dy = 227.0 + 21.0 * cos(phi)
        let x = Double(axle.x-pivot.x), y = Double(axle.y-pivot.y)
        let a = hypot(x,y), b = hypot(dx,dy)
        let radius = Double(outer) - min(1,max(0,progress)) * Double(outer-inner)
        let sweep = acos(min(1,max(-1,(a*a+b*b-radius*radius)/(2*a*b))))
        return atan2(y,x) - sweep - atan2(dy,dx)
    }
}
