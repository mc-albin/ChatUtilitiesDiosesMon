package chatutilities.ui.section;

import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.ModConfig;
import chatutilities.core.info.Protections;
import chatutilities.ui.IconPickerScreen;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.command.CommandSource;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The player's protections as cards, read from the server's own {@code /p list} answer: one click
 * sends {@code /p tp <id>}. "Aquí" shows the {@code /p info} answer for where you stand. The
 * player can group protections in their own categories (in their own order) and give each one an
 * icon. Which sub-commands exist is read from the server's command tree (verified: info, tp and
 * alias take the id), so only real commands are sent.
 */
public class ProtectionsSection extends Section {
    private static final int CARD_H = 46;
    private static final int GAP = 6;
    private static final int ROW_H = 16;
    private static final int CHIP_GAP = 4;
    /** Categories of protections are kept with the home ones, under this tab number. */
    private static final int CAT_TAB = 2;
    private static final long MIN_ASK_MS = 4_000L;

    private int tab;
    private int scroll;
    private String query = "";
    private long askedList;
    private long askedInfo;
    private String lastNotice = "";
    private long lastInfoAt;
    /** Protection whose alias is being written, or null. */
    private String aliasFor;
    private UiField aliasField;
    private static boolean treeLogged;

    /** Category shown (index into the config list), -1 for all; and whether it is being edited. */
    private int cat = -1;
    private boolean editing;
    /** "Editar" is on: icons, names and order; off, a click anywhere on a card goes there. */
    private boolean arranging;
    private final List<int[]> chips = new ArrayList<>();

    /** Cards on screen: x, y, w, h and the entry. */
    private final List<int[]> cards = new ArrayList<>();
    private final List<Protections.Entry> cardEntries = new ArrayList<>();
    /** Small corner buttons on hovered cards: x, y, w, h, kind (0 info, 1 alias), card index. */
    private final List<int[]> minis = new ArrayList<>();
    private String dragId;
    private double dragX;
    private double dragY;
    private boolean dragMoved;

    @Override
    public String id() {
        return "protections";
    }

    @Override
    public String title() {
        return "Protecciones";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("protecciones");
    }

    @Override
    public List<String> tabs() {
        return List.of("Mis protecciones", "Aquí");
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
            aliasFor = null;
            editing = false;
            screen.relayout();
            autoAsk();
        }
    }

    @Override
    public void onShow() {
        autoAsk();
    }

    // ---- the server's command tree ----

    private static CommandNode<CommandSource> node(String... path) {
        ClientPlayNetworkHandler h = MinecraftClient.getInstance().getNetworkHandler();
        if (h == null) {
            return null;
        }
        CommandNode<CommandSource> n = h.getCommandDispatcher().getRoot();
        for (String p : path) {
            n = n == null ? null : n.getChild(p);
        }
        return n;
    }

    private static boolean has(String sub) {
        return node("p", sub) != null;
    }

    /** How many arguments follow "/p <sub>" in the longest chain of the tree. */
    private static int args(String sub) {
        CommandNode<CommandSource> n = node("p", sub);
        int depth = 0;
        while (n != null && !n.getChildren().isEmpty()) {
            n = n.getChildren().iterator().next();
            depth++;
        }
        return depth;
    }

    /** Writes once to latest.log the sub-commands of /p and their arguments, to learn the syntax. */
    private static void logTree() {
        if (treeLogged) {
            return;
        }
        CommandNode<CommandSource> p = node("p");
        if (p == null) {
            return;
        }
        treeLogged = true;
        StringBuilder b = new StringBuilder("[ChatUtilities] /p:");
        for (CommandNode<CommandSource> c : p.getChildren()) {
            b.append("\n  ").append(c.getUsageText());
            CommandNode<CommandSource> n = c;
            while (!n.getChildren().isEmpty()) {
                n = n.getChildren().iterator().next();
                b.append(' ').append(n.getUsageText());
            }
        }
        System.out.println(b);
    }

    private void autoAsk() {
        long now = System.currentTimeMillis();
        logTree();
        // The list is kept between sessions: asked again only when there is none yet or something changed it.
        if (tab == 0 && (Protections.list() == null || Protections.stale()) && !Protections.listLoading(now)
                && now - askedList > MIN_ASK_MS) {
            askList(false);
        } else if (tab == 1 && !Protections.infoLoading(now) && now - askedInfo > MIN_ASK_MS
                && (Protections.info() == null || now - Protections.info().time() > 15_000L)) {
            askInfo();
        }
    }

    private void askList(boolean force) {
        long now = System.currentTimeMillis();
        if (!has("list") || !force && now - askedList < MIN_ASK_MS) {
            return;
        }
        askedList = now;
        ServerCommands.send("p list");
    }

    private void askInfo() {
        if (!has("info")) {
            return;
        }
        askedInfo = System.currentTimeMillis();
        ServerCommands.send("p info");
    }

    private void teleport(String id) {
        ServerCommands.send("p tp " + id);
        mc.setScreen(null);
    }

    private static String alias(String id) {
        return ModConfig.get().protAliases.getOrDefault(id.toUpperCase(Locale.ROOT), "");
    }

    private static String iconKey(String id) {
        return "prot:" + id.toUpperCase(Locale.ROOT);
    }

    private static ItemStack iconOf(Protections.Entry e) {
        return IconPickerScreen.icon(iconKey(e.id()), e.owner() ? new ItemStack(Items.GOLDEN_HELMET) : chatutilities.ui.Art.of("protecciones"));
    }

    // ---- categories ----

    private static List<ModConfig.HomeCategory> cats() {
        return ModConfig.get().homeCats;
    }

    private ModConfig.HomeCategory category() {
        List<ModConfig.HomeCategory> all = cats();
        if (cat < 0 || cat >= all.size() || all.get(cat).tab != CAT_TAB) {
            cat = -1;
            editing = false;
            return null;
        }
        return all.get(cat);
    }

    private void newCategory() {
        cats().add(new ModConfig.HomeCategory("", CAT_TAB));
        cat = cats().size() - 1;
        editing = true;
        arranging = false;
        scroll = 0;
        ModConfig.save();
        screen.relayout();
    }

    private void finishEdit() {
        ModConfig.HomeCategory hc = category();
        if (hc != null) {
            if (hc.name.isBlank()) {
                int n = 0;
                for (ModConfig.HomeCategory other : cats()) {
                    if (other.tab == CAT_TAB) {
                        n++;
                    }
                }
                hc.name = "Categoría " + n;
            }
            hc.name = hc.name.strip();
        }
        editing = false;
        ModConfig.save();
        screen.relayout();
    }

    private void deleteCategory() {
        ModConfig.HomeCategory hc = category();
        if (hc != null) {
            cats().remove(hc);
        }
        cat = -1;
        editing = false;
        scroll = 0;
        ModConfig.save();
        screen.relayout();
    }

    // ---- widgets ----

    private void addSearch(int sx, int sw) {
        UiField search = add(new UiField(tr, sx, y + 2, sw, ROW_H, "Buscar…"));
        search.setMaxLength(32);
        search.setText(query);
        search.setChangedListener(s -> {
            query = s;
            scroll = 0;
        });
    }

    /** Left edge of the buttons on the "Aquí" tab. */
    private int infoLeft;

    @Override
    public int minBodyH() {
        return 150;
    }

    @Override
    protected void build() {
        aliasField = null;
        if (tab == 1) {
            int qw = Math.min(120, tr.getWidth("Consultar aquí") + 16);
            add(new UiButton(x + w - qw, y + 2, qw, ROW_H, "Consultar aquí", UiButton.Style.ACCENT, this::askInfo));
            infoLeft = x + w - qw;
            Protections.Info in = Protections.info();
            if (in != null && !in.none() && !in.name().isEmpty() && has("tp")) {
                int gw = tr.getWidth("Ir aquí") + 16;
                infoLeft -= gw + 4;
                add(new UiButton(infoLeft, y + 2, gw, ROW_H, "Ir aquí", UiButton.Style.NORMAL,
                        () -> teleport(in.name())));
            }
            return;
        }
        ModConfig.HomeCategory hc = category();
        if (editing && hc != null) {
            int fw = Math.min(150, w / 3);
            UiField name = add(new UiField(tr, x, y + 2, fw, ROW_H, "Nombre de la categoría"));
            name.setMaxLength(24);
            name.setText(hc.name);
            name.setChangedListener(s -> hc.name = s);
            int bx = x + fw + 6;
            add(new UiButton(bx, y + 2, 46, ROW_H, "Listo", UiButton.Style.SUCCESS, this::finishEdit));
            add(new UiButton(bx + 50, y + 2, 50, ROW_H, "Borrar", UiButton.Style.DANGER, this::deleteCategory)
                    .tooltip("Borrar esta categoría (las protecciones no se tocan)"));
            int sx = bx + 106;
            if (x + w - sx >= 60) {
                addSearch(sx, Math.min(160, x + w - sx));
            }
            return;
        }
        addSearch(x + w - (hc != null ? 196 : 174), 106);
        add(new UiButton(x + w - 64, y + 2, 44, ROW_H, arranging ? "Listo" : "Editar",
                arranging ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                    arranging = !arranging;
                    aliasFor = null;
                    screen.relayout();
                }).tooltip(arranging ? "Terminar de editar" : "Cambiar íconos, nombres y orden"));
        add(new UiButton(x + w - 18, y + 2, 18, ROW_H, "↻", UiButton.Style.NORMAL, () -> askList(true))
                .tooltip("Actualizar"));
        if (hc != null) {
            add(new UiButton(x + w - 86, y + 2, 18, ROW_H, "✎", UiButton.Style.NORMAL, () -> {
                editing = true;
                arranging = false;
                screen.relayout();
            }).tooltip("Editar categoría"));
        }
        if (aliasFor != null) {
            int fy = y + h - ROW_H;
            int lw = tr.getWidth("Alias de " + aliasFor + ":") + 6;
            int fw = Math.min(160, w - lw - 120);
            aliasField = add(new UiField(tr, x + lw, fy, fw, ROW_H, "Nuevo alias"));
            aliasField.setMaxLength(24);
            aliasField.setText(alias(aliasFor));
            int bx = x + lw + fw + 6;
            add(new UiButton(bx, fy, 58, ROW_H, "Guardar", UiButton.Style.SUCCESS, this::saveAlias));
            add(new UiButton(bx + 62, fy, 18, ROW_H, "✕", UiButton.Style.NORMAL, () -> {
                aliasFor = null;
                screen.relayout();
            }).tooltip("Cancelar"));
        }
    }

    private void saveAlias() {
        if (aliasFor == null || aliasField == null) {
            return;
        }
        String a = aliasField.getText().strip();
        if (a.isEmpty() || a.contains(" ")) {
            status("El alias debe ser una sola palabra.", Theme.WARN);
            return;
        }
        ServerCommands.send("p alias " + aliasFor + " " + a);
        status("Alias enviado: " + a, Theme.SUCCESS);
        aliasFor = null;
        screen.relayout();
    }

    @Override
    public void tick() {
        String n = Protections.notice(System.currentTimeMillis());
        if (!n.isEmpty() && !n.equals(lastNotice)) {
            status(n, Theme.WARN);
        }
        lastNotice = n;
        // A new /p info answer may bring the "Ir aquí" button.
        Protections.Info in = Protections.info();
        long at = in == null ? 0 : in.time();
        if (tab == 1 && at != lastInfoAt) {
            screen.relayout();
        }
        lastInfoAt = at;
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        cards.clear();
        cardEntries.clear();
        minis.clear();
        chips.clear();
        if (node("p") == null) {
            wrap(c, "Las protecciones no están disponibles aquí.", x + 2, y + 6, w - 4, Theme.FAINT);
            return;
        }
        if (tab == 0) {
            renderList(c, mouseX, mouseY);
        } else {
            renderInfo(c);
        }
        drawStatus(c, x, y + h - 10);
    }

    private boolean matches(Protections.Entry e) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        return q.isEmpty() || e.id().toLowerCase(Locale.ROOT).contains(q) || alias(e.id()).toLowerCase(Locale.ROOT).contains(q);
    }

    /** "Todas", the player's categories and "+", wrapping onto more rows; returns the bottom. */
    private int drawChips(DrawContext c, int mouseX, int mouseY) {
        int right = x + w - (category() != null ? 202 : 180);
        int cx = x;
        int cy = y + 2;
        List<Integer> wanted = new ArrayList<>();
        wanted.add(-1);
        for (int i = 0; i < cats().size(); i++) {
            if (cats().get(i).tab == CAT_TAB) {
                wanted.add(i);
            }
        }
        wanted.add(-2);
        for (int idx : wanted) {
            String label = idx == -1 ? "Todas" : idx == -2 ? "+" : cats().get(idx).name;
            if (label.isBlank()) {
                label = "Sin nombre";
            }
            label = tr.trimToWidth(label, 90);
            int cw = idx == -2 ? ROW_H + 2 : tr.getWidth(label) + 14;
            if (cx + cw > right && cx > x) {
                cx = x;
                cy += ROW_H + CHIP_GAP;
                right = x + w;
            }
            boolean sel = idx == cat;
            boolean hover = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + ROW_H;
            Theme.box(c, cx, cy, cw, ROW_H, ROW_H / 2, sel ? Theme.SELECT : hover ? Theme.CARD_HOVER : Theme.CARD,
                    sel ? Theme.withAlpha(Theme.ACCENT, 0xC0) : hover ? Theme.BORDER_STRONG : Theme.BORDER);
            int color = sel ? Theme.ACCENT : idx == -2 ? Theme.MUTED : hover ? Theme.BRIGHT : Theme.TEXT;
            c.drawText(tr, label, cx + (cw - tr.getWidth(label)) / 2, cy + 4, color, false);
            chips.add(new int[]{cx, cy, cw, ROW_H, idx});
            cx += cw + CHIP_GAP;
        }
        return cy + ROW_H;
    }

    private void renderList(DrawContext c, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        List<Protections.Entry> all = Protections.list();
        ModConfig.HomeCategory hc = category();
        int top;
        if (editing && hc != null) {
            c.drawText(tr, tr.trimToWidth("Toca las protecciones para añadirlas o quitarlas. El número es su orden.", w - 4),
                    x + 2, y + 24, Theme.MUTED, false);
            top = y + 38;
        } else {
            top = drawChips(c, mouseX, mouseY) + 8;
        }
        if (Protections.listLoading(now)) {
            String wait = "Cargando…";
            c.drawText(tr, wait, x + w - tr.getWidth(wait), y + h - 9, Theme.FAINT, false);
        }
        int bottom = aliasFor != null ? y + h - ROW_H - 6 : y + h - 10;
        if (aliasFor != null) {
            c.drawText(tr, "Alias de " + aliasFor + ":", x, y + h - ROW_H + 4, Theme.MUTED, false);
        }
        if (all == null) {
            c.drawText(tr, has("list") ? "Cargando tus protecciones…" : "La lista de protecciones no está disponible.", x + 2, top + 4,
                    Theme.FAINT, false);
            return;
        }
        int cols = Math.max(2, Math.min(5, (w + GAP) / (120 + GAP)));
        int cw = (w - GAP * (cols - 1)) / cols;
        // Rows of the grid: headings (Strings) and lines of cards.
        List<Object> rows = new ArrayList<>();
        if (hc != null && !editing) {
            List<Protections.Entry> group = new ArrayList<>();
            for (String id : hc.homes) {
                for (Protections.Entry e : all) {
                    if (e.id().equalsIgnoreCase(id) && matches(e)) {
                        group.add(e);
                    }
                }
            }
            for (int i = 0; i < group.size(); i += cols) {
                rows.add(group.subList(i, Math.min(group.size(), i + cols)));
            }
        } else {
            for (boolean owner : new boolean[]{true, false}) {
                List<Protections.Entry> group = new ArrayList<>();
                for (Protections.Entry e : all) {
                    if (e.owner() == owner && matches(e)) {
                        group.add(e);
                    }
                }
                if (group.isEmpty()) {
                    continue;
                }
                rows.add((owner ? "Dueño de" : "Miembro de") + " (" + group.size() + ")");
                for (int i = 0; i < group.size(); i += cols) {
                    rows.add(group.subList(i, Math.min(group.size(), i + cols)));
                }
            }
        }
        if (rows.isEmpty()) {
            String msg = !query.isBlank() ? "Ninguna coincide con «" + query.strip() + "»."
                    : hc != null && !editing ? "Categoría vacía: pulsa ✎ para elegir sus protecciones."
                    : "No tienes protecciones.";
            c.drawText(tr, msg, x + 2, top + 4, Theme.FAINT, false);
            return;
        }
        scroll = Math.max(0, Math.min(scroll, rows.size() - 1));
        boolean canTp = has("tp");
        boolean infoById = args("info") > 0;
        boolean aliasById = args("alias") >= 2;
        Protections.Entry dropOn = null;
        int cy = top;
        for (int r = scroll; r < rows.size(); r++) {
            Object row = rows.get(r);
            if (row instanceof String head) {
                if (cy + 12 > bottom) {
                    break;
                }
                c.drawText(tr, head, x + 2, cy + 2, Theme.ACCENT, false);
                cy += 14;
                continue;
            }
            if (cy + CARD_H > bottom) {
                break;
            }
            @SuppressWarnings("unchecked")
            List<Protections.Entry> line = (List<Protections.Entry>) row;
            for (int i = 0; i < line.size(); i++) {
                Protections.Entry e = line.get(i);
                int cx = x + i * (cw + GAP);
                boolean inCard = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + CARD_H;
                boolean hover = dragId == null && inCard;
                int order = editing && hc != null ? indexOf(hc.homes, e.id()) : -1;
                boolean picked = order >= 0;
                boolean lifted = dragMoved && e.id().equals(dragId);
                if (dragMoved && inCard) {
                    dropOn = e;
                }
                int fill = lifted ? Theme.withAlpha(Theme.BASE, 0x40) : picked ? Theme.SELECT : hover ? Theme.CARD_HOVER : Theme.CARD;
                int border = dragMoved && inCard || picked ? Theme.withAlpha(Theme.ACCENT, 0xD0)
                        : hover ? Theme.withAlpha(Theme.ACCENT, 0xC0) : Theme.BORDER;
                Theme.box(c, cx, cy, cw, CARD_H, Theme.R_CARD, fill, border);
                if (!lifted) {
                    drawCard(c, e, cx, cy, cw, hover, picked, mouseX, mouseY);
                }
                if (picked) {
                    String num = Integer.toString(order + 1);
                    int nw = Math.max(11, tr.getWidth(num) + 6);
                    Theme.round(c, cx + cw - nw - 3, cy + 3, nw, 11, 5, Theme.ACCENT);
                    c.drawText(tr, num, cx + cw - nw - 3 + (nw - tr.getWidth(num)) / 2, cy + 5, Theme.ON_ACCENT, false);
                }
                int idx = cardEntries.size();
                cards.add(new int[]{cx, cy, cw, CARD_H});
                cardEntries.add(e);
                if (hover && !editing) {
                    int mx = cx + cw - 16;
                    if (arranging && aliasById && e.owner()) {
                        drawMini(c, mx, cy + 4, "✎", mouseX, mouseY);
                        minis.add(new int[]{mx, cy + 4, 13, 13, 1, idx});
                    }
                    if (!arranging && infoById) {
                        drawMini(c, mx, cy + 4, "i", mouseX, mouseY);
                        minis.add(new int[]{mx, cy + 4, 13, 13, 0, idx});
                    }
                }
            }
            cy += CARD_H + GAP;
        }
        if (arranging && !editing && dragId == null) {
            String hint = "Clic en el ícono para cambiarlo" + (hc != null ? " \u00b7 arrastra para ordenar" : "");
            c.drawText(tr, hint, x, y + h - 9, Theme.FAINT, false);
        }
        if (dragMoved && dragId != null) {
            for (Protections.Entry e : all) {
                if (e.id().equals(dragId)) {
                    int gx = (int) dragX - cw / 2;
                    int gy = (int) dragY - CARD_H / 2;
                    var m = c.getMatrices();
                    m.push();
                    m.translate(0, 0, 200);
                    Theme.box(c, gx, gy, cw, CARD_H, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xE0),
                            Theme.withAlpha(Theme.ACCENT, 0xD0));
                    drawCard(c, e, gx, gy, cw, true, false, -1, -1);
                    m.pop();
                    break;
                }
            }
        }
        if (!canTp) {
            line(c, "Ir a las protecciones no está disponible aquí.", x + 2, bottom - 10, w - 4, Theme.FAINT);
        }
    }

    private static int indexOf(List<String> ids, String id) {
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i).equalsIgnoreCase(id)) {
                return i;
            }
        }
        return -1;
    }

    /** Icon (with "Editar" on, a click changes it), alias or id, coordinates and size. */
    private void drawCard(DrawContext c, Protections.Entry e, int cx, int cy, int cw, boolean hover, boolean picked,
                          int mouseX, int mouseY) {
        boolean onIcon = arranging && !editing && mouseX >= cx + 3 && mouseX < cx + 23 && mouseY >= cy + 3 && mouseY < cy + 23;
        if (onIcon) {
            Theme.box(c, cx + 3, cy + 3, 20, 20, 3, Theme.SELECT, Theme.withAlpha(Theme.ACCENT, 0xC0));
        }
        chatutilities.ui.Art.draw(c, iconOf(e), cx + 5, cy + 5);
        String al = alias(e.id());
        String title = tr.trimToWidth(al.isEmpty() ? e.id() : al, cw - 44);
        c.drawText(tr, title, cx + 25, cy + 5, picked ? Theme.ACCENT : hover ? Theme.BRIGHT : Theme.TEXT, false);
        if (!al.isEmpty()) {
            c.drawText(tr, tr.trimToWidth(e.id(), cw - 44), cx + 25, cy + 15, Theme.DIM, false);
        }
        String pos = e.x() + ", " + e.y() + ", " + e.z();
        c.drawText(tr, tr.trimToWidth(pos, cw - 10), cx + 5, cy + 26, Theme.MUTED, false);
        c.drawText(tr, e.size(), cx + 5, cy + 36, Theme.FAINT, false);
    }

    private void drawMini(DrawContext c, int mx, int my, String text, int mouseX, int mouseY) {
        boolean on = mouseX >= mx && mouseX < mx + 13 && mouseY >= my && mouseY < my + 13;
        Theme.box(c, mx, my, 13, 13, 3, on ? Theme.SELECT : Theme.withAlpha(Theme.BASE, 0xD0), Theme.BORDER_STRONG);
        c.drawText(tr, text, mx + (13 - tr.getWidth(text)) / 2 + 1, my + 3, on ? Theme.ACCENT : Theme.TEXT, false);
    }

    private void renderInfo(DrawContext c) {
        long now = System.currentTimeMillis();
        Protections.Info in = Protections.info();
        // Left of the buttons only: shorter when narrow, hidden when there is no room.
        int room = infoLeft - x - 8;
        String lead = Protections.infoLoading(now) ? "Consultando…"
                : tr.getWidth("La protección donde estás parado.") <= room ? "La protección donde estás parado." : "Aquí";
        if (tr.getWidth(lead) <= room) {
            c.drawText(tr, lead, x + 2, y + 6, lead.equals("Consultando…") ? Theme.FAINT : Theme.MUTED, false);
        }
        int top = y + 26;
        if (in == null) {
            if (!has("info")) {
                wrap(c, "Consultar protecciones no está disponible aquí.", x + 2, top + 4, w - 4, Theme.FAINT);
            }
            return;
        }
        if (in.none()) {
            wrap(c, "No hay ninguna protección en tu posición.", x + 2, top + 4, w - 4, Theme.TEXT);
            return;
        }
        int bottom = y + h - 14;
        Theme.box(c, x, top, w, bottom - top, Theme.R_CARD, Theme.CARD, Theme.BORDER);
        // Header: icon on a soft plate, alias in bold (or the id), the id beside it, then size and date.
        Theme.box(c, x + 8, top + 8, 28, 28, Theme.R_SMALL, Theme.SELECT, Theme.withAlpha(Theme.ACCENT, 0x80));
        chatutilities.ui.Art.draw(c, IconPickerScreen.icon(iconKey(in.name()), chatutilities.ui.Art.of("protecciones")), x + 14, top + 14);
        String al = alias(in.name());
        net.minecraft.text.Text title = net.minecraft.text.Text.literal(al.isEmpty() ? in.name() : al)
                .formatted(net.minecraft.util.Formatting.BOLD);
        c.drawText(tr, title, x + 44, top + 10, Theme.ACCENT, false);
        if (!al.isEmpty()) {
            c.drawText(tr, in.name(), x + 48 + tr.getWidth(title), top + 10, Theme.DIM, false);
        }
        int px = x + 44;
        px = pill(c, px, top + 23, in.size(), Theme.INFO);
        if (!in.created().isEmpty()) {
            String made = "Creada " + in.created();
            if (px + 4 + tr.getWidth(made) + 10 > x + w - 6) {
                made = in.created();
            }
            if (px + 4 + tr.getWidth(made) + 10 <= x + w - 6) {
                pill(c, px + 4, top + 23, made, Theme.MUTED);
            }
        }
        int ly = top + 44;
        c.fill(x + 8, ly, x + w - 8, ly + 1, Theme.BORDER);
        ly += 8;
        // Place: two columns when there is room.
        int half = (w - 24) / 2;
        if (half >= tr.getWidth(in.borders()) + 4 || w < 200) {
            place(c, x + 10, ly, half, "Ubicación", in.location());
            place(c, x + 14 + half, ly, half, "Bordes", in.borders());
        } else {
            // Narrow: the borders under the location, the full width each.
            place(c, x + 10, ly, w - 20, "Ubicación", in.location());
            ly += 26;
            place(c, x + 10, ly, w - 20, "Bordes", in.borders());
        }
        ly += 26;
        c.fill(x + 8, ly, x + w - 8, ly + 1, Theme.BORDER);
        ly += 8;
        // People: each role in its own color, every name on a small pill.
        ly = people(c, ly, bottom, "Dueños", in.owners(), Theme.GOLD);
        ly = people(c, ly, bottom, "Veteranos", in.veterans(), 0xFFC084FC);
        people(c, ly, bottom, "Miembros", in.members(), Theme.INFO);
    }

    /** Small rounded tag; returns where the next one can start. */
    private int pill(DrawContext c, int px, int py, String text, int color) {
        int pw = tr.getWidth(text) + 10;
        Theme.box(c, px, py, pw, 12, 6, Theme.withAlpha(color, 0x26), Theme.withAlpha(color, 0x90));
        c.drawText(tr, text, px + 5, py + 2, color, false);
        return px + pw;
    }

    private void place(DrawContext c, int px, int py, int pw, String label, String value) {
        c.drawText(tr, net.minecraft.text.Text.literal(label).formatted(net.minecraft.util.Formatting.BOLD), px, py,
                Theme.MUTED, false);
        c.drawText(tr, tr.trimToWidth(value.isEmpty() ? "—" : value, pw), px, py + 12, Theme.BRIGHT, false);
    }

    /** "Dueños · 5" in the role color, then the names as pills that wrap; returns the next line. */
    private int people(DrawContext c, int ly, int bottom, String label, String names, int color) {
        if (names.isBlank() || ly + 12 > bottom) {
            return ly;
        }
        String[] list = names.split("\\s*,\\s*");
        net.minecraft.text.Text head = net.minecraft.text.Text.literal(label).formatted(net.minecraft.util.Formatting.BOLD);
        Theme.round(c, x + 10, ly + 2, 3, 8, 1, color);
        c.drawText(tr, head, x + 17, ly + 2, color, false);
        c.drawText(tr, Integer.toString(list.length), x + 21 + tr.getWidth(head), ly + 2, Theme.DIM, false);
        ly += 14;
        int px = x + 17;
        for (String n : list) {
            String name = n.strip();
            if (name.isEmpty()) {
                continue;
            }
            int pw = tr.getWidth(name) + 10;
            if (px + pw > x + w - 10 && px > x + 17) {
                px = x + 17;
                ly += 15;
            }
            if (ly + 12 > bottom) {
                return ly;
            }
            px = pill(c, px, ly, name, color) + 4;
        }
        return ly + 20;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (tab != 0) {
            return false;
        }
        if (button == 0 && !editing) {
            for (int[] ch : chips) {
                if (mx >= ch[0] && mx < ch[0] + ch[2] && my >= ch[1] && my < ch[1] + ch[3]) {
                    if (ch[4] == -2) {
                        newCategory();
                    } else if (ch[4] != cat) {
                        cat = ch[4];
                        scroll = 0;
                        screen.relayout();
                    }
                    return true;
                }
            }
            for (int[] m : minis) {
                if (mx >= m[0] && mx < m[0] + m[2] && my >= m[1] && my < m[1] + m[3]) {
                    Protections.Entry e = cardEntries.get(m[5]);
                    if (m[4] == 0) {
                        askedInfo = System.currentTimeMillis();
                        ServerCommands.send("p info " + e.id());
                        tab = 1;
                    } else {
                        aliasFor = e.id();
                    }
                    screen.relayout();
                    return true;
                }
            }
        }
        ModConfig.HomeCategory hc = category();
        for (int i = 0; i < cards.size(); i++) {
            int[] r = cards.get(i);
            if (mx < r[0] || mx >= r[0] + r[2] || my < r[1] || my >= r[1] + r[3]) {
                continue;
            }
            Protections.Entry e = cardEntries.get(i);
            if (button == 0 && editing && hc != null) {
                int at = indexOf(hc.homes, e.id());
                if (at >= 0) {
                    hc.homes.remove(at);
                } else {
                    hc.homes.add(e.id());
                }
                ModConfig.save();
                return true;
            }
            if (arranging && button == 0 && mx >= r[0] + 3 && mx < r[0] + 23 && my >= r[1] + 3 && my < r[1] + 23) {
                String label = alias(e.id()).isEmpty() ? e.id() : alias(e.id());
                mc.setScreen(new IconPickerScreen(mc.currentScreen, iconKey(e.id()), label));
                return true;
            }
            if (button == 0 && !arranging) {
                if (has("tp")) {
                    teleport(e.id());
                }
                return true;
            }
            if (arranging && button == 0 && hc != null && !editing) {
                dragId = e.id();
                dragX = mx;
                dragY = my;
                dragMoved = false;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button) {
        if (dragId == null) {
            return false;
        }
        if (Math.abs(mx - dragX) + Math.abs(my - dragY) > 3) {
            dragMoved = true;
        }
        dragX = mx;
        dragY = my;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragId == null) {
            return false;
        }
        String from = dragId;
        boolean moved = dragMoved;
        dragId = null;
        dragMoved = false;
        ModConfig.HomeCategory hc = category();
        if (!moved || hc == null) {
            return true;
        }
        int a = indexOf(hc.homes, from);
        int b = -1;
        for (int i = 0; i < cards.size(); i++) {
            int[] r = cards.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                b = indexOf(hc.homes, cardEntries.get(i).id());
            }
        }
        if (a >= 0 && b >= 0 && a != b) {
            String id = hc.homes.remove(a);
            hc.homes.add(Math.min(b, hc.homes.size()), id);
            ModConfig.save();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == 257 || key == 335) {
            if (editing) {
                finishEdit();
                return true;
            }
            if (aliasFor != null) {
                saveAlias();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (mx >= x && mx < x + w && my >= y && my < y + h) {
            scroll = Math.max(0, scroll - (int) Math.signum(amount));
            return true;
        }
        return false;
    }
}
