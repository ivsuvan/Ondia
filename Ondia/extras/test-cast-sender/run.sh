#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../../.."
t=$(mktemp -d)
trap 'if test -n "${pid:-}";then kill "$pid" 2>/dev/null || true;fi; rm -rf "$t"' EXIT
src=Ondia/app/src/main/java/es/ivsu/ondia
test=Ondia/extras/test-cast-sender
for pair in cert other;do
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=Receptor Cast de prueba' -keyout "$t/key-$pair.pem" -out "$t/$pair.pem" 2>/dev/null
done
mv "$t/key-cert.pem" "$t/key.pem"
openssl req -new -newkey rsa:2048 -nodes -subj '/CN=Otro receptor' -keyout "$t/leafkey.pem" -out "$t/leaf.csr" 2>/dev/null
openssl x509 -req -in "$t/leaf.csr" -CA "$t/other.pem" -CAkey "$t/key-other.pem" -CAcreateserial -days 1 -out "$t/leaf.pem" 2>/dev/null
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp "${JSON_JAR:-android-build/json.jar}" -d "$t" "$src"/{CastWire,CastSession}.java "$test"/CastProbe.java
node "$test"/Receiver.cjs "$t" >"$t/receiver" &
pid=$!
for k in {1..100}; do test ! -f "$t/port" || break; sleep 0.05; done
timeout 45s java -ea -cp "$t:${JSON_JAR:-android-build/json.jar}" es.ivsu.ondia.CastProbe "$(cat "$t/port")" "$t/other.pem" "$t/leaf.pem" "$t/other.pem"
wait "$pid"
pid=""
cat "$t/receiver"
