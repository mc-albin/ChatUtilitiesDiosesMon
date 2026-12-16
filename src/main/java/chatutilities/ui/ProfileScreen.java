package chatutilities.ui;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.friends.ModPresence;
import chatutilities.core.players.PlayerHeads;
import chatutilities.core.pokemon.PokeCard;
import chatutilities.core.pokemon.PokeReader;
import chatutilities.core.profile.Profiles;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import com.cobblemon.mod.common.client.gui.summary.widgets.ModelWidget;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.stat.Stats;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * A player's profile book. Left page: head, name, clan, play time, phrase and the favourite
 * Pokémon in 3D. Right page: the six best Pokémon; each opens its card. Your own book is edited
 * right here: write in the fields, click a place to choose a Pokémon (right click empties it)
 * and press Guardar.
 */
public class ProfileScreen extends Screen {
    private static final int W = 380;
    private static final int H = 272;
    private static final int PAGE = W / 2;
    private static final int SLOT_W = 84;
    private static final int SLOT_H = 48;
    /** Height of the favourite's box; the scan numbers go under it. */
    private static final int FAV_H = 82;
    private static final int GOLD = 0xFFFFD54F;
    private static final int PAPER = 0xFF1B1712;

    private final Screen parent;
    private final String name;
    private final boolean mine;
    /** Your book while it is being edited. */
    private String phrase;
    private String clan;
    private PokeCard fav;
    private final List<PokeCard> top = new ArrayList<>();
    private final List<String> tags = new ArrayList<>();
    private boolean dirty;
    private int px;
    private int py;
    private ModelWidget model;
    private PokeCard modelOf;
    /** 3D models of the six best (null where the species is unknown here). */
    private final ModelWidget[] slotModels = new ModelWidget[Profiles.TOP];
    private final PokeCard[] slotOf = new PokeCard[Profiles.TOP];
    private UiButton saveBtn;
    /** Drawing scale of the whole screen: below 1 when the book does not fit. */
    private float k = 1f;

    public ProfileScreen(Screen parent, String name) {
        super(Text.literal("Perfil"));
        this.parent = parent;
        this.name = name;
        this.mine = name.equalsIgnoreCase(ChatUtilitiesCore.self());
        if (mine) {
            Profiles.Profile p = Profiles.own();
            phrase = p.phrase();
            clan = p.clan();
            fav = p.fav();
            top.addAll(p.top());
            tags.addAll(p.tags());
            // The clan comes from the server's scoreboard, not typed: kept up to date on its own.
            String live = chatutilities.core.info.ClanReader.current();
            if (!live.isEmpty() && !live.equals(clan)) {
                clan = live;
                Profiles.save(new Profiles.Profile(phrase, clan, fav, new ArrayList<>(top), p.playMinutes(), 0,
                        new ArrayList<>(tags)));
            }
            // Fresh play time from the server's statistics.
            var mc = net.minecraft.client.MinecraftClient.getInstance();
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.REQUEST_STATS));
            }
        }
    }

    /** What is shown: your draft, or the other player's book (null while loading or when none). */
    private Profiles.Profile shown() {
        if (mine) {
            return new Profiles.Profile(phrase, clan, fav, top, playMinutes(), 0, tags);
        }
        return Profiles.of(name).profile();
    }

    private long playMinutes() {
        if (!mine) {
            Profiles.Profile p = shown();
            return p == null ? 0 : p.playMinutes();
        }
        var player = net.minecraft.client.MinecraftClient.getInstance().player;
        long ticks = player == null ? 0 : player.getStatHandler().getStat(Stats.CUSTOM.getOrCreateStat(Stats.PLAY_TIME));
        return ticks > 0 ? ticks / 1200 : Profiles.own().playMinutes();
    }

    @Override
    protected void init() {
        // Big GUI scales (x4 on 1080p): the whole book is drawn smaller so it fits on screen.
        k = Math.min(1f, Math.min((width - 8f) / W, (height - 8f) / H));
        if (k < 1f) {
            width = (int) Math.floor(width / k);
            height = (int) Math.floor(height / k);
        }
        px = (width - W) / 2;
        py = (height - H) / 2;
        model = null;
        modelOf = null;
        java.util.Arrays.fill(slotModels, null);
        java.util.Arrays.fill(slotOf, null);
        if (mine) {
            UiField ph = addDrawableChild(new UiField(textRenderer, px + 12, py + 66, PAGE - 24, 16, "Tu frase…"));
            ph.setMaxLength(90);
            ph.setText(phrase);
            ph.setChangedListener(s -> {
                phrase = s;
                dirty = true;
            });
            saveBtn = addDrawableChild(new UiButton(px + PAGE - 74, py + H - 22, 62, 16, "Guardar", UiButton.Style.ACCENT,
                    this::save).solid());
        }
    }

    private void save() {
        Profiles.Profile p = new Profiles.Profile(phrase.strip(), clan.strip(), fav, new ArrayList<>(top), playMinutes(), 0,
                new ArrayList<>(tags));
        if (Profiles.save(p)) {
            dirty = false;
        } else {
            // Kept on disk; sent on the next save with a connection.
            dirty = false;
            failed = System.currentTimeMillis();
        }
    }

    private long failed;

    private void ensureModel(PokeCard card) {
        if (card == modelOf) {
            return;
        }
        modelOf = card;
        model = null;
        if (card == null) {
            return;
        }
        try {
            RenderablePokemon r = PokeReader.renderable(card);
            if (r != null) {
                model = new ModelWidget(px + 12, py + 108, PAGE - 24, FAV_H, r, 1.5f, 325f, 15.0, false, true);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // the sprite is drawn instead
        }
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        super.renderBackground(c, mouseX, mouseY, delta);
        // An open book: two pages and a spine.
        Theme.round(c, px + 2, py + 3, W, H, Theme.R_PANEL, Theme.withAlpha(0, 0x60));
        Theme.box(c, px, py, W, H, Theme.R_PANEL, Theme.withAlpha(PAPER, 0xF6), Theme.withAlpha(Theme.ACCENT, 0xAA));
        c.fill(px + PAGE - 1, py + 6, px + PAGE + 1, py + H - 6, Theme.withAlpha(Theme.ACCENT, 0x55));
        c.fill(px + PAGE - 6, py + 4, px + PAGE - 1, py + H - 4, Theme.withAlpha(0, 0x28));
        c.fill(px + PAGE + 1, py + 4, px + PAGE + 6, py + H - 4, Theme.withAlpha(0, 0x28));
        if (Xmas.on()) {
            // Christmas: snow on the book, a garland over the spine edge, holly in the corners.
            long now = System.currentTimeMillis();
            Xmas.batch(c, () -> {
                Xmas.snow(c, px, py, W);
                Xmas.garland(c, px + 14, px + W - 14, py + H, true, now);
                Xmas.holly(c, px + PAGE - 7, py - 3);
                Xmas.flake(c, px - 3, py + H - 4);
                Xmas.flake(c, px + W - 4, py + H - 4);
            });
        }
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        if (k >= 1f) {
            renderBook(c, mouseX, mouseY, delta);
            return;
        }
        c.getMatrices().push();
        c.getMatrices().scale(k, k, 1f);
        renderBook(c, (int) (mouseX / k), (int) (mouseY / k), delta);
        c.getMatrices().pop();
    }

    private void renderBook(DrawContext c, int mouseX, int mouseY, float delta) {
        super.render(c, mouseX, mouseY, delta);
        boolean closeHover = mouseX >= px + W - 18 && mouseX < px + W - 4 && mouseY >= py + 4 && mouseY < py + 18;
        c.drawText(textRenderer, "✕", px + W - 15, py + 7, closeHover ? Theme.BRIGHT : Theme.DIM, false);

        Profiles.Profile p = shown();
        // Left page: who.
        PlayerSkinDrawer.draw(c, PlayerHeads.get(name), px + 12, py + 12, 32);
        if (Xmas.on()) {
            Xmas.batch(c, () -> Xmas.hat(c, px + 12, py + 12, 32));
        }
        // Long names are cut so the name and its icon stay inside the page.
        String shownName = textRenderer.trimToWidth(name, PAGE - 52 - 22);
        c.drawText(textRenderer, shownName, px + 52, py + 14, Theme.BRIGHT, true);
        if (ModPresence.has(name) || mine) {
            chatutilities.ui.section.ChatSection.drawModMark(c, px + 54 + textRenderer.getWidth(shownName), py + 13, Boolean.TRUE);
        }
        if (!mine && p == null) {
            Profiles.State s = Profiles.of(name);
            String msg = s.loading() ? "Abriendo el perfil…" : name + " todavía no tiene perfil.";
            int my0 = py + 60;
            for (OrderedText line : textRenderer.wrapLines(Text.literal(msg), PAGE - 24)) {
                c.drawText(textRenderer, line, px + 12, my0, Theme.MUTED, false);
                my0 += 10;
            }
            // The server's numbers are shown even without a mod profile.
            List<Text> st = drawScan(c, px + 12, py + 206, PAGE - 24, mouseX, mouseY);
            if (st != null) {
                c.drawTooltip(textRenderer, st, mouseX, mouseY);
            }
            return;
        }
        c.drawText(textRenderer, textRenderer.trimToWidth(p.clan().isEmpty() ? "Sin clan" : "Clan " + p.clan(), PAGE - 64), px + 52, py + 28,
                p.clan().isEmpty() ? Theme.FAINT : Theme.ACCENT, false);
        long min = p.playMinutes();
        String pt = min <= 0 ? "" : "Tiempo de juego: " + (min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min");
        c.drawText(textRenderer, textRenderer.trimToWidth(pt, PAGE - 64), px + 52, py + 40, Theme.MUTED, false);
        if (!mine) {
            int y = py + 58;
            if (p.phrase().isEmpty()) {
                c.drawText(textRenderer, "Sin frase.", px + 12, y, Theme.FAINT, false);
            } else {
                int n = 0;
                for (OrderedText line : textRenderer.wrapLines(Text.literal("“" + p.phrase() + "”").styled(st -> st.withItalic(true)), PAGE - 24)) {
                    if (n++ == 3) {
                        break;
                    }
                    c.drawText(textRenderer, line, px + 12, y, Theme.TEXT, false);
                    y += 10;
                }
            }
        }

        // Favourite in 3D.
        int fy = py + 96;
        c.drawText(textRenderer, "Favorito", px + 12, fy, Theme.FAINT, false);
        int ax = px + 12;
        int ay = py + 108;
        int aw = PAGE - 24;
        int ah = FAV_H;
        boolean favHover = mouseX >= ax && mouseX < ax + aw && mouseY >= ay && mouseY < ay + ah;
        Theme.round(c, ax, ay, aw, ah, 6, Theme.withAlpha(0, mine && favHover ? 0x60 : 0x40));
        ensureModel(p.fav());
        if (p.fav() != null) {
            if (model != null) {
                try {
                    model.render(c, mouseX, mouseY, delta);
                } catch (RuntimeException | LinkageError e) {
                    model = null;
                }
            }
            if (model == null) {
                c.getMatrices().push();
                c.getMatrices().translate(ax + aw / 2f - 24, ay + ah / 2f - 24, 0);
                c.getMatrices().scale(3f, 3f, 1f);
                c.drawItem(PokeReader.icon(p.fav()), 0, 0);
                c.getMatrices().pop();
            }
            String fn = textRenderer.trimToWidth(p.fav().shown() + (p.fav().shiny() ? " ✦" : ""), aw - 4);
            c.drawText(textRenderer, fn, ax + (aw - textRenderer.getWidth(fn)) / 2, ay + ah + 4,
                    p.fav().shiny() ? GOLD : Theme.TEXT, false);
            if (!p.fav().sizeName().isEmpty()) {
                drawSize(c, p.fav(), ax + 4, ay + 4);
            }
            if (mine && favHover) {
                drawX(c, ax + aw - 14, ay + 4, onX(ax + aw - 14, ay + 4, mouseX, mouseY));
            }
        } else if (mine) {
            String t = "Clic para elegir";
            c.drawText(textRenderer, t, ax + (aw - textRenderer.getWidth(t)) / 2, ay + ah / 2 - 4, Theme.DIM, false);
        }

        List<Text> statTip = drawScan(c, ax, py + 206, aw, mouseX, mouseY);

        // Right page: the six best.
        int rx = px + PAGE + 12;
        c.drawText(textRenderer, "Mejores Pokémon", rx, py + 10, Theme.ACCENT, true);
        List<Text> tip = statTip;
        for (int i = 0; i < Profiles.TOP; i++) {
            int[] r = slot(i);
            PokeCard card = i < p.top().size() ? p.top().get(i) : null;
            boolean hover = mouseX >= r[0] && mouseX < r[0] + SLOT_W && mouseY >= r[1] && mouseY < r[1] + SLOT_H;
            int accent = card == null ? Theme.BORDER : card.shiny() ? GOLD : card.legendary() ? 0xFFC084FC : Theme.ACCENT;
            Theme.box(c, r[0], r[1], SLOT_W, SLOT_H, 4, Theme.withAlpha(card == null ? 0 : accent, hover ? 0x38 : 0x1C),
                    Theme.withAlpha(accent, hover ? 0xDD : 0x66));
            if (card == null) {
                if (mine) {
                    c.drawText(textRenderer, "+", r[0] + SLOT_W / 2 - 2, r[1] + SLOT_H / 2 - 4, hover ? Theme.ACCENT : Theme.DIM, false);
                }
                continue;
            }
            ModelWidget sm = slotModel(i, card, r);
            boolean drawn = false;
            if (sm != null) {
                try {
                    sm.render(c, mouseX, mouseY, delta);
                    drawn = true;
                } catch (RuntimeException | LinkageError e) {
                    slotModels[i] = null;
                }
            }
            if (!drawn) {
                c.getMatrices().push();
                c.getMatrices().translate(r[0] + SLOT_W / 2f - 12, r[1] + 3, 0);
                c.getMatrices().scale(1.5f, 1.5f, 1f);
                c.drawItem(PokeReader.icon(card), 0, 0);
                c.getMatrices().pop();
            }
            if (!card.sizeName().isEmpty()) {
                drawSize(c, card, r[0] + 3, r[1] + 3);
            }
            if (mine && hover) {
                boolean xh = onX(r[0] + SLOT_W - 12, r[1] + 2, mouseX, mouseY);
                drawX(c, r[0] + SLOT_W - 12, r[1] + 2, xh);
            }
            String n = textRenderer.trimToWidth(card.shown(), SLOT_W - 6);
            c.drawText(textRenderer, n, r[0] + (SLOT_W - textRenderer.getWidth(n)) / 2, r[1] + 28, accent, false);
            String sub = "Nv. " + card.level() + (card.perfect() > 0 ? " · " + card.perfect() + "x31" : "");
            sub = textRenderer.trimToWidth(sub, SLOT_W - 6);
            c.drawText(textRenderer, sub, r[0] + (SLOT_W - textRenderer.getWidth(sub)) / 2, r[1] + 38, Theme.MUTED, false);
            if (hover) {
                tip = new ArrayList<>();
                tip.add(Text.literal(card.shown()).withColor(accent));
                tip.add(Text.literal(card.nature() + " · IVs " + card.ivTotal() + "/186").withColor(Theme.MUTED));
                if (!card.sizeName().isEmpty()) {
                    tip.add(Text.literal("Tamaño: " + card.sizeName()).withColor(card.sizeColor()));
                }
                tip.add(Text.literal(mine ? "Clic: ver ficha · Clic derecho: cambiar · ✕: quitar" : "Clic: ver ficha").withColor(Theme.DIM));
            }
        }
        // Specialties: up to three (yours are chosen here; they also show on your trade ads).
        c.drawText(textRenderer, "Especialidades", rx, py + 194, Theme.ACCENT, true);
        if (mine) {
            String n = p.tags().size() + "/3";
            c.drawText(textRenderer, n, px + W - 12 - textRenderer.getWidth(n), py + 194, Theme.FAINT, false);
        }
        for (int i = 0; i < chatutilities.core.trade.Trade.TAGS.length; i++) {
            int[] r = tagChip(i);
            String tag = chatutilities.core.trade.Trade.TAGS[i];
            boolean on = p.tags().contains(tag);
            if (!mine && !on) {
                continue;
            }
            boolean hover = mine && mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3];
            int col = Theme.btn("profile");
            // Chosen: filled with the profile colour and a tick; not chosen: just a thin outline.
            Theme.box(c, r[0], r[1], r[2], r[3], Theme.R_SMALL,
                    on ? Theme.withAlpha(col, hover ? 0xCC : 0xAA) : Theme.withAlpha(0, hover ? 0x60 : 0x30),
                    on ? Theme.shade(col, 1.25f) : hover ? Theme.BORDER_STRONG : Theme.BORDER);
            String label = (on ? "✔ " : "") + tag;
            c.drawText(textRenderer, label, r[0] + (r[2] - textRenderer.getWidth(label)) / 2, r[1] + 3,
                    on ? 0xFFFFFFFF : hover ? Theme.TEXT : Theme.MUTED, on);
        }
        if (!mine && p.tags().isEmpty()) {
            c.drawText(textRenderer, "Ninguna.", rx, py + 208, Theme.FAINT, false);
        }
        if (mine) {
            String hint = failed > 0 && System.currentTimeMillis() - failed < 4000 ? "Sin conexión con Amigos: guardado solo aquí."
                    : dirty ? "Cambios sin guardar" : "";
            c.drawText(textRenderer, textRenderer.trimToWidth(hint, PAGE - 96), px + 12, py + H - 18,
                    failed > 0 && System.currentTimeMillis() - failed < 4000 ? Theme.DANGER : Theme.FAINT, false);
        }
        if (tip != null) {
            c.drawTooltip(textRenderer, tip, mouseX, mouseY);
        }
    }

    /** Specialty chips: two rows of four on the right page (others only see the ones chosen, in order). */
    private int[] tagChip(int i) {
        int rx = px + PAGE + 12;
        int cw = (PAGE - 24 - 4) / 2;
        int k = i;
        if (!mine) {
            Profiles.Profile p = shown();
            k = p == null ? i : Math.max(0, p.tags().indexOf(chatutilities.core.trade.Trade.TAGS[i]));
        }
        return new int[]{rx + (k % 2) * (cw + 4), py + 206 + (k / 2) * 15, cw, 13};
    }

    /** Model of place {@code i}, sized to the place (made again when the Pokémon changes). */
    private ModelWidget slotModel(int i, PokeCard card, int[] r) {
        if (slotOf[i] != card) {
            slotOf[i] = card;
            slotModels[i] = null;
            try {
                com.cobblemon.mod.common.pokemon.RenderablePokemon rp = PokeReader.renderable(card);
                if (rp != null) {
                    slotModels[i] = new ModelWidget(r[0] + 1, r[1] + 1, SLOT_W - 2, 26, rp, 0.55f, 325f, 4.0, false, false);
                }
            } catch (RuntimeException | LinkageError ignored) {
                // the sprite is drawn instead
            }
        }
        return slotModels[i];
    }

    /** Size tag (Tiny, Huge...) in the corner, in the size mod's colour. */
    /**
     * The server's numbers from the last Pokédex scan: six small cells in two rows. Returns the
     * tooltip of the cell under the mouse, or null.
     */
    private List<Text> drawScan(DrawContext c, int x, int y, int w, int mouseX, int mouseY) {
        // From the last Pokédex scan of the player: yours, or one shared by another mod user
        // (your own numbers arrive when someone with the mod scans you).
        chatutilities.core.config.ModConfig.ScanStats s = chatutilities.core.profile.ScanStats.of(name);
        if (s == null) {
            return null;
        }
        String[][] cells = {
            {String.valueOf(s.shinies), "Shinies", "Pokémon shiny capturados"},
            {String.valueOf(s.legendaries), "Legend.", "Legendarios capturados"},
            {String.valueOf(s.medals), "Medallas", "Medallas de gimnasio"},
            {compact(s.battlesWon), "Combates", "Combates ganados: " + s.battlesWon},
            {s.towerStreak < 0 ? "—" : String.valueOf(s.towerStreak), "Torre",
                    s.towerStreak < 0 ? "Racha en la torre: se conoce cuando alguien te escanea" : "Mejor racha en la torre"},
            {s.seen > 0 ? s.caught + "/" + s.seen : String.valueOf(s.caught), "Pokédex", "Capturados / vistos"},
        };
        int[] colors = {GOLD, 0xFFC084FC, Theme.ACCENT, Theme.TEXT, Theme.TEXT, Theme.TEXT};
        int cw = w / 3;
        int ch = 19;
        List<Text> tip = null;
        for (int i = 0; i < cells.length; i++) {
            int cx = x + (i % 3) * cw;
            int cy = y + (i / 3) * (ch + 2);
            boolean hover = mouseX >= cx && mouseX < cx + cw - 2 && mouseY >= cy && mouseY < cy + ch;
            Theme.round(c, cx, cy, cw - 2, ch, 3, Theme.withAlpha(0, hover ? 0x58 : 0x38));
            String v = textRenderer.trimToWidth(cells[i][0], cw - 6);
            c.drawText(textRenderer, v, cx + (cw - 2 - textRenderer.getWidth(v)) / 2, cy + 2, colors[i], false);
            c.getMatrices().push();
            c.getMatrices().translate(cx + (cw - 2) / 2f, cy + 11.5f, 0);
            c.getMatrices().scale(0.7f, 0.7f, 1f);
            String l = cells[i][1];
            c.drawText(textRenderer, l, -textRenderer.getWidth(l) / 2, 0, Theme.MUTED, false);
            c.getMatrices().pop();
            if (hover) {
                tip = new ArrayList<>();
                tip.add(Text.literal(cells[i][2]).withColor(colors[i]));
                if (!mine) {
                    tip.add(Text.literal("Escaneo del " + new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm").format(new java.util.Date(s.at)))
                            .withColor(Theme.DIM));
                }
            }
        }
        return tip;
    }

    private static String compact(long n) {
        if (n >= 1_000_000) {
            return String.format(java.util.Locale.ROOT, "%.1fM", n / 1_000_000.0);
        }
        if (n >= 10_000) {
            return String.format(java.util.Locale.ROOT, "%.1fk", n / 1000.0);
        }
        return String.valueOf(n);
    }

    private void drawSize(DrawContext c, PokeCard card, int x, int y) {
        String s = card.sizeName();
        int w = textRenderer.getWidth(s);
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 300);
        Theme.round(c, x, y, Math.round(w * 0.75f) + 5, 8, 2, Theme.withAlpha(0, 0xA0));
        c.getMatrices().translate(x + 2.5f, y + 1, 0);
        c.getMatrices().scale(0.75f, 0.75f, 1f);
        c.drawText(textRenderer, s, 0, 0, card.sizeColor(), false);
        c.getMatrices().pop();
    }

    private static boolean onX(int x, int y, double mx, double my) {
        return mx >= x && mx < x + 10 && my >= y && my < y + 10;
    }

    /** Small ✕ that empties a place of your own book. */
    private void drawX(DrawContext c, int x, int y, boolean hover) {
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 300);
        Theme.box(c, x, y, 10, 10, 2, hover ? 0xFFDC2626 : Theme.withAlpha(0, 0xB0), hover ? 0xFFF87171 : Theme.BORDER_STRONG);
        c.drawText(textRenderer, "✕", x + 2, y + 1, 0xFFFFFFFF, false);
        c.getMatrices().pop();
    }

    private int[] slot(int i) {
        int rx = px + PAGE + 12;
        return new int[]{rx + (i % 2) * (SLOT_W + 6), py + 26 + (i / 2) * (SLOT_H + 6)};
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        return clicked(mx / k, my / k, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        return super.mouseReleased(mx / k, my / k, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return super.mouseDragged(mx / k, my / k, button, dx / k, dy / k);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        return super.mouseScrolled(mx / k, my / k, h, v);
    }

    @Override
    public void mouseMoved(double mx, double my) {
        super.mouseMoved(mx / k, my / k);
    }

    private boolean clicked(double mx, double my, int button) {
        if (button == 0 && mx >= px + W - 18 && mx < px + W - 4 && my >= py + 4 && my < py + 18) {
            close();
            return true;
        }
        if (super.mouseClicked(mx, my, button)) {
            return true;
        }
        Profiles.Profile p = shown();
        if (p == null) {
            return false;
        }
        if (mine && button == 0) {
            for (int i = 0; i < chatutilities.core.trade.Trade.TAGS.length; i++) {
                int[] r = tagChip(i);
                if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                    String tag = chatutilities.core.trade.Trade.TAGS[i];
                    if (!tags.remove(tag) && tags.size() < 3) {
                        tags.add(tag);
                    }
                    dirty = true;
                    return true;
                }
            }
        }
        for (int i = 0; i < Profiles.TOP; i++) {
            int[] r = slot(i);
            if (mx < r[0] || mx >= r[0] + SLOT_W || my < r[1] || my >= r[1] + SLOT_H) {
                continue;
            }
            PokeCard card = p.top().get(i);
            int at = i;
            if (mine && card != null && button == 0 && onX(r[0] + SLOT_W - 12, r[1] + 2, mx, my)) {
                top.set(at, null);
                dirty = true;
                return true;
            }
            if (mine && (card == null || button == 1)) {
                if (button == 1 && card != null && hasShiftDown()) {
                    top.set(at, null);
                    dirty = true;
                    return true;
                }
                client.setScreen(new PokemonPickerScreen(this, "", picked -> {
                    top.set(at, picked);
                    dirty = true;
                }));
                return true;
            }
            if (card != null && button == 0) {
                client.setScreen(new PokeCardScreen(this, card, mine ? "" : name));
            }
            return true;
        }
        if (mine && mx >= px + 12 && mx < px + PAGE - 12 && my >= py + 108 && my < py + 108 + FAV_H) {
            if (button == 0 && fav != null && onX(px + 12 + PAGE - 24 - 14, py + 108 + 4, mx, my)) {
                fav = null;
                dirty = true;
                return true;
            }
            if (button == 1 && fav != null && hasShiftDown()) {
                fav = null;
                dirty = true;
                return true;
            }
            client.setScreen(new PokemonPickerScreen(this, "", picked -> {
                fav = picked;
                dirty = true;
            }));
            return true;
        }
        return false;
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
