"""Simula la actualización desde 2.4.1 sobre SQLite en disco, con un proceso por arranque.

python3 history_upgrade.py [android-json.jar sqlite-jdbc-3.49.1.0.jar]
Si no se indican los JAR, se descargan en un directorio temporal y se comprueba su huella.
"""
from hashlib import sha256
from os import pathsep
from pathlib import Path
import re
import sqlite3
from subprocess import run
from sys import argv
from tempfile import TemporaryDirectory
from urllib.request import urlopen

here = Path(__file__).resolve().parent
src = here.parents[1] / 'app/src/main/java/es/ivsu/ondia/ListeningLog.java'
jars = [
    ('com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar',
     'dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79'),
    ('org/xerial/sqlite-jdbc/3.49.1.0/sqlite-jdbc-3.49.1.0.jar',
     '5c8609d2ca341deb8c6f71778974b5ba4995c7d32d7c7c89d9392a3e72c39291')
]


def dependency(i, root):
    key, digest = jars[i]
    if len(argv) > i + 1:
        data = Path(argv[i + 1]).read_bytes()
    else:
        with urlopen('https://repo.maven.apache.org/maven2/' + key, timeout=60) as response:
            data = response.read(20_000_000)
    if sha256(data).hexdigest() != digest:
        raise SystemExit('Huella incorrecta en ' + key)
    jar = root / Path(key).name
    jar.write_bytes(data)
    return str(jar)


with TemporaryDirectory() as temp:
    root = Path(temp)
    # Esquema y nombre literales de la 2.4.1. Nunca se derivan de la versión nueva.
    file = root / 'escuchas.db'
    db = sqlite3.connect(file)
    with db:
        db.executescript('''
            CREATE TABLE plays(visit TEXT PRIMARY KEY,id TEXT,title TEXT,artist TEXT,genre TEXT,at INTEGER,ms INTEGER);
            CREATE INDEX recent ON plays(at DESC);
            PRAGMA user_version=1;
        ''')
        for n in range(53):
            music = [('a', 'Una tarde', 'Mar', 'Rock'), ('b', 'Café', 'Río', 'Jazz')][n % 2]
            db.execute('INSERT INTO plays VALUES(?,?,?,?,?,?,?)',
                       (f'67f19314-84ab-42d2-8dfd-{n:012d}', *music, 1766900000000 + n * 240000, 180000))
    initial = db.execute('SELECT * FROM plays ORDER BY visit').fetchall()
    db.close()

    # Los tipos de Android se sustituyen por los adaptadores JDBC de ListeningUpgradeTest.
    # Se ejecutan sin modificaciones el contador, los hilos, la migración y el SQL de la app.
    source = root / src.name
    source.write_text(re.sub(r'^import android\.[^;]*;', '', src.read_text(encoding='utf-8'),
                             flags=re.M), encoding='utf-8')
    cp = pathsep.join([temp] + [dependency(i, root) for i in range(len(jars))])
    run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-encoding', 'UTF-8',
         '-cp', cp, '-d', temp, source, here / 'ListeningUpgradeTest.java',
         here / 'ListeningClipsTest.java'], check=True)
    for operation, count, elapsed in [('upgrade', 53, 9540000), ('append', 54, 9546000),
                                      ('restore', 54, 9546000), ('clear', 0, 0), ('reopen', 0, 0)]:
        run(['java', '-ea', '-cp', cp, 'es.ivsu.ondia.ListeningUpgradeTest', operation],
            cwd=temp, timeout=20, check=True)
        db = sqlite3.connect(file)
        assert db.execute('PRAGMA integrity_check').fetchone() == ('ok',)
        assert db.execute('PRAGMA user_version').fetchone()[0] == 2
        indices = {index[1] for index in db.execute('PRAGMA index_list(plays)')}
        assert {'recent', 'plays_by_track'} <= indices
        assert db.execute('SELECT count(*), coalesce(sum(ms),0) FROM plays').fetchone() == (count, elapsed)
        if count:
            assert db.execute('SELECT * FROM plays WHERE ms=180000 ORDER BY visit').fetchall() == initial
        db.close()
    print('OK · actualización desde 2.4.1, recuento, fusión repetida y borrado explícito en cinco arranques')
    clips = root / 'wrapped'
    clips.mkdir()
    run(['java', '-ea', '-cp', cp, 'es.ivsu.ondia.ListeningClipsTest'],
        cwd=clips, timeout=20, check=True)
