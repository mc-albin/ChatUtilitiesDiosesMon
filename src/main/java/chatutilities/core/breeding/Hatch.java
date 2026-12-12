package chatutilities.core.breeding;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.client.MinecraftClient;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Hatches every egg in the party with the server's /hatch, in one click (same logic as the PC
 * organizer mod). The server reorders the party after each egg, so positions are never computed in
 * advance: it sends "/hatch N" for the first egg, waits until an egg leaves the party and looks again.
 */
public final class Hatch {
    private static UUID current;
    private static Set<UUID> before;
    private static long sentAt;
    private static long until;
    private static final Set<UUID> failed = new HashSet<>();
    private static boolean active;
    private static final long WAIT_MS = 4000;
    private static final long PAUSE_MS = 800;
    private static final long BATCH_MS = 60000;

    private Hatch() {
    }

    static boolean isEgg(Pokemon p) {
        try {
            return p.getSpecies().getResourceIdentifier().toString().contains("daycare_egg");
        } catch (Exception e) {
            return false;
        }
    }

    /** Eggs in the party right now. */
    public static int eggsInParty() {
        return eggs().size();
    }

    public static boolean running() {
        return active;
    }

    /** Starts hatching every egg in the party; returns how many there are (0 = nothing to do). */
    public static int hatchAll() {
        if (active || !chatutilities.core.commands.ServerCommands.usable("hatch")) {
            return 0;
        }
        int n = eggsInParty();
        if (n == 0) {
            return 0;
        }
        active = true;
        current = null;
        before = null;
        failed.clear();
        until = System.currentTimeMillis() + BATCH_MS;
        return n;
    }

    private static int next(UUID[] out) {
        try {
            var slots = CobblemonClient.INSTANCE.getStorage().getParty().getSlots();
            for (int i = 0; i < slots.size(); i++) {
                Pokemon p = slots.get(i);
                if (p == null || !isEgg(p) || failed.contains(p.getUuid())) {
                    continue;
                }
                out[0] = p.getUuid();
                return i + 1;
            }
        } catch (Exception | LinkageError ignored) {
            // Cobblemon not ready
        }
        return -1;
    }

    private static Set<UUID> eggs() {
        Set<UUID> out = new HashSet<>();
        try {
            for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
                if (p != null && isEgg(p)) {
                    out.add(p.getUuid());
                }
            }
        } catch (Exception | LinkageError ignored) {
            // Cobblemon not ready
        }
        return out;
    }

    /** Every tick: one egg at a time, looking at the party again after each one. */
    public static void tick(MinecraftClient mc) {
        if (!active) {
            return;
        }
        if (mc.player == null || mc.getNetworkHandler() == null) {
            active = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (before != null) {
            Set<UUID> nowEggs = eggs();
            boolean opened = false;
            for (UUID u : before) {
                if (!nowEggs.contains(u)) {
                    opened = true;
                }
            }
            if (!opened) {
                if (now - sentAt < WAIT_MS) {
                    return;
                }
                if (current != null) {
                    failed.add(current);
                }
            }
            before = null;
            current = null;
            sentAt = now;
            return;
        }
        if (now - sentAt < PAUSE_MS) {
            return;
        }
        UUID[] u = new UUID[1];
        int pos = next(u);
        if (pos < 0 || now > until) {
            active = false;
            return;
        }
        current = u[0];
        before = eggs();
        sentAt = now;
        try {
            mc.getNetworkHandler().sendChatCommand("hatch " + pos);
        } catch (Exception e) {
            active = false;
        }
    }
}
