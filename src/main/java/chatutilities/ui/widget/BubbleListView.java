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
 * head, your messages on the right in gold. Bottom-anchored, scrolls by pixels.
 */
public class BubbleListView {
    private static final int LINE = 10;
    private static final int PAD = 4;
    private static final int GAP = 4;
    private static final int HEAD = 8;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());

    private record Bubble(ChatEntry entry, boolean mine, String peer, List<OrderedText> lines, int width, String time,
                          int height, chatutilities.core.chat.Replies.Quote quote, String quoteText) {
    }

    private static final int QUOTE_H = 22;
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

    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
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
        int maxText = Math.max(40, (int) (w * 0.68f) - PAD * 2);
        key = key * 1_000_003L + chatutilities.core.chat.Replies.version();
        if (key != cacheKey || w != cacheWidth) {
            List<Bubble> out = new ArrayList<>();
            int sum = 0;
            LocalDate today = LocalDate.now();
            for (ChatEntry e : entries) {
                boolean mine = e.type() == MessageType.PRIVATE_OUT;
                List<OrderedText> lines = tr.wrapLines(Text.literal(e.body()), maxText);
                int lw = 0;
                for (OrderedText l : lines) {
                    lw = Math.max(lw, tr.getWidth(l));
                }
                Instant at = Instant.ofEpochMilli(e.time());
                boolean isToday = at.atZone(ZoneId.systemDefault()).toLocalDate().equals(today);
                String time = (isToday ? TIME : DAY).format(at);
                int bh = lines.size() * LINE + PAD * 2 - 1;
                chatutilities.core.chat.Replies.Quote q = chatutilities.core.chat.Replies.of(e);
                String qt = "";
                if (q != null) {
                    qt = tr.trimToWidth(chatutilities.core.chat.Replies.preview(q.body(), 120), maxText - 8);
                    lw = Math.max(lw, Math.max(tr.getWidth(qt), tr.getWidth(q.sender())) + 8);
                    bh += QUOTE_H + 2;
                }
                out.add(new Bubble(e, mine, e.peer(), lines, lw + PAD * 2, time, bh, q, qt));
                sum += bh + GAP;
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
        Theme.scissor(c, x, y, x + w, y + h);
        replyBtn = null;
        replyEntry = null;
        hoverEntry = null;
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

    /** Click on the "↓ Bajar" button: back to the newest message. */
    public boolean clickJump(double mx, double my) {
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
            Theme.round(c, bx + PAD, ty, qw, QUOTE_H, 3, Theme.withAlpha(0x000000, 0x55));
            c.fill(bx + PAD, ty, bx + PAD + 2, ty + QUOTE_H, Theme.ACCENT);
            c.drawText(tr, b.quote().sender(), bx + PAD + 5, ty + 2, Theme.ACCENT, false);
            c.drawText(tr, b.quoteText(), bx + PAD + 5, ty + 12, Theme.MUTED, false);
            ty += QUOTE_H + 2;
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
        int[] r = replyBtn;
        return r != null && mx >= r[0] - 2 && mx < r[0] + r[2] + 2 && my >= r[1] - 2 && my < r[1] + r[3] + 2
                ? replyEntry : null;
    }

    /** Message row under the mouse, or null. */
    public ChatEntry entryAt(double mx, double my) {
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
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public boolean scroll(double mx, double my, double amount) {
        if (!contains(mx, my)) {
            return false;
        }
        scroll = Math.max(0, scroll + (int) Math.signum(amount) * 20);
        return true;
    }
}
