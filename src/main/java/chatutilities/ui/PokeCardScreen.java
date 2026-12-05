package chatutilities.ui;

import chatutilities.core.pokemon.PokeCard;
import chatutilities.core.pokemon.PokeReader;
import com.cobblemon.mod.common.client.gui.summary.widgets.ModelWidget;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Full card of a shared Pokémon. Left: its 3D model (drawn by this player's own Cobblemon) and
 * ball. Right, in tabs: Resumen (nature, ability, tera, item, trainer, friendship and moves, each
 * with what it does on hover), Stats (base and final stats, nature marked), IVs and EVs (hexagons).
 */
public class PokeCardScreen extends Screen {
    private static final int W = 344;
    private static final int H = 222;
    private static final int GOLD = 0xFFFFD54F;
    private static final int LEGEND = 0xFFC084FC;
    private static final int UP = 0xFF4ADE80;
    private static final int DOWN = 0xFFF87171;
    private static final String[] TABS = {"Resumen", "Stats", "IVs", "EVs"};
    /** Hexagon corners, clockwise from the top: PS, Ataque, Defensa, Velocidad, Def. Esp., At. Esp. */
    private static final int[] HEX = {0, 1, 2, 5, 4, 3};
    private static final String[] SHORT = {"PS", "At.", "Def.", "At. esp.", "Def. esp.", "Vel."};

    private static int tab;
    private static final net.minecraft.util.Identifier TYPES =
            net.minecraft.util.Identifier.of("cobblemon", "textures/gui/types_small.png");
    private static final net.minecraft.util.Identifier CATEGORIES =
            net.minecraft.util.Identifier.of("cobblemon", "textures/gui/categories.png");

    private final Screen parent;
    private final PokeCard card;
    private final String from;
    private ModelWidget model;
    private int px;
    private int py;
    private int rx;
    private int rw;

    public PokeCardScreen(Screen parent, PokeCard card, String from) {
        super(Text.literal(card.shown()));
        this.parent = parent;
        this.card = card;
        this.from = from;
    }

    @Override
    protected void init() {
        px = (width - W) / 2;
        py = (height - H) / 2;
        rx = px + 132;
        rw = W - 140;
        model = null;
        try {
            RenderablePokemon r = PokeReader.renderable(card);
            if (r != null) {
                model = new ModelWidget(px + 8, py + 30, 116, 152, r, 2.0f, 325f, 30.0, false, true);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // the sprite is drawn instead
        }
    }

    private int accent() {
        return card.shiny() ? GOLD : card.legendary() ? LEGEND : Theme.ACCENT;
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        int a = accent();
        Theme.box(c, px, py, W, H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF2), Theme.withAlpha(a, 0xAA));
        header(c, mouseX, mouseY, a);

        // Model and ball on the left.
        Theme.round(c, px + 8, py + 30, 116, 152, 6, Theme.withAlpha(0x000000, 0x40));
        if (model != null) {
            try {
                model.render(c, mouseX, mouseY, delta);
            } catch (RuntimeException | LinkageError e) {
                model = null;
            }
        }
        if (model == null) {
            c.getMatrices().push();
            c.getMatrices().translate(px + 42, py + 80, 0);
            c.getMatrices().scale(3f, 3f, 1f);
            c.drawItem(PokeReader.icon(card), 0, 0);
            c.getMatrices().pop();
        }
        ItemStack ball = PokeReader.item(card.ball());
        if (!ball.isEmpty()) {
            c.drawItem(ball, px + 12, py + 162);
        }
        String iv = card.perfect() + "x31";
        c.drawText(textRenderer, "IVs " + card.ivTotal() + "/186", px + 10, py + 190, Theme.MUTED, false);
        c.drawText(textRenderer, iv, px + 122 - textRenderer.getWidth(iv), py + 190, card.perfect() == 6 ? UP : a, false);
        c.drawText(textRenderer, "EVs " + card.evTotal() + "/510", px + 10, py + 202, Theme.MUTED, false);

        // Tabs on the right.
        int tw = rw / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            int tx = rx + i * tw;
            boolean on = i == tab;
            boolean hover = mouseX >= tx && mouseX < tx + tw - 2 && mouseY >= py + 30 && mouseY < py + 44;
            Theme.box(c, tx, py + 30, tw - 2, 14, 4, on ? Theme.withAlpha(a, 0x40) : hover ? Theme.CARD_HOVER : 0,
                    on ? Theme.withAlpha(a, 0xCC) : Theme.BORDER);
            c.drawText(textRenderer, TABS[i], tx + (tw - 2 - textRenderer.getWidth(TABS[i])) / 2, py + 33,
                    on ? Theme.BRIGHT : Theme.MUTED, false);
        }
        int top = py + 52;
        List<Text> tip = switch (tab) {
            case 1 -> stats(c, top, a);
            case 2 -> {
                hexagon(c, top, card.ivs(), 31, 0xFF9B59D9, "Total " + card.ivTotal() + "/186 · " + card.perfect() + "x31");
                yield null;
            }
            case 3 -> {
                hexagon(c, top, card.evs(), 252, 0xFF3B9BE8, "Total " + card.evTotal() + "/510");
                yield null;
            }
            default -> summary(c, top, mouseX, mouseY, a);
        };
        if (!from.isEmpty()) {
            String f = "Compartido por " + from;
            c.drawText(textRenderer, f, px + W - 8 - textRenderer.getWidth(f), py + H + 4, Theme.FAINT, true);
        }
        if (tip != null && !tip.isEmpty()) {
            List<OrderedText> lines = new ArrayList<>();
            for (Text t : tip) {
                lines.addAll(textRenderer.wrapLines(t, 200));
            }
            c.drawOrderedTooltip(textRenderer, lines, mouseX, mouseY);
        }
    }

    private void header(DrawContext c, int mouseX, int mouseY, int a) {
        String title = card.shown() + (card.shiny() ? " ✦" : "");
        c.drawText(textRenderer, title, px + 10, py + 8, a, true);
        int tx = px + 10 + textRenderer.getWidth(title) + 5;
        if (card.gender().equals("M")) {
            c.drawText(textRenderer, "♂", tx, py + 8, 0xFF60A5FA, false);
        } else if (card.gender().equals("F")) {
            c.drawText(textRenderer, "♀", tx, py + 8, 0xFFF472B6, false);
        }
        if (!card.nick().isEmpty()) {
            c.drawText(textRenderer, card.name(), px + 10, py + 18, Theme.MUTED, false);
        }
        String lv = "Nv. " + card.level();
        c.drawText(textRenderer, lv, px + W - 26 - textRenderer.getWidth(lv), py + 8, Theme.TEXT, false);
        boolean closeHover = mouseX >= px + W - 18 && mouseX < px + W - 6 && mouseY >= py + 5 && mouseY < py + 17;
        c.drawText(textRenderer, "✕", px + W - 15, py + 8, closeHover ? Theme.BRIGHT : Theme.DIM, false);
    }

    // ---- Resumen ----

    private List<Text> summary(DrawContext c, int top, int mx, int my, int a) {
        List<Text> tip = null;
        int y = top;
        // Nature: what it raises and lowers shows on hover, small.
        boolean natHover = mx >= rx && mx < rx + 66 + textRenderer.getWidth(card.nature()) && my >= y - 2 && my < y + 10;
        c.drawText(textRenderer, "Naturaleza", rx, y, Theme.FAINT, false);
        c.drawText(textRenderer, card.nature(), rx + 66, y, natHover ? Theme.BRIGHT : Theme.TEXT, false);
        if (natHover) {
            tip = List.of(card.natPlus() < 0 ? Text.literal("Neutra").withColor(Theme.MUTED)
                    : Text.literal("+" + PokeCard.STATS[card.natPlus()]).withColor(UP)
                            .append(Text.literal("  \u2212" + PokeCard.STATS[card.natMinus()]).withColor(DOWN)));
        }
        y += 12;
        boolean abHover = mx >= rx && mx < rx + 66 + textRenderer.getWidth(card.ability()) && my >= y - 2 && my < y + 10;
        y = fact(c, y, "Habilidad", card.ability());
        if (abHover && !card.abilityId().isEmpty()) {
            String what = PokeReader.abilityText(card.abilityId());
            if (!what.isBlank()) {
                tip = List.of(Text.literal(card.ability()).withColor(a), Text.literal(what).withColor(Theme.MUTED));
            }
        }
        if (!card.tera().isEmpty()) {
            y = fact(c, y, "Teratipo", card.tera());
        }
        ItemStack held = PokeReader.item(card.item());
        if (!held.isEmpty()) {
            String name = textRenderer.trimToWidth(held.getName().getString(), rw - 86);
            boolean itemHover = mx >= rx && mx < rx + 82 + textRenderer.getWidth(name) && my >= y - 3 && my < y + 10;
            c.drawText(textRenderer, "Objeto", rx, y, Theme.FAINT, false);
            c.drawItem(held, rx + 64, y - 4);
            c.drawText(textRenderer, name, rx + 82, y, itemHover ? Theme.BRIGHT : Theme.TEXT, false);
            if (itemHover) {
                // The item's own tooltip: its name and what it does.
                tip = Screen.getTooltipFromItem(client, held);
            }
            y += 12;
        }
        if (!card.ot().isEmpty()) {
            y = fact(c, y, "Entrenador", card.ot());
        }
        fact(c, y, "Amistad", Integer.toString(card.friendship()));

        // Moves: one button per row in the colour of its type, with the type and category icons.
        int my0 = py + 141;
        c.drawText(textRenderer, "Movimientos", rx, my0 - 11, Theme.FAINT, false);
        for (int i = 0; i < card.moves().size(); i++) {
            int by = my0 + i * 17;
            PokeReader.MoveInfo info = i < card.moveIds().size() ? PokeReader.move(card.moveIds().get(i)) : null;
            int col = info != null ? info.typeColor() : a;
            boolean hover = mx >= rx && mx < rx + rw && my >= by && my < by + 15;
            moveButton(c, rx, by, rw, 15, col, hover);
            int tx = rx + 4;
            if (info != null) {
                c.drawTexture(TYPES, rx + 3, by + 2, 11, 11, info.typeIcon() * 18f, 0f, 18, 18, 324, 18);
                tx = rx + 18;
                c.drawTexture(CATEGORIES, rx + rw - 21, by + 2, 17, 11, 0f, info.categoryIcon() * 16f, 24, 16, 24, 48);
            }
            c.drawText(textRenderer, textRenderer.trimToWidth(card.moves().get(i), rw - 44), tx, by + 4, 0xFFFFFFFF, true);
            if (hover && info != null) {
                tip = new ArrayList<>();
                tip.add(Text.literal(card.moves().get(i)).withColor(col));
                tip.add(Text.literal(info.type() + " \u00b7 " + info.category()).withColor(Theme.TEXT));
                tip.add(Text.literal("Poder " + (info.power() > 0 ? info.power() : "\u2014")
                        + " \u00b7 Precisión " + (info.accuracy() > 0 ? info.accuracy() + "%" : "\u2014")
                        + " \u00b7 PP " + info.pp()).withColor(Theme.MUTED));
                if (!info.description().isBlank()) {
                    tip.add(Text.literal(info.description()).withColor(Theme.DIM));
                }
            }
        }
        return tip;
    }

    /** Rounded button like "Enviar": solid colour, a lighter top edge and a darker bottom edge. */
    private static void moveButton(DrawContext c, int x, int y, int w, int h, int col, boolean hover) {
        int base = hover ? shade(col, 1.15f) : col;
        Theme.round(c, x, y + 1, w, h, 4, shade(col, 0.6f));
        Theme.round(c, x, y, w, h - 1, 4, base);
        c.fill(x + 3, y + 1, x + w - 3, y + 2, Theme.withAlpha(0xFFFFFF, 0x40));
    }

    private static int shade(int argb, float f) {
        int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * f));
        int g = Math.min(255, (int) (((argb >> 8) & 0xFF) * f));
        int b = Math.min(255, (int) ((argb & 0xFF) * f));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private int fact(DrawContext c, int y, String label, String value) {
        c.drawText(textRenderer, label, rx, y, Theme.FAINT, false);
        c.drawText(textRenderer, textRenderer.trimToWidth(value, rw - 70), rx + 66, y, Theme.TEXT, false);
        return y + 12;
    }

    // ---- Stats ----

    private static int statColor(int base) {
        return base >= 120 ? UP : base >= 90 ? 0xFF3B82F6 : base >= 60 ? 0xFFFACC15 : DOWN;
    }

    private List<Text> stats(DrawContext c, int top, int a) {
        if (card.baseTotal() == 0) {
            c.drawText(textRenderer, "Esta ficha es de una versión anterior.", rx, top + 4, Theme.MUTED, false);
            return null;
        }
        c.drawText(textRenderer, "Base", rx + 62, top, Theme.FAINT, false);
        c.drawText(textRenderer, "Nv. 50", rx + rw - 34 - textRenderer.getWidth("Nv. 50"), top, Theme.FAINT, false);
        c.drawText(textRenderer, "Nv. 100", rx + rw - textRenderer.getWidth("Nv. 100"), top, Theme.FAINT, false);
        for (int i = 0; i < 6; i++) {
            int y = top + 14 + i * 15;
            boolean plus = i == card.natPlus();
            boolean minus = i == card.natMinus();
            String label = PokeCard.STATS[i] + (plus ? " +" : minus ? " −" : "");
            c.drawText(textRenderer, label, rx, y, plus ? UP : minus ? DOWN : Theme.TEXT, false);
            String b = Integer.toString(card.base()[i]);
            c.drawText(textRenderer, b, rx + 82 - textRenderer.getWidth(b), y, Theme.MUTED, false);
            int bx = rx + 88;
            int bw = rw - 88 - 76;
            Theme.round(c, bx, y + 1, bw, 6, 3, Theme.withAlpha(0x000000, 0x66));
            int fill = Math.max(3, Math.min(bw, bw * card.base()[i] / 180));
            Theme.round(c, bx, y + 1, fill, 6, 3, statColor(card.base()[i]));
            String s50 = Integer.toString(card.statAt(i, 50));
            String s100 = Integer.toString(card.statAt(i, 100));
            c.drawText(textRenderer, s50, rx + rw - 34 - textRenderer.getWidth(s50), y, Theme.TEXT, false);
            c.drawText(textRenderer, s100, rx + rw - textRenderer.getWidth(s100), y, Theme.BRIGHT, false);
        }
        int y = top + 14 + 6 * 15 + 4;
        c.fill(rx, y - 3, rx + rw, y - 2, Theme.BORDER);
        c.drawText(textRenderer, "Total base", rx, y, Theme.MUTED, false);
        String bt = Integer.toString(card.baseTotal());
        c.drawText(textRenderer, bt, rx + 82 - textRenderer.getWidth(bt), y, a, false);
        c.drawText(textRenderer, "Con sus IVs, EVs y naturaleza", rx, y + 14, Theme.FAINT, false);
        return null;
    }

    // ---- IVs / EVs hexagon ----

    private void hexagon(DrawContext c, int top, int[] values, int max, int color, String total) {
        float cx = rx + rw / 2f;
        float cy = top + 70;
        float r = 46;
        Matrix4f m = c.getMatrices().peek().getPositionMatrix();
        // Background rings and spokes.
        for (int ring = 3; ring >= 1; ring--) {
            fan(m, cx, cy, ring * r / 3, null, 0, Theme.withAlpha(0xFFFFFF, ring == 3 ? 0x10 : 0x0A));
        }
        for (int ring = 1; ring <= 3; ring++) {
            outline(m, cx, cy, ring * r / 3, Theme.withAlpha(0xFFFFFF, 0x30));
        }
        // The values.
        fan(m, cx, cy, r, values, max, Theme.withAlpha(color, 0xB0));
        float[][] pts = points(cx, cy, r, values, max);
        for (int i = 0; i < 6; i++) {
            float[] p = pts[i];
            float[] q = pts[(i + 1) % 6];
            line(m, p[0], p[1], q[0], q[1], 1.2f, color);
        }
        // Labels at the corners: name and value.
        for (int k = 0; k < 6; k++) {
            double ang = Math.toRadians(-90 + k * 60);
            float lx = cx + (float) Math.cos(ang) * (r + 14);
            float ly = cy + (float) Math.sin(ang) * (r + 12);
            int stat = HEX[k];
            String name = SHORT[stat];
            String val = Integer.toString(values[stat]);
            int nameColor = stat == card.natPlus() ? UP : stat == card.natMinus() ? DOWN : Theme.TEXT;
            boolean top0 = k == 0;
            boolean bottom = k == 3;
            int ty = (int) ly - (top0 ? 16 : bottom ? -2 : 8);
            boolean left = k == 4 || k == 5;
            boolean right = k == 1 || k == 2;
            int nx = left ? (int) (cx - r - 8) - textRenderer.getWidth(name)
                    : right ? (int) (cx + r + 8) : (int) lx - textRenderer.getWidth(name) / 2;
            int vx = left ? (int) (cx - r - 8) - textRenderer.getWidth(val)
                    : right ? (int) (cx + r + 8) : (int) lx - textRenderer.getWidth(val) / 2;
            c.drawText(textRenderer, name, nx, ty, nameColor, true);
            c.drawText(textRenderer, val, vx, ty + 9,
                    values[stat] >= max ? UP : Theme.MUTED, false);
        }
        c.drawText(textRenderer, total, (int) cx - textRenderer.getWidth(total) / 2, top + 154, Theme.TEXT, false);
    }

    private static float[][] points(float cx, float cy, float r, int[] values, int max) {
        float[][] out = new float[6][2];
        for (int k = 0; k < 6; k++) {
            double ang = Math.toRadians(-90 + k * 60);
            float f = values == null ? 1f : Math.max(0.04f, Math.min(1f, values[HEX[k]] / (float) max));
            out[k][0] = cx + (float) Math.cos(ang) * r * f;
            out[k][1] = cy + (float) Math.sin(ang) * r * f;
        }
        return out;
    }

    /** Filled hexagon (or value polygon when {@code values} is given), as a triangle fan. */
    private static void fan(Matrix4f m, float cx, float cy, float r, int[] values, int max, int argb) {
        float[][] p = points(cx, cy, r, values, max);
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        for (int k = 0; k < 6; k++) {
            float[] q = p[(k + 1) % 6];
            b.vertex(m, cx, cy, 0).color(argb);
            b.vertex(m, q[0], q[1], 0).color(argb);
            b.vertex(m, p[k][0], p[k][1], 0).color(argb);
        }
        draw(b);
    }

    private static void outline(Matrix4f m, float cx, float cy, float r, int argb) {
        float[][] p = points(cx, cy, r, null, 1);
        for (int k = 0; k < 6; k++) {
            float[] q = p[(k + 1) % 6];
            line(m, p[k][0], p[k][1], q[0], q[1], 1f, argb);
        }
        for (int k = 0; k < 6; k++) {
            line(m, cx, cy, p[k][0], p[k][1], 0.6f, argb);
        }
    }

    private static void line(Matrix4f m, float x1, float y1, float x2, float y2, float w, int argb) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01f) {
            return;
        }
        float nx = -dy / len * w / 2;
        float ny = dx / len * w / 2;
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        b.vertex(m, x1 + nx, y1 + ny, 0).color(argb);
        b.vertex(m, x2 + nx, y2 + ny, 0).color(argb);
        b.vertex(m, x2 - nx, y2 - ny, 0).color(argb);
        b.vertex(m, x1 + nx, y1 + ny, 0).color(argb);
        b.vertex(m, x2 - nx, y2 - ny, 0).color(argb);
        b.vertex(m, x1 - nx, y1 - ny, 0).color(argb);
        draw(b);
    }

    private static void draw(BufferBuilder b) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        BufferRenderer.drawWithGlobalProgram(b.end());
        RenderSystem.enableCull();
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) {
            return super.mouseClicked(mx, my, button);
        }
        if (mx < px || mx >= px + W || my < py || my >= py + H || mx >= px + W - 18 && my < py + 18) {
            close();
            return true;
        }
        int tw = rw / TABS.length;
        if (my >= py + 30 && my < py + 44 && mx >= rx && mx < rx + tw * TABS.length) {
            tab = (int) ((mx - rx) / tw);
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
