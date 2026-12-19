package chatutilities.core.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstallerTest {
    @TempDir
    Path dir;

    private static byte[] bytes(int size, int seed) {
        byte[] b = new byte[size];
        Arrays.fill(b, (byte) seed);
        return b;
    }

    @Test
    void overwriteWithShorterContent() throws Exception {
        Path jar = dir.resolve("mod.jar");
        Files.write(jar, bytes(10_000, 1));
        byte[] fresh = bytes(100, 2);
        Installer.overwrite(jar, fresh);
        assertArrayEquals(fresh, Files.readAllBytes(jar));
    }

    @Test
    void overwriteWithLongerContent() throws Exception {
        Path jar = dir.resolve("mod.jar");
        Files.write(jar, bytes(100, 1));
        byte[] fresh = bytes(10_000, 2);
        Installer.overwrite(jar, fresh);
        assertArrayEquals(fresh, Files.readAllBytes(jar));
    }

    @Test
    void installKeepsTheSameFile() throws Exception {
        Path jar = dir.resolve("mod.jar");
        Path download = dir.resolve("download.jar");
        Files.write(jar, bytes(500, 1));
        byte[] fresh = bytes(300, 2);
        Files.write(download, fresh);
        Object key = Files.readAttributes(jar, java.nio.file.attribute.BasicFileAttributes.class).fileKey();
        Installer.install(download, jar);
        assertArrayEquals(fresh, Files.readAllBytes(jar));
        Object after = Files.readAttributes(jar, java.nio.file.attribute.BasicFileAttributes.class).fileKey();
        if (key != null) {
            assertTrue(key.equals(after), "the jar must not be replaced by another file");
        }
    }

    @Test
    void guardPutsBackADeletedJar() throws Exception {
        Path jar = dir.resolve("mod.jar");
        Path log = dir.resolve("instalar.log");
        byte[] fresh = bytes(2_000, 7);
        Files.write(jar, fresh);
        Thread deleter = new Thread(() -> {
            try {
                Thread.sleep(300);
                Files.delete(jar);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        deleter.start();
        int restored = Installer.guard(jar, fresh, Duration.ofSeconds(2), log);
        deleter.join();
        assertTrue(restored >= 1, "the jar should have been restored");
        assertArrayEquals(fresh, Files.readAllBytes(jar));
        assertTrue(Files.readString(log).contains("se volvió a poner"));
    }
}
