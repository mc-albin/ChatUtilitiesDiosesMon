package chatutilities.core.gif;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GIFs shown in the chat: downloaded one at a time on a background thread, decoded with
 * {@link GifDecoder}, and kept as textures for the newest {@link #KEEP} only (older ones are freed).
 * A failed link is remembered for the session and never asked again.
 */
public final class Gifs {
    /** Longest side of a GIF in the chat, in pixels. */
    public static final int SIDE = 120;
    private static final int KEEP = 12;
    /** Links waiting at most; more are dropped until the queue empties (a flood cannot pile up). */
    private static final int QUEUE = 8;

    public enum State { LOADING, READY, FAILED }

    /** One GIF: its state, and once ready its frame textures and timing. */
    public static final class Gif {
        volatile State state = State.LOADING;
        volatile String error = "";
        int w;
        int h;
        Identifier[] frames;
        int[] delays;
        int loop;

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

        /** The frame to show now. */
        public Identifier frame(long now) {
            if (frames == null || frames.length == 0) {
                return null;
            }
            if (frames.length == 1 || loop <= 0) {
                return frames[0];
            }
            long t = now % loop;
            for (int i = 0; i < delays.length; i++) {
                t -= delays[i];
                if (t < 0) {
                    return frames[i];
                }
            }
            return frames[frames.length - 1];
        }
    }

    private static final Map<String, Gif> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static final java.util.Set<String> FAILED = new java.util.HashSet<>();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ChatUtilities-GIF");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static int queued;
    private static int next;
    private static long version;

    private Gifs() {
    }

    /** Links the player clicked to load (with "Cargar al tocar" on). */
    private static final java.util.Set<String> TAPPED = new java.util.HashSet<>();

    public static synchronized boolean tapped(String url) {
        return TAPPED.contains(url);
    }

    public static synchronized void tap(String url) {
        if (url != null && TAPPED.add(url)) {
            version++;
        }
    }

    /** Changes when a GIF finishes loading, so the lists measure again. */
    public static synchronized long version() {
        return version;
    }

    /** The GIF of a canonical link, starting its download when needed; null for a link not allowed. */
    public static synchronized Gif get(String url) {
        if (!GifLinks.isCanonical(url)) {
            return null;
        }
        Gif g = CACHE.get(url);
        if (g != null) {
            return g;
        }
        g = new Gif();
        if (FAILED.contains(url)) {
            g.state = State.FAILED;
            g.error = "GIF no disponible";
            return g;
        }
        if (queued >= QUEUE) {
            // Too many at once: shown as loading, asked again on a later frame.
            return g;
        }
        CACHE.put(url, g);
        queued++;
        Gif target = g;
        IO.execute(() -> load(url, target));
        trim();
        return g;
    }

    private static void load(String url, Gif g) {
        GifDecoder.Frames f = null;
        String error = "";
        try {
            byte[] data = new GifFetcher().fetch(url);
            f = GifDecoder.decode(data, SIDE);
            if (f == null) {
                error = "GIF dañado";
            }
        } catch (GifFetcher.Failure e) {
            error = e.getMessage();
        } catch (Throwable t) {
            // Even an out-of-memory only loses this GIF.
            error = "GIF no disponible";
        }
        GifDecoder.Frames frames = f;
        String err = error;
        MinecraftClient.getInstance().execute(() -> {
            synchronized (Gifs.class) {
                queued = Math.max(0, queued - 1);
                if (frames == null) {
                    FAILED.add(url);
                    g.error = err;
                    g.state = State.FAILED;
                } else {
                    upload(g, frames);
                }
                version++;
            }
        });
    }

    /** Makes one texture per frame (render thread). */
    private static void upload(Gif g, GifDecoder.Frames f) {
        var tm = MinecraftClient.getInstance().getTextureManager();
        List<Identifier> ids = new ArrayList<>();
        int base = next++;
        try {
            for (int i = 0; i < f.argb().size(); i++) {
                int[] px = f.argb().get(i);
                NativeImage img = new NativeImage(f.width(), f.height(), false);
                for (int y = 0; y < f.height(); y++) {
                    for (int x = 0; x < f.width(); x++) {
                        int argb = px[y * f.width() + x];
                        // NativeImage stores ABGR.
                        img.setColor(x, y, (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16));
                    }
                }
                Identifier id = Identifier.of("chatutilitiesdiosesmon", "gif/" + base + "/" + i);
                tm.registerTexture(id, new NativeImageBackedTexture(img));
                ids.add(id);
            }
        } catch (RuntimeException e) {
            for (Identifier id : ids) {
                tm.destroyTexture(id);
            }
            g.error = "GIF no disponible";
            g.state = State.FAILED;
            return;
        }
        g.w = f.width();
        g.h = f.height();
        g.frames = ids.toArray(new Identifier[0]);
        g.delays = f.delaysMs();
        int sum = 0;
        for (int d : g.delays) {
            sum += d;
        }
        g.loop = sum;
        g.state = State.READY;
    }

    /** Frees the oldest GIFs beyond KEEP. */
    private static void trim() {
        var it = CACHE.entrySet().iterator();
        while (CACHE.size() > KEEP && it.hasNext()) {
            Gif old = it.next().getValue();
            if (old.state == State.LOADING) {
                continue;
            }
            it.remove();
            free(old);
        }
    }

    private static void free(Gif g) {
        if (g.frames == null) {
            return;
        }
        var tm = MinecraftClient.getInstance().getTextureManager();
        for (Identifier id : g.frames) {
            tm.destroyTexture(id);
        }
        g.frames = null;
    }
}
