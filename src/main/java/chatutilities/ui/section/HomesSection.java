package chatutilities.ui.section;

import chatutilities.core.commands.ServerCommands;
import chatutilities.ui.Theme;
import chatutilities.core.config.ModConfig;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.command.CommandSource;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Homes as cards: one click teleports. The names are the ones the server itself suggests when
 * typing {@code /home } (the same list Tab completes), so nothing is guessed. "Clan" opens
 * {@code /clan home}, which shows the clan's homes in the server's own menu; when the server also
 * suggests names after {@code /clan home }, each one gets its own card.
 */
public class HomesSection extends Section {
    private static final int CARD_H = 38;
    private static final int GAP = 6;
    private static final long TIMEOUT_MS = 6_000L;
    private static final long MIN_REFRESH_MS = 3_000L;

    /** Names per tab, null while unknown; kept while the game runs. */
    private static final List<String>[] names = new List[]{null, null};
    private static final long[] askedAt = {0, 0};
    private static final boolean[] waiting = {false, false};

    private static final int CHIP_H = 16;
    private static final int CHIP_GAP = 4;

    private int tab;
    private int scroll;
    /** Category shown, as an index into the config list; -1 shows every home. */
    private int cat = -1;
    private boolean editing;
    /** Edit mode: cards are dragged to reorder and their icon can be changed; no teleport on click. */
    private boolean arranging;
    private UiField nameField;
    private final List<int[]> cards = new ArrayList<>();
    private final List<String> cardCommands = new ArrayList<>();
    /** Home name of each card on screen, null for cards that are not a home (clan menu). */
    private final List<String> cardHomes = new ArrayList<>();
    /** Chips on screen: x, y, w, h, category index (-1 every home, -2 the "+" chip). */
    private final List<int[]> chips = new ArrayList<>();
    private int dragFrom = -1;
    private double dragX;
    private double dragY;
    private boolean dragMoved;
    private String dragHome;
    /** Words typed in the search box; filters the cards of every view. */
    private String query = "";

    private UiField search(int sx, int sw) {
        UiField f = add(new UiField(tr, sx, y + 2, sw, CHIP_H, "Buscar…"));
        f.setMaxLength(32);
        f.setText(query);
        f.setChangedListener(s -> {
            query = s;
            scroll = 0;
        });
        return f;
    }

    private boolean matches(String name) {
        String q = query.strip().toLowerCase(java.util.Locale.ROOT);
        return q.isEmpty() || name.toLowerCase(java.util.Locale.ROOT).contains(q);
    }

    @Override
    public String id() {
        return "homes";
    }

    @Override
    public String title() {
        return "Homes";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("homes");
    }

    @Override
    public List<String> tabs() {
        return List.of("Mis homes", "Homes del clan");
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
            cat = -1;
            editing = false;
            screen.relayout();
            refresh(false);
        }
    }

    @Override
    public void onShow() {
        refresh(false);
    }

    private static List<ModConfig.HomeCategory> cats() {
        return ModConfig.get().homeCats;
    }

    /** The category on screen, or null when every home is shown. */
    private ModConfig.HomeCategory category() {
        List<ModConfig.HomeCategory> all = cats();
        if (cat < 0 || cat >= all.size() || all.get(cat).tab != tab) {
            cat = -1;
            editing = false;
            return null;
        }
        return all.get(cat);
    }

    @Override
    protected void build() {
        nameField = null;
        ModConfig.HomeCategory hc = category();
        if (editing && hc != null) {
            nameField = add(new UiField(tr, x, y + 2, Math.min(150, w / 3), CHIP_H, "Nombre de la categoría"));
            nameField.setMaxLength(24);
            nameField.setText(hc.name);
            nameField.setChangedListener(s -> hc.name = s);
            int bx = x + Math.min(150, w / 3) + 6;
            add(new UiButton(bx, y + 2, 46, CHIP_H, "Listo", UiButton.Style.SUCCESS, this::finishEdit));
            add(new UiButton(bx + 50, y + 2, 50, CHIP_H, "Borrar", UiButton.Style.DANGER, this::deleteCategory)
                    .tooltip("Borrar esta categoría (los homes no se borran)"));
            int sx = bx + 106;
            if (x + w - sx >= 60) {
                search(sx, Math.min(160, x + w - sx));
            }
            return;
        }
        add(new UiButton(x + w - 18, y + 2, 18, CHIP_H, "↻", UiButton.Style.NORMAL, () -> refresh(true))
                .tooltip("Actualizar"));
        add(new UiButton(x + w - 64, y + 2, 44, CHIP_H, arranging ? "Listo" : "Editar",
                arranging ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                    arranging = !arranging;
                    screen.relayout();
                }).tooltip(arranging ? "Terminar de editar" : "Ordenar los homes y cambiar sus íconos"));
        // In a narrow panel the search box goes and Back takes its place.
        boolean wide = w >= 400;
        if (wide) {
            search(x + w - 196, 106);
        } else {
            query = "";
        }
        if (hc != null && !arranging) {
            add(new UiButton(x + w - 86, y + 2, 20, CHIP_H, "✎", UiButton.Style.NORMAL, this::startEdit)
                    .tooltip("Elegir los homes de esta categoría"));
        }
        if (names[tab] == null && !waiting[tab]) {
            refresh(false);
        }
    }

    private void startEdit() {
        if (category() != null) {
            editing = true;
            arranging = false;
            screen.relayout();
        }
    }

    private void newCategory() {
        cats().add(new ModConfig.HomeCategory("", tab));
        cat = cats().size() - 1;
        editing = true;
        arranging = false;
        scroll = 0;
        ModConfig.save();
        screen.relayout();
        if (nameField != null) {
            screen.setFocused(nameField);
            nameField.setFocused(true);
        }
    }

    private void finishEdit() {
        ModConfig.HomeCategory hc = category();
        if (hc != null && hc.name.isBlank()) {
            int n = 0;
            for (ModConfig.HomeCategory other : cats()) {
                if (other.tab == tab) {
                    n++;
                }
            }
            hc.name = "Categoría " + n;
        }
        if (hc != null) {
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

    private static String base(int tab) {
        return tab == 0 ? "home" : "clan home";
    }

    private static CommandDispatcher<CommandSource> dispatcher() {
        ClientPlayNetworkHandler h = MinecraftClient.getInstance().getNetworkHandler();
        return h == null ? null : h.getCommandDispatcher();
    }

    /** The command exists in the server's tree ("home", or "clan" then "home"). */
    private static boolean exists(int tab) {
        CommandDispatcher<CommandSource> d = dispatcher();
        if (d == null) {
            return false;
        }
        CommandNode<CommandSource> n = d.getRoot().getChild(tab == 0 ? "home" : "clan");
        if (n != null && tab == 1) {
            n = n.getChild("home");
        }
        return n != null;
    }

    /** Asks the server for the names it suggests after the command (Tab completion). */
    private void refresh(boolean force) {
        fetch(tab, force);
    }

    /** Homes of a tab for the quick wheel: saved clan homes, then the server's (asked if needed). */
    public static List<String> homesFor(int t) {
        if (!exists(t)) {
            return List.of();
        }
        fetch(t, false);
        List<String> out = new ArrayList<>();
        if (t == 1) {
            out.addAll(ModConfig.get().clanHomes);
        }
        if (names[t] != null) {
            for (String n : names[t]) {
                if (!out.contains(n)) {
                    out.add(n);
                }
            }
        }
        return out;
    }

    /** The home command exists on this server (0: homes, 1: clan homes). */
    public static boolean available(int t) {
        return exists(t);
    }

    /** Command that takes you to a home. */
    public static String command(int t, String home) {
        return base(t) + " " + home;
    }

    /** The icon chosen for a home, or the usual one. */
    public static ItemStack homeIcon(int t, String home) {
        return chatutilities.ui.IconPickerScreen.icon((t == 0 ? "home:" : "clan:") + home,
                t == 0 ? chatutilities.ui.Art.of("home") : chatutilities.ui.Art.of("home_del_clan"));
    }

    private static void fetch(int t, boolean force) {
        long now = System.currentTimeMillis();
        if (waiting[t] && now - askedAt[t] < TIMEOUT_MS || !force && now - askedAt[t] < MIN_REFRESH_MS) {
            return;
        }
        CommandDispatcher<CommandSource> d = dispatcher();
        ClientPlayNetworkHandler h = MinecraftClient.getInstance().getNetworkHandler();
        if (d == null || h == null || !exists(t)) {
            return;
        }
        askedAt[t] = now;
        waiting[t] = true;
        if (t == 1) {
            logClanTree(d);
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            ParseResults<CommandSource> parse = d.parse(base(t) + " ", h.getCommandSource());
            d.getCompletionSuggestions(parse).thenAccept(s -> mc.execute(() -> {
                List<String> out = new ArrayList<>();
                for (Suggestion suggestion : s.getList()) {
                    String n = suggestion.getText();
                    if (!n.isBlank() && !n.contains(" ") && n.length() <= 32 && !out.contains(n)) {
                        out.add(n);
                    }
                }
                names[t] = out;
                waiting[t] = false;
            }));
        } catch (RuntimeException e) {
            waiting[t] = false;
            names[t] = List.of();
        }
    }

    private String iconKey(String home) {
        return (tab == 0 ? "home:" : "clan:") + home;
    }

    /** The player's icon for this home, or the usual one. */
    private ItemStack iconOf(String home, ItemStack fallback) {
        return home == null ? fallback : chatutilities.ui.IconPickerScreen.icon(iconKey(home), fallback);
    }

    private void go(String command) {
        ServerCommands.send(command);
        mc.setScreen(null);
    }

    /** Every home of the tab: the saved clan homes, then the ones the server suggests. */
    /** The "Volver atrás" card: moves and changes icon like a home. */
    private static final String BACK = "@back";

    private String cardLabel(String n) {
        return BACK.equals(n) ? "Volver atrás" : n;
    }

    private String cardCommand(String n) {
        return BACK.equals(n) ? "back" : base(tab) + " " + n;
    }

    private List<String> allHomes() {
        List<String> all = new ArrayList<>();
        if (tab == 0 && ServerCommands.usable("back")) {
            all.add(BACK);
        }
        if (tab == 1) {
            all.addAll(ModConfig.get().clanHomes);
        }
        List<String> list = names[tab];
        if (list != null) {
            for (String n : list) {
                if (!all.contains(n)) {
                    all.add(n);
                }
            }
        }
        // The player's own order first; new homes keep the server's place after them.
        List<String> order = ModConfig.get().homeOrder.get(orderKey());
        if (order != null && !order.isEmpty()) {
            List<String> before = new ArrayList<>(all);
            all.sort(java.util.Comparator.comparingInt(n -> {
                int i = order.indexOf(n);
                return i >= 0 ? i : order.size() + before.indexOf(n);
            }));
        }
        return all;
    }

    private String orderKey() {
        return tab == 0 ? "home" : "clan";
    }

    /** Category chips ("Todos", the player's own, "+"), wrapping onto more rows; returns the bottom. */
    private int drawChips(DrawContext c, int mouseX, int mouseY) {
        chips.clear();
        int right = x + w - (w >= 400 ? 202 : 94);
        int cx = x;
        int cy = y + 2;
        List<int[]> wanted = new ArrayList<>();
        wanted.add(new int[]{-1});
        for (int i = 0; i < cats().size(); i++) {
            if (cats().get(i).tab == tab) {
                wanted.add(new int[]{i});
            }
        }
        wanted.add(new int[]{-2});
        for (int[] wnt : wanted) {
            int idx = wnt[0];
            String label = idx == -1 ? "Todos" : idx == -2 ? "+" : cats().get(idx).name;
            if (label.isBlank()) {
                label = "Sin nombre";
            }
            label = tr.trimToWidth(label, 90);
            int cw = idx == -2 ? CHIP_H + 2 : tr.getWidth(label) + 14;
            if (cx + cw > right && cx > x) {
                cx = x;
                cy += CHIP_H + CHIP_GAP;
                right = x + w;
            }
            boolean sel = idx == cat;
            boolean hover = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + CHIP_H;
            Theme.box(c, cx, cy, cw, CHIP_H, CHIP_H / 2, sel ? Theme.SELECT : hover ? Theme.CARD_HOVER : Theme.CARD,
                    sel ? Theme.withAlpha(Theme.ACCENT, 0xC0) : hover ? Theme.BORDER_STRONG : Theme.BORDER);
            int color = sel ? Theme.ACCENT : idx == -2 ? Theme.MUTED : hover ? Theme.BRIGHT : Theme.TEXT;
            c.drawText(tr, label, cx + (cw - tr.getWidth(label)) / 2, cy + 4, color, false);
            chips.add(new int[]{cx, cy, cw, CHIP_H, idx});
            cx += cw + CHIP_GAP;
        }
        return cy + CHIP_H;
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        cards.clear();
        cardCommands.clear();
        cardHomes.clear();
        chips.clear();
        boolean ok = exists(tab);
        ModConfig.HomeCategory hc = category();
        List<String> saved = ModConfig.get().clanHomes;
        int top;
        if (editing && hc != null) {
            String lead = "Toca los homes para añadirlos o quitarlos. El número es su orden.";
            c.drawText(tr, tr.trimToWidth(lead, w - 4), x + 2, y + 24, Theme.MUTED, false);
            top = y + 38;
        } else {
            top = drawChips(c, mouseX, mouseY) + 8;
        }
        if (!ok) {
            c.drawText(tr, tab == 0 ? "Los homes no est\u00e1n disponibles aqu\u00ed." : "Los homes del clan no est\u00e1n disponibles aqu\u00ed.",
                    x + 2, top + 4, Theme.FAINT, false);
            return;
        }
        List<String> list = names[tab];
        // {label, command, home name or null}
        List<String[]> items = new ArrayList<>();
        if (hc != null && !editing) {
            for (String n : hc.homes) {
                items.add(new String[]{cardLabel(n), cardCommand(n), n});
            }
        } else {
            if (tab == 1 && !editing) {
                items.add(new String[]{"Menú del clan", "clan home", null});
            }
            for (String n : allHomes()) {
                items.add(new String[]{cardLabel(n), cardCommand(n), n});
            }
            if (tab == 0 && !editing && list != null && list.isEmpty()) {
                items.add(new String[]{"Home", "home", null});
            }
        }
        items.removeIf(it -> !matches(it[0]));
        if (!query.isBlank() && items.isEmpty()) {
            c.drawText(tr, "Ningún home tiene «" + query.strip() + "».", x + 2, top + 4, Theme.FAINT, false);
        }
        int cols = Math.max(2, Math.min(5, (w + GAP) / (110 + GAP)));
        int cw = (w - GAP * (cols - 1)) / cols;
        int rows = (items.size() + cols - 1) / cols;
        int visibleRows = Math.max(1, (y + h - top + GAP) / (CARD_H + GAP));
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows - visibleRows)));
        ItemStack icon = tab == 0 ? chatutilities.ui.Art.of("home") : chatutilities.ui.Art.of("home_del_clan");
        int dropAt = dragFrom >= 0 && dragMoved ? cardAt(dragX, dragY, top, cols, cw, items.size()) : -1;
        for (int i = scroll * cols; i < items.size(); i++) {
            int row = i / cols - scroll;
            if (row >= visibleRows) {
                break;
            }
            int cx = x + (i % cols) * (cw + GAP);
            int cy = top + row * (CARD_H + GAP);
            String home = items.get(i)[2];
            boolean hover = dragFrom < 0 && mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + CARD_H;
            int order = editing && hc != null && home != null ? hc.homes.indexOf(home) : -1;
            boolean picked = order >= 0;
            boolean lifted = dragMoved && i == dragFrom;
            int fill = picked ? Theme.SELECT : hover ? Theme.CARD_HOVER : Theme.CARD;
            int border = i == dropAt || picked ? Theme.withAlpha(Theme.ACCENT, 0xD0)
                    : hover ? Theme.withAlpha(Theme.ACCENT, 0xC0) : Theme.BORDER;
            if (lifted) {
                fill = Theme.withAlpha(Theme.BASE, 0x40);
                border = Theme.BORDER;
            }
            Theme.box(c, cx, cy, cw, CARD_H, Theme.R_CARD, fill, border);
            if (!lifted) {
                int ix = cx + (cw - 16) / 2;
                boolean onIcon = home != null && arranging && dragFrom < 0
                        && mouseX >= ix - 2 && mouseX < ix + 18 && mouseY >= cy + 3 && mouseY < cy + 23;
                if (onIcon) {
                    Theme.box(c, ix - 2, cy + 3, 20, 20, 3, Theme.SELECT, Theme.withAlpha(Theme.ACCENT, 0xC0));
                }
                chatutilities.ui.Art.draw(c, iconOf(home, BACK.equals(home) ? chatutilities.ui.Art.of("volver_atras") : icon), ix, cy + 5);
                String name = tr.trimToWidth(items.get(i)[0], cw - 8);
                c.drawText(tr, name, cx + (cw - tr.getWidth(name)) / 2, cy + 25,
                        picked ? Theme.ACCENT : hover ? Theme.BRIGHT : Theme.TEXT, false);
            }
            if (picked) {
                String num = Integer.toString(order + 1);
                int nw = Math.max(11, tr.getWidth(num) + 6);
                Theme.round(c, cx + cw - nw - 3, cy + 3, nw, 11, 5, Theme.ACCENT);
                c.drawText(tr, num, cx + cw - nw - 3 + (nw - tr.getWidth(num)) / 2, cy + 5, Theme.ON_ACCENT, false);
            }
            cards.add(new int[]{cx, cy, cw, CARD_H, i});
            cardCommands.add(items.get(i)[1]);
            cardHomes.add(home);
        }
        if (hc != null && !editing && items.isEmpty() && query.isBlank()) {
            wrap(c, "Categoría vacía: pulsa ✎ para elegir sus homes.", x + 2, top + 4, w - 4, Theme.FAINT);
        } else if (arranging && !items.isEmpty()) {
            String hint = tr.trimToWidth("Arrastra para ordenar · Clic en el ícono para cambiarlo", w);
            c.drawText(tr, hint, x + w - tr.getWidth(hint), y + h - 9, Theme.ACCENT, false);
        }
        if (editing && items.isEmpty() && query.isBlank()) {
            wrap(c, "No hay homes que elegir todavía.", x + 2, top + 4, w - 4, Theme.FAINT);
        }
        if (dragFrom >= 0 && dragMoved && dragFrom < items.size()) {
            // The card follows the mouse while it is dragged.
            int gx = (int) dragX - cw / 2;
            int gy = (int) dragY - CARD_H / 2;
            var m = c.getMatrices();
            m.push();
            m.translate(0, 0, 200);
            Theme.box(c, gx, gy, cw, CARD_H, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xE0), Theme.withAlpha(Theme.ACCENT, 0xD0));
            chatutilities.ui.Art.draw(c, iconOf(items.get(dragFrom)[2], icon), gx + (cw - 16) / 2, gy + 5);
            String name = tr.trimToWidth(items.get(dragFrom)[0], cw - 8);
            c.drawText(tr, name, gx + (cw - tr.getWidth(name)) / 2, gy + 25, Theme.BRIGHT, false);
            m.pop();
        }
        if (!editing && tab == 0 && (list == null || waiting[tab])) {
            String wait = "Cargando…";
            c.drawText(tr, wait, x + w - 46 - tr.getWidth(wait), y + h - 9, Theme.FAINT, false);
        } else if (!editing && hc == null && tab == 0 && list.isEmpty()) {
            line(c, "El servidor no sugiere homes guardados.", x + 2, y + h - 10, w - 4, Theme.FAINT);
        }
        if (tab == 1 && saved.isEmpty() && !editing && hc == null) {
            line(c, "Abre los hogares del clan y pasa sus p\u00e1ginas: quedar\u00e1n aqu\u00ed.", x + 2, y + h - 10, w - 4, Theme.FAINT);
        }
        if (rows > visibleRows) {
            int trackH = y + h - top;
            int thumb = Math.max(8, trackH * visibleRows / rows);
            int pos = (int) ((long) (trackH - thumb) * scroll / Math.max(1, rows - visibleRows));
            Theme.round(c, x + w + 2, top + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
    }

    /** Index (in the item list) of the card slot under the mouse, or -1. */
    private int cardAt(double mx, double my, int top, int cols, int cw, int count) {
        if (mx < x || mx >= x + w || my < top) {
            return -1;
        }
        int col = Math.min(cols - 1, (int) ((mx - x) / (cw + GAP)));
        int row = (int) ((my - top) / (CARD_H + GAP)) + scroll;
        int i = row * cols + col;
        return i >= 0 && i < count ? i : count - 1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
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
        }
        for (int i = 0; i < cards.size(); i++) {
            int[] r = cards.get(i);
            if (mx < r[0] || mx >= r[0] + r[2] || my < r[1] || my >= r[1] + r[3]) {
                continue;
            }
            ModConfig.HomeCategory hc = category();
            if (button == 0 && editing && hc != null) {
                String home = cardHomes.get(i);
                if (home != null && !hc.homes.remove(home)) {
                    hc.homes.add(home);
                }
                ModConfig.save();
                return true;
            }
            String home = cardHomes.get(i);
            int ix = r[0] + (r[2] - 16) / 2;
            if (arranging) {
                if (button == 0 && home != null && mx >= ix - 2 && mx < ix + 18 && my >= r[1] + 3 && my < r[1] + 23) {
                    mc.setScreen(new chatutilities.ui.IconPickerScreen(mc.currentScreen, iconKey(home), home));
                    return true;
                }
                if (home == null) {
                    return true;
                }
                dragFrom = r[4];
                dragHome = cardHomes.get(i);
                dragX = mx;
                dragY = my;
                dragMoved = false;
                return true;
            }
            if (button == 0) {
                go(cardCommands.get(i));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button) {
        if (dragFrom < 0) {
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
        if (dragFrom < 0) {
            return false;
        }
        int from = dragFrom;
        boolean moved = dragMoved;
        dragFrom = -1;
        dragMoved = false;
        ModConfig.HomeCategory hc = category();
        // In a category its own list is reordered; in "Todos" the player's saved order.
        List<String> target = hc != null ? hc.homes : allHomes();
        from = dragHome == null ? -1 : target.indexOf(dragHome);
        if (!moved || from < 0) {
            return true;
        }
        // Cards may be filtered by the search: work with the home names, not the card slots.
        int to = -1;
        for (int i = 0; i < cards.size(); i++) {
            int[] r = cards.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                to = target.indexOf(cardHomes.get(i));
            }
        }
        if (to < 0) {
            int[] last = cards.isEmpty() ? null : cards.get(cards.size() - 1);
            to = last != null && my > last[1] ? target.size() - 1 : -1;
        }
        if (to >= 0 && to != from) {
            String home = target.remove(from);
            target.add(Math.min(to, target.size()), home);
            if (hc == null) {
                ModConfig.get().homeOrder.put(orderKey(), new ArrayList<>(target));
            }
            ModConfig.save();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (editing && (key == 257 || key == 335)) {
            finishEdit();
            return true;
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

    private static boolean clanLogged;

    // ---- clan homes read from the server's own /clan home menu ----

    private static final java.util.regex.Pattern NAV = java.util.regex.Pattern.compile(
            "(?i).*\\b(cerrar|atr[a\u00e1]s|volver|salir|siguiente|anterior|p[a\u00e1]gina|crear|nuevo|nueva|"
                    + "eliminar|borrar|info|informaci[o\u00f3]n|ayuda|men[u\u00fa])\\b.*");
    private static long clanAskedAt;
    private static boolean menuSeen;
    private static List<String> capture;

    /** Every command the player sends: "/clan home" or "/clan homes" opens the menu whose homes are remembered. */
    public static void onCommand(String command, long now) {
        String c = command == null ? "" : command.strip().toLowerCase(java.util.Locale.ROOT);
        if (c.equals("clan home") || c.equals("clan homes")) {
            clanAskedAt = now;
            menuSeen = false;
            capture = null;
        }
    }

    private static Object lastScreen;
    /** Homes seen in this visit to the menu, every page together, and which pages were seen. */
    private static final java.util.LinkedHashSet<String> visit = new java.util.LinkedHashSet<>();
    private static final java.util.Set<Integer> pagesSeen = new java.util.HashSet<>();
    private static int pageCount;
    private static long visitLast;
    private static final java.util.regex.Pattern PAGE = java.util.regex.Pattern.compile("\\((\\d+)\\s*/\\s*(\\d+)\\)");
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    /** "ʜᴏɢᴀʀᴇꜱ" -> "hogares": the server writes menu titles in small capitals. */
    static String plain(String text) {
        StringBuilder b = new StringBuilder(text.length());
        for (char ch : text.toCharArray()) {
            int k = SMALL.indexOf(ch);
            b.append(k >= 0 ? (char) ('a' + k) : Character.toLowerCase(ch));
        }
        return b.toString();
    }

    /**
     * While the clan homes menu is open (title "ʜᴏɢᴀʀᴇꜱ (1/3)", reached with /clan homes or from
     * the clan menu), reads its homes: player heads named "⌬ Name", only in the menu's own slots,
     * never the player's inventory. Every page is joined. When the menu closes the list is saved:
     * it replaces the old one if all pages were seen, otherwise it is added to it. Nothing is
     * clicked or sent: a card later sends {@code /clan home <name>}.
     */
    public static void watchClanMenu() {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        if (mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?> hs
                && !(mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.InventoryScreen)) {
            String title = plain(chatutilities.core.ChatText.clean(hs.getTitle().getString()));
            boolean homesMenu = (title.contains("hogar") || title.contains("home")) && !title.contains("alian");
            if (title.contains("alian") && lastScreen != hs) {
                // Alliance homes: not used yet (the command to reach them is unknown); written once
                // to latest.log with each item's lore, to learn how the server names them.
                lastScreen = hs;
                StringBuilder b = new StringBuilder("[ChatUtilities] Menú alianzas \"" + title + "\":");
                for (net.minecraft.screen.slot.Slot slot : hs.getScreenHandler().slots) {
                    if (slot.inventory instanceof net.minecraft.entity.player.PlayerInventory || !slot.hasStack()) {
                        continue;
                    }
                    ItemStack st = slot.getStack();
                    b.append("\n  [").append(slot.id).append("] ")
                            .append(net.minecraft.registry.Registries.ITEM.getId(st.getItem()).getPath()).append(" = ")
                            .append(chatutilities.core.ChatText.clean(st.getName().getString()));
                    var lore = st.get(net.minecraft.component.DataComponentTypes.LORE);
                    if (lore != null) {
                        for (var l : lore.lines()) {
                            b.append("\n      | ").append(chatutilities.core.ChatText.clean(l.getString()));
                        }
                    }
                }
                System.out.println(b);
                return;
            }
            if (!homesMenu) {
                return;
            }
            if (now - visitLast > 30_000L) {
                visit.clear();
                pagesSeen.clear();
                pageCount = 0;
            }
            visitLast = now;
            java.util.regex.Matcher pm = PAGE.matcher(title);
            int page = 1;
            if (pm.find()) {
                page = Integer.parseInt(pm.group(1));
                pageCount = Integer.parseInt(pm.group(2));
            } else {
                pageCount = 1;
            }
            List<String> found = new ArrayList<>();
            for (net.minecraft.screen.slot.Slot slot : hs.getScreenHandler().slots) {
                if (slot.inventory instanceof net.minecraft.entity.player.PlayerInventory || !slot.hasStack()) {
                    continue;
                }
                ItemStack stack = slot.getStack();
                if (!stack.isOf(net.minecraft.item.Items.PLAYER_HEAD)) {
                    continue;
                }
                String name = chatutilities.core.ChatText.clean(stack.getName().getString())
                        .replaceFirst("^[^\\p{L}\\p{N}_]+", "").strip();
                if (name.isEmpty() || name.length() > 32 || name.contains(" ") || NAV.matcher(name).matches()) {
                    continue;
                }
                found.add(name);
            }
            if (!found.isEmpty()) {
                visit.addAll(found);
                pagesSeen.add(page);
                menuSeen = true;
            }
            lastScreen = hs;
            return;
        }
        lastScreen = null;
        if (menuSeen && !visit.isEmpty()) {
            List<String> saved = chatutilities.core.config.ModConfig.get().clanHomes;
            List<String> list = new ArrayList<>();
            boolean all = pageCount > 0 && pagesSeen.size() >= pageCount;
            if (!all) {
                list.addAll(saved);
            }
            for (String n : visit) {
                if (!list.contains(n)) {
                    list.add(n);
                }
            }
            if (!list.equals(saved)) {
                chatutilities.core.config.ModConfig.get().clanHomes = list;
                chatutilities.core.config.ModConfig.save();
                System.out.println("[ChatUtilities] Homes del clan guardados (" + list.size() + "): " + list);
            }
        }
        menuSeen = false;
        clanAskedAt = 0;
    }

    /** Writes once to latest.log what the server's tree offers after "/clan home", to learn its syntax. */
    private static void logClanTree(CommandDispatcher<CommandSource> d) {
        if (clanLogged) {
            return;
        }
        clanLogged = true;
        CommandNode<CommandSource> clan = d.getRoot().getChild("clan");
        CommandNode<CommandSource> home = clan == null ? null : clan.getChild("home");
        StringBuilder sb = new StringBuilder("[ChatUtilities] /clan home:");
        if (home == null) {
            sb.append(" no existe");
        } else {
            sb.append(" ejecutable=").append(home.getCommand() != null);
            for (CommandNode<CommandSource> child : home.getChildren()) {
                sb.append(" | ").append(child.getClass().getSimpleName()).append(' ').append(child.getUsageText());
                if (child instanceof com.mojang.brigadier.tree.ArgumentCommandNode<?, ?> arg) {
                    sb.append(" sugerencias=").append(arg.getCustomSuggestions() != null);
                }
            }
        }
        System.out.println(sb);
    }

    /** Forget the lists (disconnect or another server). */
    public static void reset() {
        names[0] = null;
        names[1] = null;
        waiting[0] = false;
        waiting[1] = false;
        askedAt[0] = 0;
        askedAt[1] = 0;
    }
}
