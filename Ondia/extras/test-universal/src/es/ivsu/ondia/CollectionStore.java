package es.ivsu.ondia;

import org.json.JSONObject;

final class CollectionStore {
    static void put(JSONObject obj, String key, Object value) { obj.put(key, value); }
}
