package chatutilities.core.gif;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GifSecurityTest {
    // ---- links ----

    @Test
    void acceptsTheFourSites() {
        assertEquals("https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/200w.gif",
                GifLinks.canonical("https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif"));
        assertEquals("https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/200w.gif",
                GifLinks.canonical("https://giphy.com/gifs/pokemon-pikachu-xT9IgG50Fb7Mi0prBC"));
        assertEquals("https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/200w.gif",
                GifLinks.canonical("https://media3.giphy.com/media/v1.Y2lkPTc5/xT9IgG50Fb7Mi0prBC/giphy.webp?cid=abc&rid=giphy.webp"));
        assertEquals("https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/200w.gif",
                GifLinks.canonical("https://i.giphy.com/xT9IgG50Fb7Mi0prBC.gif"));
        assertEquals("https://media.tenor.com/abcDEF123AAAAM/pikachu-happy.gif",
                GifLinks.canonical("https://media.tenor.com/abcDEF123AAAAC/pikachu-happy.gif"));
        assertEquals("https://media.tenor.com/aGj-frNYMFEAAAAM/cat-cat-dance.gif",
                GifLinks.canonical("https://media1.tenor.com/m/aGj-frNYMFEAAAAC/cat-cat-dance.gif"));
        assertEquals("https://i.imgur.com/AbC12dE.gif", GifLinks.canonical("https://i.imgur.com/AbC12dE.gifv"));
        assertEquals("https://cdn.discordapp.com/attachments/123456789/987654321/baile.gif?ex=6a1b&is=69ff&hm=0abc",
                GifLinks.canonical("https://media.discordapp.net/attachments/123456789/987654321/baile.gif?ex=6a1b&is=69ff&hm=0abc&width=200&height=100"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // look-alike and extended hosts
            "https://media.giphy.com.pgz/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://media.giphy.com.evil.net/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://evil-media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://evil.com/media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://media.giphy.co/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://mediа.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif", // Cyrillic "а"
            "https://xn--medi-6ve.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            // user, port and scheme tricks
            "https://media.giphy.com@evil.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://user:pass@media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "https://media.giphy.com:8080/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "http://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "ftp://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "file:///C:/Windows/win.ini",
            "javascript:alert(1)",
            "//media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            "media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif",
            // path tricks
            "https://media.giphy.com/media/../../etc/passwd",
            "https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/%2e%2e/giphy.gif",
            "https://media.tenor.com/abcDEF123AAAAC/x.gif?redirect=https://evil.com",
            "https://media.tenor.com/abcDEF123AAAAC/x.gif#frag",
            "https://i.imgur.com/AbC12dE.png",
            "https://i.imgur.com/a/AbC12dE",
            "https://cdn.discordapp.com/attachments/1/2/x.gif",
            "https://cdn.discordapp.com/attachments/123456789/987654321/x.gif?ex=zz&is=1&hm=1",
            "https://cdn.discordapp.com/attachments/123456789/987654321/x.gif?ex=1",
            "https://cdn.discordapp.com/emojis/123456789.gif",
            "https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif\nhttps://evil.com",
            "https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/gi phy.gif",
            "https://media.giphy.com\\@evil.com/media/x/giphy.gif",
            "https://tenor.com/view/pikachu-gif-123",
            "https://media1.tenor.com/mm/aGj-frNYMFEAAAAC/cat.gif",
            "https://klipy.com/gifs/cute-animals-40",
            ""})
    void refusesEverythingElse(String link) {
        assertNull(GifLinks.canonical(link), link);
    }

    @Test
    void canonicalIsStable() {
        String u = GifLinks.canonical("https://giphy.com/gifs/xT9IgG50Fb7Mi0prBC");
        assertTrue(GifLinks.isCanonical(u));
        assertFalse(GifLinks.isCanonical("https://media.giphy.com/media/xT9IgG50Fb7Mi0prBC/giphy.gif"));
    }

    @Test
    void spotsGifLinksInText() {
        assertTrue(GifLinks.mentionsGifSite("mira esto https://media.tenor.com/abc/x.gif jaja"));
        assertTrue(GifLinks.mentionsGifSite("giphy.com/gifs/hola"));
        assertFalse(GifLinks.mentionsGifSite("vendo pikachu shiny a 5000"));
    }

    // ---- decoder ----

    private static BufferedImage frame(int w, int h, int rgb) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, x < w / 2 ? rgb : 0x000000);
            }
        }
        return img;
    }

    /** An animated GIF made with the JDK's writer, to read back with the mod's decoder. */
    private static byte[] gif(int w, int h, int frames) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < frames; i++) {
                BufferedImage img = frame(w, h, i % 2 == 0 ? 0xFF0000 : 0x00FF00);
                IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), null);
                String fmt = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(fmt);
                IIOMetadataNode gce = new IIOMetadataNode("GraphicControlExtension");
                gce.setAttribute("disposalMethod", "none");
                gce.setAttribute("userInputFlag", "FALSE");
                gce.setAttribute("transparentColorFlag", "FALSE");
                gce.setAttribute("delayTime", "7");
                gce.setAttribute("transparentColorIndex", "0");
                root.appendChild(gce);
                meta.setFromTree(fmt, root);
                writer.writeToSequence(new IIOImage(img, null, meta), null);
            }
            writer.endWriteSequence();
        }
        return bytes.toByteArray();
    }

    @Test
    void decodesAnAnimatedGif() throws Exception {
        GifDecoder.Frames f = GifDecoder.decode(gif(40, 20, 3), 120);
        assertNotNull(f);
        assertEquals(40, f.width());
        assertEquals(20, f.height());
        assertEquals(3, f.argb().size());
        assertEquals(70, f.delaysMs()[0]);
        assertEquals(0xFFFF0000, f.argb().get(0)[0]);
        assertEquals(0xFF00FF00, f.argb().get(1)[0]);
        assertEquals(0xFF000000, f.argb().get(0)[39]);
    }

    @Test
    void scalesBigGifsDown() throws Exception {
        GifDecoder.Frames f = GifDecoder.decode(gif(400, 200, 2), 120);
        assertNotNull(f);
        assertEquals(120, f.width());
        assertEquals(60, f.height());
    }

    @Test
    void refusesHugeCanvas() {
        // Valid header that claims 60000 x 60000 pixels (a "GIF bomb"): refused before any memory is taken.
        byte[] bomb = {'G', 'I', 'F', '8', '9', 'a', (byte) 0x60, (byte) 0xEA, (byte) 0x60, (byte) 0xEA, 0, 0, 0, 0x3B};
        assertNull(GifDecoder.decode(bomb, 120));
    }

    @Test
    void survivesGarbage() throws Exception {
        java.util.Random r = new java.util.Random(7);
        byte[] good = gif(30, 30, 4);
        for (int i = 0; i < 300; i++) {
            byte[] bad = good.clone();
            for (int k = 0; k < 8; k++) {
                bad[13 + r.nextInt(bad.length - 13)] = (byte) r.nextInt(256);
            }
            // Must never throw or hang; null or some frames are both fine.
            GifDecoder.decode(bad, 120);
        }
        assertNull(GifDecoder.decode(new byte[]{'G', 'I', 'F', '8', '9', 'a'}, 120));
        assertNull(GifDecoder.decode("<html>not a gif</html>".getBytes(), 120));
        byte[] cut = java.util.Arrays.copyOf(good, good.length / 2);
        GifDecoder.decode(cut, 120);
    }

    @Test
    void keepsMemoryUnderTheLimit() throws Exception {
        GifDecoder.Frames f = GifDecoder.decode(gif(120, 120, 80), 120);
        assertNotNull(f);
        long bytes = (long) f.width() * f.height() * 4 * f.argb().size();
        assertTrue(bytes <= GifDecoder.MAX_BYTES, "bytes " + bytes);
        assertTrue(f.argb().size() < 80, "frames were dropped");
    }

    // ---- download ----

    @Test
    void cutsTooBigBodies() {
        byte[] big = new byte[GifFetcher.MAX_BYTES + 10];
        big[0] = 'G';
        big[1] = 'I';
        big[2] = 'F';
        big[3] = '8';
        big[4] = '9';
        big[5] = 'a';
        assertThrows(GifFetcher.Failure.class, () -> GifFetcher.readCapped(new ByteArrayInputStream(big)));
    }

    @Test
    void refusesWhatIsNotAGif() {
        InputStream html = new ByteArrayInputStream("<!doctype html><script>".getBytes());
        assertThrows(GifFetcher.Failure.class, () -> GifFetcher.readCapped(html));
    }

    @Test
    void redirectsOffTheListAreNotFollowed() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int[] evilHits = {0};
        server.createContext("/start.gif", ex -> {
            ex.getResponseHeaders().add("Location", "/evil.gif");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/evil.gif", ex -> {
            evilHits[0]++;
            byte[] b = "GIF89a".getBytes();
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            // Only /start.gif is "on the list" in this test.
            GifFetcher f = new GifFetcher(u -> u.equals(base + "/start.gif") ? u : null);
            GifFetcher.Failure e = assertThrows(GifFetcher.Failure.class, () -> f.fetch(base + "/start.gif"));
            assertEquals("Enlace no permitido", e.getMessage());
            assertEquals(0, evilHits[0]);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void lzwStopsOnBadCodes() {
        byte[] junk = new byte[64];
        java.util.Arrays.fill(junk, (byte) 0xFF);
        byte[] out = GifDecoder.lzw(junk, 2, 100);
        assertEquals(100, out.length);
        assertArrayEquals(new byte[0], new byte[0]);
    }
}
