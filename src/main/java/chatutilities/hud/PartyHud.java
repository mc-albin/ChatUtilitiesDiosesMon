package chatutilities.hud;

import chatutilities.core.config.ModConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

/**
 * Position, size and opacity of Cobblemon's party bar. Cobblemon draws it at the left edge,
 * centred on the screen height (30 px per slot); this moves and scales that drawing as a whole.
 */
public final class PartyHud {
    /** Rough size of one slot before scaling (Cobblemon puts a slot every 34 px). */
    public static final int BASE_W = 84;
    public static final int SLOT_H = 34;
    /** In a row: Cobblemon's slot frame is 62 px wide; the frames touch, with no gap. */
    public static final int ROW_W = 62;

    /**
     * Transform of the drawing in progress: screen = t + gui * scale. Cobblemon clips each
     * portrait with a scissor in plain screen coordinates, so those are moved the same way.
     */
    private static float tx;
    private static float ty;
    private static float sc = 1f;
    private static boolean active;
    /** Horizontal pass: only the portrait of this slot is drawn (the others are clipped anyway). */
    private static int passTop = Integer.MIN_VALUE;

    private PartyHud() {
    }

    public static int slots() {
        try {
            return Math.max(1, com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getStorage().getParty().getSlots().size());
        } catch (Throwable t) {
            return 6;
        }
    }

    /** Top-left corner of Cobblemon's own drawing (before our changes). */
    public static int[] origin(int sh) {
        return new int[]{0, sh / 2 - slots() * 30 / 2 - 10};
    }

    public static boolean horizontal() {
        return ModConfig.get().partyHorizontal;
    }

    /**
     * Slots drawn in a row: only those holding a Pokemon, packed side by side so the row has no
     * holes (Cobblemon draws an empty slot as a thin stub, which looks broken in a row).
     */
    private static int[] filled() {
        try {
            var list = com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getStorage().getParty().getSlots();
            int[] tmp = new int[list.size()];
            int n = 0;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i) != null) {
                    tmp[n++] = i;
                }
            }
            if (n > 0) {
                return java.util.Arrays.copyOf(tmp, n);
            }
        } catch (Throwable ignored) {
            // No party yet.
        }
        return new int[]{0};
    }

    /** Size of the bar before its scale. */
    public static int baseW() {
        return horizontal() ? filled().length * ROW_W : BASE_W;
    }

    public static int baseH() {
        return horizontal() ? SLOT_H : slots() * SLOT_H;
    }

    /** Screen box of the bar as it is shown now: x, y, w, h. */
    public static int[] rect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        int[] o = origin(sh);
        float s = cfg.partyScale;
        return new int[]{o[0] + cfg.partyDX, o[1] + cfg.partyDY, Math.round(baseW() * s), Math.round(baseH() * s)};
    }

    /** Draws Cobblemon's bar: vertical as one piece, or slot by slot in a row. */
    public static void render(DrawContext c, Runnable original) {
        ModConfig cfg = ModConfig.get();
        int[] o = origin(c.getScaledWindowHeight());
        float s = cfg.partyScale;
        float px = o[0] + cfg.partyDX;
        float py = o[1] + cfg.partyDY;
        if (cfg.partyAlpha < 1f) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, cfg.partyAlpha);
        }
        active = true;
        sc = s;
        var m = c.getMatrices();
        try {
            if (!horizontal()) {
                tx = px - o[0] * s;
                ty = py - o[1] * s;
                m.push();
                m.translate(tx, ty, 0);
                m.scale(s, s, 1f);
                original.run();
                m.pop();
                return;
            }
            // Row: each pass shows one filled slot, moved beside the previous one and clipped to it.
            int[] slots = filled();
            for (int j = 0; j < slots.length; j++) {
                int top = o[1] + slots[j] * SLOT_H;
                tx = px + j * ROW_W * s - o[0] * s;
                ty = py - top * s;
                passTop = Math.round(py);
                int x0 = Math.round(px + j * ROW_W * s);
                c.enableScissor(x0, Math.round(py), Math.round(px + (j + 1) * ROW_W * s), Math.round(py + SLOT_H * s));
                m.push();
                m.translate(tx, ty, 0);
                m.scale(s, s, 1f);
                original.run();
                m.pop();
                c.disableScissor();
            }
        } finally {
            active = false;
            passTop = Integer.MIN_VALUE;
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
    }

    /** Cobblemon's portrait scissor, moved and scaled like the drawing. */
    public static int[] scissor(int x1, int y1, int x2, int y2) {
        if (!active) {
            return new int[]{x1, y1, x2, y2};
        }
        return new int[]{Math.round(tx + x1 * sc), Math.round(ty + y1 * sc),
                Math.round(tx + x2 * sc), Math.round(ty + y2 * sc)};
    }

    /**
     * In a row pass, a portrait outside the slot being shown is skipped (saves drawing 6 models 6 times).
     * Cobblemon moves the matrix to the portrait 12 px above its box (y - 12), so the slot's own portrait
     * sits a few px above the slot's top; the neighbours are a whole slot (34 px) away.
     */
    public static boolean skipPortrait(net.minecraft.client.util.math.MatrixStack m) {
        if (!active || passTop == Integer.MIN_VALUE) {
            return false;
        }
        float y = m.peek().getPositionMatrix().m31();
        return y < passTop - 20 * sc || y > passTop + 20 * sc;
    }

    /** The panel counts as a screen where the bar may show, like the chat. */
    public static boolean showOver(net.minecraft.client.gui.screen.Screen s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            if (com.cobblemon.mod.common.client.keybind.keybinds.HidePartyBinding.INSTANCE.getShouldHide()) {
                return false;
            }
        } catch (Throwable ignored) {
            // Older Cobblemon: no hide key to respect.
        }
        return ModConfig.get().partyInPanel && !mc.options.hudHidden
                && (s instanceof chatutilities.ui.MainPanelScreen || s instanceof chatutilities.ui.HudEditorScreen);
    }
}
