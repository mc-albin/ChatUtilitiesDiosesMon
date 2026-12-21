package chatutilities.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Small text files (settings, group messages, histories) written off the game thread. Only the
 * newest text of each file is written, first to a temporary file, so a crash never leaves half a file.
 */
public final class Disk {
    private static final Map<Path, String> WAITING = new LinkedHashMap<>();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ChatUtilitiesDiosesMon-disk");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private Disk() {
    }

    public static void write(Path file, String text) {
        boolean first;
        synchronized (WAITING) {
            first = WAITING.put(file, text) == null;
        }
        if (!first) {
            return; // the write already waiting takes this newer text
        }
        if (IO.isShutdown()) {
            drain(file);
        } else {
            IO.execute(() -> drain(file));
        }
    }

    private static void drain(Path file) {
        String text;
        synchronized (WAITING) {
            text = WAITING.remove(file);
        }
        if (text == null) {
            return;
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("[ChatUtilities] No se pudo guardar " + file.getFileName() + ": " + e.getMessage());
        }
    }

    /** Game closing: waits (up to 5 s) for what is left to write. */
    public static void flush() {
        IO.shutdown();
        try {
            IO.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
