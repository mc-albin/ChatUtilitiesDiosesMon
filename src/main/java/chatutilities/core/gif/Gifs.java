package chatutilities.core.gif;

import chatutilities.core.config.ModConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * GIFs shown in the chat. Reading, downloading and decoding happen on low-priority background
 * threads, and the files are kept in {@link GifStore}.
 *
 * <ul>
 *   <li>Only what is being drawn asks for its pictures; measuring a conversation never does.</li>
 *   <li>Each GIF has one small texture, updated only when its picture changes, and only while it
 *       is drawn: nothing is uploaded all at once.</li>
 *   <li>Memory is bounded by {@link #MEMORY}; what was drawn in the last seconds is never freed.</li>
 *   <li>A failed connection is tried again; a link that is not a GIF is not asked for again.</li>
 * </ul>
 */
public final class Gifs {
    /** Longest side of a GIF in the chat, in pixels. */
    public static final int SIDE = 120;
    /** Decoded pictures kept in memory, in bytes. */
    private static final long MEMORY = 48L * 1024 * 1024;
    /** Not freed while it was drawn this recently. */
    private static final long IN_USE_MS = 3_000L;
    /** Links waiting at most; the ones on screen ask again on a later frame. */
    private static final int QUEUE = 32;
    /** Downloads started before opening the chat, at most, each minute (a flood does nothing more). */
    private static final int AHEAD_PER_MINUTE = 20;
    private static final long[] RETRY_MS = {5_000L, 20_000L, 60_000L};

    public enum State { LOADING, READY, FAILED }

    /** One GIF: its state and, once there is something to show, its pictures and timing. */
    public static final class Gif {
        private State state = State.LOADING;
        private String error = "";
        private final boolean still;
        private boolean busy;
        private boolean full;
        private long used;
        private long retryAt;
        private int tries;
        private int w;
        private int h;
        /** Pictures in the texture's own colour order (ABGR). */
        private List<int[]> frames;
        private int[] delays;
        private int loop;
        private Identifier id;
        private NativeImageBackedTexture tex;
        private int shown = -1;

        private Gif(boolean still) {
            this.still = still;
        }

        public State state() {
            return state;
        }

        public String error() {
            return error;
        }

        public int width() {
            return w;
        }

        public int height() {
            return h;
        }

        private int index(long now) {
            if (frames.size() == 1 || loop <= 0) {
                return 0;
            }
            long t = now % loop;
            for (int i = 0; i < delays.length; i++) {
                t -= delays[i];
                if (t < 0) {
                    return i;
                }
            }
            return frames.size() - 1;
        }

        /** The texture with the picture to show now (render thread), or null. */
        public Identifier frame(long now) {
            if (frames == null) {
                return null;
            }
            int i = index(now);
            if (tex == null) {
                tex = new NativeImageBackedTexture(new NativeImage(w, h, false));
                id = Identifier.of("chatutilitiesdiosesmon", "gif/" + next++);
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, tex);
                shown = -1;
            }
            if (i != shown) {
                NativeImage img = tex.getImage();
                if (img == null) {
                    return null;
                }
                int[] px = frames.get(i);
                for (int y = 0, k = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        img.setColor(x, y, px[k++]);
                    }
                }
                tex.upload();
                shown = i;
            }
            return id;
        }

        private long bytes() {
            return frames == null ? 0 : (long) w * h * 4 * frames.size();
        }

        private void free() {
            if (id != null) {
                MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
            }
            id = null;
            tex = null;
            frames = null;
        }
    }

    private static final Map<String, Gif> MOVING = new HashMap<>();
    private static final Map<String, Gif> STILLS = new HashMap<>();
    /** Size in the chat of every GIF seen, so a conversation is measured without loading any. */
    private static final Map<String, int[]> SIZES = new HashMap<>();
    /** Links whose size was looked up on disk already. */
    private static final Set<String> MEASURED = new HashSet<>();
    /** Links being downloaded, so two requests share one download. */
    private static final Set<String> DOWNLOADING = new HashSet<>();
    /** Last in, first out: what is on screen now goes before what was scrolled past. */
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS,
            new LinkedBlockingDeque<>() {
                @Override
                public boolean offer(Runnable r) {
                    return offerFirst(r);
                }
            }, r -> {
                Thread t = new Thread(r, "ChatUtilities-GIF");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });

    static {
        IO.allowCoreThreadTimeOut(true);
    }

    private static final GifFetcher FETCHER = new GifFetcher();
    private static GifStore store;
    private static int next;
    private static long version;
    private static long aheadSince;
    private static int ahead;

    private Gifs() {
    }

    /** Links the player clicked to load (with "Cargar al tocar" on). */
    private static final Set<String> TAPPED = new HashSet<>();

    public static synchronized boolean tapped(String url) {
        return TAPPED.contains(url);
    }

    public static synchronized void tap(String url) {
        if (url != null && TAPPED.add(url)) {
            version++;
        }
    }

    /** Changes when a GIF's size becomes known, so the lists measure again. */
    public static synchronized long version() {
        return version;
    }

    private static synchronized GifStore store() {
        if (store == null) {
            store = new GifStore(ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("gifs"), GifStore.LIMIT);
        }
        return store;
    }

    /** Width and height in the chat, or null while not known. Never downloads. */
    public static synchronized int[] size(String url) {
        int[] s = SIZES.get(url);
        if (s == null && GifLinks.isCanonical(url) && MEASURED.add(url)) {
            GifStore st = store();
            IO.execute(() -> learn(url, st.size(url)));
        }
        return s;
    }

    private static void learn(String url, int[] real) {
        if (real == null) {
            return;
        }
        synchronized (Gifs.class) {
            if (SIZES.put(url, GifDecoder.fit(real[0], real[1], SIDE)) == null) {
                version++;
            }
        }
    }

    /** Downloads a GIF that just arrived, so it is ready when the chat is opened. */
    public static synchronized void ahead(String url) {
        ModConfig cfg = ModConfig.get();
        if (!cfg.gifShow || cfg.gifTap || !GifLinks.isCanonical(url)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - aheadSince > 60_000L) {
            aheadSince = now;
            ahead = 0;
        }
        if (ahead >= AHEAD_PER_MINUTE || IO.getQueue().size() >= QUEUE) {
            return;
        }
        ahead++;
        IO.execute(() -> {
            try {
                data(url);
            } catch (GifFetcher.Failure e) {
                // Asked again when it is shown.
            }
        });
    }

    /** The GIF of a canonical link, for drawing it now; null for a link not allowed. */
    public static Gif get(String url) {
        return get(url, MOVING, false);
    }

    /** Only its first picture, for lists of thumbnails. */
    public static Gif still(String url) {
        return get(url, STILLS, true);
    }

    private static synchronized Gif get(String url, Map<String, Gif> in, boolean still) {
        if (!GifLinks.isCanonical(url)) {
            return null;
        }
        long now = System.currentTimeMillis();
        Gif g = in.get(url);
        if (g == null) {
            g = new Gif(still);
            in.put(url, g);
        }
        g.used = now;
        if (!g.busy && !g.full && g.state != State.FAILED && now >= g.retryAt && IO.getQueue().size() < QUEUE) {
            g.busy = true;
            Gif target = g;
            IO.execute(() -> load(url, target));
        }
        return g;
    }

    /** The file of a link: from this computer, or downloaded and kept. */
    private static byte[] data(String url) throws GifFetcher.Failure {
        GifStore st = store();
        byte[] b = st.read(url);
        if (b == null) {
            synchronized (DOWNLOADING) {
                boolean waited = false;
                long until = System.currentTimeMillis() + 40_000L;
                while (DOWNLOADING.contains(url)) {
                    long left = until - System.currentTimeMillis();
                    if (left <= 0) {
                        throw new GifFetcher.Failure("No se pudo descargar", true);
                    }
                    try {
                        DOWNLOADING.wait(left);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new GifFetcher.Failure("Cancelado", true);
                    }
                    waited = true;
                }
                b = waited ? st.read(url) : null;
                if (b == null) {
                    DOWNLOADING.add(url);
                }
            }
            if (b == null) {
                try {
                    b = FETCHER.fetch(url);
                    st.write(url, b);
                } finally {
                    synchronized (DOWNLOADING) {
                        DOWNLOADING.remove(url);
                        DOWNLOADING.notifyAll();
                    }
                }
            }
        }
        learn(url, GifDecoder.size(b));
        return b;
    }

    private static void load(String url, Gif g) {
        String error;
        boolean again = false;
        try {
            byte[] data = data(url);
            GifDecoder.Frames first = GifDecoder.first(data, SIDE);
            if (first != null) {
                show(g, first, g.still);
                if (g.still) {
                    return;
                }
                GifDecoder.Frames all = GifDecoder.decode(data, SIDE);
                if (all != null) {
                    show(g, all, true);
                    return;
                }
            }
            error = "GIF da\u00f1ado";
        } catch (GifFetcher.Failure e) {
            error = e.getMessage();
            again = e.again;
        } catch (Throwable t) {
            // Even an out-of-memory only loses this GIF.
            error = "GIF no disponible";
        }
        synchronized (Gifs.class) {
            g.busy = false;
            if (again && g.tries < RETRY_MS.length) {
                g.retryAt = System.currentTimeMillis() + RETRY_MS[g.tries++];
            } else {
                g.error = error;
                g.state = State.FAILED;
            }
        }
    }

    /** Hands decoded pictures to the game thread. */
    private static void show(Gif g, GifDecoder.Frames f, boolean last) {
        for (int[] px : f.argb()) {
            for (int i = 0; i < px.length; i++) {
                int argb = px[i];
                px[i] = (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16);
            }
        }
        MinecraftClient.getInstance().execute(() -> {
            synchronized (Gifs.class) {
                g.w = f.width();
                g.h = f.height();
                g.frames = f.argb();
                g.delays = f.delaysMs();
                int sum = 0;
                for (int d : g.delays) {
                    sum += d;
                }
                g.loop = sum;
                g.shown = -1;
                g.state = State.READY;
                if (last) {
                    g.full = true;
                    g.busy = false;
                    trim();
                }
            }
        });
    }

    /** Frees the GIFs not drawn for longest until the rest fits in {@link #MEMORY}. */
    private static void trim() {
        long now = System.currentTimeMillis();
        while (true) {
            long sum = 0;
            Map<String, Gif> from = null;
            String oldest = null;
            long used = now - IN_USE_MS;
            for (Map<String, Gif> m : List.of(MOVING, STILLS)) {
                for (Iterator<Map.Entry<String, Gif>> it = m.entrySet().iterator(); it.hasNext(); ) {
                    Map.Entry<String, Gif> e = it.next();
                    Gif g = e.getValue();
                    sum += g.bytes();
                    if (!g.busy && g.frames != null && g.used < used) {
                        used = g.used;
                        from = m;
                        oldest = e.getKey();
                    }
                }
            }
            if (sum <= MEMORY || oldest == null) {
                return;
            }
            from.remove(oldest).free();
        }
    }
}
