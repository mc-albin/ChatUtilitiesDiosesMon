package chatutilities.core.legend;

import chatutilities.mixin.BossBarHudAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ClientBossBar;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the server's boss bar of a legendary on the map, "Zapdos | 04:40" (seen on DiosesMon),
 * once a second. In the legendary's world the bar also carries the distance to it; that part is
 * read when it has a number with "m" or "bloques", and every new shape is written once to the log.
 * Only bars whose name is a Cobblemon species count, so other timers are ignored. When the bar of a
 * legendary goes away while you stay in the same world, its card ends (see {@link Legends#barGone}).
 */
public final class LegendBar {
    /** The countdown anywhere in the text: "04:40". */
    private static final Pattern TIME = Pattern.compile("(?<![\\d:])(\\d{1,2}):(\\d{2})(?![\\d:])");
    /** A distance: "120m", "120 m", "1.2km", "35 bloques". */
    private static final Pattern DIST = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(km|m|metros|bloques|blocks)\\b");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("ChatUtilities-Legendarios");
    private static long lastAt;
    /** Bar shapes already written to the log once (digits replaced by #), to check new formats. */
    private static final Set<String> logged = new HashSet<>();
    /** Bars of legendaries, with when each was last seen. */
    private static final java.util.Map<java.util.UUID, Long> seen = new java.util.HashMap<>();
    private static Object seenWorld;
    /** Seconds without its bar before the card ends. */
    private static final long GONE_MS = 4_000L;

    private LegendBar() {
    }

    /** What a legendary bar says: the species, the time left and the distance ("" when absent). */
    record Read(String name, long leftMs, String distance) {
        /** The distance in metres, or -1 without one. */
        double metres() {
            if (distance.isEmpty()) {
                return -1;
            }
            double n = Double.parseDouble(distance.substring(0, distance.indexOf(' ')).replace(',', '.'));
            return distance.endsWith("km") ? n * 1000 : n;
        }
    }

    /** Reads a bar text, or null when it is not a legendary's countdown. */
    static Read read(String text, java.util.function.Predicate<String> isSpecies) {
        Matcher t = TIME.matcher(text);
        if (!t.find()) {
            return null;
        }
        long left = (Long.parseLong(t.group(1)) * 60 + Long.parseLong(t.group(2))) * 1000L;
        String rest = text.substring(0, t.start()) + " " + text.substring(t.end());
        String distance = "";
        Matcher d = DIST.matcher(rest);
        if (d.find()) {
            String unit = d.group(2).toLowerCase(Locale.ROOT);
            distance = d.group(1) + (unit.equals("km") ? " km" : " m");
            rest = rest.substring(0, d.start()) + " " + rest.substring(d.end());
        }
        // The name: the leading words made of letters (a separator, a number or a bracket ends it).
        String head = rest.replaceAll("[^\\p{L}\\p{N} .'\\-]", "|").strip();
        int cut = head.indexOf('|');
        String name = (cut >= 0 ? head.substring(0, cut) : head).replaceAll("\\s+", " ").strip();
        if (name.isEmpty()) {
            return null;
        }
        // "Tapu Bulu" has two words; try the longest prefix that is a species.
        String[] words = name.split(" ");
        for (int n = words.length; n >= 1; n--) {
            String candidate = String.join(" ", java.util.Arrays.copyOf(words, n));
            if (isSpecies.test(candidate)) {
                return new Read(candidate, left, distance);
            }
        }
        return null;
    }

    public static void tick(long now) {
        if (now - lastAt < 1000L) {
            return;
        }
        lastAt = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud == null || mc.player == null) {
            return;
        }
        if (mc.world != seenWorld) {
            // Another world or server: its bars are not the old ones, so nothing ended.
            seenWorld = mc.world;
            seen.clear();
            Legends.forgetBars();
        }
        Legends.tick(now);
        Set<java.util.UUID> now1 = new HashSet<>();
        for (ClientBossBar bar : ((BossBarHudAccessor) mc.inGameHud.getBossBarHud()).chatutilities$bars().values()) {
            String text = bar.getName().getString();
            Read r = read(text, LegendBar::knownSpecies);
            if (r == null) {
                continue;
            }
            if (logged.add(text.replaceAll("\\d", "#"))) {
                LOG.info("Legendario en bossbar: {}", text);
            }
            now1.add(bar.getUuid());
            seen.put(bar.getUuid(), now);
            Legends.onBossbar(bar.getUuid(), r.name(), r.leftMs(), r.distance(), r.metres(), now);
        }
        var it = seen.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!now1.contains(e.getKey()) && now - e.getValue() > GONE_MS) {
                it.remove();
                Legends.barGone(e.getKey(), now);
            }
        }
    }

    private static final java.util.Map<String, Boolean> names = new java.util.HashMap<>();

    private static boolean hiddenLogged;

    /** Writes once to latest.log that the server's legendary bar was hidden (to check it works). */
    public static void hidden(ClientBossBar bar) {
        if (!hiddenLogged) {
            hiddenLogged = true;
            LOG.info("Barra del legendario oculta: {}", bar.getName().getString());
        }
    }

    /** Legendary cards are on and take the place of the server's bars. */
    public static boolean hideServerBar() {
        var cfg = chatutilities.core.config.ModConfig.get();
        return cfg.legendNotice && cfg.hideLegendBar;
    }

    /**
     * True when this bar is a legendary's and the mod already shows it: only then it is hidden. One
     * that does not fit on screen keeps its bar. Called every frame, so it only looks a map up.
     */
    public static boolean replaced(ClientBossBar bar) {
        return Boolean.TRUE.equals(Legends.cardShown(bar.getUuid()));
    }

    private static boolean knownSpecies(String name) {
        return names.computeIfAbsent(name, LegendBar::species);
    }

    private static boolean species(String name) {
        try {
            String id = name.toLowerCase(Locale.ROOT).replace(" ", "").replace(".", "").replace("'", "");
            return com.cobblemon.mod.common.api.pokemon.PokemonSpecies.INSTANCE.getByName(id) != null;
        } catch (Throwable t) {
            return false;
        }
    }
}
