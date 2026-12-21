package chatutilities.core.gif;

import java.util.ArrayList;
import java.util.List;

/**
 * Small GIF decoder written for the chat, so every limit is under the mod's control: a broken or
 * hostile file can only make it give up, never use lots of memory or time.
 *
 * <ul>
 *   <li>The canvas is at most {@link #MAX_SIDE} pixels a side and each frame is clipped to it.</li>
 *   <li>At most {@link #MAX_FRAMES} frames are read, and at most {@link #MAX_WORK} pixels in total.</li>
 *   <li>The LZW data is checked code by code; a code that does not fit stops that frame.</li>
 *   <li>The result is scaled down to {@code maxSide} and kept under {@link #MAX_BYTES} in all,
 *       dropping frames evenly (their time goes to the frame before) when needed.</li>
 * </ul>
 */
public final class GifDecoder {
    public static final int MAX_SIDE = 1024;
    public static final int MAX_FRAMES = 150;
    public static final long MAX_WORK = 40_000_000L;
    /** Memory the decoded frames of one GIF may take (ARGB, 4 bytes a pixel). */
    public static final long MAX_BYTES = 3L * 1024 * 1024;

    /** Decoded frames, already scaled: ARGB pixels, row by row, and how long each one shows. */
    public record Frames(int width, int height, List<int[]> argb, int[] delaysMs) {
    }

    private GifDecoder() {
    }

    /** Decodes a GIF, or returns null when it is not a valid GIF within the limits. */
    public static Frames decode(byte[] data, int maxSide) {
        return decode(data, maxSide, MAX_FRAMES);
    }

    /** The first picture only: quick, for thumbnails and to show something before the rest is ready. */
    public static Frames first(byte[] data, int maxSide) {
        return decode(data, maxSide, 1);
    }

    /** Width and height the header says, or null when it is not a GIF within the limits. */
    public static int[] size(byte[] head) {
        if (!GifFetcher.looksLikeGif(head) || head.length < 10) {
            return null;
        }
        int w = head[6] & 0xFF | (head[7] & 0xFF) << 8;
        int h = head[8] & 0xFF | (head[9] & 0xFF) << 8;
        return w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE ? null : new int[]{w, h};
    }

    /** Size of a picture of w x h once its longest side is at most {@code maxSide}. */
    public static int[] fit(int w, int h, int maxSide) {
        float scale = Math.min(1f, (float) maxSide / Math.max(w, h));
        return new int[]{Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale))};
    }

    private static Frames decode(byte[] data, int maxSide, int maxFrames) {
        try {
            return new Reader(data).read(Math.max(16, maxSide), maxFrames);
        } catch (RuntimeException e) {
            // Any malformed file ends here (bad index, truncated data...).
            return null;
        }
    }

    private static final class Reader {
        private final byte[] d;
        private int p;

        Reader(byte[] data) {
            d = data;
        }

        private int u8() {
            if (p >= d.length) {
                throw new IllegalStateException("eof");
            }
            return d[p++] & 0xFF;
        }

        private int u16() {
            int lo = u8();
            return lo | u8() << 8;
        }

        private int[] palette(int size) {
            int[] pal = new int[size];
            for (int i = 0; i < size; i++) {
                int r = u8();
                int g = u8();
                int b = u8();
                pal[i] = 0xFF000000 | r << 16 | g << 8 | b;
            }
            return pal;
        }

        /** Skips data sub-blocks up to the 0 terminator. */
        private void skipBlocks() {
            int n;
            while ((n = u8()) != 0) {
                if (p + n > d.length) {
                    throw new IllegalStateException("eof");
                }
                p += n;
            }
        }

        /** Joins the image's data sub-blocks. */
        private byte[] blocks() {
            int start = p;
            int total = 0;
            int n;
            while ((n = u8()) != 0) {
                if (p + n > d.length) {
                    throw new IllegalStateException("eof");
                }
                p += n;
                total += n;
            }
            byte[] out = new byte[total];
            int q = start;
            int o = 0;
            while ((n = d[q++] & 0xFF) != 0) {
                System.arraycopy(d, q, out, o, n);
                q += n;
                o += n;
            }
            return out;
        }

        Frames read(int maxSide, int maxFrames) {
            if (d.length < 13 || d[0] != 'G' || d[1] != 'I' || d[2] != 'F' || d[3] != '8'
                    || d[4] != '7' && d[4] != '9' || d[5] != 'a') {
                return null;
            }
            p = 6;
            int w = u16();
            int h = u16();
            int packed = u8();
            u8(); // background colour: frames start transparent instead
            u8(); // aspect ratio
            if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE) {
                return null;
            }
            int[] global = (packed & 0x80) != 0 ? palette(2 << (packed & 7)) : null;
            // Each frame is scaled down as soon as it is drawn, so only small copies are kept.
            int[] fit = fit(w, h, maxSide);
            int tw = fit[0];
            int th = fit[1];
            int[] canvas = new int[w * h];
            int[] saved = null;
            List<int[]> frames = new ArrayList<>();
            List<Integer> delays = new ArrayList<>();
            int delay = 0;
            int transparent = -1;
            int disposal = 0;
            // What the previous frame asked to be done with its area before the next one.
            int prevDisposal = 0;
            int[] prevRect = null;
            long work = 0;
            loop:
            while (p < d.length && frames.size() < maxFrames) {
                int b = u8();
                switch (b) {
                    case 0x21 -> {
                        int label = u8();
                        if (label == 0xF9) {
                            int size = u8();
                            if (size < 4) {
                                return null;
                            }
                            int gp = u8();
                            delay = u16();
                            int ti = u8();
                            p += size - 4;
                            skipBlocks();
                            disposal = gp >> 2 & 7;
                            transparent = (gp & 1) != 0 ? ti : -1;
                        } else {
                            skipBlocks();
                        }
                    }
                    case 0x2C -> {
                        int fx = u16();
                        int fy = u16();
                        int fw = u16();
                        int fh = u16();
                        int ip = u8();
                        int[] pal = (ip & 0x80) != 0 ? palette(2 << (ip & 7)) : global;
                        boolean interlaced = (ip & 0x40) != 0;
                        int min = u8();
                        byte[] lzw = blocks();
                        if (pal == null || min < 1 || min > 11 || fw < 1 || fh < 1 || fw > MAX_SIDE || fh > MAX_SIDE) {
                            // A frame without colours or with impossible sizes: skipped.
                            delay = 0;
                            transparent = -1;
                            disposal = 0;
                            continue;
                        }
                        work += (long) w * h + (long) fw * fh;
                        if (work > MAX_WORK) {
                            break loop;
                        }
                        // Undo the previous frame as it asked.
                        if (prevDisposal == 2 && prevRect != null) {
                            clear(canvas, w, h, prevRect);
                        } else if (prevDisposal == 3 && saved != null) {
                            System.arraycopy(saved, 0, canvas, 0, canvas.length);
                        }
                        if (disposal == 3) {
                            saved = canvas.clone();
                        }
                        byte[] idx = lzw(lzw, min, fw * fh);
                        paint(canvas, w, h, idx, fx, fy, fw, fh, pal, transparent, interlaced);
                        frames.add(scale(canvas, w, h, tw, th));
                        delays.add(delay < 2 ? 100 : delay * 10);
                        prevDisposal = disposal;
                        prevRect = new int[]{fx, fy, fw, fh};
                        delay = 0;
                        transparent = -1;
                        disposal = 0;
                    }
                    case 0x3B -> {
                        break loop;
                    }
                    default -> {
                        // Not a GIF block: whatever came before is kept.
                        break loop;
                    }
                }
            }
            if (frames.isEmpty()) {
                return null;
            }
            return shrink(tw, th, frames, delays);
        }
    }

    private static void clear(int[] canvas, int w, int h, int[] r) {
        int x0 = Math.max(0, r[0]);
        int y0 = Math.max(0, r[1]);
        int x1 = Math.min(w, r[0] + r[2]);
        int y1 = Math.min(h, r[1] + r[3]);
        for (int y = y0; y < y1; y++) {
            java.util.Arrays.fill(canvas, y * w + x0, y * w + Math.max(x0, x1), 0);
        }
    }

    private static void paint(int[] canvas, int w, int h, byte[] idx, int fx, int fy, int fw, int fh,
                              int[] pal, int transparent, boolean interlaced) {
        int[] rows = interlaced ? interlaceOrder(fh) : null;
        for (int i = 0; i < fh; i++) {
            int row = rows == null ? i : rows[i];
            int cy = fy + row;
            if (cy < 0 || cy >= h) {
                continue;
            }
            for (int x = 0; x < fw; x++) {
                int cx = fx + x;
                if (cx < 0 || cx >= w) {
                    continue;
                }
                int k = idx[i * fw + x] & 0xFF;
                if (k == transparent || k >= pal.length) {
                    continue;
                }
                canvas[cy * w + cx] = pal[k];
            }
        }
    }

    /** Row of the image that each stored row is, for interlaced frames (passes 8, 8+4, 4+2, 2+1). */
    private static int[] interlaceOrder(int h) {
        int[] out = new int[h];
        int i = 0;
        int[][] passes = {{0, 8}, {4, 8}, {2, 4}, {1, 2}};
        for (int[] pass : passes) {
            for (int r = pass[0]; r < h && i < h; r += pass[1]) {
                out[i++] = r;
            }
        }
        return out;
    }

    /** LZW decoding with every code checked; missing pixels stay index 0 of the transparent test. */
    static byte[] lzw(byte[] in, int min, int pixels) {
        byte[] out = new byte[pixels];
        int clear = 1 << min;
        int eoi = clear + 1;
        int size = min + 1;
        int next = clear + 2;
        short[] prefix = new short[4096];
        byte[] suffix = new byte[4096];
        byte[] stack = new byte[4097];
        for (int i = 0; i < clear && i < 4096; i++) {
            suffix[i] = (byte) i;
        }
        int o = 0;
        int old = -1;
        int first = 0;
        int bits = 0;
        int acc = 0;
        int ip = 0;
        while (o < pixels) {
            while (bits < size) {
                if (ip >= in.length) {
                    return out;
                }
                acc |= (in[ip++] & 0xFF) << bits;
                bits += 8;
            }
            int code = acc & (1 << size) - 1;
            acc >>>= size;
            bits -= size;
            if (code == clear) {
                size = min + 1;
                next = clear + 2;
                old = -1;
                continue;
            }
            if (code == eoi) {
                break;
            }
            if (old == -1) {
                if (code > clear) {
                    break;
                }
                out[o++] = (byte) code;
                old = code;
                first = code;
                continue;
            }
            int in0 = code;
            int sp = 0;
            if (code >= next) {
                if (code > next) {
                    // A code from nowhere: the data is broken.
                    break;
                }
                stack[sp++] = (byte) first;
                code = old;
            }
            while (code > eoi) {
                if (sp >= 4096 || code >= next) {
                    return out;
                }
                stack[sp++] = suffix[code];
                code = prefix[code];
            }
            if (code >= clear) {
                break;
            }
            first = code;
            stack[sp++] = (byte) first;
            if (next < 4096) {
                prefix[next] = (short) old;
                suffix[next] = (byte) first;
                next++;
                if (next == 1 << size && size < 12) {
                    size++;
                }
            }
            old = in0;
            while (sp > 0 && o < pixels) {
                out[o++] = stack[--sp];
            }
        }
        return out;
    }

    /** Drops frames evenly (already scaled to tw x th) to stay under MAX_BYTES. */
    private static Frames shrink(int tw, int th, List<int[]> frames, List<Integer> delays) {
        long per = (long) tw * th * 4;
        int keep = (int) Math.max(1, Math.min(frames.size(), MAX_BYTES / per));
        List<int[]> out = new ArrayList<>(keep);
        int[] outDelays = new int[keep];
        for (int k = 0; k < keep; k++) {
            int from = (int) ((long) k * frames.size() / keep);
            int to = (int) ((long) (k + 1) * frames.size() / keep);
            int sum = 0;
            for (int i = from; i < to; i++) {
                sum += delays.get(i);
            }
            outDelays[k] = Math.max(20, Math.min(10_000, sum));
            out.add(frames.get(from));
        }
        return new Frames(tw, th, out, outDelays);
    }

    private static int[] scale(int[] src, int w, int h, int tw, int th) {
        if (tw == w && th == h) {
            return src.clone();
        }
        int[] dst = new int[tw * th];
        for (int y = 0; y < th; y++) {
            int sy = Math.min(h - 1, (int) ((long) y * h / th));
            for (int x = 0; x < tw; x++) {
                int sx = Math.min(w - 1, (int) ((long) x * w / tw));
                dst[y * tw + x] = src[sy * w + sx];
            }
        }
        return dst;
    }
}
