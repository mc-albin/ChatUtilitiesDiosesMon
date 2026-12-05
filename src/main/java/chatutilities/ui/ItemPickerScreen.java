package chatutilities.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Choose an item of your inventory to share: armour and off hand on top, then the inventory and
 * the hotbar. Clicking one hands a copy of the stack to {@code onPick}.
 */
public class ItemPickerScreen extends Screen {
    private static final int CELL = 22;
    private static final int COLS = 9;
    private static final int W = COLS * CELL + 20;

    private final Screen parent;
    private final String target;
    private final Consumer<ItemStack> onPick;
    private int px;
    private int py;
    private int gearY;
    private int invY;
    private String query = "";
    private final List<ItemStack> found = new ArrayList<>();

    public ItemPickerScreen(Screen parent, String target, Consumer<ItemStack> onPick) {
        super(Text.literal("Compartir ítem"));
        this.parent = parent;
        this.target = target;
        this.onPick = onPick;
    }

    private int height() {
        return 46 + 12 + CELL + 14 + 4 * CELL + 6 + 10;
    }

    @Override
    protected void init() {
        px = (width - W) / 2;
        py = Math.max(4, (height - height()) / 2);
        gearY = py + 46 + 12;
        invY = gearY + CELL + 14;
        chatutilities.ui.widget.UiField search = addDrawableChild(new chatutilities.ui.widget.UiField(textRenderer,
                px + 10, py + 22, W - 20, 16, "Buscar por nombre…"));
        search.setMaxLength(24);
        search.setText(query);
        search.setChangedListener(s -> {
            query = s;
            search();
        });
        setInitialFocus(search);
        search();
    }

    private PlayerInventory inv() {
        return client.player == null ? null : client.player.getInventory();
    }

    /** Armour (head to feet) and the off hand. */
    private List<ItemStack> gear() {
        List<ItemStack> out = new ArrayList<>();
        PlayerInventory inv = inv();
        if (inv == null) {
            return out;
        }
        for (int i = 3; i >= 0; i--) {
            out.add(inv.armor.get(i));
        }
        out.add(inv.offHand.get(0));
        return out;
    }

    /** Inventory rows, then the hotbar, like the game shows them. */
    private List<ItemStack> main() {
        List<ItemStack> out = new ArrayList<>();
        PlayerInventory inv = inv();
        if (inv == null) {
            return out;
        }
        for (int i = 9; i < 36; i++) {
            out.add(inv.main.get(i));
        }
        for (int i = 0; i < 9; i++) {
            out.add(inv.main.get(i));
        }
        return out;
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        super.renderBackground(c, mouseX, mouseY, delta);
        Theme.box(c, px, py, W, height(), Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF0), Theme.BORDER);
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        c.drawText(textRenderer, textRenderer.trimToWidth("Compartir con " + target, W - 30), px + 10, py + 8,
                Theme.ACCENT, true);
        boolean closeHover = mouseX >= px + W - 18 && mouseX < px + W - 4 && mouseY >= py + 4 && mouseY < py + 18;
        c.drawText(textRenderer, "✕", px + W - 15, py + 8, closeHover ? Theme.BRIGHT : Theme.DIM, false);

        ItemStack hovered = null;
        if (query.isBlank()) {
            c.drawText(textRenderer, "Equipo", px + 10, gearY - 10, Theme.FAINT, false);
            List<ItemStack> g = gear();
            for (int i = 0; i < g.size(); i++) {
                ItemStack h1 = cell(c, px + 10 + i * CELL, gearY, g.get(i), mouseX, mouseY);
                hovered = h1 != null ? h1 : hovered;
            }
            c.drawText(textRenderer, "Inventario", px + 10, invY - 10, Theme.FAINT, false);
            List<ItemStack> m = main();
            for (int i = 0; i < m.size(); i++) {
                int y = invY + (i / COLS) * CELL + (i >= 27 ? 4 : 0);
                ItemStack h1 = cell(c, px + 10 + (i % COLS) * CELL, y, m.get(i), mouseX, mouseY);
                hovered = h1 != null ? h1 : hovered;
            }
        } else {
            String head = found.isEmpty() ? "Ninguno coincide" : found.size() + (found.size() == 1 ? " coincide" : " coinciden");
            c.drawText(textRenderer, head, px + (W - textRenderer.getWidth(head)) / 2, gearY - 10, Theme.TEXT, false);
            for (int i = 0; i < Math.min(found.size(), 45); i++) {
                ItemStack h1 = cell(c, px + 10 + (i % COLS) * CELL, gearY + (i / COLS) * CELL, found.get(i), mouseX, mouseY);
                hovered = h1 != null ? h1 : hovered;
            }
        }
        if (hovered != null) {
            c.drawTooltip(textRenderer, Screen.getTooltipFromItem(client, hovered), mouseX, mouseY);
        }
    }

    /** One slot; returns its stack when the mouse is over a non-empty one. */
    private ItemStack cell(DrawContext c, int x, int y, ItemStack s, int mx, int my) {
        boolean hover = mx >= x && mx < x + CELL && my >= y && my < y + CELL;
        boolean empty = s == null || s.isEmpty();
        Theme.round(c, x + 1, y + 1, CELL - 2, CELL - 2, 3,
                !empty && hover ? Theme.SELECT : Theme.withAlpha(0x000000, 0x40));
        if (empty) {
            return null;
        }
        c.drawItem(s, x + 3, y + 3);
        c.drawItemInSlot(textRenderer, s, x + 3, y + 3);
        return hover ? s : null;
    }

    /** The stack under the mouse, or null. */
    private ItemStack at(double mx, double my) {
        if (mx < px + 10 || mx >= px + 10 + COLS * CELL) {
            return null;
        }
        int col = (int) ((mx - px - 10) / CELL);
        if (!query.isBlank()) {
            if (my < gearY) {
                return null;
            }
            int i = (int) ((my - gearY) / CELL) * COLS + col;
            return i < Math.min(found.size(), 45) ? found.get(i) : null;
        }
        if (my >= gearY && my < gearY + CELL) {
            List<ItemStack> g = gear();
            return col < g.size() ? g.get(col) : null;
        }
        List<ItemStack> m = main();
        for (int i = 0; i < m.size(); i++) {
            int y = invY + (i / COLS) * CELL + (i >= 27 ? 4 : 0);
            if (i % COLS == col && my >= y && my < y + CELL) {
                return m.get(i);
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) {
            return super.mouseClicked(mx, my, button);
        }
        if (mx >= px + W - 18 && mx < px + W - 4 && my >= py + 4 && my < py + 18) {
            close();
            return true;
        }
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        ItemStack s = at(mx, my);
        if (s != null && !s.isEmpty()) {
            ItemStack copy = s.copy();
            client.setScreen(parent);
            onPick.accept(copy);
            return true;
        }
        return false;
    }

    private void search() {
        found.clear();
        String q = fold(query);
        if (q.isEmpty()) {
            return;
        }
        List<ItemStack> all = new ArrayList<>(gear());
        all.addAll(main());
        for (ItemStack s : all) {
            if (!s.isEmpty() && fold(s.getName().getString()).contains(q)) {
                found.add(s);
            }
        }
    }

    private static String fold(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(java.util.Locale.ROOT).strip();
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
