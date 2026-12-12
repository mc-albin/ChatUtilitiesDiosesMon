package chatutilities.core.info;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the answers of the server's protection commands from the chat, so the panel can show them.
 *
 * <p>Formats verified in latest.log (after cleaning colors):
 * <ul>
 * <li>{@code /p list}: "MIS PROTECCIONES", "👑 DUEÑO DE:", "👤 MIEMBRO DE:", then rows
 * "▸ POLLO2384 ┃ 7100, 65, 5981 ┃ 159x159".</li>
 * <li>{@code /p info}: lines "🌍 Nombre: POLLO2384", "📏 Tamaño: 159x159", "⏰ Creado: 22/09/2026 20:45",
 * "👑 Dueños: a, b", "⭐ Veteranos: …", "👤 Miembros: …", "📍 Ubicación: 7100, 65, 5981",
 * "📐 Bordes: (7021,5902) → (7179,6060)"; or "(!) No hay ninguna protección en tu posición."</li>
 * <li>{@code /p alias}: "(!) Has establecido el alias de la protección a Base."</li>
 * </ul>
 */
public final class Protections {
    private static final Pattern ROW = Pattern.compile(
            "^\\W*\\s*([A-Za-z0-9_\\-]{1,32})\\s*┃\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*┃\\s*(\\d+\\s*x\\s*\\d+).*$");
    private static final Pattern FIELD = Pattern.compile(
            "^\\W*\\s*(Nombre|Tama[ñn]o|Creado|Due[ñn]os|Veteranos|Miembros|Ubicaci[óo]n|Bordes)\\s*:\\s*(.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ALIAS_SET = Pattern.compile("(?i)establecido el alias de la protecci[óo]n a\\s+(.+?)\\.?$");
    private static final long WAIT_MS = 6000L;

    public record Entry(String id, boolean owner, int x, int y, int z, String size) {
    }

    /** Parsed /p info answer; {@code none} when there is no protection where you stand. */
    public record Info(String name, String size, String created, String owners, String veterans, String members,
                       String location, String borders, boolean none, long time) {
    }

    private Protections() {
    }

    /** "(!) Has sido añadido como miembro a la protección CIERVO2775 por GeraSyl." (verified in logs) */
    private static final Pattern ADDED = Pattern.compile(
            "(?i)^(?:\\(!\\)\\s*)?Has sido a[ñn]adid[oa] como miembro a la protecci[óo]n\\s+(\\S+?)\\s+por\\s+([A-Za-z0-9_]{3,16})\\.?$");
    /** "(!) Has sido ascendido a dueño en la protección ZINC2810 por ToxicWafflee." (verified in logs) */
    private static final Pattern PROMOTED = Pattern.compile(
            "(?i)^(?:\\(!\\)\\s*)?Has sido ascendid[oa] a\\s+(\\S+)\\s+en la protecci[óo]n\\s+(\\S+?)\\s+por\\s+([A-Za-z0-9_]{3,16})\\.?$");
    /** Removal: the exact line has not been seen yet, so any "Has sido eliminado/expulsado/... de la protección". */
    private static final Pattern REMOVED = Pattern.compile(
            "(?i)^(?:\\(!\\)\\s*)?Has sido (?:eliminad|expulsad|quitad|removid|sacad)[oa]\\s+(?:como miembro\\s+)?de la protecci[óo]n\\s*(\\S*?)(?:\\s+por\\s+([A-Za-z0-9_]{3,16}))?\\.?$");

    private static void membershipNotice(String line) {
        Matcher m = ADDED.matcher(line);
        if (m.matches()) {
            chatutilities.core.Notices.push(chatutilities.core.Notices.Kind.PROTECTION, "TE AGREGARON A UNA PROTECCIÓN",
                    m.group(2) + " te añadió como miembro de " + alias(m.group(1)));
            return;
        }
        m = PROMOTED.matcher(line);
        if (m.matches()) {
            chatutilities.core.Notices.push(chatutilities.core.Notices.Kind.PROTECTION, "PROTECCIÓN · ASCENSO",
                    m.group(3) + " te hizo " + m.group(1).toLowerCase(Locale.ROOT) + " en " + alias(m.group(2)));
            return;
        }
        m = REMOVED.matcher(line);
        if (m.matches()) {
            String id = m.group(1) == null ? "" : m.group(1);
            String by = m.group(2) == null ? "" : m.group(2);
            chatutilities.core.Notices.push(chatutilities.core.Notices.Kind.PROTECTION, "TE QUITARON DE UNA PROTECCIÓN",
                    (by.isEmpty() ? "Ya no eres miembro" : by + " te quitó") + (id.isEmpty() ? "" : " de " + alias(id)));
        }
    }

    private static String alias(String id) {
        String a = chatutilities.core.config.ModConfig.get().protAliases.get(id.toUpperCase(Locale.ROOT));
        return a == null || a.isBlank() ? id : a + " (" + id + ")";
    }

    private static List<Entry> list;
    private static long listAt;
    private static long listWaitUntil;
    private static boolean listReading;
    private static boolean ownerGroup;
    private static List<Entry> reading = new ArrayList<>();

    private static Info info;
    private static long infoWaitUntil;
    private static java.util.Map<String, String> infoFields = new java.util.HashMap<>();

    private static String aliasTarget;
    private static long aliasWaitUntil;
    /** Last short server answer to a protection command ("(!) …"), with its time. */
    private static String notice = "";
    private static long noticeAt;
    private static long anyWaitUntil;

    /** The list, loaded once from the config (the last one the server sent) until a new one arrives. */
    public static synchronized List<Entry> list() {
        if (list == null) {
            List<Entry> saved = new ArrayList<>();
            for (String row : chatutilities.core.config.ModConfig.get().protList) {
                String[] p = row.split("\\|");
                if (p.length == 6) {
                    try {
                        saved.add(new Entry(p[0], p[1].equals("1"), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                                Integer.parseInt(p[4]), p[5]));
                    } catch (NumberFormatException ignored) {
                        // Damaged row: skipped.
                    }
                }
            }
            if (!saved.isEmpty()) {
                list = List.copyOf(saved);
            }
        }
        return list;
    }

    /** True when something may have changed the list (a new protection, leaving one...). */
    public static synchronized boolean stale() {
        return stale;
    }

    private static boolean stale;
    private static final Pattern CHANGED = Pattern.compile(
            "(?i)(protecci[o\u00f3]n\b.*\b(cread|colocad|eliminad|borrad|transferid)|has (creado|colocado|eliminado|abandonado|salido)|"
                    + "creaste|abandonaste)");

    public static synchronized long listAt() {
        return listAt;
    }

    public static synchronized boolean listLoading(long now) {
        return now < listWaitUntil;
    }

    public static synchronized Info info() {
        return info;
    }

    public static synchronized boolean infoLoading(long now) {
        return now < infoWaitUntil;
    }

    public static synchronized String notice(long now) {
        return now - noticeAt < 8000L ? notice : "";
    }

    /** Every command the player sends, without the slash: arms the matching reader. */
    public static synchronized void onCommand(String command, long now) {
        String[] parts = command.trim().split("\\s+");
        if (parts.length < 2 || !parts[0].equalsIgnoreCase("p")) {
            return;
        }
        anyWaitUntil = now + WAIT_MS;
        switch (parts[1].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                listWaitUntil = now + WAIT_MS;
                listReading = false;
                reading = new ArrayList<>();
            }
            case "info" -> {
                infoWaitUntil = now + WAIT_MS;
                infoFields = new java.util.HashMap<>();
            }
            case "leave", "transfer" -> stale = true;
            case "alias" -> {
                // "/p alias <id> <alias>" names that protection; with one word it is the one where you stand.
                aliasTarget = parts.length >= 4 ? parts[2] : info != null && !info.none() ? info.name() : null;
                aliasWaitUntil = now + WAIT_MS;
            }
            default -> {
            }
        }
    }

    /** A system line from the server, already cleaned of formatting. */
    public static synchronized void onLine(String clean, long now) {
        String line = clean.trim();
        if (line.contains("»")) {
            return;
        }
        membershipNotice(line);
        if (now < listWaitUntil) {
            String up = line.toUpperCase(Locale.ROOT);
            if (up.startsWith("MIS PROTECCIONES")) {
                listReading = true;
                reading = new ArrayList<>();
                ownerGroup = true;
                return;
            }
            if (listReading) {
                if (up.contains("DUEÑO DE") || up.contains("DUENO DE")) {
                    ownerGroup = true;
                    return;
                }
                if (up.contains("MIEMBRO DE")) {
                    ownerGroup = false;
                    return;
                }
                Matcher m = ROW.matcher(line);
                if (m.matches()) {
                    reading.add(new Entry(m.group(1), ownerGroup, Integer.parseInt(m.group(2)),
                            Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), m.group(5).replace(" ", "")));
                    return;
                }
                finishList(now);
            }
        }
        if (now < infoWaitUntil) {
            if (line.toLowerCase(Locale.ROOT).contains("no hay ninguna protecci")) {
                info = new Info("", "", "", "", "", "", "", "", true, now);
                infoWaitUntil = 0;
                return;
            }
            Matcher m = FIELD.matcher(line);
            if (m.matches()) {
                String key = plainKey(m.group(1));
                infoFields.put(key, m.group(2).strip());
                if (key.equals("bordes")) {
                    finishInfo(now);
                }
                return;
            }
        }
        if (now < aliasWaitUntil) {
            Matcher m = ALIAS_SET.matcher(line);
            if (m.find()) {
                if (aliasTarget != null) {
                    chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
                    cfg.protAliases.put(aliasTarget.toUpperCase(Locale.ROOT), m.group(1).strip());
                    chatutilities.core.config.ModConfig.save();
                }
                aliasWaitUntil = 0;
            }
        }
        if (line.toLowerCase(Locale.ROOT).contains("protecci") && CHANGED.matcher(line).find()) {
            stale = true;
        }
        if (now < anyWaitUntil && line.startsWith("(!)")) {
            notice = line.substring(3).strip();
            noticeAt = now;
        }
    }

    private static String plainKey(String key) {
        String k = key.toLowerCase(Locale.ROOT).replace('ñ', 'n').replace('ó', 'o');
        return k;
    }

    /** Called every client tick: closes the readers once the answer stopped arriving. */
    public static synchronized void tick(long now) {
        if (listReading && now >= listWaitUntil) {
            finishList(now);
        }
        if (!infoFields.isEmpty() && infoWaitUntil != 0 && now >= infoWaitUntil) {
            finishInfo(now);
        }
    }

    private static void finishList(long now) {
        if (!reading.isEmpty()) {
            list = List.copyOf(reading);
            listAt = now;
            stale = false;
            List<String> rows = new ArrayList<>();
            for (Entry e : list) {
                rows.add(e.id() + "|" + (e.owner() ? "1" : "0") + "|" + e.x() + "|" + e.y() + "|" + e.z() + "|" + e.size());
            }
            chatutilities.core.config.ModConfig.get().protList = rows;
            chatutilities.core.config.ModConfig.save();
        }
        listReading = false;
        listWaitUntil = 0;
    }

    private static void finishInfo(long now) {
        java.util.Map<String, String> f = infoFields;
        // "Nombre: POLLO2384 (Base)": the id, then the alias in brackets when it has one.
        String name = f.getOrDefault("nombre", "");
        Matcher am = Pattern.compile("^(\\S+)\\s*\\((.+)\\)\\s*$").matcher(name);
        if (am.matches()) {
            name = am.group(1);
            chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
            String alias = am.group(2).strip();
            if (!alias.equals(cfg.protAliases.get(name.toUpperCase(Locale.ROOT)))) {
                cfg.protAliases.put(name.toUpperCase(Locale.ROOT), alias);
                chatutilities.core.config.ModConfig.save();
            }
        }
        info = new Info(name, f.getOrDefault("tamano", ""), f.getOrDefault("creado", ""),
                f.getOrDefault("duenos", ""), f.getOrDefault("veteranos", ""), f.getOrDefault("miembros", ""),
                f.getOrDefault("ubicacion", ""), f.getOrDefault("bordes", ""), false, now);
        infoFields = new java.util.HashMap<>();
        infoWaitUntil = 0;
    }

    public static synchronized void reset() {
        info = null;
        listWaitUntil = 0;
        infoWaitUntil = 0;
        listReading = false;
    }
}
