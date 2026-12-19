package chatutilities.ui;

import chatutilities.core.config.ModConfig;
import chatutilities.hud.HudOverlay;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * Drag the notice previews to place them, and drag the gold corner of each one to make it bigger
 * or smaller. While dragging, a grid and guide lines show up: a notice snaps to the screen center,
 * to the screen edges and to the edges and centers of the other notices, so two can share a spot
 * or line up exactly. Hold Shift to move freely. Positions are saved as screen fractions.
 */
public class HudEditorScreen extends Screen {
    private static final int TP = 0;
    private static final int MSG = 1;
    private static final int CLAN = 2;
    private static final int PEND = 3;
    private static final int FRIEND = 4;
    private static final int BREED = 5;
    private static final int TIMER = 6;
    private static final int EGG = 7;
    private static final int LEGEND = 8;
    private static final int GROUP = 9;
    /** Cobblemon's party bar (drawn by Cobblemon under this screen; only its frame is ours). */
    private static final int PARTY = 10;
    private static final int SHOP = 11;
    private static final int PROT = 12;
    private static final int EVENT = 13;
    private static final int LIVE = 14;
    private static final int FRAID = 15;
    private static final int COUNT = 16;
    /** Unread count shown on the pending-pill preview. */
    private static final int PREVIEW_COUNT = 2;
    private static final int HANDLE = 7;
    /** Grid cell and how close (in pixels) an edge must come to snap. */
    private static final int GRID = 10;
    private static final int SNAP = 5;
    private static final int GAP = 4;

    private final Screen parent;
    private int dragging = -1;
    private int resizing = -1;
    /** The legendary card's right edge is held: it changes the card's width. */
    private boolean widening;
    private double offX;
    private double offY;
    /** Guide lines hit by the last snap, drawn while dragging; -1 when none. */
    private int guideX = -1;
    private int guideY = -1;

    public HudEditorScreen(Screen parent) {
        super(Text.literal("Mover avisos"));
        this.parent = parent;
    }

    private static TextRenderer tr() {
        return net.minecraft.client.MinecraftClient.getInstance().textRenderer;
    }

    private static boolean heads() {
        return ModConfig.get().clanHeads;
    }

    private int[] rect(int which) {
        return switch (which) {
            case TP -> HudOverlay.tpRect(width, height);
            case MSG -> HudOverlay.msgRect(width, height);
            case PEND -> HudOverlay.pendingRect(width, height, HudOverlay.pendingW(tr(), PREVIEW_COUNT));
            case FRIEND -> HudOverlay.friendRect(width, height);
            case BREED -> HudOverlay.breedRect(width, height);
            case LEGEND -> HudOverlay.legendRect(width, height);
            case GROUP -> HudOverlay.groupRect(width, height);
            case SHOP -> HudOverlay.shopRect(width, height);
            case PROT -> HudOverlay.protRect(width, height);
            case EVENT -> HudOverlay.eventRect(width, height);
            case LIVE -> HudOverlay.liveRect(width, height);
            case FRAID -> HudOverlay.friendRaidRect(width, height);
            case TIMER -> HudOverlay.timerRect(width, height, width(TIMER), height(TIMER));
            case EGG -> HudOverlay.eggRect(tr(), width, height);
            case PARTY -> chatutilities.hud.PartyHud.rect(width, height);
            default -> heads() ? HudOverlay.headsRect(width, height) : HudOverlay.clanRect(width, height);
        };
    }

    /** Size of each preview before its scale. */
    private static int baseW(int which) {
        return switch (which) {
            case LEGEND -> HudOverlay.legBase();
            case PARTY -> chatutilities.hud.PartyHud.baseW();
            case TP, MSG, FRIEND, BREED, GROUP, SHOP, PROT, EVENT, LIVE, FRAID -> HudOverlay.toastW();
            case PEND -> HudOverlay.pendingW(tr(), PREVIEW_COUNT);
            case TIMER -> HudOverlay.timerSize(tr(), 2)[0];
            case EGG -> HudOverlay.eggW(tr());
            default -> heads() ? Math.round(HudOverlay.headsSize()[0] / HudOverlay.clanScale()) : HudOverlay.clanWidth();
        };
    }

    private static int baseH(int which) {
        return switch (which) {
            case LEGEND -> HudOverlay.LEG_H;
            case PARTY -> chatutilities.hud.PartyHud.baseH();
            case TP, MSG, FRIEND, BREED, GROUP, SHOP, PROT, EVENT, LIVE, FRAID -> HudOverlay.TOAST_H;
            case PEND -> HudOverlay.PEND_H;
            case TIMER -> HudOverlay.timerSize(tr(), 2)[1];
            case EGG -> HudOverlay.EGG_H;
            default -> heads() ? Math.round(HudOverlay.headsSize()[1] / HudOverlay.clanScale()) : HudOverlay.TOAST_H;
        };
    }

    /** On-screen size of each preview, after its scale. */
    private static int width(int which) {
        if (which == CLAN) {
            return heads() ? HudOverlay.headsSize()[0] : HudOverlay.clanBoxW();
        }
        return Math.round(baseW(which) * scale(which));
    }

    private static int height(int which) {
        if (which == CLAN) {
            return heads() ? HudOverlay.headsSize()[1] : HudOverlay.clanHeight();
        }
        return Math.round(baseH(which) * scale(which));
    }

    /** Every notice has its own scale. */
    private static float scale(int which) {
        ModConfig cfg = ModConfig.get();
        return switch (which) {
            case TP -> cfg.tpScale;
            case MSG -> cfg.toastScale;
            case PEND -> cfg.pendScale;
            case FRIEND -> cfg.frScale;
            case BREED -> cfg.breedScale;
            case TIMER -> cfg.timerScale;
            case EGG -> cfg.eggScale;
            case LEGEND -> cfg.legScale;
            case GROUP -> cfg.grpScale;
            case SHOP -> cfg.shopScale;
            case PROT -> cfg.protScale;
            case EVENT -> cfg.evtScale;
            case LIVE -> cfg.liveScale;
            case FRAID -> cfg.fraidScale;
            case PARTY -> cfg.partyScale;
            default -> cfg.clanScale;
        };
    }

    private static void setScale(int which, float s) {
        ModConfig cfg = ModConfig.get();
        switch (which) {
            case TP -> cfg.tpScale = s;
            case MSG -> cfg.toastScale = s;
            case PEND -> cfg.pendScale = s;
            case FRIEND -> cfg.frScale = s;
            case BREED -> cfg.breedScale = s;
            case TIMER -> cfg.timerScale = s;
            case EGG -> cfg.eggScale = s;
            case LEGEND -> cfg.legScale = s;
            case GROUP -> cfg.grpScale = s;
            case SHOP -> cfg.shopScale = s;
            case PROT -> cfg.protScale = s;
            case EVENT -> cfg.evtScale = s;
            case LIVE -> cfg.liveScale = s;
            case FRAID -> cfg.fraidScale = s;
            case PARTY -> cfg.partyScale = s;
            default -> cfg.clanScale = s;
        }
    }

    private boolean visible(int which) {
        return which != LIVE && (which != CLAN || ModConfig.get().clanViewer);
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0x30000000);
    }

    /** Faint grid, brighter screen-center lines, and the guide the dragged notice snapped to. */
    private void drawGrid(DrawContext c) {
        int line = Theme.withAlpha(0xFFFFFF, 0x10);
        for (int gx = 0; gx < width; gx += GRID * 2) {
            c.fill(gx, 0, gx + 1, height, line);
        }
        for (int gy = 0; gy < height; gy += GRID * 2) {
            c.fill(0, gy, width, gy + 1, line);
        }
        int mid = Theme.withAlpha(Theme.ACCENT, 0x40);
        c.fill(width / 2, 0, width / 2 + 1, height, mid);
        c.fill(0, height / 2, width, height / 2 + 1, mid);
        int hit = Theme.withAlpha(Theme.ACCENT, 0xD0);
        if (guideX >= 0) {
            c.fill(guideX, 0, guideX + 1, height, hit);
        }
        if (guideY >= 0) {
            c.fill(0, guideY, width, guideY + 1, hit);
        }
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBackground(c, mouseX, mouseY, delta);
        if (dragging >= 0) {
            drawGrid(c);
        }
        String help = "Arrastra para mover · Esquina dorada: tamaño · Se alinea solo (Shift: libre) · ESC para volver";
        c.drawText(textRenderer, help, (width - textRenderer.getWidth(help)) / 2, height - 14, Theme.TEXT, true);
        ModConfig cfg = ModConfig.get();
        int[] tp = rect(TP);
        int[] msg = rect(MSG);
        HudOverlay.drawToast(c, textRenderer, tp[0], tp[1], cfg.tpScale, Theme.INFO, "Jugador quiere ir hacia ti",
                "Pulsa G para responder.", "", cfg.tpNotifications ? 1f : 0.45f);
        HudOverlay.drawToast(c, textRenderer, msg[0], msg[1], cfg.toastScale, Theme.SUCCESS, "PRIVADO · Jugador",
                "Vista previa", "", cfg.messageNotifications ? 1f : 0.45f);
        if (cfg.clanViewer) {
            if (cfg.clanHeads) {
                HudOverlay.drawClanHeads(c, textRenderer, width, height, true);
            } else {
                HudOverlay.drawClanViewer(c, textRenderer, width, height, true);
            }
        }
        int[] fr = rect(FRIEND);
        HudOverlay.drawToast(c, textRenderer, fr[0], fr[1], cfg.frScale, HudOverlay.FRIEND_COLOR,
                "SOLICITUD DE AMISTAD", "Jugador quiere ser tu amigo", "", cfg.friendNotice ? 1f : 0.45f);
        int[] pend = rect(PEND);
        String self = client != null && client.player != null ? client.player.getGameProfile().getName() : null;
        HudOverlay.drawPending(c, textRenderer, pend[0], pend[1], PREVIEW_COUNT, self, cfg.pendingPill ? 1f : 0.45f);
        int[] br = rect(BREED);
        HudOverlay.drawToast(c, textRenderer, br[0], br[1], cfg.breedScale, Theme.ACCENT,
                "CRIANZA INICIADA", "Aviso de crianza", "#item:grass", cfg.breedNotices ? 1f : 0.45f);
        HudOverlay.drawBreedTimer(c, textRenderer, width, height, true);
        int[] lg = rect(LEGEND);
        chatutilities.core.legend.Legends.Entry sample = new chatutilities.core.legend.Legends.Entry();
        sample.pokemon = "Celebi";
        sample.biome = "Bosque";
        sample.at = System.currentTimeMillis() - 17_000L;
        HudOverlay.drawLegendCard(c, textRenderer, lg[0], lg[1], cfg.legScale, sample, System.currentTimeMillis(),
                cfg.legendNotice ? 1f : 0.45f);
        int[] gp = rect(GROUP);
        HudOverlay.drawToast(c, textRenderer, gp[0], gp[1], cfg.grpScale, HudOverlay.GROUP_COLOR,
                "GRUPO AMIGOS", "Jugador: mensaje del grupo", "#item:pasture", cfg.noticeGroups ? 1f : 0.45f);
        int[] sh = rect(SHOP);
        HudOverlay.drawToast(c, textRenderer, sh[0], sh[1], cfg.shopScale, Theme.ACCENT,
                "NUEVA OFERTA", "Aviso de Comercio", "#item:emerald", cfg.noticeNewListing ? 1f : 0.45f);
        int[] pr = rect(PROT);
        HudOverlay.drawToast(c, textRenderer, pr[0], pr[1], cfg.protScale, Theme.ACCENT,
                "PROTECCI\u00d3N", "Aviso de protecciones", "#item:shield", cfg.noticeProtection ? 1f : 0.45f);
        int[] ev = rect(EVENT);
        HudOverlay.drawToast(c, textRenderer, ev[0], ev[1], cfg.evtScale, Theme.GOLD,
                "EVENTO EN 10 MINUTOS", "Aviso de eventos", "#item:firework_rocket", cfg.noticeEvents ? 1f : 0.45f);
        int[] fq = rect(FRAID);
        HudOverlay.drawToast(c, textRenderer, fq[0], fq[1], cfg.fraidScale, 0xFFFFD34D,
                "\u2665 AMIGO EN RAID", "3\u2605 Zangoose \u00b7 Pulsa G", "", cfg.noticeFriendRaid ? 1f : 0.45f);
        int[] egg = rect(EGG);
        HudOverlay.drawEggBox(c, textRenderer, egg[0], egg[1], cfg.eggReadyNotice ? 1f : 0.45f);
        for (int i = 0; i < COUNT; i++) {
            if (!visible(i)) {
                continue;
            }
            int[] r = rect(i);
            boolean hover = inside(i, mouseX, mouseY);
            boolean active = dragging == i || resizing == i;
            Theme.outline(c, r[0] - 2, r[1] - 2, width(i) + 4, height(i) + 4, Theme.R_PANEL + 1,
                    active ? Theme.withAlpha(Theme.ACCENT, 0xCC) : hover ? Theme.BORDER_STRONG : Theme.BORDER);
            int hx = r[0] + width(i) - HANDLE + 2;
            int hy = r[1] + height(i) - HANDLE + 2;
            boolean onHandle = onHandle(i, mouseX, mouseY);
            Theme.round(c, hx, hy, HANDLE, HANDLE, 2, onHandle || resizing == i ? Theme.ACCENT : Theme.withAlpha(Theme.ACCENT, 0x99));
            if (i == PARTY) {
                c.drawText(textRenderer, hover ? "Equipo \u00b7 clic derecho para girar" : "Equipo", r[0], r[1] - 11,
                        hover || active ? Theme.ACCENT : Theme.DIM, true);
            }
            if (i == LEGEND) {
                // Bar on the right edge: drag it to make the card longer or shorter.
                int[] e = edgeHandle();
                boolean onEdge = onEdge(mouseX, mouseY);
                Theme.round(c, e[0], e[1], e[2], e[3], 1, onEdge || widening ? Theme.ACCENT : Theme.withAlpha(Theme.ACCENT, 0x99));
                if (hover || widening) {
                    String hint = widening ? "Ancho " + HudOverlay.legBase()
                            : ModConfig.get().legWidth > 0 ? "Borde: ancho \u00b7 clic derecho: autom\u00e1tico" : "Arrastra el borde para alargar";
                    c.drawText(textRenderer, hint, r[0], r[1] - 11, Theme.ACCENT, true);
                }
            }
            if (resizing == i) {
                String size = Math.round(scale(i) * 100) + "%";
                c.drawText(textRenderer, size, r[0] + width(i) - textRenderer.getWidth(size), r[1] - 12, Theme.ACCENT, true);
            }
        }
    }

    private boolean inside(int which, double mx, double my) {
        int[] r = rect(which);
        return mx >= r[0] && mx < r[0] + width(which) && my >= r[1] && my < r[1] + height(which);
    }

    /** The legendary card's width bar: {x, y, w, h}. */
    private int[] edgeHandle() {
        int[] r = rect(LEGEND);
        int h = Math.max(8, height(LEGEND) / 2);
        return new int[]{r[0] + width(LEGEND) - 1, r[1] + (height(LEGEND) - h) / 2 - 2, 3, h};
    }

    private boolean onEdge(double mx, double my) {
        if (!visible(LEGEND)) {
            return false;
        }
        int[] e = edgeHandle();
        return mx >= e[0] - 3 && mx < e[0] + e[2] + 3 && my >= e[1] && my < e[1] + e[3];
    }

    private boolean onHandle(int which, double mx, double my) {
        int[] r = rect(which);
        int hx = r[0] + width(which) - HANDLE + 2;
        int hy = r[1] + height(which) - HANDLE + 2;
        return mx >= hx - 2 && mx < hx + HANDLE + 2 && my >= hy - 2 && my < hy + HANDLE + 2;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = COUNT - 1; i >= 0; i--) {
            if (visible(i) && onHandle(i, mx, my)) {
                detachClan(i);
                resizing = i;
                return true;
            }
        }
        if (button == 0 && onEdge(mx, my)) {
            widening = true;
            return true;
        }
        if (button == 1 && visible(LEGEND) && inside(LEGEND, mx, my) && ModConfig.get().legWidth > 0) {
            // Back to the width that grows with the text.
            ModConfig.get().legWidth = 0;
            ModConfig.save();
            return true;
        }
        if (button == 1 && visible(PARTY) && inside(PARTY, mx, my)) {
            // Party bar: column or row.
            ModConfig cfg = ModConfig.get();
            cfg.partyHorizontal = !cfg.partyHorizontal;
            ModConfig.save();
            return true;
        }
        for (int i = COUNT - 1; i >= 0; i--) {
            if (!visible(i) || !inside(i, mx, my)) {
                continue;
            }
            detachClan(i);
            int[] r = rect(i);
            dragging = i;
            offX = mx - r[0];
            offY = my - r[1];
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /** Moving or resizing the clan viewer detaches it from the chat; keep it where it was. */
    private void detachClan(int which) {
        ModConfig cfg = ModConfig.get();
        if (which != CLAN || !cfg.clanAttach) {
            return;
        }
        int[] box = HudOverlay.clanRect(width, height);
        int[] pile = HudOverlay.headsRect(width, height);
        int[] hs = HudOverlay.headsSize();
        if (cfg.clanWidth == 0) {
            cfg.clanWidth = HudOverlay.clanWidth();
        }
        cfg.clanAttach = false;
        cfg.clanX = frac(box[0], width - HudOverlay.clanBoxW());
        cfg.clanY = frac(box[1], height - HudOverlay.clanHeight());
        cfg.headsX = frac(pile[0], width - hs[0]);
        cfg.headsY = frac(pile[1], height - hs[1]);
    }

    private static float frac(double pos, int room) {
        return Math.max(0f, Math.min(1f, (float) (pos / Math.max(1, room))));
    }

    /**
     * Best position for one axis: the closest of the targets (screen edges and center, other
     * notices' edges and centers, or touching them with a small gap) within {@link #SNAP} pixels,
     * otherwise the nearest grid line. Returns {position, guide line or -1}.
     */
    private int[] snapAxis(int pos, int size, int screen, boolean xAxis) {
        int best = Integer.MAX_VALUE;
        int bestPos = pos;
        int guide = -1;
        java.util.List<int[]> targets = new java.util.ArrayList<>();
        // {target position of the notice's own start, guide line}
        targets.add(new int[]{0, 0});
        targets.add(new int[]{screen - size, screen - 1});
        targets.add(new int[]{(screen - size) / 2, screen / 2});
        for (int i = 0; i < COUNT; i++) {
            if (i == dragging || !visible(i)) {
                continue;
            }
            int[] r = rect(i);
            int o = xAxis ? r[0] : r[1];
            int os = xAxis ? width(i) : height(i);
            targets.add(new int[]{o, o});                          // same start
            targets.add(new int[]{o + os - size, o + os});         // same end
            targets.add(new int[]{o + (os - size) / 2, o + os / 2}); // same center
            targets.add(new int[]{o + os + GAP, o + os});          // right after it
            targets.add(new int[]{o - size - GAP, o});             // right before it
        }
        for (int[] t : targets) {
            int d = Math.abs(t[0] - pos);
            if (d <= SNAP && d < best) {
                best = d;
                bestPos = t[0];
                guide = t[1];
            }
        }
        if (guide < 0) {
            bestPos = Math.round(pos / (float) GRID) * GRID;
        }
        return new int[]{Math.max(0, Math.min(screen - size, bestPos)), guide};
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        ModConfig cfg = ModConfig.get();
        if (widening) {
            int[] r = rect(LEGEND);
            int w = (int) Math.round((mx - r[0]) / Math.max(0.1f, cfg.legScale));
            cfg.legWidth = Math.max(130, Math.min(300, Math.round(w / 5f) * 5));
            return true;
        }
        if (resizing >= 0) {
            // The corner scales the whole notice, in 5% steps.
            int[] r = rect(resizing);
            float s = (float) ((mx - r[0]) / Math.max(1, baseW(resizing)));
            s = ModConfig.clampScale(Math.round(s * 20f) / 20f);
            setScale(resizing, s);
            return true;
        }
        if (dragging < 0) {
            return super.mouseDragged(mx, my, button, dx, dy);
        }
        int w = width(dragging);
        int h = height(dragging);
        int px = (int) Math.round(mx - offX);
        int py = (int) Math.round(my - offY);
        guideX = -1;
        guideY = -1;
        if (!hasShiftDown()) {
            int[] sx = snapAxis(px, w, width, true);
            int[] sy = snapAxis(py, h, height, false);
            px = sx[0];
            py = sy[0];
            guideX = sx[1];
            guideY = sy[1];
        }
        float fx = frac(px, width - w);
        float fy = frac(py, height - h);
        switch (dragging) {
            case TP -> {
                cfg.tpX = fx;
                cfg.tpY = fy;
            }
            case MSG -> {
                cfg.msgX = fx;
                cfg.msgY = fy;
            }
            case PEND -> {
                cfg.pendX = fx;
                cfg.pendY = fy;
            }
            case FRIEND -> {
                cfg.frX = fx;
                cfg.frY = fy;
            }
            case BREED -> {
                cfg.breedX = fx;
                cfg.breedY = fy;
            }
            case TIMER -> {
                cfg.timerX = fx;
                cfg.timerY = fy;
            }
            case EGG -> {
                cfg.eggX = fx;
                cfg.eggY = fy;
            }
            case LEGEND -> {
                cfg.legX = fx;
                cfg.legY = fy;
            }
            case GROUP -> {
                cfg.grpX = fx;
                cfg.grpY = fy;
            }
            case SHOP -> {
                cfg.shopX = fx;
                cfg.shopY = fy;
            }
            case PROT -> {
                cfg.protX = fx;
                cfg.protY = fy;
            }
            case EVENT -> {
                cfg.evtX = fx;
                cfg.evtY = fy;
            }
            case LIVE -> {
                cfg.liveX = fx;
                cfg.liveY = fy;
            }
            case FRAID -> {
                cfg.fraidX = fx;
                cfg.fraidY = fy;
            }
            case PARTY -> {
                int[] o = chatutilities.hud.PartyHud.origin(height);
                cfg.partyDX = px - o[0];
                cfg.partyDY = py - o[1];
            }
            default -> {
                // Heads and full messages keep separate places.
                if (heads()) {
                    cfg.headsX = fx;
                    cfg.headsY = fy;
                } else {
                    cfg.clanX = fx;
                    cfg.clanY = fy;
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging >= 0 || resizing >= 0 || widening) {
            widening = false;
            dragging = -1;
            resizing = -1;
            guideX = -1;
            guideY = -1;
            ModConfig.save();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void close() {
        ModConfig.save();
        client.setScreen(parent);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (chatutilities.fabric.ChatUtilitiesFabric.configKeyPressed(key, scan)) {
            // Same key that opened the settings: closes everything.
            ModConfig.save();
            client.setScreen(null);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
