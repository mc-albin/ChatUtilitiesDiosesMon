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
 */
public final class EventImages {
    private static final int MAX_BYTES = 8 << 20;
    private static final int MAX_SIDE = 640;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** A loaded picture: its texture and size. */
    public record Picture(Identifier id, int w, int h) {
    }

    private static final Map<String, Picture> DONE = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> BUSY = new ConcurrentHashMap<>();
    private static int next;

    private EventImages() {
    }

    /** The picture, or null while it loads (or when it failed). */
    public static Picture get(String url) {
        if (url == null || !url.startsWith("https://")) {
            return null;
        }
        Picture p = DONE.get(url);
        if (p == null && BUSY.putIfAbsent(url, true) == null) {
            Thread t = new Thread(() -> load(url), "ChatUtilities-Evento");
            t.setDaemon(true);
            t.start();
        }
        return p;
    }

    private static void load(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "ChatUtilities").GET().build();
            HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) {
                return;
            }
            byte[] data;
            try (InputStream in = res.body()) {
                data = in.readNBytes(MAX_BYTES + 1);
            }
            if (data.length > MAX_BYTES) {
                return;
            }
            BufferedImage src = javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
            if (src == null) {
                return;
            }
            float f = Math.min(1f, MAX_SIDE / (float) Math.max(src.getWidth(), src.getHeight()));
            int w = Math.max(1, Math.round(src.getWidth() * f));
            int h = Math.max(1, Math.round(src.getHeight() * f));
            // Halve step by step first: one big bilinear jump would look grainy.
            BufferedImage cur = src;
            while (cur.getWidth() / 2 >= w * 2 || cur.getHeight() / 2 >= h * 2) {
                cur = resize(cur, Math.max(1, cur.getWidth() / 2), Math.max(1, cur.getHeight() / 2));
            }
            BufferedImage scaled = resize(cur, w, h);
            MinecraftClient.getInstance().execute(() -> {
                NativeImage img = new NativeImage(w, h, false);
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int argb = scaled.getRGB(x, y);
                        // NativeImage stores ABGR.
                        int abgr = (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16);
                        img.setColor(x, y, abgr);
                    }
                }
                Identifier id = Identifier.of("chatutilitiesdiosesmon", "evento/" + (next++));
                NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, tex);
                // Smooth when drawn smaller than its size.
                tex.setFilter(true, false);
                DONE.put(url, new Picture(id, w, h));
            });
        } catch (Exception ignored) {
            // No picture: the card shows its icon instead.
        }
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
