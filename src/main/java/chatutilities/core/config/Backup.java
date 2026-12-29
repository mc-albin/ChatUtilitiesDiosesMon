package chatutilities.core.config;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.ChatHistoryStore;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.friends.Groups;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.MinecraftClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntSupplier;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Settings taken to another computer: in the Amigos account (settings only) or in a file (settings
 * and, only if asked, chats). What is loaded is checked first and waits for a yes; the settings that
 * were there are saved to a file before they change. Chats are added, never replaced.
 */
public final class Backup {
    static final String APP = "ChatUtilitiesDiosesMon";
    private static final int MAX_SETTINGS = 2 * 1024 * 1024;
    private static final int MAX_PACKED = 48_000;
    private static final long MAX_FILE = 60L * 1024 * 1024;
    /** Stay on this computer: the server address, coordinates, other players' data and what was already seen. */
    static final Set<String> LOCAL = Set.of("friendsServer", "protList", "scans", "eggsWaiting", "seenNews",
            "seenEvents", "toldEvents", "welcomeShown", "lastSection");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss");
    private static final DateTimeFormatter SHOWN =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es"));
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ChatUtilitiesDiosesMon-copia");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** What goes in a file besides the settings; {@code peers} null = every private conversation. */
    public record Chats(boolean privates, Set<String> peers, boolean groups, boolean clan) {
        public static final Chats NONE = new Chats(false, null, false, false);

        public boolean any() {
            return privates || groups || clan;
        }
    }

    /** Something read and checked, waiting for the player's yes. */
    public record Pending(JsonObject root, String from, String when, String nick, int lines) {
    }

    public record Message(String text, boolean error, long at) {
    }

    private static volatile Pending pending;
    private static volatile Message message;
    private static volatile long askedAt;

    private Backup() {
    }

    public static Pending pending() {
        return pending;
    }

    public static void cancel() {
        pending = null;
    }

    /** Last result, or the timeout of a request the friends server never answered. */
    public static Message message() {
        long asked = askedAt;
        if (asked > 0 && System.currentTimeMillis() - asked > 10_000L) {
            askedAt = 0;
            say("El servidor de Amigos no respondió. Prueba en un momento.", true);
        }
        return message;
    }

    private static void say(String text, boolean error) {
        message = new Message(text, error, System.currentTimeMillis());
    }

    public static Path dir() {
        return ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("copias");
    }

    // ---- what travels ----

    static JsonObject settings() {
        JsonObject o = ModConfig.tree();
        LOCAL.forEach(o::remove);
        return o;
    }

    private static JsonObject root() {
        JsonObject o = new JsonObject();
        o.addProperty("app", APP);
        o.addProperty("format", 1);
        o.addProperty("at", System.currentTimeMillis());
        o.addProperty("nick", ChatUtilitiesCore.self());
        o.add("settings", settings());
        return o;
    }

    /** Copy without nulls, control characters or oversized texts. */
    static JsonElement clean(JsonElement e) {
        if (e.isJsonArray()) {
            JsonArray out = new JsonArray();
            for (JsonElement x : e.getAsJsonArray()) {
                if (!x.isJsonNull()) {
                    out.add(clean(x));
                }
            }
            return out;
        }
        if (e.isJsonObject()) {
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
                if (!en.getValue().isJsonNull()) {
                    out.add(en.getKey(), clean(en.getValue()));
                }
            }
            return out;
        }
        if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
            String s = e.getAsString().replaceAll("\\p{Cntrl}", "");
            return new JsonPrimitive(s.length() > 500 ? s.substring(0, 500) : s);
        }
        return e;
    }

    /** The settings of a copy, checked; throws when it is not one of ours. */
    static JsonObject checked(JsonObject root) throws IOException {
        if (!root.has("app") || !root.get("app").isJsonPrimitive() || !APP.equals(root.get("app").getAsString())
                || !root.has("settings") || !root.get("settings").isJsonObject()) {
            throw new IOException("no es una copia de ChatUtilities");
        }
        JsonObject s = clean(root.getAsJsonObject("settings")).getAsJsonObject();
        LOCAL.forEach(s::remove);
        return s;
    }

    static String pack(String text) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(b)) {
            z.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return Base64.getEncoder().encodeToString(b.toByteArray());
    }

    static String unpack(String packed) throws IOException {
        try (GZIPInputStream z = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(packed)))) {
            byte[] b = z.readNBytes(MAX_SETTINGS + 1);
            if (b.length > MAX_SETTINGS) {
                throw new IOException("demasiado grande");
            }
            return new String(b, StandardCharsets.UTF_8);
        }
    }

    // ---- with the Amigos account ----

    public static void saveToAccount() {
        try {
            String z = pack(root().toString());
            if (z.length() > MAX_PACKED) {
                say("Tus ajustes son demasiado grandes para la cuenta. Usa un archivo.", true);
            } else if (FriendsService.settingsPut(z)) {
                askedAt = System.currentTimeMillis();
                say("Guardando…", false);
            } else {
                say("Sin conexión con Amigos. Entra al servidor y prueba otra vez.", true);
            }
        } catch (IOException e) {
            say("No se pudo preparar la copia.", true);
        }
    }

    public static void loadFromAccount() {
        if (FriendsService.settingsGet()) {
            askedAt = System.currentTimeMillis();
            say("Buscando tus ajustes…", false);
        } else {
            say("Sin conexión con Amigos. Entra al servidor y prueba otra vez.", true);
        }
    }

    public static void onSaved() {
        askedAt = 0;
        say("Ajustes guardados en tu cuenta de Amigos.", false);
    }

    public static void onRefused(String text) {
        askedAt = 0;
        say(text.isEmpty() ? "No se pudo completar." : text, true);
    }

    public static void onLoaded(long at, String packed) {
        if (askedAt == 0) {
            return; // nobody is waiting for it
        }
        askedAt = 0;
        if (at <= 0 || packed.isEmpty()) {
            say("Tu cuenta todavía no tiene ajustes guardados.", true);
            return;
        }
        WORK.execute(() -> {
            try {
                JsonObject root = JsonParser.parseString(unpack(packed)).getAsJsonObject();
                checked(root);
                root.remove("chats");
                message = null;
                pending = new Pending(root, "tu cuenta de Amigos", date(at), nick(root), 0);
            } catch (IOException | RuntimeException e) {
                say("Los ajustes guardados no se pueden leer.", true);
            }
        });
    }

    // ---- with a file ----

    /** Writes the file in the background and opens its folder. Call on the game thread. */
    public static void export(Chats chats) {
        JsonObject root = root();
        Runnable fill;
        if (chats.any()) {
            JsonObject c = new JsonObject();
            root.add("chats", c);
            if (chats.groups()) {
                c.add("groups", Groups.export());
            }
            fill = ChatUtilitiesCore.exportChats(c, chats.privates(), chats.peers(), chats.clan());
        } else {
            fill = () -> { };
        }
        say("Creando el archivo…", false);
        String name = "ajustes-" + ChatUtilitiesCore.self() + "-" + LocalDateTime.now().format(STAMP) + ".json";
        WORK.execute(() -> {
            try {
                fill.run();
                write(name, root);
                say("Archivo creado: " + name, false);
                MinecraftClient.getInstance().execute(Backup::openFolder);
            } catch (IOException | RuntimeException e) {
                say("No se pudo crear el archivo.", true);
            }
        });
    }

    private static void write(String name, JsonObject root) throws IOException {
        Files.createDirectories(dir());
        Path tmp = dir().resolve(name + ".tmp");
        try (var w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            new GsonBuilder().disableHtmlEscaping().create().toJson(root, w);
        }
        Files.move(tmp, dir().resolve(name), StandardCopyOption.REPLACE_EXISTING);
    }

    public static void openFolder() {
        try {
            Files.createDirectories(dir());
            net.minecraft.util.Util.getOperatingSystem().open(dir().toFile());
        } catch (IOException e) {
            say("No se pudo abrir la carpeta.", true);
        }
    }

    /** Copies in the folder, newest first. */
    public static List<Path> files() {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir())) {
            return out;
        }
        try (Stream<Path> s = Files.list(dir())) {
            s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                    .limit(6).forEach(out::add);
        } catch (IOException ignored) {
            // shown as empty
        }
        return out;
    }

    /** Reads and checks a file; the player then decides (see {@link #pending}). */
    public static void open(Path file) {
        say("Leyendo el archivo…", false);
        WORK.execute(() -> {
            try {
                if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE) {
                    throw new IOException("tamaño");
                }
                JsonObject root;
                try (var r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    root = JsonParser.parseReader(r).getAsJsonObject();
                }
                checked(root);
                int lines = 0;
                if (root.has("chats") && root.get("chats").isJsonObject()) {
                    JsonObject c = root.getAsJsonObject("chats");
                    lines = ChatHistoryStore.count(c) + Groups.count(c);
                }
                long at = root.has("at") ? root.get("at").getAsLong() : 0;
                message = null;
                pending = new Pending(root, file.getFileName().toString(), date(at), nick(root), lines);
            } catch (IOException | RuntimeException e) {
                say("Ese archivo no es una copia de ChatUtilities o está dañado.", true);
            }
        });
    }

    private static String nick(JsonObject root) {
        String n = root.has("nick") && root.get("nick").isJsonPrimitive() ? root.get("nick").getAsString() : "";
        return n.matches("[A-Za-z0-9_]{1,16}") ? n : "";
    }

    private static String date(long at) {
        return at <= 0 ? "" : Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(SHOWN);
    }

    /** The player said yes: keeps a copy of what is there, then loads. {@code done} runs on the game thread. */
    public static void accept(Runnable done) {
        Pending p = pending;
        if (p == null) {
            return;
        }
        if (p.lines() > 0 && !ChatUtilitiesCore.chatsReady()) {
            say("Esta copia trae chats. Entra al servidor y vuelve a cargarla.", true);
            return;
        }
        pending = null;
        JsonObject before = root();
        say("Cargando…", false);
        MinecraftClient mc = MinecraftClient.getInstance();
        WORK.execute(() -> {
            try {
                write("antes-de-cargar-" + LocalDateTime.now().format(STAMP) + ".json", before);
                JsonObject s = checked(p.root());
                JsonObject chats = p.lines() > 0 ? p.root().getAsJsonObject("chats") : null;
                // Turning the lines back into chat takes a moment: done here, added on the game thread.
                IntSupplier add = chats == null ? () -> 0 : ChatUtilitiesCore.importChats(chats);
                mc.execute(() -> {
                    try {
                        ModConfig.replace(s);
                    } catch (RuntimeException e) {
                        say("La copia tiene datos que no se pueden usar. No se cambió nada.", true);
                        return;
                    }
                    FriendsService.appearOffline(ModConfig.get().appearOffline);
                    int n = add.getAsInt() + (chats == null ? 0 : Groups.importFrom(chats));
                    say(chats == null ? "Ajustes cargados." : "Ajustes cargados. Mensajes añadidos: " + n + ".", false);
                    done.run();
                });
            } catch (IOException | RuntimeException e) {
                say("No se pudo cargar. No se cambió nada.", true);
            }
        });
    }
}
