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
 * once a second. Only bars whose name is a Cobblemon species count, so other timers are ignored.
 */
public final class LegendBar {
    private static final Pattern BAR = Pattern.compile("^\\s*(.+?)\\s*[|\\u2502\\u2503\\u00a6]\\s*(\\d{1,2}):(\\d{2})\\s*$");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("ChatUtilities-Legendarios");
    private static long lastAt;
    /** Bar texts already written to the log once, to check new formats. */
    private static final Set<String> logged = new HashSet<>();

    private LegendBar() {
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
        for (ClientBossBar bar : ((BossBarHudAccessor) mc.inGameHud.getBossBarHud()).chatutilities$bars().values()) {
            String text = bar.getName().getString();
            Matcher m = BAR.matcher(text);
            if (!m.find()) {
                continue;
            }
            String name = m.group(1).replaceAll("[^\\p{L}\\p{N} .'\\-]", "").strip();
            if (name.isEmpty() || !species(name)) {
                continue;
            }
            if (logged.add(name)) {
                LOG.info("Legendario en bossbar: {}", text);
            }
            long left = (Long.parseLong(m.group(2)) * 60 + Long.parseLong(m.group(3))) * 1000L;
            Legends.onBossbar(name, left, now);
        }
    }

    /** Bar text already checked, and whether it is a legendary's countdown (the text changes every second). */
    private static String lastText = "";
    private static boolean lastLegend;
    private static final java.util.Map<String, Boolean> names = new java.util.HashMap<>();

    private static boolean hiddenLogged;

    /** Writes once to latest.log that the server's legendary bar was hidden (to check it works). */
    public static void hidden(ClientBossBar bar) {
        if (!hiddenLogged) {
            hiddenLogged = true;
            LOG.info("Barra del legendario oculta: {}", bar.getName().getString());
        }
    }

    /** The server's bar is hidden when the mod's legendary card is on (it shows the same time). */
    public static boolean hideServerBar() {
        var cfg = chatutilities.core.config.ModConfig.get();
        return cfg.legendNotice && cfg.hideLegendBar;
    }

    /** True for a legendary's countdown bar ("Zapdos | 04:40" with a real species name). */
    public static boolean isLegend(ClientBossBar bar) {
        String text = bar.getName().getString();
        if (text.equals(lastText)) {
            return lastLegend;
        }
        boolean legend = false;
        Matcher m = BAR.matcher(text);
        if (m.find()) {
            String name = m.group(1).replaceAll("[^\\p{L}\\p{N} .'\\-]", "").strip();
            legend = !name.isEmpty() && names.computeIfAbsent(name, LegendBar::species);
        }
        lastText = text;
        lastLegend = legend;
        return legend;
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
