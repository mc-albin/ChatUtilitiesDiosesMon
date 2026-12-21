package chatutilities.core.gif;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GifStoreTest {
    @TempDir
    Path dir;

    private static byte[] gif(int size) {
        byte[] b = new byte[size];
        System.arraycopy("GIF89a".getBytes(), 0, b, 0, 6);
        return b;
    }

    @Test
    void keepsAndForgetsTheOldest() throws Exception {
        GifStore s = new GifStore(dir, 2500);
        s.write("https://i.imgur.com/aaaaa.gif", gif(1000));
        s.write("https://i.imgur.com/bbbbb.gif", gif(1000));
        Files.setLastModifiedTime(dir.resolve(GifStore.name("https://i.imgur.com/aaaaa.gif")), FileTime.fromMillis(1000));
        Files.setLastModifiedTime(dir.resolve(GifStore.name("https://i.imgur.com/bbbbb.gif")), FileTime.fromMillis(2000));
        s.write("https://i.imgur.com/ccccc.gif", gif(1000));
        assertFalse(s.has("https://i.imgur.com/aaaaa.gif"));
        assertTrue(s.has("https://i.imgur.com/bbbbb.gif"));
        assertArrayEquals(gif(1000), s.read("https://i.imgur.com/ccccc.gif"));
    }

    @Test
    void aFileThatIsNotAGifIsDropped() throws Exception {
        GifStore s = new GifStore(dir, 5000);
        String u = "https://i.imgur.com/ddddd.gif";
        Files.write(dir.resolve(GifStore.name(u)), "<html>".getBytes());
        assertNull(s.read(u));
        assertFalse(s.has(u));
        assertTrue(GifStore.name(u).matches("[0-9a-f]{64}\\.gif"));
    }
}
