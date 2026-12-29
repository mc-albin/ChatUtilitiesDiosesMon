package chatutilities.ui.widget;

import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.MessageType;
import chatutilities.core.players.PlayerHeads;
import chatutilities.ui.Theme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Private conversation drawn as chat bubbles: received messages on the left with the player's
 * head, your messages on the right in gold. Bottom-anchored, scrolls by pixels. A centred label
 * ("Hoy", "Ayer", "Lunes", "3 de diciembre") opens each day, like WhatsApp.
 */
public class BubbleListView {
    private static final int LINE = 10;
    private static final int PAD = 4;
    private static final int GAP = 4;
    private static final int HEAD = 8;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final java.util.Locale ES = new java.util.Locale("es");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d 'de' MMMM", ES);
    private static final DateTimeFormatter DATE_YEAR = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", ES);
    /** Height of the day label above the first message of a day. */
    private static final int DAY_H = 18;

    /** {@code day}: label of the day this bubble opens, or "" when it is not the first of its day. */
    private record Bubble(ChatEntry entry, boolean mine, String peer, List<OrderedText> lines, int width, String time,
                          int height, chatutilities.core.chat.Replies.Quote quote, List<OrderedText> quoteText,
                          chatutilities.core.pokemon.PokeCard card, net.minecraft.item.ItemStack item, String day,
                          String gif, int gifW, int gifH) {
        boolean shared() {
            return card != null || item != null || gif != null;
        }
    }

    /** Place of a GIF that is not shown yet (loading, waiting for a click, failed). */
    private static final int GIF_PH_W = 120;
    private static final int GIF_PH_H = 34;
    private static final int GIF_WAIT_H = 90;

    /** Quote plate: the name line and every line of the quoted text, or the GIF in small. */
    private static int quoteH(chatutilities.core.chat.Replies.Quote q, List<OrderedText> lines) {
        return q.gif() != null ? 14 + QUOTE_GIF_H + 2 : 13 + Math.max(1, lines.size()) * 9;
    }

    /** Room of an answered GIF in its quote. */
    public static final int QUOTE_GIF_W = 56;
    public static final int QUOTE_GIF_H = 30;

    /** An answered GIF in small, at the left of its room. */
    public static void drawQuoteGif(DrawContext c, TextRenderer tr, String url, int gx, int gy) {
        int[] s = gifSize(url);
        int gw = Math.max(24, Math.min(QUOTE_GIF_W, Math.round(s[0] * (float) QUOTE_GIF_H / Math.max(1, s[1]))));
        drawGif(c, tr, url, gx, gy, gw, QUOTE_GIF_H, false);
    }
    private static final int CARD_W = 150;
    private static final int CARD_H = 30;
    /** Cards drawn in the last frame: x, y, w, h, and their message. */
    private final List<int[]> cardRects = new ArrayList<>();
    private final List<ChatEntry> cardEntries = new ArrayList<>();
    /** "↩" button of the hovered bubble: x, y, w, h, and its entry. */
    private int[] replyBtn;
    private ChatEntry replyEntry;
    /** Message row under the mouse in the last frame. */
    private ChatEntry hoverEntry;

    private int x;
    private int y;
    private int w;
    private int h;
    private int scroll;
    private long cacheKey = Long.MIN_VALUE;
    private int cacheWidth = -1;
    private List<Bubble> bubbles = List.of();
    private int total;
    private String emptyText = "";

    /** Real bounds; x, y, w, h are the list's own ones while the chat text size is not 1. */
    private int rx;
    private int ry;
    private int rw;
    private int rh;
    private float sc = 1f;

    public void setBounds(int x, int y, int w, int h) {
        this.x = this.rx = x;
        this.y = this.ry = y;
        this.w = this.rw = w;
        this.h = this.rh = h;
        sc = 1f;
    }

    private double lx(double mx) {
        return sc == 1f ? mx : (mx - rx) / sc;
    }

    private double ly(double my) {
        return sc == 1f ? my : (my - ry) / sc;
    }

    public void setEmptyText(String text) {
        this.emptyText = text == null ? "" : text;
    }

    public void toBottom() {
        scroll = 0;
    }

    public void invalidate() {
        cacheKey = Long.MIN_VALUE;
    }

    private int mouseX = Integer.MIN_VALUE;
    private int mouseY = Integer.MIN_VALUE;

    public void render(DrawContext c, TextRenderer tr, long key, List<ChatEntry> entries, int mx, int my) {
        mouseX = mx;
        mouseY = my;
        render(c, tr, key, entries);
    }

    public void render(DrawContext c, TextRenderer tr, long key, List<ChatEntry> entries) {
        float s = chatutilities.core.config.ModConfig.get().chatTextScale;
        sc = s;
        if (s == 1f) {
            x = rx;
            y = ry;
            w = rw;
            h = rh;
            renderInner(c, tr, key, entries);
            return;
        }
        x = 0;
        y = 0;
        w = Math.round(rw / s);
        h = Math.round(rh / s);
        int realX = mouseX;
        int realY = mouseY;
        mouseX = realX == Integer.MIN_VALUE ? realX : (int) Math.floor((realX - rx) / s);
        mouseY = realY == Integer.MIN_VALUE ? realY : (int) Math.floor((realY - ry) / s);
        c.getMatrices().push();
        c.getMatrices().translate(rx, ry, 0);
        c.getMatrices().scale(s, s, 1f);
        try {
            renderInner(c, tr, key * 31 + Float.floatToIntBits(s), entries);
        } finally {
            c.getMatrices().pop();
            mouseX = realX;
            mouseY = realY;
        }
    }

    private void renderInner(DrawContext c, TextRenderer tr, long key, List<ChatEntry> entries) {
        // Room left for the time beside the bubble, so it is never cut on narrow panels.
        int timeRoom = tr.getWidth("00:00") + 10;
        int maxText = Math.max(40, Math.min((int) (w * 0.68f), w - timeRoom - 6) - PAD * 2);
        key = key * 1_000_003L + chatutilities.core.chat.Replies.version();
        key = key * 1_000_003L + chatutilities.core.pokemon.PokeShares.version();
        key = key * 1_000_003L + chatutilities.core.gif.Gifs.version();
        // "Hoy" becomes "Ayer" at midnight.
        key = key * 1_000_003L + LocalDate.now().toEpochDay();
        if (key != cacheKey || w != cacheWidth) {
            List<Bubble> out = new ArrayList<>();
            int sum = 0;
            LocalDate today = LocalDate.now();
            LocalDate lastDay = null;
            for (ChatEntry e : entries) {
                boolean mine = e.type() == MessageType.PRIVATE_OUT;
                chatutilities.core.pokemon.PokeCard card = chatutilities.core.pokemon.PokeShares.of(e);
                net.minecraft.item.ItemStack item = card == null ? chatutilities.core.pokemon.PokeShares.itemOf(e) : null;
                String gif = card == null && item == null ? chatutilities.core.pokemon.PokeShares.gifOf(e) : null;
                int[] gs = gif == null ? null : gifSize(gif);
                boolean shared = card != null || item != null || gif != null;
                List<OrderedText> lines = shared ? List.of() : tr.wrapLines(Text.literal(e.body()), maxText);
                int lw = gs != null ? Math.min(gs[0], maxText) : shared ? Math.min(CARD_W, maxText) : 0;
                for (OrderedText l : lines) {
                    lw = Math.max(lw, tr.getWidth(l));
                }
                Instant at = Instant.ofEpochMilli(e.time());
                LocalDate date = at.atZone(ZoneId.systemDefault()).toLocalDate();
                String day = date.equals(lastDay) ? "" : dayLabel(date, today);
                lastDay = date;
                String time = TIME.format(at);
                int bh = gs != null ? gs[1] + PAD * 2 : shared ? CARD_H + PAD * 2 : lines.size() * LINE + PAD * 2 - 1;
                chatutilities.core.chat.Replies.Quote q = chatutilities.core.chat.Replies.of(e);
                List<OrderedText> qt = List.of();
                if (q != null) {
                    qt = q.gif() != null ? List.of() : chatutilities.core.chat.Replies.wrap(tr,
                            Text.literal(chatutilities.core.chat.Replies.preview(q.body(), 1000)), maxText - 8);
                    int qw = Math.max(tr.getWidth(q.sender()), q.gif() != null ? QUOTE_GIF_W : 0);
                    for (OrderedText l : qt) {
                        qw = Math.max(qw, tr.getWidth(l));
                    }
                    lw = Math.max(lw, qw + 8);
                    bh += quoteH(q, qt) + 2;
                }
                out.add(new Bubble(e, mine, e.peer(), lines, lw + PAD * 2, time, bh, q, qt, card, item, day, gif,
                        gs == null ? 0 : gs[0], gs == null ? 0 : gs[1]));
                sum += bh + GAP + (day.isEmpty() ? 0 : DAY_H);
            }
            bubbles = out;
            total = sum;
            cacheKey = key;
            cacheWidth = w;
        }
        if (bubbles.isEmpty()) {
            if (!emptyText.isEmpty()) {
                c.drawText(tr, tr.trimToWidth(emptyText, w - 8), x + 4, y + 4, Theme.MUTED, false);
            }
            return;
        }
        int max = Math.max(0, total - h + 4);
        scroll = Math.max(0, Math.min(scroll, max));
        Theme.scissor(c, rx, ry, rx + rw, ry + rh);
        replyBtn = null;
        replyEntry = null;
        hoverEntry = null;
        cardRects.clear();
        saveRects.clear();
        saveUrls.clear();
        cardEntries.clear();
        int by = y + h - 2 + scroll;
        for (int i = bubbles.size() - 1; i >= 0; i--) {
            Bubble b = bubbles.get(i);
            by -= b.height();
            if (by + b.height() < y) {
                break;
            }
            if (by <= y + h) {
                drawBubble(c, tr, b, by);
            }
            if (!b.day().isEmpty()) {
                by -= DAY_H;
                if (by <= y + h && by + DAY_H >= y) {
                    drawDay(c, tr, b.day(), by);
                }
            }
            by -= GAP;
        }
        c.disableScissor();
        if (max > 0) {
            int thumb = Math.max(10, h * h / Math.max(h, total));
            int pos = (int) ((long) (h - thumb) * (max - scroll) / max);
            Theme.round(c, x + w - 2, y + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        jump = scroll > 0 ? JumpButton.draw(c, tr, x + w - 6, y + h - 4, "") : null;
    }

    private int[] jump;

    /** "Hoy", "Ayer", the weekday within the last week, otherwise "3 de diciembre" (with the year if not this one). */
    private static String dayLabel(LocalDate d, LocalDate today) {
        long ago = java.time.temporal.ChronoUnit.DAYS.between(d, today);
        if (ago == 0) {
            return "Hoy";
        }
        if (ago == 1) {
            return "Ayer";
        }
        if (ago > 1 && ago < 7) {
            String w = d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, ES);
            return Character.toUpperCase(w.charAt(0)) + w.substring(1);
        }
        return (d.getYear() == today.getYear() ? DATE : DATE_YEAR).format(d);
    }

    /** Day label: a small pill in the middle with a thin line on each side. */
    private void drawDay(DrawContext c, TextRenderer tr, String label, int top) {
        int tw = tr.getWidth(label);
        int pw = tw + 12;
        int px = x + (w - pw) / 2;
        int py = top + 3;
        int mid = py + 6;
        int line = Theme.withAlpha(Theme.BORDER_STRONG, 0xA0);
        c.fill(x + 10, mid, px - 6, mid + 1, line);
        c.fill(px + pw + 6, mid, x + w - 10, mid + 1, line);
        Theme.box(c, px, py, pw, 13, 6, Theme.withAlpha(Theme.BASE, 0xE0), Theme.withAlpha(Theme.BORDER_STRONG, 0xC0));
        c.drawText(tr, label, px + 6, py + 3, Theme.DIM, false);
    }

    /** Click on the "↓ Bajar" button: back to the newest message. */
    public boolean clickJump(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        if (jump == null || mx < jump[0] || mx >= jump[0] + jump[2] || my < jump[1] || my >= jump[1] + jump[3]) {
            return false;
        }
        toBottom();
        return true;
    }

    private void drawBubble(DrawContext c, TextRenderer tr, Bubble b, int by) {
        int timeW = tr.getWidth(b.time());
        int bx = b.mine() ? x + w - 8 - b.width() : x + 4 + HEAD + 3;
        // The whole row counts, so the mouse can reach the "↩" beside the time without losing it.
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= by && mouseY < by + b.height()
                && mouseY >= y && mouseY < y + h;
        if (hover) {
            hoverEntry = b.entry();
        }
        if (b.mine()) {
            Theme.box(c, bx, by, b.width(), b.height(), Theme.R_CARD, Theme.withAlpha(Theme.ACCENT, 0x40),
                    Theme.withAlpha(Theme.ACCENT, hover ? 0xD0 : 0x99));
            c.drawText(tr, b.time(), bx - 4 - timeW, by + b.height() - 9, Theme.FAINT, false);
        } else {
            PlayerSkinDrawer.draw(c, PlayerHeads.get(b.peer()), x + 2, by + 2, HEAD);
            Theme.box(c, bx, by, b.width(), b.height(), Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xD0),
                    hover ? Theme.withAlpha(Theme.ACCENT, 0x99) : Theme.BORDER_STRONG);
            c.drawText(tr, b.time(), bx + b.width() + 4, by + b.height() - 9, Theme.FAINT, false);
        }
        int ty = by + PAD;
        if (b.quote() != null) {
            // The answered message, inside the bubble like WhatsApp: a darker plate with a gold bar.
            int qw = b.width() - PAD * 2;
            int qh = quoteH(b.quote(), b.quoteText());
            Theme.round(c, bx + PAD, ty, qw, qh, 3, Theme.withAlpha(0x000000, 0x55));
            c.fill(bx + PAD, ty, bx + PAD + 2, ty + qh, Theme.ACCENT);
            c.drawText(tr, b.quote().sender(), bx + PAD + 5, ty + 2, Theme.ACCENT, false);
            if (b.quote().gif() != null) {
                drawQuoteGif(c, tr, b.quote().gif(), bx + PAD + 5, ty + 13);
            }
            int ql = ty + 12;
            for (OrderedText l : b.quoteText()) {
                c.drawText(tr, l, bx + PAD + 5, ql, Theme.MUTED, false);
                ql += 9;
            }
            ty += qh + 2;
        }
        if (b.gif() != null) {
            int gw = b.width() - PAD * 2;
            drawGif(c, tr, b.gif(), bx + PAD, ty, gw, b.gifH(), b.mine());
            cardRects.add(new int[]{bx + PAD, ty, gw, b.gifH()});
            cardEntries.add(b.entry());
            int sx = b.mine() ? bx - 4 - SAVE : bx + b.width() + 4;
            int sy = ty + b.gifH() / 2 - SAVE / 2;
            boolean sh = mouseX >= sx && mouseX < sx + SAVE && mouseY >= sy && mouseY < sy + SAVE && mouseY >= y && mouseY < y + h;
            drawSave(c, sx, sy, b.gif(), sh);
            saveRects.add(new int[]{sx, sy});
            saveUrls.add(b.gif());
        } else if (b.card() != null) {
            drawCard(c, tr, b, bx + PAD, ty, b.width() - PAD * 2);
        } else if (b.item() != null) {
            int cw = b.width() - PAD * 2;
            boolean ih = mouseX >= bx + PAD && mouseX < bx + PAD + cw && mouseY >= ty && mouseY < ty + CARD_H
                    && mouseY >= y && mouseY < y + h;
            MessageListView.drawItemPlate(c, tr, b.item(), bx + PAD, ty, cw, CARD_H, ih);
            cardRects.add(new int[]{bx + PAD, ty, cw, CARD_H});
            cardEntries.add(b.entry());
        }
        drawLines(c, tr, b, bx + PAD, ty, b.mine() ? Theme.BRIGHT : Theme.TEXT);
        if (hover && chatutilities.core.chat.Replies.canReply(b.entry())) {
            int rx = b.mine() ? bx - 4 - timeW - 16 : bx + b.width() + 4 + timeW + 4;
            int ry = by + b.height() - 11;
            Theme.box(c, rx, ry, 12, 11, 3, Theme.withAlpha(Theme.BASE, 0xD0), Theme.withAlpha(Theme.ACCENT, 0xC0));
            c.drawText(tr, "\u21a9", rx + 3, ry + 2, Theme.ACCENT, false);
            replyBtn = new int[]{rx, ry, 12, 11};
            replyEntry = b.entry();
        }
    }

    /** Click on the "↩" beside a bubble (or on the bubble itself): the message to answer, or null. */
    public ChatEntry replyAt(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        int[] r = replyBtn;
        return r != null && mx >= r[0] - 2 && mx < r[0] + r[2] + 2 && my >= r[1] - 2 && my < r[1] + r[3] + 2
                ? replyEntry : null;
    }

    /** Shared Pokémon inside a bubble: sprite, name, level, nature, perfect IVs. */
    private void drawCard(DrawContext c, TextRenderer tr, Bubble b, int cx, int cy, int cw) {
        chatutilities.core.pokemon.PokeCard card = b.card();
        boolean hover = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + CARD_H
                && mouseY >= y && mouseY < y + h;
        int accent = card.shiny() ? 0xFFFFD54F : card.legendary() ? 0xFFC084FC : Theme.ACCENT;
        Theme.round(c, cx, cy, cw, CARD_H, 3, Theme.withAlpha(0x000000, hover ? 0x70 : 0x50));
        c.fill(cx, cy, cx + 2, cy + CARD_H, accent);
        c.getMatrices().push();
        c.getMatrices().translate(cx + 4, cy + 3, 0);
        c.getMatrices().scale(1.5f, 1.5f, 1f);
        MessageListView.drawSprite(c, card, 0, 0);
        c.getMatrices().pop();
        int tx = cx + 31;
        c.drawText(tr, tr.trimToWidth(card.shown() + (card.shiny() ? " ✦" : ""), cw - 36), tx, cy + 3, accent, false);
        String sub = "Nv. " + card.level() + (card.perfect() > 0 ? " · " + card.perfect() + "x31" : "");
        c.drawText(tr, tr.trimToWidth(sub, cw - 36), tx, cy + 12, Theme.TEXT, false);
        c.drawText(tr, "Ver ficha", tx, cy + 21, hover ? Theme.ACCENT : Theme.DIM, false);
        cardRects.add(new int[]{cx, cy, cw, CARD_H});
        cardEntries.add(b.entry());
    }

    /** Size a GIF takes in a bubble: its own once known, a plate before. Never loads it. */
    public static int[] gifSize(String url) {
        var cfg = chatutilities.core.config.ModConfig.get();
        if (!cfg.gifShow || cfg.gifTap && !chatutilities.core.gif.Gifs.tapped(url)) {
            return new int[]{GIF_PH_W, GIF_PH_H};
        }
        int[] s = chatutilities.core.gif.Gifs.size(url);
        return s == null ? new int[]{GIF_PH_W, GIF_WAIT_H} : new int[]{Math.max(40, s[0]), Math.max(20, s[1])};
    }

    /** A GIF in the chat, or the plate that stands for it (hidden, click to load, on its way, failed). */
    public static void drawGif(DrawContext c, TextRenderer tr, String url, int gx, int gy, int gw, int gh, boolean mine) {
        var cfg = chatutilities.core.config.ModConfig.get();
        long now = System.currentTimeMillis();
        String label = "";
        if (!cfg.gifShow) {
            label = "GIF oculto";
        } else if (cfg.gifTap && !chatutilities.core.gif.Gifs.tapped(url)) {
            label = "\u25b6 GIF \u00b7 clic para ver";
        } else {
            var g = chatutilities.core.gif.Gifs.get(url);
            if (g == null) {
                label = "GIF no permitido";
            } else if (g.state() == chatutilities.core.gif.Gifs.State.READY) {
                var frame = g.frame(now);
                if (frame != null) {
                    com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                    com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                    // Narrow panels: scaled to the room there is, keeping its shape.
                    float s = Math.min(1f, Math.min((float) gw / g.width(), (float) gh / g.height()));
                    int dw = Math.max(1, Math.round(g.width() * s));
                    int dh = Math.max(1, Math.round(g.height() * s));
                    c.drawTexture(frame, gx + (gw - dw) / 2, gy + (gh - dh) / 2, dw, dh, 0, 0,
                            g.width(), g.height(), g.width(), g.height());
                    return;
                }
            } else if (g.state() == chatutilities.core.gif.Gifs.State.FAILED) {
                label = g.error().isEmpty() ? "GIF no disponible" : g.error();
            }
        }
        if (label.isEmpty()) {
            // On its way: a plate that breathes softly, without words.
            int a = 0x38 + (int) (0x18 * (1 + Math.sin(now / 350.0)) / 2);
            Theme.round(c, gx, gy, gw, gh, 3, Theme.withAlpha(Theme.MUTED, a));
            return;
        }
        Theme.round(c, gx, gy, gw, gh, 3, Theme.withAlpha(0x000000, 0x55));
        String t = tr.trimToWidth(label, gw - 8);
        c.drawText(tr, t, gx + (gw - tr.getWidth(t)) / 2, gy + (gh - 8) / 2, mine ? Theme.BRIGHT : Theme.MUTED, false);
    }

    /** Side of the "guardar GIF" button. */
    public static final int SAVE = 14;

    /** The bookmark beside a GIF: outline when not saved, filled when it is in Favoritos. */
    public static void drawSave(DrawContext c, int bx, int by, String url, boolean hover) {
        boolean saved = chatutilities.core.gif.GifSaved.isFavourite(url);
        int color = saved ? 0xFFFFD34D : hover ? Theme.BRIGHT : Theme.MUTED;
        Theme.box(c, bx, by, SAVE, SAVE, 3, Theme.withAlpha(Theme.BASE, 0xD0), hover ? Theme.ACCENT : Theme.BORDER_STRONG);
        int x = bx + 4;
        int y = by + 3;
        if (saved) {
            c.fill(x, y, x + 6, y + 6, color);
            c.fill(x, y + 6, x + 2, y + 8, color);
            c.fill(x + 4, y + 6, x + 6, y + 8, color);
            c.fill(x + 2, y + 6, x + 4, y + 7, color);
            return;
        }
        c.fill(x, y, x + 6, y + 1, color);
        c.fill(x, y + 1, x + 1, y + 8, color);
        c.fill(x + 5, y + 1, x + 6, y + 8, color);
        c.fill(x + 1, y + 6, x + 2, y + 7, color);
        c.fill(x + 4, y + 6, x + 5, y + 7, color);
        c.fill(x + 2, y + 5, x + 4, y + 6, color);
    }

    private final List<int[]> saveRects = new ArrayList<>();
    private final List<String> saveUrls = new ArrayList<>();

    /** Click on the bookmark beside a GIF: its link, or null. */
    public String saveAt(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        for (int i = 0; i < saveRects.size(); i++) {
            int[] r = saveRects.get(i);
            if (mx >= r[0] && mx < r[0] + SAVE && my >= r[1] && my < r[1] + SAVE && my >= y && my < y + h) {
                return saveUrls.get(i);
            }
        }
        return null;
    }

    /** Click on a shared Pokémon: its message, or null. */
    public ChatEntry cardAt(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        for (int i = 0; i < cardRects.size(); i++) {
            int[] r = cardRects.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3] && my >= y && my < y + h) {
                return cardEntries.get(i);
            }
        }
        return null;
    }

    /** Message row under the mouse, or null. */
    public ChatEntry entryAt(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        return mx >= x && mx < x + w && my >= y && my < y + h ? hoverEntry : null;
    }

    private static void drawLines(DrawContext c, TextRenderer tr, Bubble b, int tx, int ty, int color) {
        // ty is where the message text starts (below the quote when there is one).
        for (OrderedText line : b.lines()) {
            c.drawText(tr, line, tx, ty, color, false);
            ty += LINE;
        }
    }

    public boolean contains(double mx, double my) {
        double a = lx(mx);
        double b = ly(my);
        return a >= x && a < x + w && b >= y && b < y + h;
    }

    public boolean scroll(double mx, double my, double amount) {
        if (!contains(mx, my)) {
            return false;
        }
        scroll = Math.max(0, scroll + (int) Math.signum(amount) * 20);
        return true;
    }
}
