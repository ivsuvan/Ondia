//! Detector de pulso de Ondia. Mide una ventana temporal independiente y
//! conserva la fase de los acentos para poder mezclar a medio tiempo.
//! Todos los tiempos de la interfaz pública se expresan en milisegundos.

const FPS: usize = 100;
const LOW: f64 = 56.0;
const HIGH: f64 = 195.0;
const MAX_FRAMES: usize = 31 * FPS;
type Grid = [f64; 4]; // BPM, fase, confianza, fase a medio tiempo

/// El tempo se elige por mayoría entre ventanas independientes. Conservar la
/// fase de cada borde permite mezclar grabaciones con fluctuaciones de tempo.
/// Una sola ventana válida requiere más confianza que dos que coincidan.
pub fn consensus(readings: &[Grid]) -> f64 {
    fn valid(g: &&Grid) -> bool {
        (35.0..=300.0).contains(&g[0]) && g[2] > 0.0 && g[2] <= 1.0
    }
    let usable = readings.iter().filter(valid);
    let count = usable.clone().count();
    let (mut best, mut weight, mut tempo) = (0, 0.0, 0.0);
    for centre in usable.clone() {
        let (mut matches, mut total, mut sum) = (0, 0.0, 0.0);
        for sample in usable.clone() {
            if (sample[0] - centre[0]).abs() <= 0.03 * sample[0].min(centre[0]) {
                matches += 1;
                total += sample[2];
                sum += sample[0] * sample[2];
            }
        }
        if matches > best || (matches == best && total > weight) {
            best = matches;
            weight = total;
            tempo = sum / total;
        }
    }
    if best * 2 > count && (best > 1 || weight > 0.50) {
        tempo
    } else {
        0.0
    }
}

/// Extrae la misma envolvente de energía que Pulse.Envelope en Android.
/// Una cola se puede referenciar al final indicando su duración con signo negativo.
pub fn detect(mono: &[f32], rate: usize, start_ms: f64) -> Option<Grid> {
    if !(8000..=384_000).contains(&rate)
        || !start_ms.is_finite()
        || !(rate * 5..=rate * 31).contains(&mono.len())
    {
        return None;
    }
    let frames = mono.len() * FPS / rate;
    let mut power = vec![0.0; frames * 3];
    let alpha = |hz: f64| 1.0 - (-std::f64::consts::TAU * hz / rate as f64).exp();
    let (dc_alpha, low_alpha, high_alpha) = (alpha(24.0), alpha(155.0), alpha(2450.0));
    let (mut dc, mut low, mut high) = (0.0, 0.0, 0.0);
    // El reloj fraccionario alterna ventanas de distinta longitud cuando la
    // frecuencia de muestreo no es múltiplo de 100 Hz, p. ej., 22050 Hz.
    let mut start = 0;
    for frame in 0..frames {
        let end = ((frame + 1) * rate).div_ceil(FPS);
        let mut energy = [0.0; 3];
        for &sample in &mono[start..end] {
            let mut x = if sample.is_finite() {
                f64::from(sample.clamp(-1.0, 1.0))
            } else {
                0.0
            };
            dc += dc_alpha * (x - dc);
            x -= dc;
            low += low_alpha * (x - low);
            high += high_alpha * (x - high);
            energy[0] += low * low;
            energy[1] += (high - low) * (high - low);
            energy[2] += (x - high) * (x - high);
        }
        for band in 0..3 {
            power[band * frames + frame] = energy[band] / (end - start) as f64;
        }
        start = end;
    }
    // En escritorio se aceptan ventanas más breves. Conservamos el umbral
    // de confianza del analizador PCM para rechazar coincidencias de ruido.
    measure(&power, frames, start_ms).filter(|grid| grid[2] >= 0.48)
}

/// Tres bandas de energía (graves, medios, agudos) de `frames` valores
/// consecutivos por banda. Evita transferir PCM si ya existe la envolvente.
pub fn from_power(power: &[f64], frames: usize, hz: usize, start_ms: f64) -> Option<Grid> {
    if hz != FPS
        || !(6 * FPS..=MAX_FRAMES).contains(&frames)
        || power.len() != 3 * frames
        || !start_ms.is_finite()
        || power.iter().any(|&p| !p.is_finite() || p < 0.0)
    {
        return None;
    }
    measure(power, frames, start_ms)
}

struct Hit {
    time: f64,
    strength: f64,
}

/// Incrementos de energía frente a los 40 ms anteriores. Una percusión
/// breve puede excitar las tres bandas con retardos diferentes.
fn hits(power: &[f64], frames: usize) -> Option<Vec<Hit>> {
    let n = frames as f64;
    let mut energy = 0.0;
    let mut rms = [0.0; 3];
    for (band, p) in power.chunks_exact(frames).enumerate() {
        let mean = p.iter().sum::<f64>() / n;
        rms[band] = mean.sqrt();
        energy += mean;
    }
    if energy <= 1e-9 || !energy.is_finite() {
        return None;
    }
    let mut onset = vec![0.0; frames];
    for (band, p) in power.chunks_exact(frames).enumerate() {
        let floor = 0.14 * rms[band] + 1e-9;
        let scale = [0.60, 0.23, 0.17][band] * (8.0 * rms[band] / energy.sqrt()).min(1.0);
        for i in 5..frames {
            let attack = p[i].sqrt();
            let before = (0.25 * (p[i - 1] + p[i - 2] + p[i - 3] + p[i - 4])).sqrt();
            if attack > before {
                onset[i] += scale * ((attack + floor) / (before + floor)).ln().min(2.2);
            }
        }
    }
    let ss: f64 = onset.iter().map(|x| x * x).sum();
    let threshold = (1.08 * (ss / n).sqrt()).max(0.083);
    let mut result: Vec<Hit> = Vec::with_capacity(frames / 7 + 1);
    for i in 6..frames - 1 {
        if onset[i] < threshold || onset[i] < onset[i - 1] || onset[i] <= onset[i + 1] {
            continue;
        }
        let time = i as f64;
        let strength = onset[i] - threshold * 0.45;
        if let Some(last) = result.last_mut() {
            if time - last.time < 7.0 {
                if strength > last.strength {
                    *last = Hit { time, strength };
                }
                continue;
            }
        }
        result.push(Hit { time, strength });
    }
    if result.len() < 7 || result.last()?.time - result[0].time < FPS as f64 * 4.5 {
        return None;
    }
    Some(result)
}

/// Votación circular de fase a 0,1 BPM. Normalizar por el número de
/// pulsos penaliza rejillas rápidas que solo aciertan un golpe de cada dos.
fn search(hits: &[Hit], n: f64) -> Option<(f64, f64, f64)> {
    let ss: f64 = hits.iter().map(|h| h.strength * h.strength).sum();
    let (mut best, mut period, mut offset) = (0.0, 0.0, 0.0);
    let mut bins = [0.0; (60 * FPS).div_ceil(LOW as usize) + 8];
    for bpm10 in (10.0 * LOW) as usize..=(10.0 * HIGH) as usize {
        let step = (600 * FPS) as f64 / bpm10 as f64;
        let size = step.round() as usize;
        let padded = &mut bins[..size + 8];
        padded.fill(0.0);
        // Cada golpe vota en ocho celdas contiguas. Los extremos se suman
        // una sola vez por tempo para evitar ocho saltos por golpe.
        // Reservar una celda de margen si la fase redondea a size.
        for hit in hits {
            let cycle = hit.time / step;
            let phase = (cycle - (cycle as u32) as f64) * size as f64;
            let i = phase as usize;
            let offset = phase - i as f64;
            for (j, bin) in padded[i..i + 8].iter_mut().enumerate() {
                let distance = 0.25 * (offset - (j as f64 - 3.0));
                *bin += hit.strength * (1.0 - distance * distance);
            }
        }
        for i in 0..3 {
            padded[i + size] += padded[i];
        }
        for i in 3..8 {
            padded[i] += padded[i + size];
        }
        let hist = &padded[3..size + 3];
        let mut peak = 0;
        let mut magnitude = hist[0];
        for (i, &x) in hist.iter().enumerate() {
            if x > magnitude {
                peak = i;
                magnitude = x;
            }
        }
        let score = magnitude / (ss * n / step).sqrt();
        if score > best {
            best = score;
            period = step;
            offset = peak as f64 * step / size as f64;
        }
    }
    (best >= 0.38).then_some((period, offset, best.min(1.0)))
}

fn measure(power: &[f64], frames: usize, start_ms: f64) -> Option<Grid> {
    let n = frames as f64;
    let hits = hits(power, frames)?;
    let (step, offset, confidence) = search(&hits, n)?;
    // Mínimos cuadrados ponderados de tiempo frente a número de golpe.
    let (mut sw, mut sx, mut sy, mut sxx, mut sxy) = (0.0, 0.0, 0.0, 0.0, 0.0);
    let (mut first, mut last, mut matched) = (n, 0.0, 0);
    for hit in hits {
        let t = hit.time;
        let k = ((t - offset) / step).round_ties_even();
        let delta = (t - offset - k * step).abs();
        if delta > 3.5 {
            continue;
        }
        let w = hit.strength * (1.0 - delta * delta / 16.0);
        sw += w;
        sx += w * k;
        sy += w * t;
        sxx += w * k * k;
        sxy += w * k * t;
        first = first.min(t);
        last = t;
        matched += 1;
    }
    if matched < 7 || (matched as f64) < 0.34 * n / step || last - first < 0.48 * n || sw <= 0.0 {
        return None;
    }
    let fit = (sw * sxy - sx * sy) / (sw * sxx - sx * sx);
    let bpm = (60 * FPS) as f64 / fit;
    if (fit - step).abs() > 0.5 || !(LOW - 0.1..=HIGH + 0.1).contains(&bpm) {
        return None;
    }
    let period = 1000.0 * fit / FPS as f64;
    let origin = start_ms + 1000.0 * (sy - fit * sx) / (FPS as f64 * sw);
    let phase = |at: f64, length: f64| at - (at / length).floor() * length;
    let contrast = alternation(power, frames, (origin - start_ms) / 10.0, fit);
    let accent = origin + if contrast < 0.0 { period } else { 0.0 };
    let half_phase = phase(accent, 2.0 * period);
    let required = 0.19 + (160.0 - bpm).max(0.0) * 0.006;
    if bpm >= 2.0 * LOW && contrast.abs() >= required {
        Some([bpm * 0.5, half_phase, confidence, half_phase])
    } else {
        Some([bpm, phase(origin, period), confidence, half_phase])
    }
}

/// Comparar golpes alternos con la energía original. Al comprimir los
/// ataques para buscar el tempo se pierde parte de esa diferencia de nivel.
fn alternation(power: &[f64], frames: usize, mut at: f64, step: f64) -> f64 {
    let attack = |time: f64| {
        let i = time.round() as usize;
        let mut energy = 0.0;
        for band in power.chunks_exact(frames) {
            let before = band[i - 12..i - 4].iter().sum::<f64>();
            let hit = band[i - 3..i + 8].iter().sum::<f64>();
            energy += (hit - 1.375 * before).max(0.0) + 0.12 * hit;
        }
        energy.sqrt()
    };
    let (mut pairs, mut even, mut odd, mut groups, mut slot) = (0, 0, 0, 0, 0);
    let mut sum = 0.0;
    let mut bar = [0.0; 8];
    let mut downbeat = [0; 8];
    while at + step + 8.0 < frames as f64 {
        if at >= 12.0 {
            let (a, b) = (attack(at), attack(at + step));
            bar[slot] = a;
            bar[slot + 1] = b;
            slot += 2;
            if slot == 8 {
                slot = 0;
                let mut peak = 0;
                let total: f64 = bar.iter().map(|x| x * x).sum();
                for i in 1..8 {
                    if bar[i] > bar[peak] {
                        peak = i;
                    }
                }
                if total > 1e-9 {
                    groups += 1;
                    if bar[peak] * bar[peak] > 0.42 * total && bar[peak] > 1.65 * bar[peak ^ 4] {
                        downbeat[peak] += 1;
                    }
                }
            }
            if a + b >= 1e-5 {
                let contrast = (a - b) / (a + b);
                even += i32::from(contrast > 0.10);
                odd += i32::from(contrast < -0.10);
                sum += contrast;
                pairs += 1;
            }
        }
        at += 2.0 * step;
    }
    if pairs >= 6 && even.max(odd) as f64 >= 0.70 * pairs as f64 {
        let mean = sum / pairs as f64;
        if mean.abs() >= 0.19 {
            return mean;
        }
    }
    // Un contratiempo sincopado puede tener el acento dominante cada ocho
    // golpes. Un acento cada cuatro conserva el pulso rápido.
    if groups >= 3 {
        for (i, &count) in downbeat.iter().enumerate() {
            if count >= 3 && count as f64 >= 0.66 * groups as f64 {
                return if i % 2 == 0 { 0.25 } else { -0.25 };
            }
        }
    }
    0.0
}

#[cfg(test)]
mod tests {
    use super::*;

    fn error(phase: f64, expected: f64, period: f64) -> f64 {
        let delta = phase - expected;
        (delta - (delta / period).round() * period).abs()
    }

    fn assert_grid(grid: Grid, bpm: f64, offset: f64, length: f64, tolerance: f64) {
        let [tempo, phase, confidence, half] = grid;
        let period = 60_000.0 / tempo;
        assert!((tempo - bpm).abs() < 0.25, "{bpm} → {grid:?}");
        assert!((0.0..period).contains(&phase));
        assert!((0.0..2.0 * period).contains(&half));
        assert!(confidence > 0.0 && confidence <= 1.0);
        for i in 0..=(length * bpm / 60.0).floor() as i32 {
            let at = offset + f64::from(i) * 60_000.0 / bpm;
            assert!(
                error(phase, at, period) < tolerance,
                "{bpm} → {grid:?}, fase esperada {at}"
            );
        }
    }

    // Mismo metrónomo que en las pruebas de la versión de escritorio.
    fn clicks(bpm: f64, phase: f64, length: usize, accent: usize) -> Vec<f32> {
        let mut pcm = vec![0.0; length * 16_000];
        let mut t = phase;
        let mut count = 0;
        while t < length as f64 {
            let mut level = 1.0;
            if accent == 2 && count % 2 != 0 {
                level = 0.52;
            }
            if accent == 4 && count % 4 != 0 {
                level = 0.70;
            }
            for (i, sample) in pcm
                .iter_mut()
                .skip((t * 16_000.0).round() as usize)
                .take(800)
                .enumerate()
            {
                let x = i as f64;
                *sample = (level * (-x / 130.0).exp() * (x * 0.07).sin()) as f32;
            }
            t += 60.0 / bpm;
            count += 1;
        }
        if accent == 2 {
            for (i, sample) in pcm.iter_mut().enumerate() {
                *sample +=
                    (0.06 * (std::f64::consts::TAU * 330.0 * i as f64 / 16_000.0).sin()) as f32;
            }
        }
        pcm
    }

    #[test]
    fn head_and_tail() {
        for bpm in [
            64.0, 73.0, 80.0, 98.0, 106.4, 108.0, 116.0, 124.0, 138.3, 157.0, 176.0, 185.0,
        ] {
            let pcm = clicks(bpm, 0.17, 20, 1);
            for start in [0.0, -20_000.0] {
                let grid = detect(&pcm, 16_000, start).unwrap();
                assert!((grid[0] - bpm).abs() < 0.09, "{bpm} → {grid:?}");
                assert!(grid[2] >= 0.48);
                assert!(
                    error(grid[1], 170.0 + start, 60_000.0 / bpm) < 12.0,
                    "{bpm} → {grid:?}"
                );
            }
        }
    }

    #[test]
    fn subdivision_and_fast_rhythm() {
        for phase in [0.161, 0.593] {
            for (bpm, accent, expected) in [(162.0, 2, 81.0), (162.0, 4, 162.0), (174.0, 4, 174.0)]
            {
                let pcm = clicks(bpm, phase, 18, accent);
                for start in [0.0, -18_000.0] {
                    let grid = detect(&pcm, 16_000, start).unwrap();
                    assert_grid(grid, expected, phase * 1000.0 + start, 18.0, 15.0);
                }
            }
        }
    }

    #[test]
    fn fractional_clocks_and_seek() {
        for bpm in [
            61.0, 72.0, 80.0, 87.0, 96.0, 103.75, 111.0, 118.0, 123.0, 128.0, 134.25, 145.0, 151.0,
            160.0, 169.0, 180.0, 192.0,
        ] {
            for (rate, start, offset) in [
                (22_050, 0.0, 137.0),
                (16_000, 247_123.35, 231.0),
                (11_025, 101_238.1, 194.0),
            ] {
                let beat = 60.0 / bpm;
                let pcm: Vec<f32> = (0..rate * 18)
                    .map(|i| {
                        let t = i as f64 / rate as f64 + (start - offset) * 0.001;
                        let local = t - beat * (t / beat).floor();
                        (0.75
                            * (std::f64::consts::TAU * 62.0 * local).cos()
                            * (-25.0 * local).exp()) as f32
                    })
                    .collect();
                let grid = detect(&pcm, rate, start).unwrap();
                let first = offset + ((start - offset) / (beat * 1000.0)).ceil() * beat * 1000.0;
                assert_grid(grid, bpm, first, 18.0, 17.0);
            }
        }
    }

    #[test]
    fn planar_power() {
        let frames = 2000;
        let mut power = vec![0.0; 3 * frames];
        for i in (15..frames).step_by(50) {
            power[i] = 0.25;
            power[frames + i] = 0.12;
        }
        let grid = from_power(&power, frames, 100, 750.0).unwrap();
        assert_grid(grid, 120.0, 900.0, 20.0, 0.001);
        assert!(from_power(&power, frames, 200, 0.0).is_none());
        assert!(from_power(&power, frames - 1, 100, 0.0).is_none());
        assert!(from_power(&power, frames, 100, f64::NAN).is_none());
        assert!(from_power(&power, usize::MAX, 100, 0.0).is_none());
        power[0] = f64::NAN;
        assert!(from_power(&power, frames, 100, 0.0).is_none());
    }

    #[test]
    fn invalid_and_non_rhythmic() {
        assert!(detect(&clicks(120.0, 0.17, 4, 1), 16_000, 0.0).is_none());
        assert!(detect(&[], usize::MAX, 0.0).is_none());
        let mut pcm = vec![0.0; 18 * 16_000];
        assert!(detect(&pcm, 16_000, 0.0).is_none());
        let mut seed = 414_u32;
        for x in &mut pcm {
            seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
            *x = seed as f32 / 2147483648.0 - 1.0;
        }
        assert!(detect(&pcm, 16_000, 0.0).is_none());
        for (i, x) in pcm.iter_mut().enumerate() {
            *x = (i as f64 * 0.15).sin() as f32;
        }
        assert!(detect(&pcm, 16_000, 0.0).is_none());
    }

    #[test]
    fn majority_or_no_tempo() {
        let grid = |bpm| [bpm, 0.0, 1.0, 0.0];
        let fast = grid(162.0);
        let slow = grid(81.0);
        assert_eq!(consensus(&[fast, slow, slow]), 81.0);
        assert_eq!(consensus(&[fast, slow, fast]), 162.0);
        assert_eq!(consensus(&[fast, slow]), 0.0);
        assert_eq!(consensus(&[grid(100.0), grid(103.0)]), 101.5);
        assert_eq!(consensus(&[grid(100.0), grid(103.2)]), 0.0);
        assert_eq!(consensus(&[[81.0, 0.0, 0.50, 0.0]]), 0.0);
        assert_eq!(consensus(&[[81.0, 0.0, 0.51, 0.0]]), 81.0);
        assert_eq!(consensus(&[]), 0.0);
    }
}
