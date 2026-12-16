package chatutilities.core.chat;

import chatutilities.core.ChatUtilitiesCore;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which clan chat lines were written in the Alianza tab. The server has a single clan chat
 * ({@code /clan chat}), shared with the alliance; it cannot tell the two apart. So the mod that
 * sends a line from Alianza remembers it, and tells the other mods through the friends server
 * with a short fingerprint of the text (the text itself is not sent). A line of your own clan
 * matching a fingerprint goes to Alianza instead of Clan. Other clans' lines carry their tag
 * and were already in Alianza.
 */
public final class AllyMarks {
    /** A line arrives a moment before or after its mark. */
    private static final long MATCH_MS = 30_000L;
    private static final long KEEP_MS = 3 * 60 * 60_000L;

    private record Mark(String who, String hash, long at) {
    }

    private static final List<Mark> MARKS = new ArrayList<>();
    /** Answers already worked out, by entry object (lines are drawn every frame; records hash deeply). */
    private static final Map<ChatEntry, Boolean> CACHE = new java.util.IdentityHashMap<>();

    private AllyMarks() {
    }

    /** Fingerprint of a message: letters and digits only, so server tweaks to spaces or colours do not matter. */
    public static String hash(String body) {
        String k = java.text.Normalizer.normalize(body == null ? "" : body, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
        return Integer.toHexString(k.hashCode());
    }

    /** You sent this from the Alianza tab. */
    public static void sent(String body) {
        String h = hash(body);
        add(ChatUtilitiesCore.self(), h, System.currentTimeMillis());
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("t", "ally.mark");
        o.addProperty("h", h);
        chatutilities.core.friends.FriendsService.raw(o);
    }

    /** Another mod's mark, from the friends server. */
    public static void onRemote(String who, String h) {
        if (who == null || who.isEmpty() || h == null || h.isEmpty() || h.length() > 16) {
            return;
        }
        add(who, h, System.currentTimeMillis());
        ChatUtilitiesCore.LOG.bump();
    }

    private static synchronized void add(String who, String h, long now) {
        MARKS.add(new Mark(who.toLowerCase(Locale.ROOT), h, now));
        Iterator<Mark> it = MARKS.iterator();
        while (it.hasNext()) {
            if (now - it.next().at() > KEEP_MS) {
                it.remove();
            }
        }
        CACHE.clear();
    }

    /** True for a line of your own clan that was written in the Alianza tab. */
    public static synchronized boolean marked(ChatEntry e) {
        if (MARKS.isEmpty() || e.sender().isEmpty()) {
            return false;
        }
        Boolean known = CACHE.get(e);
        if (known != null) {
            return known;
        }
        String who = e.sender().toLowerCase(Locale.ROOT);
        String h = hash(e.body());
        boolean hit = false;
        for (Mark m : MARKS) {
            if (m.who().equals(who) && m.hash().equals(h) && Math.abs(m.at() - e.time()) < MATCH_MS) {
                hit = true;
                break;
            }
        }
        if (CACHE.size() > 6000) {
            CACHE.clear();
        }
        CACHE.put(e, hit);
        return hit;
    }
}
