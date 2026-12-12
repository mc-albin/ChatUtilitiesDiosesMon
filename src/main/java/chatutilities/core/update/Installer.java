package chatutilities.core.update;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Installs a verified update after the game has closed. It runs in its own small JVM started
 * with javaw, which has no console, so no window ever appears. It waits for the game process to
 * end, then puts the downloaded jar in place of the installed one, retrying for a minute while
 * the file is still locked. It uses only the JDK, so it runs from a plain copy of the mod jar.
 * Arguments: game pid, downloaded jar, installed jar, log file.
 */
public final class Installer {
    private Installer() {
    }

    public static void main(String[] args) throws InterruptedException {
        long pid = Long.parseLong(args[0]);
        Path from = Path.of(args[1]);
        Path to = Path.of(args[2]);
        Path log = Path.of(args[3]);
        ProcessHandle.of(pid).ifPresent(h -> h.onExit().join());
        Path part = to.resolveSibling(to.getFileName() + ".part");
        String err = "";
        for (int i = 0; i < 60; i++) {
            if (!Files.isRegularFile(from)) {
                // Another helper already installed it.
                return;
            }
            try {
                Files.copy(from, part, StandardCopyOption.REPLACE_EXISTING);
                Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(from);
                write(log, "instalado en " + to);
                return;
            } catch (IOException e) {
                err = e.toString();
                try {
                    Files.deleteIfExists(part);
                } catch (IOException ignored) {
                    // Retried below.
                }
                Thread.sleep(1000);
            }
        }
        write(log, "no se pudo instalar: " + err);
    }

    private static void write(Path log, String line) {
        try {
            String when = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            Files.writeString(log, when + " " + line + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Nothing else to report to.
        }
    }
}
