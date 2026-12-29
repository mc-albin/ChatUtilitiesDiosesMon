package chatutilities.ui.section;

import chatutilities.core.friends.ModPresence;
import chatutilities.core.players.PlayerHeads;
import chatutilities.core.pokemon.PokeCard;
import chatutilities.core.pokemon.PokeReader;
import chatutilities.core.pokemon.PokeShares;
import chatutilities.core.profile.Profiles;
import chatutilities.core.trade.Trade;
import chatutilities.ui.ItemCardScreen;
import chatutilities.ui.ItemPickerScreen;
import chatutilities.ui.NoteScreen;
import chatutilities.ui.PlayerActions;
import chatutilities.ui.PokeCardScreen;
import chatutilities.ui.PokemonPickerScreen;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Comercio: the trade board of the friends server. Tablero lists every ad (Pokémon, items,
 * services and "Busco") with a filter panel; Publicar makes one (3 days); Mis anuncios renews or
 * removes yours; Recados groups the notes by player, like a conversation.
 */
public class TradeSection extends Section {
    private static final int ROW_H = 36;
    private static final int CHIP_H = 14;
    private static final int BTN_H = 13;
    private static final int GOLD = 0xFFFFD54F;
    private int PEERS = 112;
    private static final String[] STATS = {"PS", "AT", "DE", "SA", "SD", "VE"};

    private static int tab;
    private static String query = "";
    /** 0 newest, 1 cheapest, 2 most expensive. */
    private static int sort;
    private static int scroll;

    // Filters (panel opened with the hopper button).
    private static boolean filterOpen;
    private static int kind = -1;
    private static int cur = -1;
    private static boolean onlyOnline;
    private static boolean onlyShiny;
    private static boolean only6;
    private static int tag = -1;
    private static String lvMin = "";
    private static String lvMax = "";
    private static String priceMin = "";
    private static String priceMax = "";
    private static final String[] ivMin = {"", "", "", "", "", ""};

    // Draft of "Publicar".
    private static int pKind;
    private static PokeCard pPoke;
    private static ItemStack pItem = ItemStack.EMPTY;
    private static String pTitle = "";
    private static String pDesc = "";
    private static int pCur;
    private static String pAmount = "";
    private static String pSwap = "";

    // Recados.
    private static String convWith;
    private static String reply = "";
    /** Conversation topic inside the chat with a player: an ad's title, or "" for general notes. */
    private static String topic;
    private static String replyAmount = "";
    private static int replyCur = -1;
    private UiField replyField;
    private static int threadScroll;
    private static int peerScroll;

    private record Hit(int x, int y, int w, int h, Runnable action) {
    }

    private final List<Hit> hits = new ArrayList<>();
    private Trade.Listing hoverRow;
    private int listTop;

    @Override
    public String id() {
        return "trade";
    }

    @Override
    public String title() {
        return "Comercio";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("comercio");
    }

    @Override
    public List<String> tabs() {
        return List.of("Tablero", "Publicar", "Mis anuncios", "Recados");
    }

    @Override
    public int selectedTab() {
        return tab;
    }

    @Override
    public void selectTab(int index) {
        if (index != tab) {
            tab = index;
            scroll = 0;
            screen.relayout();
            ask(false);
        }
    }

    @Override
    public int tabBadge(int index) {
        return index == 3 ? Trade.unread() : 0;
    }

    @Override
    public int badge() {
        return Trade.unread();
    }

    @Override
    public void onShow() {
        ask(false);
    }

    private void ask(boolean force) {
        if (tab == 3) {
            Trade.refreshNotes(force);
        } else {
            Trade.refresh(force);
        }
    }

    // ---- widgets ----

    @Override
    public int minBodyW() {
        return 320;
    }

    @Override
    public int minBodyH() {
        return tab == 1 ? 188 : 150;
    }

    @Override
    protected void build() {
        PEERS = Math.max(80, Math.min(112, w / 4));
        if (tab == 0) {
            UiField f = add(new UiField(tr, x, y + 2, w - 96, 16, "Buscar por nombre, vendedor…"));
            f.setMaxLength(32);
            f.setText(query);
            f.setChangedListener(s -> {
                query = s;
                scroll = 0;
            });
            if (filterOpen) {
                buildFilters();
            }
        } else if (tab == 1) {
            buildPublish();
        } else if (tab == 3 && convWith != null) {
            int fx = x + PEERS + 8;
            int fw = w - PEERS - 8;
            // Offer row: amount and currency go with the next reply.
            UiField a = add(new UiField(tr, fx + 42, y + h - 36, 72, 14, "Cantidad"));
            a.setMaxLength(16);
            a.setTextPredicate(s -> s.matches("[0-9.]*") && s.replace(".", "").length() <= 12);
            a.setText(replyAmount);
            a.setChangedListener(s -> {
                String formatted = chatutilities.core.pay.PayCommand.format(s);
                if (!formatted.equals(s)) {
                    a.setText(formatted);
                    return;
                }
                replyAmount = s;
            });
            int cx = fx + 42 + 76;
            int cw = (x + w - cx - 6) / 3;
            for (int i = 0; i < 3; i++) {
                int k = i;
                add(new UiButton(cx + i * (cw + 3), y + h - 36, cw, 14, Trade.CUR_NAMES[i], UiButton.Style.NORMAL, () -> {
                    replyCur = replyCur == k ? -1 : k;
                    screen.relayout();
                }).solid().selected(replyCur == i));
            }
            replyField = add(new UiField(tr, fx, y + h - 18, fw - 62, 16, "Escribe tu recado…"));
            replyField.setMaxLength(200);
            replyField.setText(reply);
            replyField.setChangedListener(s -> reply = s);
            add(new UiButton(x + w - 58, y + h - 18, 58, 16, "Enviar", UiButton.Style.ACCENT, this::sendReply).solid());
        }
    }

    private UiField number(int fx, int fy, int fw, String hint, String value, int digits, java.util.function.Consumer<String> set) {
        UiField f = add(new UiField(tr, fx, fy, fw, 14, hint));
        f.setMaxLength(digits + digits / 3);
        f.setTextPredicate(s -> s.matches("[0-9.]*") && s.replace(".", "").length() <= digits);
        f.setText(value);
        f.setChangedListener(s -> {
            set.accept(s);
            scroll = 0;
        });
        return f;
    }

    /** Filter panel rows (top of each row, relative to the panel). */
    private int fTop() {
        return y + 22;
    }

    private void buildFilters() {
        int t = fTop();
        int half = (w - 16) / 2;
        int fw = (half - 60) / 2;
        number(x + 8 + 40, t + 72, fw, "Mín", lvMin, 3, s -> lvMin = s);
        number(x + 8 + 40 + fw + 12, t + 72, fw, "Máx", lvMax, 3, s -> lvMax = s);
        int px0 = x + 8 + half + 8;
        number(px0 + 40, t + 72, fw, "Mín", priceMin, 12, s -> priceMin = s);
        number(px0 + 40 + fw + 12, t + 72, fw, "Máx", priceMax, 12, s -> priceMax = s);
        int iw = (w - 16 - 6 * 18) / 6;
        for (int i = 0; i < 6; i++) {
            int k = i;
            number(x + 8 + i * (iw + 18) + 16, t + 104, iw, "0", ivMin[i], 2, s -> ivMin[k] = s);
        }
    }

    private void buildPublish() {
        int fy = y + 26;
        if (pKind >= 2) {
            UiField t = add(new UiField(tr, x, fy + 10, w, 16, pKind == 2 ? "Qué ofreces, por ejemplo: Crío 6x31 a pedido"
                    : "Qué buscas, por ejemplo: Gible shiny"));
            t.setMaxLength(40);
            t.setText(pTitle);
            t.setChangedListener(s -> pTitle = s);
        }
        UiField d = add(new UiField(tr, x, fy + 52, w, 16, "Cuéntales algo más…"));
        d.setMaxLength(200);
        d.setText(pDesc);
        d.setChangedListener(s -> pDesc = s);
        int py0 = fy + 76;
        int cw = (w - 9) / 4;
        for (int i = 0; i < Trade.CURS.length; i++) {
            int k = i;
            add(new UiButton(x + i * (cw + 3), py0 + 10, cw, 16, Trade.CUR_NAMES[i], UiButton.Style.NORMAL, () -> {
                pCur = k;
                screen.relayout();
            }).solid().selected(pCur == i));
        }
        if (Trade.CURS[pCur].equals("swap")) {
            UiField s = add(new UiField(tr, x, py0 + 30, w, 16, "Qué quieres a cambio"));
            s.setMaxLength(60);
            s.setText(pSwap);
            s.setChangedListener(v -> pSwap = v);
        } else {
            UiField a = add(new UiField(tr, x, py0 + 30, w / 2, 16, pKind == 3 ? "Cuánto pagarías" : "Vacío si es a convenir"));
            a.setMaxLength(16);
            a.setTextPredicate(s -> s.matches("[0-9.]*") && s.replace(".", "").length() <= 12);
            a.setText(pAmount);
            a.setChangedListener(s -> {
                String formatted = chatutilities.core.pay.PayCommand.format(s);
                if (!formatted.equals(s)) {
                    a.setText(formatted);
                    return;
                }
                pAmount = s;
            });
        }
        add(new UiButton(x + w - 100, py0 + 54, 100, 18, "Publicar", UiButton.Style.ACCENT, this::publish).solid());
    }

    // ---- rendering ----

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        hits.clear();
        hoverRow = null;
        switch (tab) {
            case 0 -> renderBoard(c, mouseX, mouseY);
            case 1 -> renderPublish(c, mouseX, mouseY);
            case 2 -> renderMine(c, mouseX, mouseY);
            default -> renderNotes(c, mouseX, mouseY);
        }
        drawStatus(c, x, y + h - 20);
    }

    private void chip(DrawContext c, int cx, int cy, int cw, String label, boolean on, int mx, int my, Runnable action) {
        boolean hover = mx >= cx && mx < cx + cw && my >= cy && my < cy + CHIP_H;
        Theme.relief(c, tr, cx, cy, cw, CHIP_H, label, on ? Theme.btn("main") : Theme.btn("neutral"), hover);
        hits.add(new Hit(cx, cy, cw, CHIP_H, action));
    }

    /** A small action button sized to its text; returns its width. */
    private int button(DrawContext c, int bx, int by, String label, int color, int mx, int my, Runnable action) {
        int bw = tr.getWidth(label) + 12;
        boolean hover = mx >= bx && mx < bx + bw && my >= by && my < by + BTN_H;
        Theme.relief(c, tr, bx, by, bw, BTN_H, label, color, hover);
        hits.add(new Hit(bx, by, bw, BTN_H, action));
        return bw;
    }

    /** Buttons laid out from the right edge leftwards with a 4 px gap; returns the left edge. */
    private int buttonsRight(DrawContext c, int right, int by, int mx, int my, Object... spec) {
        int bx = right;
        for (int i = 0; i < spec.length; i += 3) {
            String label = (String) spec[i];
            bx -= tr.getWidth(label) + 12;
            button(c, bx, by, label, (Integer) spec[i + 1], mx, my, (Runnable) spec[i + 2]);
            bx -= 4;
        }
        return bx;
    }

    private int activeFilters() {
        int n = 0;
        n += kind >= 0 ? 1 : 0;
        n += cur >= 0 ? 1 : 0;
        n += onlyOnline ? 1 : 0;
        n += onlyShiny ? 1 : 0;
        n += only6 ? 1 : 0;
        n += tag >= 0 ? 1 : 0;
        n += lvMin.isBlank() && lvMax.isBlank() ? 0 : 1;
        n += priceMin.isBlank() && priceMax.isBlank() ? 0 : 1;
        for (String s : ivMin) {
            if (!s.isBlank()) {
                n++;
                break;
            }
        }
        return n;
    }

    private void renderBoard(DrawContext c, int mx, int my) {
        // Sort and filter buttons beside the search box.
        String[] sorts = {"Nuevos", "Precio ↑", "Precio ↓"};
        int sx = x + w - 92;
        boolean sh = mx >= sx && mx < sx + 64 && my >= y + 2 && my < y + 18;
        Theme.relief(c, tr, sx, y + 2, 64, 16, sorts[sort], Theme.btn("neutral"), sh);
        hits.add(new Hit(sx, y + 2, 64, 16, () -> {
            sort = (sort + 1) % 3;
            scroll = 0;
        }));
        int fx = x + w - 24;
        boolean fh = mx >= fx && mx < fx + 24 && my >= y + 2 && my < y + 18;
        Theme.relief(c, tr, fx, y + 2, 24, 16, "", filterOpen ? Theme.btn("main") : Theme.btn("neutral"), fh);
        c.drawItem(new ItemStack(Items.HOPPER), fx + 4, y + 2);
        int nf = activeFilters();
        if (nf > 0) {
            String b = Integer.toString(nf);
            Theme.round(c, fx + 16, y - 2, 9, 9, 4, Theme.ACCENT);
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 200);
            c.drawText(tr, b, fx + 21 - tr.getWidth(b) / 2, y - 1, Theme.ON_ACCENT, false);
            c.getMatrices().pop();
        }
        hits.add(new Hit(fx, y + 2, 24, 16, () -> {
            filterOpen = !filterOpen;
            screen.relayout();
        }));
        if (fh) {
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 400);
            c.drawTooltip(tr, Text.literal("Filtros"), mx, my);
            c.getMatrices().pop();
        }
        if (filterOpen) {
            renderFilters(c, mx, my);
            return;
        }
        listTop = y + 24;
        List<Trade.Listing> list = filtered();
        if (list.isEmpty()) {
            String t = !Trade.boardKnown() ? "Abriendo el tablero…" : Trade.board().isEmpty()
                    ? "Todavía no hay anuncios. ¡Publica el primero!" : "Ningún anuncio coincide.";
            c.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, listTop + 20, Theme.MUTED, false);
            return;
        }
        drawRows(c, list, mx, my, false);
    }

    private void renderFilters(DrawContext c, int mx, int my) {
        int t = fTop();
        int ph = 168;
        Theme.box(c, x, t, w, ph, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(Theme.ACCENT, 0x99));
        c.drawText(tr, "FILTROS", x + 8, t + 6, Theme.ACCENT, false);
        int in = w - 16;
        // Kind.
        c.drawText(tr, "Tipo", x + 8, t + 20, Theme.FAINT, false);
        int kw = (in - 40 - 4 * 3) / 5;
        String[] kinds = {"Todo", "Pokémon", "Ítems", "Servicios", "Busco"};
        for (int i = 0; i < 5; i++) {
            int k = i - 1;
            chip(c, x + 48 + i * (kw + 3), t + 18, kw, kinds[i], kind == k, mx, my, () -> {
                kind = k;
                scroll = 0;
            });
        }
        // Currency.
        c.drawText(tr, "Moneda", x + 8, t + 38, Theme.FAINT, false);
        String[] curs = {"Todas", "Pokédólares", "Battle P.", "Safari P.", "Cambio"};
        for (int i = 0; i < 5; i++) {
            int k = i - 1;
            chip(c, x + 48 + i * (kw + 3), t + 36, kw, curs[i], cur == k, mx, my, () -> {
                cur = k;
                scroll = 0;
            });
        }
        // Level and price (fields), IVs (fields).
        int half = (w - 16) / 2;
        int fw = (half - 60) / 2;
        c.drawText(tr, "Nivel", x + 8, t + 59, Theme.FAINT, false);
        c.drawText(tr, "Precio", x + 8 + half + 8, t + 59, Theme.FAINT, false);
        c.drawText(tr, "a", x + 8 + 40 + fw + 3, t + 75, Theme.FAINT, false);
        c.drawText(tr, "a", x + 8 + half + 8 + 40 + fw + 3, t + 75, Theme.FAINT, false);
        c.drawText(tr, "IVs mínimos", x + 8, t + 92, Theme.FAINT, false);
        int iw = (w - 16 - 6 * 18) / 6;
        for (int i = 0; i < 6; i++) {
            c.drawText(tr, STATS[i], x + 8 + i * (iw + 18), t + 107, Theme.MUTED, false);
        }
        // Toggles.
        int ty = t + 126;
        int tw = (in - 9) / 4;
        chip(c, x + 8, ty, tw, "Shiny ✦", onlyShiny, mx, my, () -> onlyShiny = !onlyShiny);
        chip(c, x + 8 + tw + 3, ty, tw, "6x31", only6, mx, my, () -> only6 = !only6);
        chip(c, x + 8 + 2 * (tw + 3), ty, tw, "Conectados", onlyOnline, mx, my, () -> onlyOnline = !onlyOnline);
        chip(c, x + 8 + 3 * (tw + 3), ty, in - 3 * (tw + 3), tag < 0 ? "Especialidad" : Trade.TAGS[tag], tag >= 0, mx, my,
                () -> tag = tag + 1 >= Trade.TAGS.length ? -1 : tag + 1);
        // Reset and apply.
        int by = t + ph - 18;
        button(c, x + 8, by, "Reiniciar", 0xFFDC2626, mx, my, () -> {
            kind = -1;
            cur = -1;
            onlyOnline = false;
            onlyShiny = false;
            only6 = false;
            tag = -1;
            lvMin = "";
            lvMax = "";
            priceMin = "";
            priceMax = "";
            java.util.Arrays.fill(ivMin, "");
            screen.relayout();
        });
        String shown = filtered().size() + " anuncios";
        c.drawText(tr, shown, x + (w - tr.getWidth(shown)) / 2, by + 3, Theme.MUTED, false);
        buttonsRight(c, x + w - 8, by, mx, my, "Aplicar", Theme.btn("main"), (Runnable) () -> {
            filterOpen = false;
            scroll = 0;
            screen.relayout();
        });
    }

    private static long parse(String s) {
        try {
            return s.isBlank() ? -1 : Long.parseLong(s.replace(".", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private List<Trade.Listing> filtered() {
        String q = fold(query);
        long lmin = parse(lvMin);
        long lmax = parse(lvMax);
        long pmin = parse(priceMin);
        long pmax = parse(priceMax);
        List<Trade.Listing> out = new ArrayList<>();
        for (Trade.Listing l : Trade.board()) {
            if (kind >= 0 && !l.kind().equals(Trade.KINDS[kind])) {
                continue;
            }
            if (cur >= 0 && !l.cur().equals(Trade.CURS[cur])) {
                continue;
            }
            if (onlyOnline && !l.online() || onlyShiny && !l.shiny() || only6 && l.perfect() < 6) {
                continue;
            }
            if (tag >= 0 && !l.tags().contains(Trade.TAGS[tag])) {
                continue;
            }
            if ((lmin >= 0 || lmax >= 0) && (!l.kind().equals("poke") || lmin >= 0 && l.level() < lmin
                    || lmax >= 0 && l.level() > lmax)) {
                continue;
            }
            if ((pmin >= 0 || pmax >= 0) && (l.price() <= 0 || pmin >= 0 && l.price() < pmin || pmax >= 0 && l.price() > pmax)) {
                continue;
            }
            boolean ivOk = true;
            for (int i = 0; i < 6; i++) {
                long need = parse(ivMin[i]);
                if (need > 0 && (l.ivs() == null || l.ivs()[i] < need)) {
                    ivOk = false;
                    break;
                }
            }
            if (!ivOk) {
                continue;
            }
            if (!q.isEmpty() && !fold(l.title() + " " + l.desc() + " " + l.by()).contains(q)) {
                continue;
            }
            out.add(l);
        }
        Comparator<Trade.Listing> cmp = switch (sort) {
            case 1 -> Comparator.comparingLong(l -> l.price() > 0 ? l.price() : Long.MAX_VALUE);
            case 2 -> Comparator.comparingLong(l -> -l.price());
            default -> Comparator.comparingLong(l -> -l.id());
        };
        out.sort(cmp);
        return out;
    }

    /** The ad rows from {@link #listTop}; {@code own} shows Renovar/Quitar instead of contact buttons. */
    private void drawRows(DrawContext c, List<Trade.Listing> list, int mx, int my, boolean own) {
        int visible = Math.max(1, (y + h - 4 - listTop) / ROW_H);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - visible)));
        Theme.scissor(c, x, listTop, x + w, y + h - 2);
        int ry = listTop;
        for (int i = scroll; i < list.size() && ry < y + h; i++) {
            drawRow(c, list.get(i), x, ry, w, mx, my, own);
            ry += ROW_H;
        }
        c.disableScissor();
        if (list.size() > visible) {
            int trackH = y + h - 4 - listTop;
            int thumb = Math.max(10, trackH * visible / list.size());
            int pos = (trackH - thumb) * scroll / Math.max(1, list.size() - visible);
            Theme.round(c, x + w - 2, listTop + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        if (hoverRow != null && !hoverRow.desc().isBlank()) {
            List<OrderedText> tip = new ArrayList<>(tr.wrapLines(Text.literal(hoverRow.desc()), 200));
            c.drawOrderedTooltip(tr, tip, mx, my);
        }
    }

    private void drawRow(DrawContext c, Trade.Listing l, int rx, int ry, int rw, int mx, int my, boolean own) {
        boolean hover = mx >= rx && mx < rx + rw && my >= ry && my < ry + ROW_H - 3 && my < y + h;
        int accent = l.shiny() ? GOLD : Theme.ACCENT;
        Theme.box(c, rx, ry, rw - 4, ROW_H - 3, Theme.R_CARD, hover ? Theme.CARD_HOVER : Theme.CARD, Theme.BORDER);
        ItemStack icon = switch (l.kind()) {
            case "poke" -> PokeReader.icon(l.species(), l.aspects());
            case "item" -> PokeReader.item(l.item());
            case "service" -> new ItemStack(Items.WRITABLE_BOOK);
            default -> new ItemStack(Items.SPYGLASS);
        };
        c.getMatrices().push();
        c.getMatrices().translate(rx + 4, ry + 4, 0);
        c.getMatrices().scale(1.5f, 1.5f, 1f);
        if (!icon.isEmpty()) {
            c.drawItem(icon, 0, 0);
        }
        c.getMatrices().pop();
        // Buttons on the right, bottom row, with room between them.
        int by = ry + ROW_H - 18;
        List<Object> spec = new ArrayList<>();
        if (own) {
            spec.addAll(List.of("Quitar", 0xFFDC2626, (Runnable) () -> {
                if (!Trade.remove(l.id())) {
                    status("Sin conexión con Amigos.", Theme.DANGER);
                } else {
                    status("Anuncio quitado.", Theme.MUTED);
                }
            }));
            spec.addAll(List.of("Renovar", Theme.btn("main"), (Runnable) () -> {
                if (Trade.renew(l.id())) {
                    status("Renovado: vuelve a durar 3 días.", Theme.SUCCESS);
                } else {
                    status("Sin conexión con Amigos.", Theme.DANGER);
                }
            }));
        } else if (!l.mine()) {
            if (l.online()) {
                spec.addAll(List.of("TP", Theme.btn("tpa"), (Runnable) () -> PlayerActions.tp(l.by(), false, this::status)));
            }
            spec.addAll(List.of("Recado", Theme.btn("msg"), (Runnable) () -> mc.setScreen(
                    new NoteScreen(mc.currentScreen, l.by(), l.id(), l.title(), this::status))));
        }
        if (l.kind().equals("poke") || l.kind().equals("item")) {
            spec.addAll(List.of("Ver", Theme.btn("neutral"), (Runnable) () -> view(l)));
        }
        int left = buttonsRight(c, rx + rw - 8, by, mx, my, spec.toArray());
        // Texts.
        int tx = rx + 32;
        String price = Trade.priceText(l.cur(), l.price(), l.swap());
        if (l.kind().equals("want") && l.price() <= 0 && !"swap".equals(l.cur())) {
            price = "";
        }
        int pw = Math.min(tr.getWidth(price), rw / 2);
        price = tr.trimToWidth(price, pw);
        c.drawText(tr, price, rx + rw - 10 - tr.getWidth(price), ry + 5, l.cur().equals("swap") ? Theme.TEXT : GOLD, false);
        String title = (l.kind().equals("want") ? "Busco: " : "") + l.title() + (l.shiny() ? " ✦" : "");
        c.drawText(tr, tr.trimToWidth(title, rw - 52 - pw), tx, ry + 5, accent, false);
        String sub = l.kind().equals("poke") ? "Nv. " + l.level() + (l.perfect() > 0 ? " · " + l.perfect() + "x31" : "") : l.desc();
        int subW = left - tx - 4;
        String line3 = own ? "Vence en " + Trade.left(l.expires())
                : "de " + l.by() + (l.tags().isEmpty() ? "" : " · " + String.join(", ", l.tags()));
        c.drawText(tr, tr.trimToWidth(sub, subW), tx, ry + 15, Theme.MUTED, false);
        int lineColor = own && l.expires() - System.currentTimeMillis() < 12 * 3_600_000L ? Theme.WARN : Theme.FAINT;
        if (!own && l.online()) {
            Theme.round(c, tx, ry + 25, 4, 4, 2, Theme.SUCCESS);
            c.drawText(tr, tr.trimToWidth(line3, subW - 7), tx + 7, ry + 23, lineColor, false);
        } else {
            c.drawText(tr, tr.trimToWidth(line3, subW), tx, ry + 23, lineColor, false);
        }
        if (hover && mx < left) {
            hoverRow = l;
        }
    }

    /** Opens the card of a Pokémon or item ad. */
    private void view(Trade.Listing l) {
        String from = l.mine() ? "" : l.by();
        Trade.card(l.id(), json -> mc.execute(() -> {
            if (l.kind().equals("poke")) {
                PokeCard card = PokeCard.fromJson(json);
                if (card != null) {
                    mc.setScreen(new PokeCardScreen(mc.currentScreen, card, from));
                }
            } else {
                ItemStack s = PokeShares.itemFrom(json);
                if (s != null) {
                    mc.setScreen(new ItemCardScreen(mc.currentScreen, s, from));
                }
            }
        }));
    }

    private void renderMine(DrawContext c, int mx, int my) {
        List<Trade.Listing> mine = new ArrayList<>();
        for (Trade.Listing l : Trade.board()) {
            if (l.mine()) {
                mine.add(l);
            }
        }
        mine.sort(Comparator.comparingLong(Trade.Listing::expires));
        heading(c, "Tus anuncios", x, y + 4);
        String n = mine.size() + "/15 · duran 3 días";
        c.drawText(tr, n, x + w - tr.getWidth(n), y + 4, Theme.FAINT, false);
        listTop = y + 18;
        if (mine.isEmpty()) {
            String t = !Trade.boardKnown() ? "Abriendo el tablero…" : "No tienes anuncios. Publica uno en Publicar.";
            c.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, listTop + 20, Theme.MUTED, false);
            return;
        }
        drawRows(c, mine, mx, my, true);
    }

    // ---- recados: conversations ----

    private void renderNotes(DrawContext c, int mx, int my) {
        Trade.notesOpened();
        List<Trade.Conversation> convs = Trade.conversations();
        if (convs.isEmpty()) {
            String t = "No tienes recados. Déjale uno a alguien desde un anuncio del Tablero.";
            for (OrderedText line : tr.wrapLines(Text.literal(t), w - 20)) {
                c.drawText(tr, line, x + (w - tr.getWidth(line)) / 2, y + 30, Theme.MUTED, false);
                break;
            }
            return;
        }
        boolean found = false;
        for (Trade.Conversation cv : convs) {
            found |= cv.name().equalsIgnoreCase(convWith == null ? "" : convWith);
        }
        if (!found) {
            convWith = convs.get(0).name();
            reply = "";
            topic = null;
            threadScroll = 0;
            screen.relayout();
            return;
        }
        // People on the left.
        c.fill(x + PEERS + 3, y, x + PEERS + 4, y + h, Theme.BORDER);
        int visible = Math.max(1, h / 24);
        peerScroll = Math.max(0, Math.min(peerScroll, Math.max(0, convs.size() - visible)));
        int py0 = y + 2;
        for (int i = peerScroll; i < convs.size() && py0 + 22 <= y + h; i++) {
            Trade.Conversation cv = convs.get(i);
            boolean sel = cv.name().equalsIgnoreCase(convWith);
            boolean hover = mx >= x && mx < x + PEERS && my >= py0 && my < py0 + 22;
            if (sel || hover) {
                Theme.round(c, x, py0, PEERS, 22, Theme.R_SMALL, sel ? Theme.SELECT : Theme.CARD_HOVER);
            }
            PlayerSkinDrawer.draw(c, PlayerHeads.get(cv.name()), x + 4, py0 + 5, 12);
            int nameW = PEERS - 22 - (cv.unread() > 0 ? 16 : 0);
            c.drawText(tr, tr.trimToWidth(cv.name(), nameW), x + 20, py0 + 3, sel ? Theme.BRIGHT : Theme.TEXT, false);
            c.drawText(tr, tr.trimToWidth(ago(cv.last()), nameW), x + 20, py0 + 12, Theme.FAINT, false);
            if (cv.unread() > 0) {
                String b = Integer.toString(cv.unread());
                Theme.round(c, x + PEERS - 14, py0 + 6, 11, 10, 5, Theme.ACCENT);
                c.drawText(tr, b, x + PEERS - 9 - tr.getWidth(b) / 2, py0 + 7, Theme.ON_ACCENT, false);
            }
            String name = cv.name();
            hits.add(new Hit(x, py0, PEERS, 22, () -> {
                if (!name.equalsIgnoreCase(convWith)) {
                    convWith = name;
                    reply = "";
                    topic = null;
                    threadScroll = 0;
                    screen.relayout();
                }
            }));
            py0 += 24;
        }
        // Conversation on the right.
        Trade.markSeen(convWith);
        int tx = x + PEERS + 8;
        int tw = w - PEERS - 8;
        PlayerSkinDrawer.draw(c, PlayerHeads.get(convWith), tx, y + 3, 12);
        c.drawText(tr, convWith, tx + 16, y + 5, Theme.ACCENT, false);
        String with = convWith;
        List<Object> spec = new ArrayList<>(List.of("Borrar", 0xFFDC2626, (Runnable) () -> {
            if (Trade.deleteConversation(with)) {
                convWith = null;
                status("Conversación borrada.", Theme.MUTED);
                screen.relayout();
            } else {
                status("Sin conexión con Amigos.", Theme.DANGER);
            }
        }));
        if (ModPresence.has(with)) {
            spec.addAll(List.of("MSG", Theme.btn("msg"), (Runnable) () -> screen.openPrivate(with)));
            spec.addAll(List.of("TP", Theme.btn("tpa"), (Runnable) () -> PlayerActions.tp(with, false, this::status)));
        }
        buttonsRight(c, x + w, y + 2, mx, my, spec.toArray());
        c.fill(tx, y + 18, x + w, y + 19, Theme.BORDER);
        // One conversation per ad: chips with each topic, newest first.
        List<Trade.Line> all = Trade.thread(convWith);
        java.util.Map<String, Long> last = new java.util.HashMap<>();
        for (Trade.Line l : all) {
            last.merge(aboutOf(l), l.at(), Math::max);
        }
        List<String> topics = new ArrayList<>(last.keySet());
        topics.sort((a, b) -> Long.compare(last.get(b), last.get(a)));
        if (topic == null || !last.containsKey(topic)) {
            topic = topics.isEmpty() ? "" : topics.get(0);
        }
        int cx = tx;
        for (String t : topics) {
            String label = tr.trimToWidth(t.isEmpty() ? "General" : t, 96);
            int cw = tr.getWidth(label) + 10;
            if (cx + cw > x + w) {
                break;
            }
            boolean sel = t.equals(topic);
            boolean hover = mx >= cx && mx < cx + cw && my >= y + 22 && my < y + 35;
            Theme.box(c, cx, y + 22, cw, 13, Theme.R_SMALL, sel ? Theme.SELECT : hover ? Theme.CARD_HOVER : Theme.CARD,
                    sel ? Theme.withAlpha(Theme.ACCENT, 0xAA) : Theme.BORDER);
            c.drawText(tr, label, cx + 5, y + 25, sel ? GOLD : Theme.MUTED, false);
            hits.add(new Hit(cx, y + 22, cw, 13, () -> {
                topic = t;
                threadScroll = 0;
            }));
            cx += cw + 4;
        }
        List<Trade.Line> lines = new ArrayList<>();
        for (Trade.Line l : all) {
            if (aboutOf(l).equals(topic)) {
                lines.add(l);
            }
        }
        drawThread(c, lines, tx, y + 39, tw, y + h - 40);
        c.drawText(tr, "Ofrecer", tx, y + h - 32, Theme.FAINT, false);
    }

    /** Topic key of a line: the ad title it talks about, or "". */
    private static String aboutOf(Trade.Line l) {
        return Trade.topic(l.note() != null ? l.note().listingTitle() : l.sent().about());
    }

    /** Bubbles: theirs on the left, yours on the right; newest at the bottom. */
    private void drawThread(DrawContext c, List<Trade.Line> lines, int tx, int top, int tw, int bottom) {
        int maxW = Math.max(60, tw * 3 / 4);
        List<int[]> sizes = new ArrayList<>();
        List<List<OrderedText>> texts = new ArrayList<>();
        List<String> heads = new ArrayList<>();
        int total = 0;
        for (Trade.Line l : lines) {
            String text = l.note() != null ? l.note().text() : l.sent().text();
            long price = l.note() != null ? l.note().price() : l.sent().price();
            String cur = l.note() != null ? l.note().cur() : l.sent().cur();
            String head = "";
            if (price > 0) {
                head = (l.note() != null ? "Ofrece " : "Ofreces ") + Trade.priceText(cur, price, "");
            }
            List<OrderedText> wrapped = tr.wrapLines(Text.literal(text), maxW - 10);
            int bw = 0;
            for (OrderedText o : wrapped) {
                bw = Math.max(bw, tr.getWidth(o));
            }
            if (!head.isEmpty()) {
                head = tr.trimToWidth(head, maxW - 10);
                bw = Math.max(bw, tr.getWidth(head));
            }
            int bh = wrapped.size() * 10 + (head.isEmpty() ? 0 : 11) + 6;
            sizes.add(new int[]{bw + 10, bh});
            texts.add(wrapped);
            heads.add(head);
            total += bh + 14;
        }
        int avail = bottom - top;
        int max = Math.max(0, total - avail);
        threadScroll = Math.max(0, Math.min(threadScroll, max));
        int by = bottom - total + threadScroll;
        Theme.scissor(c, tx, top, tx + tw, bottom);
        for (int i = 0; i < lines.size(); i++) {
            Trade.Line l = lines.get(i);
            int[] s = sizes.get(i);
            boolean mine = l.sent() != null;
            int bx = mine ? tx + tw - s[0] - 4 : tx;
            if (by + s[1] + 14 >= top && by <= bottom) {
                Theme.box(c, bx, by, s[0], s[1], Theme.R_CARD, mine ? Theme.withAlpha(Theme.ACCENT, 0x30) : Theme.CARD,
                        mine ? Theme.withAlpha(Theme.ACCENT, 0x80) : Theme.BORDER);
                int ly = by + 4;
                if (!heads.get(i).isEmpty()) {
                    c.drawText(tr, heads.get(i), bx + 5, ly, GOLD, false);
                    ly += 11;
                }
                for (OrderedText o : texts.get(i)) {
                    c.drawText(tr, o, bx + 5, ly, mine ? Theme.BRIGHT : Theme.TEXT, false);
                    ly += 10;
                }
                String when = ago(l.at());
                c.drawText(tr, when, mine ? bx + s[0] - tr.getWidth(when) : bx + 2, by + s[1] + 2, Theme.FAINT, false);
            }
            by += s[1] + 14;
        }
        c.disableScissor();
    }

    private void sendReply() {
        String t = reply.strip();
        if (t.isEmpty() || convWith == null) {
            return;
        }
        long p = 0;
        try {
            p = replyAmount.isBlank() ? 0 : Long.parseLong(replyAmount.replace(".", ""));
        } catch (NumberFormatException ignored) {
            // no offer
        }
        String c = replyCur >= 0 && p > 0 ? Trade.CURS[replyCur] : null;
        if (Trade.note(0, convWith, topic == null ? "" : topic, t, c, c == null ? 0 : p)) {
            reply = "";
            replyAmount = "";
            replyCur = -1;
            threadScroll = 0;
            screen.relayout();
        } else {
            status("Sin conexión con Amigos: no se pudo dejar el recado.", Theme.DANGER);
        }
    }

    private static String ago(long at) {
        long min = Math.max(0, (System.currentTimeMillis() - at) / 60_000L);
        if (min < 1) {
            return "ahora";
        }
        if (min < 60) {
            return "hace " + min + " min";
        }
        if (min < 24 * 60) {
            return "hace " + min / 60 + " h";
        }
        return "hace " + min / (24 * 60) + " d";
    }

    // ---- publish ----

    private void renderPublish(DrawContext c, int mx, int my) {
        int kw = (w - 9) / 4;
        for (int i = 0; i < Trade.KINDS.length; i++) {
            int k = i;
            chip(c, x + i * (kw + 3), y + 4, i == 3 ? w - 3 * (kw + 3) : kw, i == 1 ? "Ítem" : i == 2 ? "Servicio" : Trade.KIND_NAMES[i],
                    pKind == i, mx, my, () -> {
                        if (pKind != k) {
                            pKind = k;
                            screen.relayout();
                        }
                    });
        }
        int fy = y + 26;
        if (pKind < 2) {
            boolean hover = mx >= x && mx < x + w && my >= fy && my < fy + 40;
            Theme.box(c, x, fy, w, 40, Theme.R_CARD, hover ? Theme.CARD_HOVER : Theme.CARD,
                    hover ? Theme.withAlpha(Theme.ACCENT, 0xAA) : Theme.BORDER);
            ItemStack icon = pKind == 0 ? pPoke == null ? ItemStack.EMPTY : PokeReader.icon(pPoke) : pItem;
            String name = pKind == 0 ? pPoke == null ? "" : pPoke.shown() + (pPoke.shiny() ? " ✦" : "")
                    : pItem.isEmpty() ? "" : pItem.getName().getString() + (pItem.getCount() > 1 ? " ×" + pItem.getCount() : "");
            if (icon.isEmpty()) {
                String t = pKind == 0 ? "Clic para elegir el Pokémon" : "Clic para elegir el ítem";
                c.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, fy + 16, Theme.DIM, false);
            } else {
                c.getMatrices().push();
                c.getMatrices().translate(x + 6, fy + 4, 0);
                c.getMatrices().scale(2f, 2f, 1f);
                c.drawItem(icon, 0, 0);
                c.getMatrices().pop();
                c.drawText(tr, tr.trimToWidth(name, w - 60), x + 44, fy + 10,
                        pPoke != null && pKind == 0 && pPoke.shiny() ? GOLD : Theme.BRIGHT, false);
                String sub = pKind == 0 ? "Nv. " + pPoke.level() + " · " + pPoke.nature() + " · IVs " + pPoke.ivTotal() + "/186"
                        : "Clic para cambiar";
                c.drawText(tr, tr.trimToWidth(sub, w - 60), x + 44, fy + 22, Theme.MUTED, false);
            }
            hits.add(new Hit(x, fy, w, 40, this::pick));
        } else {
            c.drawText(tr, pKind == 2 ? "Servicio" : "Lo que buscas", x, fy, Theme.FAINT, false);
        }
        c.drawText(tr, "Descripción", x, fy + 43, Theme.FAINT, false);
        c.drawText(tr, pKind == 3 ? "Pagarías" : "Precio", x, fy + 77, Theme.FAINT, false);
        String tags = Profiles.own().tags().isEmpty() ? "Pon tus especialidades en tu perfil para salir en los filtros."
                : "Tus especialidades: " + String.join(", ", Profiles.own().tags());
        c.drawText(tr, tr.trimToWidth(tags, w - 110), x, fy + 136, Theme.FAINT, false);
    }

    private void pick() {
        if (pKind == 0) {
            mc.setScreen(new PokemonPickerScreen(mc.currentScreen, "", card -> pPoke = card));
        } else {
            mc.setScreen(new ItemPickerScreen(mc.currentScreen, "el tablero", stack -> pItem = stack));
        }
    }

    private void publish() {
        JsonObject d = new JsonObject();
        d.addProperty("k", Trade.KINDS[pKind]);
        if (pKind == 0) {
            if (pPoke == null) {
                status("Elige el Pokémon que quieres anunciar.", Theme.DANGER);
                return;
            }
            d.addProperty("t", pPoke.name());
            d.addProperty("sh", pPoke.shiny());
            d.addProperty("pf", pPoke.perfect());
            d.addProperty("lv", pPoke.level());
            d.addProperty("sp", pPoke.species());
            JsonArray as = new JsonArray();
            pPoke.aspects().forEach(as::add);
            d.add("as", as);
            JsonArray iv = new JsonArray();
            for (int v : pPoke.ivs()) {
                iv.add(v);
            }
            d.add("iv", iv);
            d.add("card", pPoke.toJson());
        } else if (pKind == 1) {
            if (pItem.isEmpty()) {
                status("Elige el ítem que quieres anunciar.", Theme.DANGER);
                return;
            }
            JsonObject card = PokeShares.itemCard(pItem);
            if (card == null) {
                status("Ese ítem tiene demasiados datos para anunciarlo.", Theme.DANGER);
                return;
            }
            d.addProperty("t", pItem.getName().getString() + (pItem.getCount() > 1 ? " ×" + pItem.getCount() : ""));
            d.addProperty("it", Registries.ITEM.getId(pItem.getItem()).toString());
            d.add("card", card);
        } else {
            if (pTitle.isBlank()) {
                status(pKind == 2 ? "Escribe qué servicio ofreces." : "Escribe qué buscas.", Theme.DANGER);
                return;
            }
            d.addProperty("t", pTitle.strip());
            d.addProperty("sh", pTitle.toLowerCase(Locale.ROOT).contains("shiny"));
        }
        d.addProperty("d", pDesc.strip());
        String c = Trade.CURS[pCur];
        d.addProperty("cur", c);
        if (c.equals("swap")) {
            d.addProperty("sw", pSwap.strip());
        } else {
            d.addProperty("p", Math.max(0, parse(pAmount)));
        }
        JsonArray tg = new JsonArray();
        Profiles.own().tags().forEach(tg::add);
        d.add("tags", tg);
        if (!Trade.publish(d)) {
            status("Sin conexión con Amigos: no se pudo publicar.", Theme.DANGER);
            return;
        }
        status("Anuncio publicado por 3 días.", Theme.SUCCESS);
        pPoke = null;
        pItem = ItemStack.EMPTY;
        pTitle = "";
        pDesc = "";
        pAmount = "";
        pSwap = "";
        tab = 2;
        screen.relayout();
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        for (Hit hit : hits) {
            if (mx >= hit.x() && mx < hit.x() + hit.w() && my >= hit.y() && my < hit.y() + hit.h()) {
                mc.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(
                        net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1f));
                hit.action().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (tab == 1 || tab == 0 && filterOpen) {
            return false;
        }
        if (tab == 3) {
            if (mx < x + PEERS) {
                peerScroll += amount < 0 ? 1 : -1;
            } else {
                threadScroll += amount > 0 ? 12 : -12;
            }
            return true;
        }
        scroll += amount < 0 ? 1 : -1;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)
                && tab == 3 && replyField != null && replyField.isFocused()) {
            sendReply();
            return true;
        }
        return false;
    }

    @Override
    public void tick() {
        // Keeps the board and the notes fresh while open (at most once a minute).
        if (tab != 1) {
            ask(false);
        }
    }

    private static String fold(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).strip();
    }
}
