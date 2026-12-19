package chatutilities.core.update;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Installs a verified update after the game has closed. It runs in its own small JVM started
 * with javaw, which has no console, so no window ever appears. It waits for the game process to
 * end, then puts the downloaded jar in place of the installed one, retrying for a minute while
 * the file is still locked. It uses only the JDK, so it runs from a plain copy of the mod jar.
 * Arguments: game pid, downloaded jar, installed jar, log file.
 *
 * <p>The installed jar is never deleted or renamed: the new bytes are written into the same file.
 * CurseForge watches the mods folder and takes a delete followed by a rename as an uninstall
 * ("Project -1 - ... uninstalled"), so on the next start the mod would be gone. After installing,
 * the helper watches the jar for a while and puts it back if it disappears anyway.
 */
public final class Installer {
    static final Duration GUARD_TIME = Duration.ofMinutes(3);
    static final long GUARD_STEP_MS = 500;

    private Installer() {
    }

    public static void main(String[] args) throws InterruptedException {
        long pid = Long.parseLong(args[0]);
        Path from = Path.of(args[1]);
        Path to = Path.of(args[2]);
        Path log = Path.of(args[3]);
        ProcessHandle.of(pid).ifPresent(h -> h.onExit().join());
        String err = "";
        for (int i = 0; i < 60; i++) {
            if (!Files.isRegularFile(from)) {
                // Another helper already installed it.
                return;
            }
            try {
                byte[] data = install(from, to);
                write(log, "instalado en " + to);
                guard(to, data, GUARD_TIME, log);
                try {
                    Files.deleteIfExists(from);
                } catch (IOException e) {
                    write(log, "no se pudo borrar la descarga: " + e);
                }
                return;
            } catch (IOException e) {
                err = e.toString();
                Thread.sleep(1000);
            }
        }
        write(log, "no se pudo instalar: " + err);
    }

    /**
     * Writes the downloaded jar into the installed one and returns the new bytes. If the write
     * fails, the old bytes are written back so no half-written jar is left, and the error is thrown.
     */
    static byte[] install(Path from, Path to) throws IOException {
        byte[] fresh = Files.readAllBytes(from);
        if (!Files.exists(to)) {
            Files.write(to, fresh);
            return fresh;
        }
        byte[] old = Files.readAllBytes(to);
        try {
            overwrite(to, fresh);
        } catch (IOException e) {
            try {
                overwrite(to, old);
            } catch (IOException again) {
                e.addSuppressed(again);
            }
            throw e;
        }
        return fresh;
    }

    /** Replaces the content of {@code to} in place, without deleting or renaming the file. */
    static void overwrite(Path to, byte[] data) throws IOException {
        try (var ch = FileChannel.open(to, StandardOpenOption.WRITE)) {
            var buf = ByteBuffer.wrap(data);
            while (buf.hasRemaining()) {
                ch.write(buf);
            }
            ch.truncate(data.length);
            ch.force(true);
        }
    }

    /**
     * Watches the installed jar for {@code time}. If it no longer exists, it is written again with
     * {@code data}. A jar that exists is never overwritten, because the game may be reading it.
     * Returns how many times the jar was put back.
     */
    static int guard(Path to, byte[] data, Duration time, Path log) throws InterruptedException {
        int restored = 0;
        long end = System.nanoTime() + time.toNanos();
        while (System.nanoTime() < end) {
            if (!Files.exists(to)) {
                try {
                    Files.write(to, data, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    restored++;
                    write(log, "desapareció y se volvió a poner: " + to);
                } catch (java.nio.file.FileAlreadyExistsException e) {
                    // Someone else put it back in the meantime: leave it alone.
                } catch (IOException e) {
                    write(log, "desapareció y no se pudo volver a poner: " + e);
                }
            }
            Thread.sleep(GUARD_STEP_MS);
        }
        return restored;
    }

    private static void write(Path log, String line) {
        try {
            String when = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            Files.writeString(log, when + " " + line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // Nothing else to report to.
        }
    }
}
