package chatutilities.ui;

import chatutilities.core.config.ModConfig;
import net.minecraft.client.gui.DrawContext;

import java.time.LocalDate;
import java.time.Month;

/**
 * Christmas look of the mod, all pixel art drawn block by block (no curves, no smoothing):
 * light garlands, snow on the tabs, docks, buttons and notices, holly, snowflakes, a Santa hat
 * and a faint snowy backdrop behind messages. The bulbs blink in two alternating groups like
 * ordinary Christmas lights; both the decorations and the blinking can be turned off.
 * <p>
 * Everything is a handful of rectangles; callers wrap a whole decoration in {@link #batch}
 * so the rectangles are sent to the GPU together instead of one by one.
 */
public final class Xmas {
    private static final int ROPE_DARK = 0xFF16451F;
    private static final int ROPE = 0xFF23692F;
    private static final int ROPE_LIGHT = 0xFF3E9A4A;
    private static final int CAP = 0xFFB8BEC4;
    private static final int CAP_DARK = 0xFF6F767C;
    private static final int SNOW = 0xFFF4F8FF;
    private static final int SNOW_SHADE = 0xFFC3D3E6;
    private static final int[] BULBS = {0xFFFF3B3B, 0xFFFFC93C, 0xFF2BD873, 0xFF3FA9F5, 0xFFFF6FD1};
    private static final int RED = 0xFFD32F2F;
    private static final int RED_DARK = 0xFF8E1B1B;
    private static final int WHITE = 0xFFF5F5F5;
    /** Time each group of bulbs stays lit before the other group takes over. */
    private static final long BLINK_MS = 650L;

    private Xmas() {
    }

    /** Decorations on: "Adornos" set to always, or automatic from 1 December to 6 January. */
    public static boolean on() {
        ModConfig cfg = ModConfig.get();
        if (cfg.xmasDecor == 1) {
            return true;
        }
        if (cfg.xmasDecor == 2) {
            return false;
        }
        // Asked by every button every frame: the date is checked once a minute.
        long now = System.currentTimeMillis();
        if (now - seasonAt > 60_000L) {
            LocalDate d = LocalDate.now();
            season = d.getMonth() == Month.DECEMBER || d.getMonth() == Month.JANUARY && d.getDayOfMonth() <= 6;
            seasonAt = now;
        }
        return season;
    }

    private static boolean season;
    private static long seasonAt;

    /** Runs a whole decoration as one batch of rectangles. */
    public static void batch(DrawContext c, Runnable draw) {
        Theme.batch(c, draw);
    }

    private static void px(DrawContext c, int x, int y, int color) {
        c.fill(x, y, x + 1, y + 1, color);
    }

    /** Small fixed hash: the same pattern at the same place every frame. */
    private static int hash(int v) {
        v = v * 0x45D9F3B;
        v ^= v >>> 16;
        return v & 0x7FFFFFFF;
    }

    private static int fade(int color, int alpha) {
        return (((color >>> 24) * alpha / 255) << 24) | (color & 0xFFFFFF);
    }

    // ---- snow ----

    /** Snow lying on a top edge from x to x + w: lumpy white with a shaded bottom and a few drips. */
    public static void snow(DrawContext c, int x, int y, int w) {
        snow(c, x, y, w, 255);
    }

    public static void snow(DrawContext c, int x, int y, int w, int alpha) {
        int inset = 3;
        int white = fade(SNOW, alpha);
        int shade = fade(SNOW_SHADE, alpha);
        for (int i = inset; i < w - inset; i++) {
            int gx = x + i;
            // Height 2 or 3 in short runs, thinner near the ends: one rectangle per column.
            int run = hash(gx / 3) % 3;
            int hgt = i < inset + 2 || i > w - inset - 3 ? 1 : run == 0 ? 3 : 2;
            c.fill(gx, y - hgt + 1, gx + 1, y + 1, white);
            boolean drip = hash(gx * 7 + 3) % 17 == 0 && i > inset + 3 && i < w - inset - 4;
            c.fill(gx, y + 1, gx + 1, y + (drip ? 4 : 2), shade);
            if (drip) {
                px(c, gx, y + 2, white);
            }
        }
    }

    /** Thin snow cap for small things (buttons, notices): 1 to 2 px with a drip now and then. */
    public static void cap(DrawContext c, int x, int y, int w, int alpha) {
        int white = fade(SNOW, alpha);
        int shade = fade(SNOW_SHADE, alpha);
        for (int i = 2; i < w - 2; i++) {
            int gx = x + i;
            boolean tall = hash(gx / 2 + 11) % 3 == 0 && i > 3 && i < w - 4;
            c.fill(gx, y - (tall ? 1 : 0), gx + 1, y + 1, white);
            if (hash(gx * 5 + 1) % 13 == 0 && i > 4 && i < w - 5) {
                c.fill(gx, y + 1, gx + 1, y + 3, shade);
            }
        }
    }

    // ---- garland ----

    /**
     * Fir garland from x1 to x2 at y: a 3 px rope that sags in pixel steps between red bows,
     * with bulbs hanging from it. {@code down}: it hangs under an edge and sags more.
     * The bulbs blink in two groups that take turns.
     */
    public static void garland(DrawContext c, int x1, int x2, int y, boolean down, long now) {
        int span = 44;
        int n = Math.max(1, Math.round((x2 - x1) / (float) span));
        float step = (x2 - x1) / (float) n;
        int sag = down ? 5 : 2;
        boolean animate = ModConfig.get().xmasLights;
        int lit = (int) ((now / BLINK_MS) & 1);
        int bulb = 0;
        for (int s = 0; s < n; s++) {
            int a = Math.round(x1 + s * step);
            int b = Math.round(x1 + (s + 1) * step);
            int[] ys = new int[b - a + 1];
            for (int gx = a; gx <= b; gx++) {
                float t = (gx - a) / (float) Math.max(1, b - a);
                int gy = y + Math.round(sag * 4 * t * (1 - t));
                ys[gx - a] = gy;
                // Rope: dark under, mid body, light needles on top here and there.
                c.fill(gx, gy - 1, gx + 1, gy + 1, ROPE);
                px(c, gx, gy + 1, ROPE_DARK);
                int h = hash(gx * 13 + 5) % 6;
                if (h == 0) {
                    px(c, gx, gy - 2, ROPE_LIGHT);
                } else if (h == 1) {
                    px(c, gx, gy + 2, ROPE_DARK);
                } else if (h == 2) {
                    px(c, gx, gy - 1, ROPE_LIGHT);
                }
            }
            // Three bulbs on each stretch: a quarter, the middle and three quarters along.
            for (int k = 1; k <= 3; k++) {
                int bx = a + (b - a) * k / 4;
                int by = ys[bx - a] + 2;
                boolean on = !animate || (bulb & 1) == lit;
                drawBulb(c, bx - 1, by, BULBS[bulb % BULBS.length], on);
                bulb++;
            }
            bow(c, a, y - 1);
        }
        bow(c, x2, y - 1);
    }

    /** One bulb: a grey cap and a 3x4 glass with a shine; a small halo when lit. */
    private static void drawBulb(DrawContext c, int x, int y, int color, boolean lit) {
        int body = lit ? color : Theme.shade(color, 0.42f);
        if (lit) {
            c.fill(x - 1, y + 1, x + 4, y + 6, Theme.withAlpha(color, 0x40));
        }
        c.fill(x, y, x + 3, y + 1, CAP);
        px(c, x + 1, y, CAP_DARK);
        c.fill(x, y + 1, x + 3, y + 4, body);
        px(c, x + 1, y + 4, body);
        px(c, x, y + 1, lit ? 0xFFFFFFFF : Theme.shade(color, 0.6f));
    }

    /** Red bow: two loops and two tails, 5 px wide, centred on x. */
    private static void bow(DrawContext c, int x, int y) {
        c.fill(x - 2, y - 1, x, y + 1, RED);
        c.fill(x + 1, y - 1, x + 3, y + 1, RED);
        px(c, x, y, RED_DARK);
        px(c, x - 1, y + 1, RED_DARK);
        px(c, x + 1, y + 1, RED_DARK);
        px(c, x - 1, y + 2, RED);
        px(c, x + 1, y + 2, RED);
    }

    // ---- sprites ----

    private static final String[] HOLLY = {
            "..gg.....gg..",
            ".gGGg.r.gGGg.",
            "gGGGgrRrgGGGg",
            ".gGGg.r.gGGg.",
            "..gg.....gg..",
    };

    private static final String[] HOLLY_SMALL = {
            "gg.r.gg",
            "gGrRrGg",
            ".g...g.",
    };

    private static final String[] FLAKE = {
            "...w...",
            ".w.w.w.",
            "..wbw..",
            "wwbWbww",
            "..wbw..",
            ".w.w.w.",
            "...w...",
    };

    /**
     * Santa hat, 20 x 11, outlined in dark red: a rounded crown lit from the left whose tip
     * flops down to the right and ends in a white pompom hanging beside the brim.
     */
    private static final String[] HAT = {
            "......kkkkk.........",
            "....kkLLHHHkkk......",
            "...kLLHHHHHHHdkk....",
            "..kLHHHHHHHHHHddkk..",
            "..kLHHHHHHHHHkkkddk.",
            ".kLHHHHHHHHdk...kdk.",
            ".kLHHHHHHHHdk...kkk.",
            ".kLHHHHHHHHdk..kWWWk",
            "kWWWWWWWWWWWWk.kWWsk",
            "kWWsWWWsWWWsWk..kkk.",
            ".kkkkkkkkkkkk.......",
    };

    private static void sprite(DrawContext c, String[] rows, int x, int y, int alpha) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            int k = 0;
            while (k < row.length()) {
                char ch = row.charAt(k);
                int end = k + 1;
                while (end < row.length() && row.charAt(end) == ch) {
                    end++;
                }
                int col = switch (ch) {
                    case 'g' -> 0xFF1E6B2E;
                    case 'G' -> 0xFF35A04A;
                    case 'r' -> 0xFFB71C1C;
                    case 'R' -> 0xFFFF5252;
                    case 'w' -> 0xFFD5E3F2;
                    case 'W' -> 0xFFFFFFFF;
                    case 'b' -> 0xFFA9CCEB;
                    case 'k' -> 0xFF3A1118;
                    case 'H' -> 0xFFD7263A;
                    case 'L' -> 0xFFF2596A;
                    case 'd' -> 0xFF971628;
                    case 's' -> 0xFFC9D3E2;
                    default -> 0;
                };
                if (col != 0) {
                    c.fill(x + k, y + r, x + end, y + r + 1, fade(col, alpha));
                }
                k = end;
            }
        }
    }

    public static void holly(DrawContext c, int x, int y) {
        sprite(c, HOLLY, x, y, 255);
    }

    public static void hollySmall(DrawContext c, int x, int y, int alpha) {
        sprite(c, HOLLY_SMALL, x, y, alpha);
    }

    public static void flake(DrawContext c, int x, int y) {
        sprite(c, FLAKE, x, y, 255);
    }

    /**
     * Small Santa hat worn on a head drawn at (x, y) with side {@code size}: one hat pixel per
     * 13 px of head; only the bottom of the brim covers the hair, the face stays clear.
     */
    public static void hat(DrawContext c, int x, int y, int size) {
        if (!ModConfig.get().xmasHat) {
            return;
        }
        // Brim (14 hat px) a little wider than the head, snapped to whole screen pixels so it stays crisp.
        double gs = net.minecraft.client.MinecraftClient.getInstance().getWindow().getScaleFactor();
        float k = (float) (Math.max(1, Math.round(size / 13.0 * gs)) / gs);
        var m = c.getMatrices();
        m.push();
        m.translate(x + size / 2f - 7f * k, y - 9 * k, 0);
        m.scale(k, k, 1);
        sprite(c, HAT, 0, 0, 255);
        m.pop();
    }

    /** Red and white diagonal stripes, 2 px high: the mark of the open tab. */
    public static void candy(DrawContext c, int x, int y, int w) {
        for (int i = 0; i < w; i += 2) {
            int col = (i / 2) % 2 == 0 ? RED : WHITE;
            c.fill(x + i, y, Math.min(x + w, x + i + 2), y + 1, col);
            c.fill(x + i + 1, y + 1, Math.min(x + w, x + i + 3), y + 2, col);
        }
    }

    // ---- small pieces for buttons, notices and backgrounds ----

    /** Notice or card: snow on its top edge and a sprig of holly at the top-right corner. */
    public static void card(DrawContext c, int x, int y, int w, int alpha) {
        cap(c, x + 2, y, w - 14, alpha);
        hollySmall(c, x + w - 10, y - 1, alpha);
    }

    /**
     * Faint snowy backdrop behind messages: scattered snowflakes on a fixed grid and a low drift
     * along the bottom. Very light so it never competes with the text.
     */
    public static void backdrop(DrawContext c, int x, int y, int w, int h) {
        int flake = Theme.withAlpha(0xFFFFFFFF, 0x16);
        int cell = 34;
        for (int gy = 0; gy + 8 < h - 10; gy += cell) {
            for (int gx = 0; gx + 8 < w; gx += cell) {
                int v = hash(gx * 31 + gy * 17 + 7);
                if (v % 3 != 0) {
                    continue;
                }
                int fx = x + gx + v % (cell - 8);
                int fy = y + gy + (v >>> 8) % (cell - 8);
                if (v % 2 == 0) {
                    c.fill(fx + 3, fy, fx + 4, fy + 7, flake);
                    c.fill(fx, fy + 3, fx + 3, fy + 4, flake);
                    c.fill(fx + 4, fy + 3, fx + 7, fy + 4, flake);
                    c.fill(fx + 1, fy + 1, fx + 2, fy + 2, flake);
                    c.fill(fx + 5, fy + 1, fx + 6, fy + 2, flake);
                    c.fill(fx + 1, fy + 5, fx + 2, fy + 6, flake);
                    c.fill(fx + 5, fy + 5, fx + 6, fy + 6, flake);
                } else {
                    c.fill(fx + 1, fy, fx + 2, fy + 3, flake);
                    c.fill(fx, fy + 1, fx + 1, fy + 2, flake);
                    c.fill(fx + 2, fy + 1, fx + 3, fy + 2, flake);
                }
            }
        }
        // Drift: a lumpy white band 3 to 6 px high resting on the bottom.
        int drift = Theme.withAlpha(0xFFFFFFFF, 0x12);
        for (int i = 0; i < w; i += 2) {
            int dh = 3 + hash((x + i) / 6) % 4;
            c.fill(x + i, y + h - dh, Math.min(x + w, x + i + 2), y + h, drift);
        }
    }
}
