package chatutilities.core.info;

import chatutilities.core.ChatUtilitiesCore.QuickKind;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Short answers of the server that become a floating notice. Every line was verified in the
 * player's logs: "Has recibido 1000$ de Ana.", "Tu equipo ha sido curado por completo",
 * "Vida restaurada.", "Reparados 7 items.", "Debes esperar 15s antes de usar /feed de nuevo.",
 * "Espera antes de volver a ejecutar un comando.", "No hay ninguna protección en tu posición.".
 */
public final class ServerReplies {
    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern PAID = Pattern.compile("^Has recibido\\s+(\\$?[\\d.,]+\\s*[$€]?[KMB]?)\\s+de\\s+([A-Za-z0-9_]{2,16})\\.?$", F);
    private static final Pattern TEAM = Pattern.compile("^Tu equipo ha sido curado(?: por completo)?\\.?$", F);
    private static final Pattern HEAL = Pattern.compile("^Vida restaurada\\.?$", F);
    private static final Pattern REPAIR = Pattern.compile("^Reparados?\\s+(\\d+)\\s+[ií]tems?\\.?$", F);
    private static final Pattern WAIT = Pattern.compile("^Debes esperar\\s+(.{1,24}?)\\s+antes de usar\\s+/([\\w:-]+).*$", F);
    private static final Pattern WAIT_ANY = Pattern.compile("^Espera antes de volver a ejecutar un comando\\.?$", F);
    private static final Pattern NO_PROT = Pattern.compile("^No hay ninguna protecci[oó]n en tu posici[oó]n\\.?$", F);

    public record Reply(QuickKind kind, String text) {
    }

    private ServerReplies() {
    }

    /** The notice for a server line (no "»" in it), or null when it is not one of these. */
    public static Reply read(String line) {
        if (line == null || line.length() > 120 || line.indexOf('»') >= 0) {
            return null;
        }
        // Some lines start with an icon of the server's own font.
        String t = line.replaceAll("§.", "").replaceFirst("^[^\\p{IsLatin}(]+", "").replaceFirst("^\\(.\\)\\s*", "").strip();
        Matcher m = PAID.matcher(t);
        if (m.matches()) {
            return new Reply(QuickKind.PAID, m.group(2) + " te pagó " + m.group(1).strip());
        }
        if (TEAM.matcher(t).matches()) {
            return new Reply(QuickKind.TEAM, "Tu equipo Pokémon está curado");
        }
        if (HEAL.matcher(t).matches()) {
            return new Reply(QuickKind.HEAL, "Vida restaurada");
        }
        m = REPAIR.matcher(t);
        if (m.matches()) {
            return new Reply(QuickKind.REPAIR, m.group(1).equals("1") ? "Reparaste 1 ítem" : "Reparaste " + m.group(1) + " ítems");
        }
        m = WAIT.matcher(t);
        if (m.matches()) {
            return new Reply(QuickKind.WAIT, "Espera " + m.group(1).replaceAll("(\\d)([a-z])", "$1 $2") + " para "
                    + what(m.group(2)));
        }
        if (WAIT_ANY.matcher(t).matches()) {
            return new Reply(QuickKind.WAIT, "Espera un momento antes de otra acción");
        }
        if (NO_PROT.matcher(t).matches()) {
            return new Reply(QuickKind.NO, "No estás en una protección");
        }
        return null;
    }

    /** The action in plain words: the mod never shows commands. */
    private static String what(String command) {
        return switch (command.toLowerCase(Locale.ROOT)) {
            case "feed" -> "comer de nuevo";
            case "heal" -> "curarte de nuevo";
            case "pokeheal", "healpokemon" -> "curar a tu equipo";
            case "repair", "fix", "repairall", "fixall" -> "reparar de nuevo";
            case "nv", "nightvision" -> "usar la visión nocturna";
            case "rtp" -> "otro viaje al azar";
            case "back" -> "volver atrás";
            default -> "hacer eso de nuevo";
        };
    }
}
