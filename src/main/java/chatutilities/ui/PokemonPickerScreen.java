package chatutilities.ui;

import chatutilities.core.pokemon.PokeCard;
import chatutilities.core.pokemon.PokeReader;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Choose one of your Pokémon to share: the party on top and the PC boxes below (the PC appears
 * once it has been opened in this session). Clicking one hands its card to {@code onPick}.
 */
public class PokemonPickerScreen extends Screen {
    private static final int CELL = 30;
    private static final int COLS = 6;
    private static final int W = COLS * CELL + 20;
    private static final int GOLD = 0xFFFFD54F;

    private static int lastBox;

    private final Screen parent;
    private final String target;
    private final Consumer<PokeCard> onPick;
    private List<Pokemon> party = new ArrayList<>();
    private List<PokeReader.Box> boxes = new ArrayList<>();
    private int px;
    private int py;
    private int partyY;
    private int boxY;
    private String query = "";
    /** Matches of the search in the party and every box (at most 30). */
    private List<Pokemon> found = new ArrayList<>();
    private int foundTotal;

    public PokemonPickerScreen(Screen parent, String target, Consumer<PokeCard> onPick) {
        super(Text.literal("Compartir Pokémon"));
        this.parent = parent;
        this.target = target;
        this.onPick = onPick;
    }

    @Override
    protected void init() {
        party = PokeReader.party();
        boxes = PokeReader.boxes();
        lastBox = boxes.isEmpty() ? 0 : Math.max(0, Math.min(lastBox, boxes.size() - 1));
        int h = 30 + 20 + CELL + 22 + 5 * CELL + 10;
        px = (width - W) / 2;
        py = Math.max(4, (height - h) / 2);
        partyY = py + 24 + 22;
        boxY = partyY + CELL + 22;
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

    /** The panel goes under the search field, so it is drawn with the background. */
    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        super.renderBackground(c, mouseX, mouseY, delta);
        int h = boxY + 5 * CELL + 8 - py;
        Theme.box(c, px, py, W, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF0), Theme.BORDER);
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        c.drawText(textRenderer, textRenderer.trimToWidth(target.isEmpty() ? "Elige un Pokémon" : "Compartir con " + target, W - 30), px + 10, py + 8,
                Theme.ACCENT, true);
        boolean closeHover = mouseX >= px + W - 18 && mouseX < px + W - 4 && mouseY >= py + 4 && mouseY < py + 18;
        c.drawText(textRenderer, "✕", px + W - 15, py + 8, closeHover ? Theme.BRIGHT : Theme.DIM, false);

        PokeCard hovered = null;
        c.drawText(textRenderer, "Equipo", px + 10, partyY - 10 + 2, Theme.FAINT, false);
        for (int i = 0; i < COLS; i++) {
            Pokemon p = i < party.size() ? party.get(i) : null;
            PokeCard h1 = cell(c, px + 10 + i * CELL, partyY, p, mouseX, mouseY);
            hovered = h1 != null ? h1 : hovered;
        }

        if (!query.isBlank()) {
            String head = foundTotal == 0 ? "Ninguno coincide" : foundTotal + (foundTotal == 1 ? " coincide" : " coinciden");
            c.drawText(textRenderer, head, px + (W - textRenderer.getWidth(head)) / 2, boxY - 12, Theme.TEXT, false);
            for (int i = 0; i < 30; i++) {
                Pokemon p = i < found.size() ? found.get(i) : null;
                PokeCard h1 = cell(c, px + 10 + (i % COLS) * CELL, boxY + (i / COLS) * CELL, p, mouseX, mouseY);
                hovered = h1 != null ? h1 : hovered;
            }
        } else if (boxes.isEmpty()) {
            for (var line : textRenderer.wrapLines(Text.literal("Abre tu PC una vez y tus cajas saldrán aquí."), W - 20)) {
                c.drawText(textRenderer, line, px + 10, boxY + 10, Theme.MUTED, false);
                break;
            }
        } else {
            PokeReader.Box box = boxes.get(lastBox);
            String name = box.name();
            int nw = textRenderer.getWidth(name);
            c.drawText(textRenderer, name, px + (W - nw) / 2, boxY - 12, Theme.TEXT, false);
            boolean lh = arrow(mouseX, mouseY, true);
            boolean rh = arrow(mouseX, mouseY, false);
            c.drawText(textRenderer, "◀", px + 12, boxY - 12, lh ? Theme.ACCENT : Theme.DIM, false);
            c.drawText(textRenderer, "▶", px + W - 18, boxY - 12, rh ? Theme.ACCENT : Theme.DIM, false);
            for (int i = 0; i < 30; i++) {
                Pokemon p = i < box.slots().size() ? box.slots().get(i) : null;
                PokeCard h1 = cell(c, px + 10 + (i % COLS) * CELL, boxY + (i / COLS) * CELL, p, mouseX, mouseY);
                hovered = h1 != null ? h1 : hovered;
            }
        }
        if (hovered != null) {
            List<Text> tip = new ArrayList<>();
            tip.add(Text.literal(hovered.shown() + (hovered.shiny() ? " ✦" : ""))
                    .withColor(hovered.shiny() ? GOLD : Theme.TEXT));
            tip.add(Text.literal("Nv. " + hovered.level() + " · " + hovered.nature()).withColor(Theme.MUTED));
            tip.add(Text.literal("IVs " + hovered.ivTotal() + "/186").withColor(Theme.MUTED));
            c.drawTooltip(textRenderer, tip, mouseX, mouseY);
        }
    }

    private boolean arrow(double mx, double my, boolean left) {
        int ax = left ? px + 8 : px + W - 22;
        return mx >= ax && mx < ax + 14 && my >= boxY - 15 && my < boxY - 2;
    }

    /** One slot; returns its card when the mouse is over it. */
    private PokeCard cell(DrawContext c, int x, int y, Pokemon p, int mx, int my) {
        boolean hover = mx >= x && mx < x + CELL && my >= y && my < y + CELL;
        Theme.round(c, x + 1, y + 1, CELL - 2, CELL - 2, 4,
                p != null && hover ? Theme.SELECT : Theme.withAlpha(0x000000, 0x40));
        if (p == null) {
            return null;
        }
        PokeCard card = cached(p);
        if (card == null) {
            return null;
        }
        if (card.shiny()) {
            Theme.round(c, x + 1, y + 1, CELL - 2, CELL - 2, 4, Theme.withAlpha(GOLD, 0x30));
        }
        c.getMatrices().push();
        c.getMatrices().translate(x + 3, y + 2, 0);
        c.getMatrices().scale(1.5f, 1.5f, 1f);
        c.drawItem(PokeReader.icon(card), 0, 0);
        c.getMatrices().pop();
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 200);
        String lv = Integer.toString(card.level());
        c.drawText(textRenderer, lv, x + CELL - 2 - textRenderer.getWidth(lv), y + CELL - 9, Theme.BRIGHT, true);
        c.getMatrices().pop();
        return hover ? card : null;
    }

    private final java.util.Map<Pokemon, PokeCard> cards = new java.util.IdentityHashMap<>();

    private PokeCard cached(Pokemon p) {
        return cards.computeIfAbsent(p, k -> {
            try {
                return PokeReader.card(k);
            } catch (RuntimeException | LinkageError e) {
                return null;
            }
        });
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
        boolean searching = !query.isBlank();
        if (!searching && !boxes.isEmpty() && arrow(mx, my, true)) {
            lastBox = (lastBox - 1 + boxes.size()) % boxes.size();
            return true;
        }
        if (!searching && !boxes.isEmpty() && arrow(mx, my, false)) {
            lastBox = (lastBox + 1) % boxes.size();
            return true;
        }
        Pokemon p = null;
        if (my >= partyY && my < partyY + CELL && mx >= px + 10 && mx < px + 10 + COLS * CELL) {
            int i = (int) ((mx - px - 10) / CELL);
            p = i < party.size() ? party.get(i) : null;
        } else if (searching && my >= boxY && my < boxY + 5 * CELL && mx >= px + 10 && mx < px + 10 + COLS * CELL) {
            int i = (int) ((my - boxY) / CELL) * COLS + (int) ((mx - px - 10) / CELL);
            p = i < found.size() ? found.get(i) : null;
        } else if (!searching && !boxes.isEmpty() && my >= boxY && my < boxY + 5 * CELL && mx >= px + 10 && mx < px + 10 + COLS * CELL) {
            int i = (int) ((my - boxY) / CELL) * COLS + (int) ((mx - px - 10) / CELL);
            List<Pokemon> slots = boxes.get(lastBox).slots();
            p = i < slots.size() ? slots.get(i) : null;
        }
        if (p != null) {
            PokeCard card;
            try {
                card = PokeReader.card(p);
            } catch (RuntimeException | LinkageError e) {
                return true;
            }
            client.setScreen(parent);
            onPick.accept(card);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /** Fills {@link #found} with the Pokémon whose name or nickname contains the search. */
    private void search() {
        found = new ArrayList<>();
        foundTotal = 0;
        String q = fold(query);
        if (q.isEmpty()) {
            return;
        }
        List<Pokemon> all = new ArrayList<>(party);
        for (PokeReader.Box b : boxes) {
            all.addAll(b.slots());
        }
        for (Pokemon p : all) {
            PokeCard card = p == null ? null : cached(p);
            if (card != null && (fold(card.name()).contains(q) || fold(card.nick()).contains(q))) {
                foundTotal++;
                if (found.size() < 30) {
                    found.add(p);
                }
            }
        }
    }

    private static String fold(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(java.util.Locale.ROOT).strip();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (!boxes.isEmpty() && v != 0) {
            lastBox = (lastBox + (v < 0 ? 1 : -1) + boxes.size()) % boxes.size();
        }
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
