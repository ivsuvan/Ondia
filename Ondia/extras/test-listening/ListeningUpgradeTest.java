package es.ivsu.ondia;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.json.*;

// Ejecutar mediante history_upgrade.py. El proceso de cada fase se inicia de cero.
public class ListeningUpgradeTest {
    private static JSONObject query(ListeningLog log, int page, boolean clear) throws Exception {
        CompletableFuture<JSONObject> reply = new CompletableFuture<>();
        log.query(new JSONObject().put("request", "test").put("mode", "recent")
            .put("page", page).put("clear", clear), reply::complete);
        JSONObject answer = reply.get(5, TimeUnit.SECONDS);
        assert !answer.has("error") : answer;
        return answer;
    }

    private static void totals(ListeningLog log, int n, long ms) throws Exception {
        JSONObject answer = query(log, 0, false);
        JSONObject totals = answer.getJSONObject("totals");
        assert totals.getInt("n") == n && totals.optLong("ms") == ms : totals;
        if (n == 0) return;
        assert totals.getLong("first") == 1766900000000L;
        assert totals.getInt("songs") == 2 && totals.getInt("genres") == 2;
        assert answer.getJSONArray("id").getJSONObject(0).getInt("n") == n - 26;
        assert answer.getJSONArray("rows").length() == 50 && answer.getBoolean("more");
        assert query(log, 1, false).getJSONArray("rows").length() == n - 50;
    }

    public static void main(String[] args) throws Exception {
        ListeningLog log = new ListeningLog(new Context());
        Path saved = Path.of("snapshot.json");
        try {
            switch (args[0]) {
                case "upgrade" -> totals(log, 53, 9_540_000L);
                case "append" -> {
                    totals(log, 53, 9_540_000L);
                    JSONObject song = new JSONObject().put("id", "a").put("title", "Una tarde")
                        .put("artist", "Mar").put("genre", "Rock");
                    // SQLite bloquea las escrituras hasta que se elimina el disparador.
                    SQLiteDatabase db = log.getWritableDatabase();
                    db.execSQL("CREATE TRIGGER blocked BEFORE INSERT ON plays " +
                               "BEGIN SELECT RAISE(ABORT,'fallo temporal'); END");
                    log.sample(song, 0, null);
                    SystemClock.now += 3000;
                    log.sample(song, 3000, null);
                    log.checkpoint();
                    try {
                        log.snapshot();
                        throw new AssertionError("Copia incompleta tras fallo de escritura");
                    } catch (ExecutionException expected) {
                        assert expected.getCause() instanceof IllegalStateException : expected;
                    }
                    db.execSQL("DROP TRIGGER blocked");
                    totals(log, 54, 9_543_000L);
                    JSONArray older = log.snapshot();
                    assert older.length() == 54;
                    log.merge(older);
                    log.merge(older);
                    totals(log, 54, 9_543_000L);
                    SystemClock.now += 3000;
                    log.sample(song, 6000, null);
                    log.end();
                    totals(log, 54, 9_546_000L);
                    // El último dato de la misma visita nunca retrocede al importar una copia antigua.
                    log.merge(older);
                    log.merge(older);
                    totals(log, 54, 9_546_000L);
                    Files.writeString(saved, log.snapshot().toString());
                }
                case "restore" -> {
                    totals(log, 54, 9_546_000L);
                    query(log, 0, true);
                    totals(log, 0, 0);
                    JSONArray copy = new JSONArray(Files.readString(saved));
                    try {
                        log.merge(new JSONArray().put(copy.getJSONObject(0)).put(new JSONObject()));
                        throw new AssertionError("Se aceptó una copia truncada");
                    } catch (ExecutionException expected) {
                        assert expected.getCause() instanceof JSONException : expected;
                    }
                    assert log.snapshot().length() == 0;
                    log.merge(copy);
                    log.merge(copy);
                    totals(log, 54, 9_546_000L);
                }
                case "clear" -> {
                    totals(log, 54, 9_546_000L);
                    query(log, 0, true);
                    totals(log, 0, 0);
                }
                case "reopen" -> totals(log, 0, 0);
                default -> throw new AssertionError(args[0]);
            }
        } finally {
            log.finish();
        }
    }
}

// Doble mínimo de la plataforma. El acceso al disco lo realizan SQLite y JDBC.
class Context {}
class SystemClock {
    static long now = 100000L;
    static long elapsedRealtime() { return now; }
}
class Looper {
    static Looper getMainLooper() { return new Looper(); }
}
class Handler {
    Handler(Looper loop) {}
    void post(Runnable action) { action.run(); }
}
abstract class SQLiteOpenHelper {
    private final String file;
    private final int version;
    private SQLiteDatabase db;
    SQLiteOpenHelper(Context context, String file, Object factory, int version) {
        this.file = file;
        this.version = version;
    }
    public abstract void onCreate(SQLiteDatabase db);
    public abstract void onUpgrade(SQLiteDatabase db, int before, int after);
    synchronized SQLiteDatabase getReadableDatabase() { return getWritableDatabase(); }
    synchronized SQLiteDatabase getWritableDatabase() {
        if (db != null) return db;
        try {
            db = new SQLiteDatabase(DriverManager.getConnection("jdbc:sqlite:" + file));
            int previous;
            try (Cursor cursor = db.rawQuery("PRAGMA user_version", null)) {
                if (!cursor.moveToNext()) throw new AssertionError();
                previous = (int) cursor.getLong(0);
            }
            if (previous != version) {
                db.beginTransaction();
                try {
                    if (previous == 0) onCreate(db);
                    else if (previous < version) onUpgrade(db, previous, version);
                    else throw new AssertionError("Downgrade");
                    db.execSQL("PRAGMA user_version=" + version);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
            return db;
        } catch (SQLException e) { throw new AssertionError(e); }
    }
    synchronized void close() {
        try { if (db != null) db.connection().close(); }
        catch (SQLException e) { throw new AssertionError(e); }
    }
}

final class SQLiteDatabase {
    private final Connection connection;
    private boolean success;
    SQLiteDatabase(Connection connection) { this.connection = connection; }
    Connection connection() { return connection; }
    void beginTransaction() {
        success = false;
        try { connection.setAutoCommit(false); }
        catch (SQLException e) { throw new AssertionError(e); }
    }
    void setTransactionSuccessful() { success = true; }
    void endTransaction() {
        try {
            if (success) connection.commit(); else connection.rollback();
            connection.setAutoCommit(true);
        } catch (SQLException e) { throw new AssertionError(e); }
    }
    void execSQL(String sql, Object... args) {
        try (PreparedStatement p = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
            p.execute();
        } catch (SQLException e) { throw new IllegalStateException(sql, e); }
    }
    void delete(String table, String where, String[] params) {
        assert where == null && params == null;
        execSQL("DELETE FROM " + table);
    }
    Cursor rawQuery(String sql, String[] params) throws SQLException {
        PreparedStatement p = connection.prepareStatement(sql);
        if (params != null) {
            for (int i = 0; i < params.length; i++) p.setString(i + 1, params[i]);
        }
        return new Cursor(p.executeQuery());
    }
}

record Cursor(ResultSet rs) implements AutoCloseable {
    static final int FIELD_TYPE_INTEGER = 1;
    boolean moveToNext() throws SQLException { return rs.next(); }
    int getColumnCount() throws SQLException { return rs.getMetaData().getColumnCount(); }
    String getColumnName(int col) throws SQLException { return rs.getMetaData().getColumnLabel(col + 1); }
    int getType(int col) throws SQLException { return rs.getObject(col + 1) instanceof Number ? FIELD_TYPE_INTEGER : 0; }
    long getLong(int col) throws SQLException { return rs.getLong(col + 1); }
    String getString(int col) throws SQLException { return rs.getString(col + 1); }
    public void close() throws SQLException { rs.getStatement().close(); }
}
