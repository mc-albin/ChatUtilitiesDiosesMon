package chatutilities.ui.section;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.players.PlayerHeads;
import chatutilities.core.tp.TeleportTracker;
import chatutilities.ui.PlayerActions;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.PlayerPicker;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Two folder tabs. "Teletransporte": the player field with TPA / TPAHERE / Cancelar and the
 * incoming requests below. "Historial": every request, sent or received. Right click on a name
 * opens the name menu.
 */
public class TeleportSection extends Section {
    private static final int CARD = 28;
    private static final int ROW = 14;
    private static final int BTN_H = 12;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());

    /** Clickable areas drawn by hand this frame: buttons, or a row whose name the right click uses. */
    private record Hit(int x, int y, int w, int h, Runnable action, String name) {
    }

    private final List<Hit> hits = new ArrayList<>();
    private PlayerPicker picker;
    private String draft = "";
    private int tab;
    private int pendingScroll;
    private int historyScroll;
    private int listTop;

    @Override
    public String id() {
        return "tp";
    }

    @Override
    public String title() {
        return "Teletransporte";
    }

    @Override
    public String tabLabel() {
        return "TP";
    }

    @Override
    public ItemStack icon() {
        return new ItemStack(Items.ENDER_PEARL);
    }

    @Override
    public int badge() {
        return ChatUtilitiesCore.TELEPORTS.pending().size();
    }

    @Override
    public List<String> tabs() {
        return List.of("Teletransporte", "Historial");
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
        }
    }

    @Override
    public int tabBadge(int index) {
        return index == 0 ? ChatUtilitiesCore.TELEPORTS.pending().size() : 0;
    }

    @Override
    public void onShow() {
        // A request just arrived: show it, not the history.
        if (!ChatUtilitiesCore.TELEPORTS.pending().isEmpty() && tab != 0) {
            tab = 0;
            screen.relayout();
        }
    }

    @Override
    protected void build() {
        picker = null;
        if (tab != 0) {
            return;
        }
        int bw = 64;
        UiField field = add(new UiField(tr, x, y, w - 3 * (bw + 4), 18, "Jugador…"));
        field.setText(draft);
        picker = new PlayerPicker(field, s -> draft = s, null);
        int bx = x + w - 3 * bw - 8;
        add(new UiButton(bx, y, bw, 18, "TPA", UiButton.Style.ACCENT, () -> send(false)).relief(() -> Theme.btn("tpa")))
                .tooltip("Pedir ir hacia el jugador");
        add(new UiButton(bx + bw + 4, y, bw, 18, "TPAHERE", UiButton.Style.ACCENT, () -> send(true)).relief(() -> Theme.btn("tpa")))
                .tooltip("Pedir que el jugador venga");
        add(new UiButton(bx + 2 * (bw + 4), y, bw, 18, "Cancelar", UiButton.Style.NORMAL, this::cancelOwn).relief(() -> Theme.btn("cancel")))
                .tooltip("Cancela tu solicitud enviada");
    }

    private void respond(TeleportTracker.Request r, boolean ok) {
        String command = ok ? "tpaccept " + r.nick() : ServerCommands.denyCommand(r.nick());
        if (ServerCommands.send(command)) {
            ChatUtilitiesCore.TELEPORTS.mark(r.id(), ok ? TeleportTracker.State.ACCEPTED : TeleportTracker.State.DENIED);
            status(ok ? "Aceptada la solicitud de " + r.nick() : "Rechazada la solicitud de " + r.nick(),
                    ok ? Theme.SUCCESS : Theme.DANGER);
        } else {
            status("Sin conexión con el servidor.", Theme.DANGER);
        }
    }

    private void send(boolean here) {
        PlayerActions.tp(picker.value(), here, this::status);
    }

    private void cancelOwn() {
        if (ServerCommands.send("tpcancel")) {
            status("Solicitud cancelada.", Theme.MUTED);
        }
    }

    @Override
    public void tick() {
        if (picker != null) {
            picker.tick();
        }
    }

    private static int stateColor(TeleportTracker.State s) {
        return switch (s) {
            case ACCEPTED -> Theme.SUCCESS;
            case DENIED, CANCELLED, CANCELLED_BY_YOU -> Theme.DANGER;
            case SENT -> Theme.INFO;
            case EXPIRED -> Theme.WARN;
            default -> Theme.MUTED;
        };
    }

    private static String kindShort(TeleportTracker.Kind k) {
        return switch (k) {
            case TO_YOU, OUT_TPA -> "TPA";
            case YOU_TO_THEM, OUT_HERE -> "TPAHERE";
            case OUT -> "TP";
        };
    }

    private void mini(DrawContext c, int bx, int by, int bw, String text, int accent, int mouseX, int mouseY, Runnable action) {
        boolean hover = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + BTN_H;
        Theme.box(c, bx, by, bw, BTN_H, Theme.R_SMALL, hover ? Theme.CARD_HOVER : Theme.withAlpha(Theme.BASE, 0x99),
                hover ? Theme.BORDER_STRONG : Theme.BORDER);
        c.drawText(tr, text, bx + (bw - tr.getWidth(text)) / 2, by + 2, hover ? Theme.BRIGHT : Theme.TEXT, false);
        hits.add(new Hit(bx, by, bw, BTN_H, action, null));
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        hits.clear();
        if (tab == 0) {
            renderPending(c, mouseX, mouseY);
        } else {
            renderHistory(c, mouseX, mouseY);
        }
        drawStatusBox(c, x + 4, y + h - 12);
    }

    private void renderPending(DrawContext c, int mouseX, int mouseY) {
        List<TeleportTracker.Request> shown = ChatUtilitiesCore.TELEPORTS.pending().reversed();
        int hy = y + 28;
        heading(c, "Solicitudes recibidas", x, hy);
        c.fill(x, hy + 11, x + w, hy + 12, Theme.BORDER);
        listTop = hy + 16;
        if (shown.isEmpty()) {
            c.drawText(tr, "No hay solicitudes pendientes.", x + 2, listTop + 4, Theme.FAINT, false);
            return;
        }
        int bottom = y + h;
        int visible = Math.max(1, (bottom - listTop) / (CARD + 3));
        pendingScroll = Math.max(0, Math.min(pendingScroll, Math.max(0, shown.size() - visible)));
        long now = System.currentTimeMillis();
        int cy = listTop;
        for (int i = pendingScroll; i < shown.size() && cy + CARD <= bottom; i++) {
            TeleportTracker.Request r = shown.get(i);
            Theme.round(c, x, cy, w - 6, CARD, Theme.R_CARD, Theme.CARD);
            Theme.round(c, x + 3, cy + 5, 2, CARD - 10, 1, r.kind() == TeleportTracker.Kind.TO_YOU ? Theme.INFO : Theme.WARN);
            PlayerSkinDrawer.draw(c, PlayerHeads.get(r.nick()), x + 9, cy + 6, 16);
            int tx = x + 30;
            int bx = x + w - 6 - 6 - 56;
            int by = cy + (CARD - BTN_H) / 2;
            mini(c, bx, by, 56, "Rechazar", Theme.DANGER, mouseX, mouseY, () -> respond(r, false));
            mini(c, bx - 60, by, 56, "Aceptar", Theme.SUCCESS, mouseX, mouseY, () -> respond(r, true));
            int textW = Math.max(0, bx - 60 - 8 - tx);
            long age = (now - r.time()) / 1000;
            c.drawText(tr, tr.trimToWidth(r.nick(), textW), tx, cy + 5, Theme.TEXT, false);
            c.drawText(tr, tr.trimToWidth(r.kind().label + " · " + age + "s", textW), tx, cy + 16,
                    TeleportTracker.TIMEOUT_MS / 1000 - age <= 10 ? Theme.WARN : Theme.MUTED, false);
            hits.add(new Hit(x, cy, w - 6, CARD, null, r.nick()));
            cy += CARD + 3;
        }
        scrollbar(c, x + w - 2, listTop, bottom, shown.size(), visible, pendingScroll);
    }

    private void renderHistory(DrawContext c, int mouseX, int mouseY) {
        List<TeleportTracker.Request> all = ChatUtilitiesCore.TELEPORTS.history();
        int colTime = x + 4;
        int colName = colTime + tr.getWidth("00/00 00:00") + 18;
        int colKind = x + w * 55 / 100;
        int right = x + w - 8;
        // Column titles.
        c.drawText(tr, "Fecha", colTime, y + 2, Theme.DIM, false);
        c.drawText(tr, "Jugador", colName, y + 2, Theme.DIM, false);
        c.drawText(tr, "Tipo", colKind, y + 2, Theme.DIM, false);
        c.drawText(tr, "Estado", right - tr.getWidth("Estado"), y + 2, Theme.DIM, false);
        c.fill(x, y + 13, x + w, y + 14, Theme.BORDER);
        listTop = y + 17;
        if (all.isEmpty()) {
            c.drawText(tr, "Aún no hay teletransportes.", colTime, listTop + 4, Theme.FAINT, false);
            return;
        }
        int bottom = y + h;
        int visible = Math.max(1, (bottom - listTop) / ROW);
        historyScroll = Math.max(0, Math.min(historyScroll, Math.max(0, all.size() - visible)));
        LocalDate today = LocalDate.now();
        int ry = listTop;
        for (int i = historyScroll; i < all.size() && i < historyScroll + visible; i++) {
            TeleportTracker.Request r = all.get(i);
            boolean hover = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW;
            if (hover) {
                Theme.round(c, x, ry, w - 4, ROW, Theme.R_SMALL, Theme.CARD_HOVER);
            } else if ((i & 1) == 1) {
                Theme.round(c, x, ry, w - 4, ROW, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0x55));
            }
            int ty = ry + 3;
            Instant at = Instant.ofEpochMilli(r.time());
            boolean isToday = at.atZone(ZoneId.systemDefault()).toLocalDate().equals(today);
            c.drawText(tr, (isToday ? TIME : DAY).format(at), colTime, ty, Theme.FAINT, false);
            c.drawText(tr, r.kind().outgoing ? "↑" : "↓", colName - 11, ty,
                    r.kind().outgoing ? Theme.INFO : Theme.WARN, false);
            c.drawText(tr, tr.trimToWidth(r.nick(), colKind - colName - 6), colName, ty, Theme.TEXT, false);
            c.drawText(tr, kindShort(r.kind()), colKind, ty, Theme.MUTED, false);
            if (r.kind().outgoing && r.state().open()) {
                // Your request is still waiting: cancel it from here.
                mini(c, right - 44, ry + 1, 44, "Cancel", Theme.DANGER, mouseX, mouseY,
                        () -> PlayerActions.cancelTp(r.nick(), this::status));
            } else {
                String state = r.state().label;
                c.drawText(tr, state, right - tr.getWidth(state), ty, stateColor(r.state()), false);
            }
            String nick = r.nick();
            hits.add(new Hit(x, ry, w - 4, ROW, () -> {
                draft = nick;
                tab = 0;
                screen.relayout();
            }, nick));
            ry += ROW;
        }
        scrollbar(c, x + w - 2, listTop, bottom, all.size(), visible, historyScroll);
    }

    private void scrollbar(DrawContext c, int bx, int top, int bottom, int total, int visible, int scroll) {
        if (total <= visible) {
            return;
        }
        int trackH = bottom - top;
        int thumb = Math.max(8, trackH * visible / total);
        int pos = (int) ((long) (trackH - thumb) * scroll / Math.max(1, total - visible));
        Theme.round(c, bx, top + pos, 2, thumb, 1, Theme.BORDER_STRONG);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // Buttons are added before their row, so the first match is the most specific one.
        for (Hit hit : List.copyOf(hits)) {
            if (mx < hit.x() || mx >= hit.x() + hit.w() || my < hit.y() || my >= hit.y() + hit.h()) {
                continue;
            }
            if (button == 1 && hit.name() != null) {
                openNameMenu(hit.name(), mx, my);
                return true;
            }
            if (button == 0 && hit.action() != null) {
                hit.action().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (my < listTop || my >= y + h || mx < x || mx >= x + w) {
            return false;
        }
        int step = (int) Math.signum(amount);
        if (tab == 0) {
            pendingScroll = Math.max(0, pendingScroll - step);
        } else {
            historyScroll = Math.max(0, historyScroll - step * 3);
        }
        return true;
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
        return picker != null && picker.keyPressed(key);
    }
}
