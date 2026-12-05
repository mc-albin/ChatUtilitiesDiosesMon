package chatutilities.ui;

import chatutilities.core.trade.Trade;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.function.BiConsumer;

/**
 * Leave a note ("recado") for a player: kept by the friends server for 7 days and read in
 * Comercio > Recados. For an ad it can carry an offer (amount and currency).
 */
public class NoteScreen extends Screen {
    private static final int W = 260;
    private static final int H = 128;

    private final Screen parent;
    private final String to;
    private final long listing;
    private final String about;
    private final BiConsumer<String, Integer> status;
    private String text = "";
    private String amount = "";
    private int cur = -1;
    private int px;
    private int py;

    public NoteScreen(Screen parent, String to, long listing, String about, BiConsumer<String, Integer> status) {
        super(Text.literal("Recado"));
        this.parent = parent;
        this.to = to;
        this.listing = listing;
        this.about = about;
        this.status = status;
    }

    @Override
    protected void init() {
        px = (width - W) / 2;
        py = (height - H) / 2;
        UiField f = addDrawableChild(new UiField(textRenderer, px + 10, py + 34, W - 20, 16, "Escribe tu recado…"));
        f.setMaxLength(200);
        f.setText(text);
        f.setChangedListener(s -> text = s);
        setInitialFocus(f);
        UiField a = addDrawableChild(new UiField(textRenderer, px + 10, py + 78, 90, 16, "Cantidad"));
        a.setMaxLength(16);
        a.setTextPredicate(s -> s.matches("[0-9.]*") && s.replace(".", "").length() <= 12);
        a.setText(amount);
        a.setChangedListener(s -> {
            String formatted = chatutilities.core.pay.PayCommand.format(s);
            if (!formatted.equals(s)) {
                a.setText(formatted);
                return;
            }
            amount = s;
        });
        int cw = (W - 20 - 96 - 6) / 3;
        for (int i = 0; i < 3; i++) {
            int k = i;
            addDrawableChild(new UiButton(px + 106 + i * (cw + 3), py + 78, cw, 16, Trade.CUR_NAMES[i], UiButton.Style.NORMAL,
                    () -> {
                        cur = cur == k ? -1 : k;
                        clearAndInit();
                    }).solid().selected(cur == i));
        }
        addDrawableChild(new UiButton(px + W - 150, py + H - 24, 66, 16, "Cancelar", UiButton.Style.NORMAL, this::close).solid());
        addDrawableChild(new UiButton(px + W - 78, py + H - 24, 68, 16, "Enviar", UiButton.Style.ACCENT, this::send).solid());
    }

    private void send() {
        String t = text.strip();
        if (t.isEmpty()) {
            status.accept("Escribe algo en el recado.", Theme.DANGER);
            return;
        }
        long p = 0;
        try {
            p = amount.isBlank() ? 0 : Long.parseLong(amount.replace(".", ""));
        } catch (NumberFormatException ignored) {
            // no offer
        }
        String c = cur >= 0 && p > 0 ? Trade.CURS[cur] : null;
        if (!Trade.note(listing, to, about, t, c, c == null ? 0 : p)) {
            status.accept("Sin conexión con Amigos: no se pudo dejar el recado.", Theme.DANGER);
        }
        close();
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        super.renderBackground(c, mouseX, mouseY, delta);
        Theme.box(c, px, py, W, H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF2), Theme.withAlpha(Theme.ACCENT, 0xAA));
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        c.drawText(textRenderer, textRenderer.trimToWidth("Recado para " + to, W - 20), px + 10, py + 8, Theme.ACCENT, true);
        if (!about.isEmpty()) {
            c.drawText(textRenderer, textRenderer.trimToWidth("Sobre: " + about, W - 20), px + 10, py + 20, Theme.MUTED, false);
        }
        c.drawText(textRenderer, "Ofrecer", px + 10, py + 66, Theme.FAINT, false);
        String n = text.length() + "/200";
        c.drawText(textRenderer, n, px + W - 10 - textRenderer.getWidth(n), py + 54, Theme.FAINT, false);
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
