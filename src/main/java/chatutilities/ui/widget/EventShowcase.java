package chatutilities.ui.widget;

import chatutilities.core.config.ModConfig;
import chatutilities.core.events.EventImages;
import chatutilities.core.events.Events;
import chatutilities.ui.Theme;
import chatutilities.ui.Xmas;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.LongConsumer;

/**
 * The first time the panel opens after an event is approved, the event pops up over it once: the
 * screen dims, confetti falls and a big card with the picture, title, date and host bounces in.
 * "Ver evento" opens it in Eventos; "Cerrar" (or ESC) moves on. Each event shows only once per player.
 */
public final class EventShowcase {
    private static final int[] CONFETTI = {0xFFE5484D, 0xFF2FB36B, 0xFFFFC94C, 0xFFFFFFFF, 0xFF5B9BFF, 0xFFFF7AC6};
    private static final int GOLD = 0xFFFFC94C;
    private static final int PIECES = 46;

    private final List<Events.Event> queue;
    private final LongConsumer open;
    private int index;
    private long shownAt;
    private int[] openBtn = new int[4];
    private int[] closeBtn = new int[4];
    /** The picture on the card, when there is one to enlarge. */
    private int[] pictureBox = new int[4];

    private EventShowcase(List<Events.Event> queue, LongConsumer open) {
        this.queue = queue;
        this.open = open;
        show();
    }

    /** Approved events that have not ended and this player has not been shown yet; null when none. */
    public static EventShowcase due(LongConsumer open) {
        List<Long> seen = ModConfig.get().seenEvents;
        long now = System.currentTimeMillis();
        List<Events.Event> out = new ArrayList<>();
        for (Events.Event e : Events.list()) {
            if (e.status() == 1 && e.at() + 3 * 3_600_000L > now && !seen.contains(e.id())) {
                out.add(e);
            }
        }
        if (out.isEmpty()) {
            return null;
        }
        out.sort(Comparator.comparingLong(Events.Event::at));
        return new EventShowcase(out, open);
    }

    /** Marks the current event as seen as soon as it is on screen, so it never comes back. */
    private void show() {
        shownAt = System.currentTimeMillis();
        ModConfig cfg = ModConfig.get();
        long id = queue.get(index).id();
        if (!cfg.seenEvents.contains(id)) {
            cfg.seenEvents.add(id);
            while (cfg.seenEvents.size() > 200) {
                cfg.seenEvents.remove(0);
            }
            ModConfig.save();
        }
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    private static int hash(int v) {
        v ^= v >>> 16;
        v *= 0x7feb352d;
        v ^= v >>> 15;
        v *= 0x846ca68b;
        v ^= v >>> 16;
        return v & 0x7fffffff;
    }

    public void render(DrawContext c, TextRenderer tr, int mouseX, int mouseY, int sw, int sh) {
        Events.Event e = queue.get(index);
        long now = System.currentTimeMillis();
        long age = now - shownAt;
        var m = c.getMatrices();
        m.push();
        m.translate(0, 0, 700);
        float fade = Math.min(1f, age / 260f);
        c.fill(0, 0, sw, sh, Theme.withAlpha(0xFF05070A, (int) (0xB4 * fade)));
        confetti(c, sw, sh, age);

        int cw = Math.min(400, sw - 30);
        int ch = Math.min(236, sh - 40);
        int cx = (sw - cw) / 2;
        int cy = (sh - ch) / 2 + 6;
        float t = Math.min(1f, age / 420f);
        float k = 0.55f + 0.45f * easeOutBack(t);
        m.push();
        m.translate(sw / 2f, sh / 2f, 0);
        m.scale(k, k, 1);
        m.translate(-sw / 2f, -sh / 2f, 0);
        // Mouse in card space, so hover and clicks match what is drawn while it grows.
        int mx = Math.round((mouseX - sw / 2f) / k + sw / 2f);
        int my = Math.round((mouseY - sh / 2f) / k + sh / 2f);

        // Soft gold glow, then the card.
        Theme.round(c, cx - 4, cy - 4, cw + 8, ch + 8, Theme.R_PANEL + 3, Theme.withAlpha(GOLD, 0x22));
        Theme.round(c, cx + 2, cy + 4, cw, ch, Theme.R_PANEL, Theme.withAlpha(0, 0x70));
        Theme.box(c, cx, cy, cw, ch, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF8), Theme.withAlpha(GOLD, 0xD0));
        Theme.box(c, cx + 3, cy + 3, cw - 6, ch - 6, Theme.R_PANEL - 1, 0, Theme.withAlpha(GOLD, 0x30));
        if (Xmas.on()) {
            Xmas.batch(c, () -> {
                Xmas.snow(c, cx, cy, cw);
                Xmas.holly(c, cx + cw - 15, cy - 2);
                Xmas.garland(c, cx + 10, cx + cw - 10, cy + ch, true, now);
            });
        }

        // Ribbon over the top edge.
        String ribbon = "★ NUEVO EVENTO ★";
        int rw = tr.getWidth(ribbon) + 20;
        int rx = cx + (cw - rw) / 2;
        int ry = cy - 9;
        Theme.round(c, rx + 1, ry + 2, rw, 18, 9, Theme.withAlpha(0, 0x80));
        Theme.box(c, rx, ry, rw, 18, 9, GOLD, Theme.shade(GOLD, 0.6f));
        c.drawText(tr, ribbon, rx + 10, ry + 5, 0xFF2A1A00, false);
        sparkles(c, rx - 14, ry - 6, rw + 28, 30, now);

        // Picture on the left, at its own shape.
        int top = cy + 16;
        int bottom = cy + ch - 34;
        int ph = bottom - top;
        EventImages.Picture p = EventImages.get(e.img());
        int pw = 0;
        pictureBox = new int[4];
        if (!e.img().isEmpty()) {
            float ratio = p != null ? p.w() / (float) p.h() : 0.8f;
            pw = Math.max(60, Math.min(cw * 45 / 100, Math.round(ph * ratio)));
            int px = cx + 10;
            Theme.box(c, px, top, pw, ph, Theme.R_SMALL, Theme.withAlpha(0, 0x70), Theme.withAlpha(GOLD, 0x60));
            if (p != null) {
                float s = Math.min((pw - 2) / (float) p.w(), (ph - 2) / (float) p.h());
                int dw = Math.max(1, Math.round(p.w() * s));
                int dh = Math.max(1, Math.round(p.h() * s));
                c.drawTexture(p.id(), px + (pw - dw) / 2, top + (ph - dh) / 2, dw, dh, 0, 0, p.w(), p.h(), p.w(), p.h());
                pictureBox = new int[]{px, top, pw, ph};
                enlargeHint(c, tr, pictureBox, mx, my);
            } else {
                chatutilities.ui.Art.draw(c, chatutilities.ui.Art.of("cohete"), px + pw / 2 - 8, top + ph / 2 - 8);
            }
            pw += 10;
        }

        // Text on the right.
        int tx = cx + 12 + pw;
        int right = cx + cw - 12;
        int tw = Math.max(40, right - tx);
        int ty = top + 2;
        List<OrderedText> title = tr.wrapLines(Text.literal(e.title()).setStyle(Style.EMPTY.withBold(true)), tw);
        for (int i = 0; i < Math.min(3, title.size()); i++) {
            c.drawText(tr, title.get(i), tx, ty, 0xFFFFFFFF, true);
            ty += 11;
        }
        ty += 3;
        String when = chatutilities.core.events.EventTime.when(e.at()) + " (tu hora)";
        c.drawText(tr, tr.trimToWidth(when, tw), tx, ty, GOLD, false);
        ty += 11;
        String left = e.live(now) ? "● EN VIVO AHORA" : "Empieza " + countdown(e.at() - now);
        c.drawText(tr, left, tx, ty, e.live(now) ? 0xFFFF4D4D : Theme.DIM, false);
        ty += 13;
        PlayerSkinDrawer.draw(c, chatutilities.core.players.PlayerHeads.get(e.by()), tx, ty - 1, 10);
        c.drawText(tr, tr.trimToWidth("por " + e.by(), tw - 14), tx + 14, ty, Theme.TEXT, false);
        ty += 14;
        c.fill(tx, ty, right, ty + 1, Theme.withAlpha(GOLD, 0x40));
        ty += 5;
        if (!e.desc().isEmpty()) {
            List<OrderedText> lines = tr.wrapLines(Text.literal(e.desc()), tw);
            int fit = Math.max(0, (bottom - ty) / 10);
            for (int i = 0; i < Math.min(fit, lines.size()); i++) {
                c.drawText(tr, lines.get(i), tx, ty + i * 10, Theme.MUTED, false);
            }
        }

        // Buttons.
        int by = cy + ch - 26;
        String next = index + 1 < queue.size() ? "Siguiente (" + (index + 1) + "/" + queue.size() + ")" : "Cerrar";
        int bw2 = Math.max(56, tr.getWidth(next) + 16);
        int bw1 = 84;
        closeBtn = new int[]{right - bw2, by, bw2, 18};
        openBtn = new int[]{right - bw2 - 6 - bw1, by, bw1, 18};
        Theme.relief(c, tr, openBtn[0], openBtn[1], openBtn[2], openBtn[3], "Ver evento", Theme.shade(GOLD, 0.85f), in(openBtn, mx, my));
        Theme.relief(c, tr, closeBtn[0], closeBtn[1], closeBtn[2], closeBtn[3], next, Theme.btn("neutral"), in(closeBtn, mx, my));
        m.pop();
        m.pop();
        lastK = k;
        lastSW = sw;
        lastSH = sh;
    }

    private float lastK = 1f;
    private int lastSW;
    private int lastSH;

    /** Falling confetti: fixed pieces with their own speed, sway and colour. */
    private static void confetti(DrawContext c, int sw, int sh, long age) {
        int alpha = (int) (Math.min(1f, age / 300f) * Math.max(0.35f, 1f - age / 9000f) * 255);
        Theme.batch(c, () -> {
            for (int i = 0; i < PIECES; i++) {
                int v = hash(i * 977 + 13);
                float speed = 28 + v % 40;
                float fall = (age / 1000f) * speed + (v >>> 8) % (sh + 40);
                int y = (int) (fall % (sh + 40)) - 20;
                int x = (int) ((v >>> 4) % Math.max(1, sw) + Math.sin(age / 600.0 + i) * 6);
                int col = Theme.withAlpha(CONFETTI[i % CONFETTI.length], alpha);
                boolean flat = ((age / 220 + i) & 1) == 0;
                c.fill(x, y, x + (flat ? 3 : 2), y + (flat ? 2 : 3), col);
            }
        });
    }

    /** A few four-point stars around the ribbon that twinkle in turn. */
    private static void sparkles(DrawContext c, int x, int y, int w, int h, long now) {
        for (int i = 0; i < 6; i++) {
            int v = hash(i * 131 + 7);
            float phase = (float) Math.sin(now / 260.0 + i * 1.7);
            if (phase < 0.2f) {
                continue;
            }
            int sx = x + v % Math.max(1, w);
            int sy = y + (v >>> 9) % Math.max(1, h);
            int col = Theme.withAlpha(0xFFFFF4C0, (int) (phase * 255));
            c.fill(sx, sy - 2, sx + 1, sy + 3, col);
            c.fill(sx - 2, sy, sx + 3, sy + 1, col);
        }
    }

    private static String countdown(long ms) {
        if (ms <= 0) {
            return "ya";
        }
        long min = ms / 60_000L;
        if (min < 60) {
            return "en " + Math.max(1, min) + " min";
        }
        long hours = min / 60;
        if (hours < 24) {
            return "en " + hours + " h";
        }
        long days = hours / 24;
        return days == 1 ? "mañana" : "en " + days + " días";
    }

    /** "Ampliar" over the foot of a picture under the mouse. */
    public static void enlargeHint(DrawContext c, TextRenderer tr, int[] r, int mx, int my) {
        if (!in(r, mx, my)) {
            return;
        }
        String t = "Ampliar";
        int tw = tr.getWidth(t) + 10;
        int tx = r[0] + (r[2] - tw) / 2;
        int ty = r[1] + r[3] - 17;
        Theme.round(c, tx, ty, tw, 13, 6, Theme.withAlpha(0, 0xC0));
        c.drawText(tr, t, tx + 5, ty + 3, 0xFFFFFFFF, false);
    }

    private static boolean in(int[] r, int x, int y) {
        return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
    }

    /** @return false once the showcase is over */
    public boolean click(double mouseX, double mouseY, int button) {
        int mx = (int) Math.round((mouseX - lastSW / 2f) / lastK + lastSW / 2f);
        int my = (int) Math.round((mouseY - lastSH / 2f) / lastK + lastSH / 2f);
        if (button != 0) {
            return true;
        }
        if (in(openBtn, mx, my)) {
            // The rest are in the Eventos list too: count them as seen.
            ModConfig cfg = ModConfig.get();
            for (Events.Event e : queue) {
                if (!cfg.seenEvents.contains(e.id())) {
                    cfg.seenEvents.add(e.id());
                }
            }
            ModConfig.save();
            open.accept(queue.get(index).id());
            return false;
        }
        if (in(closeBtn, mx, my)) {
            return next();
        }
        if (in(pictureBox, mx, my)) {
            var mc = net.minecraft.client.MinecraftClient.getInstance();
            Events.Event e = queue.get(index);
            mc.setScreen(new chatutilities.ui.ImageViewScreen(mc.currentScreen, e.img(), e.title()));
        }
        return true;
    }

    /** ESC or "Cerrar": the next new event, or the end. */
    public boolean next() {
        if (index + 1 < queue.size()) {
            index++;
            show();
            return true;
        }
        return false;
    }
}
