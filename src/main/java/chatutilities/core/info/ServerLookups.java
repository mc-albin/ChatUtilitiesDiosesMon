package chatutilities.core.info;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the answers of /baltop and /playtime from the chat so the panel can show them.
 *
 * <p>/baltop on DiosesMon answers {@code TOP DE DINERO:}, then {@code #1 | Name: SP68.664} lines
 * and a closing note. The /playtime answer format is not known, so the plain lines that arrive
 * right after the command are kept as they are.
 */
public final class ServerLookups {
    private static final Pattern TOP_ROW = Pattern.compile("^#(\\d+)\\s*\\|\\s*([A-Za-z0-9_]{1,16})\\s*:\\s*(.+)$");
    private static final long WAIT_MS = 8000L;
    private static final long PLAYTIME_GAP_MS = 1200L;
    private static final int MAX_PLAYTIME_LINES = 8;

    public record TopRow(int rank, String name, String value) {
    }

    public record Top(String currency, int page, List<TopRow> rows, long time) {
    }

    public record Playtime(String name, List<String> lines, long time) {
    }

    private ServerLookups() {
    }

    // ---------- baltop ----------

    private static String topCurrency = "";
    private static int topPage = 1;
    private static long topWaitUntil;
    private static boolean topReading;
    private static List<TopRow> topRows = new ArrayList<>();
    private static Top lastTop;

    public static synchronized Top top() {
        return lastTop;
    }

    public static synchronized boolean topLoading(long now) {
        return now < topWaitUntil;
    }

    // ---------- playtime ----------

    private static String playName = "";
    private static long playWaitUntil;
    private static long playLastLine;
    private static List<String> playLines = new ArrayList<>();
    private static final List<Playtime> playtimes = new ArrayList<>();

    /** Newest first. */
    public static synchronized List<Playtime> playtimes() {
        return List.copyOf(playtimes);
    }

    public static synchronized boolean playtimeLoading(long now) {
        return now < playWaitUntil;
    }

    /** Every command the player sends, without the slash: arms the matching reader. */
    public static synchronized void onCommand(String command, long now) {
        String[] parts = command.trim().split("\\s+");
        String head = parts[0].toLowerCase(Locale.ROOT);
        if (head.equals("baltop") || head.equals("balancetop")) {
            topCurrency = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
            int page = 1;
            if (parts.length > 2) {
                try {
                    page = Math.max(1, Integer.parseInt(parts[2]));
                } catch (NumberFormatException ignored) {
                    // Not a page number: first page.
                }
            }
            topPage = page;
            topWaitUntil = now + WAIT_MS;
            topReading = false;
        } else if (head.equals("playtime")) {
            finishPlaytime();
            playName = parts.length > 1 ? parts[1] : "";
            playWaitUntil = now + WAIT_MS;
            playLastLine = 0;
            playLines = new ArrayList<>();
        }
    }

    /** A system line from the server, already cleaned of formatting. */
    public static synchronized void onLine(String clean, long now) {
        String line = clean.trim();
        if (now < topWaitUntil) {
            if (line.toUpperCase(Locale.ROOT).startsWith("TOP DE DINERO")) {
                topReading = true;
                topRows = new ArrayList<>();
                return;
            }
            if (topReading) {
                Matcher m = TOP_ROW.matcher(line);
                if (m.matches()) {
                    topRows.add(new TopRow(Integer.parseInt(m.group(1)), m.group(2), m.group(3).trim()));
                    return;
                }
                // Closing note or anything else: the list is complete.
                lastTop = new Top(topCurrency, topPage, List.copyOf(topRows), now);
                topReading = false;
                topWaitUntil = 0;
            }
        }
        if (now < playWaitUntil && !line.isEmpty() && looksLikeServerReply(line)) {
            playLines.add(line);
            playLastLine = now;
            if (playLines.size() >= MAX_PLAYTIME_LINES) {
                finishPlaytime();
            }
        }
    }

    /** Called every client tick: closes the readers once the answer stopped arriving. */
    public static synchronized void tick(long now) {
        if (topReading && !topRows.isEmpty() && now >= topWaitUntil) {
            lastTop = new Top(topCurrency, topPage, List.copyOf(topRows), now);
            topReading = false;
        }
        if (!playLines.isEmpty() && now - playLastLine > PLAYTIME_GAP_MS) {
            finishPlaytime();
        } else if (playLines.isEmpty() && playWaitUntil != 0 && now >= playWaitUntil) {
            playWaitUntil = 0;
        }
    }

    private static void finishPlaytime() {
        if (playLines.isEmpty()) {
            return;
        }
        String name = playName;
        playtimes.removeIf(p -> p.name().equalsIgnoreCase(name));
        playtimes.add(0, new Playtime(name, List.copyOf(playLines), System.currentTimeMillis()));
        while (playtimes.size() > 8) {
            playtimes.remove(playtimes.size() - 1);
        }
        playLines = new ArrayList<>();
        playWaitUntil = 0;
    }

    /** Player chat has "»"; broadcasts start with known words. Everything else may be the reply. */
    private static boolean looksLikeServerReply(String line) {
        if (line.contains("»")) {
            return false;
        }
        String up = line.toUpperCase(Locale.ROOT);
        return !up.startsWith("TIENDA") && !up.contains("POKÉMON LEGENDARIO") && !up.startsWith("[");
    }
}
