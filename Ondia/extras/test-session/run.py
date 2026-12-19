"""Ejecuta las acciones reales de cola con almacenamiento y transporte simulados."""
from pathlib import Path
import subprocess as sp
import sys
import tempfile

if len(sys.argv) != 2:
    raise SystemExit("Uso: python3 extras/test-session/run.py /ruta/json.jar")
base = Path(__file__).resolve().parent
src = base.parents[1] / 'app/src/main/java/es/ivsu/ondia'
service = (src / 'RadioService.java').read_text()

def section(start, end):
    a = service.index(start)
    return service[a:service.index(end, a + len(start))]

methods = [
    section('private void addValid(', 'private JSONObject current()'),
    section('private void updateQueue()', 'private void clearBlocks()'),
    section('private void sendQueue()', 'private void loadQueue('),
]
actions = section('            case "shuffle":{', '            case "forgetKey":')
probe = (base / 'Probe.java').read_text()
with tempfile.TemporaryDirectory() as out:
    target = Path(out) / 'Probe.java'
    target.write_text(probe.replace('// @METHODS', '\n'.join(methods)).replace('// @ACTIONS', actions))
    sp.run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-cp', sys.argv[1], '-d', out,
            target, src / 'SessionOrder.java', src / 'Blocks.java'], check=True)
    sp.run(['java', '-ea', '-cp', out + ':' + sys.argv[1], 'es.ivsu.ondia.Probe'], check=True)
