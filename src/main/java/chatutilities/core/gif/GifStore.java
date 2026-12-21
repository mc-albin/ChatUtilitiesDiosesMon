package chatutilities.core.gif;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/**
 * GIFs already downloaded, kept on this computer so they open at once the next time, also after a
 * restart. File names are a hash of the checked link, never text from the link. At most
 * {@link #limit} bytes in all: the ones not seen for longest go first. Used off the game thread.
 */
final class GifStore {
    static final long LIMIT = 100L * 1024 * 1024;

    private final Path dir;
    private final long limit;

    GifStore(Path dir, long limit) {
        this.dir = dir;
        this.limit = limit;
    }

    static String name(String url) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h) + ".gif";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Path file(String url) {
        return dir.resolve(name(url));
    }

    boolean has(String url) {
        return Files.isRegularFile(file(url));
    }

    /** The GIF, or null when it is not here (or the file is not a GIF any more). */
    byte[] read(String url) {
        Path f = file(url);
        try {
            if (!Files.isRegularFile(f) || Files.size(f) > GifFetcher.MAX_BYTES) {
                return null;
            }
            byte[] b = Files.readAllBytes(f);
            if (!GifFetcher.looksLikeGif(b)) {
                Files.deleteIfExists(f);
                return null;
            }
            Files.setLastModifiedTime(f, FileTime.fromMillis(System.currentTimeMillis()));
            return b;
        } catch (IOException e) {
            return null;
        }
    }

    /** Width and height from the first bytes of the file, or null. */
    int[] size(String url) {
        try (InputStream in = Files.newInputStream(file(url))) {
            return GifDecoder.size(in.readNBytes(10));
        } catch (IOException e) {
            return null;
        }
    }

    void write(String url, byte[] data) {
        Path f = file(url);
        Path tmp = null;
        try {
            Files.createDirectories(dir);
            tmp = Files.createTempFile(dir, "gif", ".tmp");
            Files.write(tmp, data);
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            trim();
        } catch (IOException e) {
            // Not kept: it is downloaded again next time.
            try {
                if (tmp != null) {
                    Files.deleteIfExists(tmp);
                }
            } catch (IOException ignored) {
                // nothing to do
            }
        }
    }

    private record Item(Path path, long size, long time) {
    }

    private synchronized void trim() throws IOException {
        List<Item> all = new ArrayList<>();
        long sum = 0;
        try (var s = Files.newDirectoryStream(dir, "*.gif")) {
            for (Path p : s) {
                Item i = new Item(p, Files.size(p), Files.getLastModifiedTime(p).toMillis());
                all.add(i);
                sum += i.size();
            }
        }
        all.sort(Comparator.comparingLong(Item::time));
        for (Item i : all) {
            if (sum <= limit) {
                return;
            }
            Files.deleteIfExists(i.path());
            sum -= i.size();
        }
    }
}
