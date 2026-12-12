package chatutilities.core.chat;

import chatutilities.core.config.ModConfig;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Server announcements for the Servidor tab of the chat. Formats seen in the logs:
 * <ul>
 *   <li>{@code TESORO ABIERTO ► KliXEkis abrió un tesoro SAFARI y consiguió x1 Snorlax.}</li>
 *   <li>{@code TIENDA ► El jugador X acaba de COMPRAR en la tienda | 2.750 DCoins | ¡GRACIAS POR APOYARNOS!}</li>
 *   <li>{@code (⚡) USUARIO SANCIONADO} or {@code (⚡) SANCIÓN RETIRADA}, then lines
 *   {@code ▸ El usuario X fue baneado} and {@code ▸ Staff: Y / Duración: 30 días}, joined into one entry.</li>
 * </ul>
 * The kind is kept in the entry's tag: "tesoro", "tienda" or "sancion". Legendary spawns keep their
 * own type and are shown here too.
 */
public final class ServerFeed {
    public static final String TREASURE = "tesoro";
    public static final String SHOP = "tienda";
    public static final String SANCTION = "sancion";
    private static final long JOIN_MS = 1500L;

    /** A sanction waiting for its "▸" lines. */
    private static String pendingTitle;
    private static final List<String> pendingLines = new ArrayList<>();
    private static long pendingAt;

    private ServerFeed() {
    }

    /** Kind of an announcement line, or null when it is not one. */
    static String kind(String clean) {
        String t = clean.strip();
        String up = t.toUpperCase(Locale.ROOT);
        if (up.startsWith("TESORO ABIERTO")) {
            return TREASURE;
        }
        if (up.startsWith("TIENDA ►") || up.startsWith("TIENDA ") && up.contains("DCOINS")) {
            return SHOP;
        }
        return null;
    }

    private static boolean sanctionHeader(String t) {
        String up = t.toUpperCase(Locale.ROOT);
        return (up.startsWith("(⚡)") || up.startsWith("⚡")) && (up.contains("SANCIONADO") || up.contains("SANCIÓN") || up.contains("SANCION"));
    }

    /**
     * Reads one server line. Returns true when it belongs to an announcement (then {@code out}
     * receives the finished entry, maybe later, when a sanction's lines are complete).
     */
    public static synchronized boolean onLine(String clean, Text original, long now, Consumer<ChatEntry> out) {
        String t = clean.strip();
        if (pendingTitle != null) {
            if (t.startsWith("▸") && now - pendingAt < JOIN_MS) {
                pendingLines.add(t.substring(1).strip());
                return true;
            }
            flush(out);
        }
        if (sanctionHeader(t)) {
            pendingTitle = t.replaceFirst("^\\(?⚡\\)?\\s*", "").strip();
            pendingLines.clear();
            pendingAt = now;
            return true;
        }
        String k = kind(t);
        if (k == null) {
            return false;
        }
        out.accept(new ChatEntry(now, MessageType.SERVER, "", "", t, k, "", false, original));
        return true;
    }

    /** Sends a waiting sanction once its lines stopped coming. */
    public static synchronized void tick(long now, Consumer<ChatEntry> out) {
        if (pendingTitle != null && now - pendingAt >= JOIN_MS) {
            flush(out);
        }
    }

    private static void flush(Consumer<ChatEntry> out) {
        String body = pendingTitle + (pendingLines.isEmpty() ? "" : " · " + String.join(" · ", pendingLines));
        Text text = Text.literal(pendingTitle).withColor(0xFFFF6B6B)
                .append(Text.literal(pendingLines.isEmpty() ? "" : " · " + String.join(" · ", pendingLines)).withColor(0xFFE0E0E0));
        out.accept(new ChatEntry(pendingAt, MessageType.SERVER, "", "", body, SANCTION, "", false, text));
        pendingTitle = null;
        pendingLines.clear();
    }

    /** Whether the Servidor tab shows this entry, following its filters in the settings. */
    public static boolean shown(ChatEntry e) {
        ModConfig cfg = ModConfig.get();
        if (e.type() == MessageType.LEGENDARY) {
            return cfg.srvLegend;
        }
        if (e.type() != MessageType.SERVER) {
            return false;
        }
        return switch (e.tag()) {
            case TREASURE -> cfg.srvTreasure;
            case SHOP -> cfg.srvShop;
            case SANCTION -> cfg.srvSanction;
            default -> true;
        };
    }
}
