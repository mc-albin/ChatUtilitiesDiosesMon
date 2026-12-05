package chatutilities.core.pokemon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Card of one Pokémon shared between mod users: what the owner's own Cobblemon knows about it.
 * Only data travels: every player draws the model with their own Cobblemon from the species and
 * aspects. Names (nature, ability, moves...) are already translated by the sender.
 */
public record PokeCard(String species, String name, String nick, int level, boolean shiny, String gender,
                       String nature, String ability, int[] ivs, int[] evs, List<String> moves, String item,
                       String tera, String ot, String ball, List<String> aspects, int friendship,
                       boolean legendary, List<String> moveIds, int[] base, int[] stats, int natPlus,
                       int natMinus, String abilityId, float scale) {

    /** Size names of CobblemonSizeVariation ("basic" table) with their colours; "" when unknown. */
    private static final float[] SIZE_MAX = {0.505f, 0.905f, 1.205f, 1.605f, 1.905f, Float.MAX_VALUE};
    private static final String[] SIZE_NAMES = {"Tiny", "Small", "Average", "Big", "Large", "Huge"};
    private static final int[] SIZE_COLORS = {0xFF1B88CC, 0xFF1BCC9A, 0xFFFFFFFF, 0xFFE6FF2B, 0xFFF07426, 0xFFF21800};

    private int sizeIndex() {
        if (scale <= 0f) {
            return -1;
        }
        for (int i = 0; i < SIZE_MAX.length; i++) {
            if (scale < SIZE_MAX[i]) {
                return i;
            }
        }
        return SIZE_NAMES.length - 1;
    }

    public String sizeName() {
        int i = sizeIndex();
        return i < 0 ? "" : SIZE_NAMES[i];
    }

    public int sizeColor() {
        int i = sizeIndex();
        return i < 0 ? 0xFFFFFFFF : SIZE_COLORS[i];
    }

    /** Stat labels, in the order of {@link #ivs} and {@link #evs}. */
    public static final String[] STATS = {"PS", "Ataque", "Defensa", "At. Esp.", "Def. Esp.", "Velocidad"};

    /**
     * The stat at {@code lv} with this Pokémon's IVs, EVs and nature (the games' formula); 0 when
     * the base stats are unknown (cards from an older version).
     */
    public int statAt(int i, int lv) {
        int b = base[i];
        if (b == 0) {
            return 0;
        }
        int core = (2 * b + ivs[i] + evs[i] / 4) * lv / 100;
        if (i == 0) {
            return core + lv + 10;
        }
        int v = core + 5;
        if (i == natPlus) {
            v = v * 110 / 100;
        } else if (i == natMinus) {
            v = v * 90 / 100;
        }
        return v;
    }

    public int evTotal() {
        int t = 0;
        for (int v : evs) {
            t += v;
        }
        return t;
    }

    public int baseTotal() {
        int t = 0;
        for (int v : base) {
            t += v;
        }
        return t;
    }

    public int ivTotal() {
        int t = 0;
        for (int v : ivs) {
            t += v;
        }
        return t;
    }

    /** How many IVs are perfect (31): the "6x31" players talk about. */
    public int perfect() {
        int n = 0;
        for (int v : ivs) {
            if (v >= 31) {
                n++;
            }
        }
        return n;
    }

    /** Name shown in lists: the nickname when it has one. */
    public String shown() {
        return nick.isEmpty() ? name : nick;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("sp", species);
        o.addProperty("n", name);
        o.addProperty("nk", nick);
        o.addProperty("lv", level);
        o.addProperty("sh", shiny);
        o.addProperty("g", gender);
        o.addProperty("na", nature);
        o.addProperty("ab", ability);
        o.add("iv", ints(ivs));
        o.add("ev", ints(evs));
        o.add("mv", strs(moves));
        o.addProperty("it", item);
        o.addProperty("te", tera);
        o.addProperty("ot", ot);
        o.addProperty("ba", ball);
        o.add("as", strs(aspects));
        o.addProperty("fr", friendship);
        o.addProperty("lg", legendary);
        o.add("mi", strs(moveIds));
        o.add("bs", ints(base));
        o.add("st", ints(stats));
        o.addProperty("np", natPlus);
        o.addProperty("nm", natMinus);
        o.addProperty("ai", abilityId);
        if (scale > 0f) {
            o.addProperty("sc", Math.round(scale * 100) / 100f);
        }
        return o;
    }

    /** Reads a card from another player; anything odd is clamped or dropped. Null if unusable. */
    public static PokeCard fromJson(JsonElement e) {
        if (e == null || !e.isJsonObject()) {
            return null;
        }
        try {
            JsonObject o = e.getAsJsonObject();
            String sp = str(o, "sp", 64);
            if (!sp.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                return null;
            }
            return new PokeCard(sp, str(o, "n", 32), str(o, "nk", 32), clamp(num(o, "lv"), 1, 1000),
                    bool(o, "sh"), str(o, "g", 1), str(o, "na", 32), str(o, "ab", 40),
                    stats(o, "iv", 31), stats(o, "ev", 252), list(o, "mv", 4, 40), str(o, "it", 80),
                    str(o, "te", 24), str(o, "ot", 32), str(o, "ba", 64), list(o, "as", 16, 48),
                    clamp(num(o, "fr"), 0, 255), bool(o, "lg"), list(o, "mi", 4, 40), stats(o, "bs", 255),
                    stats(o, "st", 9999), o.has("np") ? clamp(num(o, "np"), -1, 5) : -1,
                    o.has("nm") ? clamp(num(o, "nm"), -1, 5) : -1, str(o, "ai", 40), size(o));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static JsonArray ints(int[] a) {
        JsonArray j = new JsonArray();
        for (int v : a) {
            j.add(v);
        }
        return j;
    }

    private static JsonArray strs(List<String> a) {
        JsonArray j = new JsonArray();
        a.forEach(j::add);
        return j;
    }

    private static String str(JsonObject o, String k, int max) {
        if (!o.has(k) || !o.get(k).isJsonPrimitive()) {
            return "";
        }
        String s = o.get(k).getAsString().replaceAll("[\\p{Cntrl}§]", "").strip();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static float size(JsonObject o) {
        try {
            float f = o.has("sc") ? o.get("sc").getAsFloat() : 0f;
            return Float.isFinite(f) ? Math.max(0f, Math.min(5f, f)) : 0f;
        } catch (RuntimeException ex) {
            return 0f;
        }
    }

    private static int num(JsonObject o, String k) {
        try {
            return o.has(k) ? o.get(k).getAsInt() : 0;
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private static boolean bool(JsonObject o, String k) {
        try {
            return o.has(k) && o.get(k).getAsBoolean();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int[] stats(JsonObject o, String k, int max) {
        int[] out = new int[6];
        if (o.has(k) && o.get(k).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(k);
            for (int i = 0; i < 6 && i < a.size(); i++) {
                try {
                    out[i] = clamp(a.get(i).getAsInt(), 0, max);
                } catch (RuntimeException ignored) {
                    // stays 0
                }
            }
        }
        return out;
    }

    private static List<String> list(JsonObject o, String k, int n, int max) {
        List<String> out = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) {
            for (JsonElement x : o.getAsJsonArray(k)) {
                if (out.size() >= n || !x.isJsonPrimitive()) {
                    break;
                }
                String s = x.getAsString().replaceAll("[\\p{Cntrl}§]", "").strip();
                if (!s.isEmpty()) {
                    out.add(s.length() > max ? s.substring(0, max) : s);
                }
            }
        }
        return out;
    }
}
