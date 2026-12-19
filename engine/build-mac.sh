#!/usr/bin/env bash
# El mismo módulo autocontenido se utiliza en la ventana, los trabajadores
# de análisis y el codificador de Cast de Electron.
set -euo pipefail
cd "$(dirname "$0")"
cargo build --locked --target wasm32-unknown-unknown --lib --release --target-dir target
python3 - <<'PY'
from pathlib import Path
import base64
binary=Path('target/wasm32-unknown-unknown/release/ondia_engine.wasm').read_bytes()
assert binary.startswith(b'\x00asm')
src=Path('desktop.js').read_text(encoding='utf-8')
assert src.count('__ONDIA_WASM__')==1
Path('../Mac/ui/ondia-engine.js').write_text(src.replace('__ONDIA_WASM__',base64.b64encode(binary).decode()),encoding='utf-8')
PY
node -e 'const e=require("../Mac/ui/ondia-engine.js"); if(!e||e.version!=="2.0.0"||e.gain([.01],.5)!==2)throw Error("Fallo al comprobar el motor Rust"); console.log(e.backend,e.version)'
