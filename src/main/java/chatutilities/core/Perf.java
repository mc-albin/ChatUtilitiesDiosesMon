package chatutilities.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cheap timers around the mod's own per-frame and per-tick work. Every 30 seconds of play it writes
 * one line to latest.log with the average time each part took, so a lag report can show whether the
 * mod is the cause (a frame at 60 FPS has about 16.7 ms in all).
 */
public final class Perf {
    private static final Logger LOG = LoggerFactory.getLogger("ChatUtilitiesDiosesMon/perf");
    private static final long PERIOD = 30_000_000_000L;

    public enum Part { HUD, LEGENDS, PARTY, PANEL, TICK }

    private static final long[] total = new long[Part.values().length];
    private static final long[] worst = new long[Part.values().length];
    private static final int[] count = new int[Part.values().length];
    private static long frames;
    private static long since = System.nanoTime();

    private Perf() {
    }

    public static long start() {
        return System.nanoTime();
    }

    public static void end(Part p, long t0) {
        long d = System.nanoTime() - t0;
        int i = p.ordinal();
        total[i] += d;
        count[i]++;
        if (d > worst[i]) {
            worst[i] = d;
        }
    }

    /** Called once per frame from the HUD callback; writes the report when the period is over. */
    public static void frame() {
        frames++;
        long now = System.nanoTime();
        if (now - since < PERIOD) {
            return;
        }
        double secs = (now - since) / 1e9;
        StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "%.0f FPS", frames / secs));
        for (Part p : Part.values()) {
            int i = p.ordinal();
            if (count[i] > 0) {
                sb.append(String.format(java.util.Locale.ROOT, " | %s %.3f ms avg, %.2f ms max",
                        p.name().toLowerCase(java.util.Locale.ROOT), total[i] / 1e6 / count[i], worst[i] / 1e6));
            }
            total[i] = 0;
            worst[i] = 0;
            count[i] = 0;
        }
        LOG.info(sb.toString());
        frames = 0;
        since = now;
    }
}
