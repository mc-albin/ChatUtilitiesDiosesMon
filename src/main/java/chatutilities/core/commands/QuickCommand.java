package chatutilities.core.commands;

import chatutilities.core.config.ModConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One-click server commands of the panel. Each one can be turned off in the settings, and a
 * command the server does not offer (missing from its command tree) is hidden automatically.
 */
public final class QuickCommand {
    private static final List<QuickCommand> FIXED = new ArrayList<>();
    private static final Map<String, QuickCommand> WARPS = new HashMap<>();
    /** Start of the ids of the warps ("warp:centro"). */
    public static final String WARP_ID = "warp:";

    public static final QuickCommand POKEHEAL = fixed("pokeheal", "pokeheal", "Curar Pokémon");
    public static final QuickCommand FEED = fixed("feed", "feed", "Comer");
    public static final QuickCommand REPAIR = fixed("repair", "repair all", "Reparar todo");
    public static final QuickCommand AFK = fixed("afk", "afk", "Modo AFK");
    public static final QuickCommand PC = fixed("pc", "pc", "Abrir PC");
    public static final QuickCommand GUARDERIA = fixed("guarderia", "guarderia", "Guardería");
    public static final QuickCommand HEAL = fixed("heal", "heal", "Curarme");
    public static final QuickCommand BACK = fixed("back", "back", "Volver atrás");
    public static final QuickCommand BAYAS = fixed("bayas", "bayas", "Abrir bayas");
    public static final QuickCommand HATCH = fixed("hatch", "hatch", "Eclosionar");
    public static final QuickCommand GTS = fixed("gts", "gts", "Abrir GTS");
    public static final QuickCommand PV = fixed("pv", "pv", "Mochila");
    public static final QuickCommand ENDERCHEST = fixed("enderchest", "enderchest", "Cofre ender");
    public static final QuickCommand DEXREWARDS = fixed("dexrewards", "dexrewards", "Recompensas Pokédex");
    public static final QuickCommand CRIANZA = fixed("crianza", "crianza", "Crianza");
    public static final QuickCommand SIT = fixed("sit", "sit", "Sentarse");
    // From here on they start turned off: the player adds the ones they use in the settings.
    public static final QuickCommand SPAWN = fixed("spawn", "spawn", "Ir al spawn", true);
    public static final QuickCommand RTP_CASAS = fixed("rtp:casas", "rtp casas", "TP aleatorio: Casas", true);
    public static final QuickCommand RTP_CONSTRUCCIONES = fixed("rtp:construcciones", "rtp construcciones", "TP aleatorio: Construcciones", true);
    public static final QuickCommand RTP_EXPLORAR = fixed("rtp:explorar", "rtp explorar", "TP aleatorio: Explorar", true);
    public static final QuickCommand CLAN = fixed("clan", "clan", "Menú del clan", true);
    public static final QuickCommand GIMNASIOS = fixed("gimnasios", "gimnasios", "Gimnasios", true);
    public static final QuickCommand GYMSALIR = fixed("gymsalir", "gymsalir", "Salir del gimnasio", true);
    public static final QuickCommand TORRESALIR = fixed("torresalir", "torresalir", "Salir de la torre", true);
    public static final QuickCommand REY = fixed("rey", "rey", "Rey de la Pista", true);
    public static final QuickCommand PVP = fixed("pvp", "pvp", "PvP", true);
    public static final QuickCommand TESOROS = fixed("tesoros", "tesoros", "Tesoros", true);
    public static final QuickCommand MEDALLERO = fixed("medallero", "medallero", "Medallero", true);
    public static final QuickCommand KIT = fixed("kit", "kit", "Kit diario", true);
    public static final QuickCommand KITS = fixed("kits", "kits", "Kits", true);
    public static final QuickCommand SHOP = fixed("shop", "shop", "Tienda", true);
    public static final QuickCommand HAT = fixed("hat", "hat", "Usar de sombrero", true);
    public static final QuickCommand NV = fixed("nv", "nv", "Visión nocturna", true);
    /** Accepts the newest incoming TP request; shown only while one is waiting. */
    public static final QuickCommand TPACCEPT = fixed("tpaccept", "tpaccept", "Aceptar TP");

    public final String id;
    public final String command;
    public final String label;

    /** Starts turned off. */
    private final boolean extra;

    private QuickCommand(String id, String command, String label, boolean extra) {
        this.id = id;
        this.command = command;
        this.label = label;
        this.extra = extra;
    }

    private static QuickCommand fixed(String id, String command, String label) {
        return fixed(id, command, label, false);
    }

    private static QuickCommand fixed(String id, String command, String label, boolean extra) {
        QuickCommand q = new QuickCommand(id, command, label, extra);
        FIXED.add(q);
        return q;
    }

    /** The command that goes to one warp; the same object every time. */
    public static QuickCommand warp(String name) {
        return WARPS.computeIfAbsent(name, n -> new QuickCommand(WARP_ID + n, "warp " + n, "Warp: " + Warps.label(n), true));
    }

    /** All of them except the warps. */
    public static List<QuickCommand> fixed() {
        return List.copyOf(FIXED);
    }

    public static List<QuickCommand> warps() {
        List<QuickCommand> out = new ArrayList<>();
        for (String name : Warps.names()) {
            out.add(warp(name));
        }
        return out;
    }

    /** All of them, the warps last. */
    public static List<QuickCommand> values() {
        List<QuickCommand> out = new ArrayList<>(FIXED);
        out.addAll(warps());
        return out;
    }

    public boolean isWarp() {
        return id.startsWith(WARP_ID);
    }

    public boolean isRtp() {
        return id.startsWith("rtp:");
    }

    /** The label without its group: "Casas", "Centro Pokémon". */
    public String shortLabel() {
        return isWarp() || isRtp() ? label.substring(label.indexOf(": ") + 2) : label;
    }

    /** First word of the command, as it appears in the server's command tree. */
    public String literal() {
        return command.split(" ", 2)[0];
    }

    public boolean enabled() {
        return extra ? ModConfig.get().quickOn.contains(id) : !ModConfig.get().quickOff.contains(id);
    }

    public void setEnabled(boolean on) {
        ModConfig cfg = ModConfig.get();
        // Each list holds the ones that differ from how they start.
        List<String> changed = extra ? cfg.quickOn : cfg.quickOff;
        changed.remove(id);
        if (on == extra) {
            changed.add(id);
        }
    }

    /** Turned on and not missing on the server. */
    public boolean shown() {
        if (this == TPACCEPT && chatutilities.core.ChatUtilitiesCore.TELEPORTS.pending().isEmpty()) {
            return false;
        }
        return enabled() && ServerCommands.support(literal()) != ServerCommands.Support.NO;
    }
}
