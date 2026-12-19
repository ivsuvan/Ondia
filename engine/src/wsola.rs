//! Solape WSOLA estéreo de la radio de Android. Se ajusta el tempo sin
//! desplazar el tono ni separar los dos canales durante la transición.
use jni_sys::{jclass, jfloatArray, JNIEnv, JNI_FALSE};

const RING: usize = 65_536;
const HOP: usize = 882;
const SEARCH: usize = 300;

// Índices en fotogramas, muestras L/R intercaladas. Las dos pasadas y el
// desempate a favor del centro reproducen el criterio del mezclador Java.
fn best_offset(previous: &[f32], area: &[f32], center: usize) -> usize {
    let last = (area.len() - previous.len()) / 2;
    let search = |middle: usize, first: usize, end: usize, stride: usize| {
        let mut best = middle;
        let mut lowest = f32::MAX;
        for at in (first..=end).step_by(stride) {
            let mut cost = at.abs_diff(middle) as f32 * 1.0e-8;
            let candidate = &area[2 * at..];
            for i in (0..previous.len()).step_by(8) {
                if cost >= lowest {
                    break;
                }
                let l = previous[i] - candidate[i];
                let r = previous[i + 1] - candidate[i + 1];
                cost += l * l + r * r;
            }
            if cost < lowest {
                best = at;
                lowest = cost;
            }
        }
        best
    };
    let coarse = search(center, 0, last, 4);
    search(coarse, coarse.saturating_sub(3), last.min(coarse + 3), 1)
}

fn crossfade(previous: &mut [f32], selected: &[f32]) {
    let frames = previous.len() / 2;
    for i in 0..frames {
        let t = (i + 1) as f32 / frames as f32;
        let t = t * t * (3.0 - 2.0 * t);
        for k in [2 * i, 2 * i + 1] {
            previous[k] += t * (selected[k] - previous[k]);
        }
    }
}

// El bloque de entrada puede cruzar el final del anillo una vez. Copiar
// regiones acotadas evita fijar el array completo durante la búsqueda.
unsafe fn read_ring(env: *mut JNIEnv, ring: jfloatArray, at: usize, dst: &mut [f32]) -> bool {
    let jni = &**env;
    let (Some(read), Some(exception)) = (jni.GetFloatArrayRegion, jni.ExceptionCheck) else {
        return false;
    };
    let first = dst.len().min(2 * (RING - at));
    read(env, ring, (at * 2) as i32, first as i32, dst.as_mut_ptr());
    if exception(env) != JNI_FALSE {
        return false;
    }
    if first < dst.len() {
        let rest = &mut dst[first..];
        read(env, ring, 0, rest.len() as i32, rest.as_mut_ptr());
        if exception(env) != JNI_FALSE {
            return false;
        }
    }
    true
}

// La firma la fija AirPcm. Los dos arrays pertenecen a la misma pista y
// se usan con su cerrojo. El desplazamiento devuelto es relativo a from,
// para que el reloj absoluto de canciones largas siga siendo de 64 bits.
#[no_mangle]
unsafe extern "system" fn Java_es_ivsu_ondia_AirPcm_overlap(
    env: *mut JNIEnv,
    _: jclass,
    samples: jfloatArray,
    block: jfloatArray,
    previous: i32,
    from: i32,
    center: i32,
    span: i32,
    frames: i32,
) -> i32 {
    if env.is_null()
        || (*env).is_null()
        || samples.is_null()
        || block.is_null()
        || previous as usize >= RING
        || from as usize >= RING
        || !(1..=HOP).contains(&(frames as usize))
        || span as usize > 2 * SEARCH
        || !(0..=span).contains(&center)
    {
        return -1;
    }
    let jni = &**env;
    let (Some(len), Some(write), Some(exception)) = (
        jni.GetArrayLength,
        jni.SetFloatArrayRegion,
        jni.ExceptionCheck,
    ) else {
        return -1;
    };
    if len(env, samples) != 2 * RING as i32 || len(env, block) < 2 * frames {
        return -1;
    }
    let mut prev = [0.0; 2 * HOP];
    let mut area = [0.0; 2 * (HOP + 2 * SEARCH)];
    let prev = &mut prev[..2 * frames as usize];
    let area = &mut area[..2 * (frames + span) as usize];
    if !read_ring(env, samples, previous as usize, prev)
        || !read_ring(env, samples, from as usize, area)
    {
        return -1;
    }
    let offset = best_offset(prev, area, center as usize);
    if (from as usize + offset) % RING != previous as usize {
        crossfade(prev, &area[2 * offset..]);
    }
    write(env, block, 0, 2 * frames, prev.as_ptr());
    if exception(env) == JNI_FALSE {
        offset as i32
    } else {
        -1
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn aligns_stereo_and_refines() {
        let mut area = vec![0.0; 2 * (HOP + 2 * SEARCH)];
        for i in 0..area.len() / 2 {
            area[2 * i] = (i as f32 * 0.13).sin();
            area[2 * i + 1] = (i as f32 * 0.21).cos();
        }
        for offset in [0, 1, 39, 299, 301, 599, 600] {
            let reference = &area[2 * offset..2 * (offset + HOP)];
            assert_eq!(best_offset(reference, &area, SEARCH), offset);
        }
    }

    #[test]
    fn handles_ties_and_a_single_frame() {
        assert_eq!(best_offset(&[0.0; 2], &[0.0; 18], 4), 4);
        assert_eq!(best_offset(&[0.0; 2], &[0.0; 2], 0), 0);
        let mut sample = [1., -1.];
        crossfade(&mut sample, &[-1., 1.]);
        assert_eq!(sample, [-1., 1.]);
    }

    #[test]
    fn shares_the_fade_between_channels() {
        let mut samples = [1., -1., 1., -1.];
        crossfade(&mut samples, &[0.; 4]);
        assert_eq!(samples, [0.5, -0.5, 0., 0.]);
    }
}
