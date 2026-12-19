//! Aguja del plato de Android. Un bloque de AudioTrack son 5 ms a 48 kHz.
//! La aguja conserva su velocidad al invertir el sentido y al cambiar de clip.
use jni_sys::{jboolean, jclass, jdoubleArray, jshortArray, JNIEnv, JNI_FALSE, JNI_TRUE};

const BLOCK: usize = 240;
const OUTPUT_HZ: i32 = 48_000;
// Velocidad máxima 5x y PCM de hasta 192 kHz, más la pareja de interpolación.
const WINDOW: usize = BLOCK * 5 * 4 + 2;

struct Needle {
    cursor_ms: f64,
    speed: f64,
    amplitude: f64,
}

#[derive(Copy, Clone, Default)]
struct Tap {
    index: f64,
    amplitude: f64,
}

impl Needle {
    // Primera pasada: saber qué fragmento de un clip de hasta 20 s leer de Java.
    // Un bloque puede incluir un cambio de sentido, de ahí los dos extremos.
    fn advance(
        &mut self,
        taps: &mut [Tap],
        level: f64,
        target_ms: f64,
        start_ms: i32,
        rate: i32,
        len: usize,
    ) -> (usize, usize) {
        let dt = 1000.0 / OUTPUT_HZ as f64;
        let step = rate as f64 / 1000.0;
        let mut first = len;
        let mut end = 0;
        for tap in taps {
            let error = target_ms - self.cursor_ms;
            let accel = (error / 12.0 - 2.0 * self.speed) / 12.0;
            self.speed = (self.speed + accel * dt).clamp(-5.0, 5.0);
            self.cursor_ms += self.speed * dt;
            tap.index = (self.cursor_ms - start_ms as f64) * step;
            if tap.index >= 0.0 && tap.index < len.saturating_sub(1) as f64 {
                let i = tap.index as usize;
                let goal = (self.speed.abs() * 15.0).min(1.0) * level;
                self.amplitude += (goal - self.amplitude) * dt / 3.0;
                tap.amplitude = self.amplitude;
                first = first.min(i);
                end = end.max(i + 2);
            } else {
                tap.index = -1.0;
                self.amplitude = 0.0;
            }
        }
        (first, end.saturating_sub(first))
    }
}

impl Tap {
    fn sample(self, first: usize, window: &[i16]) -> i16 {
        if self.index < first as f64 {
            return 0;
        }
        let offset = self.index - first as f64;
        let i = offset as usize;
        let Some([a, b]) = window.get(i..i + 2) else {
            return 0;
        };
        let x = *a as f64 + (*b as f64 - *a as f64) * (offset - i as f64);
        // Math.round de Java dirige el empate hacia el entero mayor, también en negativo.
        let y = (x * self.amplitude).clamp(-32767.0, 32767.0);
        let floor = y.floor();
        floor as i16 + (y - floor >= 0.5) as i16
    }
}

// El hilo de AudioTrack es el único propietario de state y out. Las llamadas
// Region copian a la pila sin retener punteros ni bloquear el recolector de ART.
// La declaración en VinylMotor fija los tipos de los tres arrays.
#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_VinylMotor_renderBlock(
    env: *mut JNIEnv,
    _: jclass,
    state: jdoubleArray,
    samples: jshortArray,
    rate: i32,
    start_ms: i32,
    out: jshortArray,
    hz: i32,
    destination: f64,
    level: f64,
) -> jboolean {
    if env.is_null()
        || (*env).is_null()
        || state.is_null()
        || out.is_null()
        || hz != OUTPUT_HZ
        || !destination.is_finite()
        || !level.is_finite()
        || (!samples.is_null() && !(8_000..=192_000).contains(&rate))
    {
        return JNI_FALSE;
    }
    let jni = &**env;
    let (Some(len), Some(get), Some(set), Some(read), Some(write), Some(exception)) = (
        jni.GetArrayLength,
        jni.GetDoubleArrayRegion,
        jni.SetDoubleArrayRegion,
        jni.GetShortArrayRegion,
        jni.SetShortArrayRegion,
        jni.ExceptionCheck,
    ) else {
        return JNI_FALSE;
    };
    let n = len(env, out) as usize;
    if n > BLOCK || len(env, state) != 3 {
        return JNI_FALSE;
    }
    let mut values = [0.0; 3];
    get(env, state, 0, 3, values.as_mut_ptr());
    if exception(env) != JNI_FALSE || !values.iter().all(|v| v.is_finite()) {
        return JNI_FALSE;
    }
    let [cursor_ms, speed, amplitude] = values;
    let mut needle = Needle {
        cursor_ms,
        speed,
        amplitude,
    };
    let size = if samples.is_null() {
        0
    } else {
        len(env, samples) as usize
    };
    let mut taps = [Tap::default(); BLOCK];
    let (first, count) = needle.advance(&mut taps[..n], level, destination, start_ms, rate, size);
    if count > WINDOW {
        return JNI_FALSE;
    }
    let mut window = [0i16; WINDOW];
    if count > 0 {
        read(
            env,
            samples,
            first as i32,
            count as i32,
            window.as_mut_ptr(),
        );
        if exception(env) != JNI_FALSE {
            return JNI_FALSE;
        }
    }
    let mut block = [0i16; BLOCK];
    for (sample, tap) in block.iter_mut().zip(&taps[..n]) {
        *sample = tap.sample(first, &window[..count]);
    }
    write(env, out, 0, n as i32, block.as_ptr());
    if exception(env) != JNI_FALSE {
        return JNI_FALSE;
    }
    let next = [needle.cursor_ms, needle.speed, needle.amplitude];
    set(env, state, 0, 3, next.as_ptr());
    if exception(env) == JNI_FALSE {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn java_rounding_and_saturation() {
        let half = Tap {
            index: 2.5,
            amplitude: 1.0,
        };
        assert_eq!(half.sample(2, &[-4, -3]), -3);
        assert_eq!(half.sample(2, &[3, 4]), 4);
        assert_eq!(half.sample(2, &[i16::MIN; 2]), -32767);
        assert_eq!(half.sample(2, &[4]), 0);
    }
    #[test]
    fn hand_changes_direction_and_loses_the_clip() {
        let mut needle = Needle {
            cursor_ms: 1000.,
            speed: 0.,
            amplitude: 0.,
        };
        let mut taps = [Tap::default(); BLOCK];
        for &target in &[1900., 100.] {
            for _ in 0..15 {
                let (first, count) = needle.advance(&mut taps, 1., target, 0, 192_000, 384_000);
                assert!(count <= WINDOW && count > 0 && first + count <= 384_000);
                for tap in &taps {
                    assert!(tap.index >= first as f64 && tap.index < (first + count - 1) as f64);
                }
            }
            assert_eq!(needle.speed.signum(), (target - 1000.).signum());
        }
        let last = needle.cursor_ms;
        assert_eq!(needle.advance(&mut taps, 1., 100., 0, 0, 0).1, 0);
        assert!(needle.cursor_ms < last);
        assert_eq!(needle.amplitude, 0.0);
        assert!(taps.iter().all(|tap| tap.sample(0, &[]) == 0));
    }
}
