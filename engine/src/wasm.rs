//! Un módulo local por ventana o trabajador. Cada vista de JS se vuelve a
//! construir tras la llamada, pues el análisis puede ampliar la memoria.
use crate::{audio, beat, mix};
use std::cell::RefCell;
thread_local! {
    static DATA:RefCell<Vec<f32>>=const{ RefCell::new(Vec::new()) };
    static PCM:RefCell<[i16;9216]>=const{RefCell::new([0;9216])};
    static VALUES:RefCell<[f64;512]>=const{RefCell::new([0.;512])};
}

#[no_mangle]
pub extern "C" fn abi() -> u32 {
    200
}
#[no_mangle]
pub extern "C" fn values() -> *mut f64 {
    VALUES.with_borrow_mut(|v| v.as_mut_ptr())
}
#[no_mangle]
pub extern "C" fn pcm16() -> *mut i16 {
    PCM.with_borrow_mut(|v| v.as_mut_ptr())
}
#[no_mangle]
pub extern "C" fn samples(n: usize) -> *mut f32 {
    if n > 31 * 48000 {
        return std::ptr::null_mut();
    }
    DATA.with_borrow_mut(|v| {
        v.resize(n, 0.);
        v.as_mut_ptr()
    })
}
fn store(result: &[f64]) {
    VALUES.with_borrow_mut(|v| v[..result.len()].copy_from_slice(result))
}
#[no_mangle]
pub extern "C" fn detect(rate: usize, start: f64) -> bool {
    DATA.with_borrow(|v| match beat::detect(v, rate, start) {
        Some(grid) => {
            store(&grid);
            true
        }
        None => false,
    })
}
#[no_mangle]
pub extern "C" fn consensus(n: usize) -> f64 {
    if n > 128 {
        return 0.;
    }
    VALUES.with_borrow(|v| beat::consensus(v[..4 * n].as_chunks::<4>().0))
}
#[no_mangle]
pub extern "C" fn gain(n: usize, peak: f64) -> f64 {
    if n > 512 {
        return 0.;
    }
    VALUES.with_borrow(|v| audio::gain(&v[..n], peak))
}
#[no_mangle]
pub extern "C" fn limit(previous: f32, rate: u32) -> f32 {
    PCM.with_borrow_mut(|v| audio::limit_i16(v, previous, rate))
}
#[no_mangle]
pub extern "C" fn shape() -> *mut f32 {
    let start = samples(65537);
    DATA.with_borrow_mut(|v| {
        for (i, x) in v.iter_mut().enumerate() {
            *x = audio::shape((i as f64 - 32768.) / 4096.) as f32;
        }
    });
    start
}
#[no_mangle]
pub extern "C" fn window(intro: f64, duration: f64, speed: f64) -> f64 {
    audio::window(intro, duration, speed)
}
#[no_mangle]
pub extern "C" fn remaining(intro: f64, position: f64, speed: f64) -> f64 {
    audio::remaining(intro, position, speed)
}
#[no_mangle]
pub extern "C" fn mac_plan(
    ob: f64,
    op: f64,
    ib: f64,
    ip: f64,
    speed: f64,
    seconds: f64,
    limit: f64,
    wide: f64,
) {
    store(&mix::mac_plan(ob, op, ib, ip, speed, seconds, limit, wide));
}
#[no_mangle]
pub extern "C" fn mac_window(
    span: f64,
    at: f64,
    pattern: f64,
    period: f64,
    op: f64,
    period_in: f64,
    ip: f64,
    limit: f64,
) {
    store(&mix::mac_window(
        span, at, pattern, period, op, period_in, ip, limit,
    ));
}
#[no_mangle]
pub extern "C" fn mac_cross(
    pattern: f64,
    out_period: f64,
    in_period: f64,
    span: f64,
    at: f64,
    time: f64,
) -> f64 {
    mix::mac_cross(pattern, out_period, in_period, span, at, time)
}
#[no_mangle]
pub extern "C" fn mac_compensate(ratio: f64, error: f64, budget: f64, limit: f64) -> f64 {
    mix::mac_compensate(ratio, error, budget, limit)
}
