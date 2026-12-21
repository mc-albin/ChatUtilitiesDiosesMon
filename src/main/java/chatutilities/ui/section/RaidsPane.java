package chatutilities.ui.section;

import chatutilities.core.ChatText;
import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.ChatLog;
import chatutilities.core.chat.MessageType;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.players.PlayerHeads;
import chatutilities.core.raids.RaidChat;
import chatutilities.core.raids.RaidParty;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.PlayerPicker;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Raids" view of the chat page: raid posts from public and clan chat (with stars and Pokémon)
 * with one-click TPA / invite, plus your own raid party driven by the {@code /raids} commands.
 */
final class RaidsPane {
    /** Width of the side column: narrower in a small panel (set by build). */
    static int SIDE = 158;
    private static final int ROW = 28;
    private static final int BTN_H = 12;
    private static final long MAX_AGE_MS = 90 * 60_000L;

    private record Post(ChatEntry entry, RaidChat.Info info) {
    }

    private final ChatSection owner;
    private TextRenderer tr;
    private List<Post> posts = List.of();
    private long postsRev = -1;
    private long postsMinute = -1;
    private int scroll;
    private String inviteDraft = "";
    /** Players already invited (lower case) and when; their older posts are hidden. */
    private final Map<String, Long> invited = new HashMap<>();

    /** Height of the raid card on top. */
    private static final int CARD_H = 52;
    private int cardX;
    private int cardY;
    private int cardW;
    /** Join requests drawn in the lobby: {top, name}, for clicks. */
    private final List<Object[]> requestRows = new ArrayList<>();
    private int fx;
    private int fy;
    private int fw;
    private int fh;
    private int sx;
    private int sy;
    private int sh;

    private PlayerPicker picker;
    private UiButton acceptBtn;
    private UiButton startBtn;
    private UiButton leaveBtn;
    private UiButton openBtn;

    /** Two pages: your room (big card and lobby) and the raid posts of the chat. */
    private enum Mode { ROOM, POSTS }

    private static Mode mode = Mode.POSTS;
    /** Whether you were in a room (or invited) at the last check: the page follows it. */
    private static Boolean lastIn;
    /** Lobby area of the room page, and the join requests' column. */
    private int lx;
    private int lw;
    private int reqX;
    private int reqW;

    RaidsPane(ChatSection owner) {
        this.owner = owner;
    }

    PlayerPicker picker() {
        return picker;
    }

    /**
     * @param x      left edge of the whole view
     * @param top    top of the view (below the chips)
     * @param w      full width
     * @param bottom bottom of the feed (above the chat input)
     * @param end    bottom of the section (the side column goes down to here)
     */
    void build(TextRenderer tr, int x, int top, int w, int bottom, int end) {
        SIDE = Math.max(124, Math.min(158, w * 2 / 5));
        this.tr = tr;
        boolean in = inRoom();
        if (lastIn == null || lastIn != in) {
            mode = in ? Mode.ROOM : Mode.POSTS;
            lastIn = in;
        }
        // Page switch on top: "Mi sala" and "Anuncios", each page uses the whole width.
        int tabW = Math.min(96, (w - 90) / 2);
        int count = posts().size();
        owner.add(new UiButton(x, top, tabW, 16, "Mi sala", UiButton.Style.NAV, () -> page(Mode.ROOM))
                .selected(mode == Mode.ROOM));
        owner.add(new UiButton(x + tabW + 4, top, tabW, 16, count > 0 ? "Anuncios \u00b7 " + count : "Anuncios",
                UiButton.Style.NAV, () -> page(Mode.POSTS)).selected(mode == Mode.POSTS));
        int content = top + 21;
        cardX = x;
        cardY = content;
        cardW = w;
        int below = content + CARD_H + 6;
        fx = x;
        fy = content;
        fw = w;
        fh = bottom - content;
        sx = x + w - SIDE;
        lx = x;
        lw = w;
        sy = below;
        sh = end - 26 - below;
        int fieldY = end - 20;
        UiField field = owner.add(new UiField(tr, sx, fieldY, SIDE - 52, 20, "Invitar jugador…"));
        field.setText(inviteDraft);
        picker = new PlayerPicker(field, s -> inviteDraft = s, null);
        owner.add(new UiButton(sx + SIDE - 48, fieldY, 48, 20, "Invitar", UiButton.Style.ACCENT,
                () -> invite(picker.value())).dim(() -> !RaidParty.canInvite())
                .tooltip("Solo el líder de la sala puede invitar"));
        int half = (SIDE - 4) / 2;
        int right = x + w - 6;
        boolean room = mode == Mode.ROOM;
        startBtn = owner.add(new UiButton(right - 116, cardY + CARD_H - 22, 56, 16, "Iniciar", UiButton.Style.SUCCESS, this::start)
                .tooltip("Empezar la raid"));
        leaveBtn = owner.add(new UiButton(right - 56, cardY + CARD_H - 22, 56, 16, "Salir", UiButton.Style.DANGER, this::leave)
                .tooltip("Salir de la raid"));
        int ow = tr.getWidth("Abrir sala") + 12;
        openBtn = owner.add(new UiButton(x + w - ow, top, ow, 16, "Abrir sala", UiButton.Style.NORMAL, () -> {
            if (!inRoom()) {
                owner.status("No estás en ninguna raid. Busca una en Anuncios o pide que te inviten.", Theme.WARN);
                return;
            }
            if (!RaidParty.openLobby()) {
                owner.status("No se pudo abrir la sala de raids.", Theme.WARN);
            }
        }).tooltip("Abre el menú de raids del servidor,\nel mismo que su tecla"));
        acceptBtn = owner.add(new UiButton(right - 178, cardY + CARD_H - 22, 56, 16, "Aceptar", UiButton.Style.SUCCESS, this::accept)
                .tooltip("Unirte a la raid"));
        if (!room) {
            startBtn.setY(-100);
            leaveBtn.setY(-100);
            acceptBtn.setY(-100);
        }
        refresh();
    }

    private static boolean inRoom() {
        return RaidParty.lobby(ChatUtilitiesCore.self()) != null || RaidParty.invite() != null;
    }

    private void page(Mode m) {
        if (mode != m) {
            mode = m;
            scroll = 0;
            owner.screen.relayout();
        }
    }

    void tick() {
        picker.tick();
        refresh();
    }

    private void refresh() {
        boolean in = inRoom();
        if (lastIn != null && lastIn != in) {
            // Joined, invited or left: show the page that matters now.
            lastIn = in;
            Mode want = in ? Mode.ROOM : Mode.POSTS;
            if (mode != want) {
                mode = want;
                owner.screen.relayout();
                return;
            }
        }
        boolean room = mode == Mode.ROOM;
        String self = ChatUtilitiesCore.self();
        RaidParty.Lobby lobby = RaidParty.lobby(self);
        boolean raids = ServerCommands.usable("raids");
        acceptBtn.visible = room && RaidParty.invite() != null;
        openBtn.visible = RaidParty.canOpenLobby();
        acceptBtn.active = raids;
        leaveBtn.visible = room && lobby != null;
        leaveBtn.active = raids;
        startBtn.visible = room && lobby != null && RaidParty.isLeader(self);
        startBtn.active = raids;
    }

    private boolean check() {
        if (!ServerCommands.usable("raids")) {
            owner.status("Las raids no est\u00e1n disponibles aqu\u00ed.", Theme.DANGER);
            return false;
        }
        return true;
    }

    void invite(String name) {
        if (!ChatText.validName(name)) {
            owner.status("Escribe un nombre de jugador válido.", Theme.WARN);
            return;
        }
        if (name.equalsIgnoreCase(ChatUtilitiesCore.self())) {
            owner.status("No puedes invitarte a ti mismo.", Theme.WARN);
            return;
        }
        if (!check()) {
            return;
        }
        if (!RaidParty.canInvite()) {
            owner.status("Solo el líder de una sala de raid puede invitar.", Theme.WARN);
            return;
        }
        ServerCommands.send("raids invite " + name);
        RaidParty.dropRequest(name);
        invited.put(name.toLowerCase(Locale.ROOT), System.currentTimeMillis());
        postsRev = -1;
        if (picker != null && picker.value().equalsIgnoreCase(name)) {
            picker.field().setText("");
        }
        owner.status("Invitación de raid enviada a " + name + ".", Theme.SUCCESS);
    }

    /** TPA, or "Cancel" while your request to that player is still waiting. */
    private void tpa(String name) {
        chatutilities.ui.PlayerActions.tpOrCancel(name, owner::status);
    }

    private void accept() {
        RaidParty.Invite inv = RaidParty.invite();
        if (inv == null || !check()) {
            return;
        }
        ServerCommands.send(ServerCommands.raidAccept(inv.from()));
        RaidParty.accepted();
        owner.status("Uniéndote a la raid de " + inv.from() + "…", Theme.SUCCESS);
    }

    /** The "¿Seguro?" card is open. */
    private boolean asking;

    private void start() {
        if (check()) {
            asking = true;
        }
    }

    private int[] askCard() {
        int cw = Math.min(210, cardW - 12);
        return new int[]{cardX + (cardW - cw) / 2, cardY + 10, cw, 66};
    }

    void renderOverlay(DrawContext c, int mouseX, int mouseY) {
        RaidParty.Lobby lobby = RaidParty.lobby(ChatUtilitiesCore.self());
        if (asking && (mode != Mode.ROOM || lobby == null)) {
            asking = false;
        }
        if (!asking) {
            return;
        }
        int[] r = askCard();
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 400);
        c.fill(cardX, cardY, cardX + cardW, sy + sh, Theme.withAlpha(0, 0x90));
        Theme.box(c, r[0], r[1], r[2], r[3], Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF8), Theme.withAlpha(Theme.ACCENT, 0xC0));
        String t = tr.trimToWidth("¿Seguro que quieres iniciar la raid?", r[2] - 8);
        c.drawText(tr, t, r[0] + (r[2] - tr.getWidth(t)) / 2, r[1] + 10, Theme.BRIGHT, false);
        String n = lobby.members().size() + " de " + lobby.maxPlayers() + " jugadores en la sala";
        n = tr.trimToWidth(n, r[2] - 8);
        c.drawText(tr, n, r[0] + (r[2] - tr.getWidth(n)) / 2, r[1] + 24, Theme.MUTED, false);
        int by = r[1] + r[3] - 24;
        int nx = r[0] + r[2] / 2 - ASK_W - 4;
        int yx = r[0] + r[2] / 2 + 4;
        Theme.relief(c, tr, nx, by, ASK_W, 16, "No", Theme.btn("cancel"),
                mouseX >= nx && mouseX < nx + ASK_W && mouseY >= by && mouseY < by + 16);
        Theme.relief(c, tr, yx, by, ASK_W, 16, "Sí, iniciar", 0xFF16A34A,
                mouseX >= yx && mouseX < yx + ASK_W && mouseY >= by && mouseY < by + 16);
        c.getMatrices().pop();
    }

    private static final int ASK_W = 76;

    /** @return true when the "¿Seguro?" card used the click (any click outside "Sí" closes it) */
    boolean overlayClicked(double mx, double my, int button) {
        if (!asking) {
            return false;
        }
        int[] r = askCard();
        int by = r[1] + r[3] - 24;
        int yx = r[0] + r[2] / 2 + 4;
        asking = false;
        if (button == 0 && mx >= yx && mx < yx + ASK_W && my >= by && my < by + 16 && check()) {
            ServerCommands.send("raids start");
            owner.status("Iniciando la raid…", Theme.SUCCESS);
        }
        return true;
    }

    private void leave() {
        if (check()) {
            ServerCommands.send("raids leave");
            RaidParty.left();
            owner.status("Saliste de la raid.", Theme.MUTED);
        }
    }

    // ---- feed ----

    private List<Post> posts() {
        long rev = ChatUtilitiesCore.LOG.revision();
        long minute = System.currentTimeMillis() / 60_000L;
        if (rev == postsRev && minute == postsMinute) {
            return posts;
        }
        postsRev = rev;
        postsMinute = minute;
        long since = System.currentTimeMillis() - MAX_AGE_MS;
        List<ChatEntry> all = new ArrayList<>(ChatUtilitiesCore.LOG.snapshot(ChatLog.Channel.GENERAL,
                e -> e.type() == MessageType.PLAYER && e.time() >= since));
        all.addAll(ChatUtilitiesCore.LOG.snapshot(ChatLog.Channel.CLAN, e -> e.time() >= since));
        all.sort(Comparator.comparingLong(ChatEntry::time).reversed());
        String self = ChatUtilitiesCore.self();
        Set<String> seen = new HashSet<>();
        List<Post> out = new ArrayList<>();
        for (ChatEntry e : all) {
            if (e.sender().isEmpty() || e.sender().equalsIgnoreCase(self)) {
                continue;
            }
            RaidChat.Info info = RaidChat.raid(e.body());
            String key = e.sender().toLowerCase(Locale.ROOT);
            Long invitedAt = invited.get(key);
            if (invitedAt != null && e.time() <= invitedAt) {
                seen.add(key);
                continue;
            }
            if (info != null && seen.add(key)) {
                out.add(new Post(e, info));
            }
        }
        posts = out;
        return out;
    }

    private static int kindColor(RaidChat.Kind k) {
        return switch (k) {
            case OFFER -> Theme.SUCCESS;
            case SEEK -> Theme.INFO;
            case TRADE -> Theme.WARN;
            case BUY -> Theme.DANGER_SOFT;
        };
    }

    private int visibleRows() {
        return Math.max(1, (fh - 4) / ROW);
    }

    void render(DrawContext c, int mouseX, int mouseY) {
        if (mode == Mode.ROOM) {
            renderCard(c);
            renderSide(c, mouseX, mouseY);
        } else {
            renderFeed(c, mouseX, mouseY);
        }
    }

    /** The raid you are in (or invited to): the Pokémon big, its stars, state and players. */
    private void renderCard(DrawContext c) {
        String self = ChatUtilitiesCore.self();
        RaidParty.Lobby lobby = RaidParty.lobby(self);
        RaidParty.Invite inv = RaidParty.invite();
        long now = System.currentTimeMillis();
        int gold = 0xFFFFD34D;
        Theme.box(c, cardX, cardY, cardW, CARD_H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xB0),
                Theme.withAlpha(lobby != null || inv != null ? gold : Theme.BORDER_STRONG, 0x90));
        String pokemon = lobby != null ? lobby.pokemon() : inv != null ? inv.pokemon() : "";
        int stars = lobby != null ? lobby.stars() : inv != null ? inv.stars() : 0;
        // Framed Pokémon, drawn big.
        Theme.box(c, cardX + 5, cardY + 5, 42, 42, Theme.R_SMALL, Theme.withAlpha(0xFF000000, 0x55), Theme.withAlpha(gold, 0x50));
        var m = c.getMatrices();
        m.push();
        m.translate(cardX + 8, cardY + 8, 0);
        m.scale(2.25f, 2.25f, 1f);
        c.drawItem(pokemon.isEmpty() ? chatutilities.hud.HudOverlay.legendIcon() : chatutilities.hud.HudOverlay.pokemonIcon(pokemon), 0, 0);
        m.pop();
        int tx = cardX + 54;
        if (lobby == null && inv == null) {
            m.push();
            m.translate(tx, cardY + 8, 0);
            m.scale(1.4f, 1.4f, 1f);
            c.drawText(tr, "Sin raid", 0, 0, Theme.TEXT, true);
            m.pop();
            c.drawText(tr, tr.trimToWidth("Acepta una invitación o busca una raid en Anuncios.", cardX + cardW - 10 - tx),
                    tx, cardY + 28, Theme.MUTED, false);
            return;
        }
        String name = pokemon.isEmpty() ? "Raid" : pokemon;
        m.push();
        m.translate(tx, cardY + 6, 0);
        m.scale(1.4f, 1.4f, 1f);
        c.drawText(tr, tr.trimToWidth(name, (int) ((cardX + cardW - 8 - tx) / 1.4f)), 0, 0, 0xFFFFFFFF, true);
        m.pop();
        StringBuilder st = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            st.append(i < stars ? '★' : '☆');
        }
        c.drawText(tr, st.toString(), tx, cardY + 21, gold, false);
        String line;
        if (lobby != null) {
            String count = lobby.maxPlayers() > 0 ? lobby.members().size() + "/" + lobby.maxPlayers() + " jugadores" : "";
            line = lobby.state() + (count.isEmpty() ? "" : " · " + count);
        } else {
            long left = Math.max(0, (RaidParty.INVITE_MS - (now - inv.time())) / 1000);
            line = inv.from() + " te invita · " + left + "s";
            PlayerSkinDrawer.draw(c, PlayerHeads.get(inv.from()), tx, cardY + 33, 10);
            tx += 13;
        }
        int lineRight = (startBtn.visible || acceptBtn.visible ? Math.min(acceptBtn.visible ? acceptBtn.getX() : 9999,
                startBtn.visible ? startBtn.getX() : leaveBtn.getX()) : leaveBtn.visible ? leaveBtn.getX() : cardX + cardW) - 6;
        c.drawText(tr, tr.trimToWidth(line, Math.max(0, lineRight - tx)), tx, cardY + 34, Theme.MUTED, false);
    }

    /** Row positions of the last frame: {post index, top, height}, used for clicks. */
    private final List<int[]> rowRects = new ArrayList<>();
    private static final int BTN_W = 36;

    /** Wrapped message of a post; the whole text is shown, never cut. */
    private List<net.minecraft.text.OrderedText> bodyLines(Post p) {
        int textW = Math.max(40, fx + fw - 6 - BTN_W - 6 - (fx + 31));
        return tr.wrapLines(net.minecraft.text.Text.literal(p.entry().body()), textW);
    }

    /** TPA and MSG are stacked and centred vertically in the row. */
    private static int buttonsTop(int rowY, int rowH) {
        return rowY + (rowH - (BTN_H * 2 + 3)) / 2;
    }

    /** Friends' raid cards of the last frame: {top} and the friend, used for clicks. */
    private final List<Object[]> friendCards = new ArrayList<>();
    private static final int FRIEND_CARD = 22;

    /** Raids that your friends with the mod are leading right now, newest data from the friends server. */
    private static List<chatutilities.core.friends.FriendsService.Friend> friendRaids() {
        var snap = chatutilities.core.friends.FriendsService.snapshot();
        List<chatutilities.core.friends.FriendsService.Friend> out = new ArrayList<>();
        if (snap != null) {
            for (var f : snap.friends()) {
                if (f.online() && f.raid() != null) {
                    out.add(f);
                }
            }
        }
        return out;
    }

    /** Opens Mi sala (the panel key pressed on a friend's raid notice). */
    static void showRoom() {
        mode = Mode.ROOM;
    }

    /** Gold cards on top of the feed: a friend's raid with a Unirme button. Returns the height used. */
    private int renderFriendRaids(DrawContext c, int mouseX, int mouseY) {
        friendCards.clear();
        int used = drawFriendCards(c, fx, fy, fw, fy + fh / 2, mouseX, mouseY);
        int y = fy + used;
        if (y > fy) {
            c.fill(fx + 4, y + 1, fx + fw - 4, y + 2, Theme.BORDER);
            y += 4;
        }
        return y - fy;
    }

    /** Friends' raid cards from (x, y) down to {@code bottom}; returns the height used. */
    private int drawFriendCards(DrawContext c, int fx, int fy, int fw, int bottom, int mouseX, int mouseY) {
        int y = fy;
        for (var f : friendRaids()) {
            if (y + FRIEND_CARD > bottom) {
                break;
            }
            boolean hover = mouseX >= fx && mouseX < fx + fw && mouseY >= y && mouseY < y + FRIEND_CARD;
            Theme.box(c, fx, y, fw, FRIEND_CARD - 2, Theme.R_SMALL, Theme.withAlpha(Theme.GOLD, hover ? 0x30 : 0x1C),
                    Theme.withAlpha(Theme.GOLD, 0x80));
            PlayerSkinDrawer.draw(c, PlayerHeads.get(f.name()), fx + 5, y + 3, 14);
            String title = "\u2665 " + f.name();
            c.drawText(tr, title, fx + 24, y + 2, Theme.SUCCESS, false);
            int btnLeft = fx + fw - 6 - 48;
            c.drawText(tr, tr.trimToWidth(f.raid().label(), Math.max(0, btnLeft - fx - 30)), fx + 24, y + 11, Theme.GOLD, false);
            if (f.raid().joinable() && chatutilities.core.friends.FriendsService.joinAsked(f.code())) {
                // Asked already: the friend's invitation arrives as a raid invite.
                String asked = "Pedido";
                c.drawText(tr, asked, btnLeft + (48 - tr.getWidth(asked)) / 2, y + 6, Theme.FAINT, false);
            } else if (f.raid().joinable()) {
                drawMini(c, btnLeft, y + (FRIEND_CARD - 2 - BTN_H) / 2, 48, "Unirme", Theme.btn("join"), mouseX, mouseY, true);
            } else {
                String full = "Llena";
                c.drawText(tr, full, btnLeft + (48 - tr.getWidth(full)) / 2, y + 6, Theme.FAINT, false);
            }
            friendCards.add(new Object[]{y, f, fx, fw});
            y += FRIEND_CARD;
        }
        return y - fy;
    }

    private int feedTop = 0;

    private void renderFeed(DrawContext c, int mouseX, int mouseY) {
        rowRects.clear();
        int used = renderFriendRaids(c, mouseX, mouseY);
        feedTop = fy + used;
        List<Post> list = posts();
        if (list.isEmpty()) {
            return;
        }
        scroll = Math.max(0, Math.min(scroll, list.size() - 1));
        long now = System.currentTimeMillis();
        Theme.scissor(c, fx, feedTop, fx + fw, fy + fh);
        int ry = feedTop;
        for (int i = scroll; i < list.size() && ry < fy + fh; i++) {
            Post p = list.get(i);
            List<net.minecraft.text.OrderedText> lines = bodyLines(p);
            // Tall enough for the text and for both buttons with a margin.
            int rh = Math.max(BTN_H * 2 + 3 + 10, 15 + lines.size() * 10 + 4);
            boolean hover = mouseX >= fx && mouseX < fx + fw && mouseY >= ry && mouseY < ry + rh;
            if (hover) {
                Theme.round(c, fx, ry, fw, rh - 1, Theme.R_SMALL, Theme.CARD_HOVER);
            }
            Theme.round(c, fx + 2, ry + 4, 2, rh - 9, 1, kindColor(p.info().kind()));
            String name = p.entry().sender();
            PlayerSkinDrawer.draw(c, PlayerHeads.get(name), fx + 8, ry + 5, 16);
            int tx = fx + 31;
            int btnLeft = fx + fw - 6 - BTN_W;
            c.drawText(tr, name, tx, ry + 4, ChatLog.isAlly(p.entry()) ? ChatSection.ALLY_COLOR
                    : p.entry().type() == MessageType.CLAN ? MessageType.CLAN.color : Theme.TEXT, false);
            int after = tx + tr.getWidth(name) + 6;
            String summary = p.info().summary();
            // What the player wants first ("Compra cupo", "Busca raid"...), then stars and Pokémon.
            String label = summary.isEmpty() ? p.info().kind().label : p.info().kind().label + " · " + summary;
            int labelColor = summary.isEmpty() ? Theme.MUTED : Theme.GOLD;
            String ago = ago(now - p.entry().time());
            int agoW = tr.getWidth(ago);
            c.drawText(tr, tr.trimToWidth(label, Math.max(0, btnLeft - after - agoW - 10)), after, ry + 4, labelColor, false);
            c.drawText(tr, ago, btnLeft - 6 - agoW, ry + 4, Theme.FAINT, false);
            int ly = ry + 15;
            for (var line : lines) {
                c.drawText(tr, line, tx, ly, Theme.MUTED, false);
                ly += 10;
            }
            int by = buttonsTop(ry, rh);
            // TPA turns into Cancel until the request expires, is answered or is cancelled.
            boolean waiting = chatutilities.ui.PlayerActions.openTp(name) != null;
            drawMini(c, btnLeft, by, BTN_W, waiting ? "Cancel" : "TPA", waiting ? Theme.btn("cancel") : Theme.btn("tpa"),
                    mouseX, mouseY, true);
            drawMini(c, btnLeft, by + BTN_H + 3, BTN_W, "MSG", Theme.btn("msg"), mouseX, mouseY, true);
            rowRects.add(new int[]{i, ry, rh});
            ry += rh;
        }
        c.disableScissor();
        if (list.size() > 1) {
            int thumb = Math.max(10, fh / Math.max(1, list.size()));
            int pos = (int) ((long) (fh - thumb) * scroll / Math.max(1, list.size() - 1));
            Theme.round(c, fx + fw - 2, fy + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
    }

    private static String ago(long ms) {
        long min = ms / 60_000L;
        return min < 1 ? "ahora" : "hace " + min + "m";
    }

    private void drawMini(DrawContext c, int bx, int by, int bw, String text, int accent, int mouseX, int mouseY,
                          boolean strong) {
        boolean hover = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + BTN_H;
        Theme.relief(c, tr, bx, by, bw, BTN_H, text, accent, hover);
    }

    // ---- room page: the lobby ----

    private static final int SLOT_H = 26;

    /** Players of your room as cards with big heads (two columns when there is room), then join requests. */
    private void renderSide(DrawContext c, int mouseX, int mouseY) {
        requestRows.clear();
        String self = ChatUtilitiesCore.self();
        RaidParty.Lobby lobby = RaidParty.lobby(self);
        long now = System.currentTimeMillis();
        List<String> requests = RaidParty.requests();
        // Requests get a column on the right when there are any and the panel is wide.
        boolean split = !requests.isEmpty() && lw >= 300;
        reqW = split ? Math.min(150, lw / 3) : lw;
        int gridW = split ? lw - reqW - 8 : lw;
        reqX = split ? lx + gridW + 8 : lx;
        int bottom = sy + sh;
        String title = lobby == null ? "Lobby" : "Lobby \u00b7 " + lobby.members().size()
                + (lobby.maxPlayers() > 0 ? "/" + lobby.maxPlayers() : "");
        c.drawText(tr, title, lx + 2, sy, Theme.ACCENT, false);
        int cy = sy + 12;
        friendCards.clear();
        if (lobby == null) {
            c.drawText(tr, "No estás en una raid.", lx + 2, cy + 2, Theme.MUTED, false);
            cy += 14;
            // Friends' raids you can join, right here.
            if (!friendRaids().isEmpty() && cy + 12 + FRIEND_CARD <= bottom) {
                c.drawText(tr, "\u2665 Raids de amigos", lx + 2, cy + 2, Theme.SUCCESS, false);
                cy += 13;
                cy += drawFriendCards(c, lx, cy, lw, bottom, mouseX, mouseY);
            }
        } else {
            int cols = gridW >= 260 ? 2 : 1;
            int cw = (gridW - (cols - 1) * 6) / cols;
            int places = Math.max(lobby.members().size(), lobby.maxPlayers());
            for (int i = 0; i < places; i++) {
                int col = i % cols;
                int top = cy + (i / cols) * (SLOT_H + 4);
                if (top + SLOT_H > bottom) {
                    break;
                }
                int bx = lx + col * (cw + 6);
                if (i >= lobby.members().size()) {
                    Theme.box(c, bx, top, cw, SLOT_H, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0x60),
                            Theme.withAlpha(Theme.BORDER, 0x80));
                    c.drawText(tr, "Libre", bx + 30, top + 9, Theme.FAINT, false);
                    continue;
                }
                RaidParty.Member m = lobby.members().get(i);
                boolean me = m.name().equalsIgnoreCase(self);
                int edge = m.leader() ? 0xFFFFD34D : m.ready() ? Theme.SUCCESS : Theme.BORDER_STRONG;
                Theme.box(c, bx, top, cw, SLOT_H, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0xB0), Theme.withAlpha(edge, 0x90));
                PlayerSkinDrawer.draw(c, PlayerHeads.get(m.name()), bx + 4, top + 3, 20);
                String mark = m.leader() ? "\u265b L\u00edder" : m.ready() ? "\u2714 Listo" : "Esperando";
                c.drawText(tr, tr.trimToWidth(m.name(), cw - 34), bx + 30, top + 4, me ? Theme.ACCENT : Theme.TEXT, false);
                c.drawText(tr, mark, bx + 30, top + 14, m.leader() ? 0xFFFFD34D : m.ready() ? Theme.SUCCESS : Theme.FAINT, false);
            }
            int rows = (Math.min(places, 99) + cols - 1) / cols;
            cy += rows * (SLOT_H + 4);
        }
        int ry = split ? sy : cy + 4;
        if (!requests.isEmpty() && ry + 22 < bottom) {
            if (split) {
                c.fill(reqX - 4, sy, reqX - 3, bottom, Theme.BORDER);
            }
            c.drawText(tr, "Quieren unirse \u00b7 " + requests.size(), reqX + 2, ry, Theme.INFO, false);
            ry += 12;
            for (String r : requests) {
                if (ry + 14 > bottom) {
                    break;
                }
                PlayerSkinDrawer.draw(c, PlayerHeads.get(r), reqX + 2, ry + 1, 10);
                // Friends who asked through the friends server: green with a heart.
                boolean friend = RaidParty.isFriendRequest(r);
                c.drawText(tr, tr.trimToWidth(friend ? "\u2665 " + r : r, reqW - 62), reqX + 16, ry + 2,
                        friend ? Theme.SUCCESS : Theme.TEXT, false);
                drawMini(c, reqX + reqW - 44, ry, 42, "Invitar", Theme.btn("raid"), mouseX, mouseY, true);
                requestRows.add(new Object[]{ry, r});
                ry += 15;
            }
        }
        String reply = RaidParty.lastReply(now);
        if (!reply.isEmpty()) {
            c.drawText(tr, tr.trimToWidth(reply, lw - 4), lx + 2, bottom - 9, Theme.FAINT, false);
        }
    }

    // ---- input ----

    boolean mouseClicked(double mx, double my, int button) {
        if (friendCardClicked(mx, my, button)) {
            return true;
        }
        if (mode == Mode.ROOM) {
            return requestClicked(mx, my, button);
        }
        if (my < feedTop) {
            return false;
        }
        return feedClicked(mx, my, button);
    }

    private boolean friendCardClicked(double mx, double my, int button) {
        for (Object[] card : friendCards) {
            int top = (int) card[0];
            var f = (chatutilities.core.friends.FriendsService.Friend) card[1];
            int cx = (int) card[2];
            int cw = (int) card[3];
            if (mx < cx || mx >= cx + cw || my < top || my >= top + FRIEND_CARD - 2) {
                continue;
            }
            if (button == 1) {
                owner.openNameMenu(f.name(), mx, my);
                return true;
            }
            int btnLeft = cx + cw - 6 - 48;
            if (button == 0 && mx >= btnLeft && f.raid().joinable()
                    && !chatutilities.core.friends.FriendsService.joinAsked(f.code())
                    && chatutilities.core.friends.FriendsService.join(f.code(), f.name())) {
                owner.status("Pidiendo unirte a la raid de " + f.name() + "\u2026", Theme.SUCCESS);
            }
            return true;
        }
        return false;
    }

    private boolean feedClicked(double mx, double my, int button) {
        List<Post> list = posts();
        if (mx >= fx && mx < fx + fw && my >= fy && my < fy + fh) {
            for (int[] r : rowRects) {
                if (my < r[1] || my >= r[1] + r[2] || r[0] >= list.size()) {
                    continue;
                }
                String name = list.get(r[0]).entry().sender();
                if (button == 1) {
                    owner.openNameMenu(name, mx, my);
                    return true;
                }
                int btnLeft = fx + fw - 6 - BTN_W;
                if (mx >= btnLeft && mx < btnLeft + BTN_W) {
                    int by = buttonsTop(r[1], r[2]);
                    if (my >= by && my < by + BTN_H) {
                        tpa(name);
                        return true;
                    }
                    if (my >= by + BTN_H + 3 && my < by + 2 * BTN_H + 3) {
                        // Straight to the private conversation with this player.
                        owner.openPrivate(name);
                        owner.screen.relayout();
                        return true;
                    }
                }
                if (mx < fx + 31 + tr.getWidth(name)) {
                    picker.field().setText(name);
                    return true;
                }
                return false;
            }
            return false;
        }
        return false;
    }

    /** A click on a join request drawn in the lobby: "Invitar", or its name with the right button. */
    private boolean requestClicked(double mx, double my, int button) {
        boolean onInvite = mx >= reqX + reqW - 44 && mx < reqX + reqW - 2;
        boolean onName = button == 1 && mx >= reqX && mx < reqX + reqW - 44;
        if (!onInvite && !onName) {
            return false;
        }
        for (Object[] row : requestRows) {
            int cy = (Integer) row[0];
            String r = (String) row[1];
            if (my >= cy && my < cy + BTN_H) {
                if (onName) {
                    owner.openNameMenu(r, mx, my);
                } else if (button == 0) {
                    invite(r);
                }
                return true;
            }
        }
        return false;
    }

    boolean mouseScrolled(double mx, double my, double amount) {
        if (mode == Mode.POSTS && mx >= fx && mx < fx + fw && my >= fy && my < fy + fh) {
            scroll = Math.max(0, scroll - (int) Math.signum(amount));
            return true;
        }
        return false;
    }
}
