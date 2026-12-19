"""Control del plato y remuestreo con reloj virtual y muestras sintéticas.
Uso desde Ondia: python3 extras/test-vinyl/run.py /ruta/json.jar"""
from pathlib import Path
import sys
import subprocess as sp
from tempfile import TemporaryDirectory

here=Path(__file__).parent.resolve()
src=here.parents[1]/'app/src/main/java/es/ivsu/ondia'
os=here.parent/'test-preload/src/android/os'
service=(src/'RadioService.java').read_text()
plate=service[service.index('private final class Plate {'):service.index('private void watch(MediaPlayer')]
with TemporaryDirectory() as root:
    target=Path(root)/'Probe.java'
    target.write_text((here/'Probe.java').read_text().replace('// @PLATE',plate))
    sp.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',root,'-cp',sys.argv[1],
            target,src/'OndiaEngine.java',src/'VinylMotor.java',src/'RadioMix.java',os/'Handler.java',os/'Looper.java',os/'SystemClock.java'],check=True)
    sp.run(['java','-ea','-cp',root+':'+sys.argv[1],'es.ivsu.ondia.Probe'],check=True)
