//! Inferencia local con los pesos vocal.bin de Ondia. La extracción de las
//! 210 características y la regla de entrada coinciden con VocalNet / vocal.js.
//! Solo se conservan los 64 espectros de la ventana móvil.
use std::{array, borrow::Cow, f64::consts::TAU, sync::LazyLock};

const RATE: usize = 16_000;
const FFT: usize = 512;
const HOP: usize = FFT / 2;
const FRAMES: usize = 64;
const LENGTH: usize = (FRAMES - 1) * HOP + FFT;
const STEP: usize = HOP * FRAMES / 2;
const BANDS: usize = 29;
const BINS: [usize; BANDS + 1] = [
    2, 4, 6, 8, 10, 12, 14, 16, 19, 22, 25, 28, 32, 36, 41, 46, 52, 59, 67, 76, 86, 98, 111, 125,
    141, 159, 179, 201, 226, 257,
];
const REGIONS: [usize; 7] = [2, 9, 20, 38, 76, 138, 226];
const FEATURES: usize = 210;
const BYTES: usize = (2 * FEATURES + (FEATURES + 1) * 48 + 49 * 16 + 17) * 4;

#[repr(C)]
#[derive(Debug, PartialEq)]
pub struct OndiaVocal {
    pub first: f64,
    pub last: f64,
}
const UNKNOWN: OndiaVocal = OndiaVocal {
    first: -1.,
    last: -1.,
};

fn weights(raw: &[u8]) -> Option<Vec<f64>> {
    if raw.len() != BYTES {
        return None;
    }
    raw.as_chunks::<4>()
        .0
        .iter()
        .enumerate()
        .map(|(i, b)| {
            let w = f64::from(f32::from_le_bytes(*b));
            (w.is_finite() && (!(FEATURES..2 * FEATURES).contains(&i) || w > 0.)).then_some(w)
        })
        .collect()
}

// Mismo filtro Butterworth a 7100 Hz y remuestreo por integración de área
// que en TrackLevels. No se pierde el reloj fraccionario al pasar de 44,1 kHz.
fn resample(pcm: &[f32], rate: usize) -> Cow<'_, [f32]> {
    if rate == RATE {
        return Cow::Borrowed(pcm);
    }
    let mut samples = Vec::with_capacity(pcm.len() * RATE / rate);
    let mut phase = 0;
    let (mut area, mut z1, mut z2) = (0., 0., 0.);
    let k = (std::f64::consts::PI * 7100. / rate as f64).tan();
    let q = 2f64.sqrt() * k;
    let norm = 1. / (1. + q + k * k);
    let b0 = k * k * norm;
    let a1 = 2. * (k * k - 1.) * norm;
    let a2 = (1. - q + k * k) * norm;
    for &s in pcm {
        let mut x = if s.is_finite() { f64::from(s) } else { 0. };
        if rate > RATE {
            let y = b0 * x + z1;
            z1 = 2. * b0 * x - a1 * y + z2;
            z2 = b0 * x - a2 * y;
            x = y;
        }
        let mut room = RATE;
        while room != 0 {
            let n = room.min(rate - phase);
            area += n as f64 * x;
            phase += n;
            room -= n;
            if phase == rate {
                samples.push((area / rate as f64).clamp(-1., 1.) as f32);
                phase = 0;
                area = 0.;
            }
        }
    }
    Cow::Owned(samples)
}

struct Tables {
    hann: [f64; FFT],
    twiddle: [(f64, f64); HOP],
}
static TABLES: LazyLock<Tables> = LazyLock::new(|| Tables {
    hann: array::from_fn(|i| 0.5 - 0.5 * (TAU * i as f64 / (FFT - 1) as f64).cos()),
    twiddle: array::from_fn(|i| (-TAU * i as f64 / FFT as f64).sin_cos()),
});

struct Frame {
    magnitude: [f64; 226],
    band: [f64; BANDS],
    shape: [f64; BANDS],
}
impl Frame {
    fn read(pcm: &[f32], table: &Tables) -> Self {
        let mut re = [0.; FFT];
        let mut im = [0.; FFT];
        for (i, &v) in pcm[..FFT].iter().enumerate() {
            if v.is_finite() {
                re[i.reverse_bits() >> (usize::BITS - FFT.ilog2())] = f64::from(v) * table.hann[i];
            }
        }
        let mut half = 1;
        while half < FFT {
            for base in (0..FFT).step_by(2 * half) {
                for k in 0..half {
                    let i = base + k;
                    let j = i + half;
                    let (sin, cos) = table.twiddle[k * (HOP / half)];
                    let x = re[j] * cos - im[j] * sin;
                    let y = im[j] * cos + re[j] * sin;
                    re[j] = re[i] - x;
                    im[j] = im[i] - y;
                    re[i] += x;
                    im[i] += y;
                }
            }
            half *= 2;
        }
        let mut magnitude = [0.; 226];
        let mut band: [f64; BANDS] = array::from_fn(|b| {
            (BINS[b]..BINS[b + 1])
                .map(|k| {
                    let p = re[k] * re[k] + im[k] * im[k];
                    if k < magnitude.len() {
                        magnitude[k] = (p + 1e-8).sqrt();
                    }
                    p
                })
                .sum()
        });
        let floor = 1e-6 * band.iter().sum::<f64>() + 1e-9;
        for v in &mut band {
            *v = (*v + floor).ln();
        }
        let mean = band.iter().sum::<f64>() / BANDS as f64;
        let shape = band.map(|v| v - mean);
        Frame {
            magnitude,
            band,
            shape,
        }
    }
}

fn stats(values: impl Iterator<Item = f64>) -> (f64, f64) {
    let (mut sum, mut square, mut n) = (0., 0., 0.);
    for v in values {
        sum += v;
        square += v * v;
        n += 1.;
    }
    let mean = sum / n;
    (mean, (square / n - mean * mean).max(0.).sqrt())
}

fn features(frames: &[Frame]) -> [f64; FEATURES] {
    let mut x = [0.; FEATURES];
    for b in 0..BANDS {
        (x[b], x[b + BANDS]) = stats(frames.iter().map(|f| f.shape[b]));
        x[b + 2 * BANDS] = stats(frames.iter().map(|f| f.band[b])).1;
        for (j, lag) in [1, 6, 16].into_iter().enumerate() {
            let diff = (lag..FRAMES).map(|i| (frames[i].shape[b] - frames[i - lag].shape[b]).abs());
            x[b + (3 + j) * BANDS] = diff.sum::<f64>() / (FRAMES - lag) as f64;
        }
    }
    let mut index = 6 * BANDS;
    for lag in [1, 5, 14] {
        for region in REGIONS.windows(2) {
            (x[index], x[index + 1]) = stats((lag..FRAMES).map(|t| {
                let (mut diff, mut power) = (0., 1e-9);
                for k in region[0]..region[1] {
                    let a = frames[t].magnitude[k];
                    let b = frames[t - lag].magnitude[k];
                    diff += (a - b) * (a - b);
                    power += a * a + b * b;
                }
                diff / power
            }));
            index += 2;
        }
    }
    x
}

fn dense<const N: usize>(x: &[f64], weights: &mut &[f64]) -> [f64; N] {
    let (matrix, rest) = weights.split_at(x.len() * N);
    let (bias, rest) = rest.split_at(N);
    *weights = rest;
    array::from_fn(|j| {
        let row = &matrix[j * x.len()..(j + 1) * x.len()];
        let sum = x.iter().zip(row).fold(bias[j], |s, (v, w)| s + v * w);
        if N == 1 {
            sum
        } else {
            sum.max(0.)
        }
    })
}

fn predict(pcm: &[f32], w: &[f64]) -> Vec<f64> {
    let mut frames = Vec::with_capacity(FRAMES);
    let mut scores = Vec::with_capacity(57);
    for window in pcm.windows(LENGTH).step_by(STEP) {
        if !frames.is_empty() {
            frames.drain(..FRAMES / 2);
        }
        for i in frames.len()..FRAMES {
            frames.push(Frame::read(&window[i * HOP..], &TABLES));
        }
        let power = window
            .iter()
            .filter(|v| v.is_finite())
            .map(|&v| f64::from(v).powi(2))
            .sum::<f64>();
        if power < LENGTH as f64 * 1e-6 {
            scores.push(0.);
            continue;
        }
        let mut x = features(&frames);
        for (i, v) in x.iter_mut().enumerate() {
            *v = ((*v - w[i]) / w[i + FEATURES]).clamp(-5., 5.);
        }
        let mut rest = &w[2 * FEATURES..];
        let one = dense::<48>(&x, &mut rest);
        let two = dense::<16>(&one, &mut rest);
        let [logit] = dense::<1>(&two, &mut rest);
        scores.push(if logit.is_finite() {
            1. / (1. + (-logit).exp())
        } else {
            0.
        });
    }
    scores
}

fn marks(scores: &[f64]) -> OndiaVocal {
    if scores.len() < 3 {
        return UNKNOWN;
    }
    let mut cue = UNKNOWN;
    let early = scores.iter().take(5);
    if early.clone().any(|&p| p >= 0.95) || early.filter(|&&p| p >= 0.30).count() >= 2 {
        cue.first = 0.;
    } else if let Some(first) = scores.iter().position(|&p| p >= 0.70) {
        let confirmed = scores
            .iter()
            .enumerate()
            .any(|(i, &p)| p >= 0.80 && scores[i + 1..].iter().take(2).any(|&later| later >= 0.80));
        if confirmed {
            let mut start = first;
            while start > first.saturating_sub(2) && scores[start - 1] >= 0.35 {
                start -= 1;
            }
            let at = (start * STEP) as f64 / RATE as f64;
            cue.first = if at < 3.5 { 0. } else { at };
        }
    }
    // Para la cola protegemos hasta el final de la última ventana probable.
    // Una sola indicación fuerte o dos próximas más débiles bastan para esperar.
    if let Some((i, _)) = scores.iter().enumerate().rev().find(|&(i, &p)| {
        p >= 0.70 || (p >= 0.30 && scores[i.saturating_sub(4)..i].iter().any(|&v| v >= 0.30))
    }) {
        cue.last = (i * STEP + LENGTH) as f64 / RATE as f64;
    }
    cue
}

/// # Safety
/// `pcm` y `model` apuntan a búferes alineados legibles de `count` muestras
/// y `bytes` octetos respectivamente. Ambos pueden ser nulos.
#[no_mangle]
pub unsafe extern "C" fn ondia_ios_vocals(
    pcm: *const f32,
    count: usize,
    rate: usize,
    model: *const u8,
    bytes: usize,
) -> OndiaVocal {
    if pcm.is_null()
        || model.is_null()
        || bytes != BYTES
        || !(8_000..=384_000).contains(&rate)
        || count < 2 * rate
    {
        return UNKNOWN;
    }
    // SAFETY: el tamaño del modelo es exacto y el audio se limita a 30 s.
    let model = unsafe { std::slice::from_raw_parts(model, BYTES) };
    let pcm = unsafe { std::slice::from_raw_parts(pcm, count.min(30 * rate)) };
    let Some(w) = weights(model) else {
        return UNKNOWN;
    };
    marks(&predict(&resample(pcm, rate), &w))
}

#[cfg(test)]
mod tests {
    use super::*;
    const MODEL: &[u8] = include_bytes!("../../../iOS/Resources/vocal.bin");

    #[test]
    fn reject_invalid_model_and_inputs() {
        assert!(weights(&MODEL[..BYTES - 1]).is_none());
        assert!(weights(&vec![0; BYTES]).is_none());
        let mut bad = MODEL.to_vec();
        bad[..4].copy_from_slice(&f32::NAN.to_le_bytes());
        assert!(weights(&bad).is_none());
        let pcm = vec![f32::NAN; RATE * 3];
        let result =
            unsafe { ondia_ios_vocals(pcm.as_ptr(), pcm.len(), RATE, MODEL.as_ptr(), BYTES) };
        assert_eq!(result, UNKNOWN);
    }

    #[test]
    fn compared_to_desktop_inference() {
        // Misma señal de prueba sintética y puntuaciones de Mac/ui/vocal.js.
        let w = weights(MODEL).unwrap();
        let pcm: Vec<_> = (0..RATE * 8)
            .map(|i| {
                let t = i as f64 / RATE as f64 * std::f64::consts::PI;
                (0.25 * (t * 440. + 7. * (t * 16.).sin()).sin()
                    + 0.13 * (t * 880.).cos() * (t * 10.).sin()
                    + 0.08 * (t * t * 157. / std::f64::consts::PI).sin()) as f32
            })
            .collect();
        let scores = predict(&pcm, &w);
        assert_eq!(scores.len(), 14);
        for (i, p) in [
            (6, 0.000054385621014335545),
            (7, 0.001404152392007844),
            (8, 0.00003812361924089828),
        ] {
            assert!((scores[i] - p).abs() < 1e-8, "{} != {p}", scores[i]);
        }
        assert_eq!(marks(&scores), UNKNOWN);
    }

    #[test]
    fn protects_early_vocals_and_late_tail() {
        assert_eq!(marks(&[1., 1.]), UNKNOWN);
        assert_eq!(marks(&[0., 0., 0.96, 0., 0.]).first, 0.);
        assert_eq!(marks(&[0.3, 0., 0., 0., 0.3, 0.]).first, 0.);
        let mut scores = [0.; 24];
        scores[8] = 0.35;
        scores[9] = 0.35;
        scores[10] = 0.70;
        assert_eq!(marks(&scores).first, -1.);
        scores[16] = 0.80;
        scores[18] = 0.80;
        assert_eq!(
            marks(&scores),
            OndiaVocal {
                first: 4.096,
                last: 10.256
            }
        );
    }

    #[test]
    fn resampling_preserves_audio_clock() {
        for rate in [8000, 11025, 16000, 22050, 44100, 48000, 96000, 192000] {
            let pcm = vec![0.4; rate * 2];
            let out = resample(&pcm, rate);
            assert_eq!(out.len(), RATE * 2);
            assert!((out[RATE] - 0.4).abs() < 0.001);
        }
    }
}
