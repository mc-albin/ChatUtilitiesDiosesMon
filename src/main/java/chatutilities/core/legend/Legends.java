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

    /** Cards for the HUD: legendaries on the map, and the ones that just ended. */
    public static synchronized List<Entry> cards(long now) {
        load();
        List<Entry> out = new ArrayList<>();
        for (int i = LIST.size() - 1; i >= 0 && out.size() < 3; i--) {
            Entry e = LIST.get(i);
            if (e.active(now) || e.end != End.NONE && now - e.endAt < RESULT_MS && now - e.at < WINDOW_MS + RESULT_MS) {
                out.add(e);
            }
        }
        return out;
    }

    /** A system line (no "»"); true when it was about a legendary. */
    public static synchronized boolean onLine(String clean, long now) {
        load();
        Matcher m = SPAWN.matcher(clean);
        if (m.find()) {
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
            Entry e = find(m.group(3), now);
            if (e == null) {
                // Its boss bar may have gone a moment before this line: that card ended as "Desapareció".
                e = endedByBar(m.group(3), now);
            }
            if (e == null) {
                // Spawned before you joined (no line, no boss bar seen): still kept in the history.
                e = new Entry();
                e.pokemon = m.group(3).strip();
                e.at = now;
                LIST.add(e);
                trim();
            }
            e.end = m.group(2).toLowerCase(Locale.ROOT).startsWith("captur") ? End.CAUGHT : End.KILLED;
            e.by = m.group(1);
            e.endAt = now;
            changed();
            return true;
        }
        m = GONE.matcher(clean);
        if (m.find()) {
            Entry e = find(m.group(1), now);
            if (e != null) {
                e.end = End.GONE;
                e.endAt = now;
                changed();
            }
            return true;
        }
        return false;
    }

    /**
     * The server's boss bar of a legendary on the map ("Zapdos | 04:40"): starts a card for one that
     * spawned before you joined, and keeps the countdown in step with the server's.
     */
    public static synchronized void onBossbar(String pokemon, long leftMs, String distance, long now) {
        load();
        long at = now - (WINDOW_MS - Math.min(WINDOW_MS, leftMs));
        Entry e = find(pokemon, now);
        if (e != null) {
            e.distance = distance == null ? "" : distance;
            if (Math.abs(e.at - at) > 3_000L) {
                e.at = at;
                version++;
            }
            return;
        }
        e = new Entry();
        e.pokemon = pokemon.strip();
        e.at = at;
        e.distance = distance == null ? "" : distance;
        LIST.add(e);
        trim();
    }

    /** The server's boss bar for that legendary went away and no line said how it ended. */
    public static synchronized void barGone(String pokemon, long now) {
        load();
        Entry e = find(pokemon, now);
        if (e != null && e.active(now)) {
            e.end = End.GONE;
            e.endAt = now;
            e.distance = "";
            changed();
        }
    }

    /** A card of that species that its boss bar ended in the last 20 seconds, or null. */
    private static Entry endedByBar(String pokemon, long now) {
        String k = key(pokemon);
        for (int i = LIST.size() - 1; i >= 0; i--) {
            Entry e = LIST.get(i);
            if (e.end == End.GONE && key(e.pokemon).equals(k) && now - e.endAt < 20_000L) {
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
        try {
            Files.createDirectories(f.getParent());
            Files.writeString(f, new Gson().toJson(LIST));
        } catch (Exception ignored) {
            // Not saved: the cards still work for this session.
        }
    }
}
