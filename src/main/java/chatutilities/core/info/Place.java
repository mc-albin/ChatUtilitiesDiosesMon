package chatutilities.core.info;

import chatutilities.core.config.ModConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where you are in the network, from the server's scoreboard: in a lobby it has a line
 * {@code Lobby: #2}. There are several lobbies, so any number counts. Anything that cannot be read
 * is treated as not being in a lobby, so no notice is lost.
 */
public final class Place {
    private static final Pattern LOBBY = Pattern.compile("\\blobby\\s*:?\\s*#?\\s*(\\d{1,4})\\b", Pattern.CASE_INSENSITIVE);
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("ChatUtilities-Mundo");
    private static final long EVERY_MS = 1_000L;
    private static long lastAt;
    private static Object world;
    private static long since;
    private static volatile int lobby;
    /** Scoreboard shapes already written to the log (digits as #), to learn what each world shows. */
    private static final Set<String> logged = new HashSet<>();

    private Place() {
    }

    /** Number of the lobby you are in, or 0 outside. */
    public static int lobby() {
        return lobby;
    }

    /** True while notices stay off the screen: in a lobby, with that setting on. */
    public static boolean quiet() {
        return lobby > 0 && ModConfig.get().lobbyQuiet;
    }

    /** Lobby number said by the scoreboard lines, or 0. */
    static int read(List<String> lines) {
        for (String l : lines) {
            Matcher m = LOBBY.matcher(l);
            if (m.find()) {
                return Math.max(1, Integer.parseInt(m.group(1)));
            }
        }
        return 0;
    }

    public static void tick(long now) {
        if (now - lastAt < EVERY_MS) {
            return;
        }
        lastAt = now;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) {
            lobby = 0;
            return;
        }
        List<String> lines = lines(mc.world.getScoreboard());
        if (mc.world != world) {
            world = mc.world;
            since = now;
        }
        lobby = read(lines);
        if (now - since > 5_000L && !lines.isEmpty() && logged.size() < 12) {
            // Only the words, without numbers: money, dates and coordinates are not needed.
            StringBuilder b = new StringBuilder(mc.world.getRegistryKey().getValue().toString().replaceAll("\\d+", "#"));
            String me = mc.player.getGameProfile().getName();
            for (String l : lines) {
                String t = l.replace(me, "<yo>").replaceAll("\\d+", "#").strip();
                if (!t.isEmpty()) {
                    b.append(" / ").append(t);
                }
            }
            if (logged.add(b.toString())) {
                LOG.info("Marcador: {}", b);
            }
        }
    }

    /** The sidebar's lines as plain text; empty when there is none. */
    static List<String> lines(Scoreboard sb) {
        List<String> out = new ArrayList<>();
        try {
            ScoreboardObjective obj = sb.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
            if (obj == null) {
                return out;
            }
            for (ScoreboardEntry e : sb.getScoreboardEntries(obj)) {
                if (e.hidden()) {
                    continue;
                }
                Team team = sb.getScoreHolderTeam(e.owner());
                String line = Formatting.strip(Team.decorateName(team, e.name()).getString());
                if (line != null) {
                    out.add(line);
                }
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }
}
