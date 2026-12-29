//! ABI síncrona de Ondia para Swift. Tiempos en segundos salvo la aguja (ms).
//! Cada búfer pertenece al llamador durante una sola llamada.
#![deny(unsafe_op_in_unsafe_fn)]

#[path = "../../src/audio.rs"]
pub mod audio;
#[path = "../../src/beat.rs"]
pub mod beat;
#[path = "../../src/mix.rs"]
pub mod mix;
mod scratch;
#[path = "../../src/vinyl.rs"]
mod vinyl;
mod vocal;
pub use scratch::ondia_ios_scratch;
pub use vinyl::Needle as OndiaNeedle;

#[repr(C)]
#[derive(Default, Clone, Copy)]
pub struct OndiaAnalysis {
    pub bpm: f64,
    pub phase: f64,
    pub confidence: f64,
    pub half_phase: f64,
    pub gain_db: f64,
    pub peak: f64,
}

#[repr(C)]
#[derive(Default, Clone, Copy)]
pub struct OndiaMix {
    pub start: f64,
    pub end: f64,
    pub ratio: f64,
    pub pattern: f64,
    pub pivot: f64,
}

#[no_mangle]
pub extern "C" fn ondia_ios_abi() -> u32 {
    200
}

/// # Safety
/// `mono` apunta a `count` muestras f32 legibles y alineadas, o es nulo.
#[no_mangle]
pub unsafe extern "C" fn ondia_ios_analyze(
    mono: *const f32,
    count: usize,
    rate: usize,
    start: f64,
) -> OndiaAnalysis {
    if mono.is_null()
        || !(8000..=384_000).contains(&rate)
        || !(rate * 5..=rate * 31).contains(&count)
        || !(start * 1000.).is_finite()
    {
        return OndiaAnalysis::default();
    }
    // SAFETY: el llamador mantiene vivo el PCM. La longitud se acota arriba.
    let samples = unsafe { std::slice::from_raw_parts(mono, count) };
    let [bpm, phase, confidence, half_phase] =
        beat::detect(samples, rate, start * 1000.).unwrap_or_default();

    // Bloques completos de 400 ms como en TrackLevels. En el reproductor
    // estéreo se usa además ondia_ios_gain con la potencia de ambos canales.
    let mut peak: f64 = 0.;
    let block_size = (rate * 2).div_ceil(5);
    let blocks: Vec<_> = samples
        .chunks(block_size)
        .filter_map(|block| {
            let mut sum = 0.;
            for &sample in block {
                if sample.is_finite() {
                    let x = f64::from(sample);
                    peak = peak.max(x.abs());
                    sum += x * x;
                }
            }
            (block.len() == block_size).then_some(sum / block.len() as f64)
        })
        .collect();
    OndiaAnalysis {
        bpm,
        phase: phase / 1000.,
        confidence,
        half_phase: half_phase / 1000.,
        gain_db: audio::gain(&blocks, peak),
        peak,
    }
}

/// # Safety
/// `windows` apunta a `count` lecturas válidas y alineadas, o es nulo.
#[no_mangle]
pub unsafe extern "C" fn ondia_ios_consensus(windows: *const OndiaAnalysis, count: usize) -> f64 {
    if windows.is_null() || !(1..=128).contains(&count) {
        return 0.;
    }
    // SAFETY: memoria del llamador, hasta 128 ventanas igual que en el Mac.
    let windows = unsafe { std::slice::from_raw_parts(windows, count) };
    let grids: Vec<_> = windows
        .iter()
        .map(|w| [w.bpm, w.phase * 1000., w.confidence, w.half_phase * 1000.])
        .collect();
    beat::consensus(&grids)
}

/// # Safety
/// `blocks` apunta a `count` potencias f64 legibles y alineadas, o es nulo.
#[no_mangle]
pub unsafe extern "C" fn ondia_ios_gain(blocks: *const f64, count: usize, peak: f64) -> f64 {
    if blocks.is_null() || !(1..=1_000_000).contains(&count) {
        return 0.;
    }
    // SAFETY: búfer contiguo del llamador, con tamaño limitado.
    audio::gain(unsafe { std::slice::from_raw_parts(blocks, count) }, peak)
}

#[no_mangle]
pub extern "C" fn ondia_ios_plan(
    out_duration: f64,
    in_duration: f64,
    position: f64,
    rate: f64,
    seconds: f64,
    limit: f64,
    out_bpm: f64,
    out_phase: f64,
    in_bpm: f64,
    in_phase: f64,
    wide: bool,
) -> OndiaMix {
    let [start, end, ratio, pattern, pivot] = mix::plan(
        out_duration * 1000.,
        in_duration * 1000.,
        position * 1000.,
        rate,
        seconds,
        limit,
        out_bpm,
        out_phase * 1000.,
        in_bpm,
        in_phase * 1000.,
        f64::from(wide),
    );
    OndiaMix {
        start: start / 1000.,
        end: end / 1000.,
        ratio,
        pattern,
        pivot: pivot / 1000.,
    }
}

#[no_mangle]
pub extern "C" fn ondia_ios_progress(plan: OndiaMix, position: f64) -> f64 {
    if !position.is_finite() {
        return 0.;
    }
    mix::envelope(
        plan.start * 1000.,
        plan.end * 1000.,
        plan.pivot * 1000.,
        plan.pattern,
        position * 1000.,
    )
}

#[no_mangle]
pub extern "C" fn ondia_ios_compensate(
    plan: OndiaMix,
    at: f64,
    inside: f64,
    limit: f64,
    in_bpm: f64,
) -> f64 {
    mix::compensate(
        plan.ratio,
        plan.start * 1000.,
        plan.end * 1000.,
        plan.pivot * 1000.,
        plan.pattern,
        at * 1000.,
        inside * 1000.,
        limit,
        in_bpm,
    )
}

#[no_mangle]
pub extern "C" fn ondia_ios_dj_window(intro: f64, duration: f64, rate: f64) -> f64 {
    audio::window(intro * 1000., duration * 1000., rate).max(0.) / 1000.
}

#[no_mangle]
pub extern "C" fn ondia_ios_remaining(onset: f64, position: f64, rate: f64) -> f64 {
    if !onset.is_finite() || !position.is_finite() {
        return 0.;
    }
    audio::remaining(onset * 1000., position * 1000., rate).max(0.) / 1000.
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ptr;

    #[test]
    fn empty_inputs_are_quiet() {
        unsafe {
            assert_eq!(ondia_ios_analyze(ptr::null(), 0, 0, 0.).bpm, 0.);
            assert_eq!(ondia_ios_gain(ptr::null(), 0, 1.), 0.);
            assert_eq!(ondia_ios_consensus(ptr::null(), 0), 0.);
        }
        assert_eq!(ondia_ios_dj_window(0., 180., 1.), 0.);
        assert_eq!(ondia_ios_remaining(f64::NAN, 1., 1.), 0.);
    }

    #[test]
    fn peak_in_partial_block_still_prevents_clipping() {
        let mut pcm = vec![0.01; 5 * 8000];
        let analyze = |samples: &[f32]| unsafe {
            ondia_ios_analyze(samples.as_ptr(), samples.len(), 8000, 0.)
        };
        assert_eq!(analyze(&pcm).gain_db, 9.);
        *pcm.last_mut().unwrap() = 1.;
        let result = analyze(&pcm);
        assert_eq!(result.gain_db, 0.);
        assert_eq!(result.peak, 1.);
    }

    #[test]
    fn seconds_to_engine_clock_and_back() {
        let m = ondia_ios_plan(94., 150., 0.1, 1., 8., 8., 0., 0., 120., 0.025, true);
        assert_eq!((m.start, m.end), (86., 94.));
        assert_eq!(ondia_ios_progress(m, 90.), 0.5);
        assert_eq!(ondia_ios_dj_window(5., 60., 1.25), 2.8);
        assert_eq!(ondia_ios_remaining(4., 1.3, 1.), 2.);
    }
}
