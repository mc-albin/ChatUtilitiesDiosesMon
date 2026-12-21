package chatutilities.core.legend;

import chatutilities.core.config.ModConfig;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Legendary spawns and how each one ended. Server lines verified in the player's logs:
 * <ul>
 *   <li>{@code POKÉMON LEGENDARIO ► Apareció un nuevo Pokémon Legendario X en el bioma Y.}</li>
 *   <li>{@code ¡Captúralo antes de que pasen 10 minutos!}</li>
 *   <li>{@code POKÉMON LEGENDARIO ► El jugador P ha capturado el Pokemon Legendario X.}</li>
 *   <li>{@code POKÉMON LEGENDARIO ► El jugador P ha matado el Pokemon Legendario X.}</li>
 *   <li>{@code POKÉMON LEGENDARIO ► El Pokémon Legendario X ha desaparecido y no fue capturado...}</li>
 *   <li>{@code El Pokémon Legendario X ha desaparecido.} (older form, in colour codes)</li>
 * </ul>
 * When neither line arrives (it died in lava, or you were in another world), the card also ends
 * a few seconds after the server's boss bar for it goes away.
 * The countdown is the 10 minutes the server announces. Spawns and endings are kept in
 * {@code legendarios.json} for the history in the Servidor tab.
 */
public final class Legends {
    public static final long WINDOW_MS = 10 * 60_000L;
    /** How long the card shows how it ended. */
    public static final long RESULT_MS = 8_000L;
    private static final int KEEP = 60;
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern SPAWN = Pattern.compile(
            "Apareci[oó]\\s+un\\s+nuevo\\s+Pok[eé]mon\\s+Legendario\\s+(.+?)\\s+en\\s+el\\s+bioma\\s+(.+?)\\s*\\.?$", FLAGS);
    private static final Pattern ENDED_BY = Pattern.compile(
            "El\\s+jugador\\s+(\\S+)\\s+ha\\s+(capturado|matado)\\s+(?:a\\s+|al\\s+)?(?:el\\s+)?Pok[eé]mon\\s+Legendario\\s+(.+?)\\s*\\.?$", FLAGS);
    private static final Pattern GONE = Pattern.compile(
            "El\\s+Pok[eé]mon\\s+Legendario\\s+(.+?)\\s+ha\\s+desaparecido\\b.*$", FLAGS);

    public enum End { NONE, CAUGHT, KILLED, GONE }

    /** One legendary: its spawn and, once known, how it ended. */
    public static final class Entry {
        public String pokemon = "";
        public String biome = "";
        public long at;
        public End end = End.NONE;
        public String by = "";
        public long endAt;
        /** Distance to it from the server's boss bar ("" when not in its world); not saved. */
        public transient String distance = "";
        /** The same distance in metres, or -1 when it is not in your world. */
        public transient double metres = -1;
        /** The server's boss bar that is this legendary (two of the same species have one each). */
        transient java.util.UUID bar;
        /** It ended because its bar went away, not by a line of the server. */
        transient boolean byBar;
        /** Drawn on screen by the mod: its server bar can be hidden. */
        public transient boolean shown;

        /** In your world: the server says how far it is. */
        public boolean near() {
            return metres >= 0;
        }

        /** Still on the map (countdown running, no ending known). */
        public boolean active(long now) {
            return end == End.NONE && now - at < WINDOW_MS;
        }

        public long leftMs(long now) {
            return Math.max(0, at + WINDOW_MS - now);
        }

        /** "Capturado por X", "Derrotado por X", "Desapareció" or "Sin datos". */
        public String result(long now) {
            return switch (end) {
                case CAUGHT -> "Capturado por " + by;
                case KILLED -> "Derrotado por " + by;
                case GONE -> "Desapareció";
                default -> now - at < WINDOW_MS ? "En el mapa" : "Sin datos";
            };
        }
    }

    private static final List<Entry> LIST = new ArrayList<>();
    private static boolean loaded;
    private static long version;

    private Legends() {
    }

    public static synchronized long version() {
        return version;
    }

    /** Newest first. */
    public static synchronized List<Entry> history() {
        load();
        List<Entry> out = new ArrayList<>(LIST);
        java.util.Collections.reverse(out);
        return out;
    }

    /**
     * Cards for the HUD: every legendary on the map and the ones that just ended. The ones in your
     * world go first, nearest first; then the others, the one with less time left first.
     */
    public static synchronized List<Entry> cards(long now) {
        load();
        List<Entry> out = new ArrayList<>();
        for (int i = LIST.size() - 1; i >= 0; i--) {
            Entry e = LIST.get(i);
            if (e.active(now) || e.end != End.NONE && now - e.endAt < RESULT_MS && now - e.at < WINDOW_MS + RESULT_MS) {
                out.add(e);
            }
        }
        if (out.size() > 1) {
            out.sort((a, b) -> a.near() != b.near() ? (a.near() ? -1 : 1)
                    : a.near() ? Double.compare(a.metres, b.metres) : Long.compare(a.at, b.at));
        }
        return out;
    }

    /** The cards are not being drawn (a screen is open, or the HUD is hidden). */
    public static synchronized void noneShown() {
        for (Entry e : BARS.values()) {
            e.shown = false;
        }
    }

    /** What the mod knows of a boss bar: null when it is not a legendary's, else whether its card is on screen. */
    public static synchronized Boolean cardShown(java.util.UUID bar) {
        Entry e = BARS.get(bar);
        return e == null ? null : e.shown;
    }

    private static final java.util.Map<java.util.UUID, Entry> BARS = new java.util.HashMap<>();

    /** A system line (no "»"); true when it was about a legendary. */
    public static synchronized boolean onLine(String clean, long now) {
        load();
        Matcher m = SPAWN.matcher(clean);
        if (m.find()) {
            String k = key(m.group(1));
            for (Entry b : LIST) {
                if (b.bar != null && b.biome.isEmpty() && b.active(now) && Math.abs(now - b.at) < 15_000L && key(b.pokemon).equals(k)) {
                    // Its boss bar arrived a moment before this line: same legendary.
                    b.biome = m.group(2).strip();
                    changed();
                    return true;
                }
            }
            Entry e = new Entry();
            e.pokemon = m.group(1).strip();
            e.biome = m.group(2).strip();
            e.at = now;
            LIST.add(e);
            trim();
            return true;
        }
        m = ENDED_BY.matcher(clean);
        if (m.find()) {
            // Its boss bar may have gone a moment before this line: that card ended as "Desapareció".
            Entry e = endedByBar(m.group(3), now);
            End how = m.group(2).toLowerCase(Locale.ROOT).startsWith("captur") ? End.CAUGHT : End.KILLED;
            if (e == null && twins(m.group(3), now) > 1) {
                // Two or more of that species: the one whose bar goes away now is the one that ended.
                WAITING.add(new Waiting(key(m.group(3)), how, m.group(1), now));
                return true;
            }
            if (e == null) {
                e = find(m.group(3), now);
            }
            if (e == null) {
                // Spawned before you joined (no line, no boss bar seen): still kept in the history.
                e = new Entry();
                e.pokemon = m.group(3).strip();
                e.at = now;
                LIST.add(e);
                trim();
            }
            end(e, how, m.group(1), now);
            return true;
        }
        m = GONE.matcher(clean);
        if (m.find()) {
            Entry gone = endedByBar(m.group(1), now);
            if (gone != null) {
                gone.byBar = false;
                return true;
            }
            // Of two, the one with less time left is the one that leaves.
            Entry e = oldest(m.group(1), now);
            if (e != null) {
                end(e, End.GONE, "", now);
            }
            return true;
        }
        return false;
    }

    private static void end(Entry e, End how, String by, long now) {
        e.end = how;
        e.by = by;
        e.endAt = now;
        e.byBar = false;
        clearDistance(e);
        changed();
    }

    private static void clearDistance(Entry e) {
        e.distance = "";
        e.metres = -1;
    }

    /** A capture line that waits to know which of two equal legendaries it was. */
    private record Waiting(String species, End how, String by, long at) {
    }

    private static final List<Waiting> WAITING = new ArrayList<>();
    private static final long WAIT_MS = 8_000L;
    /** A bar and a spawn line are the same legendary when their clocks differ less than this. */
    private static final long SAME_MS = 120_000L;

    /** How many of that species are on the map. */
    private static int twins(String pokemon, long now) {
        String k = key(pokemon);
        int n = 0;
        for (Entry e : LIST) {
            if (e.active(now) && key(e.pokemon).equals(k)) {
                n++;
            }
        }
        return n;
    }

    private static Entry oldest(String pokemon, long now) {
        String k = key(pokemon);
        Entry best = null;
        for (Entry e : LIST) {
            if (e.end == End.NONE && key(e.pokemon).equals(k) && now - e.at < WINDOW_MS + 120_000L
                    && (best == null || e.at < best.at)) {
                best = e;
            }
        }
        return best;
    }

    /**
     * One of the server's boss bars of a legendary on the map ("Zapdos | 04:40"): starts a card for
     * one that spawned before you joined, and keeps the countdown in step with the server's.
     */
    public static synchronized void onBossbar(java.util.UUID bar, String pokemon, long leftMs, String distance,
                                              double metres, long now) {
        load();
        long at = now - (WINDOW_MS - Math.min(WINDOW_MS, leftMs));
        Entry e = BARS.get(bar);
        if (e != null && e.end != End.NONE) {
            // Its line came first: the bar only takes a moment to go.
            return;
        }
        if (e == null) {
            e = free(pokemon, at, now);
            if (e == null) {
                e = new Entry();
                e.pokemon = pokemon.strip();
                e.at = at;
                LIST.add(e);
                trim();
            }
            e.bar = bar;
            BARS.put(bar, e);
        }
        e.distance = distance == null ? "" : distance;
        e.metres = metres;
        if (Math.abs(e.at - at) > 3_000L) {
            e.at = at;
            version++;
        }
    }

    /** The card of that species without a bar yet whose clock is closest, or null. */
    private static Entry free(String pokemon, long at, long now) {
        String k = key(pokemon);
        Entry best = null;
        for (Entry e : LIST) {
            if (e.end == End.NONE && e.bar == null && key(e.pokemon).equals(k) && now - e.at < WINDOW_MS + 120_000L
                    && Math.abs(e.at - at) < SAME_MS && (best == null || Math.abs(e.at - at) < Math.abs(best.at - at))) {
                best = e;
            }
        }
        return best;
    }

    /** That boss bar went away. When no line said how it ended, the card ends as "Desapareció". */
    public static synchronized void barGone(java.util.UUID bar, long now) {
        load();
        Entry e = BARS.remove(bar);
        if (e == null) {
            return;
        }
        e.bar = null;
        if (!e.active(now)) {
            return;
        }
        String k = key(e.pokemon);
        for (var it = WAITING.iterator(); it.hasNext(); ) {
            Waiting w = it.next();
            if (w.species().equals(k)) {
                it.remove();
                end(e, w.how(), w.by(), now);
                return;
            }
        }
        end(e, End.GONE, "", now);
        e.byBar = true;
    }

    /** Another world or server: its bars are new ones, the old ones did not end. */
    public static synchronized void forgetBars() {
        for (Entry e : BARS.values()) {
            e.bar = null;
            e.shown = false;
            clearDistance(e);
        }
        BARS.clear();
    }

    /** A capture whose bar never went away (no bars in this world): given to the oldest one. */
    public static synchronized void tick(long now) {
        for (var it = WAITING.iterator(); it.hasNext(); ) {
            Waiting w = it.next();
            if (now - w.at() > WAIT_MS) {
                it.remove();
                Entry e = oldest(w.species(), now);
                if (e != null) {
                    end(e, w.how(), w.by(), now);
                }
            }
        }
    }

    /** A card of that species that its boss bar ended in the last 20 seconds, or null. */
    private static Entry endedByBar(String pokemon, long now) {
        String k = key(pokemon);
        for (int i = LIST.size() - 1; i >= 0; i--) {
            Entry e = LIST.get(i);
            if (e.byBar && key(e.pokemon).equals(k) && now - e.endAt < 20_000L) {
                return e;
            }
        }
        return null;
    }

    /** The newest open spawn of that species (names compared without accents or case). */
    private static Entry find(String pokemon, long now) {
        String k = key(pokemon);
        for (int i = LIST.size() - 1; i >= 0; i--) {
            Entry e = LIST.get(i);
            if (e.end == End.NONE && key(e.pokemon).equals(k) && now - e.at < WINDOW_MS + 120_000L) {
                return e;
            }
        }
        return null;
    }

    private static String key(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static void trim() {
        while (LIST.size() > KEEP) {
            LIST.remove(0);
        }
        changed();
    }

    private static void changed() {
        version++;
        save();
    }

    private static Path file() {
        return ModConfig.configDir == null ? null
                : ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("legendarios.json");
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path f = file();
        if (f == null || !Files.exists(f)) {
            return;
        }
        try {
            List<Entry> saved = new Gson().fromJson(Files.readString(f), new TypeToken<List<Entry>>() { }.getType());
            if (saved != null) {
                for (Entry e : saved) {
                    if (e != null && e.pokemon != null) {
                        if (e.end == null) {
                            e.end = End.NONE;
                        }
                        LIST.add(e);
                    }
                }
            }
        } catch (Exception ignored) {
            // A broken file only loses the history.
        }
    }

    private static void save() {
        Path f = file();
        if (f == null) {
            return;
        }
        chatutilities.core.Disk.write(f, new Gson().toJson(LIST));
    }
}
