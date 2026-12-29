//! Motor de Ondia. Las unidades de los relojes de Android son milisegundos.
//! El adaptador de Web Audio usa segundos para las rampas del contexto.
//! Ningún módulo del motor conoce rutas, claves ni servidores.
pub mod audio;
pub mod beat;
#[cfg(not(target_arch = "wasm32"))]
mod jni;
pub mod mix;
#[cfg(not(target_arch = "wasm32"))]
mod vinyl;
#[cfg(not(target_arch = "wasm32"))]
mod vinyl_jni;
#[cfg(target_arch = "wasm32")]
mod wasm;

#[cfg(not(target_arch = "wasm32"))]
mod wsola;
