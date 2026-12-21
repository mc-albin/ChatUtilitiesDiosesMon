package chatutilities.core.chat;

import chatutilities.core.config.ModConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntSupplier;

/**
 * Saves the chat history between sessions, one file per section:
 * {@code config/chatutilities/history/general.json}, {@code clan.json} and
 * {@code privados.json}. The original formatted text is kept as JSON when possible.
 */
public final class ChatHistoryStore {
    /** General chat is busy; keep fewer lines on disk. */
    private static final int GENERAL_SAVED = 2000;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ChatUtilitiesDiosesMon-history");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static boolean loaded;

    private ChatHistoryStore() {
    }

    static final class Stored {
        long time;
        String type;
        String sender;
        String peer;
        String body;
        String tag;
        String rank;
        boolean fromMe;
        String plain;
        String json;
    }

    static final class FileData {
        List<String> peers;
        List<Stored> entries = new ArrayList<>();
    }

    private static Path dir() {
        return ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("history");
    }

    public static boolean isLoaded() {
        return loaded;
    }

    /** Loads the three files once per game start. */
    public static void load(ChatLog log, RegistryWrapper.WrapperLookup registries) {
        if (loaded) {
            return;
        }
        loaded = true;
        for (ChatLog.Channel channel : ChatLog.Channel.values()) {
            Path p = dir().resolve(channel.file + ".json");
            if (!Files.exists(p)) {
                continue;
            }
            try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                FileData data = GSON.fromJson(r, new TypeToken<FileData>() { }.getType());
                if (data == null || data.entries == null) {
                    continue;
                }
                List<ChatEntry> out = new ArrayList<>();
                for (Stored s : data.entries) {
                    ChatEntry e = decode(s, registries);
                    if (e != null) {
                        out.add(e);
                    }
                }
                log.restore(channel, out, channel == ChatLog.Channel.PRIVATE ? data.peers : null);
            } catch (IOException | RuntimeException e) {
                System.err.println("[ChatUtilities] No se pudo leer " + p + ": " + e.getMessage());
            }
        }
    }

    /** What was last written of each channel, to skip the ones without changes. */
    private record Mark(int size, ChatEntry first, ChatEntry last, List<String> peers) {
        boolean same(Mark o) {
            return o != null && size == o.size && first == o.first && last == o.last && java.util.Objects.equals(peers, o.peers);
        }
    }

    private static final java.util.Map<ChatLog.Channel, Mark> SAVED = new java.util.EnumMap<>(ChatLog.Channel.class);

    /**
     * Saves the channels that changed. Only the lists are copied here (a chat line never changes);
     * turning them into JSON and writing the files is done in the background: with thousands of
     * lines it takes about 150 ms, which stopped the game once a minute.
     */
    public static void save(ChatLog log, RegistryWrapper.WrapperLookup registries) {
        if (!loaded) {
            // Never overwrite saved history with an empty session before it was read.
            return;
        }
        for (ChatLog.Channel channel : ChatLog.Channel.values()) {
            List<ChatEntry> all = log.all(channel);
            List<String> peers = channel == ChatLog.Channel.PRIVATE ? log.peersInOrder() : null;
            Mark mark = new Mark(all.size(), all.isEmpty() ? null : all.get(0),
                    all.isEmpty() ? null : all.get(all.size() - 1), peers);
            if (mark.same(SAVED.get(channel))) {
                continue;
            }
            SAVED.put(channel, mark);
            int from = channel == ChatLog.Channel.GENERAL ? Math.max(0, all.size() - GENERAL_SAVED) : 0;
            List<ChatEntry> part = all.subList(from, all.size());
            Path target = dir().resolve(channel.file + ".json");
            Runnable job = () -> {
                FileData data = new FileData();
                data.peers = peers;
                for (ChatEntry e : part) {
                    data.entries.add(encode(e, registries));
                }
                write(target, data);
            };
            if (IO.isShutdown()) {
                job.run();
            } else {
                IO.execute(job);
            }
        }
    }

    // ---- copies (see Backup) ----

    private static final ChatLog.Channel[] COPIED = {ChatLog.Channel.PRIVATE, ChatLog.Channel.CLAN};

    /**
     * Takes the lists now and returns the slow part, to run off the game thread: it adds "privados"
     * and "clan" to {@code out}. {@code only} = lower-case names of the conversations, null for all.
     */
    public static Runnable export(ChatLog log, RegistryWrapper.WrapperLookup registries, JsonObject out,
                                  boolean privates, Set<String> only, boolean clan) {
        List<ChatEntry> pm = privates ? log.all(ChatLog.Channel.PRIVATE) : List.of();
        List<String> peers = privates ? log.peersInOrder() : List.of();
        List<ChatEntry> cl = clan ? log.all(ChatLog.Channel.CLAN) : List.of();
        return () -> {
            if (privates) {
                FileData d = new FileData();
                d.peers = new ArrayList<>(peers);
                d.peers.removeIf(p -> only != null && !only.contains(p.toLowerCase(Locale.ROOT)));
                for (ChatEntry e : pm) {
                    if (only == null || only.contains(e.peer().toLowerCase(Locale.ROOT))) {
                        d.entries.add(encode(e, registries));
                    }
                }
                out.add(ChatLog.Channel.PRIVATE.file, GSON.toJsonTree(d));
            }
            if (clan) {
                FileData d = new FileData();
                for (ChatEntry e : cl) {
                    d.entries.add(encode(e, registries));
                }
                out.add(ChatLog.Channel.CLAN.file, GSON.toJsonTree(d));
            }
        };
    }

    private static FileData section(JsonObject chats, ChatLog.Channel channel) {
        if (!chats.has(channel.file)) {
            return null;
        }
        FileData d = GSON.fromJson(chats.get(channel.file), FileData.class);
        return d == null || d.entries == null ? null : d;
    }

    /** Chat lines in a copy; throws when they are not in the expected form. */
    public static int count(JsonObject chats) {
        int n = 0;
        for (ChatLog.Channel ch : COPIED) {
            FileData d = section(chats, ch);
            n += d == null ? 0 : d.entries.size();
        }
        return n;
    }

    /** Rebuilds the lines of a copy (slow) and returns the step that adds them, for the game thread. */
    public static IntSupplier importer(ChatLog log, RegistryWrapper.WrapperLookup registries, JsonObject chats) {
        Map<ChatLog.Channel, List<ChatEntry>> ready = new EnumMap<>(ChatLog.Channel.class);
        List<String> peers = new ArrayList<>();
        for (ChatLog.Channel ch : COPIED) {
            FileData d = section(chats, ch);
            if (d == null) {
                continue;
            }
            List<ChatEntry> out = new ArrayList<>();
            int from = Math.max(0, d.entries.size() - ChatLog.MAX);
            for (Stored s : d.entries.subList(from, d.entries.size())) {
                if (s == null || s.type == null) {
                    continue;
                }
                s.json = harmless(s.json);
                ChatEntry e = decode(s, registries);
                if (e != null && ChatLog.Channel.of(e.type()) == ch) {
                    out.add(e);
                }
            }
            ready.put(ch, out);
            if (ch == ChatLog.Channel.PRIVATE && d.peers != null) {
                d.peers.stream().filter(p -> p != null && p.matches("[A-Za-z0-9_]{1,16}")).forEach(peers::add);
            }
        }
        return () -> {
            int n = 0;
            for (var en : ready.entrySet()) {
                n += log.merge(en.getKey(), en.getValue(), en.getKey() == ChatLog.Channel.PRIVATE ? peers : List.of());
            }
            return n;
        };
    }

    /** The formatted text of a line from a file, without anything that acts when clicked or hovered. */
    static String harmless(String json) {
        if (json == null) {
            return null;
        }
        try {
            JsonElement e = JsonParser.parseString(json);
            strip(e);
            return e.toString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static void strip(JsonElement e) {
        if (e.isJsonArray()) {
            e.getAsJsonArray().forEach(ChatHistoryStore::strip);
        } else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            for (String k : List.of("clickEvent", "hoverEvent", "click_event", "hover_event", "insertion")) {
                o.remove(k);
            }
            o.entrySet().forEach(x -> strip(x.getValue()));
        }
    }

    /** Waits (up to 5 s) for pending writes; used when the game closes. */
    public static void flush() {
        IO.shutdown();
        try {
            IO.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void write(Path target, FileData data) {
        try {
            Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(data, w);
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            System.err.println("[ChatUtilities] No se pudo guardar " + target + ": " + e.getMessage());
        }
    }

    private static Stored encode(ChatEntry e, RegistryWrapper.WrapperLookup registries) {
        Stored s = new Stored();
        s.time = e.time();
        s.type = e.type().name();
        s.sender = e.sender();
        s.peer = e.peer();
        s.body = e.body();
        s.tag = e.tag();
        s.rank = e.rank();
        s.fromMe = e.fromMe();
        s.plain = e.original().getString();
        try {
            s.json = Text.Serialization.toJsonString(e.original(), registries);
        } catch (RuntimeException ex) {
            s.json = null;
        }
        return s;
    }

    private static ChatEntry decode(Stored s, RegistryWrapper.WrapperLookup registries) {
        MessageType type;
        try {
            type = MessageType.valueOf(s.type);
        } catch (RuntimeException e) {
            return null;
        }
        if (!type.isChat()) {
            return null;
        }
        Text original = null;
        if (s.json != null) {
            try {
                original = Text.Serialization.fromJson(s.json, registries);
            } catch (RuntimeException e) {
                original = null;
            }
        }
        if (original == null) {
            original = Text.literal(s.plain == null ? nz(s.body) : s.plain);
        }
        return new ChatEntry(s.time, type, nz(s.sender), nz(s.peer), nz(s.body), nz(s.tag), nz(s.rank), s.fromMe, original);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
