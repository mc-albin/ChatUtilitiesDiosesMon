package chatutilities.ui.widget;

import chatutilities.core.chat.ChatEntry;
import chatutilities.ui.Theme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Scrollable, bottom-anchored list of wrapped chat entries with a type colour bar. */
public class MessageListView {
    private static final int LINE = 10;

    private final Function<ChatEntry, Text> formatter;
    private String emptyText;
    private int x;
    private int y;
    private int w;
    private int h;
    private int scroll;
    private boolean stick = true;
    private long cacheKey = Long.MIN_VALUE;
    private int cacheWidth = -1;
    private final List<OrderedText> lines = new ArrayList<>();
    private final List<Integer> colors = new ArrayList<>();
    /** Entry of each wrapped line, and the author's name span {from, to} in pixels (null if none). */
    private final List<ChatEntry> lineEntries = new ArrayList<>();
    private final List<int[]> nameSpans = new ArrayList<>();
    /** Where to draw the "has the mod" icon on each line (end of the name), or null. */
    private final List<int[]> markSpans = new ArrayList<>();
    private java.util.function.Predicate<ChatEntry> marked;

    /** Draws the mod's icon after the names of the messages this accepts. */
    public MessageListView marks(java.util.function.Predicate<ChatEntry> p) {
        this.marked = p;
        return this;
    }
    /** True for the small quote line drawn above an answered message. */
    private final List<Boolean> quoteLines = new ArrayList<>();
    /**
     * 1 on the first of the two rows of a Pokémon card, 2 on the second, 0 elsewhere; -1, -2, -3 on the
     * rows of a quoted GIF.
     */
    private final List<Integer> cardRows = new ArrayList<>();
    /** Cards drawn in the last frame: x, y, w, h, and their message. */
    private final List<int[]> cardRects = new ArrayList<>();
    /** Rows above this mark hold a GIF (GIF_ROW + 1 is its first row). */
    private static final int GIF_ROW = 100;
    private static final int QUOTE_GIF_ROWS = 3;
    private final List<ChatEntry> cardEntries = new ArrayList<>();
    private static final int CARD_W = 180;
    /** "↩" button of the hovered message: x, y, w, h, and its entry. */
    private int[] replyBtn;
    private ChatEntry replyEntry;
    /** Message under the mouse in the last frame. */
    private ChatEntry lastHover;
    /** Visible lines of the last frame: first index, top y of the first one. */
    private int shownStart;
    private int shownEnd;
    private int shownTop;

    public MessageListView(Function<ChatEntry, Text> formatter, String emptyText) {
        this.formatter = formatter;
        this.emptyText = emptyText;
    }

    /** Real bounds on screen; x, y, w, h are the logical ones while the text size is not 1. */
    private int rx;
    private int ry;
    private int rw;
    private int rh;
    private float sc = 1f;
    private int ox;
    private int oy;

    public void setBounds(int x, int y, int w, int h) {
        this.x = this.rx = x;
        this.y = this.ry = y;
        this.w = this.rw = w;
        this.h = this.rh = h;
        sc = 1f;
        ox = 0;
        oy = 0;
    }

    /** Screen x to the list's own coordinates (they differ when the chat text size is changed). */
    private double lx(double mx) {
        return sc == 1f ? mx : (mx - ox) / sc;
    }

    private double ly(double my) {
        return sc == 1f ? my : (my - oy) / sc;
    }

    /** Clip rectangle given in the list's own coordinates. */
    private void scis(DrawContext c, int x1, int y1, int x2, int y2) {
        Theme.scissor(c, Math.round(ox + x1 * sc), Math.round(oy + y1 * sc), Math.round(ox + x2 * sc), Math.round(oy + y2 * sc));
    }

    /** Text shown when the list is empty; empty string shows nothing. */
    public void setEmptyText(String text) {
        this.emptyText = text == null ? "" : text;
    }

    /**
     * Lines of each plain message, kept while the width and colours are the same: with a new message
     * only that one is cut into lines, not the whole history (up to 2000, which took over 20 ms).
     */
    private record Wrapped(List<OrderedText> lines, int[] name, int[] mark) {
    }

    private final java.util.Map<ChatEntry, Wrapped> wrapped = new java.util.IdentityHashMap<>();
    private long wrappedLook;

    public void invalidate() {
        wrapped.clear();
        cacheKey = Long.MIN_VALUE;
    }

    public void toBottom() {
        stick = true;
        scroll = 0;
    }

    /**
     * @param key changes whenever the entry list changes (revision plus filter id)
     */
    public void render(DrawContext c, TextRenderer tr, long key, List<ChatEntry> entries) {
        render(c, tr, key, entries, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    /** Same, underlining the author's name under the mouse (right click opens its menu). */
    public void render(DrawContext c, TextRenderer tr, long key, List<ChatEntry> entries, int mouseX, int mouseY) {
        float s = chatutilities.core.config.ModConfig.get().chatTextScale;
        if (s == 1f) {
            sc = 1f;
            ox = 0;
            oy = 0;
            x = rx;
            y = ry;
            w = rw;
            h = rh;
            renderInner(c, tr, key, entries, mouseX, mouseY);
            return;
        }
        // Bigger or smaller text: draw in a scaled space with its own (logical) bounds.
        sc = s;
        ox = rx;
        oy = ry;
        x = 0;
        y = 0;
        w = Math.round(rw / s);
        h = Math.round(rh / s);
        int lmx = mouseX == Integer.MIN_VALUE ? mouseX : (int) Math.floor((mouseX - rx) / s);
        int lmy = mouseY == Integer.MIN_VALUE ? mouseY : (int) Math.floor((mouseY - ry) / s);
        c.getMatrices().push();
        c.getMatrices().translate(rx, ry, 0);
        c.getMatrices().scale(s, s, 1f);
        try {
            renderInner(c, tr, key * 31 + Float.floatToIntBits(s), entries, lmx, lmy);
        } finally {
            c.getMatrices().pop();
        }
    }

    private final List<int[]> saveRects = new ArrayList<>();
    private final List<String> saveUrls = new ArrayList<>();

    /** Click on the bookmark beside a GIF: its link, or null. */
    public String saveAt(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        for (int i = 0; i < saveRects.size(); i++) {
            int[] r = saveRects.get(i);
            if (mx >= r[0] && mx < r[0] + BubbleListView.SAVE && my >= r[1] && my < r[1] + BubbleListView.SAVE
                    && my >= y && my < y + h) {
                return saveUrls.get(i);
            }
        }
        return null;
    }

    private void renderInner(DrawContext c, TextRenderer tr, long key, List<ChatEntry> entries, int mouseX, int mouseY) {
        // Borderless: the panel background is the only surface.
        int textWidth = w - 12;
        key = key * 1_000_003L + chatutilities.core.chat.Replies.version();
        key = key * 1_000_003L + chatutilities.core.pokemon.PokeShares.version();
        key = key * 1_000_003L + chatutilities.core.gif.Gifs.version();
        if (marked != null) {
            key = key * 1_000_003L + chatutilities.core.friends.ModPresence.version();
        }
        if (key != cacheKey || textWidth != cacheWidth) {
            markSpans.clear();
            lines.clear();
            colors.clear();
            lineEntries.clear();
            nameSpans.clear();
            quoteLines.clear();
            cardRows.clear();
            long look = (textWidth * 31L + Theme.ACCENT) * 31L + Theme.TEXT;
            if (marked != null) {
                look = look * 31L + chatutilities.core.friends.ModPresence.version();
            }
            if (look != wrappedLook || wrapped.size() > entries.size() + 400) {
                wrappedLook = look;
                wrapped.clear();
            }
            for (ChatEntry e : entries) {
                chatutilities.core.chat.Replies.Quote q = chatutilities.core.chat.Replies.of(e);
                if (q != null) {
                    String head = "\u21a9 " + q.sender() + ": ";
                    if (q.gif() != null) {
                        // The name line, then the rows where the GIF is drawn in small.
                        for (int r = 0; r <= QUOTE_GIF_ROWS; r++) {
                            lines.add(r == 0 ? Text.literal(head).withColor(Theme.ACCENT).asOrderedText() : OrderedText.EMPTY);
                            colors.add(Theme.typeColor(e.type()));
                            lineEntries.add(e);
                            nameSpans.add(null);
                            markSpans.add(null);
                            quoteLines.add(true);
                            cardRows.add(-r);
                        }
                    } else {
                    Text quote = Text.literal(head).withColor(Theme.ACCENT).append(
                            Text.literal(chatutilities.core.chat.Replies.preview(q.body(), 1000)).withColor(Theme.DIM));
                    for (OrderedText ql : chatutilities.core.chat.Replies.wrap(tr, quote, textWidth - 4)) {
                        lines.add(ql);
                        colors.add(Theme.typeColor(e.type()));
                        lineEntries.add(e);
                        nameSpans.add(null);
                        markSpans.add(null);
                        quoteLines.add(true);
                        cardRows.add(0);
                    }
                    }
                }
                boolean first = true;
                String gif = chatutilities.core.pokemon.PokeShares.gifOf(e);
                if (gif != null) {
                    // The name line, then empty lines under it where the GIF is drawn (rows 101, 102...).
                    OrderedText head = tr.wrapLines(formatter.apply(e), textWidth).get(0);
                    lines.add(head);
                    colors.add(Theme.typeColor(e.type()));
                    lineEntries.add(e);
                    nameSpans.add(!e.fromMe() ? nameSpan(tr, head, e.sender()) : null);
                    markSpans.add(marked != null && marked.test(e) ? nameSpan(tr, head, e.sender()) : null);
                    quoteLines.add(false);
                    cardRows.add(0);
                    int gh = BubbleListView.gifSize(gif)[1];
                    int rows = Math.max(2, (gh + 3 + LINE - 1) / LINE);
                    for (int r = 1; r <= rows; r++) {
                        lines.add(OrderedText.EMPTY);
                        colors.add(Theme.typeColor(e.type()));
                        lineEntries.add(e);
                        nameSpans.add(null);
                        markSpans.add(null);
                        quoteLines.add(false);
                        cardRows.add(GIF_ROW + r);
                    }
                    continue;
                }
                boolean hasCard = chatutilities.core.pokemon.PokeShares.has(e);
                if (hasCard) {
                    OrderedText head = tr.wrapLines(formatter.apply(e), textWidth).get(0);
                    for (int r = 1; r <= 3; r++) {
                        lines.add(r == 2 ? head : OrderedText.EMPTY);
                        colors.add(Theme.typeColor(e.type()));
                        lineEntries.add(e);
                        nameSpans.add(r == 2 && !e.fromMe() ? nameSpan(tr, head, e.sender()) : null);
                        markSpans.add(r == 2 && marked != null && marked.test(e) ? nameSpan(tr, head, e.sender()) : null);
                        quoteLines.add(false);
                        cardRows.add(r);
                    }
                    continue;
                }
                Wrapped wr = wrapped.get(e);
                if (wr == null) {
                    List<OrderedText> cut = tr.wrapLines(formatter.apply(e), textWidth);
                    boolean mark = marked != null && marked.test(e);
                    int[] span = cut.isEmpty() || e.fromMe() && !mark ? null : nameSpan(tr, cut.get(0), e.sender());
                    wr = new Wrapped(cut, e.fromMe() ? null : span, mark ? span : null);
                    wrapped.put(e, wr);
                }
                for (OrderedText line : wr.lines()) {
                    lines.add(line);
                    colors.add(Theme.typeColor(e.type()));
                    lineEntries.add(e);
                    nameSpans.add(first ? wr.name() : null);
                    markSpans.add(first ? wr.mark() : null);
                    quoteLines.add(false);
                    cardRows.add(0);
                    first = false;
                }
            }
            cacheKey = key;
            cacheWidth = textWidth;
        }
        if (lines.isEmpty()) {
            shownStart = 0;
            shownEnd = 0;
            int ey = y + 6;
            for (OrderedText line : tr.wrapLines(Text.literal(emptyText), w - 12)) {
                c.drawText(tr, line, x + 6, ey, Theme.MUTED, false);
                ey += LINE;
            }
            return;
        }
        int visible = Math.max(1, (h - 6) / LINE);
        int max = Math.max(0, lines.size() - visible);
        if (stick) {
            scroll = 0;
        }
        scroll = Math.max(0, Math.min(scroll, max));
        int start = Math.max(0, lines.size() - visible - scroll);
        int end = Math.min(lines.size(), start + visible);
        scis(c, x + 1, y + 2, x + w - 1, y + h - 2);
        int ly = y + h - 3 - (end - start) * LINE;
        shownStart = start;
        shownEnd = end;
        shownTop = ly;
        int hovered = nameLineAt(mouseX, mouseY);
        int hoverLine = in(mouseX, mouseY) && mouseY >= ly ? start + (mouseY - ly) / LINE : -1;
        ChatEntry hoverEntry = hoverLine >= start && hoverLine < end ? lineEntries.get(hoverLine) : null;
        replyBtn = null;
        replyEntry = null;
        lastHover = hoverEntry;
        cardRects.clear();
        saveRects.clear();
        saveUrls.clear();
        cardEntries.clear();
        for (int i = start; i < end; i++) {
            if (hoverEntry != null && lineEntries.get(i) == hoverEntry) {
                c.fill(x + 5, ly, x + w - 6, ly + LINE, Theme.withAlpha(Theme.ACCENT, 0x12));
            }
            int row = cardRows.get(i);
            if (row > GIF_ROW) {
                if (row == GIF_ROW + 1 || i == start) {
                    ChatEntry ge = lineEntries.get(i);
                    String gif = chatutilities.core.pokemon.PokeShares.gifOf(ge);
                    if (gif != null) {
                        int[] gs = BubbleListView.gifSize(gif);
                        int top = ly - (row - GIF_ROW - 1) * LINE + 1;
                        int gx = x + 10;
                        int gw = Math.min(gs[0], x + w - 12 - gx - BubbleListView.SAVE - 4);
                        BubbleListView.drawGif(c, tr, gif, gx, top, gw, gs[1], false);
                        int sx = gx + gw + 4;
                        int sy = top + gs[1] / 2 - BubbleListView.SAVE / 2;
                        BubbleListView.drawSave(c, sx, sy, gif, mouseX >= sx && mouseX < sx + BubbleListView.SAVE
                                && mouseY >= sy && mouseY < sy + BubbleListView.SAVE && in(mouseX, mouseY));
                        saveRects.add(new int[]{sx, sy});
                        saveUrls.add(gif);
                        cardRects.add(new int[]{gx, top, gw, gs[1]});
                        cardEntries.add(ge);
                    }
                }
                c.fill(x + 3, ly + 1, x + 4, ly + LINE - 1, Theme.withAlpha(colors.get(i), 0xCC));
                ly += LINE;
                continue;
            }
            if (row > 0) {
                if (row == 1 || i == start) {
                    int head = i - (row - 1) + 1;
                    int top = ly - (row - 1) * LINE;
                    drawCard(c, tr, lineEntries.get(i), x + 8 + tr.getWidth(lines.get(head)) + 8, top, mouseX, mouseY);
                }
                if (row != 2) {
                    c.fill(x + 3, ly + 1, x + 4, ly + LINE - 1, Theme.withAlpha(colors.get(i), 0xCC));
                    ly += LINE;
                    continue;
                }
            }
            if (quoteLines.get(i)) {
                // Quote of an answered message: indented, with its own thin bar.
                c.fill(x + 8, ly + 1, x + 9, ly + LINE - 1, Theme.withAlpha(Theme.ACCENT, 0xAA));
                c.drawText(tr, lines.get(i), x + 12, ly + 1, Theme.DIM, false);
                chatutilities.core.chat.Replies.Quote q = row < 0 && (row == -1 || i == start)
                        ? chatutilities.core.chat.Replies.of(lineEntries.get(i)) : null;
                if (q != null && q.gif() != null) {
                    BubbleListView.drawQuoteGif(c, tr, q.gif(), x + 12, ly + (row + 1) * LINE);
                }
                ly += LINE;
                continue;
            }
            c.fill(x + 3, ly + 1, x + 4, ly + LINE - 1, Theme.withAlpha(colors.get(i), 0xCC));
            if (i == hovered) {
                int[] span = nameSpans.get(i);
                Theme.round(c, x + 8 + span[0] - 2, ly, span[1] - span[0] + 4, LINE, 2, Theme.withAlpha(Theme.ACCENT, 0x30));
                c.fill(x + 8 + span[0], ly + LINE - 1, x + 8 + span[1], ly + LINE, Theme.ACCENT);
            }
            c.drawText(tr, lines.get(i), x + 8, ly + 1, Theme.TEXT, true);
            int[] mark = markSpans.get(i);
            if (mark != null) {
                chatutilities.ui.section.ChatSection.drawModMark(c, x + 8 + mark[1] + 2, ly, Boolean.TRUE);
            }
            // A card's name is on its second row.
            boolean firstOfEntry = i == 0 || row == 2 || lineEntries.get(i - 1) != lineEntries.get(i) || quoteLines.get(i - 1);
            if (hoverEntry != null && lineEntries.get(i) == hoverEntry && firstOfEntry
                    && chatutilities.core.chat.Replies.canReply(hoverEntry)) {
                int bx = x + w - 20;
                boolean on = mouseX >= bx && mouseX < bx + 12 && mouseY >= ly && mouseY < ly + LINE;
                Theme.box(c, bx, ly, 12, LINE, 3, on ? Theme.SELECT : Theme.withAlpha(Theme.BASE, 0xD0),
                        on ? Theme.withAlpha(Theme.ACCENT, 0xD0) : Theme.BORDER_STRONG);
                c.drawText(tr, "\u21a9", bx + 3, ly + 1, on ? Theme.ACCENT : Theme.MUTED, false);
                replyBtn = new int[]{bx, ly, 12, LINE};
                replyEntry = hoverEntry;
            }
            ly += LINE;
        }
        c.disableScissor();
        if (max > 0) {
            int trackH = h - 4;
            int thumb = Math.max(10, trackH * visible / lines.size());
            int pos = (int) ((long) (trackH - thumb) * (max - scroll) / max);
            Theme.round(c, x + w - 4, y + 2 + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        jump = scroll > 0 ? JumpButton.draw(c, tr, x + w - 6, y + h - 4, scroll + (scroll == 1 ? " línea nueva" : " líneas nuevas")) : null;
    }

    private int[] jump;

    /** Small plate of a shared Pokémon: sprite, name, level, nature and perfect IVs. */
    private void drawCard(DrawContext c, TextRenderer tr, ChatEntry e, int cx, int cy, int mx, int my) {
        chatutilities.core.pokemon.PokeCard card = chatutilities.core.pokemon.PokeShares.of(e);
        if (card == null) {
            net.minecraft.item.ItemStack s = chatutilities.core.pokemon.PokeShares.itemOf(e);
            if (s != null) {
                int cw = Math.max(110, Math.min(CARD_W, x + w - 24 - cx));
                int ch = LINE * 3 - 1;
                boolean hover = mx >= cx && mx < cx + cw && my >= cy && my < cy + ch;
                drawItemPlate(c, tr, s, cx, cy, cw, ch, hover);
                cardRects.add(new int[]{cx, cy, cw, ch});
                cardEntries.add(e);
            }
            return;
        }
        int cw = Math.max(110, Math.min(CARD_W, x + w - 24 - cx));
        int ch = LINE * 3 - 1;
        boolean hover = mx >= cx && mx < cx + cw && my >= cy && my < cy + ch;
        int accent = card.shiny() ? 0xFFFFD54F : card.legendary() ? 0xFFC084FC : Theme.ACCENT;
        Theme.box(c, cx, cy, cw, ch, 4, Theme.withAlpha(accent, hover ? 0x38 : 0x1C), Theme.withAlpha(accent, hover ? 0xDD : 0x77));
        // Sprite on the left; name and level on the first row, nature, perfect IVs and "Ver ficha" below.
        c.getMatrices().push();
        c.getMatrices().translate(cx + 3, cy + 2, 0);
        c.getMatrices().scale(1.5f, 1.5f, 1f);
        drawSprite(c, card, 0, 0);
        c.getMatrices().pop();
        int tx = cx + 30;
        String lv = "Nv. " + card.level();
        c.drawText(tr, tr.trimToWidth(card.shown() + (card.shiny() ? " ✦" : ""), cw - 40 - tr.getWidth(lv)), tx, cy + 4,
                accent, false);
        c.drawText(tr, lv, cx + cw - 6 - tr.getWidth(lv), cy + 4, Theme.TEXT, false);
        String sub = card.nature() + (card.perfect() > 0 ? " · " + card.perfect() + "x31" : "");
        c.drawText(tr, tr.trimToWidth(sub, cw - 40 - tr.getWidth("Ver ficha")), tx, cy + 16, Theme.MUTED, false);
        c.drawText(tr, "Ver ficha", cx + cw - 6 - tr.getWidth("Ver ficha"), cy + 16, hover ? accent : Theme.DIM, false);
        cardRects.add(new int[]{cx, cy, cw, ch});
        cardEntries.add(e);
    }

    /** Name colour of an item: its rarity. */
    public static int itemColor(net.minecraft.item.ItemStack s) {
        Integer v = s.getName().getStyle().getColor() != null ? (Integer) s.getName().getStyle().getColor().getRgb()
                : s.getRarity().getFormatting().getColorValue();
        return v == null ? Theme.BRIGHT : 0xFF000000 | v;
    }

    /** Plate of a shared item: icon, name, amount and "Ver ítem". */
    static void drawItemPlate(DrawContext c, TextRenderer tr, net.minecraft.item.ItemStack s, int cx, int cy, int cw, int ch,
                              boolean hover) {
        int accent = itemColor(s);
        Theme.box(c, cx, cy, cw, ch, 4, Theme.withAlpha(accent, hover ? 0x30 : 0x18), Theme.withAlpha(accent, hover ? 0xDD : 0x77));
        c.getMatrices().push();
        c.getMatrices().translate(cx + 3, cy + 2, 0);
        c.getMatrices().scale(1.5f, 1.5f, 1f);
        try {
            c.drawItem(s, 0, 0);
        } catch (RuntimeException ignored) {
            // nothing drawn
        }
        c.getMatrices().pop();
        int tx = cx + 30;
        String n = s.getCount() > 1 ? "\u00d7" + s.getCount() : "";
        c.drawText(tr, tr.trimToWidth(s.getName().getString(), cw - 40 - tr.getWidth(n)), tx, cy + 4, accent, false);
        c.drawText(tr, n, cx + cw - 6 - tr.getWidth(n), cy + 4, Theme.TEXT, false);
        String sub = s.hasEnchantments() ? "Encantado" : s.isDamageable() ? (s.getMaxDamage() - s.getDamage()) + "/" + s.getMaxDamage() : "";
        c.drawText(tr, tr.trimToWidth(sub, cw - 40 - tr.getWidth("Ver ítem")), tx, cy + Math.min(16, ch - 10), Theme.MUTED, false);
        c.drawText(tr, "Ver ítem", cx + cw - 6 - tr.getWidth("Ver ítem"), cy + Math.min(16, ch - 10), hover ? accent : Theme.DIM, false);
    }

    /** Cobblemon's sprite of the Pokémon, 16 px. */
    static void drawSprite(DrawContext c, chatutilities.core.pokemon.PokeCard card, int sx, int sy) {
        try {
            c.drawItem(chatutilities.core.pokemon.PokeReader.icon(card), sx, sy);
        } catch (RuntimeException | LinkageError ignored) {
            // nothing drawn
        }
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

    /** Pixel span of the author's name inside the first line of a message, or null. */
    private static int[] nameSpan(TextRenderer tr, OrderedText line, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        List<Integer> cps = new ArrayList<>();
        List<Style> styles = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        line.accept((index, style, cp) -> {
            cps.add(cp);
            styles.add(style);
            sb.appendCodePoint(cp);
            return true;
        });
        String s = sb.toString();
        int from = -1;
        for (int at = s.indexOf(name); at >= 0; at = s.indexOf(name, at + 1)) {
            boolean left = at == 0 || !nameChar(s.charAt(at - 1));
            int endAt = at + name.length();
            boolean right = endAt >= s.length() || !nameChar(s.charAt(endAt));
            if (left && right) {
                from = at;
                break;
            }
        }
        if (from < 0) {
            return null;
        }
        // Code point positions (names are ASCII, but earlier symbols may not be).
        int cpFrom = s.codePointCount(0, from);
        int cpTo = cpFrom + name.codePointCount(0, name.length());
        return new int[]{prefixWidth(tr, cps, styles, cpFrom), prefixWidth(tr, cps, styles, cpTo)};
    }

    private static boolean nameChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_';
    }

    private static int prefixWidth(TextRenderer tr, List<Integer> cps, List<Style> styles, int count) {
        OrderedText prefix = visitor -> {
            for (int i = 0; i < count; i++) {
                if (!visitor.accept(i, styles.get(i), cps.get(i))) {
                    return false;
                }
            }
            return true;
        };
        return tr.getWidth(prefix);
    }

    /** Index of the visible line whose author name is under the mouse, or -1. */
    private int nameLineAt(double mx, double my) {
        if (!in(mx, my) || my < shownTop) {
            return -1;
        }
        int i = shownStart + (int) ((my - shownTop) / LINE);
        if (i < shownStart || i >= shownEnd || i >= nameSpans.size()) {
            return -1;
        }
        int[] span = nameSpans.get(i);
        if (span == null || mx < x + 8 + span[0] - 2 || mx >= x + 8 + span[1] + 2) {
            return -1;
        }
        return i;
    }

    /** The message whose author name is under the mouse, or null. */
    public ChatEntry nameAt(double mx, double my) {
        int i = nameLineAt(lx(mx), ly(my));
        return i < 0 ? null : lineEntries.get(i);
    }

    /** Message under the mouse, or null. */
    public ChatEntry entryAt(double mx, double my) {
        return contains(mx, my) ? lastHover : null;
    }

    /** Click on the "↩" of a message: the message to answer, or null. */
    public ChatEntry replyAt(double mx, double my) {
        mx = lx(mx);
        my = ly(my);
        int[] b = replyBtn;
        return b != null && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3] ? replyEntry : null;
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

    public boolean contains(double mx, double my) {
        return in(lx(mx), ly(my));
    }

    /** Inside, in the list's own coordinates. */
    private boolean in(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public boolean scroll(double mx, double my, double amount) {
        if (!contains(mx, my)) {
            return false;
        }
        scroll += (int) Math.signum(amount) * 3;
        if (scroll <= 0) {
            scroll = 0;
            stick = true;
        } else {
            stick = false;
        }
        return true;
    }
}
