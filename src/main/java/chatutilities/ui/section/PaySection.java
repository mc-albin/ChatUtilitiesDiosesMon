package chatutilities.ui.section;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.ChatText;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.pay.Currency;
import chatutilities.core.pay.PayCommand;
import chatutilities.core.pay.PayHistory;
import chatutilities.core.players.PlayerHeads;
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
 * One tab with two cards: on the left the form, {@code /pay <player> <currency> <amount>} with a
 * two-step confirmation; on the right the history, every payment, confirmed, rejected or waiting
 * for the server.
 */
public class PaySection extends Section {
    private static final long CONFIRM_MS = 5000L;
    private static final int FORM_W = 300;
    private static final int ROW = 14;
    private static final long[] QUICK = {1_000L, 10_000L, 100_000L, 1_000_000L};
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private final List<UiButton> currencies = new ArrayList<>();
    private Currency currency = Currency.POKEDOLARES;
    private PlayerPicker picker;
    private UiField amount;
    private UiButton pay;
    private String playerDraft = "";
    private String amountDraft = "";
    private long armedUntil;
    private String armedCommand = "";
    private int scroll;
    private int listTop;
    private int formX;
    private int formW;
    /** History card: x, width and the list's left and right edges. */
    private int histX;
    private int histW;

    @Override
    public String id() {
        return "pay";
    }

    @Override
    public String title() {
        return "Pagos";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("pagos");
    }

    @Override
    public int minBodyW() {
        return 340;
    }

    @Override
    public int minBodyH() {
        return 174;
    }

    @Override
    protected void build() {
        picker = null;
        pay = null;
        currencies.clear();
        formW = Math.max(200, Math.min(FORM_W, w * 44 / 100));
        formX = x;
        histX = formX + formW + 8;
        histW = x + w - histX;
        int fx = formX + 8;
        int fw = formW - 16;
        int fy = y + 8;
        UiField player = add(new UiField(tr, fx + 20, fy, fw - 20, 18, "Nombre del jugador…"));
        player.setText(playerDraft);
        picker = new PlayerPicker(player, s -> {
            playerDraft = s;
            disarm();
        }, null);
        // Each button as wide as its label (plus padding), the spare width shared equally.
        Currency[] all = Currency.values();
        String[] labels = new String[all.length];
        int[] widths = new int[all.length];
        int used = 0;
        for (int i = 0; i < all.length; i++) {
            labels[i] = switch (all[i]) {
                case POKEDOLARES -> "Pokédólares";
                case BATTLE -> "Battle P.";
                case SAFARI -> "Safari P.";
            };
            widths[i] = tr.getWidth(labels[i]) + 10;
            used += widths[i];
        }
        int spare = Math.max(0, fw - used - 3 * (all.length - 1)) / all.length;
        int cx = fx;
        for (int i = 0; i < all.length; i++) {
            Currency c = all[i];
            int cw = i == all.length - 1 ? fx + fw - cx : widths[i] + spare;
            UiButton b = add(new UiButton(cx, fy + 24, cw, 16, labels[i], UiButton.Style.NORMAL, () -> {
                currency = c;
                disarm();
                updateCurrencies();
            }).solid().tooltip(c.label));
            currencies.add(b);
            cx += cw + 3;
        }
        updateCurrencies();
        amount = add(new UiField(tr, fx, fy + 46, fw, 18, "Cantidad"));
        amount.setMaxLength(16);
        // Only digits can be typed; dots are inserted automatically as thousands separators.
        amount.setTextPredicate(s -> s.matches("[0-9.]*") && s.replace(".", "").length() <= 12);
        amount.setText(amountDraft);
        amount.setChangedListener(s -> {
            String formatted = PayCommand.format(s);
            if (!formatted.equals(s)) {
                amount.setText(formatted);
                amount.setCursorToEnd(false);
                return;
            }
            amountDraft = s;
            disarm();
        });
        int qw = (fw - 3 * 3) / 4;
        for (int i = 0; i < QUICK.length; i++) {
            long add = QUICK[i];
            String label = "+" + (add >= 1_000_000 ? add / 1_000_000 + "M" : add / 1_000 + "K");
            add(new UiButton(fx + i * (qw + 3), fy + 68, qw, 14, label, UiButton.Style.NORMAL, () -> addAmount(add)).solid());
        }
        pay = add(new UiButton(fx, Math.min(fy + 124, y + h - 22), fw, 20, "Pagar", UiButton.Style.ACCENT, this::press).solid());
    }

    /** Opens the form with this player already chosen (from the name menu). */
    public void prefill(String name) {
        playerDraft = name;
        disarm();
    }

    private void addAmount(long add) {
        long current = 0;
        try {
            current = Long.parseLong(amount.getText().replace(".", ""));
        } catch (NumberFormatException ignored) {
            // Empty field: start from zero.
        }
        amount.setText(PayCommand.format(Long.toString(Math.min(999_999_999_999L, current + add))));
    }

    private void updateCurrencies() {
        for (int i = 0; i < currencies.size(); i++) {
            Currency c = Currency.values()[i];
            UiButton b = currencies.get(i);
            b.selected(c == currency);
            b.tint(c == currency ? () -> c.color : null);
        }
    }

    private String preview() {
        try {
            return PayCommand.build(picker.value(), currency, amount.getText());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void disarm() {
        armedUntil = 0;
        armedCommand = "";
        if (pay != null) {
            pay.setLabel("Pagar");
            pay.setStyle(UiButton.Style.ACCENT);
        }
    }

    private void press() {
        String command;
        try {
            command = PayCommand.build(picker.value(), currency, amount.getText());
        } catch (IllegalArgumentException e) {
            status(e.getMessage(), Theme.WARN);
            return;
        }
        if (!ServerCommands.usable("pay")) {
            status("Los pagos no est\u00e1n disponibles aqu\u00ed.", Theme.DANGER);
            return;
        }
        if (ServerCommands.payCurrency(currency.id) == ServerCommands.Support.NO) {
            status("El servidor no acepta la moneda \"" + currency.id + "\".", Theme.DANGER);
            return;
        }
        long now = System.currentTimeMillis();
        if (now < armedUntil && command.equals(armedCommand)) {
            ServerCommands.send(command);
            status("Pago enviado. Su estado sale a la derecha.", Theme.SUCCESS);
            amount.setText("");
            disarm();
            return;
        }
        armedCommand = command;
        armedUntil = now + CONFIRM_MS;
        pay.setLabel("Pulsa otra vez para confirmar");
        pay.setStyle(UiButton.Style.DANGER);
    }

    @Override
    public void tick() {
        if (picker != null) {
            picker.tick();
        }
        if (armedUntil != 0 && System.currentTimeMillis() > armedUntil) {
            disarm();
        }
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        renderForm(c);
        renderHistory(c, mouseX, mouseY);
    }

    private void renderForm(DrawContext c) {
        int fx = formX + 8;
        int fw = formW - 16;
        int fy = y + 8;
        int bottom = pay.getY() + pay.getHeight() + 8;
        Theme.box(c, formX, y, formW, bottom - y, Theme.R_CARD, Theme.CARD, Theme.BORDER);
        String name = picker.value();
        if (ChatText.validName(name)) {
            PlayerSkinDrawer.draw(c, PlayerHeads.get(name), fx, fy + 1, 16);
        } else {
            Theme.round(c, fx, fy + 1, 16, 16, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0x99));
        }
        int sy = fy + 92;
        if (preview() == null) {
            c.drawText(tr, "Completa jugador y cantidad.", fx, sy, Theme.FAINT, false);
        } else {
            String lead = "Vas a enviar ";
            c.drawText(tr, lead, fx, sy, Theme.MUTED, false);
            c.drawText(tr, tr.trimToWidth(amount.getText() + " " + currency.label, fw - tr.getWidth(lead)),
                    fx + tr.getWidth(lead), sy, currency.color, false);
            c.drawText(tr, tr.trimToWidth("a " + name, fw), fx, sy + 11, Theme.TEXT, false);
        }
        drawStatus(c, formX, Math.min(bottom + 6, y + h - 9));
    }

    private static String unit(PayHistory.Payment p) {
        Currency cur = currencyOf(p.currency);
        return cur == null ? p.currency : switch (cur) {
            case POKEDOLARES -> "$";
            case BATTLE -> "BP";
            case SAFARI -> "SP";
        };
    }

    /** History card: date, player, amount and state (a short mark when the card is narrow). */
    private void renderHistory(DrawContext c, int mouseX, int mouseY) {
        column(c, histX, y, histW, h, "Historial", null);
        int lx = histX + 4;
        int lw = histW - 8;
        boolean narrow = lw < 250;
        // Very narrow: no time and no name, only the arrow, the amount and the mark.
        boolean tiny = lw < 200;
        int colTime = lx + 2;
        int colName = tiny ? colTime + 11 : colTime + tr.getWidth(narrow ? "00:00" : "00/00 00:00") + 14;
        int right = lx + lw - 4;
        int colMoney = tiny ? colName : narrow ? right - 14 - tr.getWidth("-1.000.000 $") : lx + lw * 50 / 100;
        listTop = y + COLUMN_HEAD + 4;
        List<PayHistory.Payment> all = ChatUtilitiesCore.PAYS.list();
        if (all.isEmpty()) {
            c.drawText(tr, "A\u00fan no hay pagos.", colTime, listTop + 4, Theme.FAINT, false);
            return;
        }
        int x = lx;
        int w = lw;
        int bottom = y + h - 4;
        int visible = Math.max(1, (bottom - listTop) / ROW);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, all.size() - visible)));
        long now = System.currentTimeMillis();
        LocalDate today = LocalDate.now();
        int ry = listTop;
        for (int i = scroll; i < all.size() && i < scroll + visible; i++) {
            PayHistory.Payment p = all.get(i);
            boolean hover = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW;
            if (hover) {
                Theme.round(c, x, ry, w - 4, ROW, Theme.R_SMALL, Theme.CARD_HOVER);
            } else if ((i & 1) == 1) {
                Theme.round(c, x, ry, w - 4, ROW, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0x55));
            }
            int ty = ry + 3;
            Instant at = Instant.ofEpochMilli(p.time);
            boolean isToday = at.atZone(ZoneId.systemDefault()).toLocalDate().equals(today);
            if (!tiny) {
                c.drawText(tr, (isToday || narrow ? TIME : DAY).format(at), colTime, ty, Theme.FAINT, false);
                c.drawText(tr, tr.trimToWidth(p.player, colMoney - colName - 6), colName, ty, Theme.TEXT, false);
            }
            c.drawText(tr, p.outgoing ? "↑" : "↓", colName - 11, ty, p.outgoing ? Theme.INFO : Theme.SUCCESS, false);
            String money = (p.outgoing ? "-" : "+") + PayCommand.format(Long.toString(p.amount)) + " " + unit(p);
            money = tr.trimToWidth(money, right - colMoney - (narrow ? 12 : tr.getWidth("Sin confirmar") + 4));
            c.drawText(tr, money, colMoney, ty, p.rejected ? Theme.FAINT : p.outgoing ? Theme.DANGER_SOFT : Theme.SUCCESS, false);
            String state;
            int color;
            if (!p.outgoing) {
                state = "Recibido";
                color = Theme.SUCCESS;
            } else if (p.rejected) {
                state = "Rechazado";
                color = Theme.DANGER;
            } else if (p.confirmed) {
                state = "Pagado";
                color = Theme.SUCCESS;
            } else if (PayHistory.pending(p, now)) {
                state = "Enviando…";
                color = Theme.WARN;
            } else {
                state = "Sin confirmar";
                color = Theme.WARN;
            }
            if (narrow) {
                String mark = !p.outgoing || p.confirmed ? "\u2714" : p.rejected ? "\u2716" : "\u2026";
                c.drawText(tr, mark, right - tr.getWidth(mark), ty, color, false);
            } else {
                c.drawText(tr, state, right - tr.getWidth(state), ty, color, false);
            }
            ry += ROW;
        }
        if (all.size() > visible) {
            int trackH = bottom - listTop;
            int thumb = Math.max(8, trackH * visible / all.size());
            int pos = (int) ((long) (trackH - thumb) * scroll / Math.max(1, all.size() - visible));
            Theme.round(c, x + w - 2, listTop + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
    }

    private static Currency currencyOf(String id) {
        for (Currency c : Currency.values()) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        return null;
    }

    /** History row: right click opens the name menu, left click opens the form with that player. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (mx < histX || mx >= histX + histW || my < listTop || my >= y + h - 4) {
            return false;
        }
        List<PayHistory.Payment> all = ChatUtilitiesCore.PAYS.list();
        int row = (int) ((my - listTop) / ROW);
        int index = scroll + row;
        if (index < 0 || index >= all.size()) {
            return false;
        }
        String player = all.get(index).player;
        if (button == 1) {
            openNameMenu(player, mx, my);
            return true;
        }
        if (button == 0 && ChatText.validName(player)) {
            prefill(player);
            screen.relayout();
            status("Jugador elegido: " + player, Theme.MUTED);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (mx >= histX && mx < histX + histW && my >= y && my < y + h) {
            scroll = Math.max(0, scroll - 3 * (int) Math.signum(amount));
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
        return picker != null && picker.keyPressed(key);
    }
}
