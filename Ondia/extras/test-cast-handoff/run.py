"""Comprueba el transporte real del servicio con receptor y reloj controlados."""
from pathlib import Path
import subprocess
import sys
import tempfile

if len(sys.argv) != 3:
    raise SystemExit("Uso: python3 extras/test-cast-handoff/run.py /ruta/json.jar puerto")
test = Path(__file__).resolve().parent
src = test.parents[1] / 'app/src/main/java/es/ivsu/ondia'
service = (src / 'RadioService.java').read_text()

def section(first, end):
    start = service.index(first)
    return service[start:service.index(end, start + len(first))]

methods = [
    section('public void onAir(boolean active,String text){', 'private float bedLevel()'),
    # Solo se simulan las llamadas de voz de Cast. El resto de onHold usa las salidas locales.
    section('public void onHold(boolean value,String label){','if(value){') + '}',
    section('private boolean casting(){','private final MixDeck cross='),
    section('private void startAudio()', 'private void beginMusic()'),
    section('private void releasePlayer()', 'private MediaDataSource source'),
    section('private final class CastHost', 'private boolean repeating'),
    section('private final Runnable demote=', 'private void switchTo(int i){'),
    'private void focusChange(int change){'+section('if(casting()||dead||universalForeground)return;', '},ui).build();')+'}',
    section('private void switchTo(int i){', '@Override public int onStartCommand'),
]
fakes = {
    'android.content.Context': '''
        public Context getApplicationContext(){return this;}
        public <T> T getSystemService(Class<T> cls){return cls.cast(new android.os.PowerManager());}''',
    'android.os.PowerManager': '''
        public static final int PARTIAL_WAKE_LOCK=1;
        public static final WakeLock lock=new WakeLock();
        public WakeLock newWakeLock(int level,String tag){return lock;}
        public static class WakeLock{
            boolean active;
            public void setReferenceCounted(boolean v){}
            public void acquire(long timeout){assert timeout>0;active=true;}
            public boolean isHeld(){return active;}
            public void release(){active=false;}
        }''',
    'android.os.SystemClock': '''
        public static long now=1000;
        public static long elapsedRealtime(){return now;}''',
    'android.os.Handler': '''
        private final BlockingQueue<Runnable> messages=new LinkedBlockingQueue<>();
        private final Map<Runnable,Long> pending=new HashMap<>();
        public boolean post(Runnable r){return messages.offer(r);}
        public void step() throws Exception{
            Runnable r=messages.poll(25,TimeUnit.MILLISECONDS);
            if (r!=null)r.run();else advance(25);
        }
        public void next() throws Exception{
            Runnable r=messages.poll(3,TimeUnit.SECONDS);
            if(r==null)throw new AssertionError("No hay más respuestas del receptor");
            r.run();
        }
        public void postDelayed(Runnable r,long ms){pending.put(r,SystemClock.now+ms);}
        public void removeCallbacks(Runnable r){pending.remove(r);}
        public void advance(long dt){
            SystemClock.now+=dt;
            for(Runnable r:new ArrayList<>(pending.keySet()))
                if(pending.containsKey(r)&&pending.get(r)<=SystemClock.now){pending.remove(r);r.run();}
        }'''
}
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    (root / 'RadioService.java').write_text((test / 'Probe.java').read_text().replace('// @METHODS', '\n'.join(methods)))
    for path, body in fakes.items():
        package, name = path.rsplit('.', 1)
        (root / (name + '.java')).write_text(
            'package ' + package + ';import java.util.*;import java.util.concurrent.*;public class ' + name + '{' + body + '}')
    subprocess.run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-cp', sys.argv[1],
                    '-d', directory, test.parent / 'test-cast-playback/PreparedDJ.java',
                    src / 'CastPlayback.java', src / 'CastSession.java', src / 'CastWire.java', *root.glob('*.java')], check=True)
    subprocess.run(['java', '-ea', '-cp', directory + ':' + sys.argv[1], 'es.ivsu.ondia.RadioService', sys.argv[2]], check=True, timeout=100)
