package chatutilities.core.friends;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * This PC's device id and secret for each Minecraft name, kept in the Windows user profile
 * ({@code %APPDATA%\ChatUtilitiesDiosesMon\amigos.json}) so every instance on the PC shares them.
 * The secret is what lets this PC log in again without raising a "new PC" alert.
 */
final class FriendsIdentity {
    record Device(String id, String secret) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Map<String, Device> cache;

    private FriendsIdentity() {
    }

    static Path file() {
        String appData = System.getenv("APPDATA");
        Path base = appData != null && !appData.isBlank() ? Path.of(appData)
                : Path.of(System.getProperty("user.home"), ".config");
        return base.resolve("ChatUtilitiesDiosesMon").resolve("amigos.json");
    }

    private static Map<String, Device> all() {
        if (cache == null) {
            cache = new HashMap<>();
            Path p = file();
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    Map<String, Device> loaded = GSON.fromJson(r, new TypeToken<Map<String, Device>>() { }.getType());
                    if (loaded != null) {
                        cache.putAll(loaded);
                    }
                } catch (IOException | RuntimeException e) {
                    System.err.println("[ChatUtilities] No se pudo leer amigos.json: " + e.getMessage());
                }
            }
        }
        return cache;
    }

    static synchronized Device get(String name) {
        return all().get(name.toLowerCase(Locale.ROOT));
    }

    static synchronized void put(String name, Device device) {
        all().put(name.toLowerCase(Locale.ROOT), device);
        Path p = file();
        try {
            Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
                GSON.toJson(all(), w);
            }
        } catch (IOException e) {
            System.err.println("[ChatUtilities] No se pudo guardar amigos.json: " + e.getMessage());
        }
    }
}
