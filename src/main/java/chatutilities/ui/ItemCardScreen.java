package chatutilities.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * A shared item: the icon on the left (with its durability) and, beside it, the name and what
 * the item has: enchantments, lore, attributes. The game's advanced lines (id, components) and
 * the name of the mod that adds it are left out.
 */
public class ItemCardScreen extends Screen {
    private static final int W = 260;
    private static final int LEFT = 56;

    private final Screen parent;
    private final ItemStack stack;
    private final String from;
    private final List<OrderedText> lines = new ArrayList<>();
    private int px;
    private int py;
    private int ph;
    private int scroll;
    private int visible;
    /** What a shulker box (or a bundle) holds, slot by slot; empty for other items. */
    private final List<ItemStack> inside = new ArrayList<>();
    private int gridY;

    public ItemCardScreen(Screen parent, ItemStack stack, String from) {
        super(Text.literal("Ítem"));
        this.parent = parent;
        this.stack = stack;
        this.from = from;
    }

    /** The tooltip without its name, the advanced lines or the mod's name. */
    private List<Text> details() {
        List<Text> tip;
        try {
            tip = stack.getTooltip(Item.TooltipContext.create(client.world), client.player, TooltipType.BASIC);
        } catch (RuntimeException e) {
            tip = List.of();
        }
        String ns = Registries.ITEM.getId(stack.getItem()).getNamespace();
        String modName = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(ns)
                .map(m -> m.getMetadata().getName()).orElse("");
        String id = Registries.ITEM.getId(stack.getItem()).toString();
        List<Text> out = new ArrayList<>();
        for (int i = 1; i < tip.size(); i++) {
            String s = tip.get(i).getString().strip();
            if (s.equals(modName) || s.equals(id) || s.equalsIgnoreCase("Minecraft") && ns.equals("minecraft")
                    || s.startsWith("Durabilidad") || s.startsWith("Durability")) {
                continue;
            }
            out.add(tip.get(i));
        }
        // No empty lines at the end.
        while (!out.isEmpty() && out.get(out.size() - 1).getString().isBlank()) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** Fills {@link #inside}: the box's slots in order, or the bundle's stacks. */
    private void readContents() {
        inside.clear();
        var box = stack.get(net.minecraft.component.DataComponentTypes.CONTAINER);
        if (box != null) {
            net.minecraft.util.collection.DefaultedList<ItemStack> slots =
                    net.minecraft.util.collection.DefaultedList.ofSize(27, ItemStack.EMPTY);
            box.copyTo(slots);
            inside.addAll(slots);
            return;
        }
        var bundle = stack.get(net.minecraft.component.DataComponentTypes.BUNDLE_CONTENTS);
        if (bundle != null) {
            bundle.iterate().forEach(inside::add);
        }
    }

    @Override
    protected void init() {
        lines.clear();
        readContents();
        int tw = W - LEFT - 14;
        if (inside.isEmpty()) {
            for (Text t : details()) {
                lines.addAll(textRenderer.wrapLines(t, tw));
            }
        }
        int maxLines = Math.max(3, (height - 80) / 10);
        visible = Math.min(lines.size(), maxLines);
        int right = 28 + visible * 10;
        int left = 10 + 40 + (stack.isDamageable() ? 22 : 0) + (stack.getCount() > 1 ? 10 : 0);
        ph = Math.max(left, right) + 10 + (from.isEmpty() ? 0 : 10);
        if (!inside.isEmpty()) {
            // The contents in rows of nine, under the icon and the name.
            gridY = Math.max(left, right) + 4;
            ph += rows() * 18 + 8;
        }
        px = (width - W) / 2;
        py = Math.max(4, (height - ph) / 2);
    }

    private int rows() {
        return Math.max(1, (inside.size() + 8) / 9);
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        super.renderBackground(c, mouseX, mouseY, delta);
        Theme.box(c, px, py, W, ph, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF0), Theme.BORDER);
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        boolean closeHover = mouseX >= px + W - 18 && mouseX < px + W - 4 && mouseY >= py + 4 && mouseY < py + 18;
        c.drawText(textRenderer, "✕", px + W - 15, py + 7, closeHover ? Theme.BRIGHT : Theme.DIM, false);

        // Left: icon, amount and durability.
        int ix = px + 8;
        Theme.round(c, ix, py + 10, 40, 40, 5, Theme.withAlpha(0x000000, 0x50));
        c.getMatrices().push();
        c.getMatrices().translate(ix + 4, py + 14, 0);
        c.getMatrices().scale(2f, 2f, 1f);
        c.drawItem(stack, 0, 0);
        c.getMatrices().pop();
        int ly = py + 54;
        if (stack.getCount() > 1) {
            String n = "×" + stack.getCount();
            c.drawText(textRenderer, n, ix + (40 - textRenderer.getWidth(n)) / 2, ly, Theme.TEXT, false);
            ly += 10;
        }
        if (stack.isDamageable()) {
            int max = stack.getMaxDamage();
            int left = max - stack.getDamage();
            float f = max == 0 ? 1f : left / (float) max;
            int col = f > 0.5f ? 0xFF4ADE80 : f > 0.2f ? 0xFFFACC15 : 0xFFF87171;
            Theme.round(c, ix, ly, 40, 3, 1, Theme.withAlpha(0, 0x80));
            Theme.round(c, ix, ly, Math.max(1, Math.round(40 * f)), 3, 1, col);
            String d = left + "/" + max;
            c.getMatrices().push();
            c.getMatrices().translate(ix + 20, ly + 6, 0);
            c.getMatrices().scale(0.75f, 0.75f, 1f);
            c.drawText(textRenderer, d, -textRenderer.getWidth(d) / 2, 0, Theme.MUTED, false);
            c.getMatrices().pop();
        }

        // Right: name and details.
        int tx = px + LEFT;
        int nameColor = chatutilities.ui.widget.MessageListView.itemColor(stack);
        c.drawText(textRenderer, textRenderer.trimToWidth(stack.getName().getString(), W - LEFT - 24), tx, py + 10, nameColor, true);
        c.fill(tx, py + 21, px + W - 10, py + 22, Theme.BORDER);
        int y = py + 27;
        if (lines.isEmpty()) {
            long n = inside.stream().filter(st -> !st.isEmpty()).count();
            c.drawText(textRenderer, inside.isEmpty() ? "Sin más detalles." : n == 0 ? "Vacío." : "Contenido:",
                    tx, y, Theme.FAINT, false);
        }
        ItemStack hovered = null;
        if (!inside.isEmpty()) {
            int gx = px + (W - 9 * 18) / 2;
            int gy = py + gridY;
            for (int i = 0; i < inside.size(); i++) {
                int sx = gx + (i % 9) * 18;
                int sy = gy + (i / 9) * 18;
                boolean on = mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
                Theme.round(c, sx + 1, sy + 1, 16, 16, 2, on ? Theme.CARD_HOVER : Theme.withAlpha(0x000000, 0x50));
                ItemStack st = inside.get(i);
                if (!st.isEmpty()) {
                    c.drawItem(st, sx + 1, sy + 1);
                    c.drawItemInSlot(textRenderer, st, sx + 1, sy + 1);
                    if (on) {
                        hovered = st;
                    }
                }
            }
        }
        int max = Math.max(0, lines.size() - visible);
        scroll = Math.max(0, Math.min(scroll, max));
        for (int i = scroll; i < Math.min(lines.size(), scroll + visible); i++) {
            c.drawText(textRenderer, lines.get(i), tx, y, Theme.TEXT, false);
            y += 10;
        }
        if (!from.isEmpty()) {
            String f = "Compartido por " + from;
            c.drawText(textRenderer, f, px + W - 10 - textRenderer.getWidth(f), py + ph - 14, Theme.FAINT, false);
        }
        if (hovered != null) {
            c.drawItemTooltip(textRenderer, hovered, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= (int) Math.signum(v) * 2;
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= px + W - 18 && mx < px + W - 4 && my >= py + 4 && my < py + 18) {
            close();
            return true;
        }
        if (mx < px || mx >= px + W || my < py || my >= py + ph) {
            close();
            return true;
        }
        return super.mouseClicked(mx, my, button);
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
