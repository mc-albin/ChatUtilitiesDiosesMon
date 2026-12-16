package chatutilities.core.events;

import chatutilities.core.Notices;
import chatutilities.core.friends.FriendsService;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Events proposed by players through the friends server. Anyone with the mod proposes one; it
 * shows to everyone only after an admin approves it. "Me interesa" brings a notice 10 minutes
 * before it starts.
 */
public final class Events {
    /** status: 0 waiting for review, 1 approved, 2 rejected. */
    public record Event(long id, String by, long at, int status, int interested, boolean mine, boolean own,
                        String title, String desc, String link, String img, List<String> links) {
        /** Channels of the event: the list, or the single link of events made by older mods. */
        public List<String> channels() {
            return !links.isEmpty() ? links : link.isEmpty() ? List.of() : List.of(link);
        }

        public boolean live(long now) {
            return now >= at && now < at + 3 * 3_600_000L;
        }
    }

    private static volatile List<Event> list = List.of();
    private static volatile List<Event> own = List.of();
    private static volatile List<Event> pending = List.of();
    private static volatile boolean admin;
    private static volatile long version;
    private static volatile long askedAt;
    private static final Set<Long> reminded = new HashSet<>();
    private static final Set<Long> started = new HashSet<>();

    private Events() {
    }

    public static List<Event> list() {
        return list;
    }

    public static List<Event> own() {
        return own;
    }

    public static List<Event> pending() {
        return pending;
    }

    public static boolean admin() {
        return admin;
    }

    public static long version() {
        return version;
    }

    private static volatile long loadedAt;

    /**
     * Connected to the friends server: the list is asked once, unless it was loaded in the last
     * 30 minutes (a quick reconnect). New events come by themselves afterwards ("event.new").
     */
    public static void onConnect() {
        if (System.currentTimeMillis() - loadedAt > 30 * 60_000L) {
            refresh();
        }
    }

    /** Asks the list again (at most every 5 s). */
    public static void refresh() {
        long now = System.currentTimeMillis();
        if (now - askedAt < 5_000L) {
            return;
        }
        askedAt = now;
        send("events", null);
    }

    public static boolean add(String title, long at, String desc, List<String> links, String img) {
        JsonObject o = new JsonObject();
        o.addProperty("title", title);
        o.addProperty("at", at);
        o.addProperty("desc", desc);
        // "link" for servers that only know one channel, "links" for all of them.
        o.addProperty("link", links.isEmpty() ? "" : links.get(0));
        JsonArray arr = new JsonArray();
        links.forEach(arr::add);
        o.add("links", arr);
        o.addProperty("img", img);
        return send("event.add", o);
    }

    public static boolean review(long id, boolean ok) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("ok", ok);
        return send("event.review", o);
    }

    public static boolean delete(long id) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        return send("event.del", o);
    }

    public static boolean interest(long id, boolean on) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("on", on);
        return send("event.interest", o);
    }

    private static boolean send(String type, JsonObject fields) {
        JsonObject o = fields == null ? new JsonObject() : fields;
        o.addProperty("t", type);
        return FriendsService.raw(o);
    }

    // ---- from the friends server (game thread) ----

    public static void onEvents(JsonObject m) {
        list = parse(m.get("list"));
        own = parse(m.get("mine"));
        pending = parse(m.get("pending"));
        admin = m.has("admin") && m.get("admin").getAsBoolean();
        loadedAt = System.currentTimeMillis();
        version++;
    }

    public static void onNew(String by, String title) {
        Notices.push(Notices.Kind.EVENT, "NUEVO EVENTO", title + " · por " + by);
        askedAt = 0;
        refresh();
    }

    public static void onPending(String by, String title) {
        Notices.push(Notices.Kind.EVENT, "EVENTO POR REVISAR", title + " · por " + by);
        askedAt = 0;
        refresh();
    }

    /** Every second: notices 10 minutes before and when an event you marked starts (only for "Me interesa"). */
    public static void tick(long now) {
        for (Event e : list) {
            if (!e.mine() || e.status() != 1) {
                continue;
            }
            if (e.at() <= now && now - e.at() < 5 * 60_000L && started.add(e.id())) {
                reminded.add(e.id());
                Notices.push(Notices.Kind.EVENT, "EMPIEZA AHORA", e.title() + " · " + e.by());
            } else if (e.at() - now <= 10 * 60_000L && e.at() > now && reminded.add(e.id())) {
                Notices.push(Notices.Kind.EVENT, "EVENTO EN 10 MINUTOS", e.title() + " · " + e.by());
            }
        }
    }

    private static List<Event> parse(JsonElement el) {
        List<Event> out = new ArrayList<>();
        if (el == null || !el.isJsonArray()) {
            return out;
        }
        for (JsonElement x : (JsonArray) el) {
            if (!x.isJsonObject()) {
                continue;
            }
            JsonObject o = x.getAsJsonObject();
            out.add(new Event(num(o, "id"), str(o, "by"), num(o, "at"), (int) num(o, "st"), (int) num(o, "n"),
                    o.has("i") && o.get("i").getAsBoolean(), o.has("own") && o.get("own").getAsBoolean(),
                    str(o, "title"), str(o, "desc"), str(o, "link"), str(o, "img"), strs(o, "links")));
        }
        return List.copyOf(out);
    }

    private static long num(JsonObject o, String k) {
        try {
            return o.has(k) ? o.get(k).getAsLong() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static List<String> strs(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        try {
            if (o.has(k) && o.get(k).isJsonArray()) {
                for (JsonElement x : o.getAsJsonArray(k)) {
                    String v = x.getAsString();
                    if (v.startsWith("https://")) {
                        out.add(v);
                    }
                }
            }
        } catch (Exception ignored) {
            // Bad list: none.
        }
        return List.copyOf(out);
    }

    private static String str(JsonObject o, String k) {
        try {
            return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
        } catch (Exception e) {
            return "";
        }
    }
}
