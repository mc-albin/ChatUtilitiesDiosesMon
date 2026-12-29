package chatutilities.core.events;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pictures of events, downloaded only for approved events (and, for the admin, the ones to
 * review). At most 8 MB, PNG or JPG, scaled down to 640 px on its longest side, kept for the session.
 * The one opened in full comes in a bigger version (2560 px) that is freed when it is closed.
 */
public final class EventImages {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("ChatUtilities-Eventos");
    private static final int MAX_BYTES = 8 << 20;
    private static final int MAX_SIDE = 640;
    private static final int LARGE_SIDE = 2560;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** A loaded picture: its texture and size. */
    public record Picture(Identifier id, int w, int h) {
    }

    private static final Map<String, Picture> DONE = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> BUSY = new ConcurrentHashMap<>();
    /** Why a picture did not load, shown on its card; tried again after a minute, 3 times at most. */
    private static final Map<String, String> ERROR = new ConcurrentHashMap<>();
    private static final Map<String, long[]> RETRY = new ConcurrentHashMap<>();
    private static final long RETRY_MS = 60_000;
    private static int next;

    private EventImages() {
    }

    /** The picture, or null while it loads (or when it failed). */
    public static Picture get(String url) {
        if (url == null || !url.startsWith("https://")) {
            return null;
        }
        Picture p = DONE.get(url);
        long[] r = RETRY.get(url);
        if (p == null && r != null && r[1] < 3 && System.currentTimeMillis() - r[0] > RETRY_MS && !BUSY.containsKey(url)) {
            RETRY.put(url, new long[]{System.currentTimeMillis(), r[1]});
            BUSY.put(url, true);
            Thread t = new Thread(() -> load(url), "ChatUtilities-Evento");
            t.setDaemon(true);
            t.start();
        } else if (p == null && r == null && BUSY.putIfAbsent(url, true) == null) {
            Thread t = new Thread(() -> load(url), "ChatUtilities-Evento");
            t.setDaemon(true);
            t.start();
        }
        return p;
    }

    /** Why the picture of this link failed, or null. */
    public static String error(String url) {
        return url == null ? null : ERROR.get(url);
    }

    private static void fail(String url, String why, String detail) {
        ERROR.put(url, why);
        long[] r = RETRY.get(url);
        RETRY.put(url, new long[]{System.currentTimeMillis(), r == null ? 1 : r[1] + 1});
        BUSY.remove(url);
        LOG.info("Imagen de evento no cargada ({}): {}", detail, url);
    }

    /** Discord's media server sends WebP unless asked; Java only reads PNG, JPG and GIF. */
    static String fetchUrl(String url) {
        if (url.startsWith("https://media.discordapp.net/")) {
            String u = url.replaceAll("([?&])format=[A-Za-z]+", "$1format=png");
            return u.contains("format=") ? u : u + (u.contains("?") ? "&" : "?") + "format=png";
        }
        return url;
    }

    /** Why a picture could not be read: what the player is told, and the detail for the log. */
    private static final class Failure extends Exception {
        final String why;

        Failure(String why, String detail) {
            super(detail);
            this.why = why;
        }
    }

    private static BufferedImage download(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(fetchUrl(url))).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Mozilla/5.0 ChatUtilities")
                .header("Accept", "image/png,image/jpeg,image/gif;q=0.9,*/*;q=0.5").GET().build();
        HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) {
            res.body().close();
            boolean gone = res.statusCode() == 404 || res.statusCode() == 403 || res.statusCode() == 410;
            boolean discord = url.contains("discordapp.");
            throw new Failure(gone ? (discord ? "El enlace de Discord caduc\u00f3" : "La imagen ya no existe")
                    : "No se pudo cargar la imagen", "HTTP " + res.statusCode());
        }
        String type = res.headers().firstValue("content-type").orElse("");
        byte[] data;
        try (InputStream in = res.body()) {
            data = in.readNBytes(MAX_BYTES + 1);
        }
        if (data.length > MAX_BYTES) {
            throw new Failure("La imagen pesa m\u00e1s de 8 MB", "grande");
        }
        BufferedImage src = javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
        if (src == null) {
            throw new Failure(type.contains("html") ? "El enlace es una p\u00e1gina, no la imagen"
                    : "Formato no admitido (usa PNG o JPG)", "tipo " + type);
        }
        return src;
    }

    private static BufferedImage fit(BufferedImage src, int side) {
        float f = Math.min(1f, side / (float) Math.max(src.getWidth(), src.getHeight()));
        int w = Math.max(1, Math.round(src.getWidth() * f));
        int h = Math.max(1, Math.round(src.getHeight() * f));
        // Halve step by step first: one big bilinear jump would look grainy.
        BufferedImage cur = src;
        while (cur.getWidth() / 2 >= w * 2 || cur.getHeight() / 2 >= h * 2) {
            cur = resize(cur, Math.max(1, cur.getWidth() / 2), Math.max(1, cur.getHeight() / 2));
        }
        return resize(cur, w, h);
    }

    /** Copies the pixels to the game's format; slow for a big picture, so never on the game thread. */
    private static NativeImage pixels(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        NativeImage img = new NativeImage(w, h, false);
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            src.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                int argb = row[x];
                // NativeImage stores ABGR.
                img.setColor(x, y, (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16));
            }
        }
        return img;
    }

    /** Uploads it (game thread). */
    private static Picture register(NativeImage img) {
        Identifier id = Identifier.of("chatutilitiesdiosesmon", "evento/" + (next++));
        int w = img.getWidth();
        int h = img.getHeight();
        NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, tex);
        // Smooth when drawn smaller than its size.
        tex.setFilter(true, false);
        return new Picture(id, w, h);
    }

    private static void load(String url) {
        try {
            NativeImage img = pixels(fit(download(url), MAX_SIDE));
            MinecraftClient.getInstance().execute(() -> {
                DONE.put(url, register(img));
                ERROR.remove(url);
                BUSY.remove(url);
            });
        } catch (Failure e) {
            fail(url, e.why, e.getMessage());
        } catch (Exception e) {
            // No picture: the card shows its icon and the reason instead.
            fail(url, "No se pudo cargar la imagen", e.getClass().getSimpleName());
        }
    }

    // ---- the one opened in full (game thread) ----

    private static String largeUrl;
    private static Picture large;
    private static boolean largeFailed;

    /** Asks for the big version of a picture; it replaces the one that was open. */
    public static void openLarge(String url) {
        closeLarge();
        if (url == null || !url.startsWith("https://")) {
            return;
        }
        largeUrl = url;
        Thread t = new Thread(() -> {
            NativeImage img;
            try {
                img = pixels(fit(download(url), LARGE_SIDE));
            } catch (Exception | OutOfMemoryError e) {
                LOG.info("Imagen de evento no cargada en grande ({}): {}", e.getMessage(), url);
                MinecraftClient.getInstance().execute(() -> largeFailed |= url.equals(largeUrl));
                return;
            }
            MinecraftClient.getInstance().execute(() -> {
                if (url.equals(largeUrl) && large == null) {
                    large = register(img);
                } else {
                    // Closed meanwhile.
                    img.close();
                }
            });
        }, "ChatUtilities-Evento");
        t.setDaemon(true);
        t.start();
    }

    /** The big version, or null while it loads. */
    public static Picture large(String url) {
        return url != null && url.equals(largeUrl) ? large : null;
    }

    public static boolean largeFailed(String url) {
        return largeFailed && url != null && url.equals(largeUrl);
    }

    public static void closeLarge() {
        if (large != null) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(large.id());
        }
        large = null;
        largeUrl = null;
        largeFailed = false;
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }
}
