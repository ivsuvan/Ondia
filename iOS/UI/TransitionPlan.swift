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

enum Tonearm {
    /// Coordenadas del brazo en el plano 400 × 400 de GroovedRecord.
    /// La punta está a 21 puntos del centro de la cápsula girada 41 grados.
    static func rotation(_ progress: Double) -> Double {
        let phi = 41.0 * Double.pi / 180
        let dx = -39.0 - 21.0 * sin(phi), dy = 227.0 + 21.0 * cos(phi)
        let a = hypot(160.0,158.0), b = hypot(dx,dy)
        let radius = 179.0 - min(1,max(0,progress)) * (179.0 - 85.0)
        let sweep = acos(min(1,max(-1,(a*a+b*b-radius*radius)/(2*a*b))))
        return atan2(158.0,-160.0) - sweep - atan2(dy,dx)
    }
}
