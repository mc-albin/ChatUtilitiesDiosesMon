package chatutilities.core.friends;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which players are connected with the mod right now. The friends server sends the whole list
 * once per connection (from its open connections, nothing stored) and then pushes who comes and
 * goes; the list is asked again every 30 minutes just in case.
 */
public final class ModPresence {
    private static final long ASK_MS = 20_000L;
    private static final long ALL_MS = 30 * 60_000L;
    /** Answers about single names (Privados, failed shares); cleared by every full list. */
    private static final Map<String, Boolean> ON = new HashMap<>();
    /** Last full list, lower case. */
    private static final Set<String> ALL = new HashSet<>();
    private static boolean full;
    private static long lastAsk;
    private static long lastAll;
    private static long version;

    private ModPresence() {
    }

    /** True or false when known, null while unknown. */
    public static synchronized Boolean of(String name) {
        if (name == null) {
            return null;
        }
        String k = name.toLowerCase(Locale.ROOT);
        Boolean b = ON.get(k);
        if (b != null) {
            return b;
        }
        return full ? ALL.contains(k) : null;
    }

    private static final net.minecraft.util.Identifier FONT = net.minecraft.util.Identifier.of("chatutilitiesdiosesmon", "mod");

    /** The same text with the mod's icon (a glyph of the mod's own font) at its end. */
    public static net.minecraft.text.Text withMark(net.minecraft.text.Text text) {
        return text.copy().append(net.minecraft.text.Text.literal(" ").setStyle(net.minecraft.text.Style.EMPTY))
                .append(net.minecraft.text.Text.literal("\uE000").setStyle(net.minecraft.text.Style.EMPTY.withFont(FONT)
                        .withColor(0xFFFFFF)));
    }

    /** One player came or went (pushed by the server). */
    public static synchronized void change(String name, boolean on) {
        if (!full || name == null) {
            return;
        }
        String k = name.toLowerCase(java.util.Locale.ROOT);
        boolean changed = on ? ALL.add(k) : ALL.remove(k);
        ON.remove(k);
        if (changed) {
            version++;
        }
    }

    /** True only when that player is known to be connected with the mod. */
    public static boolean has(String name) {
        return Boolean.TRUE.equals(of(name));
    }

    public static synchronized long version() {
        return version;
    }

    public static synchronized void set(String name, boolean on) {
        Boolean old = ON.put(name.toLowerCase(Locale.ROOT), on);
        if (old == null || old != on) {
            version++;
        }
    }

    /** The full list from the server. */
    public static synchronized void setAll(Collection<String> names) {
        Set<String> next = new HashSet<>();
        for (String n : names) {
            next.add(n.toLowerCase(Locale.ROOT));
        }
        if (!full || !next.equals(ALL) || !ON.isEmpty()) {
            version++;
        }
        ALL.clear();
        ALL.addAll(next);
        ON.clear();
        full = true;
    }

    /** Every client tick: asks for the full list when there is none or it is old. */
    public static void tick(boolean inWorld) {
        if (!inWorld) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (ModPresence.class) {
            if (now - lastAll < ALL_MS) {
                return;
            }
            lastAll = now;
        }
        FriendsService.mods();
    }

    /** Asks for these names when the last answer is old enough (only when no full list came). */
    public static void ask(Collection<String> names) {
        long now = System.currentTimeMillis();
        List<String> list = new ArrayList<>();
        synchronized (ModPresence.class) {
            if (full || now - lastAsk < ASK_MS) {
                return;
            }
            lastAsk = now;
        }
        for (String n : names) {
            if (n.matches("[A-Za-z0-9_]{3,16}") && list.size() < 40) {
                list.add(n);
            }
        }
        if (!list.isEmpty()) {
            FriendsService.who(list);
        }
    }

    /** Connected again: ask for the list right away. */
    public static synchronized void soon() {
        lastAll = 0;
    }

    public static synchronized void reset() {
        ON.clear();
        ALL.clear();
        full = false;
        lastAsk = 0;
        lastAll = 0;
        version++;
    }
}
