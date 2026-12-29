#!/usr/bin/env bash
# Desde la raíz de Android: bash extras/test-auto/run.sh /ruta/json.jar
set -euo pipefail
json="$(realpath "${1:?Indica la ruta de org.json}")"
cd "$(dirname "$0")"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
base=../../app/src/main
src=$base/java/es/ivsu/ondia
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$json" -d "$tmp" \
    "$src"/CarCatalog.java "$src"/SourceWindow.java CarProbe.java ../test-source/SourceProbe.java
java -ea -cp "$tmp:$json" es.ivsu.ondia.CarProbe
java -ea -cp "$tmp:$json" es.ivsu.ondia.SourceProbe
python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET
base=Path('../../app/src/main')
a='{http://schemas.android.com/apk/res/android}'
app=ET.parse(base/'AndroidManifest.xml').find('application')
info={e.attrib[a+'name']:e.attrib[a+'resource'] for e in app.findall('meta-data')}
assert info['com.google.android.gms.car.application']=='@xml/automotive_app_desc'
assert info['androidx.car.app.TintableAttributionIcon']=='@drawable/wave'
assert ET.parse(base/'res/xml/automotive_app_desc.xml').find('uses').attrib['name']=='media'
services=[s for s in app.findall('service') if any(e.get(a+'name')=='android.media.browse.MediaBrowserService'
          for e in s.findall('intent-filter/action'))]
assert len(services)==1 and services[0].get(a+'name')=='.PlaybackSource'
assert services[0].get(a+'exported')=='true' and services[0].get(a+'permission') is None
radio=next(s for s in app.findall('service') if s.get(a+'name')=='.RadioService')
assert radio.get(a+'exported')=='false' and radio.get(a+'foregroundServiceType')=='mediaPlayback'
print('OK · descriptor de Android Auto y un único navegador multimedia')
PY
# Inyectar los métodos reales de la sesión multimedia en un controlador de prueba.
python3 - "$tmp" <<'PY'
from pathlib import Path
import sys
service=Path('../../app/src/main/java/es/ivsu/ondia/RadioService.java').read_text()
speak=service[service.index('private boolean carCanSpeak()'):service.index('private void selectQueueItem(')]
assert 'if(carCanSpeak())controls.addCustomAction("ondia.speak","Habla ahora"' in service
assert 'if("ondia.speak".equals(action))carSpeak();' in service
Path(sys.argv[1]+'/Speech.java').write_text('''import org.json.*;
public class Speech {
    boolean ready=true,dead=false,wantsPlay=true,started=true,prepared=true,live=false;
    Speech sourceBrowser=this,store=this,dj=this,trip;
    boolean inCar=true,casting,radio,authorized=true;
    boolean inCar(){return inCar;}
    boolean trustedController(Object s){return authorized;}
    Object session,station;
    JSONObject clips=new JSONObject(),options=new JSONObject();
    int index=1,calls;
    void control(String what,int value){assert what.equals("request");calls++;}
    boolean directCast(){return casting&&!radio;}
    boolean holding(){return false;}
    boolean previewPending(){return false;}
''' + speak + '''
    void run(){
        carSpeak();assert calls==1;
        station=new JSONObject();assert !carCanSpeak();carSpeak();assert calls==1;
        station=null;
        casting=true;assert !carCanSpeak();carSpeak();assert calls==1;
        radio=true;carSpeak();assert calls==2;
        live=true;carSpeak();assert calls==2;
        live=false;trip=this;carSpeak();assert calls==2;
        clips.put("1",new JSONObject());carSpeak();assert calls==3;
        authorized=false;carSpeak();assert calls==3;
        authorized=true;options.put("enabled",false);carSpeak();assert calls==3;
        options.put("enabled",true);wantsPlay=false;carSpeak();assert calls==3;
        wantsPlay=true;inCar=false;carSpeak();assert calls==3;
    }
    public static void main(String[] args){new Speech().run();System.out.println("OK · Habla ahora, Solo canción, emisión de radio, viajes, pausas y mandos");}
}''')
PY
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -proc:none -cp "$json" -d "$tmp" "$tmp/Speech.java"
java -ea -cp "$tmp:$json" Speech
