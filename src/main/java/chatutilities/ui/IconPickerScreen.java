package chatutilities.ui;

import chatutilities.core.config.ModConfig;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pick the icon of a home or a protection from every item in the game (Cobblemon's included):
 * type to filter by name or id, click one to keep it. Saved in the config under {@code key}.
 */
public class IconPickerScreen extends Screen {
    private static final int CELL = 20;

    private final Screen parent;
    private final String key;
    private final String what;
    private String query = "";
    private int scroll;
    private final List<Item> all = new ArrayList<>();
    private List<Item> shown = new ArrayList<>();
    private int gx;
    private int gy;
    private int cols;
    private int rows;

    public IconPickerScreen(Screen parent, String key, String what) {
        super(Text.literal("Elegir ícono"));
        this.parent = parent;
        this.key = key;
        this.what = what;
        for (Item item : Registries.ITEM) {
            if (item != Items.AIR) {
                all.add(item);
            }
        }
        filter();
    }

    /** Stored icon for {@code key}, or {@code fallback}. */
    public static ItemStack icon(String key, ItemStack fallback) {
        String id = ModConfig.get().icons.get(key);
        if (id == null) {
            return fallback;
        }
        Identifier ident = Identifier.tryParse(id);
        Item item = ident == null ? Items.AIR : Registries.ITEM.get(ident);
        return item == Items.AIR ? fallback : new ItemStack(item);
    }

    private void filter() {
        String q = query.strip().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        for (Item item : all) {
            if (q.isEmpty() || Registries.ITEM.getId(item).toString().contains(q)
                    || item.getName().getString().toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(item);
            }
        }
        scroll = 0;
    }

    @Override
    protected void init() {
        int pw = Math.min(width - 20, 360);
        int px = (width - pw) / 2;
        int top = 30;
        UiField search = addDrawableChild(new UiField(textRenderer, px, top, pw - 150, 16, "Buscar ítem (nombre o id)…"));
        search.setMaxLength(48);
        search.setText(query);
        search.setChangedListener(s -> {
            query = s;
            filter();
        });
        setInitialFocus(search);
        addDrawableChild(new UiButton(px + pw - 144, top, 70, 16, "Quitar", UiButton.Style.NORMAL, () -> {
            ModConfig.get().icons.remove(key);
            ModConfig.save();
            close();
        }).tooltip("Volver al ícono de siempre"));
        addDrawableChild(new UiButton(px + pw - 70, top, 70, 16, "Cancelar", UiButton.Style.NORMAL, this::close));
        cols = Math.max(4, pw / CELL);
        gx = px + (pw - cols * CELL) / 2;
        gy = top + 24;
        rows = Math.max(1, (height - gy - 10) / CELL);
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        c.drawText(textRenderer, "Ícono para " + what, gx, 14, Theme.ACCENT, true);
        Theme.box(c, gx - 4, gy - 4, cols * CELL + 8, rows * CELL + 8, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xE0), Theme.BORDER);
        Item hovered = null;
        for (int i = 0; i < cols * rows; i++) {
            int idx = scroll * cols + i;
            if (idx >= shown.size()) {
                break;
            }
            int cx = gx + (i % cols) * CELL;
            int cy = gy + (i / cols) * CELL;
            boolean hover = mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;
            if (hover) {
                Theme.round(c, cx, cy, CELL, CELL, 3, Theme.SELECT);
                hovered = shown.get(idx);
            }
            c.drawItem(new ItemStack(shown.get(idx)), cx + 2, cy + 2);
        }
        if (shown.isEmpty()) {
            c.drawText(textRenderer, "Ningún ítem coincide.", gx + 4, gy + 4, Theme.FAINT, false);
        }
        if (hovered != null) {
            c.drawTooltip(textRenderer, List.of(hovered.getName(),
                    Text.literal(Registries.ITEM.getId(hovered).toString()).withColor(Theme.FAINT)), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        if (button == 0 && mx >= gx && my >= gy && mx < gx + cols * CELL && my < gy + rows * CELL) {
            int idx = scroll * cols + (int) ((my - gy) / CELL) * cols + (int) ((mx - gx) / CELL);
            if (idx < shown.size()) {
                ModConfig.get().icons.put(key, Registries.ITEM.getId(shown.get(idx)).toString());
                ModConfig.save();
                close();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        int maxRows = Math.max(0, (shown.size() + cols - 1) / cols - rows);
        scroll = Math.max(0, Math.min(maxRows, scroll - (int) Math.signum(v) * 2));
        return true;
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
