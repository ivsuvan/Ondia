//! Adaptador de AVAudioSourceNode. La aguja y la interpolación son las de Android.
use crate::vinyl::{Needle, Tap, BLOCK, WINDOW};

const MAX_FRAMES: usize = 16_384;
const SCALE: f32 = 32768.;

/// # Safety
/// El estado y la salida deben ser exclusivos y los tres búferes disjuntos.
/// El llamador mantiene vivos y alineados los punteros durante la llamada.
/// La posición, el inicio del clip y el destino son milisegundos absolutos.
#[no_mangle]
pub unsafe extern "C" fn ondia_ios_scratch(
    state: *mut Needle,
    mono: *const f32,
    count: usize,
    sample_rate: usize,
    clip_start_ms: f64,
    target_ms: f64,
    level: f64,
    out: *mut f32,
    frames: usize,
) -> bool {
    if out.is_null() || !out.is_aligned() || !(1..=MAX_FRAMES).contains(&frames) {
        return false;
    }
    // SAFETY: el llamador proporciona frames muestras de salida escribibles.
    // El sistema puede entregar memoria aún sin inicializar.
    let output = unsafe {
        std::ptr::write_bytes(out, 0, frames);
        std::slice::from_raw_parts_mut(out, frames)
    };
    if state.is_null()
        || !state.is_aligned()
        || !clip_start_ms.is_finite()
        || !target_ms.is_finite()
        || !(0.0..=1.0).contains(&level)
        || (count != 0
            && (mono.is_null()
                || !mono.is_aligned()
                || !(8_000..=192_000).contains(&sample_rate)
                || count > 30 * sample_rate))
    {
        return false;
    }
    // SAFETY: estado exclusivo del hilo de renderizado, no compartido con SwiftUI.
    let mut needle = unsafe { *state };
    if !needle.cursor_ms.is_finite()
        || !(-5.0..=5.0).contains(&needle.speed)
        || !(0.0..=1.0).contains(&needle.amplitude)
    {
        return false;
    }
    let (samples, rate) = if count == 0 {
        (&[][..], 0)
    } else {
        // SAFETY: el clip es de solo lectura y pertenece al llamador.
        (
            unsafe { std::slice::from_raw_parts(mono, count) },
            sample_rate as i32,
        )
    };

    // Sin memoria dinámica ni sincronización en el callback. Igual que en JNI,
    // a lo sumo 5 ms por bloque. Solo convertimos la ventana necesaria a PCM16.
    let mut taps = [Tap::default(); BLOCK];
    let mut window = [0i16; WINDOW];
    for block in output.chunks_mut(BLOCK) {
        let n = block.len();
        let (first, size) = needle.advance(
            &mut taps[..n],
            level,
            target_ms,
            clip_start_ms,
            rate,
            samples.len(),
        );
        if size > WINDOW {
            output.fill(0.);
            return false;
        }
        let pcm = &mut window[..size];
        for (dst, &x) in pcm.iter_mut().zip(&samples[first..first + size]) {
            *dst = if x.is_finite() {
                (x * SCALE).round() as i16
            } else {
                0
            };
        }
        for (dst, tap) in block.iter_mut().zip(&taps[..n]) {
            *dst = f32::from(tap.sample(first, pcm)) / SCALE;
        }
    }
    // SAFETY: no se ha guardado ningún puntero y el estado continúa bajo control
    // del hilo de renderizado. Solo se publica cuando se completa toda la llamada.
    unsafe { *state = needle };
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn render(
        needle: &mut Needle,
        clip: &[f32],
        rate: usize,
        target: f64,
        level: f64,
        out: &mut [f32],
    ) -> bool {
        unsafe {
            ondia_ios_scratch(
                needle,
                clip.as_ptr(),
                clip.len(),
                rate,
                10_000.25,
                target,
                level,
                out.as_mut_ptr(),
                out.len(),
            )
        }
    }

    #[test]
    fn float_output_matches_android_pcm16_across_callback_sizes() {
        for rate in [8_000, 44_100, 48_000, 192_000] {
            let pcm: Vec<i16> = (0..rate * 2).map(|i| (i * 193) as i16).collect();
            let clip: Vec<_> = pcm.iter().map(|&x| f32::from(x) / SCALE).collect();
            let mut reference = Needle {
                cursor_ms: 11_000.,
                ..Needle::default()
            };
            let mut state = reference;
            let mut taps = [Tap::default(); BLOCK];
            for target in [11_900., 10_100., 12_800., 9_000.] {
                for n in [1, 128, 239, 240, 241, 511, 1024, 4096, MAX_FRAMES] {
                    let mut out = vec![2.; n + 2];
                    assert!(render(
                        &mut state,
                        &clip,
                        rate,
                        target,
                        0.75,
                        &mut out[1..=n]
                    ));
                    assert_eq!((out[0], out[n + 1]), (2., 2.));
                    for block in out[1..=n].chunks(BLOCK) {
                        let (first, size) = reference.advance(
                            &mut taps[..block.len()],
                            0.75,
                            target,
                            10_000.25,
                            rate as i32,
                            pcm.len(),
                        );
                        let window = &pcm[first..first + size];
                        for (tap, &sample) in taps.iter().zip(block) {
                            assert_eq!(sample * SCALE, f32::from(tap.sample(first, window)));
                        }
                    }
                    assert_eq!(state, reference);
                    assert!(state.speed.abs() <= 5.);
                }
            }
        }
    }

    #[test]
    fn invalid_arguments_do_not_move_needle_or_overrun_output() {
        let initial = Needle {
            cursor_ms: 10_001.,
            ..Needle::default()
        };
        let mut state = initial;
        let mut out = [1.; MAX_FRAMES + 1];
        let clip = [1.; 240];
        for (rate, target, level) in [
            (7_999, 11_000., 1.),
            (192_001, 11_000., 1.),
            (48_000, f64::NAN, 1.),
            (48_000, f64::INFINITY, 1.),
            (48_000, 11_000., -0.1),
            (48_000, 11_000., 1.1),
            (48_000, 11_000., f64::NAN),
        ] {
            out[..BLOCK].fill(1.);
            assert!(!render(
                &mut state,
                &clip,
                rate,
                target,
                level,
                &mut out[..BLOCK]
            ));
            assert_eq!(out[..BLOCK], [0.; BLOCK]);
            assert_eq!(state, initial);
        }
        let too_long = vec![0.; 30 * 8_000 + 1];
        assert!(!render(
            &mut state,
            &too_long,
            8_000,
            11_000.,
            1.,
            &mut out[..BLOCK]
        ));
        out.fill(1.);
        assert!(!render(&mut state, &clip, 48_000, 11_000., 1., &mut out));
        assert!(!render(
            &mut state,
            &clip,
            48_000,
            11_000.,
            1.,
            &mut out[..0]
        ));
        assert!(out.iter().all(|&x| x == 1.));
        assert_eq!(state, initial);
    }

    #[test]
    fn malformed_pcm_and_missing_neighbors_are_silent() {
        let mut state = Needle {
            cursor_ms: 10_001.,
            ..Needle::default()
        };
        let mut out = [1.; BLOCK];
        for clip in [&[f32::NAN; 240][..], &[f32::INFINITY; 240], &[0.5]] {
            assert!(render(&mut state, clip, 48_000, 10_002., 1., &mut out));
            assert_eq!(out, [0.; BLOCK]);
        }
        assert!(state.cursor_ms > 10_001.);
        assert_eq!(state.amplitude, 0.);
    }
}
