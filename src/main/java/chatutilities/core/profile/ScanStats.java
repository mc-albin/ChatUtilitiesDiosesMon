package chatutilities.core.profile;

import chatutilities.core.config.ModConfig;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads what the DiosesMon client mod keeps after a Pokédex scan of a player (shinies, legendaries,
 * medals, battles won, tower streak, caught and seen) and stores it per player, so profiles show it.
 * Scans are shared through the Amigos server, so your own numbers arrive when another mod user scans you.
 * Everything goes through reflection: without the DiosesMon mod this does nothing.
 */
public final class ScanStats {
    private static final Logger LOG = LoggerFactory.getLogger("ChatUtilities-Escaneo");
    private static final String STATE = "net.diosesmon.client.pokedexscan.PlayerScanState";
    private static final String PACKET = "net.diosesmon.main.pokedexscan.C2SScanPlayerPacket";
    /** Wait after joining before asking for your own numbers. */
    private static final long SELF_DELAY_MS = 20_000;
    /** Give up waiting for the answer after this long. */
    private static final long SELF_TIMEOUT_MS = 15_000;

    private static boolean broken;
    private static Class<?> state;
    private static long lastReceived = Long.MIN_VALUE;
    private static int ticks;
    private static long joinedAt;
    private static boolean selfAsked;
    private static long selfAskedAt;
    private static boolean selfPending;

    private ScanStats() {
    }

    /** The stored numbers for a player, or null when never scanned. */
    public static ModConfig.ScanStats of(String name) {
        return name == null ? null : ModConfig.get().scans.get(name.toLowerCase(Locale.ROOT));
    }

    /** Called when leaving a server: the next session asks again. */
    public static void reset() {
        joinedAt = 0;
        selfAsked = false;
        selfPending = false;
    }

    public static void tick(MinecraftClient mc) {
        if (broken || mc.player == null || mc.getNetworkHandler() == null) {
            if (mc.player == null) {
                reset();
            }
            return;
        }
        // Every tick: DiosesMon clears the scan as soon as the Pokédex is put away.
        long now = System.currentTimeMillis();
        if (joinedAt == 0) {
            joinedAt = now;
        }
        try {
            if (state == null) {
                state = Class.forName(STATE);
            }
            capture(mc);
            // The server does not answer a scan of yourself (tested 2026-12-12): not asked any more.
            if (selfPending && now - selfAskedAt > SELF_TIMEOUT_MS) {
                selfPending = false;
                LOG.info("[ChatUtilities] Autoescaneo: el servidor no respondió.");
                clearState();
            }
        } catch (ClassNotFoundException e) {
            broken = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            broken = true;
            LOG.warn("[ChatUtilities] Escaneo no disponible: {}", e.toString());
        }
    }

    private static Object get(String field) throws ReflectiveOperationException {
        Field f = state.getField(field);
        return f.get(null);
    }

    private static void capture(MinecraftClient mc) throws ReflectiveOperationException {
        Object stats = get("stats");
        if (stats == null) {
            return;
        }
        Class<?> sc = stats.getClass();
        String name = (String) get("playerName");
        UUID target = (UUID) get("scannedTarget");
        if ((name == null || name.isBlank()) && target != null && target.equals(mc.player.getUuid())) {
            name = mc.player.getGameProfile().getName();
        }
        if (name == null || name.isBlank()) {
            return;
        }
        ModConfig.ScanStats s = new ModConfig.ScanStats();
        s.name = name;
        s.shinies = num(sc, stats, "shinies");
        s.legendaries = num(sc, stats, "legendaries");
        s.medals = num(sc, stats, "medals");
        s.battlesWon = ((Number) sc.getMethod("battlesWon").invoke(stats)).longValue();
        s.towerStreak = num(sc, stats, "towerStreak");
        s.caught = ((Number) get("pokemonCaught")).intValue();
        s.seen = ((Number) get("pokemonSeen")).intValue();
        Object ids = get("medalIds");
        Object owned = get("medalOwned");
        if (ids instanceof List<?> l) {
            List<?> o = owned instanceof List<?> ol ? ol : List.of();
            List<String> got = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) {
                if (i < o.size() && Boolean.TRUE.equals(o.get(i)) && l.get(i) != null) {
                    got.add(l.get(i).toString());
                }
            }
            s.medalIds = got;
        }
        ModConfig cfg = ModConfig.get();
        // Stored again only when something changed (the caught/seen counts may come a moment later).
        ModConfig.ScanStats old = cfg.scans.get(name.toLowerCase(Locale.ROOT));
        if (old != null && same(old, s)) {
            return;
        }
        s.at = System.currentTimeMillis();
        LOG.info("[ChatUtilities] Escaneo de {}: {} shinies, {} legendarios, {} medallas, {} combates, torre {}, {}/{}",
                name, s.shinies, s.legendaries, s.medals, s.battlesWon, s.towerStreak, s.caught, s.seen);
        cfg.scans.put(name.toLowerCase(Locale.ROOT), s);
        // Only the most recent players are kept.
        if (cfg.scans.size() > 200) {
            cfg.scans.entrySet().stream().min(java.util.Comparator.comparingLong(e -> e.getValue().at))
                    .map(java.util.Map.Entry::getKey).ifPresent(cfg.scans::remove);
        }
        ModConfig.save();
        share(s);
        boolean self = name.equalsIgnoreCase(mc.player.getGameProfile().getName());
        if (selfPending && self) {
            selfPending = false;
            LOG.info("[ChatUtilities] Autoescaneo: {} shinies, {} legendarios, {} medallas, {} combates, racha {}, {}/{}",
                    s.shinies, s.legendaries, s.medals, s.battlesWon, s.towerStreak, s.caught, s.seen);
            clearState();
        }
    }

    /** Sends the numbers to the Amigos server (only the counts, never the medal list). */
    private static void share(ModConfig.ScanStats s) {
        com.google.gson.JsonObject d = new com.google.gson.JsonObject();
        d.addProperty("sh", s.shinies);
        d.addProperty("lg", s.legendaries);
        d.addProperty("md", s.medals);
        d.addProperty("bw", s.battlesWon);
        d.addProperty("tw", s.towerStreak);
        d.addProperty("ca", s.caught);
        d.addProperty("se", s.seen);
        chatutilities.core.friends.FriendsService.scanPut(s.name, d);
    }

    /** A scan shared by another mod user: kept when newer than the one stored here. */
    public static void onShared(String name, com.google.gson.JsonObject d, long at) {
        ModConfig cfg = ModConfig.get();
        String k = name.toLowerCase(Locale.ROOT);
        ModConfig.ScanStats old = cfg.scans.get(k);
        if (old != null && old.at >= at) {
            return;
        }
        ModConfig.ScanStats s = new ModConfig.ScanStats();
        s.name = name;
        s.shinies = d.has("sh") ? d.get("sh").getAsInt() : 0;
        s.legendaries = d.has("lg") ? d.get("lg").getAsInt() : 0;
        s.medals = d.has("md") ? d.get("md").getAsInt() : 0;
        s.battlesWon = d.has("bw") ? d.get("bw").getAsLong() : 0;
        s.towerStreak = d.has("tw") ? d.get("tw").getAsInt() : -1;
        s.caught = d.has("ca") ? d.get("ca").getAsInt() : 0;
        s.seen = d.has("se") ? d.get("se").getAsInt() : 0;
        if (old != null && old.medals == s.medals) {
            s.medalIds = old.medalIds;
        }
        s.at = at;
        cfg.scans.put(k, s);
        ModConfig.save();
    }

    private static boolean same(ModConfig.ScanStats a, ModConfig.ScanStats b) {
        return a.shinies == b.shinies && a.legendaries == b.legendaries && a.medals == b.medals
                && a.battlesWon == b.battlesWon && a.towerStreak == b.towerStreak && a.caught == b.caught
                && a.seen == b.seen && a.name.equals(b.name) && a.medalIds.equals(b.medalIds);
    }

    private static int num(Class<?> sc, Object o, String m) throws ReflectiveOperationException {
        return ((Number) sc.getMethod(m).invoke(o)).intValue();
    }

    /** Sends the scan request for yourself, as the Pokédex scanner does for another player. */
    private static void askSelf(MinecraftClient mc) throws ReflectiveOperationException {
        selfAsked = true;
        // A scan in progress is left alone.
        if (get("scannedTarget") != null) {
            return;
        }
        UUID me = mc.player.getUuid();
        Object packet = Class.forName(PACKET).getConstructor(UUID.class).newInstance(me);
        if (!(packet instanceof net.minecraft.network.packet.CustomPayload payload)) {
            return;
        }
        if (!net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(payload.getId())) {
            LOG.info("[ChatUtilities] Autoescaneo: el servidor no acepta el escaneo.");
            return;
        }
        // The answer is only kept for the player being scanned.
        state.getField("scannedTarget").set(null, me);
        state.getField("playerName").set(null, mc.player.getGameProfile().getName());
        state.getField("completed").set(null, false);
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload);
        selfAskedAt = System.currentTimeMillis();
        selfPending = true;
        LOG.info("[ChatUtilities] Autoescaneo pedido.");
    }

    private static void clearState() {
        try {
            Method m = state.getMethod("clear");
            m.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // nothing to undo
        }
    }
}
