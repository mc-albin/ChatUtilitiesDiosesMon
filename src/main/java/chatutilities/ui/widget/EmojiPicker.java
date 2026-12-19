package chatutilities.ui.widget;

import chatutilities.core.chat.Emojis;
import chatutilities.ui.Theme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/**
 * Grid of emojis that opens above the message box, split in sections (caritas, manos, corazones…)
 * chosen with the tabs on top. A click writes the emoji where the cursor is; the grid stays open to
 * add more, and closes with a click outside or ESC. The first tab, Frecuentes, holds the favourites
 * (right click on any emoji) and then the most used ones, like on a phone.
 */
public final class EmojiPicker {
    private static final int COLS = 9;
    private static final int ROWS = 5;
    /** Each emoji is drawn at 1.5x (12 px) in a cell with room around it. */
    private static final int CELL = 20;
    private static final float SCALE = 1.5f;
    private static final int PAD = 7;
    private static final int TITLE = 12;
    /** Row of section tabs under the title. */
    private static final int TABS = 20;
    private static final int W = COLS * CELL + PAD * 2 + 6;
    private static final int H = ROWS * CELL + PAD * 2 + TITLE + TABS;
    /** Section shown, kept while the game runs: 0 is Frecuentes, then {@link Emojis#CATEGORIES}; -1 not chosen yet. */
    private static int section = -1;
    /** Most emojis the Frecuentes tab holds. */
    private static final int FREQUENT = COLS * ROWS;
    private static final int STAR = 0x2B50;
    private static boolean dirty;

    private UiField field;
    private int px;
    private int py;
    private int scroll;

    public boolean isOpen() {
        return field != null;
    }

    public void close() {
        field = null;
        saveUse();
    }

    private static void saveUse() {
        if (dirty) {
            dirty = false;
            chatutilities.core.config.ModConfig.save();
        }
    }

    private static int tabs() {
        return Emojis.CATEGORIES.length + 1;
    }

    private static String hex(int cp) {
        return Integer.toHexString(cp);
    }

    /** Favourites first, then the others by how often they were picked. */
    private static int[] frequent() {
        var cfg = chatutilities.core.config.ModConfig.get();
        java.util.List<Integer> out = new java.util.ArrayList<>();
        java.util.Set<String> known = new java.util.HashSet<>();
        for (int cp : Emojis.ALL) {
            known.add(hex(cp));
        }
        for (String f : cfg.emojiFav) {
            if (known.contains(f)) {
                out.add(Integer.parseInt(f, 16));
            }
        }
        cfg.emojiUse.entrySet().stream()
                .filter(e -> known.contains(e.getKey()) && !cfg.emojiFav.contains(e.getKey()) && e.getValue() > 0)
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .forEach(e -> out.add(Integer.parseInt(e.getKey(), 16)));
        return out.stream().limit(FREQUENT).mapToInt(Integer::intValue).toArray();
    }

    private static String sectionName() {
        return section == 0 ? "Frecuentes" : Emojis.CATEGORIES[section - 1].name();
    }

    private static int tabIcon(int k) {
        return k == 0 ? STAR : Emojis.CATEGORIES[k - 1].icon();
    }

    /** Opens the grid above (or below) the button at bx, by, writing into {@code target}. */
    public void toggle(UiField target, int bx, int by, int areaX, int areaY, int areaW, int areaH) {
        if (field != null) {
            field = null;
            return;
        }
        field = target;
        if (section < 0) {
            // First time: Frecuentes when there is something in it.
            section = frequent().length > 0 ? 0 : 1;
        }
        frozen = null;
        px = Math.max(areaX, Math.min(bx + 20 - W, areaX + areaW - W));
        py = by - H - 3 >= areaY ? by - H - 3 : Math.min(by + 23, areaY + areaH - H);
    }

    /** The Frecuentes grid as it was when shown, so emojis do not move under the mouse while picking. */
    private static int[] frozen;

    private static int[] list() {
        if (section == 0) {
            if (frozen == null) {
                frozen = frequent();
            }
            return frozen;
        }
        return Emojis.CATEGORIES[section - 1].list();
    }

    private int rows() {
        return (list().length + COLS - 1) / COLS;
    }

    private int gridTop() {
        return py + PAD + TITLE + TABS;
    }

    private int at(double mx, double my) {
        int cx = (int) Math.floor((mx - px - PAD) / CELL);
        int cy = (int) Math.floor((my - gridTop()) / CELL);
        if (cx < 0 || cx >= COLS || cy < 0 || cy >= ROWS) {
            return -1;
        }
        int i = (cy + scroll) * COLS + cx;
        return i < list().length ? i : -1;
    }

    /** Section tab under the mouse, or -1. */
    private int tabAt(double mx, double my) {
        int ty = py + PAD + TITLE;
        if (my < ty || my >= ty + TABS - 2) {
            return -1;
        }
        int step = (W - PAD * 2) / tabs();
        int i = (int) Math.floor((mx - px - PAD) / step);
        return i >= 0 && i < tabs() ? i : -1;
    }

    public void render(DrawContext c, TextRenderer tr, int mouseX, int mouseY) {
        if (field == null) {
            return;
        }
        var m = c.getMatrices();
        m.push();
        m.translate(0, 0, 400);
        Theme.round(c, px + 1, py + 2, W, H, Theme.R_PANEL, Theme.withAlpha(0, 0x50));
        Theme.box(c, px, py, W, H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(Theme.ACCENT, 0xA0));
        // Over an emoji the title says how to mark it as favourite.
        boolean overEmoji = at(mouseX, mouseY) >= 0;
        String title = overEmoji ? "Clic derecho: favorito" : "Emojis \u00b7 " + sectionName();
        c.drawText(tr, title, px + PAD, py + PAD - 1, overEmoji ? Theme.FAINT : Theme.MUTED, false);
        // Section tabs: the open one with an accent line under it.
        int step = (W - PAD * 2) / tabs();
        int ty = py + PAD + TITLE;
        int overTab = tabAt(mouseX, mouseY);
        for (int k = 0; k < tabs(); k++) {
            int tx = px + PAD + k * step;
            if (k == section) {
                Theme.round(c, tx + 1, ty, step - 2, TABS - 3, 3, Theme.withAlpha(Theme.ACCENT, 0x30));
                c.fill(tx + 4, ty + TABS - 4, tx + step - 4, ty + TABS - 3, Theme.ACCENT);
            } else if (k == overTab) {
                Theme.round(c, tx + 1, ty, step - 2, TABS - 3, 3, Theme.CARD_HOVER);
            }
            String icon = Emojis.text(tabIcon(k));
            c.drawText(tr, icon, tx + (step - tr.getWidth(icon)) / 2, ty + 5, k == section ? 0xFFFFFFFF : 0xB0FFFFFF, false);
        }
        c.fill(px + PAD, ty + TABS - 2, px + W - PAD, ty + TABS - 1, Theme.BORDER);
        int[] list = list();
        int hover = at(mouseX, mouseY);
        if (list.length == 0) {
            c.drawText(tr, "Los que m\u00e1s uses saldr\u00e1n aqu\u00ed.", px + PAD + 2, gridTop() + 6, Theme.FAINT, false);
        }
        java.util.List<String> favs = chatutilities.core.config.ModConfig.get().emojiFav;
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                int i = (r + scroll) * COLS + col;
                if (i >= list.length) {
                    break;
                }
                int ex = px + PAD + col * CELL;
                int ey = gridTop() + r * CELL;
                if (i == hover) {
                    Theme.round(c, ex + 1, ey + 1, CELL - 2, CELL - 2, 3, Theme.CARD_HOVER);
                }
                String e = Emojis.text(list[i]);
                m.push();
                m.translate(ex + (CELL - tr.getWidth(e) * SCALE) / 2f, ey + (CELL - 8 * SCALE) / 2f + 1, 0);
                m.scale(SCALE, SCALE, 1);
                c.drawText(tr, e, 0, 0, 0xFFFFFFFF, false);
                m.pop();
                if (favs.contains(hex(list[i]))) {
                    // Favourite: a small gold dot in the corner.
                    Theme.round(c, ex + CELL - 5, ey + 2, 3, 3, 1, 0xFFFFD34D);
                }
            }
        }
        int total = rows();
        if (total > ROWS) {
            int trackH = ROWS * CELL;
            int thumb = Math.max(8, trackH * ROWS / total);
            int pos = (trackH - thumb) * scroll / Math.max(1, total - ROWS);
            Theme.round(c, px + W - 6, gridTop() + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        m.pop();
    }

    /** @return true when the click was used; a click outside closes the grid and goes through */
    public boolean mouseClicked(double mx, double my, int button) {
        if (field == null) {
            return false;
        }
        if (mx < px || mx >= px + W || my < py || my >= py + H) {
            close();
            return false;
        }
        int tab = tabAt(mx, my);
        if (button == 0 && tab >= 0) {
            section = tab;
            frozen = null;
            scroll = 0;
            return true;
        }
        int i = at(mx, my);
        if (button == 0 && i >= 0) {
            int cp = list()[i];
            field.write(Emojis.text(cp));
            field.setFocused(true);
            var use = chatutilities.core.config.ModConfig.get().emojiUse;
            use.merge(hex(cp), 1, Integer::sum);
            dirty = true;
        } else if (button == 1 && i >= 0) {
            var favs = chatutilities.core.config.ModConfig.get().emojiFav;
            String k = hex(list()[i]);
            if (!favs.remove(k)) {
                favs.add(k);
            }
            frozen = null;
            dirty = true;
            saveUse();
        }
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        if (field == null || mx < px || mx >= px + W || my < py || my >= py + H) {
            return false;
        }
        scroll = (int) Math.max(0, Math.min(Math.max(0, rows() - ROWS), scroll - Math.signum(amount)));
        return true;
    }
}
