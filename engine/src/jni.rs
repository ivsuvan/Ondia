//! JNI recibe bloques acotados del servicio de radio. No se retienen
//! referencias a objetos, hilos o búferes de Android al volver a Java.
use crate::{audio, beat, mix};
use jni_sys::{jboolean, jclass, jdoubleArray, jfloatArray, JNIEnv, JNI_FALSE, JNI_TRUE};

// Todos los métodos reciben el JNIEnv del hilo que los invoca. Las funciones
// Region copian solo el rango solicitado y no inmovilizan el heap de la JVM.
unsafe fn len(env: *mut JNIEnv, array: jdoubleArray) -> usize {
    if array.is_null() {
        return 0;
    }
    ((**env).GetArrayLength.unwrap())(env, array) as usize
}
unsafe fn read(env: *mut JNIEnv, array: jdoubleArray, buf: &mut [f64]) -> bool {
    if buf.is_empty() || len(env, array) < buf.len() {
        return false;
    }
    ((**env).GetDoubleArrayRegion.unwrap())(env, array, 0, buf.len() as i32, buf.as_mut_ptr());
    ((**env).ExceptionCheck.unwrap())(env) == JNI_FALSE
}
unsafe fn write(env: *mut JNIEnv, array: jdoubleArray, buf: &[f64]) -> jboolean {
    if len(env, array) < buf.len() {
        return JNI_FALSE;
    }
    ((**env).SetDoubleArrayRegion.unwrap())(env, array, 0, buf.len() as i32, buf.as_ptr());
    if ((**env).ExceptionCheck.unwrap())(env) == JNI_FALSE {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
extern "system" fn Java_es_ivsu_ondia_OndiaEngine_abi(_: *mut JNIEnv, _: jclass) -> i32 {
    200
}

#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_OndiaEngine_plan(
    env: *mut JNIEnv,
    _: jclass,
    out: f64,
    incoming: f64,
    pos: f64,
    speed: f64,
    seconds: f64,
    limit: f64,
    ob: f64,
    op: f64,
    ib: f64,
    ip: f64,
    wide: f64,
    result: jdoubleArray,
) -> jboolean {
    let plan = mix::plan(
        out, incoming, pos, speed, seconds, limit, ob, op, ib, ip, wide,
    );
    write(env, result, &plan)
}

#[no_mangle]
extern "system" fn Java_es_ivsu_ondia_OndiaEngine_envelope(
    _: *mut JNIEnv,
    _: jclass,
    start: f64,
    end: f64,
    pivot: f64,
    pattern: f64,
    pos: f64,
) -> f64 {
    mix::envelope(start, end, pivot, pattern, pos)
}
#[no_mangle]
extern "system" fn Java_es_ivsu_ondia_OndiaEngine_compensate(
    _: *mut JNIEnv,
    _: jclass,
    ratio: f64,
    start: f64,
    end: f64,
    pivot: f64,
    pattern: f64,
    at: f64,
    inside: f64,
    limit: f64,
    bpm: f64,
) -> f64 {
    mix::compensate(ratio, start, end, pivot, pattern, at, inside, limit, bpm)
}

#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_OndiaEngine_detect(
    env: *mut JNIEnv,
    _: jclass,
    low: jdoubleArray,
    mid: jdoubleArray,
    high: jdoubleArray,
    n: i32,
    hz: i32,
    start: f64,
    result: jdoubleArray,
) -> jboolean {
    if !(600..=3100).contains(&n) || hz != 100 {
        return JNI_FALSE;
    }
    let n = n as usize;
    let mut bands = vec![0.; n * 3];
    for (buf, src) in bands.chunks_exact_mut(n).zip([low, mid, high]) {
        if !read(env, src, buf) {
            return JNI_FALSE;
        }
    }
    let grid = beat::from_power(&bands, n, hz as usize, start).unwrap_or_default();
    write(env, result, &grid)
}

#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_OndiaEngine_consensus(
    env: *mut JNIEnv,
    _: jclass,
    readings: jdoubleArray,
) -> f64 {
    let n = len(env, readings);
    let mut temp = [0.; 128];
    if n > temp.len() || !n.is_multiple_of(4) || !read(env, readings, &mut temp[..n]) {
        return f64::NAN;
    }
    beat::consensus(temp[..n].as_chunks::<4>().0)
}

#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_OndiaEngine_gain(
    env: *mut JNIEnv,
    _: jclass,
    blocks: jdoubleArray,
    peak: f64,
) -> f64 {
    let n = len(env, blocks);
    let mut temp = [0.; 512];
    if n > temp.len() || !read(env, blocks, &mut temp[..n]) {
        return f64::NAN;
    }
    audio::gain(&temp[..n], peak)
}
#[no_mangle]
extern "system" fn Java_es_ivsu_ondia_OndiaEngine_window(
    _: *mut JNIEnv,
    _: jclass,
    intro: f64,
    duration: f64,
    speed: f64,
) -> f64 {
    // RadioMix calcula el cociente con precisión de float, igual que el
    // reloj de MediaPlayer, antes de redondear hacia abajo.
    let room = audio::window(intro, duration, speed);
    if room < 0. && speed > 0. && ((intro.min(duration) - 1500.) as f32 / speed as f32) >= 2000. {
        return 2000.;
    }
    (room as f32).floor() as f64
}

#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_OndiaEngine_limit(
    env: *mut JNIEnv,
    _: jclass,
    pcm: jfloatArray,
    previous: f32,
) -> f32 {
    let mut block = [0.; 2304];
    if len(env, pcm) != block.len() {
        return -1.;
    }
    ((**env).GetFloatArrayRegion.unwrap())(env, pcm, 0, 2304, block.as_mut_ptr());
    if ((**env).ExceptionCheck.unwrap())(env) != JNI_FALSE {
        return -1.;
    }
    let gain = audio::limit(&mut block, previous);
    ((**env).SetFloatArrayRegion.unwrap())(env, pcm, 0, 2304, block.as_ptr());
    gain
}
