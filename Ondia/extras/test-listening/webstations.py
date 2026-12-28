"""Prueba WebStations en la JVM. Para ejecutar sin red, pasar la ruta de android-json como argumento."""
from hashlib import sha256
from os import pathsep
from pathlib import Path
from subprocess import run
from sys import argv
from tempfile import TemporaryDirectory
from urllib.request import urlopen

here = Path(__file__).resolve().parent
src = here.parents[1] / 'app/src/main/java/es/ivsu/ondia/WebStations.java'
url = ('https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/'
       '0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar')
digest = 'dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79'

with TemporaryDirectory() as tmp:
    jar = Path(tmp) / 'android-json.jar'
    if len(argv) > 1:
        data = Path(argv[1]).read_bytes()
    else:
        with urlopen(url, timeout=30) as response:
            data = response.read(1_000_000)
    if sha256(data).hexdigest() != digest:
        raise SystemExit('La huella de android-json no coincide con la versión esperada.')
    jar.write_bytes(data)
    run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-encoding', 'UTF-8',
         '-cp', jar, '-d', tmp, src, here / 'WebStationsTest.java'], check=True)
    run(['java', '-ea', '-cp', f'{tmp}{pathsep}{jar}', 'es.ivsu.ondia.WebStationsTest'], check=True)
