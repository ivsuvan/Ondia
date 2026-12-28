"""Ejercita el reloj real en la JVM y las consultas de la app sobre SQLite en memoria."""
from pathlib import Path
from tempfile import TemporaryDirectory
import re
import sqlite3
import subprocess
import sys

here = Path(__file__).resolve().parent
src = (here.parents[1] / "app/src/main/java/es/ivsu/ondia/ListeningLog.java").read_text()
jar = Path(sys.argv[1]).resolve()
assert jar.is_file()

# Simular únicamente el reloj de Android y convertir la escritura asíncrona en una captura.
body = src[src.index("private String id="):src.index("ListeningLog(Context")]
body += src[src.index("void sample("):src.index("disk.execute(")]
probe = """
import java.util.UUID;
import org.json.*;
class SystemClock {
    static long now = 100000L;
    static long elapsedRealtime(){return now;}
}
public class Probe {
    JSONArray samples=new JSONArray();
""" + body + """
    samples.put(new JSONArray(java.util.Arrays.asList(values)));
    }
    public static void main(String[] args) throws Exception {
        Probe log = new Probe();
        JSONObject a = new JSONObject().put("id","a").put("artist","Caro").put("title","Uno").put("genre","Folk");
        JSONObject b = new JSONObject().put("id","b").put("artist","Vera").put("title","Dos");
        log.sample(a,0,null);
        SystemClock.now+=500; log.sample(a,500,null); log.pause();
        assert log.samples.length()==0;
        SystemClock.now+=5000; log.sample(a,500,null);
        SystemClock.now+=1500; log.tail(2000); log.pause();
        SystemClock.now+=40000; log.sample(a,2000,null);
        SystemClock.now+=500; log.sample(a,90000,null);
        SystemClock.now+=1500; log.sample(a,90000,null);
        SystemClock.now+=2000; log.sample(a,92000,null);
        SystemClock.now+=500; log.sample(a,8000,null);
        log.end();
        log.sample(a,0,null); SystemClock.now+=680; log.tail(680); log.end();
        log.sample(a,0,null); SystemClock.now+=1100; log.tail(1100); log.end();
        log.sample(b,0,"Pop"); SystemClock.now+=3400; log.tail(3400); log.end();
        System.out.println(log.samples);
    }
}
"""
with TemporaryDirectory() as tmp:
    path = Path(tmp) / "Probe.java"
    path.write_text(probe)
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-cp", jar, path], check=True)
    import json
    rows = json.loads(subprocess.check_output(["java","-ea","-cp",f"{tmp}:{jar}","Probe"]))

db=sqlite3.connect(":memory:")
for statement in re.findall(r'db.execSQL\("(CREATE [^"]+)"',src):
    db.execute(statement)
insert=re.search(r'execSQL\("(INSERT [^"]+)"',src).group(1)
update=re.search(r'execSQL\("(UPDATE [^"]+)"',src).group(1)
for row in rows:
    db.execute(insert,row)
    db.execute(update,(row[6],row[0],row[1],row[5],row[6]))
totals=re.search(r'rows\(db,"(SELECT count\(\*\) AS n[^"]+)"',src).group(1)
n,ms,first,songs,artists,genres=db.execute(totals).fetchone()
assert (n,ms,songs,artists,genres)==(3,8500,2,2,2)
assert dict(db.execute("SELECT id,sum(ms) FROM plays GROUP BY id"))=={"a":5100,"b":3400}
assert dict(db.execute("SELECT id,genre FROM plays"))=={"a":"Folk","b":"Pop"}
print("OK · escucha, pausa, salida, saltos, espera, repetición, etiquetas de género y totales en SQLite")
