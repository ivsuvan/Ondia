"""Comprueba el contenido preparado en Git antes de compartir el repositorio."""
from hashlib import sha256
from pathlib import Path
import json
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT)

def check():
    files = [s.decode() for s in git('ls-files', '-z').split(b'\0') if s]
    if not files:
        raise SystemExit('El índice de Git está vacío.')
    records = json.loads(git('show', ':tools/factory-media.json'))
    errors = []
    private = re.compile(r'(?im)-----BEGIN (?:OPENSSH |RSA |EC |DSA |ENCRYPTED )?PRIVATE KEY-----|\b(?:github_pat_[A-Za-z0-9_]{30,}|gh[pousr]_[A-Za-z0-9]{28,}|sk-(?:proj-)?[A-Za-z0-9_-]{32,})\b')
    # Los ensayos incluyen direcciones ficticias para verificar que se rechazan.
    uri = re.compile(r'''https?://[^/\s:@'"<>]+:[^/\s@'"<>]+@''')
    fixtures = {
        'https://user:pass@', 'https://yo:contraseña@', 'http://127.0.0.1:42000@',
        'https://name:password@', 'https://u:abc@', 'https://u:p@'
    }
    reject = re.compile(r'(?i)(?:^|/)(?:\.env(?:$|\.)|\.npmrc$|local\.properties$|token$|node_modules/|\.ondia/|\.venv/|__pycache__/)|\.(?:aab|apk|ondia|aar|so|node|dylib|jks|keystore|p12|pfx|key|pem|idsig|gguf|onnx|safetensors|log|sqlite\d*|db|part|zip|tgz)$')
    audio = re.compile(r'(?i)\.(?:mp3|wav|pcm|aac|ogg|flac|aiff?|opus|mp4|m4[ab]|lrc|m3u8?|wma|alac|webm|oga|mka|mid)$')
    for f in files:
        if reject.search(f):
            errors.append(f'Archivo de uso local o binario de distribución en {f}')
            continue
        data = git('show', ':'+f)
        if audio.search(f):
            if records.get(f) != sha256(data).hexdigest():
                errors.append(f'Audio sin revisar o modificado en {f}')
        elif b'\x00' not in data:
            text = data.decode(errors='replace')
            sample = f == 'tools/check_release.py' or f.startswith(('Mac/test/', 'Ondia/extras/test-')) or f.endswith('/TestOmni.java')
            urls = set(uri.findall(text))
            allowed = fixtures if sample else set()
            if f == "iOS/Tests/SourceTests.swift":
                allowed = {"https://u:abc@"}
            if f == "iOS/Tests/CollectionTests.swift":
                allowed = {"https://u:p@"}
            if private.search(text) or urls - allowed:
                errors.append(f'Revisar si hay una credencial en {f}')
    errors.extend('Falta el recurso '+f for f in sorted(set(records)-set(files)))
    if errors:
        raise SystemExit('\n'.join(errors))
    print(f'{len(files)} archivos en el índice. {len(records)} recursos de audio de fábrica verificados.')

if __name__ == '__main__':
    check()
