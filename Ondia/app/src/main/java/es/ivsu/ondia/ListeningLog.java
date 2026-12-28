package es.ivsu.ondia;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.*;

/** One row per visit. Never write stream URLs, credentials or lyrics. */
final class ListeningLog extends SQLiteOpenHelper {
    private final ExecutorService disk=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    // Las escrituras y las copias pasan por la misma cola. Un fallo de disco
    // temporal conserva el último valor de cada visita para el siguiente intento.
    private final LinkedHashMap<String,Object[]> unsaved=new LinkedHashMap<>();
    private String id="",visit="",title,artist,genre;
    private long since,heard,written,at;
    private int pos;
    private boolean closed;
    // Esta versión pertenece al esquema SQLite, nunca al número del APK.
    ListeningLog(Context context){super(context,"escuchas.db",null,2);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE plays(visit TEXT PRIMARY KEY,id TEXT,title TEXT,artist TEXT,genre TEXT,at INTEGER,ms INTEGER)");
        db.execSQL("CREATE INDEX recent ON plays(at DESC)");
        indexTracks(db);
    }
    private static void indexTracks(SQLiteDatabase db){
        db.execSQL("CREATE INDEX IF NOT EXISTS plays_by_track ON plays(id)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int before,int after){
        // 2.4.0 y 2.4.1 usaban el esquema 1. Se mantienen todas las filas.
        if(before<2)indexTracks(db);
    }
    void sample(JSONObject song,int cursor,String override){
        if(closed)return;
        long now=SystemClock.elapsedRealtime();
        if(song==null){pause();return;}
        String next=song.optString("id");
        if(!next.equals(id)){
            end();id=next;title=song.optString("title");artist=song.optString("artist");
            genre=override==null||override.trim().isEmpty()?song.optString("genre"):override;
            if(genre.isEmpty())genre="Sin género";
            if(artist.isEmpty())artist="Artista desconocido";
            at=System.currentTimeMillis();visit=UUID.randomUUID().toString();
        }
        // Solo movimiento del reloj de la música. Una búsqueda o la espera de red no son escucha.
        recordDelta(cursor,now);
    }
    void tail(int cursor){if(!closed&&since!=0)recordDelta(cursor,SystemClock.elapsedRealtime());}
    private void recordDelta(int cursor,long now){
        long elapsed=now-since,delta=cursor-pos;
        if(since!=0 && elapsed>0 && elapsed<=5500 && delta>0 && delta<=elapsed*2.5+300)
            heard+=Math.min(elapsed,delta*2);
        since=now;pos=cursor;
        if((written==0&&heard>=1000)||heard-written>=6000)flush();
    }
    void checkpoint(){flush();}
    void pause(){if(since!=0){flush();since=0;}}
    void end(){pause();id="";heard=written=0;}
    private void flush(){
        if(closed||heard<1000||written==heard)return;
        written=heard;
        Object[] values={visit,id,title,artist,genre,at,heard};
        disk.execute(()->{
            unsaved.put((String)values[0],values);
            try{persist(getWritableDatabase());}
            catch(RuntimeException retryLater){/* Se reintenta antes de leer, exportar o cerrar. */}
        });
    }
    private static void accumulate(SQLiteDatabase db,Object[] v){
        db.execSQL("INSERT OR IGNORE INTO plays(visit,id,title,artist,genre,at,ms) VALUES(?,?,?,?,?,?,?)",v);
        // Una instantánea antigua no debe sobreescribir los datos ni restar tiempo.
        db.execSQL("UPDATE plays SET ms=? WHERE visit=? AND id=? AND at=? AND ms<?",new Object[]{v[6],v[0],v[1],v[5],v[6]});
    }
    private void persist(SQLiteDatabase db){
        if(unsaved.isEmpty())return;
        db.beginTransaction();
        try{
            for(Object[] v:unsaved.values())accumulate(db,v);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        unsaved.clear();
    }
    // Solo los llama el trabajador de copias, fuera del hilo de la interfaz.
    JSONArray snapshot() throws Exception {
        return disk.submit(()->{
            SQLiteDatabase db=getWritableDatabase();
            persist(db);
            // No construir una copia en memoria que el formato no admita.
            try(Cursor c=db.rawQuery("SELECT count(*) AS n, sum(length(visit)+length(id)+length(title)+length(artist)+length(genre)+90) AS bytes FROM plays",null)){
                if(c.moveToNext()&&(c.getLong(0)>100000 || c.getLong(1)>24L*1024*1024))
                    throw new IllegalStateException("Historial demasiado grande");
            }
            return rows(db,"SELECT visit,id,title,artist,genre,at,ms FROM plays ORDER BY at,visit");
        }).get();
    }
    void merge(JSONArray visits) throws Exception {
        if(visits.length()==0)return;
        disk.submit(()->{
            SQLiteDatabase db=getWritableDatabase();
            persist(db);
            db.beginTransaction();
            try{
                for(int i=0;i<visits.length();i++){
                    JSONObject r=visits.getJSONObject(i);
                    accumulate(db,new Object[]{r.getString("visit"),r.getString("id"),r.getString("title"),
                        r.getString("artist"),r.getString("genre"),r.getLong("at"),r.getLong("ms")});
                }
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            return null;
        }).get();
    }
    private static JSONArray rows(SQLiteDatabase db,String query)throws Exception{
        JSONArray list=new JSONArray();
        try(Cursor c=db.rawQuery(query,null)){
            while(c.moveToNext()){
                JSONObject item=new JSONObject();
                for(int i=0;i<c.getColumnCount();i++){
                    String name=c.getColumnName(i);
                    if(c.getType(i)==Cursor.FIELD_TYPE_INTEGER)item.put(name,c.getLong(i));
                    else item.put(name,c.getString(i));
                }
                list.put(item);
            }
        }
        return list;
    }
    private static String ranking(String by){
        String cols=by.equals("id")?"id,title,artist":by+" AS title";
        return "SELECT "+cols+",sum(ms) AS ms,count(*) AS n,max(at) AS at FROM plays GROUP BY "+by+" ORDER BY n DESC,ms DESC,at DESC,"+by;
    }
    // Los géneros son los de cada escucha, incluidas las correcciones manuales.
    // La apertura da prioridad al tiempo acumulado y las otras tarjetas, al número de escuchas.
    private static List<String> clipIds(SQLiteDatabase db,String filter,String... args)throws Exception{
        ArrayList<String> ids=new ArrayList<>();
        String order=args.length==0?"sum(ms) DESC,count(*) DESC":"count(*) DESC,sum(ms) DESC";
        String sql="SELECT id FROM plays WHERE id<>'' "+filter+" GROUP BY id ORDER BY "+order+",max(at) DESC,id LIMIT 8";
        try(Cursor c=db.rawQuery(sql,args)){
            while(c.moveToNext())ids.add(c.getString(0));
        }
        return ids;
    }
    // A igualdad de variedad, anteponer los temas mejor clasificados del artista,
    // el género y el top final. La apertura puede usar cualquier tema escuchado.
    private static final int[] CLIP_PRIORITY={1,2,3,4,0};
    // Como máximo 8 × 1 × 8 × 8 × 5 combinaciones, con salida al encontrar cinco temas distintos.
    private static int chooseClips(List<List<String>> options,String[] picks,String[] best,int i,int limit){
        int n=picks.length;
        if(i==n){
            // Minimizar repeticiones, evitar dos seguidas y reservar el nº 1 para su historia.
            int repeats=0,adjacent=0,again=0,near=0;
            for(int k=1;k<n;k++){
                if(picks[k].isEmpty())continue;
                for(int j=k-1;j>=0;j--)if(picks[k].equals(picks[j])){
                    repeats++;
                    if(k-j==1)adjacent++;
                    if(picks[k].equals(picks[1]))again++;
                    if(k-j==2)near++;
                    break;
                }
            }
            int cost=((repeats*n+adjacent)*n+again)*n+near;
            if(cost<limit){System.arraycopy(picks,0,best,0,n);return cost;}
            return limit;
        }
        int story=CLIP_PRIORITY[i];
        List<String> ids=options.get(story);
        for(int j=0;j<Math.max(1,ids.size())&&limit>0;j++){
            picks[story]=ids.isEmpty()?"":ids.get(j);
            limit=chooseClips(options,picks,best,i+1,limit);
        }
        return limit;
    }
    private static JSONArray storyClips(SQLiteDatabase db,JSONObject result)throws Exception{
        JSONArray top=result.getJSONArray("id");
        List<String> hit=new ArrayList<>(),finale=new ArrayList<>();
        for(int i=0;i<top.length();i++){
            String id=top.getJSONObject(i).optString("id");
            if(id.isEmpty())continue;
            if(i==0)hit.add(id);
            finale.add(id);
        }
        List<List<String>> options=new ArrayList<>();
        options.add(top.length()==0?new ArrayList<>():clipIds(db,""));
        options.add(hit);
        for(String key:new String[]{"artist","genre"}){
            JSONObject leader=result.getJSONArray(key).optJSONObject(0);
            options.add(leader==null?new ArrayList<>():clipIds(db,"AND "+key+"=?",leader.optString("title")));
        }
        options.add(finale);
        String[] best=new String[options.size()];
        chooseClips(options,new String[best.length],best,0,Integer.MAX_VALUE);
        JSONArray clips=new JSONArray();
        List<String> used=Arrays.asList(best);
        for(int i=0;i<options.size();i++){
            List<String> ids=options.get(i);
            // Si falta un archivo, probar antes los temas que no suenan en otra historia.
            // Dejar el número uno como último recurso fuera de su tarjeta.
            String first=best[i];
            ids.sort(Comparator.comparingInt(id->id.equals(first)?0:id.equals(best[1])?3:used.contains(id)?2:1));
            clips.put(new JSONArray(ids));
        }
        return clips;
    }
    void query(JSONObject cmd,Consumer<JSONObject> tell){
        if(closed)return;
        flush();
        int page=Math.max(0,Math.min(cmd.optInt("page"),1000000));
        String mode=cmd.optString("mode"),request=cmd.optString("request");
        boolean clear=cmd.optBoolean("clear");
        if(clear)end();
        disk.execute(()->{
            JSONObject result=new JSONObject();
            try{
                result.put("request",request).put("mode",mode).put("page",page);
                SQLiteDatabase db=getWritableDatabase();
                if(clear){db.delete("plays",null,null);unsaved.clear();}
                else persist(db);
                if(page==0){
                    result.put("totals",rows(db,"SELECT count(*) AS n, sum(ms) AS ms, min(at) AS first,count(DISTINCT id) AS songs,count(DISTINCT artist) AS artists,count(DISTINCT genre) AS genres FROM plays").get(0));
                    for(String k:new String[]{"id","artist","genre"})result.put(k,rows(db,ranking(k)+" LIMIT 5"));
                    result.put("clips",storyClips(db,result));
                }
                String q=mode.equals("artist")||mode.equals("genre")||mode.equals("id")?ranking(mode):
                    "SELECT id,title,artist,genre,at,ms,1 AS n FROM plays ORDER BY at DESC,rowid DESC";
                JSONArray data=rows(db,q+" LIMIT 51 OFFSET "+(50*page));
                result.put("more",data.length()>50);
                data.remove(50);result.put("rows",data);
            }catch(Exception e){try{result.put("error","No se ha podido abrir el historial.");}catch(Exception ignored){}}
            ui.post(()->{if(!closed)tell.accept(result);});
        });
    }
    void finish(){
        end();closed=true;
        disk.execute(()->{
            try{if(!unsaved.isEmpty())persist(getWritableDatabase());}
            catch(RuntimeException unavailable){System.err.println("Ondia: no se pudo guardar la última escucha.");}
            finally{close();}
        });
        disk.shutdown();
    }
}
