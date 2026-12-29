package chatutilities.core;

import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.ChatHistoryStore;
import chatutilities.core.chat.ChatLog;
import chatutilities.core.chat.MessageClassifier;
import chatutilities.core.chat.MessageType;
import chatutilities.core.config.ModConfig;
import chatutilities.core.pay.PayHistory;
import chatutilities.core.sound.Notifier;
import chatutilities.core.players.PlayerDirectory;
import chatutilities.core.raids.RaidParty;
import chatutilities.core.tp.TeleportTracker;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.Text;

import java.nio.file.Path;

/**
 * Loader-independent hub. A loader module (Fabric now, Forge/NeoForge later) only has to
 * forward chat messages, connection events, ticks and HUD rendering here.
 */
public final class ChatUtilitiesCore {
    public static final String MOD_ID = "chatutilitiesdiosesmon";
    public static final ChatLog LOG = new ChatLog();
    public static final TeleportTracker TELEPORTS = new TeleportTracker();
    public static final PayHistory PAYS = new PayHistory();

    /** Last notification events, read by the HUD. */
    public static volatile long lastTpNotice;
    public static volatile ChatEntry lastMessageNotice;

    /** Last legendary spawn: species, biome and when it was announced. */
    public record Legend(String pokemon, String biome, long at) {
    }

    public static volatile Legend lastLegend;
    /** "... Apareció un nuevo Pokémon Legendario Suicune en el bioma Llanura." (verified in logs) */
    private static final java.util.regex.Pattern LEGEND_SPAWN = java.util.regex.Pattern.compile(
            "Apareci[oó]\\s+un\\s+nuevo\\s+Pok[eé]mon\\s+Legendario\\s+(.+?)\\s+en\\s+el\\s+bioma\\s+(.+?)\\s*\\.?$",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    public static volatile long lastMessageNoticeAt;

    /** Short floating confirmation for quick actions (AFK / FEED), from the server's reply. */
    public enum QuickKind { AFK_ON, AFK_OFF, FEED, HATCH, INFO, PAID, HEAL, TEAM, REPAIR, WAIT, NIGHT, NO }

    public record QuickNotice(QuickKind kind, String text, long at) {
    }

    public static volatile QuickNotice quickNotice;
    /** AFK state taken from the server's own replies, whoever triggered it. */
    public static volatile boolean afk;
    /** When the current AFK period started (epoch millis), 0 when not AFK. */
    public static volatile long afkSince;
    /** When AFK / FEED were last pressed in the panel; replies only show a notice after that. */
    private static volatile long afkAskedAt;
    private static volatile long feedAskedAt;
    private static final long QUICK_WINDOW_MS = 10_000L;
    private static RegistryWrapper.WrapperLookup registries;
    private static int saveTicks;

    private ChatUtilitiesCore() {
    }

    private static Path historyDir() {
        return ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("history");
    }

    /** Called once at start-up, after the config is loaded. */
    public static void init() {
        TELEPORTS.load(historyDir().resolve("tp.json"));
        PAYS.load(historyDir().resolve("pagos.json"));
    }

    /** Short floating notice from the mod itself (same look as the AFK / FEED replies). */
    public static void notice(QuickKind kind, String text) {
        quickNotice = new QuickNotice(kind, text, System.currentTimeMillis());
    }

    /** The panel's AFK / FEED button was pressed. */
    public static void quickRequested(String command) {
        long now = System.currentTimeMillis();
        if (command.equalsIgnoreCase("afk")) {
            afkAskedAt = now;
        } else if (command.equalsIgnoreCase("feed")) {
            feedAskedAt = now;
        }
    }

    /** Every command the player sends (typed or from the panel), without the slash. */
    public static void onCommand(String command) {
        long now = System.currentTimeMillis();
        TELEPORTS.onCommand(command, now);
        PAYS.onCommand(command, now);
        if (command.strip().matches("(?i)(?:\\w+:)?(?:nv|nightvision)(?:\\s.*)?")) {
            nightAt = now;
        }
        chatutilities.core.info.ServerLookups.onCommand(command, now);
        chatutilities.core.info.Protections.onCommand(command, now);
        chatutilities.ui.section.HomesSection.onCommand(command, now);
        java.util.regex.Matcher pm = PRIVATE_CMD.matcher(command.strip());
        if (pm.find()) {
            privateTo = pm.group(1);
            privateAt = now;
        }
    }

    /** "/msg name text" and the other private commands: who the last private went to. */
    private static final java.util.regex.Pattern PRIVATE_CMD = java.util.regex.Pattern.compile(
            "^(?:msg|tell|w|m|whisper|pm)\\s+([A-Za-z0-9_]{2,16})\\s+\\S", java.util.regex.Pattern.CASE_INSENSITIVE);
    /**
     * Server replies when a private could not be delivered. The network one has no name, so it is
     * tied to the private sent just before (verified in the logs).
     */
    private static final java.util.regex.Pattern OFFLINE_NETWORK = java.util.regex.Pattern.compile(
            "^El jugador no est[a\u00e1] conectado en ning[u\u00fa]n servidor", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern OFFLINE_NAMED = java.util.regex.Pattern.compile(
            "^(?:Jugador\\s+)?([A-Za-z0-9_]{2,16})\\s+no (?:est[a\u00e1] conectado|encontrado)\\.?$",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final long PRIVATE_REPLY_MS = 6_000L;
    private static volatile String privateTo = "";
    private static volatile long privateAt;

    /** A reply of the server saying the last private did not arrive: a short notice on screen. */
    private static void checkPrivateOffline(String clean, long now) {
        if (privateTo.isEmpty() || now - privateAt > PRIVATE_REPLY_MS || clean.contains("\u00bb")) {
            return;
        }
        java.util.regex.Matcher m;
        boolean hit = OFFLINE_NETWORK.matcher(clean).find()
                || (m = OFFLINE_NAMED.matcher(clean)).find() && m.group(1).equalsIgnoreCase(privateTo);
        if (hit) {
            notice(QuickKind.INFO, privateTo + " no est\u00e1 conectado");
            privateTo = "";
        }
    }

    public static String self() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc.getSession() == null ? "" : mc.getSession().getUsername();
    }

    /** System/plugin messages (most DiosesMon chat arrives this way). */
    public static void onGameMessage(Text message) {
        if (message == null) {
            return;
        }
        String clean = ChatText.clean(message.getString());
        if (clean.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        checkQuickReply(clean, now);
        checkReplies(clean, now);
        checkPrivateOffline(clean, now);
        PAYS.onLine(clean, now);
        chatutilities.core.info.ServerLookups.onLine(clean, now);
        chatutilities.core.info.Protections.onLine(clean, now);
        chatutilities.core.friends.FriendsService.onServerLine(clean);
        chatutilities.core.breeding.Breeding.onLine(clean, now);
        if (!clean.contains("\u00bb")) {
            chatutilities.core.legend.Legends.onLine(clean, now);
            java.util.regex.Matcher lm = LEGEND_SPAWN.matcher(clean);
            if (lm.find()) {
                lastLegend = new Legend(lm.group(1).strip(), lm.group(2).strip(), now);
                if (ModConfig.get().legendNotice) {
                    Notifier.play(Notifier.Category.LEGEND);
                }
            }
        }
        if (RaidParty.onLine(clean, self(), now)) {
            Notifier.play(Notifier.Category.RAID_INVITE);
        }
        TeleportTracker.Request request = TELEPORTS.observe(clean, now);
        if (request != null) {
            Notifier.play(Notifier.Category.TP);
        }
        if (request == null && chatutilities.core.chat.ServerFeed.onLine(clean, message, now, ChatUtilitiesCore::record)) {
            return;
        }
        MessageClassifier.Result r = MessageClassifier.classify(clean, self());
        if (request == null && chatutilities.core.chat.Blocks.hidden(r)) {
            return;
        }
        MessageType type = request != null ? MessageType.TELEPORT : r.type();
        record(new ChatEntry(now, type, r.sender(), r.peer(), r.body(), r.tag(), r.rank(),
                isSelf(r.sender()) && type != MessageType.PRIVATE_IN, message));
        if (request != null && ModConfig.get().tpNotifications) {
            lastTpNotice = now;
        }
    }

    /** Signed vanilla player chat. */
    public static void onChatMessage(Text message, String senderName) {
        if (message == null) {
            return;
        }
        String clean = ChatText.clean(message.getString());
        MessageClassifier.Result r = MessageClassifier.classify(clean, self());
        if (r.type() == MessageType.SYSTEM) {
            String sender = senderName == null ? "" : senderName;
            r = new MessageClassifier.Result(MessageType.PLAYER, sender, "", clean, "", "");
        }
        if (chatutilities.core.chat.Blocks.hidden(r)) {
            return;
        }
        record(new ChatEntry(System.currentTimeMillis(), r.type(), r.sender(), r.peer(), r.body(),
                r.tag(), r.rank(), isSelf(r.sender()) && r.type() != MessageType.PRIVATE_IN, message));
    }

    private static long lastRaidPing;
    private static long lastTradePing;

    /** A message made by the mod itself (a shared Pokémon card), handled like a chat line. */
    public static void inject(ChatEntry entry) {
        record(entry);
    }

    private static void record(ChatEntry entry) {
        if (!entry.type().isChat()) {
            return;
        }
        LOG.add(entry);
        chatutilities.core.chat.Replies.onEntry(entry);
        if (!entry.fromMe()) {
            boolean open = (entry.type() == MessageType.PLAYER || entry.type() == MessageType.CLAN)
                    && !entry.sender().isEmpty();
            chatutilities.core.raids.RaidChat.Info raid = open ? chatutilities.core.raids.RaidChat.raid(entry.body()) : null;
            if (entry.type() == MessageType.PRIVATE_IN) {
                if (!chatutilities.ui.section.ChatSection.viewing(entry)) {
                    Notifier.play(Notifier.Category.PRIVATE);
                }
            } else if (raid != null) {
                // A post the Raids tab picks up (same filter); at most one ping every 3 s. Posts of
                // players who have a raid (offer or sell one) use their own sound when it is set.
                if (entry.time() - lastRaidPing > 3000L) {
                    lastRaidPing = entry.time();
                    boolean has = raid.kind() == chatutilities.core.raids.RaidChat.Kind.OFFER
                            || raid.kind() == chatutilities.core.raids.RaidChat.Kind.TRADE;
                    Notifier.play(has && Notifier.tone(Notifier.Category.RAID_OFFER) != Notifier.Tone.NONE
                            ? Notifier.Category.RAID_OFFER : Notifier.Category.RAID_POST);
                }
            } else if (entry.type() == MessageType.PLAYER && chatutilities.core.raids.RaidChat.isTrade(entry.body())) {
                // Same filter as Comercio in the chat; at most one ping every 3 s.
                if (entry.time() - lastTradePing > 3000L) {
                    lastTradePing = entry.time();
                    Notifier.play(Notifier.Category.TRADE);
                }
            } else if (entry.type() == MessageType.CLAN && !chatutilities.ui.section.ChatSection.viewing(entry)) {
                Notifier.play(Notifier.Category.CLAN);
            }
        }
        ModConfig cfg = ModConfig.get();
        // Clan messages have their own HUD viewer; the toast is only for private messages.
        if (cfg.messageNotifications && cfg.notifyPrivate && entry.type() == MessageType.PRIVATE_IN) {
            lastMessageNotice = entry;
            lastMessageNoticeAt = entry.time();
        }
    }

    /**
     * Server replies verified in logs: "{@code <Name> ahora está AFK.}", "{@code <Name> ya no está AFK.}"
     * (sometimes prefixed with "(!)") and "{@code Hambre restaurada.}".
     */
    private static void checkQuickReply(String clean, long now) {
        String text = clean.replaceFirst("^\\(!\\)\\s*", "").strip();
        String me = self();
        if (!me.isEmpty() && text.equalsIgnoreCase(me + " ahora está AFK.")) {
            if (!afk) {
                afkSince = now;
            }
            afk = true;
        } else if (!me.isEmpty() && text.equalsIgnoreCase(me + " ya no está AFK.")) {
            afk = false;
            afkSince = 0;
        }
        boolean feedAsked = now - feedAskedAt < QUICK_WINDOW_MS;
        boolean afkAsked = now - afkAskedAt < QUICK_WINDOW_MS;
        if (feedAsked && (text.equalsIgnoreCase("Hambre restaurada.") || text.equalsIgnoreCase("Hambre restaurada"))) {
            feedAskedAt = 0;
            quickNotice = new QuickNotice(QuickKind.FEED, "Hambre restaurada", now);
        } else if (afkAsked && !me.isEmpty() && text.equalsIgnoreCase(me + " ahora está AFK.")) {
            afkAskedAt = 0;
            quickNotice = new QuickNotice(QuickKind.AFK_ON, "Te pusiste AFK", now);
        } else if (afkAsked && !me.isEmpty() && text.equalsIgnoreCase(me + " ya no está AFK.")) {
            afkAskedAt = 0;
            quickNotice = new QuickNotice(QuickKind.AFK_OFF, "Ya no estás AFK", now);
        }
    }

    /** An action on the protection you stand in was sent: what to say if the server does not refuse it. */
    private static volatile String protText;
    private static volatile long protAt;
    private static final long PROT_WAIT_MS = 1_500L;

    /** The wheel asked for something on the protection here; the notice waits for the server's answer. */
    public static void protectionAsked(String text) {
        protText = text;
        protAt = System.currentTimeMillis();
    }

    /** Night vision was asked for; its notice comes from the effect on the player. */
    private static volatile long nightAt;
    private static boolean night;

    private static void checkReplies(String clean, long now) {
        chatutilities.core.info.ServerReplies.Reply r = chatutilities.core.info.ServerReplies.read(clean);
        if (r == null) {
            return;
        }
        ModConfig cfg = ModConfig.get();
        boolean on = switch (r.kind()) {
            case PAID -> cfg.quickPaid;
            case HEAL, TEAM -> cfg.quickHeal;
            case REPAIR -> cfg.quickRepair;
            case WAIT -> cfg.quickWait;
            default -> now - protAt < 8_000L;
        };
        if (r.kind() == QuickKind.NO) {
            protText = null;
            protAt = 0;
        }
        if (on) {
            quickNotice = new QuickNotice(r.kind(), r.text(), now);
        }
    }

    private static void quickTick(long now) {
        String t = protText;
        if (t != null && now - protAt > PROT_WAIT_MS) {
            protText = null;
            quickNotice = new QuickNotice(QuickKind.INFO, t, now);
        }
        var p = MinecraftClient.getInstance().player;
        if (p == null) {
            return;
        }
        boolean has = p.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.NIGHT_VISION);
        if (has != night) {
            night = has;
            if (now - nightAt < 5_000L && ModConfig.get().quickNight) {
                quickNotice = new QuickNotice(QuickKind.NIGHT, has ? "Visión nocturna activada" : "Visión nocturna desactivada", now);
            }
        }
    }

    private static boolean isSelf(String name) {
        return name != null && !name.isEmpty() && name.equalsIgnoreCase(self());
    }

    public static void onJoin() {
        ClientPlayNetworkHandler handler = MinecraftClient.getInstance().getNetworkHandler();
        if (handler != null) {
            registries = handler.getRegistryManager();
            ChatHistoryStore.load(LOG, registries);
        }
        PlayerDirectory.reset();
        // Joining a server (also when the proxy moves you to the lobby or another server, which is
        // not a disconnect) starts outside AFK: the old AFK period belonged to the previous server.
        afk = false;
        afkSince = 0;
    }

    public static void onDisconnect() {
        saveHistory();
        TELEPORTS.disconnect();
        RaidParty.reset();
        chatutilities.core.breeding.Breeding.reset();
        chatutilities.ui.section.HomesSection.reset();
        chatutilities.core.info.Protections.reset();
        chatutilities.core.chat.Replies.reset();
        chatutilities.core.friends.FriendsService.disconnect();
        PlayerDirectory.reset();
        lastTpNotice = 0;
        lastMessageNotice = null;
        afk = false;
        afkSince = 0;
    }

    /** "mm:ss" or "h:mm:ss" since the start of the AFK period. */
    public static String afkElapsed() {
        long since = afkSince;
        if (!afk || since <= 0) {
            return "";
        }
        long s = Math.max(0, (System.currentTimeMillis() - since) / 1000);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format("%02d:%02d", s / 60, s % 60);
    }

    /** Game closing: save and wait for the files to be written. */
    public static void shutdown() {
        saveHistory();
        ModConfig.save();
        ChatHistoryStore.flush();
        chatutilities.core.friends.FriendsService.disconnect();
        Disk.flush();
    }

    /** Copies for another computer (see Backup): the returned part is slow and runs off the game thread. */
    public static Runnable exportChats(com.google.gson.JsonObject out, boolean privates, java.util.Set<String> peers, boolean clan) {
        return registries == null ? () -> { } : ChatHistoryStore.export(LOG, registries, out, privates, peers, clan);
    }

    public static java.util.function.IntSupplier importChats(com.google.gson.JsonObject chats) {
        return ChatHistoryStore.importer(LOG, registries, chats);
    }

    /** Chats can be copied once you have entered a server in this session. */
    public static boolean chatsReady() {
        return registries != null;
    }

    public static void saveHistory() {
        saveSmall(true);
        if (registries != null) {
            LOG.takeDirty();
            ChatHistoryStore.save(LOG, registries);
        }
    }

    /** TP and payment histories (small files). */
    private static void saveSmall(boolean force) {
        String tp = TELEPORTS.takeJson(force);
        if (tp != null) {
            Disk.write(historyDir().resolve("tp.json"), tp);
        }
        String pays = PAYS.takeJson(force);
        if (pays != null) {
            Disk.write(historyDir().resolve("pagos.json"), pays);
        }
    }

    public static void tick() {
        chatutilities.core.update.Updater.tick();
        chatutilities.core.breeding.Hatch.tick(MinecraftClient.getInstance());
        chatutilities.core.profile.ScanStats.tick(MinecraftClient.getInstance());
        if (++saveTicks >= 1200) {
            saveTicks = 0;
            chatutilities.core.commands.ServerCommands.logOnce();
            if (LOG.takeDirty() && registries != null) {
                ChatHistoryStore.save(LOG, registries);
            }
            saveSmall(false);
        }
        TELEPORTS.expire(System.currentTimeMillis());
        chatutilities.core.chat.ServerFeed.tick(System.currentTimeMillis(), ChatUtilitiesCore::record);
        RaidParty.tick(System.currentTimeMillis());
        chatutilities.core.friends.FriendsService.tick();
        chatutilities.core.breeding.Breeding.tick(chatutilities.core.friends.FriendsService.loggedIn());
        chatutilities.core.events.Events.tick(System.currentTimeMillis());
        chatutilities.core.live.Twitch.tick(System.currentTimeMillis());
        chatutilities.core.legend.LegendBar.tick(System.currentTimeMillis());
        chatutilities.core.info.Place.tick(System.currentTimeMillis());
        quickTick(System.currentTimeMillis());
        chatutilities.ui.section.HomesSection.watchClanMenu();
        PlayerDirectory.tick();
        PAYS.expire(System.currentTimeMillis());
        chatutilities.core.info.ServerLookups.tick(System.currentTimeMillis());
        chatutilities.core.info.Protections.tick(System.currentTimeMillis());
    }
}
