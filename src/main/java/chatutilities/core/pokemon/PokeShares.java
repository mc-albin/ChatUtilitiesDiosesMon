package chatutilities.core.pokemon;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.ChatLog;
import chatutilities.core.chat.MessageType;
import chatutilities.core.config.ModConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.text.Text;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pokémon cards shared in Privados, Clan and Alianza. Nothing goes to the game chat: the card
 * travels through the friends server and shows up as a message in the panel of the mod users.
 *
 * <p>Private cards go straight to that player. Clan cards go to every mod user; each one shows
 * it only when the sender is someone it has seen in its own clan chat (Clan) or in an ally's
 * (Alianza), so cards of other clans never appear.
 */
public final class PokeShares {
    private static final int KEEP = 300;
    /** Card of each message, by time, author and text; kept between sessions. */
    private static final Map<String, JsonObject> CARDS = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, JsonObject> e) {
            return size() > KEEP;
        }
    };
    private static final Map<String, PokeCard> PARSED = new HashMap<>();
    private static boolean loaded;
    private static long version;

    private PokeShares() {
    }

    private static String key(ChatEntry e) {
        return e.time() + "|" + e.sender().toLowerCase(Locale.ROOT) + "|" + e.peer().toLowerCase(Locale.ROOT);
    }

    /** The Pokémon card shown in a message, or null. */
    public static synchronized PokeCard of(ChatEntry e) {
        load();
        String k = key(e);
        JsonObject o = CARDS.get(k);
        if (o == null || o.has("k")) {
            return null;
        }
        return PARSED.computeIfAbsent(k, x -> PokeCard.fromJson(o));
    }

    /** The raw card (Pokémon or item) a message carries, to forward it as it is; null without one. */
    public static synchronized JsonObject cardJson(ChatEntry e) {
        load();
        JsonObject o = CARDS.get(key(e));
        return o == null ? null : o.deepCopy();
    }

    /** Link of the GIF a message carries (already checked, canonical), or null. */
    public static synchronized String gifOf(ChatEntry e) {
        load();
        JsonObject o = CARDS.get(key(e));
        return o == null ? null : gifUrl(o);
    }

    /** The GIF link of a card {@code {k:"gif", u:…}} when it is one the mod may download, else null. */
    public static String gifUrl(JsonObject card) {
        if (card == null || !card.has("k") || !"gif".equals(card.get("k").getAsString()) || !card.has("u")
                || !card.get("u").isJsonPrimitive()) {
            return null;
        }
        String u = card.get("u").getAsString();
        return chatutilities.core.gif.GifLinks.isCanonical(u) ? u : null;
    }

    /** A GIF card for a pasted link, or null when the link is not allowed. */
    public static JsonObject gifCard(String link) {
        String u = chatutilities.core.gif.GifLinks.canonical(link);
        if (u == null) {
            return null;
        }
        JsonObject o = new JsonObject();
        o.addProperty("k", "gif");
        o.addProperty("u", u);
        return o;
    }

    public static final String GIF_LINE = "GIF";

    /** True when the message carries a shared Pokémon or item. */
    public static synchronized boolean has(ChatEntry e) {
        load();
        return CARDS.containsKey(key(e));
    }

    private static final Map<String, net.minecraft.item.ItemStack> ITEMS = new HashMap<>();

    /** The item shown in a message, or null. */
    public static synchronized net.minecraft.item.ItemStack itemOf(ChatEntry e) {
        load();
        String k = key(e);
        JsonObject o = CARDS.get(k);
        if (o == null || !"item".equals(o.has("k") ? o.get("k").getAsString() : "")) {
            return null;
        }
        net.minecraft.item.ItemStack s = ITEMS.get(k);
        if (s == null) {
            s = decode(o.get("st"));
            if (s == null) {
                return null;
            }
            ITEMS.put(k, s);
        }
        return s;
    }

    private static com.mojang.serialization.DynamicOps<JsonElement> ops() {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        if (mc.world == null) {
            return null;
        }
        return net.minecraft.registry.RegistryOps.of(com.mojang.serialization.JsonOps.INSTANCE, mc.world.getRegistryManager());
    }

    /** The stack of an item card ({@code {k:"item", st:…}}), or null. */
    public static net.minecraft.item.ItemStack itemFrom(JsonObject card) {
        return card == null ? null : decode(card.get("st"));
    }

    private static net.minecraft.item.ItemStack decode(JsonElement json) {
        var ops = ops();
        if (ops == null || json == null) {
            return null;
        }
        try {
            return net.minecraft.item.ItemStack.CODEC.parse(ops, json).result().orElse(null);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Card of an item: the stack with its components (enchantments, name...). Null if too big. */
    public static JsonObject itemCard(net.minecraft.item.ItemStack stack) {
        var ops = ops();
        if (ops == null || stack.isEmpty()) {
            return null;
        }
        JsonElement st = net.minecraft.item.ItemStack.CODEC.encodeStart(ops, stack).result().orElse(null);
        if (st == null) {
            return null;
        }
        JsonObject o = new JsonObject();
        o.addProperty("k", "item");
        o.add("st", st);
        // A full shulker box fits (its contents travel with it).
        return o.toString().length() > 5800 ? null : o;
    }

    public static String itemLine(net.minecraft.item.ItemStack s) {
        return "Ítem: " + s.getName().getString() + (s.getCount() > 1 ? " \u00d7" + s.getCount() : "");
    }

    /** Changes whenever a card is added, so the lists redraw. */
    public static synchronized long version() {
        return version;
    }

    /** Short text of the message that carries a card. */
    public static String line(PokeCard c) {
        return "Pokémon: " + c.shown() + (c.shiny() ? " ✦" : "") + " · Nv. " + c.level();
    }

    // ---- sending ----

    /** Sends a card to one player (Privados). False when the friends server is not connected. */
    public static boolean sendPrivate(String to, PokeCard c) {
        return sendPrivate(to, c.toJson(), line(c));
    }

    public static boolean sendClan(PokeCard c) {
        return sendClan(c.toJson(), line(c));
    }

    public static boolean sendPrivate(String to, JsonObject card, String text) {
        if (!chatutilities.core.friends.FriendsService.poke("pm", to, card)) {
            return false;
        }
        String self = ChatUtilitiesCore.self();
        add(new ChatEntry(System.currentTimeMillis(), MessageType.PRIVATE_OUT, self, to, text, "", "", true,
                Text.literal(text)), card);
        return true;
    }

    /** Sends a card to the clan and its allies (Clan). False when not connected. */
    public static boolean sendClan(JsonObject card, String text) {
        if (!chatutilities.core.friends.FriendsService.poke("clan", "", card)) {
            return false;
        }
        String self = ChatUtilitiesCore.self();
        // Own rank in the clan, from your last own clan message.
        String rank = "";
        for (ChatEntry e : ChatUtilitiesCore.LOG.all(ChatLog.Channel.of(MessageType.CLAN))) {
            if (e.fromMe() && e.tag().isEmpty() && !e.rank().isEmpty()) {
                rank = e.rank();
            }
        }
        add(new ChatEntry(System.currentTimeMillis(), MessageType.CLAN, self, "", text, "", rank, true,
                Text.literal(text)), card);
        return true;
    }

    // ---- receiving ----

    /** A card relayed by the friends server. */
    public static void onReceive(String from, String channel, JsonElement json) {
        if (from == null || from.isBlank() || from.equalsIgnoreCase(ChatUtilitiesCore.self())
                || json == null || !json.isJsonObject()) {
            return;
        }
        JsonObject card;
        String text;
        JsonObject in = json.getAsJsonObject();
        if (in.has("k") && "gif".equals(in.get("k").getAsString())) {
            // Only a link on the list survives; the card is rebuilt so nothing else rides along.
            String u = gifUrl(in);
            // GIFs only in private (groups come through their own messages); never in the clan.
            if (u == null || !"pm".equals(channel) || chatutilities.core.chat.Blocks.ignored(from)) {
                return;
            }
            card = gifCard(u);
            text = GIF_LINE;
        } else if (in.has("k") && "item".equals(in.get("k").getAsString())) {
            net.minecraft.item.ItemStack s = decode(in.get("st"));
            if (s == null || s.isEmpty()) {
                return;
            }
            card = in;
            text = itemLine(s);
        } else {
            PokeCard c = PokeCard.fromJson(json);
            if (c == null) {
                return;
            }
            card = c.toJson();
            text = line(c);
        }
        long now = System.currentTimeMillis();
        if ("pm".equals(channel)) {
            add(new ChatEntry(now, MessageType.PRIVATE_IN, from, from, text, "", "", false,
                    Text.literal(text)), card);
            return;
        }
        if (!"clan".equals(channel)) {
            return;
        }
        // Clan or ally: only from someone seen in this player's own clan chat.
        String tag = null;
        String rank = "";
        for (ChatEntry e : ChatUtilitiesCore.LOG.all(ChatLog.Channel.of(MessageType.CLAN))) {
            if (!e.fromMe() && e.sender().equalsIgnoreCase(from)) {
                tag = e.tag();
                rank = e.rank();
                if (tag.isEmpty()) {
                    break;
                }
            }
        }
        if (tag == null) {
            return;
        }
        add(new ChatEntry(now, MessageType.CLAN, from, "", text, tag, rank, false, Text.literal(text)), card);
    }

    /** Text line of a received card (Pokémon or item), or null when it is not valid. */
    public static String describe(JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            return null;
        }
        JsonObject in = json.getAsJsonObject();
        if (in.has("k") && "gif".equals(in.get("k").getAsString())) {
            return gifUrl(in) == null ? null : GIF_LINE;
        }
        if (in.has("k") && "item".equals(in.get("k").getAsString())) {
            net.minecraft.item.ItemStack s = decode(in.get("st"));
            return s == null || s.isEmpty() ? null : itemLine(s);
        }
        PokeCard c = PokeCard.fromJson(json);
        return c == null ? null : line(c);
    }

    /** Shows this card on a message that is not part of the chat log (group messages). */
    public static void attach(ChatEntry e, JsonObject card) {
        synchronized (PokeShares.class) {
            load();
            CARDS.put(key(e), card);
            chatutilities.core.gif.Gifs.ahead(gifUrl(card));
            version++;
        }
        save();
    }

    /** The message was deleted from the history: its card is deleted too. */
    public static void remove(ChatEntry e) {
        synchronized (PokeShares.class) {
            load();
            String k = key(e);
            PARSED.remove(k);
            ITEMS.remove(k);
            if (CARDS.remove(k) == null) {
                return;
            }
            version++;
        }
        save();
    }

    private static void add(ChatEntry e, JsonObject card) {
        synchronized (PokeShares.class) {
            load();
            CARDS.put(key(e), card);
            chatutilities.core.gif.Gifs.ahead(gifUrl(card));
            version++;
        }
        save();
        ChatUtilitiesCore.inject(e);
    }

    // ---- storage ----

    private static Path file() {
        return ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("history").resolve("fichas.json");
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            Path f = file();
            if (Files.isRegularFile(f)) {
                JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
                for (var en : o.entrySet()) {
                    if (en.getValue().isJsonObject()) {
                        CARDS.put(en.getKey(), en.getValue().getAsJsonObject());
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // starts empty
        }
    }

    private static void save() {
        JsonObject o = new JsonObject();
        synchronized (PokeShares.class) {
            CARDS.forEach(o::add);
        }
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, o.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // kept in memory
        }
    }
}
