package chatutilities.core.trade;

import chatutilities.core.friends.FriendsService;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Trade board ("Comercio"), kept by the friends server: ads of Pokémon, items, services and
 * "Busco", plus notes ("recados") left for a player. Nothing goes through the game chat.
 */
public final class Trade {
    public static final String[] KINDS = {"poke", "item", "service", "want"};
    public static final String[] KIND_NAMES = {"Pokémon", "Ítems", "Servicios", "Busco"};
    public static final String[] CURS = {"pd", "bp", "sp", "swap"};
    public static final String[] CUR_NAMES = {"Pokédólares", "Battle P.", "Safari P.", "Cambio por"};
    /** Specialties a player can show in the profile (and on the ads). */
    public static final String[] TAGS = {"Criador", "Competitivo", "Shinys", "EVs", "Constructor", "Comerciante",
            "Raids", "Coleccionista"};
    public static final String[] TAG_SHORT = {"Criador", "Compet.", "Shinys", "EVs", "Constr.", "Comerc.", "Raids",
            "Colecc."};
    private static final long REFRESH_MS = 60_000L;

    /** One ad of the board. */
    public record Listing(long id, String by, boolean online, boolean mine, long expires, String kind, String title,
                          String desc, String cur, long price, String swap, boolean shiny, int perfect, int level,
                          String species, List<String> aspects, String item, List<String> tags, int[] ivs) {
        static Listing of(JsonObject o) {
            List<String> as = new ArrayList<>();
            if (o.has("as") && o.get("as").isJsonArray()) {
                o.getAsJsonArray("as").forEach(e -> as.add(e.getAsString()));
            }
            List<String> tags = new ArrayList<>();
            if (o.has("tags") && o.get("tags").isJsonArray()) {
                o.getAsJsonArray("tags").forEach(e -> tags.add(e.getAsString()));
            }
            int[] ivs = null;
            if (o.has("iv") && o.get("iv").isJsonArray() && o.getAsJsonArray("iv").size() == 6) {
                ivs = new int[6];
                for (int i = 0; i < 6; i++) {
                    ivs[i] = o.getAsJsonArray("iv").get(i).getAsInt();
                }
            }
            return new Listing(num(o, "id"), str(o, "by"), bool(o, "on"), bool(o, "mine"), num(o, "exp"), str(o, "k"),
                    str(o, "t"), str(o, "d"), str(o, "cur"), num(o, "p"), str(o, "sw"), bool(o, "sh"), (int) num(o, "pf"),
                    (int) num(o, "lv"), str(o, "sp"), as, str(o, "it"), tags, ivs);
        }
    }

    /** A note left for you. */
    public record Note(long id, long at, String from, String text, long listing, String listingTitle, String cur,
                       long price) {
        static Note of(JsonObject o) {
            return new Note(num(o, "id"), num(o, "at"), str(o, "from"), str(o, "text"), num(o, "l"), str(o, "lt"),
                    str(o, "cur"), num(o, "p"));
        }
    }

    private static List<Listing> board = List.of();
    private static boolean boardKnown;
    private static long boardAt;
    private static List<Note> notes = List.of();
    private static boolean notesKnown;
    private static long notesAt;
    private static final Map<Long, JsonObject> CARDS = new HashMap<>();
    private static final Map<Long, List<Consumer<JsonObject>>> WAITING = new HashMap<>();
    private static long version;

    /** On-screen notice: a new note, or an ad that matches your "Busco". */
    public record Notice(String title, String line, long at) {
    }

    private static volatile Notice notice;
    /** Note notice: stays on screen until Comercio > Recados is opened. */
    private static volatile Notice noteNotice;

    public static Notice notice() {
        return notice;
    }

    public static Notice noteNotice() {
        return noteNotice;
    }

    /** Recados was opened: the note notice goes away. */
    public static void notesOpened() {
        noteNotice = null;
    }

    // ---- conversations (notes grouped by player) ----

    /** A note you sent; kept on this PC only (the server keeps the ones you receive). */
    public record Sent(String to, String text, long at, String about, String cur, long price) {
    }

    /** One line of a conversation: received ({@code note} set) or sent ({@code sent} set). */
    public record Line(Note note, Sent sent) {
        public long at() {
            return note != null ? note.at() : sent.at();
        }
    }

    public record Conversation(String name, long last, int unread) {
    }

    private static final List<Sent> SENT = new ArrayList<>();
    /** Highest note id already read, per sender (lower case). */
    private static final Map<String, Long> SEEN = new HashMap<>();
    private static boolean localLoaded;

    private static java.nio.file.Path localFile() {
        return chatutilities.core.config.ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("history")
                .resolve("recados.json");
    }

    private static synchronized void loadLocal() {
        if (localLoaded) {
            return;
        }
        localLoaded = true;
        try {
            java.nio.file.Path f = localFile();
            if (!java.nio.file.Files.isRegularFile(f)) {
                return;
            }
            JsonObject o = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f)).getAsJsonObject();
            if (o.has("seen")) {
                o.getAsJsonObject("seen").entrySet().forEach(e -> SEEN.put(e.getKey(), e.getValue().getAsLong()));
            }
            if (o.has("sent")) {
                long cut = System.currentTimeMillis() - 7L * 24 * 3_600_000L;
                for (JsonElement e : o.getAsJsonArray("sent")) {
                    JsonObject s = e.getAsJsonObject();
                    Sent sent = new Sent(str(s, "to"), str(s, "text"), num(s, "at"), str(s, "about"), str(s, "cur"), num(s, "p"));
                    if (sent.at() >= cut) {
                        SENT.add(sent);
                    }
                }
            }
        } catch (java.io.IOException | RuntimeException ignored) {
            // starts empty
        }
    }

    private static void saveLocal() {
        JsonObject o = new JsonObject();
        synchronized (Trade.class) {
            JsonObject seen = new JsonObject();
            SEEN.forEach(seen::addProperty);
            o.add("seen", seen);
            JsonArray sent = new JsonArray();
            for (Sent s : SENT) {
                JsonObject e = new JsonObject();
                e.addProperty("to", s.to());
                e.addProperty("text", s.text());
                e.addProperty("at", s.at());
                e.addProperty("about", s.about());
                e.addProperty("cur", s.cur());
                e.addProperty("p", s.price());
                sent.add(e);
            }
            o.add("sent", sent);
        }
        try {
            java.nio.file.Path f = localFile();
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.writeString(f, o.toString());
        } catch (java.io.IOException ignored) {
            // kept in memory
        }
    }

    private static String lc(String s) {
        return s.toLowerCase(java.util.Locale.ROOT);
    }

    /** Notes not read yet (all senders). */
    public static synchronized int unread() {
        loadLocal();
        int n = 0;
        for (Note note : notes) {
            if (note.id() > SEEN.getOrDefault(lc(note.from()), 0L)) {
                n++;
            }
        }
        return n;
    }

    /** People you have notes with, newest first. */
    public static synchronized List<Conversation> conversations() {
        loadLocal();
        Map<String, String> names = new java.util.LinkedHashMap<>();
        Map<String, Long> last = new HashMap<>();
        Map<String, Integer> unread = new HashMap<>();
        for (Note n : notes) {
            String k = lc(n.from());
            names.putIfAbsent(k, n.from());
            last.merge(k, n.at(), Math::max);
            if (n.id() > SEEN.getOrDefault(k, 0L)) {
                unread.merge(k, 1, Integer::sum);
            }
        }
        for (Sent s : SENT) {
            String k = lc(s.to());
            names.putIfAbsent(k, s.to());
            last.merge(k, s.at(), Math::max);
        }
        List<Conversation> out = new ArrayList<>();
        names.forEach((k, name) -> out.add(new Conversation(name, last.get(k), unread.getOrDefault(k, 0))));
        out.sort((a, b) -> Long.compare(b.last(), a.last()));
        return out;
    }

    /** Everything with one player, oldest first. */
    public static synchronized List<Line> thread(String name) {
        loadLocal();
        List<Line> out = new ArrayList<>();
        for (Note n : notes) {
            if (n.from().equalsIgnoreCase(name)) {
                out.add(new Line(n, null));
            }
        }
        for (Sent s : SENT) {
            if (s.to().equalsIgnoreCase(name)) {
                out.add(new Line(null, s));
            }
        }
        out.sort(java.util.Comparator.comparingLong(Line::at));
        return out;
    }

    /** That conversation was read. */
    public static void markSeen(String name) {
        boolean changed = false;
        synchronized (Trade.class) {
            loadLocal();
            long max = 0;
            for (Note n : notes) {
                if (n.from().equalsIgnoreCase(name)) {
                    max = Math.max(max, n.id());
                }
            }
            if (max > SEEN.getOrDefault(lc(name), 0L)) {
                SEEN.put(lc(name), max);
                version++;
                changed = true;
            }
        }
        if (changed) {
            saveLocal();
        }
    }

    /** Deletes the whole conversation: the notes on the server and your sent copies. */
    public static boolean deleteConversation(String name) {
        List<Long> ids = new ArrayList<>();
        synchronized (Trade.class) {
            for (Note n : notes) {
                if (n.from().equalsIgnoreCase(name)) {
                    ids.add(n.id());
                }
            }
        }
        for (long id : ids) {
            if (!deleteNote(id)) {
                return false;
            }
        }
        synchronized (Trade.class) {
            SENT.removeIf(s -> s.to().equalsIgnoreCase(name));
            version++;
        }
        saveLocal();
        return true;
    }

    public static void notify(String title, String line) {
        notice = new Notice(title, line, System.currentTimeMillis());
    }

    private Trade() {
    }

    public static synchronized long version() {
        return version;
    }

    public static synchronized List<Listing> board() {
        long now = System.currentTimeMillis();
        if (board.stream().anyMatch(l -> l.expires() > 0 && l.expires() < now)) {
            board = board.stream().filter(l -> l.expires() <= 0 || l.expires() >= now).toList();
        }
        return board;
    }

    /** Its owner removed an ad: it leaves the board at once. */
    public static void onGone(long id) {
        synchronized (Trade.class) {
            if (board.stream().anyMatch(l -> l.id() == id)) {
                board = board.stream().filter(l -> l.id() != id).toList();
                CARDS.remove(id);
                version++;
            }
        }
    }

    public static synchronized boolean boardKnown() {
        return boardKnown;
    }

    public static synchronized List<Note> notes() {
        return notes;
    }

    public static synchronized int noteCount() {
        return notes.size();
    }

    // ---- asking ----

    /** Asks for the board when the last copy is older than a minute (or always with force). */
    public static void refresh(boolean force) {
        long now = System.currentTimeMillis();
        synchronized (Trade.class) {
            if (!force && now - boardAt < REFRESH_MS) {
                return;
            }
            boardAt = now;
        }
        FriendsService.tradeAsk("board", null);
    }

    public static void refreshNotes(boolean force) {
        long now = System.currentTimeMillis();
        synchronized (Trade.class) {
            if (!force && now - notesAt < REFRESH_MS) {
                return;
            }
            notesAt = now;
        }
        FriendsService.tradeAsk("notes", null);
    }

    /** The card of an ad (Pokémon or item), from the cache or the server. */
    public static void card(long id, Consumer<JsonObject> then) {
        JsonObject c;
        synchronized (Trade.class) {
            c = CARDS.get(id);
            if (c == null) {
                boolean first = !WAITING.containsKey(id);
                WAITING.computeIfAbsent(id, k -> new ArrayList<>()).add(then);
                if (!first) {
                    return;
                }
            }
        }
        if (c != null) {
            then.accept(c);
            return;
        }
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        if (!FriendsService.tradeAsk("listing", o)) {
            synchronized (Trade.class) {
                WAITING.remove(id);
            }
        }
    }

    public static boolean publish(JsonObject data) {
        JsonObject o = new JsonObject();
        o.add("data", data);
        return FriendsService.tradeAsk("listing.add", o);
    }

    public static boolean remove(long id) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        return FriendsService.tradeAsk("listing.del", o);
    }

    public static boolean renew(long id) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        return FriendsService.tradeAsk("listing.renew", o);
    }

    /** Leaves a note: for an ad ({@code listing} > 0) or for a player by name. */
    public static boolean note(long listing, String to, String text, String cur, long price) {
        return send(listing, to, "", text, cur, price);
    }

    /** Longest topic (ad title) a note carries, as the friends server keeps it. */
    public static final int TOPIC_MAX = 40;

    public static String topic(String about) {
        String a = about == null ? "" : about.strip();
        return a.length() > TOPIC_MAX ? a.substring(0, TOPIC_MAX) : a;
    }

    private static boolean send(long listing, String to, String about, String text, String cur, long price) {
        JsonObject o = new JsonObject();
        if (listing > 0) {
            o.addProperty("l", listing);
        } else {
            o.addProperty("to", to);
            if (!about.isEmpty()) {
                o.addProperty("lt", about); // keeps the reply in that ad's conversation
            }
        }
        o.addProperty("text", text);
        if (cur != null && price > 0) {
            o.addProperty("cur", cur);
            o.addProperty("p", price);
        }
        if (!FriendsService.tradeAsk("note.add", o)) {
            return false;
        }
        return true;
    }

    /** Same, keeping your copy for the conversation ({@code to} is the player the note goes to). */
    public static boolean note(long listing, String to, String about, String text, String cur, long price) {
        about = topic(about);
        if (!send(listing, to, about, text, cur, price)) {
            return false;
        }
        synchronized (Trade.class) {
            loadLocal();
            SENT.add(new Sent(to, text, System.currentTimeMillis(), about,
                    cur == null ? "" : cur, cur == null ? 0 : price));
            while (SENT.size() > 300) {
                SENT.remove(0);
            }
            version++;
        }
        saveLocal();
        return true;
    }

    public static boolean deleteNote(long id) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        if (!FriendsService.tradeAsk("note.del", o)) {
            return false;
        }
        synchronized (Trade.class) {
            List<Note> next = new ArrayList<>(notes);
            next.removeIf(n -> n.id() == id);
            notes = next;
            version++;
        }
        return true;
    }

    // ---- answers ----

    public static void onBoard(JsonArray items) {
        List<Listing> list = new ArrayList<>();
        for (JsonElement e : items) {
            if (e.isJsonObject()) {
                try {
                    list.add(Listing.of(e.getAsJsonObject()));
                } catch (RuntimeException ignored) {
                    // skip a broken ad
                }
            }
        }
        synchronized (Trade.class) {
            board = list;
            boardKnown = true;
            version++;
        }
    }

    public static void onListing(long id, JsonElement card) {
        List<Consumer<JsonObject>> list;
        JsonObject c = card != null && card.isJsonObject() ? card.getAsJsonObject() : null;
        synchronized (Trade.class) {
            if (c != null) {
                CARDS.put(id, c);
            }
            list = WAITING.remove(id);
        }
        if (list != null && c != null) {
            list.forEach(f -> f.accept(c));
        }
    }

    /** An ad was published, renewed or removed: the board is asked again. */
    public static void onChanged() {
        synchronized (Trade.class) {
            boardAt = 0;
        }
        refresh(true);
    }

    public static void onNotes(JsonArray items) {
        List<Note> list = new ArrayList<>();
        for (JsonElement e : items) {
            if (e.isJsonObject()) {
                list.add(Note.of(e.getAsJsonObject()));
            }
        }
        synchronized (Trade.class) {
            boolean first = !notesKnown;
            notes = list;
            notesKnown = true;
            version++;
            if (first && noteNotice == null) {
                // Notes left while you were away: the notice waits for you to open Recados.
                int n = 0;
                loadLocal();
                for (Note note : list) {
                    if (note.id() > SEEN.getOrDefault(lc(note.from()), 0L)) {
                        n++;
                    }
                }
                if (n > 0) {
                    noteNotice = new Notice("RECADOS", "Tienes " + n + (n == 1 ? " recado nuevo" : " recados nuevos")
                            + " en Comercio", System.currentTimeMillis());
                }
            }
        }
    }

    /** A new note arrived while connected: it is fetched and its notice stays until Recados opens. */
    public static void onNoteNew(String from) {
        noteNotice = new Notice("RECADO", from + " te dejó un recado en Comercio", System.currentTimeMillis());
        onNoteNew();
    }

    public static void onNoteNew() {
        synchronized (Trade.class) {
            notesAt = 0;
        }
        refreshNotes(true);
    }

    // ---- helpers ----

    public static String curName(String cur) {
        for (int i = 0; i < CURS.length; i++) {
            if (CURS[i].equals(cur)) {
                return CUR_NAMES[i];
            }
        }
        return "";
    }

    /** "12.000 Pokédólares", "Cambio por …" or "A convenir". */
    public static String priceText(String cur, long price, String swap) {
        if ("swap".equals(cur)) {
            return swap.isBlank() ? "Cambio" : "Cambio por " + swap;
        }
        if (price <= 0 || curName(cur).isEmpty()) {
            return "A convenir";
        }
        return chatutilities.core.pay.PayCommand.format(Long.toString(price)) + " " + curName(cur);
    }

    /** "2 d 4 h", "5 h", "20 min". */
    public static String left(long until) {
        long min = Math.max(0, (until - System.currentTimeMillis()) / 60_000L);
        if (min >= 24 * 60) {
            return min / (24 * 60) + " d " + min / 60 % 24 + " h";
        }
        return min >= 60 ? min / 60 + " h" : min + " min";
    }

    private static String str(JsonObject o, String k) {
        try {
            return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static long num(JsonObject o, String k) {
        try {
            return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsLong() : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static boolean bool(JsonObject o, String k) {
        try {
            return o.has(k) && o.get(k).getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
