#!/usr/bin/env bash
set -euo pipefail
if [[ $# -gt 0 ]]; then jar="$(realpath "$1")"; fi
cd "$(dirname "$0")"
jar="${jar:-../../../android-build/json.jar}"
[[ -f "$jar" ]] || { echo 'Indica la ruta a json.jar como primer argumento.' >&2; exit 2; }
tmp=$(mktemp -d)
trap 'if test -n "${pid:-}"; then kill "$pid" 2>/dev/null || true; fi; rm -rf "$tmp"' EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=Receptor Cast de prueba' -keyout "$tmp/key.pem" -out "$tmp/cert.pem" 2>/dev/null
node Receiver.cjs "$tmp" &
pid=$!
for i in {1..100};do test ! -s "$tmp/port" || break;sleep .05;done
python3 run.py "$jar" "$(cat "$tmp/port")"
