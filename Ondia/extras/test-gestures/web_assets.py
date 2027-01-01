"""Sirve los recursos de Android con el filtro Java, desde los fuentes o el APK."""
from pathlib import Path
import re
import subprocess
import tempfile
from urllib.parse import urlsplit
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2] / 'app/src/main'
ORIGIN = 'https://ondia.invalid/'


def resources(apk=None):
    if apk:
        archive = ZipFile(apk)
        names = ['/' + n[7:] for n in archive.namelist() if n.startswith('assets/')]
    else:
        folder = ROOT / 'assets'
        names = ['/' + p.relative_to(folder).as_posix() for p in folder.rglob('*') if p.is_file()]
    # Mantener una sola lista de recursos públicos, la que usa la aplicación.
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(['javac', '-encoding', 'UTF-8', '-d', classes,
                        ROOT / 'java/es/ivsu/ondia/WebAssets.java',
                        Path(__file__).with_name('WebAssetProbe.java')], check=True)
        allowed = subprocess.check_output(['java', '-cp', classes, 'es.ivsu.ondia.WebAssetProbe',
                                           *names, '/../index.html', '/other.js'], text=True)
    types = dict(line.split('\t') for line in allowed.splitlines())
    assert not {'/../index.html', '/other.js', '/stories.json', '/vocal.bin'} & types.keys()
    if apk:
        with archive:
            data = {n: archive.read('assets' + n) for n in types}
    else:
        data = {n: (folder / n[1:]).read_bytes() for n in types}
    html = data['/index.html'].decode()
    refs = {'/' + n for n in re.findall(r'(?:src|href)="([^"]+)"', html)}
    for path in list(refs):
        if path.endswith('.css') and path in data:
            refs.update('/' + url.strip('"\'') for url in re.findall(r'url\(([^)]+)\)', data[path].decode()))
    assert not refs - types.keys(), ('Recursos bloqueados o ausentes', refs - types.keys())
    print('WebView OK ·', len(refs), 'referencias verificadas')

    def serve(route):
        url = route.request.url
        path = urlsplit(url).path
        if not url.startswith(ORIGIN) or path not in types:
            return route.fulfill(status=404, content_type='text/plain', body='')
        route.fulfill(content_type=types[path], body=data[path])

    return serve
