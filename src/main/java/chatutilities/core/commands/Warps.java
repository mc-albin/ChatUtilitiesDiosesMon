package chatutilities.core.commands;

import chatutilities.core.config.ModConfig;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.client.MinecraftClient;

/** The server's warps: a list known beforehand until the server says which ones it has. */
public final class Warps {
    private static final List<String> KNOWN = List.of("centro", "centropokemon", "crianza", "escuela", "este",
            "gimnasios", "guarderia", "laboratorio", "metro", "norte", "oeste", "sur", "tejados", "tesoros", "torrebatalla");
    /** Names that read better written out. */
    private static final Map<String, String> LABELS = Map.of("centropokemon", "Centro Pokémon",
            "guarderia", "Guardería", "torrebatalla", "Torre Batalla");
    private static final Pattern NAME = Pattern.compile("[^\\s/\"]{1,32}");
    private static final long MIN_REFRESH_MS = 30_000L;

    private static List<String> fromServer = List.of();
    private static long askedAt;
    private static int changes;

    private Warps() {
    }

    /** Every warp that can be chosen, plus the chosen ones the server no longer lists. */
    public static List<String> names() {
        Set<String> out = new LinkedHashSet<>(fromServer.isEmpty() ? KNOWN : fromServer);
        for (String id : ModConfig.get().quickOn) {
            if (id.startsWith(QuickCommand.WARP_ID) && valid(id.substring(QuickCommand.WARP_ID.length()))) {
                out.add(id.substring(QuickCommand.WARP_ID.length()));
            }
        }
        return new ArrayList<>(out);
    }

    public static boolean valid(String name) {
        return NAME.matcher(name).matches();
    }

    /** "centropokemon" as "Centro Pokémon"; any other name with its first letter in capitals. */
    public static String label(String name) {
        String known = LABELS.get(name.toLowerCase(Locale.ROOT));
        return known != null ? known : name.isEmpty() ? name : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    /** Goes up when the server's list arrives, so an open screen knows to show it. */
    public static int changes() {
        return changes;
    }

    /** Asks the server which warps it suggests, at most twice a minute. */
    public static void fetch() {
        MinecraftClient mc = MinecraftClient.getInstance();
        var h = mc.getNetworkHandler();
        long now = System.currentTimeMillis();
        if (h == null || !ServerCommands.usable("warp") || now - askedAt < MIN_REFRESH_MS) {
            return;
        }
        askedAt = now;
        try {
            var d = h.getCommandDispatcher();
            d.getCompletionSuggestions(d.parse("warp ", h.getCommandSource())).thenAccept(sug -> mc.execute(() -> {
                List<String> out = new ArrayList<>();
                for (var x : sug.getList()) {
                    if (valid(x.getText()) && !out.contains(x.getText())) {
                        out.add(x.getText());
                    }
                }
                if (!out.isEmpty() && !out.equals(fromServer)) {
                    fromServer = out;
                    changes++;
                }
            }));
        } catch (RuntimeException e) {
            // The known list stays; asked again in a while.
        }
    }
}
