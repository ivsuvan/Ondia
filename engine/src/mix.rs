//! Mezclas sin asignaciones. Los dos reproductores comparten la selección
//! de tempo y el control de deriva. Android coloca el solape sobre el reloj
//! del tema saliente (ms). Mac mide la fase desde su final (segundos).
#![allow(clippy::too_many_arguments)]

/// Los códigos 2 a 9 identifican estos pares. En Android se presenta primero
/// la cuenta de la saliente y en Mac la de la entrante.
const FIGURES: [(f64, f64); 8] = [
    (3., 2.),
    (2., 3.),
    (4., 3.),
    (3., 4.),
    (5., 4.),
    (4., 5.),
    (5., 3.),
    (3., 5.),
];
const SIMPLE: f64 = 0.;
const SYNC: f64 = 1.;
const RELAY: f64 = -1.;
const MIN_MS: f32 = 1800.;

fn duration(seconds: f64) -> f64 {
    match seconds {
        4. | 12. | 16. => seconds,
        _ => 8.,
    }
}

fn cap(percent: f64) -> f64 {
    match percent {
        4. => 0.04,
        12. => 0.12,
        _ => 0.08,
    }
}

#[derive(Copy, Clone)]
enum Reference {
    Track,
    Tail,
}

fn valid(bpm: f64, phase: f64) -> bool {
    bpm.is_finite() && bpm > 0. && phase.is_finite()
}

/// El medio tiempo y el doble tiempo tienen prioridad sobre un cruce.
/// Si el margen del oyente impide todos los ajustes, conservamos el tempo
/// y hacemos coincidir un único golpe cuando el modo amplio está activo.
fn tempo(out_bpm: f64, in_bpm: f64, limit: f64, wide: f64, reference: Reference) -> (f64, f64) {
    let tolerance = cap(limit)
        + match reference {
            Reference::Track => 1e-8,
            Reference::Tail => 1e-5,
        };
    let raw = out_bpm / in_bpm;
    for ratio in [raw, raw * 2., raw / 2.] {
        if (ratio - 1.).abs() <= tolerance {
            return (SYNC, ratio);
        }
    }
    if wide != 1. {
        return (SIMPLE, 1.);
    }
    for (i, (a, b)) in FIGURES.iter().copied().enumerate() {
        let ratio = match reference {
            Reference::Track => out_bpm * b / (in_bpm * a),
            Reference::Tail => raw * a / b,
        };
        if (ratio - 1.).abs() <= tolerance {
            return ((i + 2) as f64, ratio);
        }
    }
    (RELAY, 1.)
}

/// Resultado Android [inicio, fin, razón de tempo, patrón, punto de cruce].
/// Los tiempos son ms de archivo, salvo la preferencia de duración en
/// segundos reales. Fin cero indica que no hay espacio para una mezcla.
pub fn plan(
    out_ms: f64,
    in_ms: f64,
    position_ms: f64,
    speed: f64,
    seconds: f64,
    limit: f64,
    out_bpm: f64,
    out_phase_ms: f64,
    in_bpm: f64,
    in_phase_ms: f64,
    wide: f64,
) -> [f64; 5] {
    // Mantener la precisión de las operaciones con float del reproductor.
    let rate = speed as f32;
    if !(0.70..=1.41).contains(&rate)
        || !(0.0..out_ms).contains(&position_ms)
        || !out_ms.is_finite()
        || !in_ms.is_finite()
        || in_ms <= 0.
    {
        return [0.; 5];
    }

    let (mut pattern, mut ratio) = if valid(out_bpm, out_phase_ms) && valid(in_bpm, in_phase_ms) {
        tempo(out_bpm, in_bpm, limit, wide, Reference::Track)
    } else {
        (SIMPLE, 1.)
    };

    let mut length = (out_ms / 3.)
        .min(in_ms / (3. * ratio))
        .min(duration(seconds) * 1000. * rate as f64);
    if pattern == RELAY {
        length = length.min((3600. * rate) as f64);
    }
    let minimum = (MIN_MS * rate) as f64;
    let mut start = (out_ms - length).max((position_ms as f32 - 22. * rate) as f64);
    let mut pivot = 0.;
    if pattern == SYNC {
        let period = 60000. / out_bpm;
        let phase = out_phase_ms - in_phase_ms / ratio;
        start = phase + ((start - phase) / period - 1e-8).ceil() * period;
    } else if pattern != SIMPLE {
        // Buscar un golpe común cerca del centro, desplazando solo el inicio
        // del fundido. La entrante se oye completa desde la primera muestra.
        let period = 60000. / out_bpm;
        let in_period = 60000. / in_bpm;
        let center = (start + out_ms) * 0.5;
        let beat = out_phase_ms + ((center - out_phase_ms) / period).round_ties_even() * period;
        let mut best = f64::INFINITY;
        let mut launch = start;
        for k in -2..=2 {
            let out_at = beat + k as f64 * period;
            let index = (((out_at - start) * ratio - in_phase_ms) / in_period + 1e-8).floor();
            let from = out_at - (in_phase_ms + index * in_period) / ratio;
            let span = out_ms - from;
            if span < minimum || out_at < from + 0.19 * span || out_at > from + 0.81 * span {
                continue;
            }
            let cost = (out_at - (from + out_ms) * 0.5).abs() + 0.22 * (from - start);
            if cost < best {
                best = cost;
                pivot = out_at;
                launch = from;
            }
        }
        if best.is_finite() {
            start = launch;
        } else {
            pattern = SIMPLE;
            ratio = 1.;
        }
    }
    if !start.is_finite() || out_ms - start < minimum {
        return [0.; 5];
    }
    [start.round(), out_ms, ratio, pattern, pivot]
}

pub fn envelope(start_ms: f64, end_ms: f64, pivot_ms: f64, pattern: f64, position_ms: f64) -> f64 {
    if end_ms <= start_ms {
        return 0.;
    }
    if pivot_ms <= start_ms || pivot_ms >= end_ms {
        let p = (position_ms - start_ms) as f32 / (end_ms - start_ms) as f32;
        return p.clamp(0., 1.) as f64;
    }
    let before = position_ms <= pivot_ms;
    let t = if before {
        (position_ms - start_ms) / (pivot_ms - start_ms)
    } else {
        (end_ms - position_ms) / (end_ms - pivot_ms)
    }
    .clamp(0., 1.);
    let fade = 0.5 * if pattern < 0. { t.powi(4) } else { t * t };
    let p = if before { fade } else { 1. - fade };
    p as f32 as f64
}

fn adjust(ratio: f64, error: f64, budget: f64, limit: f64) -> f64 {
    let maximum = cap(limit);
    let delta = (error / budget).clamp(-0.025, 0.025);
    (ratio + delta).clamp(1. - maximum, 1. + maximum)
}

/// El error es periódico. Un pulso entero no requiere corregir el tempo.
/// Se conserva el desempate a par de Math.IEEEremainder también a medio pulso.
pub fn compensate(
    ratio: f64,
    start_ms: f64,
    end_ms: f64,
    pivot_ms: f64,
    pattern: f64,
    at_ms: f64,
    inside_ms: f64,
    limit: f64,
    in_bpm: f64,
) -> f64 {
    if pattern <= SIMPLE || inside_ms <= 0. || !valid(in_bpm, 0.) {
        return ratio;
    }
    let elapsed = at_ms - start_ms;
    let center = if pivot_ms == 0. {
        0.5 * (end_ms - start_ms)
    } else {
        pivot_ms - start_ms
    };
    let budget = center - elapsed;
    if budget < 500. {
        return ratio;
    }
    let period = 60000. / in_bpm;
    let lag = elapsed * ratio - inside_ms;
    let mut error = lag % period;
    let twice = 2. * error.abs();
    if twice > period || (twice == period && (lag.abs() / period).floor() % 2. == 1.) {
        error -= period.copysign(error);
    }
    if !error.is_finite() || error.abs() < 28. {
        return ratio;
    }
    adjust(ratio, error, budget, limit)
}

// Mismo orden de operaciones que mod en el planificador de la interfaz.
// Un desfase de una fracción de muestra puede decidir el pulso del salto.
fn modulo(value: f64, period: f64) -> f64 {
    value - period * (value / period).floor()
}

/// En macOS la salida se mide desde el final y la entrada desde el principio.
/// Todos los tiempos externos son segundos. Si no hay confianza en la rejilla
/// la interfaz entrega 0 BPM. Resultado [razón, solape, cruce, patrón, período].
pub fn mac_plan(
    out_bpm: f64,
    out_phase: f64,
    in_bpm: f64,
    in_phase: f64,
    speed: f64,
    seconds: f64,
    limit: f64,
    wide: f64,
) -> [f64; 5] {
    let speed = if speed.is_finite() && speed > 0. {
        speed
    } else {
        1.
    };
    let span = duration(seconds) * speed;
    let simple = [1., span, span * 0.5, SIMPLE, 0.];
    if !valid(out_bpm, out_phase) || !valid(in_bpm, in_phase) {
        return simple;
    }
    let (pattern, ratio) = tempo(out_bpm, in_bpm, limit, wide, Reference::Tail);
    if pattern == SIMPLE {
        return simple;
    }
    let out_period = 60. / out_bpm;
    let in_period = 60. / in_bpm / ratio;
    let in_phase = in_phase / ratio;
    if pattern == SYNC {
        let period = out_period.min(in_period);
        let offset = in_phase - out_phase;
        let aligned = span - modulo(span - offset + 1e-8, period) + 1e-8;
        return [ratio, aligned, aligned * 0.5, pattern, period];
    }
    let [length, at] = anchor(out_period, out_phase, in_period, in_phase, span);
    [ratio, length, at, pattern, out_period]
}

fn anchor(out_period: f64, out_phase: f64, in_period: f64, in_phase: f64, limit: f64) -> [f64; 2] {
    let first = (((limit * 0.5 - in_phase) / in_period).floor() - 2.).max(0.);
    let mut best = [0.; 2];
    let mut loss = f64::INFINITY;
    for i in 0..6 {
        let at = in_phase + (first + i as f64) * in_period;
        let span = limit - modulo(limit + out_phase - at + 1e-8, out_period) + 1e-8;
        if at < 0.2 || span - at < 0.2 {
            continue;
        }
        let score = 2. * (at - span * 0.5).abs() + (limit - span);
        if score < loss {
            loss = score;
            best = [span, at];
        }
    }
    best
}

/// Recalcular la coincidencia tras un salto con menos tiempo disponible.
/// En los cruces, in_period e in_phase vienen ya divididos por la razón.
pub fn mac_window(
    span: f64,
    at: f64,
    pattern: f64,
    period: f64,
    out_phase: f64,
    in_period: f64,
    in_phase: f64,
    limit: f64,
) -> [f64; 2] {
    if limit >= span {
        return [span, at];
    }
    if pattern != SYNC && pattern != SIMPLE {
        return anchor(period, out_phase, in_period, in_phase, limit);
    }
    let length = if pattern == SYNC && period > 0. {
        span - ((span - limit) / period).ceil() * period
    } else {
        limit
    };
    [length, length * 0.5]
}

pub fn mac_cross(
    pattern: f64,
    out_period: f64,
    in_period: f64,
    span: f64,
    at: f64,
    time: f64,
) -> f64 {
    if span <= 0. {
        return 0.;
    }
    let linear = (time / span).clamp(0., 1.);
    if pattern == SIMPLE || pattern == SYNC {
        return linear;
    }
    let beats = if pattern > 1. { 1.6 } else { 0.72 };
    let width = at.min(span - at).min(out_period.max(in_period) * beats);
    if width <= 0. {
        return linear;
    }
    let p = ((time - at + width) / (2. * width)).clamp(0., 1.);
    let tail = if time <= at {
        0.5 * time / at
    } else {
        0.5 + 0.5 * (time - at) / (span - at)
    };
    0.18 * tail.clamp(0., 1.) + 0.82 * p * p * (3. - 2. * p)
}

pub fn mac_compensate(ratio: f64, error: f64, budget: f64, limit: f64) -> f64 {
    if budget < 0.5 || !error.is_finite() || error.abs() < 0.028 {
        return ratio;
    }
    adjust(ratio, error, budget, limit)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn near(a: f64, b: f64, tolerance: f64) {
        assert!((a - b).abs() <= tolerance, "{a} ≠ {b} ± {tolerance}");
    }

    fn on_grid(t: f64, phase: f64, period: f64, tolerance: f64) {
        let n = ((t - phase) / period).round();
        near(t, n * period + phase, tolerance);
    }

    fn rising(f: impl Fn(f64) -> f64, span: f64) {
        assert_eq!(f(0.), 0.);
        let mut last = 0.;
        for i in 1..=128 {
            let at = f(span * i as f64 / 128.);
            assert!((last..=1.).contains(&at));
            last = at;
        }
        near(last, 1., 1e-12);
    }

    #[test]
    fn short_tracks_and_missing_pulses() {
        for (out, enter, pos, rate) in [
            (0., 20000., 0., 1.),
            (100000., 0., 0., 1.),
            (100000., 3000., 0., 1.),
            (100000., 120000., 99820., 1.),
            (100000., 120000., 0., 0.),
        ] {
            assert_eq!(
                plan(out, enter, pos, rate, 8., 8., 0., 0., 0., 0., 0.),
                [0.; 5]
            );
        }
        for bpm in [0., f64::NAN, f64::INFINITY] {
            assert_eq!(
                plan(94000., 150000., 100., 1., 8., 8., bpm, 0., 120., 25., 1.),
                [86000., 94000., 1., 0., 0.]
            );
            assert_eq!(
                mac_plan(bpm, 0., 100., 0., 1.25, 12., 12., 1.),
                [1., 15., 7.5, 0., 0.]
            );
        }
        assert_eq!(mac_plan(108., 0., 122., 0., 1., 8., 8., 0.)[3], SIMPLE);
        assert_eq!(mac_plan(108., 0., 122., 0., 1., 8., 12., 0.)[3], SYNC);
    }

    #[test]
    fn half_time_double_time_limits_and_late_seek() {
        for limit in [4., 8., 12.] {
            for (a, b) in [
                (100. + limit, 100.),
                (100. - limit, 100.),
                (155., 78.4),
                (78.4, 155.),
            ] {
                for speed in [0.8, 1., 1.25] {
                    for seconds in [4., 8., 12., 16.] {
                        let mix = |pos| {
                            plan(
                                182843., 134700., pos, speed, seconds, limit, a, 303.2, b, 199.2,
                                1.,
                            )
                        };
                        let [start, end, r, code, pivot] = mix(10000.);
                        assert_eq!(code, SYNC);
                        assert_eq!(pivot, 0.);
                        assert!((r - 1.).abs() <= limit / 100. + 1e-8);
                        assert!(end - start <= seconds * speed * 1000. + 1.);
                        for i in [0., 2., 4., 6.] {
                            on_grid(
                                start + (199.2 + i * 60000. / b) / r,
                                303.2,
                                60000. / a,
                                0.501,
                            );
                        }
                        assert!(mix(start + 103.)[0] > start + 103.);
                        rising(
                            |t| envelope(start, end, pivot, code, start + t),
                            end - start,
                        );
                        let [mr, span, at, mc, period] =
                            mac_plan(a, 0.135, b, 0.31, speed, seconds, limit, 1.);
                        assert_eq!(mc, SYNC);
                        near(mr, r, 1e-12);
                        let [short, _] = mac_window(span, at, mc, period, 0., 0., 0., 3.8);
                        assert!(short <= 3.8 && short <= span);
                        on_grid(short + 0.135, 0.31 / mr, period, 1e-8);
                    }
                }
            }
        }
    }

    #[test]
    fn wide_patterns_share_an_accent_and_do_not_cut_the_intro() {
        for (i, (out_count, in_count)) in FIGURES.iter().copied().enumerate() {
            let a = out_count * 30.;
            let b = in_count * 30.;
            for speed in [0.8, 1., 1.25] {
                for seconds in [4., 8., 12., 16.] {
                    let [start, end, r, code, pivot] = plan(
                        120000., 92000., 100., speed, seconds, 4., a, 178., b, 364., 1.,
                    );
                    assert_eq!(code, (i + 2) as f64);
                    near(r * b * out_count, a * in_count, 1e-8);
                    on_grid(pivot, 178., 60000. / a, 1e-6);
                    on_grid((pivot - start) * r, 364., 60000. / b, 0.57);
                    near(envelope(start, end, pivot, code, pivot), 0.5, 1e-6);
                    rising(
                        |t| envelope(start, end, pivot, code, start + t),
                        end - start,
                    );
                }
            }
        }
        let [start, end, r, code, pivot] = plan(
            150000., 140000., 100., 1., 16., 4., 68., 300., 186., 120., 1.,
        );
        assert_eq!((code, r), (RELAY, 1.));
        assert!((1800.0..=3600.).contains(&(end - start)));
        on_grid(pivot, 300., 60000. / 68., 1e-6);
        near(envelope(start, end, pivot, code, pivot), 0.5, 1e-6);
        rising(
            |t| envelope(start, end, pivot, code, start + t),
            end - start,
        );
    }

    #[test]
    fn tail_anchor_tracks_the_actual_remaining_time() {
        for (a, b, expected) in [
            (84., 122., 2.),
            (120., 80., 3.),
            (128., 96., 5.),
            (100., 125., 6.),
            (150., 90., 9.),
            (60., 185., RELAY),
        ] {
            let [ratio, span, at, pattern, period] = mac_plan(a, 0.175, b, 0.082, 1., 12., 4., 1.);
            assert_eq!(pattern, expected);
            assert!((ratio - 1.).abs() <= 0.040001);
            let in_period = 60. / b / ratio;
            for limit in [12., 9.6, 6.03, 4., 2.8] {
                let [length, center] = mac_window(
                    span,
                    at,
                    pattern,
                    period,
                    0.175,
                    in_period,
                    0.082 / ratio,
                    limit,
                );
                assert!(length <= limit + 1e-8 && length > limit - period - 1e-8);
                on_grid(center, 0.082 / ratio, in_period, 1e-7);
                on_grid(center, length + 0.175, period, 1e-7);
                let cursor = |t| mac_cross(pattern, period, in_period, length, center, t);
                near(cursor(center), 0.5, 1e-8);
                rising(cursor, length);
            }
        }
    }

    #[test]
    fn latency_is_bounded_and_whole_beats_are_ignored() {
        let adjust = |inside| compensate(1., 92000., 100000., 0., SYNC, 93000., inside, 8., 120.);
        for (inside, expected) in [
            (940., 1.02),
            (1060., 0.98),
            (990., 1.),
            (500., 1.),
            (800., 1.025),
            (750., 1.025),
            (250., 0.975),
            (1250., 0.975),
            (1750., 1.025),
        ] {
            near(adjust(inside), expected, 1e-12);
        }
        near(mac_compensate(1., 0.08, 2., 8.), 1.025, 1e-12);
        near(mac_compensate(0.98, -0.10, 2., 4.), 0.96, 1e-12);
        near(mac_compensate(1.075, 0.08, 2., 8.), 1.08, 1e-12);
        assert_eq!(mac_compensate(1.05, 0.014, 2., 8.), 1.05);
        assert_eq!(mac_compensate(1.05, 0.09, 0.35, 8.), 1.05);
    }
}
