//! Puente de AudioTrack a la misma aguja que utiliza iOS.
use crate::vinyl::{Needle, Tap, BLOCK, OUTPUT_HZ, WINDOW};
use jni_sys::{jboolean, jclass, jdoubleArray, jshortArray, JNIEnv, JNI_FALSE, JNI_TRUE};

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
    let (first, count) = needle.advance(
        &mut taps[..n],
        level,
        destination,
        f64::from(start_ms),
        rate,
        size,
    );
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
