package chatutilities.core.commands;

import chatutilities.core.config.ModConfig;

/**
 * One-click server commands of the panel. Each one can be turned off in the settings, and a
 * command the server does not offer (missing from its command tree) is hidden automatically.
 */
public enum QuickCommand {
    POKEHEAL("pokeheal", "pokeheal", "Curar Pokémon"),
    FEED("feed", "feed", "Comer"),
    REPAIR("repair", "repair all", "Reparar todo"),
    AFK("afk", "afk", "Modo AFK"),
    PC("pc", "pc", "Abrir PC"),
    GUARDERIA("guarderia", "guarderia", "Guardería"),
    HEAL("heal", "heal", "Curarme"),
    BACK("back", "back", "Volver atrás"),
    BAYAS("bayas", "bayas", "Abrir bayas"),
    HATCH("hatch", "hatch", "Eclosionar"),
    GTS("gts", "gts", "Abrir GTS"),
    PV("pv", "pv", "Mochila"),
    ENDERCHEST("enderchest", "enderchest", "Cofre ender"),
    DEXREWARDS("dexrewards", "dexrewards", "Recompensas Pokédex"),
    CRIANZA("crianza", "crianza", "Crianza"),
    SIT("sit", "sit", "Sentarse"),
    /** Accepts the newest incoming TP request; shown only while one is waiting. */
    TPACCEPT("tpaccept", "tpaccept", "Aceptar TP");

    public final String id;
    public final String command;
    public final String label;

    QuickCommand(String id, String command, String label) {
        this.id = id;
        this.command = command;
        this.label = label;
    }

    /** First word of the command, as it appears in the server's command tree. */
    public String literal() {
        return command.split(" ", 2)[0];
    }

    public boolean enabled() {
        return !ModConfig.get().quickOff.contains(id);
    }

    public void setEnabled(boolean on) {
        ModConfig cfg = ModConfig.get();
        cfg.quickOff.remove(id);
        if (!on) {
            cfg.quickOff.add(id);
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
