//! Procesamiento por bloques y reglas de la mesa compartidas por los dos clientes.

/// Nivel fijo por pista, con puerta absoluta y relativa. El pico incluye la
/// introducción aunque la media se calcule solo con el cuerpo del tema.
pub fn gain(blocks: &[f64], peak: f64) -> f64 {
    if !peak.is_finite() || peak <= 0. {
        return 0.;
    }
    let mut gate = 1e-6_f64;
    let mut mean = 0.;
    for _ in 0..2 {
        let (mut n, mut sum) = (0, 0.);
        for &power in blocks {
            if power.is_finite() && power >= gate {
                n += 1;
                sum += power;
            }
        }
        if n == 0 {
            return 0.;
        }
        mean = sum / n as f64;
        gate = gate.max(mean * 0.1);
    }
    let headroom = (-1. - 20. * peak.log10()).max(0.);
    let db = (-18. - 10. * mean.log10()).clamp(-12., 9.).min(headroom);
    (db * 10. + 0.5).floor() / 10.
}

/// Espacio real en la cabecera para las últimas palabras del DJ. Un valor
/// negativo mantiene la voz sobre la música de cabina hasta su final.
pub fn window(intro: f64, duration: f64, rate: f64) -> f64 {
    if !intro.is_finite() || !duration.is_finite() || !rate.is_finite() || rate <= 0. {
        return -1.;
    }
    let room = (intro.min(duration) - 1500.) / rate;
    if room >= 2000. {
        room
    } else {
        -1.
    }
}

/// Distancia hasta el instante en que hay que devolver el nivel al cantante.
pub fn remaining(onset: f64, position: f64, rate: f64) -> f64 {
    if rate <= 0. || !rate.is_finite() || onset <= 0. {
        return 0.;
    }
    (onset - position) / rate - 700.
}

/// Curva de saturación de la salida de Web Audio, con zona central lineal.
pub fn shape(x: f64) -> f64 {
    if x.abs() <= 0.82 {
        x
    } else {
        x.signum() * (0.82 + 0.16 * ((x.abs() - 0.82) / 0.16).tanh())
    }
}

/// Limitador estéreo enlazado. La constante de recuperación equivale al
/// bloque de 1152 fotogramas a 44,1 kHz. Nunca separa los dos canales.
pub fn ceiling(peak: f32, previous: f32, frames: usize, rate: u32) -> f32 {
    let target = if peak > 0.955 { 0.955 / peak } else { 1. };
    let recovery = if frames == 1152 && rate == 44100 {
        0.055
    } else {
        1. - 0.945_f32.powf(frames as f32 * 44100. / (1152. * rate.max(1) as f32))
    };
    target.min(previous + recovery * (1. - previous))
}

pub fn limit(pcm: &mut [f32], previous: f32) -> f32 {
    let mut peak = 0.0_f32;
    for x in pcm.iter_mut() {
        if !x.is_finite() {
            *x = 0.;
        }
        peak = peak.max(x.abs());
    }
    let scale = ceiling(peak, previous, pcm.len() / 2, 44100);
    for x in pcm {
        *x *= scale;
    }
    scale
}

/// Las muestras del worklet de Cast llegan en dos planos de 4608 muestras.
pub fn limit_i16(pcm: &mut [i16], previous: f32, rate: u32) -> f32 {
    let peak = pcm.iter().map(|x| x.unsigned_abs()).max().unwrap_or(0) as f32 / 32768.;
    let scale = ceiling(peak, previous, pcm.len() / 2, rate);
    if scale < 1. {
        for x in pcm {
            *x = (*x as f32 * scale) as i16;
        }
    }
    scale
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn stable_level() {
        assert_eq!(gain(&[0., 1e-12], 0.1), 0.);
        assert_eq!(gain(&[1., 0.9], 1.), -12.);
        assert_eq!(gain(&[1e-4; 3], 0.01), 9.);
        assert_eq!(gain(&[1e-4; 3], 1.), 0.);
        assert_eq!(gain(&[1e-5, 0.01, 0.01], 0.4), 2.);
        assert_eq!(gain(&[f64::NAN], 0.4), 0.);
    }
    #[test]
    fn cue() {
        assert_eq!(window(3500., 6000., 1.), 2000.);
        assert_eq!(window(3499., 6000., 1.), -1.);
        assert_eq!(window(4000., 3000., 1.), -1.);
        assert_eq!(window(5000., 6000., 1.25), 2800.);
        assert_eq!(remaining(4000., 3300., 1.), 0.);
    }
    #[test]
    fn stereo() {
        let mut pcm = [0.6, -1.2, f32::NAN, 0.1];
        let k = limit(&mut pcm, 1.);
        assert_eq!(pcm[1], -2. * pcm[0]);
        assert_eq!(pcm[2], 0.);
        assert!(pcm[1].abs() <= 0.95501);
        let mut dry = [0.4, -0.4];
        assert_eq!(limit(&mut dry, 1.), 1.);
        assert!(limit(&mut dry, k) > k);
        let mut out = [i16::MIN, i16::MAX, 0, 1];
        assert!(limit_i16(&mut out, 1., 48000) < 1.);
        assert!(out[0].unsigned_abs() < 31300 && out[1] > 31000);
        assert_eq!(shape(0.7), 0.7);
        assert!(shape(8.) <= 0.98);
    }
}
