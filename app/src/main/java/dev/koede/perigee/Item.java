package dev.koede.perigee;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One thing on the home screen. */
final class Item {
    static final int APP = 0, FOLDER = 1, WIDGET = 2, TILE = 3, SHORTCUT = 4;
    static final int DOCK = -1;

    int type, page, x, y, w = 1, h = 1;
    /** Apps: component#user. Shortcuts: package/id#user. Tiles: which tile. */
    String key = "";
    String title = "";
    int widgetId;
    final List<Item> children = new ArrayList<>();

    static Item of(int type, String key) {
        Item i = new Item();
        i.type = type;
        i.key = key;
        return i;
    }

    static Item app(String key) { return of(APP, key); }

    boolean icon() { return type == APP || type == SHORTCUT; }

    Item at(int page, int x, int y) {
        this.page = page;
        this.x = x;
        this.y = y;
        return this;
    }

    JSONObject json() throws JSONException {
        JSONObject o = new JSONObject().put("t", type).put("p", page).put("x", x).put("y", y).put("w", w).put("h", h).put("k", key).put("n", title);
        if (type == WIDGET) o.put("id", widgetId);
        if (type == FOLDER) {
            JSONArray a = new JSONArray();
            for (Item c : children) a.put(c.json());
            o.put("c", a);
        }
        return o;
    }

    static Item from(JSONObject o) throws JSONException {
        Item i = of(o.getInt("t"), o.optString("k"));
        i.at(o.getInt("p"), o.getInt("x"), o.getInt("y"));
        i.w = o.optInt("w", 1);
        i.h = o.optInt("h", 1);
        i.title = o.optString("n");
        i.widgetId = o.optInt("id");
        JSONArray a = o.optJSONArray("c");
        if (a != null) for (int n = 0; n < a.length(); n++) i.children.add(from(a.getJSONObject(n)));
        return i;
    }
}
