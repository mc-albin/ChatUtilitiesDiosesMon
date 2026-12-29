package chatutilities.core.friends;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.Notices;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.MessageType;
import chatutilities.core.config.ModConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Groups: small group chats between mod users (you and up to two friends, at most three groups).
 * Everything travels through the friends server; nothing goes to the game chat. The server keeps
 * the last 30 messages of each group for 3 days, so a member who was away still sees them.
 */
public final class Groups {
    public static final int MAX_GROUPS = 3;
    public static final int MAX_MEMBERS = 10;
    private static final int KEEP = 200;

    public record Member(String name, boolean joined) {
    }

    public record Group(long id, String name, String owner, boolean joined, List<Member> members) {
        public boolean mine() {
            return owner.equalsIgnoreCase(ChatUtilitiesCore.self());
        }
    }

    private static volatile List<Group> groups = List.of();
    private static final Map<Long, List<ChatEntry>> MSGS = new HashMap<>();
    private static final Map<Long, Long> LAST_MID = new HashMap<>();
    private static final Map<Long, Integer> UNREAD = new HashMap<>();
    private static volatile long viewing = -1;
    private static volatile long viewAt;
    private static volatile long version;
    /** Changes only when the list of groups or their members change (not on new messages). */
    private static volatile long structure;
    private static boolean loaded;

    private Groups() {
    }

    public static List<Group> list() {
        return groups;
    }

    public static long version() {
        return version;
    }

    public static long structure() {
        return structure;
    }

    public static Group get(long id) {
        for (Group g : groups) {
            if (g.id() == id) {
                return g;
            }
        }
        return null;
    }

    /** Groups you are inside (not invitations). */
    public static int joinedCount() {
        int n = 0;
        for (Group g : groups) {
            if (g.joined()) {
                n++;
            }
        }
        return n;
    }

    public static synchronized List<ChatEntry> messages(long id) {
        load();
        return new ArrayList<>(MSGS.getOrDefault(id, List.of()));
    }

    public static synchronized int unread() {
        int n = 0;
        for (Group g : groups) {
            n += g.joined() ? UNREAD.getOrDefault(g.id(), 0) : 1;
        }
        return n;
    }

    public static synchronized int unread(long id) {
        return UNREAD.getOrDefault(id, 0);
    }

    /** The panel shows this group now (-1 = none): its messages count as read. */
    public static synchronized void viewing(long id) {
        viewing = id;
        viewAt = System.currentTimeMillis();
        if (id >= 0 && UNREAD.remove(id) != null) {
            version++;
        }
    }

    // ---- actions ----

    private static JsonObject msg(String t) {
        JsonObject o = new JsonObject();
        o.addProperty("t", t);
        return o;
    }

    public static boolean create(String name, List<String> invite) {
        JsonObject o = msg("grp.create");
        o.addProperty("name", name);
        JsonArray a = new JsonArray();
        invite.forEach(a::add);
        o.add("invite", a);
        return FriendsService.raw(o);
    }

    public static boolean invite(long id, String name) {
        JsonObject o = msg("grp.invite");
        o.addProperty("id", id);
        o.addProperty("name", name);
        return FriendsService.raw(o);
    }

    public static boolean simple(String t, long id) {
        JsonObject o = msg(t);
        o.addProperty("id", id);
        return FriendsService.raw(o);
    }

    public static boolean kick(long id, String name) {
        JsonObject o = msg("grp.kick");
        o.addProperty("id", id);
        o.addProperty("name", name);
        return FriendsService.raw(o);
    }

    public static boolean rename(long id, String name) {
        JsonObject o = msg("grp.rename");
        o.addProperty("id", id);
        o.addProperty("name", name);
        return FriendsService.raw(o);
    }

    public static boolean send(long id, String text, JsonObject card) {
        return send(id, text, card, null);
    }

    /** Sends a message; {@code quote} is the message it answers (or null). */
    public static boolean send(long id, String text, JsonObject card, ChatEntry quote) {
        JsonObject o = msg("grp.msg");
        o.addProperty("id", id);
        o.addProperty("text", text == null ? "" : text);
        if (card != null) {
            o.add("card", card);
        }
        if (quote != null) {
            JsonObject q = new JsonObject();
            q.addProperty("s", quote.sender());
            String b = quote.body().strip();
            q.addProperty("b", b.length() > 120 ? b.substring(0, 119) + "…" : b);
            String gif = chatutilities.core.pokemon.PokeShares.gifOf(quote);
            if (gif != null) {
                q.addProperty("g", gif);
            }
            o.add("q", q);
        }
        return FriendsService.raw(o);
    }

    // ---- from the server ----

    static void onConnect() {
        FriendsService.raw(msg("grp.list"));
    }

    private static volatile long madeId = -1;
    private static volatile long madeAt;

    /** The server created the group you asked for. */
    static void onMade(long id) {
        madeId = id;
        madeAt = System.currentTimeMillis();
    }

    /** Id of the last group the server confirmed after this time, or -1. */
    public static long madeSince(long since) {
        return madeAt >= since ? madeId : -1;
    }

    static void onList(JsonArray arr) {
        List<Group> out = new ArrayList<>();
        for (JsonElement el : arr) {
            JsonObject g = el.getAsJsonObject();
            List<Member> members = new ArrayList<>();
            for (JsonElement m : g.getAsJsonArray("members")) {
                JsonObject mo = m.getAsJsonObject();
                members.add(new Member(mo.get("name").getAsString(), mo.get("status").getAsInt() == 1));
            }
            out.add(new Group(g.get("id").getAsLong(), g.get("name").getAsString(), g.get("owner").getAsString(),
                    g.get("status").getAsInt() == 1, List.copyOf(members)));
        }
        List<Group> before = groups;
        groups = List.copyOf(out);
        synchronized (Groups.class) {
            load();
            // Groups you left or that were deleted: their messages go too.
            java.util.Set<Long> ids = new java.util.HashSet<>();
            out.forEach(g -> ids.add(g.id()));
            MSGS.keySet().removeIf(k -> !ids.contains(k));
            LAST_MID.keySet().removeIf(k -> !ids.contains(k));
            UNREAD.keySet().removeIf(k -> !ids.contains(k));
            version++;
            structure++;
        }
        save();
        for (Group g : out) {
            boolean had = before.stream().anyMatch(b -> b.id() == g.id() && b.joined());
            if (g.joined() && !had) {
                // Newly visible group (connect, or just joined): fetch what was said meanwhile.
                JsonObject o = msg("grp.hist");
                o.addProperty("id", g.id());
                o.addProperty("after", lastMid(g.id()));
                FriendsService.raw(o);
            }
        }
    }

    private static synchronized long lastMid(long id) {
        load();
        return LAST_MID.getOrDefault(id, 0L);
    }

    static void onInvite(String from, String name) {
        Notices.push(Notices.Kind.GROUP, "INVITACIÓN A UN GRUPO", from + " te invita a «" + name + "»");
    }

    static void onMessage(long id, long mid, String from, long at, JsonObject d) {
        if (add(id, mid, from, at, d) && !from.equalsIgnoreCase(ChatUtilitiesCore.self())) {
            boolean seen;
            synchronized (Groups.class) {
                seen = viewing == id && System.currentTimeMillis() - viewAt < 1000L;
                if (!seen) {
                    UNREAD.merge(id, 1, Integer::sum);
                }
            }
            if (!seen) {
                Group g = get(id);
                String text = d.has("x") ? d.get("x").getAsString() : "";
                Notices.push(Notices.Kind.GROUP, g == null ? "Grupo" : "Grupo " + g.name(),
                        from + ": " + (text.isEmpty() ? "compartió algo" : text));
            }
        }
        save();
    }

    static void onHistory(long id, JsonArray items) {
        int fresh = 0;
        for (JsonElement el : items) {
            JsonObject o = el.getAsJsonObject();
            if (add(id, o.get("mid").getAsLong(), o.get("from").getAsString(), o.get("at").getAsLong(),
                    o.getAsJsonObject("d")) && !o.get("from").getAsString().equalsIgnoreCase(ChatUtilitiesCore.self())) {
                fresh++;
            }
        }
        if (fresh > 0) {
            synchronized (Groups.class) {
                if (viewing != id || System.currentTimeMillis() - viewAt >= 1000L) {
                    UNREAD.merge(id, fresh, Integer::sum);
                }
            }
        }
        save();
    }

    /** Adds one message (skipping ones already stored); true when it was new. */
    private static synchronized boolean add(long id, long mid, String from, long at, JsonObject d) {
        load();
        if (mid <= LAST_MID.getOrDefault(id, 0L) || d == null) {
            return false;
        }
        if (chatutilities.core.chat.Blocks.ignored(from)) {
            LAST_MID.put(id, mid);
            return false;
        }
        String text = d.has("x") ? d.get("x").getAsString() : "";
        JsonObject card = d.has("c") && d.get("c").isJsonObject() ? d.getAsJsonObject("c") : null;
        String cardLine = card == null ? null : chatutilities.core.pokemon.PokeShares.describe(card);
        if (card != null && cardLine == null) {
            card = null;
        }
        String body = card != null && text.isEmpty() ? cardLine : text;
        boolean me = from.equalsIgnoreCase(ChatUtilitiesCore.self());
        ChatEntry e = new ChatEntry(at, MessageType.PLAYER, from, "grp:" + id, body, "", "", me, Text.literal(body));
        if (card != null) {
            chatutilities.core.pokemon.PokeShares.attach(e, card);
        }
        if (d.has("q") && d.get("q").isJsonObject()) {
            JsonObject q = d.getAsJsonObject("q");
            if (q.has("s") && q.has("b")) {
                String gif = q.has("g") && q.get("g").isJsonPrimitive() ? q.get("g").getAsString() : null;
                chatutilities.core.chat.Replies.attach(e, q.get("s").getAsString(), q.get("b").getAsString(),
                        chatutilities.core.gif.GifLinks.isCanonical(gif) ? gif : null);
            }
        }
        List<ChatEntry> list = MSGS.computeIfAbsent(id, k -> new ArrayList<>());
        list.add(e);
        while (list.size() > KEEP) {
            list.remove(0);
        }
        LAST_MID.put(id, mid);
        version++;
        return true;
    }

    /** Deletes one message from this computer; the other members keep theirs. */
    public static boolean remove(ChatEntry e) {
        boolean gone = false;
        synchronized (Groups.class) {
            for (List<ChatEntry> list : MSGS.values()) {
                gone |= list.removeIf(x -> x == e);
            }
            if (gone) {
                version++;
            }
        }
        if (gone) {
            save();
        }
        return gone;
    }

    static void disconnect() {
        groups = List.of();
        version++;
        structure++;
    }

    // ---- storage (history/grupos.json) ----

    private static Path file() {
        return ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("history").resolve("grupos.json");
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            Path f = file();
            if (!Files.isRegularFile(f)) {
                return;
            }
            JsonObject root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var en : root.entrySet()) {
                long id = Long.parseLong(en.getKey());
                JsonObject g = en.getValue().getAsJsonObject();
                LAST_MID.put(id, g.get("last").getAsLong());
                List<ChatEntry> list = new ArrayList<>();
                for (JsonElement el : g.getAsJsonArray("m")) {
                    JsonObject o = el.getAsJsonObject();
                    String from = o.get("f").getAsString();
                    String body = o.get("b").getAsString();
                    list.add(new ChatEntry(o.get("a").getAsLong(), MessageType.PLAYER, from, "grp:" + id, body, "", "",
                            from.equalsIgnoreCase(ChatUtilitiesCore.self()), Text.literal(body)));
                }
                MSGS.put(id, list);
            }
        } catch (IOException | RuntimeException ignored) {
            // starts empty
        }
    }

    private static void save() {
        chatutilities.core.Disk.write(file(), export().toString());
    }

    /** Group messages kept on this computer, as they are stored. */
    public static JsonObject export() {
        JsonObject root = new JsonObject();
        synchronized (Groups.class) {
            for (var en : MSGS.entrySet()) {
                JsonObject g = new JsonObject();
                g.addProperty("last", LAST_MID.getOrDefault(en.getKey(), 0L));
                JsonArray a = new JsonArray();
                for (ChatEntry e : en.getValue()) {
                    JsonObject o = new JsonObject();
                    o.addProperty("a", e.time());
                    o.addProperty("f", e.sender());
                    o.addProperty("b", e.body());
                    a.add(o);
                }
                g.add("m", a);
                root.add(Long.toString(en.getKey()), g);
            }
        }
        return root;
    }

    private static JsonObject section(JsonObject chats) {
        return chats.has("groups") && chats.get("groups").isJsonObject() ? chats.getAsJsonObject("groups") : new JsonObject();
    }

    /** Group messages in a copy; throws when they are not in the expected form. */
    public static int count(JsonObject chats) {
        int n = 0;
        for (var en : section(chats).entrySet()) {
            Long.parseLong(en.getKey());
            n += en.getValue().getAsJsonObject().getAsJsonArray("m").size();
        }
        return n;
    }

    /** Adds the group messages of a copy that are not here yet; only for groups you are still in. */
    public static int importFrom(JsonObject chats) {
        int added = 0;
        synchronized (Groups.class) {
            load();
            for (var en : section(chats).entrySet()) {
                long id = Long.parseLong(en.getKey());
                if (get(id) == null) {
                    continue;
                }
                List<ChatEntry> list = MSGS.computeIfAbsent(id, k -> new ArrayList<>());
                java.util.Set<List<Object>> have = new java.util.HashSet<>();
                list.forEach(e -> have.add(List.of(e.time(), e.sender(), e.body())));
                for (JsonElement el : en.getValue().getAsJsonObject().getAsJsonArray("m")) {
                    try {
                        JsonObject o = el.getAsJsonObject();
                        long at = o.get("a").getAsLong();
                        String from = o.get("f").getAsString();
                        String body = o.get("b").getAsString();
                        if (from.matches("[A-Za-z0-9_]{1,16}") && body.length() <= 600 && have.add(List.of(at, from, body))) {
                            list.add(new ChatEntry(at, MessageType.PLAYER, from, "grp:" + id, body, "", "",
                                    from.equalsIgnoreCase(ChatUtilitiesCore.self()), Text.literal(body)));
                            added++;
                        }
                    } catch (RuntimeException ignored) {
                        // a broken line: the others are still good
                    }
                }
                list.sort(java.util.Comparator.comparingLong(ChatEntry::time));
                while (list.size() > KEEP) {
                    list.remove(0);
                }
            }
            version++;
        }
        save();
        return added;
    }
}
