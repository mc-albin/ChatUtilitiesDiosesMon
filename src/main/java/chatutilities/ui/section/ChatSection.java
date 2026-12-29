package chatutilities.ui.section;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.ChatText;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.ChatLog;
import chatutilities.core.chat.MessageType;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.players.PlayerHeads;
import chatutilities.core.raids.RaidChat;
import chatutilities.core.raids.RaidParty;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.BubbleListView;
import chatutilities.ui.widget.MessageListView;
import chatutilities.ui.widget.PlayerPicker;
import chatutilities.ui.widget.UiButton;
import chatutilities.core.config.ModConfig;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Chat page with one folder tab per channel: General (players and legendary broadcasts only),
 * Clan and Alianza ({@code /clan chat}), Privados ({@code /msg}, as bubbles), Raids and Comercio.
 * A word search in the header filters the open tab.
 */
public class ChatSection extends Section {
    /** Colour used for allied clans (tags and names), to tell them apart from your own clan. */
    public static final int ALLY_COLOR = 0xFF7DD3FC;
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());
    /** Width of the conversation list: narrower in a small panel. */
    private int PEERS = 144;
    /** TP button of a Privados row: left edge from the list's left side, and width. */
    private int tpX() {
        return PEERS - 36;
    }
    private static final int TP_W = 20;
    private static final int ROW = 14;
    private static final int INPUT_H = 20;
    private static final String NO_RESULTS = "Sin resultados de búsqueda";

    private enum View {
        GENERAL("General"), PRIVATE("Privados"), CLAN("Clan"), ALLY("Alianza"), TRADE("Comercio"), RAIDS("Raids"),
        SERVER("Servidor"), GROUPS("Grupos");

        final String label;

        View(String label) {
            this.label = label;
        }
    }

    /** Filtered list of one tab, recomputed only when the log, the search or the conversation changes. */
    private static final class Filtered {
        long key = Long.MIN_VALUE;
        List<ChatEntry> entries = List.of();
    }

    private final MessageListView generalList = new MessageListView(ChatSection::formatPlayer, "");
    private final MessageListView clanList = new MessageListView(ChatSection::formatClan, "")
            .marks(e -> chatutilities.core.friends.ModPresence.has(e.sender()));
    private final MessageListView allyList = new MessageListView(ChatSection::formatClan, "")
            .marks(e -> chatutilities.core.friends.ModPresence.has(e.sender()));
    /** Spaces left after a name for the 9 px icon. */
    public static final String MOD_GAP = "   ";
    private final MessageListView tradeList = new MessageListView(ChatSection::formatPlayer, "");
    private final MessageListView serverList = new MessageListView(ChatSection::formatPlayer,
            "Aquí salen los tesoros, las compras en la tienda, los legendarios y las sanciones.");
    private final GroupsPane groups = new GroupsPane(this);
    private final BubbleListView bubbles = new BubbleListView();
    private final RaidsPane raids = new RaidsPane(this);
    private final Map<View, Filtered> filtered = new EnumMap<>(View.class);
    /** Typed and not sent, by {@link #place}: what was being written to one player never shows up in another chat. */
    private final Map<String, String> drafts = new java.util.HashMap<>();
    /** Words typed in the search box; shared by every tab. */
    private String query = "";
    private View view = View.GENERAL;
    /** Message area for the Christmas backdrop, or null (Raids, Grupos). */
    private int[] backdrop;
    /** Place of the "Respondiendo a…" bar (x, y, w). */
    private int barX;
    private int barY;
    private int barW;
    /** Height of the reply bar: the name line plus every line of the quote. */
    private int replyH = 22;
    private java.util.List<net.minecraft.text.OrderedText> replyLines = java.util.List.of();
    /** Last clicked message and when, for double click to answer. */
    private ChatEntry lastClicked;
    private long lastClickAt;

    /** The open conversation: the tab, and in Privados also the player. */
    private String place() {
        return view == View.PRIVATE ? "PRIVATE:" + target.toLowerCase(java.util.Locale.ROOT) : view.name();
    }

    /** A message of this conversation is being answered. */
    private boolean replying() {
        return chatutilities.core.chat.Replies.replyTo(place()) != null;
    }

    private void startReply(ChatEntry e) {
        chatutilities.core.chat.Replies.setReplyTo(place(), e);
        screen.relayout();
        focusPending = true;
    }

    private void cancelReply() {
        chatutilities.core.chat.Replies.setReplyTo(place(), null);
        screen.relayout();
    }

    /** Deletes a message from this computer's history. */
    private void deleteMessage(ChatEntry e) {
        boolean bar = chatutilities.core.chat.Replies.replyTo(place()) == e;
        ChatUtilitiesCore.LOG.remove(e);
        chatutilities.core.chat.Replies.forget(e);
        chatutilities.core.pokemon.PokeShares.remove(e);
        if (bar) {
            screen.relayout();
        }
    }

    private void openMenu(ChatEntry e, double mx, double my) {
        openMessageMenu(e, mx, my, view == View.RAIDS || view == View.SERVER ? null : () -> startReply(e), () -> deleteMessage(e));
    }
    /** What the chat section had on screen last frame, so pings skip lines already in view. */
    private static volatile View shownView;
    private static volatile String shownTarget = "";
    private static volatile long shownAt;

    /** True while this line's conversation is open on screen in the panel. */
    public static boolean viewing(chatutilities.core.chat.ChatEntry e) {
        if (System.currentTimeMillis() - shownAt > 500L || shownView == null) {
            return false;
        }
        return switch (e.type()) {
            case CLAN -> shownView == (ChatLog.isAlly(e) ? View.ALLY : View.CLAN);
            case PRIVATE_IN -> shownView == View.PRIVATE && shownTarget.equalsIgnoreCase(e.peer());
            default -> false;
        };
    }
    private UiField input;
    private PlayerPicker picker;
    private String target = "";
    private String pickerDraft = "";
    private boolean focusPending;
    /** First conversation shown in the Privados list (mouse wheel over the list scrolls it). */
    private int peerScroll;

    /**
     * Messages you sent from the panel, newest last, for the ↑/↓ keys (like Minecraft's chat).
     * Starts with Minecraft's own chat history; kept separate afterwards so a private or clan
     * message never ends up in the public chat history.
     */
    private static final List<String> SENT = new java.util.ArrayList<>();
    private static boolean sentSeeded;
    private int historyIndex = -1;
    private String historyDraft = "";

    private void remember(String text) {
        if (SENT.isEmpty() || !SENT.get(SENT.size() - 1).equals(text)) {
            SENT.add(text);
            while (SENT.size() > 100) {
                SENT.remove(0);
            }
        }
        historyIndex = -1;
    }

    /** ↑ (older) or ↓ (newer) through the sent messages; past the newest it restores what you were typing. */
    private boolean browseHistory(boolean older) {
        if (!sentSeeded) {
            sentSeeded = true;
            List<String> vanilla = new java.util.ArrayList<>(mc.inGameHud.getChatHud().getMessageHistory());
            SENT.addAll(0, vanilla.subList(Math.max(0, vanilla.size() - 50), vanilla.size()));
        }
        if (SENT.isEmpty()) {
            return false;
        }
        if (historyIndex == -1) {
            historyDraft = input.getText();
        }
        historyIndex = older ? Math.min(historyIndex + 1, SENT.size() - 1) : historyIndex - 1;
        if (historyIndex < 0) {
            historyIndex = -1;
            input.setText(historyDraft);
        } else {
            input.setText(SENT.get(SENT.size() - 1 - historyIndex));
        }
        input.setCursorToEnd(false);
        return true;
    }

    // ---- formatting ----

    /** Time of day for today's messages, day and time for older (saved) ones. */
    static Text time(ChatEntry e) {
        Instant at = Instant.ofEpochMilli(e.time());
        boolean today = at.atZone(ZoneId.systemDefault()).toLocalDate().equals(java.time.LocalDate.now());
        return Text.literal((today ? TIME : DAY).format(at) + " ").withColor(Theme.FAINT);
    }

    static Text formatPlayer(ChatEntry e) {
        return Text.empty().append(time(e)).append(e.original());
    }

    static Text formatClan(ChatEntry e) {
        MutableText t = Text.empty().append(time(e));
        if (!e.tag().isEmpty()) {
            t.append(Text.literal("[" + e.tag() + "] ").withColor(ALLY_COLOR));
        }
        int rankColor = rankColor(e.rank());
        if (!e.rank().isEmpty()) {
            t.append(Text.literal(e.rank() + " ").withColor(rankColor != 0 ? rankColor : Theme.FAINT));
        }
        int nameColor = rankColor != 0 ? rankColor
                : e.fromMe() ? Theme.ACCENT : ChatLog.isAlly(e) ? ALLY_COLOR : MessageType.CLAN.color;
        t.append(Text.literal(e.sender()).withColor(nameColor));
        if (chatutilities.core.friends.ModPresence.has(e.sender())) {
            // Room for the mod's icon, drawn by the list after the name.
            t.append(Text.literal(MOD_GAP));
        }
        if (chatutilities.core.pokemon.PokeShares.has(e)) {
            // A shared Pokémon or item: only the name; the card is drawn beside it.
            return t.append(Text.literal(":").withColor(Theme.MUTED));
        }
        return t.append(Text.literal(": " + e.body()).withColor(Theme.TEXT));
    }

    /** Leaders in gold, co-leaders in pink; 0 for every other rank. */
    static final int LEADER_COLOR = 0xFFFFC94C;
    static final int COLEADER_COLOR = 0xFFFF8FB0;

    static int rankColor(String rank) {
        String r = fold(rank).replaceAll("[^a-z]", "");
        if (r.equals("lider") || r.equals("leader")) {
            return LEADER_COLOR;
        }
        if (r.equals("colider") || r.equals("coleader") || r.equals("sublider") || r.equals("vicelider")) {
            return COLEADER_COLOR;
        }
        return 0;
    }

    /** Lower case without accents, so "cancion" finds "canción". */
    static String fold(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** True when every word of the search appears in the line (text, author, other player or tag). */
    static boolean matches(ChatEntry e, String[] words) {
        if (words.length == 0) {
            return true;
        }
        String hay = fold(e.body() + " " + e.sender() + " " + e.peer() + " " + e.tag());
        for (String word : words) {
            if (!hay.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private String[] words() {
        String q = fold(query).strip();
        return q.isEmpty() ? new String[0] : q.split("\\s+");
    }

    // ---- section metadata ----

    @Override
    public int minBodyH() {
        // Raids: the raid card on top, then the messages and the lobby with its heads.
        return view == View.RAIDS ? 230 : super.minBodyH();
    }

    @Override
    public String id() {
        return "chat";
    }

    @Override
    public String title() {
        return "Chat";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("chat");
    }

    @Override
    public String header() {
        return view == View.PRIVATE && !target.isEmpty() ? "Privados · " + target : view.label;
    }

    /** Tabs in the player's order (dragged with the right mouse button); missing ones keep the default order. */
    private static List<View> order() {
        List<String> saved = chatutilities.core.config.ModConfig.get().chatTabOrder;
        List<View> out = new java.util.ArrayList<>(Arrays.asList(View.values()));
        out.sort(java.util.Comparator.comparingInt(v -> {
            int i = saved.indexOf(v.name());
            return i >= 0 ? i : 1000 + v.ordinal();
        }));
        return out;
    }

    @Override
    public List<String> tabs() {
        return order().stream().map(v -> v.label).toList();
    }

    @Override
    public int selectedTab() {
        return order().indexOf(view);
    }

    @Override
    public void selectTab(int index) {
        List<View> o = order();
        if (index >= 0 && index < o.size()) {
            show(o.get(index));
        }
    }

    @Override
    public boolean tabsMovable() {
        return true;
    }

    @Override
    public boolean moveTab(int from, int to) {
        List<View> o = new java.util.ArrayList<>(order());
        if (from < 0 || to < 0 || from >= o.size() || to >= o.size() || from == to) {
            return false;
        }
        View v = o.remove(from);
        o.add(to, v);
        var cfg = chatutilities.core.config.ModConfig.get();
        cfg.chatTabOrder = new java.util.ArrayList<>(o.stream().map(Enum::name).toList());
        chatutilities.core.config.ModConfig.save();
        return true;
    }

    @Override
    public int tabBadge(int index) {
        List<View> o = order();
        return index >= 0 && index < o.size() ? unread(o.get(index)) : 0;
    }

    @Override
    public int badge() {
        return ChatUtilitiesCore.LOG.unreadPrivate() + ChatUtilitiesCore.LOG.unreadClan() + ChatUtilitiesCore.LOG.unreadAlly()
                + unread(View.RAIDS) + unread(View.GROUPS);
    }

    private int unread(View v) {
        return switch (v) {
            case CLAN -> ChatUtilitiesCore.LOG.unreadClan();
            case ALLY -> ChatUtilitiesCore.LOG.unreadAlly();
            case PRIVATE -> ChatUtilitiesCore.LOG.unreadPrivate();
            case RAIDS -> RaidParty.invite() != null ? 1 : 0;
            case GROUPS -> chatutilities.core.friends.Groups.unread();
            default -> 0;
        };
    }

    // ---- layout ----

    @Override
    protected void build() {
        PEERS = Math.max(96, Math.min(144, w / 3));
        input = null;
        backdrop = null;
        if (view == View.GROUPS) {
            groups.build(tr, x, y, w, h);
            return;
        }
        if (view != View.RAIDS) {
            // Word search in the header, on the right; the text is kept between tabs.
            // Never over the header title: narrower, or hidden when there is no room.
            int titleEnd = x + 18 + tr.getWidth(header()) + 10 + (query.isEmpty() ? 0 : 18);
            int sw = Math.min(140, headerRight - titleEnd);
            int sx = headerRight - sw;
            if (sw >= 60) {
            UiField search = add(new UiField(tr, sx, headerY, sw, 16, "Buscar palabras…"));
            search.setText(query);
            search.setChangedListener(s -> {
                query = s;
                list().toBottom();
                bubbles.toBottom();
            });
            if (!query.isEmpty()) {
                add(new UiButton(sx - 18, headerY, 16, 16, "✕", UiButton.Style.NORMAL, () -> {
                    query = "";
                    screen.relayout();
                }).tooltip("Borrar búsqueda"));
            }
            } else {
                query = "";
            }
        }
        int ix = x;
        int iw = w;
        picker = null;
        if (replying()) {
            int rw = view == View.PRIVATE ? w - PEERS - 8 : w;
            ChatEntry q = chatutilities.core.chat.Replies.replyTo(place());
            boolean gif = chatutilities.core.pokemon.PokeShares.gifOf(q) != null;
            replyLines = gif ? List.of() : chatutilities.core.chat.Replies.wrap(tr,
                    Text.literal(chatutilities.core.chat.Replies.preview(q.body(), 1000)), rw - 30);
            replyH = gif ? 16 + BubbleListView.QUOTE_GIF_H : 13 + replyLines.size() * 9;
        }
        int bar = replying() ? replyH + 4 : 0;
        if (view == View.PRIVATE) {
            UiField name = add(new UiField(tr, x, y, PEERS, 16, "Nuevo chat…"));
            name.setText(pickerDraft);
            picker = new PlayerPicker(name, s -> pickerDraft = s, this::choose);
            boolean only = ModConfig.get().pmBlock;
            add(new UiButton(x, y + h - 16, PEERS, 16, only ? "Solo amigos: Sí" : "Solo amigos: No",
                    only ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                ModConfig cfg = ModConfig.get();
                cfg.pmBlock = !cfg.pmBlock;
                ModConfig.save();
                status(cfg.pmBlock ? "Solo te llegan privados de tus amigos y de quienes permitas."
                        : "Te llegan privados de todos.", cfg.pmBlock ? Theme.SUCCESS : Theme.MUTED);
                screen.relayout();
            })).tooltip("Sí: solo te llegan privados de tus amigos y de los jugadores que permitas"
                    + " en el menú de su nombre. Los demás se ocultan solo en tu PC.");
            ix = x + PEERS + 8;
            iw = w - PEERS - 8;
            bubbles.setBounds(ix, y, iw, h - INPUT_H - 6 - bar);
            backdrop = new int[]{ix, y, iw, h - INPUT_H - 6 - bar};
        } else if (view == View.RAIDS) {
            raids.build(tr, x, y, w, y + h - INPUT_H - 6, y + h);
            iw = w - RaidsPane.SIDE - 6;
        } else if (view == View.SERVER) {
            // Announcements only: no message box.
            list().setBounds(x, y, w, h);
            backdrop = new int[]{x, y, w, h};
            return;
        } else {
            list().setBounds(x, y, w, h - INPUT_H - 6 - bar);
            backdrop = new int[]{x, y, w, h - INPUT_H - 6 - bar};
        }
        barX = ix;
        barW = iw;
        barY = y + h - INPUT_H - 4 - replyH;
        String hint = switch (view) {
            case GENERAL, RAIDS, TRADE -> "Escribe en el chat\u2026";
            case CLAN -> "Mensaje para el clan…";
            case ALLY -> "Mensaje para la alianza…";
            case PRIVATE -> target.isEmpty() ? "Elige una conversación…" : "Mensaje para " + target + "…";
            default -> "";
        };
        // Share a Pokémon card: Privados (with a conversation open), Clan and Alianza.
        boolean poke = view == View.CLAN || view == View.ALLY || view == View.PRIVATE && !target.isEmpty();
        int pk = poke ? (INPUT_H + 4) * 2 : 0;
        // Emojis only where everyone talking has the mod in mind: Clan, Alianza and Privados.
        boolean emoji = view == View.CLAN || view == View.ALLY || view == View.PRIVATE;
        int em = emoji ? INPUT_H + 4 : 0;
        // GIFs only in Privados, with a conversation open.
        boolean gifs = view == View.PRIVATE && !target.isEmpty() && ModConfig.get().gifShow;
        int gw = gifs ? INPUT_H + 8 : 0;
        input = add(new UiField(tr, ix, y + h - INPUT_H, iw - 62 - pk - em - gw, INPUT_H, hint));
        emojiPicker.close();
        gifPicker.close();
        if (gifs) {
            gifButton(ix + iw - 62 - pk - em - gw + 4, y + h - INPUT_H, INPUT_H, url -> {
                if (sendGif(url)) {
                    bubbles.toBottom();
                }
            });
        }
        if (emoji) {
            emojiButton(ix + iw - 62 - pk - em, y + h - INPUT_H, INPUT_H, () -> input);
        }
        String where = place();
        input.setText(drafts.getOrDefault(where, ""));
        input.setChangedListener(s -> drafts.put(where, s));
        shareBall = null;
        shareChest = null;
        if (poke) {
            // Privados: only when that player is connected with the mod (or not known yet).
            boolean off = view == View.PRIVATE
                    && Boolean.FALSE.equals(chatutilities.core.friends.ModPresence.of(target));
            UiButton ball = add(new UiButton(ix + iw - 62 - INPUT_H * 2 - 4, y + h - INPUT_H, INPUT_H, INPUT_H, "", UiButton.Style.NORMAL,
                    this::sharePokemon).icon(chatutilities.ui.Art.of("pokemon"))
                    .tooltip(off ? target + " no tiene el mod conectado" : "Compartir un Pokémon"));
            ball.active = !off;
            shareBall = ball;
            UiButton chest = add(new UiButton(ix + iw - 62 - INPUT_H, y + h - INPUT_H, INPUT_H, INPUT_H, "", UiButton.Style.NORMAL,
                    this::shareItem).icon(new net.minecraft.item.ItemStack(net.minecraft.item.Items.CHEST))
                    .tooltip(off ? target + " no tiene el mod conectado" : "Compartir un ítem"));
            chest.active = !off;
            shareChest = chest;
        }
        add(new UiButton(ix + iw - 58, y + h - INPUT_H, 58, INPUT_H, "Enviar", UiButton.Style.ACCENT, this::send).solid());
        focusPending = true;
    }

    /** Opens the picker; the chosen Pokémon goes to this conversation or to the clan. */
    private void sharePokemon() {
        View v = view;
        String to = target;
        String who = v == View.PRIVATE ? to : v == View.ALLY ? "tu clan y la alianza" : "tu clan";
        mc.setScreen(new chatutilities.ui.PokemonPickerScreen(mc.currentScreen, who, card -> {
            boolean ok = v == View.PRIVATE ? chatutilities.core.pokemon.PokeShares.sendPrivate(to, card)
                    : chatutilities.core.pokemon.PokeShares.sendClan(card);
            if (!ok) {
                status("Sin conexión con Amigos: no se pudo compartir.", Theme.DANGER);
            } else {
                list().toBottom();
                bubbles.toBottom();
            }
        }));
    }

    /** Opens the inventory picker; the chosen item goes to this conversation or to the clan. */
    private void shareItem() {
        View v = view;
        String to = target;
        String who = v == View.PRIVATE ? to : v == View.ALLY ? "tu clan y la alianza" : "tu clan";
        mc.setScreen(new chatutilities.ui.ItemPickerScreen(mc.currentScreen, who, stack -> {
            com.google.gson.JsonObject card = chatutilities.core.pokemon.PokeShares.itemCard(stack);
            if (card == null) {
                status("Ese ítem tiene demasiados datos para compartirlo.", Theme.DANGER);
                return;
            }
            String text = chatutilities.core.pokemon.PokeShares.itemLine(stack);
            boolean ok = v == View.PRIVATE ? chatutilities.core.pokemon.PokeShares.sendPrivate(to, card, text)
                    : chatutilities.core.pokemon.PokeShares.sendClan(card, text);
            if (!ok) {
                status("Sin conexión con Amigos: no se pudo compartir.", Theme.DANGER);
            } else {
                list().toBottom();
                bubbles.toBottom();
            }
        }));
    }

    /** Puts the cursor in the message box so typing goes straight to the chat. */
    private void focusInput() {
        if (input != null) {
            screen.setFocused(input);
        }
    }

    private MessageListView list() {
        return switch (view) {
            case CLAN -> clanList;
            case ALLY -> allyList;
            case TRADE -> tradeList;
            case SERVER -> serverList;
            default -> generalList;
        };
    }

    private void show(View v) {
        if (v == view) {
            return;
        }
        nameMenu.close();
        view = v;
        list().toBottom();
        bubbles.toBottom();
        screen.relayout();
    }

    /** Conversation rows that fit in the Privados list. */
    private int peerRows() {
        // The bottom of the list holds the "solo amigos" switch.
        return Math.max(1, (h - 20 - 20) / ROW);
    }

    /** One row of the Privados list: a title, an online friend, or a conversation. */
    private record PeerRow(int kind, String name) {
        static final int TITLE = 0;
        static final int FRIEND = 1;
        static final int PEER = 2;
    }

    /** Online friends first, so a message to them is one click away, then the conversations. */
    private List<PeerRow> peerItems() {
        List<PeerRow> rows = new java.util.ArrayList<>();
        var snap = chatutilities.core.friends.FriendsService.snapshot();
        List<String> online = new java.util.ArrayList<>();
        if (snap != null) {
            // Favourites first, in the order set in Amigos.
            for (var f : chatutilities.core.friends.Favorites.sort(snap.friends())) {
                if (f.online()) {
                    online.add(f.name());
                }
            }
        }
        if (!online.isEmpty()) {
            rows.add(new PeerRow(PeerRow.TITLE, "Amigos en l\u00ednea \u00b7 " + online.size()));
            for (String n : online) {
                rows.add(new PeerRow(PeerRow.FRIEND, n));
            }
            rows.add(new PeerRow(PeerRow.TITLE, "Conversaciones"));
        }
        // A friend online is listed once, above; their conversation is not repeated here.
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (String n : online) {
            listed.add(n.toLowerCase(java.util.Locale.ROOT));
        }
        for (String p : ChatUtilitiesCore.LOG.peers()) {
            if (!listed.contains(p.toLowerCase(java.util.Locale.ROOT))) {
                rows.add(new PeerRow(PeerRow.PEER, p));
            }
        }
        return rows;
    }

    /** Opens the Raids tab (key pressed while a raid invitation is open, to accept it). */
    public void openRaids() {
        nameMenu.close();
        view = View.RAIDS;
    }

    /** Opens Raids on Mi sala (panel key on a friend's raid notice: their card has Unirme). */
    public void openRaidRoom() {
        openRaids();
        RaidsPane.showRoom();
    }

    /** Opens a conversation (from Raids, TP or the conversation list). */
    public void openPrivate(String name) {
        if (!ChatText.validName(name)) {
            return;
        }
        nameMenu.close();
        view = View.PRIVATE;
        target = name;
        pickerDraft = "";
        ChatUtilitiesCore.LOG.touchPeer(name);
        ChatUtilitiesCore.LOG.readPrivate(name);
        bubbles.toBottom();
        bubbles.invalidate();
    }

    private void choose(String name) {
        if (!ChatText.validName(name)) {
            status("Nombre de jugador no válido.", Theme.WARN);
            return;
        }
        // Clicking the conversation already open changes nothing: no rebuild of the panel.
        if (view == View.PRIVATE && name.equalsIgnoreCase(target)) {
            return;
        }
        openPrivate(name);
        screen.relayout();
    }

    /** TPA, or cancel your request when one to this player is still waiting. */
    private void tpa(String name) {
        chatutilities.ui.PlayerActions.tpOrCancel(name, this::status);
    }

    private void closePeer(String name) {
        ChatUtilitiesCore.LOG.closePeer(name);
        if (name.equalsIgnoreCase(target)) {
            target = "";
            screen.relayout();
        }
    }

    private void send() {
        String text = input.getText().strip();
        ClientPlayNetworkHandler handler = mc.getNetworkHandler();
        if (handler == null) {
            status("Sin conexión con el servidor.", Theme.DANGER);
            return;
        }
        if (text.isEmpty()) {
            return;
        }
        boolean answer = replying();
        if (view == View.PRIVATE && !target.isEmpty() && chatutilities.core.gif.GifLinks.canonical(text) != null) {
            if (sendGif(text)) {
                input.setText("");
                bubbles.toBottom();
            }
            return;
        }
        if (chatutilities.core.gif.GifLinks.mentionsGifSite(text)) {
            // GIF links never go to the server chat: players without the mod must not get them.
            status(view == View.PRIVATE ? java.util.Objects.requireNonNullElse(chatutilities.core.gif.GifLinks.refusal(text), "Ese enlace no se puede mandar.")
                    : "Los GIFs solo se mandan por privado o en grupos, a jugadores con el mod.", Theme.WARN);
            return;
        }
        switch (view) {
            case GENERAL, RAIDS, TRADE -> {
                if (text.startsWith("/")) {
                    handler.sendChatCommand(text.substring(1));
                } else {
                    handler.sendChatMessage(text);
                }
                mc.inGameHud.getChatHud().addToMessageHistory(text);
            }
            case CLAN, ALLY -> {
                if (!ServerCommands.usable("clan")) {
                    status("No tienes clan en este servidor.", Theme.DANGER);
                    return;
                }
                if (view == View.ALLY) {
                    // Same server channel as Clan: the mark keeps it in Alianza (here and for other mods).
                    chatutilities.core.chat.AllyMarks.sent(text);
                }
                ServerCommands.send("clan chat " + text);
            }
            case PRIVATE -> {
                if (target.isEmpty()) {
                    status("Primero elige una conversación.", Theme.WARN);
                    return;
                }
                // No player-list check: players in other worlds of the network are not on the tab list
                // but still get private messages. The server answers when someone is really offline.
                ServerCommands.send(ServerCommands.privateCommand() + " " + target + " " + text);
                bubbles.toBottom();
            }
            default -> {
                return;
            }
        }
        remember(text);
        input.setText("");
        list().toBottom();
        if (answer) {
            // The next own message in the chat carries the quote (only mod users see it).
            chatutilities.core.chat.Replies.onSend(place());
            screen.relayout();
        }
    }

    /** A GIF link in Privados: travels through the friends server, only to a player with the mod. */
    private boolean sendGif(String link) {
        Boolean mod = chatutilities.core.friends.ModPresence.of(target);
        if (Boolean.FALSE.equals(mod)) {
            status(target + " no tiene el mod: no puede ver GIFs.", Theme.WARN);
            return false;
        }
        com.google.gson.JsonObject card = chatutilities.core.pokemon.PokeShares.gifCard(link);
        if (card == null) {
            status("Ese enlace no es un GIF permitido.", Theme.WARN);
            return false;
        }
        // Answering with a GIF: the quote goes with it.
        boolean answer = replying();
        if (answer) {
            chatutilities.core.chat.Replies.onSend(place());
        }
        if (!chatutilities.core.pokemon.PokeShares.sendPrivate(target, card, chatutilities.core.pokemon.PokeShares.GIF_LINE)) {
            if (answer) {
                chatutilities.core.chat.Replies.undoSend(place());
            }
            status("Sin conexi\u00f3n con Amigos. Int\u00e9ntalo en un momento.", Theme.DANGER);
            return false;
        }
        chatutilities.core.gif.GifSaved.sent(chatutilities.core.pokemon.PokeShares.gifUrl(card));
        if (answer) {
            screen.relayout();
        }
        return true;
    }

    @Override
    public void tick() {
        if (focusPending) {
            focusPending = false;
            focusInput();
        }
        switch (view) {
            case RAIDS -> raids.tick();
            case GROUPS -> groups.tick();
            case ALLY -> ChatUtilitiesCore.LOG.readAlly();
            case CLAN -> ChatUtilitiesCore.LOG.readClan();
            case PRIVATE -> {
                picker.tick();
                if (!target.isEmpty()) {
                    ChatUtilitiesCore.LOG.readPrivate(target);
                }
            }
            default -> {
            }
        }
    }

    // ---- rendering ----

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        shownView = view;
        shownTarget = target;
        shownAt = System.currentTimeMillis();
        if (presenceSeen != chatutilities.core.friends.ModPresence.version()) {
            // Someone came or went: only the share buttons change (no rebuild, so typing is not interrupted).
            presenceSeen = chatutilities.core.friends.ModPresence.version();
            if (view == View.PRIVATE && !target.isEmpty()) {
                boolean off = Boolean.FALSE.equals(chatutilities.core.friends.ModPresence.of(target));
                for (UiButton b : new UiButton[]{shareBall, shareChest}) {
                    if (b != null) {
                        b.active = !off;
                        b.tooltip(off ? target + " no tiene el mod conectado" : b == shareBall ? "Compartir un Pokémon" : "Compartir un ítem");
                    }
                }
            }
        }
        long rev = ChatUtilitiesCore.LOG.revision();
        int[] bd = backdrop;
        if (bd != null && chatutilities.ui.Xmas.on()) {
            // Christmas: faint snow behind the messages, drawn first so it stays under them.
            chatutilities.ui.Xmas.batch(c, () -> chatutilities.ui.Xmas.backdrop(c, bd[0], bd[1], bd[2], bd[3]));
        }
        switch (view) {
            case GENERAL -> showFiltered(c, generalList, rev, ChatLog.Channel.GENERAL,
                    e -> e.type() == MessageType.PLAYER || e.type() == MessageType.LEGENDARY, mouseX, mouseY);
            case CLAN -> showFiltered(c, clanList, rev, ChatLog.Channel.CLAN, e -> !ChatLog.isAlly(e), mouseX, mouseY);
            case ALLY -> showFiltered(c, allyList, rev, ChatLog.Channel.CLAN, ChatLog::isAlly, mouseX, mouseY);
            case TRADE -> showFiltered(c, tradeList, rev, ChatLog.Channel.GENERAL,
                    e -> e.type() == MessageType.PLAYER && RaidChat.isTrade(e.body()), mouseX, mouseY);
            case RAIDS -> raids.render(c, mouseX, mouseY);
            case PRIVATE -> renderPrivate(c, mouseX, mouseY, rev);
            case SERVER -> showFiltered(c, serverList, rev, ChatLog.Channel.GENERAL,
                    chatutilities.core.chat.ServerFeed::shown, mouseX, mouseY);
            case GROUPS -> groups.render(c, mouseX, mouseY);
        }
        if (replying() && view != View.RAIDS && view != View.GROUPS && view != View.SERVER) {
            drawReplyBar(c, mouseX, mouseY);
        }
    }

    /** "Respondiendo a Name" with the quoted text, above the message box, and a ✕ to cancel. */
    private void drawReplyBar(DrawContext c, int mouseX, int mouseY) {
        ChatEntry q = chatutilities.core.chat.Replies.replyTo(place());
        Theme.box(c, barX, barY, barW, replyH, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0xE0), Theme.BORDER);
        c.fill(barX + 1, barY + 2, barX + 3, barY + replyH - 2, Theme.ACCENT);
        c.drawText(tr, "Respondiendo a " + chatutilities.core.chat.Replies.author(q), barX + 8, barY + 3, Theme.ACCENT, false);
        String gif = chatutilities.core.pokemon.PokeShares.gifOf(q);
        if (gif != null) {
            BubbleListView.drawQuoteGif(c, tr, gif, barX + 8, barY + 13);
        }
        int ly = barY + 12;
        for (net.minecraft.text.OrderedText line : replyLines) {
            c.drawText(tr, line, barX + 8, ly, Theme.MUTED, false);
            ly += 9;
        }
        int cx = barX + barW - 16;
        boolean on = mouseX >= cx && mouseX < cx + 12 && mouseY >= barY + 5 && mouseY < barY + 17;
        c.drawText(tr, "\u2715", cx + 3, barY + 7, on ? Theme.BRIGHT : Theme.DIM, false);
    }

    private List<ChatEntry> filter(long rev, ChatLog.Channel channel, Predicate<ChatEntry> rule) {
        String[] words = words();
        long key = (rev * 31 + String.join(" ", words).hashCode()) * 31 + target.hashCode();
        Filtered f = filtered.computeIfAbsent(view, v -> new Filtered());
        if (f.key != key) {
            f.key = key;
            f.entries = ChatUtilitiesCore.LOG.snapshot(channel, e -> rule.test(e) && matches(e, words));
        }
        return f.entries;
    }

    private void showFiltered(DrawContext c, MessageListView list, long rev, ChatLog.Channel channel,
                              Predicate<ChatEntry> rule, int mouseX, int mouseY) {
        List<ChatEntry> entries = filter(rev, channel, rule);
        list.setEmptyText(words().length > 0 ? NO_RESULTS : "");
        boolean free = !nameMenu.isOpen();
        list.render(c, tr, filtered.get(view).key, entries, free ? mouseX : Integer.MIN_VALUE, free ? mouseY : Integer.MIN_VALUE);
    }

    private long presenceSeen;
    private UiButton shareBall;
    private UiButton shareChest;
    private static final net.minecraft.util.Identifier MOD_ICON =
            net.minecraft.util.Identifier.of("chatutilitiesdiosesmon", "icon.png");

    /** The mod's icon: in color when that player is connected with the mod, faded when not. */
    public static void drawModMark(DrawContext c, int ix, int iy, Boolean on) {
        if (on == null) {
            return;
        }
        if (!on) {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            c.setShaderColor(0.45f, 0.45f, 0.45f, 0.55f);
        }
        c.drawTexture(MOD_ICON, ix, iy, 9, 9, 0f, 0f, 256, 256, 256, 256);
        c.setShaderColor(1f, 1f, 1f, 1f);
    }

    private void renderPrivate(DrawContext c, int mouseX, int mouseY, long rev) {
        // Conversation list on the left, a thin gold line, bubbles on the right.
        c.fill(x + PEERS + 3, y, x + PEERS + 4, y + h, Theme.BORDER);
        List<PeerRow> peers = peerItems();
        List<String> names = new java.util.ArrayList<>();
        for (PeerRow pr : peers) {
            if (pr.kind() != PeerRow.TITLE) {
                names.add(pr.name());
            }
        }
        chatutilities.core.friends.ModPresence.ask(names);
        int ry = y + 20;
        int visibleRows = peerRows();
        peerScroll = Math.max(0, Math.min(peerScroll, peers.size() - visibleRows));
        if (peers.size() > visibleRows) {
            // Scroll bar on the right edge of the list.
            int trackY = y + 20;
            int trackH = visibleRows * ROW;
            int thumb = Math.max(10, trackH * visibleRows / peers.size());
            int pos = (int) ((long) (trackH - thumb) * peerScroll / Math.max(1, peers.size() - visibleRows));
            Theme.round(c, x + PEERS + 1, trackY, 2, trackH, 1, Theme.withAlpha(Theme.BORDER, 0x80));
            Theme.round(c, x + PEERS + 1, trackY + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        for (int pi = peerScroll; pi < peers.size(); pi++) {
            PeerRow row = peers.get(pi);
            String p = row.name();
            if (ry + ROW > y + h - 20) {
                break;
            }
            if (row.kind() == PeerRow.TITLE) {
                c.drawText(tr, tr.trimToWidth(p, PEERS - 4), x + 3, ry + 4, Theme.DIM, false);
                c.fill(x + 3, ry + ROW - 1, x + PEERS - 3, ry + ROW, Theme.BORDER);
                ry += ROW;
                continue;
            }
            boolean friend = row.kind() == PeerRow.FRIEND;
            boolean sel = p.equalsIgnoreCase(target);
            boolean hover = mouseX >= x && mouseX < x + PEERS && mouseY >= ry && mouseY < ry + ROW;
            if (sel || hover) {
                Theme.round(c, x, ry, PEERS, ROW, Theme.R_SMALL, sel ? Theme.SELECT : Theme.CARD_HOVER);
            }
            if (sel) {
                c.fill(x, ry + 2, x + 1, ry + ROW - 2, Theme.ACCENT);
            }
            int unread = ChatUtilitiesCore.LOG.unreadPrivate(p);
            PlayerSkinDrawer.draw(c, PlayerHeads.get(p), x + 4, ry + 3, 8);
            int nameColor = sel ? Theme.ACCENT : friend || unread > 0 ? Theme.TEXT : Theme.DIM;
            boolean fav = friend && chatutilities.core.friends.Favorites.is(p);
            String shown = tr.trimToWidth(p, tpX() - 36 - (friend ? 8 : 0) - (fav ? 8 : 0));
            c.drawText(tr, shown, x + 16, ry + 3, nameColor, false);
            int mark = x + 18 + tr.getWidth(shown);
            if (fav) {
                // Favourite: the star, and the online dot after it (the star no longer hides it).
                c.drawText(tr, "\u2605", mark, ry + 3, 0xFFFFD34D, false);
                mark += 8;
            }
            if (friend) {
                c.drawText(tr, "\u25cf", mark, ry + 3, Theme.SUCCESS, false);
                mark += 8;
            }
            drawModMark(c, mark, ry + 2, chatutilities.core.friends.ModPresence.of(p));
            if (unread > 0) {
                Theme.badge(c, tr, x + tpX() - 4, ry + 2, unread, MessageType.PRIVATE_IN.color);
            }
            int tpRight = tpX();
            boolean onTp = hover && mouseX >= x + tpRight && mouseX < x + tpRight + TP_W;
            // Red while your TP request to this player is waiting: a click cancels it.
            int tpColor = chatutilities.ui.PlayerActions.openTp(p) != null ? Theme.btn("cancel") : Theme.btn("tpa");
            Theme.relief(c, tr, x + tpRight, ry + 1, TP_W, 12, "TP", tpColor, onTp);
            if (!friend) {
                boolean onX = hover && mouseX >= x + PEERS - 14;
                c.drawText(tr, "\u2715", x + PEERS - 7 - tr.getWidth("\u2715") / 2, ry + 3, onX ? Theme.DANGER : Theme.FAINT, false);
            }
            ry += ROW;
        }
        if (target.isEmpty()) {
            bubbles.setEmptyText("");
            bubbles.render(c, tr, rev * 31, List.of());
            return;
        }
        String key = target;
        List<ChatEntry> entries = filter(rev, ChatLog.Channel.PRIVATE, e -> e.peer().equalsIgnoreCase(key));
        bubbles.setEmptyText(words().length > 0 ? NO_RESULTS : "");
        bubbles.render(c, tr, filtered.get(view).key, entries, mouseX, mouseY);
    }

    // ---- player name menu (right click on a name) ----

    /** Same menu as the other sections, but the raid invite also updates the Raids feed. */
    @Override
    public chatutilities.ui.widget.NameMenu.Host menuHost() {
        chatutilities.ui.widget.NameMenu.Host base = super.menuHost();
        return new chatutilities.ui.widget.NameMenu.Host() {
            @Override
            public void status(String text, int color) {
                base.status(text, color);
            }

            @Override
            public void openPrivate(String name) {
                ChatSection.this.openPrivate(name);
                screen.relayout();
            }

            @Override
            public void openPay(String name) {
                base.openPay(name);
            }

            @Override
            public void raidInvite(String name) {
                raids.invite(name);
            }
        };
    }

    @Override
    public void renderOverlay(DrawContext c, int mouseX, int mouseY, float delta) {
        if (nameMenu.isOpen()) {
            return;
        }
        if (view == View.GROUPS) {
            groups.renderOverlay(c, mouseX, mouseY);
        } else if (view == View.RAIDS) {
            raids.renderOverlay(c, mouseX, mouseY);
            raids.picker().renderOverlay(c, tr, mouseX, mouseY);
        } else if (picker != null) {
            picker.renderOverlay(c, tr, mouseX, mouseY);
        }
    }

    // ---- input ----

    @Override
    public boolean overlayClicked(double mx, double my, int button) {
        if (view == View.GROUPS) {
            return groups.overlayClicked(mx, my, button);
        }
        if (view == View.RAIDS) {
            return raids.overlayClicked(mx, my, button) || raids.picker().mouseClicked(mx, my);
        }
        return picker != null && picker.mouseClicked(mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (view == View.RAIDS) {
            return raids.mouseClicked(mx, my, button);
        }
        if (view == View.GROUPS) {
            return groups.mouseClicked(mx, my, button);
        }
        if (view == View.PRIVATE ? bubbles.clickJump(mx, my) : list().clickJump(mx, my)) {
            return true;
        }
        if (button == 0) {
            String keep = view == View.PRIVATE ? bubbles.saveAt(mx, my) : list().saveAt(mx, my);
            if (keep != null) {
                status(chatutilities.core.gif.GifSaved.toggleFavourite(keep) ? "GIF guardado en Favoritos." : "GIF quitado de Favoritos.", Theme.MUTED);
                return true;
            }
        }
        if (button == 0 && replying() && mx >= barX + barW - 18 && mx < barX + barW && my >= barY && my < barY + replyH) {
            cancelReply();
            return true;
        }
        if (button == 0) {
            ChatEntry pc = view == View.PRIVATE ? bubbles.cardAt(mx, my) : list().cardAt(mx, my);
            String gifUrl = pc == null ? null : chatutilities.core.pokemon.PokeShares.gifOf(pc);
            if (gifUrl != null) {
                // With "Cargar al tocar" the click loads it; a double click answers it, as in any message.
                chatutilities.core.gif.Gifs.tap(gifUrl);
            }
            chatutilities.core.pokemon.PokeCard card = pc == null ? null : chatutilities.core.pokemon.PokeShares.of(pc);
            String from = pc == null || pc.fromMe() || pc.type() == chatutilities.core.chat.MessageType.PRIVATE_OUT ? "" : pc.sender();
            if (card != null) {
                mc.setScreen(new chatutilities.ui.PokeCardScreen(mc.currentScreen, card, from));
                return true;
            }
            net.minecraft.item.ItemStack shared = pc == null ? null : chatutilities.core.pokemon.PokeShares.itemOf(pc);
            if (shared != null) {
                mc.setScreen(new chatutilities.ui.ItemCardScreen(mc.currentScreen, shared, from));
                return true;
            }
            ChatEntry r = view == View.PRIVATE ? bubbles.replyAt(mx, my) : list().replyAt(mx, my);
            if (r != null) {
                startReply(r);
                return true;
            }
            // Double click on a message also answers it.
            ChatEntry e = view == View.PRIVATE ? bubbles.entryAt(mx, my) : list().entryAt(mx, my);
            long now = System.currentTimeMillis();
            if (e != null && e == lastClicked && now - lastClickAt < 350L
                    && chatutilities.core.chat.Replies.canReply(e)) {
                lastClicked = null;
                startReply(e);
                return true;
            }
            lastClicked = e;
            lastClickAt = now;
        }
        if (button == 1 && view != View.PRIVATE) {
            ChatEntry e = list().nameAt(mx, my);
            if (e != null && ChatText.validName(e.sender()) && !e.sender().equalsIgnoreCase(ChatUtilitiesCore.self())) {
                openNameMenu(e.sender(), mx, my);
                return true;
            }
            ChatEntry m = list().entryAt(mx, my);
            if (m != null) {
                openMenu(m, mx, my);
                return true;
            }
            return false;
        }
        if (button == 1 && view == View.PRIVATE) {
            ChatEntry m = bubbles.entryAt(mx, my);
            if (m != null) {
                openMenu(m, mx, my);
                return true;
            }
        }
        int listTop = y + 20;
        if (view != View.PRIVATE || mx < x || mx >= x + PEERS || my < listTop) {
            return false;
        }
        int row = (int) ((my - listTop) / ROW);
        if (row >= peerRows()) {
            return false;
        }
        int index = row + peerScroll;
        List<PeerRow> peers = peerItems();
        if (index < 0 || index >= peers.size() || peers.get(index).kind() == PeerRow.TITLE) {
            return false;
        }
        boolean friend = peers.get(index).kind() == PeerRow.FRIEND;
        String name = peers.get(index).name();
        int tpRight = tpX();
        if (button == 1) {
            openNameMenu(name, mx, my);
        } else if (!friend && mx >= x + PEERS - 14) {
            closePeer(name);
        } else if (mx >= x + tpRight && mx < x + tpRight + TP_W) {
            tpa(name);
        } else {
            choose(name);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (view == View.RAIDS) {
            return raids.mouseScrolled(mx, my, amount);
        }
        if (view == View.GROUPS) {
            return groups.mouseScrolled(mx, my, amount);
        }
        if (view == View.PRIVATE) {
            if (mx >= x && mx < x + PEERS + 4 && my >= y + 20 && my < y + h) {
                int max = Math.max(0, peerItems().size() - peerRows());
                peerScroll = Math.max(0, Math.min(max, peerScroll - (int) Math.signum(amount) * 2));
                return true;
            }
            return bubbles.scroll(mx, my, amount);
        }
        return list().scroll(mx, my, amount);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (view == View.GROUPS) {
            return groups.keyPressed(key);
        }
        if (picker != null && picker.keyPressed(key)) {
            return true;
        }
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (view == View.RAIDS) {
            if (raids.picker().keyPressed(key)) {
                return true;
            }
            if (enter && raids.picker().field().isFocused()) {
                raids.invite(raids.picker().value());
                return true;
            }
        }
        if (input == null) {
            return false;
        }
        if (enter && input.isFocused()) {
            send();
            return true;
        }
        if (input.isFocused() && (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN)) {
            return browseHistory(key == GLFW.GLFW_KEY_UP);
        }
        if (enter && picker != null && picker.field().isFocused()) {
            choose(picker.value());
            return true;
        }
        return false;
    }
}
