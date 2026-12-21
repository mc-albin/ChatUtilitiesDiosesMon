package chatutilities.core.chat;

import chatutilities.core.ChatUtilitiesCore;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Replies between mod users, like WhatsApp: the message itself goes to the chat as usual, with
 * nothing added. Only a fingerprint travels through the friends server: who wrote, the hash of
 * the message and the hash of the quoted one, never the text. Every mod user looks both hashes
 * up in their own chat; when they find them, the quote is shown above the message. Players
 * without the mod see the normal message.
 */
public final class Replies {
    /** The message being answered: its author and text. */
    public record Quote(String sender, String body) {
    }

    private record Meta(String from, String h, String qs, String qh, long at) {
    }

    private record Pending(ChatEntry quoted, long at) {
    }

    private static final long MATCH_MS = 60_000L;
    private static final int SEARCH = 300;

    /** Quotes found, per message; the oldest are dropped past 500. */
    private static final Map<ChatEntry, Quote> QUOTES = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ChatEntry, Quote> e) {
            return size() > 500;
        }
    };
    private static final List<Meta> METAS = new ArrayList<>();
    private static ChatEntry replyTo;
    private static Pending pending;
    private static long version;

    private Replies() {
    }

    // ---- what the panel shows ----

    public static synchronized Quote of(ChatEntry e) {
        return QUOTES.get(e);
    }

    /** Changes whenever a quote is found, so the lists redraw. */
    public static synchronized long version() {
        return version;
    }

    public static synchronized ChatEntry replyTo() {
        return replyTo;
    }

    public static synchronized void setReplyTo(ChatEntry e) {
        replyTo = e;
    }

    /** Messages with text in Privados, Clan, Alianza and the groups can be answered. */
    public static boolean canReply(ChatEntry e) {
        return e != null && !e.body().isBlank() && switch (e.type()) {
            case PRIVATE_IN, PRIVATE_OUT, CLAN -> true;
            case PLAYER -> e.peer().startsWith("grp:");
            default -> false;
        };
    }

    /** A quote that came with the message itself (group messages carry it). */
    public static synchronized void attach(ChatEntry e, String sender, String body) {
        QUOTES.put(e, new Quote(sender, body));
        version++;
    }

    /** The player sends the message typed while answering: the next own message carries the quote. */
    public static synchronized void onSend() {
        if (replyTo != null) {
            pending = new Pending(replyTo, System.currentTimeMillis());
            replyTo = null;
        }
    }

    public static String author(ChatEntry e) {
        if (e.fromMe() || e.type() == MessageType.PRIVATE_OUT) {
            return ChatUtilitiesCore.self();
        }
        return e.sender().isEmpty() ? e.peer() : e.sender();
    }

    static String hash(String body) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest(("cu-reply:" + body.strip()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d, 0, 8);
        } catch (Exception e) {
            return "";
        }
    }

    // ---- chat lines and fingerprints ----

    /** Every line added to the chat log. */
    public static void onEntry(ChatEntry e) {
        if (!canReply(e)) {
            return;
        }
        boolean mine = e.fromMe() || e.type() == MessageType.PRIVATE_OUT;
        String h = null;
        Pending p;
        synchronized (Replies.class) {
            p = pending;
            if (mine && p != null && System.currentTimeMillis() - p.at() < 15_000L) {
                pending = null;
                QUOTES.put(e, new Quote(author(p.quoted()), p.quoted().body()));
                version++;
                h = hash(e.body());
            } else {
                p = null;
            }
        }
        if (p != null && !h.isEmpty()) {
            chatutilities.core.friends.FriendsService.reply(h, author(p.quoted()), hash(p.quoted().body()));
        }
        if (!mine) {
            match();
        }
    }

    /** A fingerprint relayed by the friends server. */
    public static void onMeta(String from, String h, String qs, String qh) {
        synchronized (Replies.class) {
            METAS.add(new Meta(from, h, qs, qh, System.currentTimeMillis()));
            if (METAS.size() > 200) {
                METAS.remove(0);
            }
        }
        match();
    }

    /** Looks every waiting fingerprint up in this player's own chat. */
    private static void match() {
        long now = System.currentTimeMillis();
        List<Meta> todo;
        synchronized (Replies.class) {
            METAS.removeIf(m -> now - m.at() > MATCH_MS);
            if (METAS.isEmpty()) {
                return;
            }
            todo = new ArrayList<>(METAS);
        }
        List<ChatEntry> recent = new ArrayList<>();
        for (ChatLog.Channel ch : ChatLog.Channel.values()) {
            recent.addAll(ChatUtilitiesCore.LOG.tail(ch, SEARCH));
        }
        String self = ChatUtilitiesCore.self();
        for (Meta m : todo) {
            if (m.from().equalsIgnoreCase(self)) {
                drop(m);
                continue;
            }
            ChatEntry reply = null;
            ChatEntry quoted = null;
            for (int i = recent.size() - 1; i >= 0; i--) {
                ChatEntry e = recent.get(i);
                if (!canReply(e)) {
                    continue;
                }
                String who = author(e);
                if (reply == null && now - e.time() < MATCH_MS && who.equalsIgnoreCase(m.from())
                        && hash(e.body()).equals(m.h())) {
                    reply = e;
                } else if (quoted == null && who.equalsIgnoreCase(m.qs()) && hash(e.body()).equals(m.qh())) {
                    quoted = e;
                }
            }
            if (reply != null && quoted != null) {
                synchronized (Replies.class) {
                    QUOTES.put(reply, new Quote(author(quoted), quoted.body()));
                    version++;
                }
                drop(m);
            }
        }
    }

    private static synchronized void drop(Meta m) {
        METAS.remove(m);
    }

    public static synchronized void reset() {
        replyTo = null;
        pending = null;
        METAS.clear();
    }

    /** Most lines a quote shows; a chat message never needs more. */
    public static final int QUOTE_MAX_LINES = 8;

    /** The quoted text wrapped to the width, whole (cut only past {@link #QUOTE_MAX_LINES} lines). */
    public static java.util.List<net.minecraft.text.OrderedText> wrap(net.minecraft.client.font.TextRenderer tr,
                                                                        net.minecraft.text.Text text, int width) {
        java.util.List<net.minecraft.text.OrderedText> lines = tr.wrapLines(text, Math.max(20, width));
        if (lines.size() <= QUOTE_MAX_LINES) {
            return lines;
        }
        java.util.List<net.minecraft.text.OrderedText> out = new java.util.ArrayList<>(lines.subList(0, QUOTE_MAX_LINES - 1));
        out.add(net.minecraft.text.Text.literal("…").asOrderedText());
        return out;
    }

    /** Short one-line preview of a quoted text. */
    public static String preview(String body, int max) {
        String s = body.strip().replaceAll("\\s+", " ");
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
