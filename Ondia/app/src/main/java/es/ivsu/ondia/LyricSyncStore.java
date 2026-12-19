package es.ivsu.ondia;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Map;
import static es.ivsu.ondia.CollectionStore.put;

/**
 * Cola y letras descargadas en almacenamiento privado, separadas de las que
 * el usuario ha editado o elegido. Un trabajo sobrevive a una muerte de proceso:
 * la fecha de reintento solo cambia al confirmar su resultado.
 */
final class LyricSyncStore extends SQLiteOpenHelper {
    static final int REMOVED=-2, MISSING=-1, WAITING=0, PLAIN=1, TIMED=2;
    static final long NEVER=Long.MAX_VALUE, MINUTE=60_000L, DAY=1440*MINUTE;
    private static final String[] FIELDS={"id","src","title","artist","album","duration",
        "uri","device","folderLyrics","lyrics"};
    private static final String[] SUBSONIC_FIELDS={"id","src","title","artist","album","duration","subId","scope"};
    private static final String SELECT="SELECT meta,quality,due,failures,body,provider FROM songs WHERE ";

    LyricSyncStore(Context c) {
        super(c,"lyrics-sync.db",null,1);
        setWriteAheadLoggingEnabled(true);
    }
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE songs (id TEXT PRIMARY KEY NOT NULL, meta TEXT NOT NULL,"+
            "quality INTEGER NOT NULL DEFAULT 0, due INTEGER NOT NULL DEFAULT 0,"+
            "failures INTEGER NOT NULL DEFAULT 0, body TEXT NOT NULL DEFAULT '', provider TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE INDEX deadlines ON songs(due)");
        db.execSQL("CREATE INDEX counts ON songs(quality)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int before,int after){
        throw new IllegalStateException("Versión de letras no compatible.");
    }
    // El servidor y su token siempre proceden del emparejamiento actual.
    // No se graban en la cola ni se envían a las fuentes externas de letras.
    static String meta(JSONObject track){
        JSONObject fields=new JSONObject();
        String[] names="subsonic".equals(track.optString("src"))?SUBSONIC_FIELDS:FIELDS;
        for(String name:names)if(!track.isNull(name))put(fields,name,track.opt(name));
        return fields.toString();
    }
    static boolean eligible(JSONObject track){
        String source=track.optString("src");
        if(track.optString("id").isEmpty())return false;
        if("subsonic".equals(source))
            return !track.isNull("subId") && !track.optString("subId").isEmpty()
                && !track.isNull("scope") && !track.optString("scope").isEmpty();
        return "local".equals(source)||"remote".equals(source);
    }
    void reconcile(Map<String,JSONObject> library){
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransactionNonExclusive();
        try{
            Map<String,String> prior=new HashMap<>();
            try(Cursor c=db.rawQuery("SELECT id,meta FROM songs",null)){
                while(c.moveToNext())prior.put(c.getString(0),c.getString(1));
            }
            for(JSONObject song:library.values()){
                if(!eligible(song))continue;
                String id=song.optString("id"),m=meta(song);
                if(!m.equals(prior.remove(id)))
                    db.execSQL("INSERT OR REPLACE INTO songs (id,meta) VALUES (?,?)",new Object[]{id,m});
            }
            for(String removed:prior.keySet())
                db.execSQL("DELETE FROM songs WHERE id=?",new Object[]{removed});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }

    static final class Entry {
        final JSONObject track;
        final String meta,body,provider,id;
        final int quality,failures;
        final long due;
        Entry(Cursor c){
            meta=c.getString(0);track=CollectionStore.parse(meta);id=track.optString("id");
            quality=c.getInt(1);due=c.getLong(2);failures=c.getInt(3);
            body=c.getString(4);provider=c.getString(5);
        }
        JSONObject cached(){
            if(body.isEmpty())return null;
            JSONObject hit=Lyrics.answer(track,body,provider,false,"");
            put(hit,"online",true);
            return hit;
        }
    }

    private Entry one(String condition,String... args){
        try(Cursor c=getReadableDatabase().rawQuery(SELECT+condition,args)){
            return c.moveToFirst()?new Entry(c):null;
        }
    }

    Entry read(JSONObject track){
        if(!eligible(track))return null;
        return one("id=? AND meta=?",track.optString("id"),meta(track));
    }
    Entry next(String[] priority,long now){
        String when=String.valueOf(now);
        for(String id:priority){
            if(id==null)continue;
            Entry e=one("id=? AND due<=?",id,when);
            if(e!=null)return e;
        }
        return one("due<=? ORDER BY due LIMIT 1",when);
    }

    long deadline(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT MIN(due) FROM songs",null)){
            return c.moveToFirst()&&!c.isNull(0)?c.getLong(0):NEVER;
        }
    }
    void report(JSONObject state){
        int total=0,ready=0,timed=0,missing=0;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT quality,COUNT(*) FROM songs GROUP BY quality",null)){
            while(c.moveToNext()){
                int q=c.getInt(0),n=c.getInt(1);
                total+=n;
                if(q>=PLAIN)ready+=n;
                if(q==TIMED)timed+=n;
                if(q<0)missing+=n;
            }
        }
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM songs WHERE due>0 AND due<?",new String[]{Long.toString(NEVER)})){
            put(state,"retryable",c.moveToFirst()?c.getInt(0):0);
        }
        put(state,"total",total);put(state,"ready",ready);put(state,"timed",timed);
        put(state,"missing",missing);put(state,"waiting",total-ready-missing);
    }

    void retry(){
        // Las letras importadas o retiradas por el usuario tienen due=NEVER.
        getWritableDatabase().execSQL("UPDATE songs SET due=0,failures=0 WHERE due<? AND due>0",new Object[]{NEVER});
    }
    void explicit(JSONObject track,JSONObject data){
        int q=quality(data.optString("text"),REMOVED);
        getWritableDatabase().execSQL("UPDATE songs SET quality=?,due=?,failures=0,body='',provider='' WHERE id=? AND meta=?",
            new Object[]{q,NEVER,track.optString("id"),meta(track)});
    }
    static int quality(String text,int empty){
        return text.isEmpty()?empty:Lyrics.timed(text)?TIMED:PLAIN;
    }
    static String label(int q){
        return q==REMOVED?"removed":q==MISSING?"missing":q>WAITING?"ready":"pending";
    }
    static long delay(int q,int failures,boolean fixed){
        if(fixed || q==TIMED || q==REMOVED)return NEVER;
        if(failures>0)return (15L<<Math.min(5,failures-1))*MINUTE;
        return q==PLAIN?7*DAY:3*DAY;
    }

    void record(Entry e,int q,boolean fixed,boolean failed,String body,String provider,long now){
        int retries=failed?Math.min(8,e.failures+1):0;
        long delay=delay(q,retries,fixed);
        long due=delay==NEVER?NEVER:now+delay;
        getWritableDatabase().execSQL("UPDATE songs SET quality=?,due=?,failures=?,body=?,provider=? WHERE id=? AND meta=? AND due<>?",
            new Object[]{q,due,retries,body,provider,e.id,e.meta,NEVER});
    }
}

