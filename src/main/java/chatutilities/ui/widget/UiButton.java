package chatutilities.ui.widget;

import chatutilities.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/** Flat dark button with styles, optional item icon and selected state. */
public class UiButton extends ClickableWidget {
    public enum Style { NORMAL, ACCENT, SUCCESS, DANGER, TAB, NAV, QUICK }

    private final Runnable action;
    private Style style;
    private boolean selected;
    private ItemStack icon = ItemStack.EMPTY;
    /** Optional live colour (ARGB) that tints the fill and border, e.g. the AFK state. */
    private java.util.function.IntSupplier tint;
    /** When set, drawn as an action button with relief in this colour (see Theme.relief). */
    private java.util.function.IntSupplier relief;

    /** Drawn with relief in the style's colour (Tema > Botones): only where it was asked for. */
    private boolean solid;

    public UiButton solid() {
        this.solid = true;
        return this;
    }

    public UiButton relief(java.util.function.IntSupplier color) {
        this.relief = color;
        return this;
    }

    public UiButton(int x, int y, int w, int h, String label, Style style, Runnable action) {
        super(x, y, w, h, Text.literal(label));
        this.style = style;
        this.action = action;
    }

    public UiButton icon(ItemStack stack) {
        this.icon = stack == null ? ItemStack.EMPTY : stack;
        return this;
    }

    public UiButton tooltip(String text) {
        setTooltip(text == null || text.isEmpty() ? null : Tooltip.of(Text.literal(text)));
        return this;
    }

    /** 16x16 texture drawn centred instead of a label or item. */
    private net.minecraft.util.Identifier texture;

    public UiButton texture(net.minecraft.util.Identifier id) {
        this.texture = id;
        return this;
    }

    /** Draws the icon greyed while this is true (a switch that is off). */
    private java.util.function.BooleanSupplier dim;

    public UiButton dim(java.util.function.BooleanSupplier off) {
        this.dim = off;
        return this;
    }

    /** Player whose head is drawn as the icon (read every frame), or null. */
    private java.util.function.Supplier<String> head;

    public UiButton head(java.util.function.Supplier<String> name) {
        this.head = name;
        return this;
    }

    /** The mod's pictures go a little smaller on the smallest buttons, to stay inside the frame. */
    private void drawIcon(DrawContext c, int x, int y) {
        chatutilities.ui.Art.draw(c, icon, x, y,
                Math.min(width, height) < 18 ? chatutilities.ui.Art.SMALL : chatutilities.ui.Art.SIZE);
    }

    private boolean drawHead(DrawContext c, int x, int y) {
        String n = head == null ? null : head.get();
        if (n == null || n.isEmpty()) {
            return false;
        }
        net.minecraft.client.gui.PlayerSkinDrawer.draw(c, chatutilities.core.players.PlayerHeads.get(n), x + 2, y + 2, 12);
        return true;
    }

    public UiButton tint(java.util.function.IntSupplier color) {
        this.tint = color;
        return this;
    }

    public UiButton selected(boolean value) {
        this.selected = value;
        return this;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setStyle(Style style) {
        this.style = style;
    }

    public void setLabel(String label) {
        setMessage(Text.literal(label));
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (action != null) {
            action.run();
        }
    }

    @Override
    protected void renderWidget(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBody(c, mouseX, mouseY, delta);
        // Christmas: a little snow on top of the buttons (not on tabs and section icons).
        if (style != Style.TAB && style != Style.NAV && width >= 20 && height >= 12 && visible
                && chatutilities.ui.Xmas.on()) {
            chatutilities.ui.Xmas.batch(c, () -> chatutilities.ui.Xmas.cap(c, getX(), getY(), width, active ? 235 : 120));
        }
    }

    private void renderBody(DrawContext c, int mouseX, int mouseY, float delta) {
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        boolean hover = isHovered() && active;
        if (relief != null) {
            int col = relief.getAsInt();
            Theme.relief(c, tr, getX(), getY(), width, height, getMessage().getString(),
                    active ? col : Theme.shade(col, 0.45f), hover);
            return;
        }
        if (solid && texture == null && (style == Style.NORMAL || style == Style.ACCENT || style == Style.SUCCESS
                || style == Style.DANGER)) {
            // Solid colour with relief, like the move buttons (colours in Tema > Botones).
            int col = tint != null ? tint.getAsInt() : switch (style) {
                case ACCENT -> Theme.btn("main");
                case SUCCESS -> 0xFF16A34A;
                case DANGER -> 0xFFDC2626;
                default -> selected ? Theme.btn("main") : Theme.btn("neutral");
            };
            if (!active) {
                col = Theme.shade(col, 0.45f);
            }
            String text = getMessage().getString();
            if (icon.isEmpty()) {
                Theme.relief(c, tr, getX(), getY(), width, height, text, col, hover);
                return;
            }
            Theme.relief(c, tr, getX(), getY(), width, height, "", col, hover);
            if (!active) {
                c.setShaderColor(0.55f, 0.55f, 0.55f, 1f);
            }
            if (text.isEmpty()) {
                drawIcon(c, getX() + (width - 16) / 2, getY() + (height - 16) / 2);
            } else {
                drawIcon(c, getX() + 4, getY() + (height - 16) / 2);
            }
            c.setShaderColor(1f, 1f, 1f, 1f);
            if (!text.isEmpty()) {
                String label = tr.trimToWidth(text, Math.max(0, width - 27));
                c.drawText(tr, label, getX() + 23, getY() + (height - 9) / 2 + 1, 0xFFFFFFFF, true);
            }
            return;
        }
        int fill;
        int border;
        int color;
        switch (style) {
            case ACCENT -> {
                fill = !active ? Theme.withAlpha(Theme.ACCENT, 0x33) : hover || selected ? Theme.ACCENT_HOVER : Theme.ACCENT;
                border = 0;
                color = active ? Theme.ON_ACCENT : Theme.FAINT;
            }
            case TAB, NAV -> {
                fill = selected ? Theme.SELECT : hover ? Theme.CARD_HOVER : 0;
                border = 0;
                color = selected ? Theme.TEXT : hover ? Theme.TEXT : Theme.DIM;
            }
            case SUCCESS, DANGER, QUICK -> {
                int accent = style == Style.SUCCESS ? Theme.SUCCESS : style == Style.DANGER ? Theme.DANGER : Theme.GOLD;
                fill = !active ? 0x40000000 : Theme.withAlpha(accent, hover ? 0x55 : selected ? 0x48 : 0x26);
                border = !active ? Theme.BORDER : Theme.withAlpha(accent, hover ? 0xCC : 0x80);
                color = active ? Theme.TEXT : Theme.FAINT;
            }
            default -> {
                fill = !active ? 0x40000000 : selected ? Theme.SELECT : hover ? Theme.withAlpha(Theme.ACCENT_HOVER, 0x33) : Theme.withAlpha(Theme.BASE, 0x99);
                border = selected ? Theme.BORDER_STRONG : hover ? Theme.BORDER_STRONG : Theme.BORDER;
                color = active ? Theme.TEXT : Theme.FAINT;
            }
        }
        if (tint != null && active) {
            int t = tint.getAsInt();
            fill = Theme.withAlpha(t, hover ? 0x70 : 0x45);
            border = Theme.withAlpha(t, hover ? 0xFF : 0xCC);
        }
        boolean dimmed = dim != null && dim.getAsBoolean();
        int x = getX();
        int y = getY();
        Theme.box(c, x, y, width, height, Math.min(Theme.R_CARD, height / 3), fill, border);
        if (style == Style.TAB && selected) {
            Theme.round(c, x + 2, y + 4, 2, height - 8, 1, Theme.ACCENT);
        }
        if (style == Style.NAV) {
            String text = getMessage().getString();
            int contentW = (icon.isEmpty() ? 0 : text.isEmpty() ? 16 : 20) + tr.getWidth(text);
            int cx = x + (width - contentW) / 2;
            if (head != null && text.isEmpty() && drawHead(c, x + (width - 16) / 2, y + (height - 16) / 2)) {
                return;
            }
            if (!icon.isEmpty()) {
                if (!active || dimmed) {
                    c.setShaderColor(0.45f, 0.45f, 0.45f, 1f);
                }
                drawIcon(c, cx, y + (height - 16) / 2);
                c.setShaderColor(1f, 1f, 1f, 1f);
                cx += 20;
            }
            if (text.isEmpty()) {
                return;
            }
            c.drawText(tr, text, cx, y + (height - 8) / 2, color, false);
            if (selected) {
                Theme.round(c, x + width / 2 - 8, y + height - 3, 16, 2, 1, Theme.ACCENT);
            }
            return;
        }
        int textX = x + 4;
        int available = width - 8;
        boolean hasIcon = !icon.isEmpty();
        if (texture != null) {
            if (!active) {
                c.setShaderColor(0.45f, 0.45f, 0.45f, 1f);
            }
            c.drawTexture(texture, x + (width - 16) / 2, y + (height - 16) / 2, 0, 0, 16, 16, 16, 16);
            c.setShaderColor(1f, 1f, 1f, 1f);
            return;
        }
        if (hasIcon && getMessage().getString().isEmpty()) {
            if (!active) {
                c.setShaderColor(0.45f, 0.45f, 0.45f, 1f);
            }
            drawIcon(c, x + (width - 16) / 2, y + (height - 16) / 2);
            c.setShaderColor(1f, 1f, 1f, 1f);
            return;
        }
        if (hasIcon) {
            if (style == Style.QUICK) {
                drawIcon(c, x + (width - 16) / 2, y + 5);
            } else {
                drawIcon(c, x + (style == Style.TAB ? 8 : 4), y + (height - 16) / 2);
                textX = x + (style == Style.TAB ? 28 : 23);
                available = width - (textX - x) - 4;
            }
        }
        String whole = getMessage().getString();
        if (whole.equals("↻")) {
            chatutilities.ui.Icons.refresh(c, x + (width - chatutilities.ui.Icons.REFRESH_SIZE) / 2,
                    y + (height - chatutilities.ui.Icons.REFRESH_SIZE) / 2, color);
            return;
        }
        // Short words on small buttons ("GIF") may use the padding too.
        String label = !hasIcon && tr.getWidth(whole) <= width - 3 ? whole : tr.trimToWidth(whole, Math.max(0, available));
        int ty = style == Style.QUICK && hasIcon ? y + height - 13 : y + (height - 8) / 2;
        if (style == Style.TAB || hasIcon && style != Style.QUICK) {
            c.drawText(tr, label, textX, ty, color, false);
        } else {
            c.drawText(tr, label, x + (width - tr.getWidth(label)) / 2, ty, color, false);
        }
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
