package chatutilities.ui.widget;

import chatutilities.core.gif.GifSaved;
import chatutilities.core.gif.Gifs;
import chatutilities.ui.Theme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.List;
import java.util.function.Consumer;

/**
 * GIFs at hand, above the message box of Privados and Grupos: Recientes (the ones you sent) and
 * Favoritos (saved with right click). A click sends that GIF at once; right click saves or removes it.
 */
public final class GifPicker {
    private static final int COLS = 4;
    private static final int ROWS = 3;
    private static final int CW = 48;
    private static final int CH = 40;
    private static final int PAD = 7;
    private static final int TITLE = 12;
    private static final int TABS = 16;
    private static final int HINT = 11;
    private static final int W = COLS * CW + PAD * 2 + 4;
    private static final int H = PAD * 2 + TITLE + TABS + ROWS * CH + HINT;
    private static final String[] TAB_NAMES = {"Recientes", "Favoritos"};
    /** Tab shown, kept while the game runs. */
    private static int tab;

    private Consumer<String> send;
    private int px;
    private int py;
    private int scroll;

    public boolean isOpen() {
        return send != null;
    }

    public void close() {
        send = null;
    }

    /** Opens the grid above (or below) the button at bx, by; {@code send} sends the GIF picked. */
    public void toggle(Consumer<String> send, int bx, int by, int areaX, int areaY, int areaW, int areaH) {
        if (this.send != null) {
            this.send = null;
            return;
        }
        this.send = send;
        scroll = 0;
        if (tab == 0 && GifSaved.recent().isEmpty() && !GifSaved.favourites().isEmpty()) {
            tab = 1;
        }
        px = Math.max(areaX, Math.min(bx + 20 - W, areaX + areaW - W));
        py = by - H - 3 >= areaY ? by - H - 3 : Math.min(by + 23, areaY + areaH - H);
    }

    private static List<String> list() {
        return tab == 0 ? GifSaved.recent() : GifSaved.favourites();
    }

    private int gridTop() {
        return py + PAD + TITLE + TABS;
    }

    private int rows() {
        return (list().size() + COLS - 1) / COLS;
    }

    private int at(double mx, double my) {
        int cx = (int) Math.floor((mx - px - PAD) / CW);
        int cy = (int) Math.floor((my - gridTop()) / CH);
        if (cx < 0 || cx >= COLS || cy < 0 || cy >= ROWS) {
            return -1;
        }
        int i = (cy + scroll) * COLS + cx;
        return i < list().size() ? i : -1;
    }

    private int tabAt(double mx, double my) {
        int ty = py + PAD + TITLE;
        if (my < ty || my >= ty + TABS - 2 || mx < px + PAD || mx >= px + W - PAD) {
            return -1;
        }
        return (int) ((mx - px - PAD) / ((W - PAD * 2) / 2.0));
    }

    public void render(DrawContext c, TextRenderer tr, int mouseX, int mouseY) {
        if (send == null) {
            return;
        }
        var m = c.getMatrices();
        m.push();
        m.translate(0, 0, 400);
        Theme.round(c, px + 1, py + 2, W, H, Theme.R_PANEL, Theme.withAlpha(0, 0x50));
        Theme.box(c, px, py, W, H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(Theme.ACCENT, 0xA0));
        boolean over = at(mouseX, mouseY) >= 0;
        c.drawText(tr, over ? "Clic: enviar \u00b7 clic derecho: " + (tab == 1 ? "quitar" : "guardar") : "GIFs",
                px + PAD, py + PAD - 1, over ? Theme.FAINT : Theme.MUTED, false);
        int ty = py + PAD + TITLE;
        int half = (W - PAD * 2) / 2;
        int overTab = tabAt(mouseX, mouseY);
        for (int k = 0; k < 2; k++) {
            int tx = px + PAD + k * half;
            if (k == tab) {
                Theme.round(c, tx + 1, ty, half - 2, TABS - 3, 3, Theme.withAlpha(Theme.ACCENT, 0x30));
                c.fill(tx + 4, ty + TABS - 4, tx + half - 4, ty + TABS - 3, Theme.ACCENT);
            } else if (k == overTab) {
                Theme.round(c, tx + 1, ty, half - 2, TABS - 3, 3, Theme.CARD_HOVER);
            }
            String name = TAB_NAMES[k];
            c.drawText(tr, name, tx + (half - tr.getWidth(name)) / 2, ty + 3, k == tab ? Theme.BRIGHT : Theme.DIM, false);
        }
        List<String> list = list();
        if (list.isEmpty()) {
            String empty = tab == 0 ? "Los GIFs que mandes saldr\u00e1n aqu\u00ed." : "Clic derecho en un GIF para guardarlo.";
            c.drawText(tr, tr.trimToWidth(empty, W - PAD * 2), px + PAD, gridTop() + 6, Theme.FAINT, false);
        }
        int hover = at(mouseX, mouseY);
        long now = System.currentTimeMillis();
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                int i = (r + scroll) * COLS + col;
                if (i >= list.size()) {
                    break;
                }
                int cx = px + PAD + col * CW;
                int cy = gridTop() + r * CH;
                Theme.round(c, cx + 1, cy + 1, CW - 2, CH - 2, 3, i == hover ? Theme.CARD_HOVER : Theme.withAlpha(0x000000, 0x40));
                drawThumb(c, tr, list.get(i), cx + 3, cy + 3, CW - 6, CH - 6, now, i == hover);
                if (GifSaved.isFavourite(list.get(i))) {
                    Theme.round(c, cx + CW - 6, cy + 3, 3, 3, 1, 0xFFFFD34D);
                }
            }
        }
        int total = rows();
        if (total > ROWS) {
            int trackH = ROWS * CH;
            int thumb = Math.max(8, trackH * ROWS / total);
            int pos = (trackH - thumb) * scroll / Math.max(1, total - ROWS);
            Theme.round(c, px + W - 5, gridTop() + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        String hint = "Pega un enlace de Giphy, Tenor, Imgur o Discord";
        c.drawText(tr, tr.trimToWidth(hint, W - PAD * 2), px + PAD, py + H - PAD - 8, Theme.FAINT, false);
        m.pop();
    }

    /** A GIF fitted in a cell, keeping its shape. */
    private static void drawThumb(DrawContext c, TextRenderer tr, String url, int x, int y, int w, int h, long now, boolean move) {
        Gifs.Gif g = move ? Gifs.get(url) : null;
        if (g == null || g.state() != Gifs.State.READY) {
            g = Gifs.still(url);
        }
        if (g == null || g.state() == Gifs.State.FAILED) {
            c.drawText(tr, "\u2715", x + (w - tr.getWidth("\u2715")) / 2, y + (h - 8) / 2, Theme.FAINT, false);
            return;
        }
        var frame = g.state() == Gifs.State.READY ? g.frame(now) : null;
        if (frame == null) {
            int a = 0x28 + (int) (0x18 * (1 + Math.sin(now / 350.0)) / 2);
            Theme.round(c, x, y, w, h, 3, Theme.withAlpha(Theme.MUTED, a));
            return;
        }
        float s = Math.min((float) w / g.width(), (float) h / g.height());
        int dw = Math.max(1, Math.round(g.width() * s));
        int dh = Math.max(1, Math.round(g.height() * s));
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        c.drawTexture(frame, x + (w - dw) / 2, y + (h - dh) / 2, dw, dh, 0, 0, g.width(), g.height(), g.width(), g.height());
    }

    /** @return true when the click was used; a click outside closes the grid and goes through */
    public boolean mouseClicked(double mx, double my, int button) {
        if (send == null) {
            return false;
        }
        if (mx < px || mx >= px + W || my < py || my >= py + H) {
            send = null;
            return false;
        }
        int t = tabAt(mx, my);
        if (button == 0 && t >= 0 && t <= 1) {
            tab = t;
            scroll = 0;
            return true;
        }
        int i = at(mx, my);
        if (i < 0) {
            return true;
        }
        String url = list().get(i);
        if (button == 0) {
            Consumer<String> s = send;
            send = null;
            s.accept(url);
        } else if (button == 1) {
            GifSaved.toggleFavourite(url);
            int max = Math.max(0, rows() - ROWS);
            scroll = Math.min(scroll, max);
        }
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        if (send == null || mx < px || mx >= px + W || my < py || my >= py + H) {
            return false;
        }
        scroll = (int) Math.max(0, Math.min(Math.max(0, rows() - ROWS), scroll - Math.signum(amount)));
        return true;
    }
}
