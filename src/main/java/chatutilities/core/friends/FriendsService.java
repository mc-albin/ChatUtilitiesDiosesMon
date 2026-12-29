package chatutilities.core.friends;

import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.util.Base64;
import java.util.Optional;
import net.minecraft.network.encryption.PlayerKeyPair;
import net.minecraft.network.encryption.PlayerPublicKey;
import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.ModConfig;
import chatutilities.core.raids.RaidParty;
import chatutilities.core.sound.Notifier;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.session.Session;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Friends and friends' raids through the external friends server (a Cloudflare Worker).
 * Nothing goes through the Minecraft chat.
 *
 * <p>Login is automatic while you are inside DiosesMon: premium accounts are verified with
 * Mojang (the same check a premium server does: the Microsoft token stays on this PC), others by
 * name plus this PC's device secret.
 */
public final class FriendsService {
    /** Built-in friends server, decoded from the jar. A value in the config ({@code friendsServer}) overrides it. */
    private static String builtIn;

    /** Reads chatutilitiesdiosesmon/fs.bin, written scrambled by the build from friends.local. */
    private static String builtInServer() {
        if (builtIn == null) {
            builtIn = "";
            try (java.io.InputStream in = FriendsService.class.getResourceAsStream("/chatutilitiesdiosesmon/fs.bin")) {
                if (in != null) {
                    byte[] enc = in.readAllBytes();
                    byte[] key = java.security.MessageDigest.getInstance("SHA-256")
                            .digest("cu-diosesmon-amigos-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    byte[] out = new byte[enc.length];
                    for (int i = 0; i < enc.length; i++) {
                        out[i] = (byte) (enc[i] ^ key[i % key.length] ^ (i * 31));
                    }
                    builtIn = new String(out, java.nio.charset.StandardCharsets.UTF_8).strip();
                }
            } catch (Exception ignored) {
                builtIn = "";
            }
        }
        return builtIn;
    }

    public enum Status { DISABLED, NOT_CONFIGURED, WAITING, CONNECTING, ONLINE, ERROR }

    public record Raid(int stars, String pokemon, int members, int max, String state) {
        public String label() {
            String head = (stars > 0 ? stars + "★ " : "") + (pokemon.isEmpty() ? "Raid" : pokemon);
            String count = max > 0 ? members + "/" + max : "";
            return "Raid " + head + (count.isEmpty() ? "" : " · " + count) + (state.isEmpty() ? "" : " · " + state);
        }

        public boolean joinable() {
            return !state.toLowerCase(Locale.ROOT).contains("combate") && (max <= 0 || members < max);
        }
    }

    public record Friend(String name, String code, boolean online, Raid raid, int lobby) {
        /** "Conectado", "En el lobby #2" or "Desconectado". */
        public String where() {
            return !online ? "Desconectado" : lobby > 0 ? "En el lobby #" + lobby : "Conectado";
        }
    }

    public record Person(String name, String code, long at) {
    }

    public record Device(String id, long created, long lastSeen, boolean alert, boolean online) {
    }

    public record Snapshot(String name, String code, boolean premium, boolean locked, long allowUntil, boolean admin,
                           String device, List<Friend> friends, List<Person> incoming, List<Person> outgoing,
                           List<Person> blocked, List<Device> devices) {
        /** "New PC" alerts about other PCs of this account. */
        public List<Device> alerts() {
            List<Device> out = new ArrayList<>();
            for (Device d : devices) {
                if (d.alert() && !d.id().equals(device)) {
                    out.add(d);
                }
            }
            return out;
        }
    }

    public record Notice(String text, boolean error, long at) {
    }

    private static final Logger LOG = LoggerFactory.getLogger("ChatUtilities-Amigos");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ChatUtilities-Amigos");
        t.setDaemon(true);
        return t;
    });

    private static volatile Status status = Status.DISABLED;
    private static volatile String error = "";
    private static volatile Snapshot snapshot;
    private static volatile Notice notice;
    private static volatile WebSocket socket;
    private static volatile boolean busy;
    private static volatile long retryAt;
    private static volatile int generation;
    private static volatile boolean forceRaid;
    private static volatile long lastIncomingAt;
    private static int failures;
    private static int ticks;
    private static String lastRaidSig;
    private static final Set<String> seenIncoming = new HashSet<>();
    private static boolean seenInit;

    private FriendsService() {
    }

    // ---------- public state ----------

    public static Status status() {
        return status;
    }

    public static String error() {
        return error;
    }

    private static volatile String raidFriend = "";
    private static volatile long raidFriendAt;

    /** Friend whose raid was announced last, and when (the panel key then opens Raids, Mi sala). */
    public static String raidFriend() {
        return raidFriend;
    }

    public static long raidFriendAt() {
        return raidFriendAt;
    }

    /** The friend's raid notice was opened: it goes away, whether you join or not. */
    public static void raidFriendSeen() {
        raidFriendAt = 0;
        chatutilities.core.Notices.dismiss(chatutilities.core.Notices.Kind.RAID);
    }

    /** A friend just opened or joined a raid with room: a notice to ask to join, unless you are in one. */
    private static void friendRaid(Friend f) {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
        mc.execute(() -> {
            if (chatutilities.core.raids.RaidParty.lobby(chatutilities.core.ChatUtilitiesCore.self()) != null) {
                return;
            }
            raidFriend = f.name();
            raidFriendAt = System.currentTimeMillis();
            chatutilities.core.Notices.push(chatutilities.core.Notices.Kind.RAID, "\u2665 " + f.name() + " EST\u00c1 EN RAID",
                    (f.raid().stars() > 0 ? f.raid().stars() + "\u2605 " : "") + (f.raid().pokemon().isEmpty() ? "Raid" : f.raid().pokemon())
                            + (f.raid().max() > 0 ? " \u00b7 " + f.raid().members() + "/" + f.raid().max() : ""));
        });
    }

    public static Snapshot snapshot() {
        return snapshot;
    }

    public static Notice notice() {
        return notice;
    }

    public static long lastIncomingAt() {
        return lastIncomingAt;
    }

    /** Player of the newest friend request, or "" when the newest notice is a "new PC" alert. */
    private static volatile String lastIncomingName = "";

    public static String lastIncomingName() {
        return lastIncomingName;
    }

    /** What the newest friends notice is about. */
    public enum IncomingKind { DEVICE, REQUEST, ACCEPTED, PENDING }

    private static volatile IncomingKind lastIncomingKind = IncomingKind.REQUEST;
    /** Requests waiting when you connected (for the PENDING notice). */
    private static volatile int pendingAtLogin;
    /** Players you had asked, and your friends, in the last state: to see who accepted. */
    private static final Set<String> lastOutgoing = new HashSet<>();
    private static final Set<String> lastFriends = new HashSet<>();

    public static IncomingKind lastIncomingKind() {
        return lastIncomingKind;
    }

    public static int pendingAtLogin() {
        return pendingAtLogin;
    }

    public static boolean isFriend(String name) {
        Snapshot s = snapshot;
        if (s == null || name == null) {
            return false;
        }
        for (Friend f : s.friends()) {
            if (f.name().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    public static String serverUrl() {
        String custom = ModConfig.get().friendsServer;
        String url = custom == null || custom.isBlank() ? builtInServer() : custom.strip();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    /** Inside DiosesMon: its address, or (when joined through its own launcher button) its /raids command. */
    public static boolean inDiosesMon() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getNetworkHandler() == null || mc.isInSingleplayer()) {
            return false;
        }
        ServerInfo entry = mc.getCurrentServerEntry();
        if (entry != null && entry.address != null && entry.address.toLowerCase(Locale.ROOT).contains("diosesmon")) {
            return true;
        }
        return ServerCommands.support("raids") == ServerCommands.Support.YES;
    }

    // ---------- lifecycle (render thread) ----------

    /** True once the game server greeted this player after a successful login (see {@link Gate}). */
    private static volatile boolean loggedIn;
    /** Last time {@link #inDiosesMon()} was true: a server switch inside the network can hide it for a moment. */
    private static long insideAt;
    /** Session token of the last login, reused for reconnects until it expires (saves a login each time). */
    private static volatile String sessionToken;
    private static volatile String sessionName;
    private static volatile long sessionUntil;

    /** A system line from the game server: the greeting after login opens the friends connection. */
    public static void onServerLine(String clean) {
        if (!loggedIn && Gate.opens(clean, ChatUtilitiesCore.self())) {
            loggedIn = true;
            retryAt = 0;
        }
    }

    /** The game server greeted this player after login. */
    public static boolean loggedIn() {
        return loggedIn;
    }

    /** Inside DiosesMon but still in the login room. */
    public static boolean awaitingLogin() {
        return !loggedIn && inDiosesMon();
    }

    public static void tick() {
        ModConfig cfg = ModConfig.get();
        if (!cfg.friendsEnabled) {
            stop(Status.DISABLED);
            return;
        }
        String url = serverUrl();
        if (url.isEmpty()) {
            stop(Status.NOT_CONFIGURED);
            return;
        }
        long now = System.currentTimeMillis();
        boolean inside = inDiosesMon();
        if (inside) {
            insideAt = now;
        }
        // Not inside for 30 s in a row (or logged out): close. A short gap (server switch) keeps the socket.
        if (!loggedIn || (!inside && now - insideAt > 30_000L)) {
            stop(Status.WAITING);
            return;
        }
        if (inside && socket == null && !busy && now >= retryAt) {
            startConnect(url);
        }
        ticks++;
        if (socket != null && ticks % 20 == 0) {
            publishRaid();
            publishPlace();
        }
        if (socket != null && ticks % 600 == 0) {
            WebSocket w = socket;
            IO.execute(() -> sendNow(w, "ping"));
        }
    }

    /** Sends the raid again right away (after "Mostrar mi raid" was switched). */
    public static void refreshRaid() {
        forceRaid = true;
    }

    /** Leaving the server or closing the game. */
    public static void disconnect() {
        loggedIn = false;
        stop(Status.WAITING);
        Groups.disconnect();
    }

    /** "Reintentar" in the panel. */
    public static void retryNow() {
        retryAt = 0;
        failures = 0;
        if (status == Status.ERROR) {
            status = Status.CONNECTING;
        }
    }

    private static void stop(Status next) {
        generation++;
        WebSocket w = socket;
        socket = null;
        if (w != null) {
            IO.execute(() -> {
                try {
                    w.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(3, TimeUnit.SECONDS);
                } catch (Exception e) {
                    w.abort();
                }
            });
        }
        if (status != next || snapshot != null) {
            snapshot = null;
            seenIncoming.clear();
            lastOutgoing.clear();
            lastFriends.clear();
            seenInit = false;
            lastRaidSig = null;
        }
        if (status != Status.ERROR || next != Status.WAITING) {
            status = next;
        }
        retryAt = 0;
    }

    private static void startConnect(String url) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Session session = mc.getSession();
        String name = ChatUtilitiesCore.self();
        if (session == null || name.isEmpty()) {
            return;
        }
        UUID uuid = session.getUuidOrNull();
        String token = session.getAccessToken();
        LOG.info("Cuenta de Minecraft: tipo {}, uuid {}", session.getAccountType(), uuid == null ? "ninguno" : "sí");
        int gen = generation;
        busy = true;
        status = Status.CONNECTING;
        IO.execute(() -> {
            try {
                connect(url, name, uuid, token, gen);
            } catch (Exception e) {
                LOG.warn("No se pudo conectar con el servidor de amigos: {}", e.toString());
                fail(gen, "No se pudo conectar con el servidor de amigos.", backoff());
            } finally {
                busy = false;
            }
        });
    }

    private static long backoff() {
        failures = Math.min(failures + 1, 6);
        return 5_000L * (1L << failures);
    }

    private static void fail(int gen, String message, long retryIn) {
        if (gen != generation) {
            return;
        }
        socket = null;
        error = message;
        status = Status.ERROR;
        retryAt = System.currentTimeMillis() + retryIn;
    }

    private record Reply(int status, JsonObject body) {
    }

    private static Reply post(String url, JsonObject body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        JsonObject json;
        try {
            json = JsonParser.parseString(res.body()).getAsJsonObject();
        } catch (RuntimeException e) {
            json = new JsonObject();
        }
        return new Reply(res.statusCode(), json);
    }

    private static void connect(String url, String name, UUID uuid, String token, int gen) throws Exception {
        String saved = sessionToken;
        if (saved != null && name.equalsIgnoreCase(sessionName) && System.currentTimeMillis() < sessionUntil) {
            try {
                if (openSocket(url, saved, gen)) {
                    return;
                }
            } catch (Exception e) {
                // Expired or refused: log in again below.
            }
            if (gen != generation) {
                return;
            }
            sessionToken = null;
        }
        Reply ch = post(url + "/v1/challenge", new JsonObject());
        if (ch.status() != 200 || !ch.body().has("nonce")) {
            fail(gen, message(ch, "El servidor de amigos no responde."), backoff());
            return;
        }
        String nonce = ch.body().get("nonce").getAsString();
        JsonObject proof = uuid != null && token != null && !token.isBlank() ? premiumProof(name, uuid, token, nonce) : null;
        FriendsIdentity.Device device = FriendsIdentity.get(name);
        JsonObject login = new JsonObject();
        login.addProperty("name", name);
        if (proof != null) {
            login.add("proof", proof);
        }
        login.addProperty("nonce", nonce);
        if (device != null) {
            login.addProperty("deviceId", device.id());
            login.addProperty("secret", device.secret());
        }
        Reply r = post(url + "/v1/login", login);
        if (r.status() != 200) {
            long wait = r.status() == 403 ? 10 * 60_000L : r.status() == 429 ? 2 * 60_000L : backoff();
            LOG.warn("Inicio de sesión en Amigos rechazado ({}): {}", r.status(), message(r, ""));
            fail(gen, message(r, "No se pudo iniciar sesión en Amigos."), wait);
            return;
        }
        JsonObject b = r.body();
        LOG.info("Amigos conectado como {} (premium: {}, verificación: {})", s(b, "name"), b(b, "premium"),
                s(b, "premiumCheck"));
        if (b.has("secret") && !b.get("secret").isJsonNull()) {
            FriendsIdentity.put(name, new FriendsIdentity.Device(b.get("deviceId").getAsString(), b.get("secret").getAsString()));
        }
        String session = b.get("token").getAsString();
        sessionToken = session;
        sessionName = name;
        sessionUntil = System.currentTimeMillis() + 11 * 3_600_000L; // the server keeps it 12 h
        openSocket(url, session, gen);
    }

    /** Opens the socket with a session token; false when this attempt is no longer current. */
    private static boolean openSocket(String url, String session, int gen) throws Exception {
        String ws = url.replaceFirst("^http", "ws") + "/v1/ws?token=" + session
                + (ModConfig.get().appearOffline ? "&hide=1" : "")
                + "&ver=" + java.net.URLEncoder.encode(chatutilities.core.update.Updater.currentVersion(), StandardCharsets.UTF_8);
        WebSocket w = HTTP.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .buildAsync(URI.create(ws), new Listener(gen))
                .get(20, TimeUnit.SECONDS);
        if (gen != generation) {
            w.abort();
            return false;
        }
        lastLobby = 0;
        socket = w;
        ModPresence.soon();
        IO.execute(() -> chatutilities.core.trade.Trade.refreshNotes(true));
        IO.execute(Groups::onConnect);
        failures = 0;
        error = "";
        forceRaid = true;
        status = Status.ONLINE;
        // The event list right away, so the "new event" pop-up is ready when the panel opens.
        IO.execute(chatutilities.core.events.Events::onConnect);
        return true;
    }

    /**
     * Premium proof without calling Mojang from the friends server, which Mojang refuses: every
     * premium client gets a profile key signed by Mojang (the one used for chat signing). We send
     * that signed public key and sign the server's nonce with the private key. Neither the private
     * key nor the Microsoft token leave this PC.
     */
    private static JsonObject premiumProof(String name, UUID uuid, String token, String nonce) {
        try {
            KeyMaterial key = gameKey();
            if (key == null) {
                // Mods like No Chat Reports turn the game's profile key off: ask Mojang for it
                // directly, from this PC, the same request the game itself makes.
                key = certificateKey(token);
            }
            if (key == null) {
                LOG.info("Sin clave de perfil de Mojang: inicio de sesión no premium.");
                return null;
            }
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(key.privateKey());
            sig.update(("chatutilities-amigos:" + nonce + ":" + name).getBytes(StandardCharsets.UTF_8));
            Base64.Encoder b64 = Base64.getEncoder();
            JsonObject p = new JsonObject();
            p.addProperty("uuid", uuid.toString().replace("-", ""));
            p.addProperty("key", b64.encodeToString(key.publicKey()));
            p.addProperty("expires", key.expiresAt());
            p.addProperty("keySig", b64.encodeToString(key.keySignature()));
            p.addProperty("sig", b64.encodeToString(sig.sign()));
            return p;
        } catch (Exception e) {
            LOG.info("No se pudo crear la prueba premium: {}", e.toString());
            return null;
        }
    }

    private record KeyMaterial(java.security.PrivateKey privateKey, byte[] publicKey, long expiresAt, byte[] keySignature) {
    }

    private static KeyMaterial gameKey() {
        try {
            Optional<PlayerKeyPair> pair = MinecraftClient.getInstance().getProfileKeys().fetchKeyPair()
                    .get(20, TimeUnit.SECONDS);
            if (pair.isEmpty()) {
                return null;
            }
            PlayerPublicKey.PublicKeyData data = pair.get().publicKey().data();
            return new KeyMaterial(pair.get().privateKey(), data.key().getEncoded(), data.expiresAt().toEpochMilli(),
                    data.keySignature());
        } catch (Exception e) {
            return null;
        }
    }

    /** Cached for the whole game session; Mojang's certificates last about two days. */
    private static KeyMaterial certificate;

    private static KeyMaterial certificateKey(String token) throws Exception {
        if (certificate != null && certificate.expiresAt() > System.currentTimeMillis() + 60_000L) {
            return certificate;
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.minecraftservices.com/player/certificates"))
                .timeout(Duration.ofSeconds(15))
                .header("authorization", "Bearer " + token)
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            LOG.info("Mojang no entregó la clave de perfil: HTTP {}", res.statusCode());
            return null;
        }
        JsonObject body = JsonParser.parseString(res.body()).getAsJsonObject();
        JsonObject pair = body.getAsJsonObject("keyPair");
        java.security.KeyFactory rsa = java.security.KeyFactory.getInstance("RSA");
        java.security.PrivateKey priv = rsa.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pem(pair.get("privateKey").getAsString())));
        byte[] pub = pem(pair.get("publicKey").getAsString());
        long expires = java.time.Instant.parse(body.get("expiresAt").getAsString()).toEpochMilli();
        byte[] keySig = Base64.getDecoder().decode(body.get("publicKeySignatureV2").getAsString());
        certificate = new KeyMaterial(priv, pub, expires, keySig);
        return certificate;
    }

    private static byte[] pem(String text) {
        return Base64.getMimeDecoder().decode(text.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", ""));
    }

    private static String message(Reply r, String fallback) {
        JsonElement e = r.body().get("error");
        return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
    }

    // ---------- incoming ----------

    private static final class Listener implements WebSocket.Listener {
        private final int gen;
        private final StringBuilder buffer = new StringBuilder();

        Listener(int gen) {
            this.gen = gen;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String text = buffer.toString();
                buffer.setLength(0);
                if (gen == generation) {
                    try {
                        handle(text);
                    } catch (RuntimeException ignored) {
                        // Malformed message: skip it.
                    }
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int code, String reason) {
            if (gen == generation) {
                if (code == 4003) {
                    fail(gen, reason == null || reason.isBlank() ? "Acceso denegado." : reason + ".", 10 * 60_000L);
                } else {
                    fail(gen, "Conexión perdida. Reconectando…", backoff());
                }
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            fail(gen, "Conexión perdida. Reconectando…", backoff());
        }
    }

    private static void handle(String text) {
        if (!text.startsWith("{")) {
            return; // "pong"
        }
        JsonObject m = JsonParser.parseString(text).getAsJsonObject();
        String t = s(m, "t");
        MinecraftClient mc = MinecraftClient.getInstance();
        switch (t) {
            case "state" -> {
                Snapshot snap = parse(m);
                mc.execute(() -> onState(snap));
            }
            case "joinreq" -> {
                String name = s(m, "name");
                mc.execute(() -> {
                    RaidParty.addFriendRequest(name);
                    Notifier.play(Notifier.Category.RAID_INVITE);
                    notice = new Notice(name + " (amigo) quiere unirse a tu raid.", false, System.currentTimeMillis());
                });
            }
            case "reply" -> {
                String from = s(m, "from");
                String h = s(m, "h");
                String qs = s(m, "qs");
                String qh = s(m, "qh");
                mc.execute(() -> chatutilities.core.chat.Replies.onMeta(from, h, qs, qh));
            }
            case "poke" -> {
                String from = s(m, "from");
                String ch = s(m, "ch");
                com.google.gson.JsonElement card = m.get("card");
                mc.execute(() -> chatutilities.core.pokemon.PokeShares.onReceive(from, ch, card));
            }
            case "cfg.ok" -> chatutilities.core.config.Backup.onSaved();
            case "cfg.err" -> chatutilities.core.config.Backup.onRefused(s(m, "text"));
            case "cfg" -> chatutilities.core.config.Backup.onLoaded(l(m, "at"), s(m, "z"));
            case "poke.off" -> ModPresence.set(s(m, "to"), false);
            case "board" -> {
                if (m.has("items") && m.get("items").isJsonArray()) {
                    chatutilities.core.trade.Trade.onBoard(m.getAsJsonArray("items"));
                }
            }
            case "listing" -> chatutilities.core.trade.Trade.onListing(m.get("id").getAsLong(), m.get("card"));
            case "listing.ok" -> chatutilities.core.trade.Trade.onChanged();
            case "listing.gone" -> chatutilities.core.trade.Trade.onGone(m.has("id") ? m.get("id").getAsLong() : 0);
            case "notes" -> {
                if (m.has("items") && m.get("items").isJsonArray()) {
                    chatutilities.core.trade.Trade.onNotes(m.getAsJsonArray("items"));
                }
            }
            case "note.new" -> {
                chatutilities.core.trade.Trade.onNoteNew(s(m, "from"));
            }
            case "want.hit" -> chatutilities.core.trade.Trade.notify("LO QUE BUSCAS",
                    s(m, "by") + " publicó " + s(m, "what"));
            case "mod.on", "mod.off" -> ModPresence.change(s(m, "name"), t.equals("mod.on"));
            case "mods" -> {
                java.util.List<String> on = new java.util.ArrayList<>();
                if (m.has("on") && m.get("on").isJsonArray()) {
                    for (com.google.gson.JsonElement n : m.getAsJsonArray("on")) {
                        on.add(n.getAsString());
                    }
                }
                ModPresence.setAll(on);
            }
            case "who" -> {
                for (String k : new String[]{"on", "off"}) {
                    if (m.has(k) && m.get(k).isJsonArray()) {
                        for (com.google.gson.JsonElement n : m.getAsJsonArray(k)) {
                            ModPresence.set(n.getAsString(), k.equals("on"));
                        }
                    }
                }
            }
            case "profile" -> {
                String name = s(m, "name");
                com.google.gson.JsonElement data = m.get("data");
                long up = m.has("updated") ? m.get("updated").getAsLong() : 0;
                mc.execute(() -> chatutilities.core.profile.Profiles.onProfile(name, data, up));
                scanIn(mc, name, m);
            }
            case "scan" -> scanIn(mc, s(m, "name"), m);
            case "ally.mark" -> chatutilities.core.chat.AllyMarks.onRemote(s(m, "by"), s(m, "h"));
            case "events" -> mc.execute(() -> chatutilities.core.events.Events.onEvents(m));
            case "event.new" -> {
                String by = s(m, "by");
                String title = s(m, "title");
                mc.execute(() -> chatutilities.core.events.Events.onNew(by, title));
            }
            case "event.upd" -> mc.execute(chatutilities.core.events.Events::onChanged);
            case "event.pending" -> {
                String by = s(m, "by");
                String title = s(m, "title");
                mc.execute(() -> chatutilities.core.events.Events.onPending(by, title));
            }
            case "grp.list" -> {
                if (m.has("groups") && m.get("groups").isJsonArray()) {
                    com.google.gson.JsonArray a = m.getAsJsonArray("groups");
                    mc.execute(() -> Groups.onList(a));
                }
            }
            case "grp.made" -> {
                long id = m.get("id").getAsLong();
                mc.execute(() -> Groups.onMade(id));
            }
            case "grp.inv" -> {
                String from = s(m, "from");
                String name = s(m, "name");
                mc.execute(() -> Groups.onInvite(from, name));
            }
            case "grp.msg" -> {
                long id = m.get("id").getAsLong();
                long mid = m.get("mid").getAsLong();
                String from = s(m, "from");
                long at = m.get("at").getAsLong();
                JsonObject d = m.getAsJsonObject("d");
                mc.execute(() -> Groups.onMessage(id, mid, from, at, d));
            }
            case "grp.hist" -> {
                long id = m.get("id").getAsLong();
                com.google.gson.JsonArray items = m.getAsJsonArray("items");
                mc.execute(() -> Groups.onHistory(id, items));
            }
            case "listing.new" -> {
                String by = s(m, "by");
                String k = s(m, "k");
                String what = s(m, "what");
                if (!chatutilities.core.chat.Blocks.ignored(by)) {
                    String line = switch (k) {
                        case "want" -> by + " busca " + what;
                        case "service" -> by + " ofrece un servicio" + (what.isEmpty() ? "" : ": " + what);
                        default -> by + " publicó " + (what.isEmpty() ? "una oferta" : what);
                    };
                    mc.execute(() -> chatutilities.core.Notices.push(chatutilities.core.Notices.Kind.LISTING,
                            "NUEVA OFERTA EN COMERCIO", line));
                }
            }
            case "profile.ok" -> notice = new Notice("Perfil guardado.", false, System.currentTimeMillis());
            case "info", "err" -> {
                String said = s(m, "text");
                notice = new Notice(said, t.equals("err"), System.currentTimeMillis());
                if (System.currentTimeMillis() - lastJoinAt < 8_000L) {
                    // The answer to Unirme: shown on screen too, the panel may be closed by now.
                    lastJoinAt = 0;
                    if (t.equals("err")) {
                        joinAsked.clear();
                    }
                    mc.execute(() -> chatutilities.core.ChatUtilitiesCore.notice(
                            chatutilities.core.ChatUtilitiesCore.QuickKind.INFO, said));
                }
            }
            default -> {
            }
        }
    }

    private static void onState(Snapshot snap) {
        boolean fresh = false;
        for (Device d : snap.alerts()) {
            if (seenIncoming.add("dev:" + d.id()) && seenInit) {
                fresh = true;
                lastIncomingName = "";
                lastIncomingKind = IncomingKind.DEVICE;
            }
        }
        for (Person p : snap.incoming()) {
            if (seenIncoming.add(p.code()) && seenInit) {
                fresh = true;
                lastIncomingName = p.name();
                lastIncomingKind = IncomingKind.REQUEST;
            }
        }
        // Someone you had asked accepted: they are now in your list.
        java.util.Set<String> friendsNow = new HashSet<>();
        for (Friend f : snap.friends()) {
            String k = f.name().toLowerCase(java.util.Locale.ROOT);
            friendsNow.add(k);
            if (seenInit && !lastFriends.contains(k) && lastOutgoing.contains(k)) {
                fresh = true;
                lastIncomingName = f.name();
                lastIncomingKind = IncomingKind.ACCEPTED;
            }
        }
        // Requests that arrived while you were away: one notice when you connect.
        if (!seenInit && !snap.incoming().isEmpty()) {
            fresh = true;
            pendingAtLogin = snap.incoming().size();
            lastIncomingName = snap.incoming().get(0).name();
            lastIncomingKind = IncomingKind.PENDING;
        }
        lastFriends.clear();
        lastFriends.addAll(friendsNow);
        lastOutgoing.clear();
        for (Person p : snap.outgoing()) {
            lastOutgoing.add(p.name().toLowerCase(java.util.Locale.ROOT));
        }
        Snapshot before = snapshot;
        if (seenInit && before != null) {
            java.util.Set<String> hadRaid = new HashSet<>();
            for (Friend f : before.friends()) {
                if (f.online() && f.raid() != null) {
                    hadRaid.add(f.name().toLowerCase(java.util.Locale.ROOT));
                }
            }
            for (Friend f : snap.friends()) {
                if (f.online() && f.raid() != null && f.raid().joinable()
                        && !hadRaid.contains(f.name().toLowerCase(java.util.Locale.ROOT))) {
                    friendRaid(f);
                }
            }
        }
        seenInit = true;
        snapshot = snap;
        if (fresh) {
            lastIncomingAt = System.currentTimeMillis();
            Notifier.play(Notifier.Category.PRIVATE);
        }
    }

    private static String s(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static long l(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? 0L : e.getAsLong();
    }

    private static boolean b(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    private static List<Person> people(JsonObject m, String key) {
        List<Person> out = new ArrayList<>();
        JsonArray a = m.has(key) && m.get(key).isJsonArray() ? m.getAsJsonArray(key) : new JsonArray();
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            out.add(new Person(s(o, "name"), s(o, "code"), l(o, "at")));
        }
        return out;
    }

    private static Snapshot parse(JsonObject m) {
        JsonObject me = m.getAsJsonObject("me");
        List<Friend> friends = new ArrayList<>();
        for (JsonElement e : m.getAsJsonArray("friends")) {
            JsonObject o = e.getAsJsonObject();
            Raid raid = null;
            if (o.has("raid") && o.get("raid").isJsonObject()) {
                JsonObject r = o.getAsJsonObject("raid");
                raid = new Raid((int) l(r, "stars"), s(r, "pokemon"), (int) l(r, "members"), (int) l(r, "max"), s(r, "state"));
            }
            friends.add(new Friend(s(o, "name"), s(o, "code"), b(o, "online"), raid, (int) l(o, "lobby")));
        }
        // Online first, then raids, then by name.
        friends.sort((x, y) -> {
            if (x.online() != y.online()) {
                return x.online() ? -1 : 1;
            }
            if ((x.raid() != null) != (y.raid() != null)) {
                return x.raid() != null ? -1 : 1;
            }
            return x.name().compareToIgnoreCase(y.name());
        });
        List<Device> devices = new ArrayList<>();
        for (JsonElement e : m.getAsJsonArray("devices")) {
            JsonObject o = e.getAsJsonObject();
            devices.add(new Device(s(o, "id"), l(o, "created"), l(o, "lastSeen"), b(o, "alert"), b(o, "online")));
        }
        return new Snapshot(s(me, "name"), s(me, "code"), b(me, "premium"), b(me, "locked"), l(me, "allowUntil"),
                b(me, "admin"), s(m, "device"), friends, people(m, "incoming"), people(m, "outgoing"),
                people(m, "blocked"), devices);
    }

    // ---------- outgoing ----------

    private static void sendNow(WebSocket w, String text) {
        try {
            w.sendText(text, true).get(10, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // The listener reports the lost connection.
        }
    }

    /** Sends any message to the friends server; false when not connected. */
    public static boolean raw(JsonObject message) {
        return send(message);
    }

    private static boolean send(JsonObject message) {
        WebSocket w = socket;
        if (w == null) {
            notice = new Notice("Sin conexión con el servidor de amigos.", true, System.currentTimeMillis());
            return false;
        }
        String text = message.toString();
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    /**
     * Fingerprint of a reply for the other mod users: who answered, the hash of the message and
     * the author and hash of the quoted one. No text. Silent when not connected.
     */
    /**
     * Sends a Pokémon card: {@code channel} "pm" to the player {@code to}, or "clan" to every mod
     * user (each one decides whether the sender is in its clan). False when not connected.
     */
    /** Asks for everyone connected with the mod (answered with "mods"). */
    public static void mods() {
        WebSocket w = socket;
        if (w == null) {
            return;
        }
        String text = msg("mods").toString();
        IO.execute(() -> sendNow(w, text));
    }

    /** Asks which of these players are connected with the mod (answered with "who"). */
    public static void who(java.util.List<String> names) {
        WebSocket w = socket;
        if (w == null) {
            return;
        }
        JsonObject o = msg("who");
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        names.forEach(a::add);
        o.add("names", a);
        String text = o.toString();
        IO.execute(() -> sendNow(w, text));
    }

    /** A trade board message ("board", "listing.add", "note.add"…). False when not connected. */
    public static boolean tradeAsk(String type, JsonObject fields) {
        WebSocket w = socket;
        if (w == null) {
            return false;
        }
        JsonObject o = msg(type);
        if (fields != null) {
            fields.entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
        }
        String text = o.toString();
        if (text.length() > 4500) {
            return false;
        }
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    /** Saves your profile book on the server. False when not connected. */
    /** Appear offline to friends, or online again; applied at once on this connection. */
    public static void appearOffline(boolean on) {
        JsonObject o = new JsonObject();
        o.addProperty("t", "hide");
        o.addProperty("on", on);
        raw(o);
    }

    public static boolean profileSet(JsonObject data) {
        WebSocket w = socket;
        if (w == null) {
            return false;
        }
        JsonObject o = msg("profile.set");
        o.add("data", data);
        String text = o.toString();
        if (text.length() > 16000) {
            return false;
        }
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    /** A shared scan in a "profile" or "scan" message: kept when newer than ours. */
    private static void scanIn(MinecraftClient mc, String name, JsonObject m) {
        if (name == null || !m.has("scan") || !m.get("scan").isJsonObject()) {
            return;
        }
        JsonObject d = m.getAsJsonObject("scan");
        long at = m.has("scanAt") ? m.get("scanAt").getAsLong() : 0;
        mc.execute(() -> chatutilities.core.profile.ScanStats.onShared(name, d, at));
    }

    /** Shares the numbers of a Pokédex scan of a player, so they and others see them in the profile. */
    public static void scanPut(String name, JsonObject d) {
        WebSocket w = socket;
        if (w == null) {
            return;
        }
        JsonObject o = msg("scan.put");
        o.addProperty("name", name);
        o.add("d", d);
        String text = o.toString();
        IO.execute(() -> sendNow(w, text));
    }

    /** Asks for a player's profile book (answered with "profile"). False when not connected. */
    public static boolean profileGet(String name) {
        WebSocket w = socket;
        if (w == null) {
            return false;
        }
        JsonObject o = msg("profile.get");
        o.addProperty("name", name);
        String text = o.toString();
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    public static boolean poke(String channel, String to, JsonObject card) {
        WebSocket w = socket;
        if (w == null) {
            return false;
        }
        JsonObject o = msg("poke");
        o.addProperty("ch", channel);
        o.addProperty("to", to);
        o.add("card", card);
        String text = o.toString();
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    public static void reply(String h, String quotedSender, String qh) {
        WebSocket w = socket;
        if (w == null) {
            return;
        }
        JsonObject o = msg("reply");
        o.addProperty("h", h);
        o.addProperty("qs", quotedSender);
        o.addProperty("qh", qh);
        String text = o.toString();
        IO.execute(() -> sendNow(w, text));
    }

    private static JsonObject msg(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("t", type);
        return o;
    }

    private static boolean withCode(String type, String code) {
        JsonObject o = msg(type);
        o.addProperty("code", code);
        return send(o);
    }

    /** Friend request by friend code ("Name-AB12") or by name. */
    public static boolean add(String codeOrName) {
        JsonObject o = msg("add");
        o.addProperty("to", codeOrName.strip());
        return send(o);
    }

    public static boolean accept(String code) {
        return withCode("accept", code);
    }

    public static boolean decline(String code) {
        return withCode("decline", code);
    }

    public static boolean cancel(String code) {
        return withCode("cancel", code);
    }

    public static boolean remove(String code) {
        return withCode("remove", code);
    }

    public static boolean block(String code) {
        return withCode("block", code);
    }

    public static boolean unblock(String code) {
        return withCode("unblock", code);
    }

    /** Ask a friend who is hosting a raid to invite you. */
    /** Friends whose raid you asked to join, by friend code, with when (the button turns into "Pedido"). */
    private static final java.util.Map<String, Long> joinAsked = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile long lastJoinAt;
    /** How long the request counts as sent: the friend has that long to invite you. */
    public static final long JOIN_WAIT_MS = 90_000L;

    /** Asks a friend who leads a raid to invite you; the server's answer comes as a floating notice. */
    public static boolean join(String code) {
        return join(code, "");
    }

    /** Same, with the friend's name for the notice shown at once ("Pidiendo a X que te invite…"). */
    public static boolean join(String code, String name) {
        boolean ok = withCode("join", code);
        if (ok) {
            long now = System.currentTimeMillis();
            joinAsked.put(code, now);
            lastJoinAt = now;
            chatutilities.core.ChatUtilitiesCore.notice(chatutilities.core.ChatUtilitiesCore.QuickKind.INFO,
                    name == null || name.isEmpty() ? "Pidiendo que te inviten a la raid\u2026"
                            : "Pidiendo a " + name + " que te invite a su raid\u2026");
        } else {
            chatutilities.core.ChatUtilitiesCore.notice(chatutilities.core.ChatUtilitiesCore.QuickKind.INFO,
                    "Sin conexi\u00f3n con Amigos. Int\u00e9ntalo en un momento.");
        }
        return ok;
    }

    /** True while a request to join this friend's raid is waiting. */
    public static boolean joinAsked(String code) {
        Long at = code == null ? null : joinAsked.get(code);
        return at != null && System.currentTimeMillis() - at < JOIN_WAIT_MS;
    }

    public static boolean deviceOk(String id) {
        JsonObject o = msg("dev.ok");
        o.addProperty("id", id);
        return send(o);
    }

    /** "No fui yo": blocks that PC and locks the account to known PCs. */
    public static boolean deviceBlock(String id) {
        JsonObject o = msg("dev.block");
        o.addProperty("id", id);
        return send(o);
    }

    public static boolean deviceRemove(String id) {
        JsonObject o = msg("dev.remove");
        o.addProperty("id", id);
        return send(o);
    }

    public static boolean lock(boolean on) {
        JsonObject o = msg("lock");
        o.addProperty("on", on);
        return send(o);
    }

    public static boolean allowNewDevice() {
        return send(msg("allow"));
    }

    public static boolean admin(String op, String name) {
        JsonObject o = msg("admin");
        o.addProperty("op", op);
        o.addProperty("name", name);
        return send(o);
    }

    /** Lobby last told to the server (0 = none), and the last one read. */
    private static volatile int lastLobby;
    private static int seenLobby;

    /** Tells friends when you enter or leave a lobby, once the same place was read twice in a row. */
    private static void publishPlace() {
        int now = chatutilities.core.info.Place.lobby();
        boolean steady = now == seenLobby;
        seenLobby = now;
        if (!steady || now == lastLobby) {
            return;
        }
        lastLobby = now;
        JsonObject o = msg("place");
        o.addProperty("lobby", now);
        send(o);
    }

    /** Settings (packed text) kept with the account; the answer goes to Backup. False when not connected. */
    public static boolean settingsPut(String packed) {
        WebSocket w = socket;
        if (w == null) {
            return false;
        }
        // The server only takes a long message when it starts exactly like this.
        String text = "{\"t\":\"cfg.put\",\"z\":\"" + packed + "\"}";
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    public static boolean settingsGet() {
        WebSocket w = socket;
        if (w == null) {
            return false;
        }
        String text = msg("cfg.get").toString();
        IO.execute(() -> sendNow(w, text));
        return true;
    }

    /** Shares your raid (only while you lead one) with your friends when it changes. */
    private static void publishRaid() {
        String self = ChatUtilitiesCore.self();
        RaidParty.Lobby lobby = RaidParty.lobby(self);
        boolean host = lobby != null && RaidParty.isLeader(self) && ModConfig.get().shareRaid;
        String sig = host ? lobby.stars() + "|" + lobby.pokemon() + "|" + lobby.members().size() + "|"
                + lobby.maxPlayers() + "|" + lobby.state() : "";
        if (!forceRaid && sig.equals(lastRaidSig)) {
            return;
        }
        forceRaid = false;
        lastRaidSig = sig;
        JsonObject o = msg("raid");
        if (host) {
            JsonObject r = new JsonObject();
            r.addProperty("stars", lobby.stars());
            r.addProperty("pokemon", lobby.pokemon());
            r.addProperty("members", lobby.members().size());
            r.addProperty("max", lobby.maxPlayers());
            r.addProperty("state", lobby.state());
            o.add("raid", r);
        } else {
            o.add("raid", JsonNull.INSTANCE);
        }
        send(o);
    }
}
