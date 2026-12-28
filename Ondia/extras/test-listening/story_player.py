"""python3 story_player.py [json-20250517.jar] · Prueba el reproductor sin dispositivo."""
from hashlib import sha256
from os import pathsep
from pathlib import Path
import re
from subprocess import run
from sys import argv
from tempfile import TemporaryDirectory
from urllib.request import urlopen

here = Path(__file__).resolve().parent
src = here.parents[1] / 'app/src/main/java/es/ivsu/ondia/StoryAudio.java'
with TemporaryDirectory() as temp:
    root = Path(temp)
    jar = root / 'json-20250517.jar'
    if len(argv) > 1:
        data = Path(argv[1]).read_bytes()
    else:
        with urlopen('https://repo.maven.apache.org/maven2/org/json/json/20250517/' + jar.name, timeout=30) as reply:
            data = reply.read(200000)
    if sha256(data).hexdigest() != '3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796':
        raise SystemExit('Se necesita org.json:json:20250517')
    jar.write_bytes(data)
    # Solo se quitan las importaciones de Android para resolver los dobles en el mismo paquete.
    source = root / src.name
    source.write_text(re.sub(r'^import android\.[^;]*;', '', src.read_text(encoding='utf-8'), flags=re.M),
                      encoding='utf-8')
    cp = pathsep.join([temp, str(jar)])
    run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-encoding', 'UTF-8',
         '-cp', cp, '-d', temp, source, here / 'StoryPlayerTest.java'], check=True)
    run(['java', '-ea', '-cp', cp, 'es.ivsu.ondia.StoryPlayerTest'], check=True, timeout=20)
