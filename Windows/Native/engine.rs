// Adaptador de escritorio Windows. Se compila como una DLL sin incluir JNI.
#![allow(dead_code)]
#[path = "../../engine/src/audio.rs"]
mod audio;
#[path = "../../engine/src/beat.rs"]
mod beat;
#[path = "../../engine/src/mix.rs"]
mod mix;

/// Cinco valores de planificación del motor, en ms de archivo.
#[no_mangle]
pub unsafe extern "C" fn ondia_plan(out_ms: f64, in_ms: f64, seconds: f64,
    bpm_a: f64, phase_a: f64, bpm_b: f64, phase_b: f64, result: *mut f64) {
    if result.is_null() { return; }
    let p = mix::plan(out_ms, in_ms, 0., 1., seconds, 8., bpm_a, phase_a, bpm_b, phase_b, 1.);
    unsafe { std::ptr::copy_nonoverlapping(p.as_ptr(), result, 5); }
}

#[no_mangle]
pub extern "C" fn ondia_fade(start: f64, end: f64, pivot: f64, kind: f64, pos: f64) -> f64 {
    mix::envelope(start, end, pivot, kind, pos)
}

/// El llamador mantiene fijados los búferes durante la llamada. Cada ventana
/// de 30 s llega en mono. Solo se emplea para análisis local.
#[no_mangle]
pub unsafe extern "C" fn ondia_measure(mono: *const f32, count: usize, rate: usize, result: *mut f64) {
    if result.is_null() || mono.is_null() || !(8000..=192000).contains(&rate) ||
        count < rate || count > rate*31 { return; }
    let data = unsafe { std::slice::from_raw_parts(mono, count) };
    let grid = beat::detect(data, rate, 0.).unwrap_or([0.;4]);
    let peak = data.iter().fold(0.0_f32, |v,s| v.max(s.abs()));
    let blocks = data.chunks(rate/10).map(|p| {
        p.iter().map(|&s| (s as f64).powi(2)).sum::<f64>() / p.len() as f64
    }).collect::<Vec<_>>();
    let values = [beat::consensus(&[grid]), grid[1], audio::gain(&blocks, peak as f64)];
    unsafe { std::ptr::copy_nonoverlapping(values.as_ptr(), result, 3); }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn overlap_and_speed() {
        let mut p = [0.;5];
        unsafe { ondia_plan(240000., 190000., 8., 120., 0., 118., 0., p.as_mut_ptr()); }
        assert!(p[1] > p[0] && (p[2] - 120./118.).abs() < 0.001);
        assert!(ondia_fade(p[0],p[1],p[4],p[3],p[0]) == 0.);
        assert!(ondia_fade(p[0],p[1],p[4],p[3],p[1]) == 1.);
    }
    #[test] fn silence() {
        let data = [0.0_f32; 48000];
        let mut p = [9.;3];
        unsafe { ondia_measure(data.as_ptr(),data.len(),8000,p.as_mut_ptr()); }
        assert_eq!(p,[0.;3]);
    }
}
