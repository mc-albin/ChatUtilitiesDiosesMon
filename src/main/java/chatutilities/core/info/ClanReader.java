package chatutilities.core.info;

import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.Formatting;

import java.util.Locale;

/** Your clan as the server's scoreboard shows it ("CLAN: Name"); "" when it is not there. */
public final class ClanReader {
    private ClanReader() {
    }

    public static String current() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.world == null) {
                return "";
            }
            Scoreboard sb = mc.world.getScoreboard();
            ScoreboardObjective obj = sb.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
            if (obj == null) {
                return "";
            }
            for (ScoreboardEntry e : sb.getScoreboardEntries(obj)) {
                if (e.hidden()) {
                    continue;
                }
                Team team = sb.getScoreHolderTeam(e.owner());
                String line = Formatting.strip(Team.decorateName(team, e.name()).getString());
                if (line == null) {
                    continue;
                }
                int i = line.toUpperCase(Locale.ROOT).indexOf("CLAN:");
                if (i < 0) {
                    continue;
                }
                String clan = line.substring(i + 5).replaceAll("[^\\p{L}\\p{N}_ ]", "").strip();
                String low = clan.toLowerCase(Locale.ROOT);
                if (low.isEmpty() || low.equals("ninguno") || low.equals("ninguna") || low.startsWith("sin ")
                        || low.equals("no") || low.equals("none")) {
                    return "";
                }
                return clan.length() > 24 ? clan.substring(0, 24) : clan;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // no scoreboard data
        }
        return "";
    }
}
