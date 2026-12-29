package chatutilities.ui.section;

import chatutilities.core.ChatText;
import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.info.ServerLookups;
import chatutilities.core.pay.Currency;
import chatutilities.core.players.PlayerHeads;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.PlayerPicker;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Server information without typing: "Baltop", the richest players of each currency, and
 * "Tiempo de juego", the /playtime of you or any player. Both read the server's chat answer.
 */
public class StatsSection extends Section {
    private static final int ROW = 16;
    private static final int[] MEDALS = {0xFFFFD34D, 0xFFD9DEE6, 0xFFE0A066};

    private record Hit(int x, int y, int w, int h, String name) {
    }

    private final List<Hit> hits = new ArrayList<>();
    private final List<UiButton> currencyButtons = new ArrayList<>();
    private int tab;
    private Currency currency = Currency.POKEDOLARES;
    private int page = 1;
    private PlayerPicker picker;
    private String draft = "";
    private int playScroll;

    @Override
    public String id() {
        return "stats";
    }

    @Override
    public String title() {
        return "Estadísticas";
    }

    @Override
    public String tabLabel() {
        return "Info";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("estadisticas");
    }

    @Override
    public List<String> tabs() {
        return List.of("Baltop", "Tiempo de juego", "Legendarios");
    }

    @Override
    public int selectedTab() {
        return tab;
    }

    @Override
    public void selectTab(int index) {
        if (index != tab) {
            tab = index;
            screen.relayout();
            onShow();
        }
    }

    @Override
    public void onShow() {
        // First visit of the ranking: ask the server for it.
        if (tab == 0 && ServerLookups.top() == null && !ServerLookups.topLoading(System.currentTimeMillis())) {
            loadTop();
        }
    }

    private void loadTop() {
        // No command-tree check: DiosesMon answers /baltop although it is missing from the tree.
        if (!ServerCommands.send("baltop " + currency.id + " " + page)) {
            status("Sin conexión con el servidor.", Theme.DANGER);
        }
    }

    private void lookup(String name) {
        String n = name == null ? "" : name.trim();
        if (!n.isEmpty() && !ChatText.validName(n)) {
            status("Escribe un nombre válido.", Theme.WARN);
            return;
        }
        ServerCommands.send(n.isEmpty() ? "playtime" : "playtime " + n);
    }

    @Override
    protected void build() {
        picker = null;
        currencyButtons.clear();
        if (tab == 0) {
            Currency[] all = Currency.values();
            int bw = 92;
            int bx = x;
            for (Currency c : all) {
                UiButton b = add(new UiButton(bx, y, bw, 16, label(c), UiButton.Style.NORMAL, () -> {
                    currency = c;
                    page = 1;
                    updateCurrencies();
                    loadTop();
                }));
                currencyButtons.add(b);
                bx += bw + 3;
            }
            updateCurrencies();
            int rx = x + w;
            rx -= 16;
            add(new UiButton(rx, y, 16, 16, "▶", UiButton.Style.NORMAL, () -> {
                page++;
                loadTop();
            })).tooltip("Página siguiente");
            rx -= 50;
            rx -= 16;
            add(new UiButton(rx, y, 16, 16, "◀", UiButton.Style.NORMAL, () -> {
                if (page > 1) {
                    page--;
                    loadTop();
                }
            })).tooltip("Página anterior");
            rx -= 20;
            add(new UiButton(rx, y, 16, 16, "↻", UiButton.Style.NORMAL, this::loadTop)).tooltip("Actualizar");
        } else if (tab == 1) {
            int bw = 70;
            UiField field = add(new UiField(tr, x, y, w - 2 * (bw + 4), 18, "Nombre del jugador…"));
            field.setText(draft);
            picker = new PlayerPicker(field, s -> draft = s, null);
            add(new UiButton(x + w - 2 * bw - 4, y, bw, 18, "Ver", UiButton.Style.ACCENT, () -> lookup(picker.value())));
            add(new UiButton(x + w - bw, y, bw, 18, "Mi tiempo", UiButton.Style.NORMAL, () -> lookup("")));
        }
    }

    private static String label(Currency c) {
        return switch (c) {
            case POKEDOLARES -> "Pokédólares";
            case BATTLE -> "Battle Points";
            case SAFARI -> "Safari Points";
        };
    }

    private void updateCurrencies() {
        for (int i = 0; i < currencyButtons.size(); i++) {
            Currency c = Currency.values()[i];
            currencyButtons.get(i).selected(c == currency).tint(c == currency ? () -> c.color : null);
        }
    }

    @Override
    public void tick() {
        if (picker != null) {
            picker.tick();
        }
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        hits.clear();
        if (tab == 0) {
            renderTop(c, mouseX, mouseY);
        } else if (tab == 1) {
            renderPlaytime(c, mouseX, mouseY);
        } else {
            renderLegends(c, mouseX, mouseY);
        }
        drawStatusBox(c, x + 4, y + h - 12);
    }

    private void renderTop(DrawContext c, int mouseX, int mouseY) {
        String p = "Pág. " + page;
        int px = x + w - 16 - 50;
        c.drawText(tr, p, px + (50 - tr.getWidth(p)) / 2, y + 4, Theme.TEXT, false);
        int top = y + 24;
        long now = System.currentTimeMillis();
        ServerLookups.Top data = ServerLookups.top();
        boolean loading = ServerLookups.topLoading(now);
        boolean match = data != null && data.currency().equals(currency.id) && data.page() == page;
        if (!match) {
            c.drawText(tr, loading ? "Cargando ranking…" : "Pulsa el botón de actualizar para cargar el ranking.", x + 4, top + 6,
                    Theme.FAINT, false);
            return;
        }
        if (data.rows().isEmpty()) {
            wrap(c, "No hay jugadores en esta página.", x + 4, top + 6, w - 8, Theme.FAINT);
            return;
        }
        int ry = top;
        for (int i = 0; i < data.rows().size() && ry + ROW <= y + h - 12; i++) {
            ServerLookups.TopRow r = data.rows().get(i);
            boolean hover = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW;
            if (hover) {
                Theme.round(c, x, ry, w, ROW, Theme.R_SMALL, Theme.CARD_HOVER);
            } else if ((i & 1) == 0) {
                Theme.round(c, x, ry, w, ROW, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0x55));
            }
            int rankColor = r.rank() <= 3 ? MEDALS[r.rank() - 1] : Theme.DIM;
            String rank = "#" + r.rank();
            c.drawText(tr, rank, x + 6, ry + 4, rankColor, false);
            PlayerSkinDrawer.draw(c, PlayerHeads.get(r.name()), x + 34, ry + 2, 12);
            boolean me = r.name().equalsIgnoreCase(ChatUtilitiesCore.self());
            c.drawText(tr, r.name(), x + 52, ry + 4, me ? Theme.ACCENT : Theme.TEXT, false);
            c.drawText(tr, r.value(), x + w - 8 - tr.getWidth(r.value()), ry + 4, currency.color, false);
            hits.add(new Hit(x, ry, w, ROW, r.name()));
            ry += ROW;
        }
        String note = "Actualizado hace " + Math.max(0, (now - data.time()) / 1000) + "s · el servidor tarda hasta 5 min en refrescar";
        c.drawText(tr, tr.trimToWidth(note, w), x + 2, y + h - 9, Theme.FAINT, false);
    }

    private void renderPlaytime(DrawContext c, int mouseX, int mouseY) {
        int top = y + 26;
        long now = System.currentTimeMillis();
        List<ServerLookups.Playtime> list = ServerLookups.playtimes();
        if (ServerLookups.playtimeLoading(now)) {
            c.drawText(tr, "Consultando…", x + 4, top, Theme.MUTED, false);
            top += 14;
        }
        if (list.isEmpty()) {
            if (!ServerLookups.playtimeLoading(now)) {
                wrap(c, "Escribe un nombre y pulsa Ver, o pulsa Mi tiempo.", x + 4, top, w - 8, Theme.FAINT);
            }
            return;
        }
        playScroll = Math.max(0, Math.min(playScroll, list.size() - 1));
        int cy = top;
        for (int i = playScroll; i < list.size(); i++) {
            ServerLookups.Playtime p = list.get(i);
            int cardH = 22 + p.lines().size() * 10;
            if (cy + cardH > y + h - 14) {
                break;
            }
            Theme.box(c, x, cy, w - 4, cardH, Theme.R_CARD, Theme.CARD, Theme.BORDER);
            String name = p.name().isEmpty() ? ChatUtilitiesCore.self() : p.name();
            PlayerSkinDrawer.draw(c, PlayerHeads.get(name), x + 6, cy + 5, 12);
            c.drawText(tr, name, x + 24, cy + 7, Theme.ACCENT, false);
            String ago = "hace " + Math.max(0, (now - p.time()) / 1000) + "s";
            c.drawText(tr, ago, x + w - 12 - tr.getWidth(ago), cy + 7, Theme.FAINT, false);
            int ly = cy + 20;
            for (String line : p.lines()) {
                c.drawText(tr, tr.trimToWidth(line, w - 20), x + 8, ly, Theme.TEXT, false);
                ly += 10;
            }
            hits.add(new Hit(x, cy, w - 4, 18, name));
            cy += cardH + 4;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (Hit hit : hits) {
            if (mx >= hit.x() && mx < hit.x() + hit.w() && my >= hit.y() && my < hit.y() + hit.h()) {
                if (button == 1) {
                    openNameMenu(hit.name(), mx, my);
                    return true;
                }
                if (button == 0 && tab == 0) {
                    // Left click on a ranking row: see that player's play time.
                    draft = hit.name();
                    tab = 1;
                    screen.relayout();
                    lookup(hit.name());
                    return true;
                }
            }
        }
        return false;
    }

    private int legendScroll;

    /** Every legendary seen since the mod is installed: who caught it, or that it went away. */
    private void renderLegends(DrawContext c, int mouseX, int mouseY) {
        List<chatutilities.core.legend.Legends.Entry> list = chatutilities.core.legend.Legends.history();
        long now = System.currentTimeMillis();
        if (list.isEmpty()) {
            c.drawText(tr, "Aún no ha salido ningún legendario.", x + 4, y + 6, Theme.MUTED, false);
            return;
        }
        int rowH = 24;
        int rows = Math.max(1, (h - 14) / rowH);
        legendScroll = Math.max(0, Math.min(legendScroll, list.size() - rows));
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm");
        int ry = y;
        for (int i = legendScroll; i < list.size() && ry + rowH <= y + h - 12; i++) {
            chatutilities.core.legend.Legends.Entry e = list.get(i);
            Theme.box(c, x, ry, w, rowH - 3, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0x99), Theme.BORDER);
            c.drawItem(chatutilities.hud.HudOverlay.pokemonIcon(e.pokemon), x + 3, ry + 2);
            c.drawText(tr, e.pokemon, x + 24, ry + 3, Theme.TEXT, false);
            String when = java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()).format(fmt);
            c.drawText(tr, tr.trimToWidth((e.biome.isEmpty() ? "" : e.biome + " · ") + when, w / 2 - 28), x + 24, ry + 12, Theme.FAINT, false);
            String res = e.result(now);
            int col = switch (e.end) {
                case CAUGHT -> Theme.SUCCESS;
                case KILLED -> Theme.DANGER;
                case GONE -> Theme.MUTED;
                default -> e.active(now) ? chatutilities.hud.HudOverlay.LEG_COLOR : Theme.FAINT;
            };
            int rx = x + w - 6 - tr.getWidth(res);
            if (!e.by.isEmpty()) {
                PlayerSkinDrawer.draw(c, PlayerHeads.get(e.by), rx - 12, ry + 6, 8);
            }
            c.drawText(tr, res, rx, ry + 7, col, false);
            ry += rowH;
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (tab == 2 && mx >= x && mx < x + w && my >= y && my < y + h) {
            legendScroll = Math.max(0, legendScroll - (int) Math.signum(amount));
            return true;
        }
        if (tab == 1 && mx >= x && mx < x + w && my >= y + 24 && my < y + h) {
            playScroll = Math.max(0, playScroll - (int) Math.signum(amount));
            return true;
        }
        return false;
    }

    @Override
    public void renderOverlay(DrawContext c, int mouseX, int mouseY, float delta) {
        if (picker != null) {
            picker.renderOverlay(c, tr, mouseX, mouseY);
        }
    }

    @Override
    public boolean overlayClicked(double mx, double my, int button) {
        return picker != null && picker.mouseClicked(mx, my);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (picker != null && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && picker.field().isFocused()) {
            lookup(picker.value());
            return true;
        }
        return picker != null && picker.keyPressed(key);
    }
}
