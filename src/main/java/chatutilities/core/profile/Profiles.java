package chatutilities.core.profile;

import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.pokemon.PokeCard;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Profile books: a phrase, the clan, the favourite Pokémon, the six best ones and the play time.
 * Your own is kept on disk and saved on the friends server (one write per save); the others' are
 * asked by name when their book is opened and kept for the session.
 */
public final class Profiles {
    public static final int TOP = 6;

    /** One profile; {@code top} always has six places, null when empty. */
    public record Profile(String phrase, String clan, PokeCard fav, List<PokeCard> top, long playMinutes, long updated,
                          List<String> tags) {
        public static Profile empty() {
            return new Profile("", "", null, Collections.nCopies(TOP, null), 0, 0, List.of());
        }

        public JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("ph", phrase);
            o.addProperty("cl", clan);
            o.add("fav", fav == null ? JsonNull.INSTANCE : fav.toJson());
            JsonArray a = new JsonArray();
            for (PokeCard c : top) {
                a.add(c == null ? JsonNull.INSTANCE : c.toJson());
            }
            o.add("top", a);
            o.addProperty("pt", playMinutes);
            JsonArray tg = new JsonArray();
            tags.forEach(tg::add);
            o.add("tg", tg);
            return o;
        }

        public static Profile fromJson(JsonElement e, long updated) {
            if (e == null || !e.isJsonObject()) {
                return null;
            }
            JsonObject o = e.getAsJsonObject();
            List<PokeCard> top = new ArrayList<>(Collections.nCopies(TOP, null));
            if (o.has("top") && o.get("top").isJsonArray()) {
                JsonArray a = o.getAsJsonArray("top");
                for (int i = 0; i < Math.min(TOP, a.size()); i++) {
                    top.set(i, a.get(i).isJsonObject() ? PokeCard.fromJson(a.get(i)) : null);
                }
            }
            PokeCard fav = o.has("fav") && o.get("fav").isJsonObject() ? PokeCard.fromJson(o.get("fav")) : null;
            List<String> tags = new ArrayList<>();
            if (o.has("tg") && o.get("tg").isJsonArray()) {
                for (JsonElement t : o.getAsJsonArray("tg")) {
                    String s = t.getAsString();
                    if (java.util.Arrays.asList(chatutilities.core.trade.Trade.TAGS).contains(s) && tags.size() < 3) {
                        tags.add(s);
                    }
                }
            }
            return new Profile(text(o, "ph", 90), text(o, "cl", 24), fav, top,
                    o.has("pt") ? Math.max(0, o.get("pt").getAsLong()) : 0, updated, tags);
        }

        private static String text(JsonObject o, String k, int max) {
            try {
                String s = o.has(k) ? o.get(k).getAsString() : "";
                return s.length() > max ? s.substring(0, max) : s;
            } catch (RuntimeException ex) {
                return "";
            }
        }
    }

    /** What is known of a player's book: still loading, none, or the profile. */
    public record State(boolean loading, Profile profile) {
    }

    private static final Map<String, State> OTHERS = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
    private static Profile own;
    private static long version;

    private Profiles() {
    }

    public static synchronized long version() {
        return version;
    }

    // ---- your own ----

    public static synchronized Profile own() {
        if (own == null) {
            own = load();
        }
        return own;
    }

    /** Keeps it on disk and sends it. False when the friends server is not connected. */
    public static boolean save(Profile p) {
        synchronized (Profiles.class) {
            own = p;
            version++;
        }
        store(p);
        return FriendsService.profileSet(p.toJson());
    }

    // ---- other players ----

    /** The book of {@code name}; asks the server again after two minutes. */
    public static State of(String name) {
        String k = name.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        boolean ask;
        State s;
        synchronized (Profiles.class) {
            s = OTHERS.get(k);
            Long at = ASKED.get(k);
            ask = at == null || now - at > 120_000L;
            if (ask) {
                ASKED.put(k, now);
            }
        }
        if (ask) {
            if (!FriendsService.profileGet(name)) {
                synchronized (Profiles.class) {
                    ASKED.remove(k);
                }
                return s != null ? s : new State(false, null);
            }
        }
        return s != null ? s : new State(true, null);
    }

    /** Answer of the server. */
    public static synchronized void onProfile(String name, JsonElement data, long updated) {
        if (name == null) {
            return;
        }
        Profile p = data == null || data.isJsonNull() ? null : Profile.fromJson(data, updated);
        OTHERS.put(name.toLowerCase(Locale.ROOT), new State(false, p));
        version++;
    }

    public static synchronized void reset() {
        OTHERS.clear();
        ASKED.clear();
        version++;
    }

    // ---- storage ----

    private static Path file() {
        return ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("perfil.json");
    }

    private static Profile load() {
        try {
            Path f = file();
            if (Files.isRegularFile(f)) {
                Profile p = Profile.fromJson(JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)), 0);
                if (p != null) {
                    return p;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // starts empty
        }
        return Profile.empty();
    }

    private static void store(Profile p) {
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, p.toJson().toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // kept in memory
        }
    }
}
