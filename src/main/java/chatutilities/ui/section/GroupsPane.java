package chatutilities.ui.section;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.friends.Groups;
import chatutilities.core.players.PlayerHeads;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.MessageListView;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Grupos tab of the chat: group chats between mod users. Groups and invitations on the left,
 * the open group on the right (members, messages and the message box), or the form to create a
 * group or invite a friend.
 */
final class GroupsPane {
    private int LIST_W = 132;
    private static final int ROW = 18;
    private static final int INPUT_H = 20;
    private static final int HEAD_H = 18;

    private enum Mode { CHAT, CREATE, INVITE }

    private final ChatSection owner;
    private final MessageListView list = new MessageListView(GroupsPane::format, "");
    private TextRenderer tr;
    private int x;
    private int y;
    private int w;
    private int h;
    private long selected = -1;
    private Mode mode = Mode.CHAT;
    private UiField input;
    private UiField nameField;
    private UiField filterField;
    private String filterDraft = "";
    /** First friend row shown in the create / invite forms. */
    private int formScroll;
    private int formTop;
    private int formRows;
    private int formCount;
    /** Typed and not sent, by group. */
    private final java.util.Map<Long, String> drafts = new java.util.HashMap<>();
    private String nameDraft = "";
    /** Owner editing the open group's name in the header. */
    private boolean renaming;
    private String renameDraft = "";
    private final Set<String> picked = new LinkedHashSet<>();
    private boolean focusPending;
    /** Message being answered in the open group, or null. */
    private ChatEntry replyTo() {
        return chatutilities.core.chat.Replies.replyTo("grp:" + selected);
    }

    private void answer(ChatEntry e) {
        chatutilities.core.chat.Replies.setReplyTo("grp:" + selected, e);
        focusPending = e != null;
        owner.screen.relayout();
    }

    /** Deletes a message from this computer; the others keep theirs. */
    private void deleteMessage(ChatEntry e) {
        boolean bar = replyTo() == e;
        Groups.remove(e);
        chatutilities.core.chat.Replies.forget(e);
        chatutilities.core.pokemon.PokeShares.remove(e);
        if (bar) {
            owner.screen.relayout();
        }
    }

    /** Lines of the quote in the reply bar, for the width {@link #replyW}. */
    private java.util.List<net.minecraft.text.OrderedText> replyLines = java.util.List.of();
    private ChatEntry replyLinesOf;
    private int replyW = -1;

    /** Height of the reply bar: the name line plus the whole quote. */
    private int replyH(net.minecraft.client.font.TextRenderer tr, int rw) {
        ChatEntry replyTo = replyTo();
        if (replyTo == null) {
            return 0;
        }
        if (chatutilities.core.pokemon.PokeShares.gifOf(replyTo) != null) {
            replyLines = List.of();
            replyLinesOf = replyTo;
            replyW = rw;
            return 16 + chatutilities.ui.widget.BubbleListView.QUOTE_GIF_H;
        }
        if (replyLinesOf != replyTo || replyW != rw) {
            replyLinesOf = replyTo;
            replyW = rw;
            replyLines = chatutilities.core.chat.Replies.wrap(tr,
                    net.minecraft.text.Text.literal(chatutilities.core.chat.Replies.preview(replyTo.body(), 1000)), rw - 24);
        }
        return 13 + replyLines.size() * 9;
    }
    private long seenVersion = -1;
    /** Friend rows of the create / invite forms: y and name. */
    private final List<Object[]> friendRows = new ArrayList<>();
    /** Member chips of the open group: x, y, w and name (for the right-click menu and "sacar"). */
    private final List<Object[]> memberChips = new ArrayList<>();

    GroupsPane(ChatSection owner) {
        this.owner = owner;
    }

    private static Text format(ChatEntry e) {
        MutableText t = Text.empty().append(ChatSection.time(e));
        t.append(Text.literal(e.sender()).withColor(e.fromMe() ? Theme.ACCENT : Theme.INFO));
        if (chatutilities.core.pokemon.PokeShares.has(e)) {
            return t.append(Text.literal(":").withColor(Theme.MUTED));
        }
        return t.append(Text.literal(": " + e.body()).withColor(Theme.TEXT));
    }

    private Groups.Group group() {
        Groups.Group g = Groups.get(selected);
        if (g == null) {
            List<Groups.Group> all = Groups.list();
            for (Groups.Group o : all) {
                if (o.joined()) {
                    selected = o.id();
                    return o;
                }
            }
            if (!all.isEmpty()) {
                selected = all.get(0).id();
                return all.get(0);
            }
        }
        return g;
    }

    private boolean connected() {
        return FriendsService.status() == FriendsService.Status.ONLINE;
    }

    void build(TextRenderer tr, int x, int y, int w, int h) {
        this.tr = tr;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        LIST_W = Math.max(90, Math.min(132, w / 3));
        input = null;
        nameField = null;
        filterField = null;
        seenVersion = Groups.structure();
        int lx = x;
        UiButton create = owner.add(new UiButton(lx, y + h - 18, LIST_W, 18, "+ Nuevo grupo", UiButton.Style.ACCENT, () -> {
            mode = Mode.CREATE;
            picked.clear();
            nameDraft = "";
            filterDraft = "";
            formScroll = 0;
            owner.screen.relayout();
        }));
        create.active = connected() && Groups.joinedCount() < Groups.MAX_GROUPS;
        create.tooltip(Groups.joinedCount() >= Groups.MAX_GROUPS ? "Ya estás en " + Groups.MAX_GROUPS + " grupos"
                : "Crea un grupo con hasta " + (Groups.MAX_MEMBERS - 1) + " amigos");
        int rx = x + LIST_W + 8;
        int rw = w - LIST_W - 8;
        Groups.Group g = group();
        if (mode == Mode.CREATE || mode == Mode.INVITE && g != null && g.mine()) {
            int fy = y + 16;
            if (mode == Mode.CREATE) {
                nameField = owner.add(new UiField(tr, rx, fy, rw, 16, "Nombre del grupo…"));
                nameField.setMaxLength(24);
                nameField.setText(nameDraft);
                nameField.setChangedListener(s -> nameDraft = s);
                fy += 20;
                owner.add(new UiButton(rx + rw - 132, y + h - 18, 64, 18, "Crear", UiButton.Style.SUCCESS, this::createGroup).solid());
            }
            filterField = owner.add(new UiField(tr, rx, fy, rw, 16, "Buscar amigo…"));
            filterField.setMaxLength(16);
            filterField.setText(filterDraft);
            filterField.setChangedListener(s -> {
                filterDraft = s;
                formScroll = 0;
            });
            formTop = fy + 20;
            owner.add(new UiButton(rx + rw - 64, y + h - 18, 64, 18, mode == Mode.CREATE ? "Cancelar" : "Listo",
                    UiButton.Style.NORMAL, () -> {
                        mode = Mode.CHAT;
                        owner.screen.relayout();
                    }));
            return;
        }
        mode = Mode.CHAT;
        if (g == null) {
            return;
        }
        if (!g.joined()) {
            owner.add(new UiButton(rx + rw / 2 - 70, y + 60, 66, 18, "Aceptar", UiButton.Style.SUCCESS, () -> {
                Groups.simple("grp.accept", g.id());
            }).solid());
            owner.add(new UiButton(rx + rw / 2 + 4, y + 60, 66, 18, "Rechazar", UiButton.Style.DANGER, () -> {
                Groups.simple("grp.decline", g.id());
                selected = -1;
            }));
            return;
        }
        // Header buttons: invite (owner, room left), then leave or delete.
        int bx = rx + rw;
        bx -= 48;
        if (renaming && !g.mine()) {
            renaming = false;
        }
        if (renaming) {
            // The header becomes the name field, with Guardar and Cancelar.
            UiField nf = owner.add(new UiField(tr, rx, y, rw - 2 * 52, 14, "Nuevo nombre…"));
            nf.setMaxLength(24);
            nf.setText(renameDraft);
            nf.setChangedListener(t -> renameDraft = t);
            owner.add(new UiButton(rx + rw - 100, y, 48, 14, "Guardar", UiButton.Style.SUCCESS, () -> saveName(g)).solid());
            owner.add(new UiButton(rx + rw - 48, y, 48, 14, "Cancelar", UiButton.Style.NORMAL, () -> {
                renaming = false;
                owner.screen.relayout();
            }));
        } else if (g.mine()) {
            // Left of Borrar: at the same place Borrar covered it.
            owner.add(new UiButton(bx - 18, y, 14, 14, "✎", UiButton.Style.NORMAL, () -> {
                renaming = true;
                renameDraft = g.name();
                owner.screen.relayout();
            })).tooltip("Cambiar el nombre del grupo");
            owner.add(new UiButton(bx, y, 48, 14, "Borrar", UiButton.Style.DANGER, () -> confirmDelete(g)))
                    .tooltip("Borrar el grupo para todos");
            bx -= 18;
            if (g.members().size() < Groups.MAX_MEMBERS) {
                bx -= 52;
                owner.add(new UiButton(bx, y, 48, 14, "Invitar", UiButton.Style.ACCENT, () -> {
                    mode = Mode.INVITE;
                    owner.screen.relayout();
                })).tooltip("Invitar a un amigo");
            }
        } else {
            owner.add(new UiButton(bx, y, 48, 14, "Salir", UiButton.Style.DANGER, () -> {
                Groups.simple("grp.leave", g.id());
                selected = -1;
                owner.status("Saliste del grupo «" + g.name() + "».", Theme.MUTED);
            })).tooltip("Salir del grupo");
        }
        int bar = replyTo() != null ? replyH(tr, rw) + 4 : 0;
        list.setBounds(rx, y + HEAD_H + 4, rw, h - HEAD_H - 4 - INPUT_H - 6 - bar);
        int share = (INPUT_H + 4) * 2;
        int em = INPUT_H + 4;
        boolean gifs = chatutilities.core.config.ModConfig.get().gifShow;
        int gw = gifs ? INPUT_H + 8 : 0;
        input = owner.add(new UiField(tr, rx, y + h - INPUT_H, rw - 62 - share - em - gw, INPUT_H, "Mensaje para «" + g.name() + "»…"));
        owner.emojiPicker().close();
        owner.gifPicker().close();
        if (gifs) {
            owner.gifButton(rx + rw - 62 - share - em - gw + 4, y + h - INPUT_H, INPUT_H, url -> {
                if (sendGif(g, url)) {
                    list.toBottom();
                }
            });
        }
        owner.emojiButton(rx + rw - 62 - share - em, y + h - INPUT_H, INPUT_H, () -> input);
        input.setMaxLength(256);
        input.setText(drafts.getOrDefault(g.id(), ""));
        input.setChangedListener(s -> drafts.put(g.id(), s));
        owner.add(new UiButton(rx + rw - 62 - INPUT_H * 2 - 4, y + h - INPUT_H, INPUT_H, INPUT_H, "", UiButton.Style.NORMAL,
                () -> sharePokemon(g)).icon(chatutilities.ui.Art.of("pokemon"))
                .tooltip("Compartir un Pokémon"));
        owner.add(new UiButton(rx + rw - 62 - INPUT_H, y + h - INPUT_H, INPUT_H, INPUT_H, "", UiButton.Style.NORMAL,
                () -> shareItem(g)).icon(new net.minecraft.item.ItemStack(net.minecraft.item.Items.CHEST))
                .tooltip("Compartir un ítem"));
        owner.add(new UiButton(rx + rw - 58, y + h - INPUT_H, 58, INPUT_H, "Enviar", UiButton.Style.ACCENT, this::send).solid());
        focusPending = true;
    }

    /** Sends a GIF link to the group and keeps it in Recientes. */
    private boolean sendGif(Groups.Group g, String link) {
        com.google.gson.JsonObject gif = chatutilities.core.pokemon.PokeShares.gifCard(link);
        if (gif == null) {
            owner.status("Ese enlace no es un GIF permitido.", Theme.WARN);
            return false;
        }
        if (!Groups.send(g.id(), "", gif, replyTo())) {
            owner.status("Sin conexi\u00f3n con Amigos.", Theme.DANGER);
            return false;
        }
        chatutilities.core.gif.GifSaved.sent(chatutilities.core.pokemon.PokeShares.gifUrl(gif));
        if (replyTo() != null) {
            answer(null);
        }
        return true;
    }

    /** Group waiting for "¿Seguro?" in the card in the middle, or null. */
    private Groups.Group deleting;

    private void confirmDelete(Groups.Group g) {
        deleting = g;
    }

    /** {x, y, w, h} of the delete card, in the middle of the pane. */
    private int[] deleteCard() {
        int cw = Math.min(220, w - 20);
        int ch = 74;
        return new int[]{x + (w - cw) / 2, y + (h - ch) / 2, cw, ch};
    }

    private void createGroup() {
        String name = nameDraft.strip();
        if (picked.isEmpty()) {
            owner.status("Marca al menos un amigo.", Theme.WARN);
            return;
        }
        if (name.isEmpty()) {
            owner.status("Ponle un nombre al grupo.", Theme.WARN);
            return;
        }
        if (!Groups.create(name, new ArrayList<>(picked))) {
            owner.status("Sin conexión con Amigos.", Theme.DANGER);
            return;
        }
        // The answer decides: the group, or the server's reason (see tick).
        createAt = System.currentTimeMillis();
        owner.status("Creando el grupo…", Theme.MUTED);
    }

    private long createAt;

    /** Waits for the server's answer to "Crear". */
    private void watchCreate() {
        if (createAt == 0) {
            return;
        }
        long now = System.currentTimeMillis();
        long id = Groups.madeSince(createAt);
        if (id >= 0) {
            createAt = 0;
            owner.status("Grupo creado. Tus amigos recibieron la invitación.", Theme.SUCCESS);
            mode = Mode.CHAT;
            selected = id;
            owner.screen.relayout();
            return;
        }
        FriendsService.Notice n = FriendsService.notice();
        if (n != null && n.error() && n.at() >= createAt) {
            createAt = 0;
            owner.status(n.text(), Theme.DANGER);
            return;
        }
        if (now - createAt > 6000) {
            createAt = 0;
            owner.status("El servidor de amigos no respondió. Inténtalo otra vez.", Theme.DANGER);
        }
    }

    private void send() {
        Groups.Group g = group();
        if (input == null || g == null) {
            return;
        }
        String text = input.getText().strip();
        if (text.isEmpty()) {
            return;
        }
        if (chatutilities.core.pokemon.PokeShares.gifCard(text) != null) {
            // A GIF link alone: sent as a GIF to the group (only mod users are in groups).
            if (sendGif(g, text)) {
                input.setText("");
                list.toBottom();
            }
            return;
        }
        if (chatutilities.core.gif.GifLinks.mentionsGifSite(text)) {
            owner.status(java.util.Objects.requireNonNullElse(chatutilities.core.gif.GifLinks.refusal(text), "Ese enlace no se puede mandar."), Theme.WARN);
            return;
        }
        if (!Groups.send(g.id(), text, null, replyTo())) {
            owner.status("Sin conexión con Amigos.", Theme.DANGER);
            return;
        }
        input.setText("");
        list.toBottom();
        if (replyTo() != null) {
            answer(null);
        }
    }

    private void sharePokemon(Groups.Group g) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        mc.setScreen(new chatutilities.ui.PokemonPickerScreen(mc.currentScreen, "«" + g.name() + "»", card -> {
            if (!Groups.send(g.id(), "", card.toJson())) {
                owner.status("Sin conexión con Amigos.", Theme.DANGER);
            }
        }));
    }

    private void shareItem(Groups.Group g) {
        var mc = net.minecraft.client.MinecraftClient.getInstance();
        mc.setScreen(new chatutilities.ui.ItemPickerScreen(mc.currentScreen, "«" + g.name() + "»", stack -> {
            com.google.gson.JsonObject card = chatutilities.core.pokemon.PokeShares.itemCard(stack);
            if (card == null || card.toString().length() > 1500) {
                owner.status("Ese ítem tiene demasiados datos para compartirlo.", Theme.DANGER);
                return;
            }
            if (!Groups.send(g.id(), "", card)) {
                owner.status("Sin conexión con Amigos.", Theme.DANGER);
            }
        }));
    }

    void tick() {
        watchCreate();
        if (focusPending && input != null) {
            focusPending = false;
            owner.screen.setFocused(input);
        }
        if (seenVersion != Groups.structure()) {
            // A group appeared, changed or went away: rebuild the buttons (keeps the typed text).
            owner.screen.relayout();
        }
    }

    // ---- rendering ----

    /** Text that wraps to the width it has; returns the height used. */
    private int wrap(DrawContext c, String text, int tx, int ty, int tw, int color) {
        var lines = tr.wrapLines(net.minecraft.text.Text.literal(text), Math.max(20, tw));
        for (int i = 0; i < lines.size(); i++) {
            c.drawText(tr, lines.get(i), tx, ty + i * 11, color, false);
        }
        return lines.size() * 11;
    }

    void render(DrawContext c, int mouseX, int mouseY) {
        c.fill(x + LIST_W + 3, y, x + LIST_W + 4, y + h, Theme.BORDER);
        renderList(c, mouseX, mouseY);
        int rx = x + LIST_W + 8;
        int rw = w - LIST_W - 8;
        if (!connected()) {
            wrap(c, "Conecta con Amigos para usar los grupos.", rx + 4, y + 6, rw - 8, Theme.MUTED);
            return;
        }
        Groups.Group g = group();
        switch (mode) {
            case CREATE -> renderForm(c, rx, rw, mouseX, mouseY, null);
            case INVITE -> renderForm(c, rx, rw, mouseX, mouseY, g);
            default -> {
                if (g == null) {
                    int ty = y + 8;
                    ty += wrap(c, "Aún no tienes grupos.", rx + 4, ty, rw - 8, Theme.MUTED);
                    wrap(c, "Crea uno con hasta " + (Groups.MAX_MEMBERS - 1)
                            + " amigos para hablar todos juntos. Solo lo ven quienes tienen el mod.", rx + 4, ty, rw - 8, Theme.MUTED);
                    return;
                }
                if (!g.joined()) {
                    String t = g.owner() + " te invita a";
                    c.drawText(tr, t, rx + (rw - tr.getWidth(t)) / 2, y + 26, Theme.TEXT, false);
                    String n = "«" + g.name() + "»";
                    c.drawText(tr, n, rx + (rw - tr.getWidth(n)) / 2, y + 40, Theme.ACCENT, false);
                    return;
                }
                Groups.viewing(g.id());
                if (!renaming) {
                    renderMembers(c, g, rx, mouseX, mouseY);
                }
                ChatEntry replyTo = replyTo();
                if (replyTo != null) {
                    // Bar over the message box: who is being answered, and ✕ to stop.
                    int rh = replyH(tr, rw);
                    int by = y + h - INPUT_H - 4 - rh;
                    Theme.round(c, rx, by, rw, rh, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0xC0));
                    c.fill(rx, by + 2, rx + 2, by + rh - 2, Theme.ACCENT);
                    c.drawText(tr, tr.trimToWidth("Respondiendo a " + replyTo.sender(), rw - 24), rx + 6, by + 3, Theme.ACCENT, false);
                    String gif = chatutilities.core.pokemon.PokeShares.gifOf(replyTo);
                    if (gif != null) {
                        chatutilities.ui.widget.BubbleListView.drawQuoteGif(c, tr, gif, rx + 6, by + 13);
                    }
                    int ql = by + 12;
                    for (net.minecraft.text.OrderedText l : replyLines) {
                        c.drawText(tr, l, rx + 6, ql, Theme.MUTED, false);
                        ql += 9;
                    }
                    boolean xh = mouseX >= rx + rw - 14 && mouseX < rx + rw && mouseY >= by && mouseY < by + rh;
                    c.drawText(tr, "✕", rx + rw - 11, by + 3, xh ? Theme.DANGER : Theme.FAINT, false);
                }
                list.setEmptyText("Escribe el primer mensaje del grupo.");
                list.render(c, tr, Groups.version() * 31 + g.id(), Groups.messages(g.id()), mouseX, mouseY);
            }
        }
    }

    private void renderMembers(DrawContext c, Groups.Group g, int rx, int mouseX, int mouseY) {
        memberChips.clear();
        int mx = rx;
        int room = x + w - (g.mine() ? 128 : 110) - rx;
        int full = 0;
        for (Groups.Member m : g.members()) {
            full += 12 + tr.getWidth(m.name()) + 6 + 8 + 4;
        }
        boolean heads = full > room;
        for (Groups.Member m : g.members()) {
            if (heads) {
                // Too many to write: one head per member, the name on hover.
                boolean hover = mouseX >= mx && mouseX < mx + 14 && mouseY >= y && mouseY < y + 14;
                Theme.box(c, mx, y, 14, 14, Theme.R_SMALL, hover ? Theme.CARD_HOVER : Theme.withAlpha(Theme.BASE, 0x90),
                        m.name().equalsIgnoreCase(g.owner()) ? Theme.GOLD : !m.joined() ? Theme.BORDER : Theme.BORDER_STRONG);
                PlayerSkinDrawer.draw(c, PlayerHeads.get(m.name()), mx + 3, y + 3, 8);
                if (online(m.name())) {
                    Theme.round(c, mx + 10, y + 10, 4, 4, 2, Theme.SUCCESS);
                }
                if (hover) {
                    hoverName = m.name() + (!m.joined() ? " (invitado)" : m.name().equalsIgnoreCase(g.owner()) ? " (creador)" : "");
                }
                memberChips.add(new Object[]{mx, y, 14, m.name()});
                mx += 16;
                continue;
            }
            boolean on = online(m.name());
            int cw = 12 + tr.getWidth(m.name()) + 6 + 8;
            boolean hover = mouseX >= mx && mouseX < mx + cw && mouseY >= y && mouseY < y + 14;
            Theme.box(c, mx, y, cw, 14, Theme.R_SMALL, hover ? Theme.CARD_HOVER : Theme.withAlpha(Theme.BASE, 0x90), Theme.BORDER);
            PlayerSkinDrawer.draw(c, PlayerHeads.get(m.name()), mx + 3, y + 3, 8);
            c.drawText(tr, m.name(), mx + 14, y + 3, !m.joined() ? Theme.FAINT
                    : m.name().equalsIgnoreCase(g.owner()) ? Theme.GOLD : Theme.TEXT, false);
            // Green dot: connected to the server now; grey: not.
            Theme.round(c, mx + cw - 8, y + 5, 4, 4, 2, on ? Theme.SUCCESS : Theme.withAlpha(Theme.MUTED, 0x80));
            memberChips.add(new Object[]{mx, y, cw, m.name()});
            mx += cw + 4;
        }
    }

    private String hoverName;

    /** Connected to the server right now (in the player list), or you. */
    private static boolean online(String name) {
        if (name.equalsIgnoreCase(ChatUtilitiesCore.self())) {
            return true;
        }
        // Same source as Amigos first: the friends server knows who is connected.
        var snap = chatutilities.core.friends.FriendsService.snapshot();
        if (snap != null) {
            for (var f : snap.friends()) {
                if (f.name().equalsIgnoreCase(name)) {
                    return f.online();
                }
            }
        }
        if (chatutilities.core.friends.ModPresence.has(name)) {
            return true;
        }
        // Not a friend: the server's player list, any case.
        var h = net.minecraft.client.MinecraftClient.getInstance().getNetworkHandler();
        if (h == null) {
            return false;
        }
        for (var e : h.getPlayerList()) {
            if (e.getProfile().getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private void renderList(DrawContext c, int mouseX, int mouseY) {
        int ry = y;
        c.drawText(tr, "Grupos · " + Groups.joinedCount() + "/" + Groups.MAX_GROUPS, x + 3, ry + 3, Theme.DIM, false);
        ry += 14;
        for (Groups.Group g : Groups.list()) {
            boolean sel = g.id() == selected && mode == Mode.CHAT;
            boolean hover = mouseX >= x && mouseX < x + LIST_W && mouseY >= ry && mouseY < ry + ROW;
            if (sel || hover) {
                Theme.round(c, x, ry, LIST_W, ROW, Theme.R_SMALL, sel ? Theme.SELECT : Theme.CARD_HOVER);
            }
            if (sel) {
                c.fill(x, ry + 2, x + 1, ry + ROW - 2, Theme.ACCENT);
            }
            // Heads of the members, then the name.
            int hx = x + 4;
            int shownHeads = Math.min(4, g.members().size());
            for (int k = 0; k < shownHeads; k++) {
                PlayerSkinDrawer.draw(c, PlayerHeads.get(g.members().get(k).name()), hx, ry + 5, 8);
                hx += 6;
            }
            int tx = x + 4 + 6 * Math.max(1, shownHeads) + 6;
            String label = g.joined() ? g.name() : "Invitación: " + g.name();
            c.drawText(tr, tr.trimToWidth(label, x + LIST_W - 18 - tx), tx, ry + 5,
                    g.joined() ? sel ? Theme.ACCENT : Theme.TEXT : Theme.WARN, false);
            int unread = g.joined() ? Groups.unread(g.id()) : 1;
            if (unread > 0) {
                Theme.badge(c, tr, x + LIST_W - 12, ry + 4, unread, Theme.ACCENT);
            }
            ry += ROW;
        }
    }

    /** Friend list with check marks (create) or invite buttons (invite). */
    private void renderForm(DrawContext c, int rx, int rw, int mouseX, int mouseY, Groups.Group g) {
        friendRows.clear();
        int room = Groups.MAX_MEMBERS - 1 - (g == null ? picked.size() : g.members().size() - 1);
        String title = g == null ? "Nuevo grupo · " + picked.size() + "/" + (Groups.MAX_MEMBERS - 1) + " amigos"
                : "Invitar a «" + g.name() + "» · quedan " + Math.max(0, room);
        c.drawText(tr, tr.trimToWidth(title, rw), rx, y + 3, Theme.ACCENT, false);
        int ry = formTop;
        var snap = FriendsService.snapshot();
        if (snap == null || snap.friends().isEmpty()) {
            wrap(c, "Primero agrega amigos en la sección Amigos.", rx, ry, rw, Theme.MUTED);
            return;
        }
        Set<String> inside = new java.util.HashSet<>();
        if (g != null) {
            g.members().forEach(m -> inside.add(m.name().toLowerCase(Locale.ROOT)));
        }
        String q = filterDraft.strip().toLowerCase(Locale.ROOT);
        List<FriendsService.Friend> rows = new ArrayList<>();
        for (var f : snap.friends()) {
            if (!inside.contains(f.name().toLowerCase(Locale.ROOT)) && f.name().toLowerCase(Locale.ROOT).contains(q)) {
                rows.add(f);
            }
        }
        // Online friends first, then by name.
        rows.sort(java.util.Comparator.comparing((FriendsService.Friend f) -> !f.online())
                .thenComparing(f -> f.name().toLowerCase(Locale.ROOT)));
        formRows = Math.max(1, (y + h - 22 - ry) / ROW);
        formCount = rows.size();
        formScroll = Math.max(0, Math.min(formScroll, rows.size() - formRows));
        if (rows.isEmpty()) {
            c.drawText(tr, q.isEmpty() ? "Todos tus amigos ya están en el grupo." : "Ningún amigo se llama así.", rx, ry + 4, Theme.MUTED, false);
        }
        if (rows.size() > formRows) {
            int trackH = formRows * ROW;
            int thumb = Math.max(8, trackH * formRows / rows.size());
            int pos = (int) ((long) (trackH - thumb) * formScroll / Math.max(1, rows.size() - formRows));
            Theme.round(c, rx + rw + 2, ry + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        for (int i = formScroll; i < rows.size() && i < formScroll + formRows; i++) {
            var f = rows.get(i);
            boolean hover = mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + ROW;
            if (hover) {
                Theme.round(c, rx, ry, rw, ROW, Theme.R_SMALL, Theme.CARD_HOVER);
            }
            PlayerSkinDrawer.draw(c, PlayerHeads.get(f.name()), rx + 4, ry + 5, 8);
            c.drawText(tr, f.name(), rx + 16, ry + 5, Theme.TEXT, false);
            if (f.online()) {
                c.drawText(tr, "●", rx + 18 + tr.getWidth(f.name()), ry + 5, Theme.SUCCESS, false);
            }
            if (g == null) {
                boolean on = picked.contains(f.name());
                int bx = rx + rw - 16;
                Theme.box(c, bx, ry + 4, 10, 10, 2, on ? Theme.ACCENT : Theme.withAlpha(Theme.BASE, 0xC0), Theme.BORDER_STRONG);
                if (on) {
                    c.drawText(tr, "✔", bx + 1, ry + 5, Theme.ON_ACCENT, false);
                }
            } else {
                Theme.relief(c, tr, rx + rw - 50, ry + 2, 48, 14, "Invitar", Theme.btn("friend"), hover && mouseX >= rx + rw - 50);
            }
            friendRows.add(new Object[]{ry, f.name()});
            ry += ROW;
        }
    }

    void renderOverlay(DrawContext c, int mouseX, int mouseY) {
        if (deleting != null) {
            int[] r = deleteCard();
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 400);
            c.fill(x, y, x + w, y + h, Theme.withAlpha(0, 0x90));
            Theme.box(c, r[0], r[1], r[2], r[3], Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF8), Theme.withAlpha(Theme.DANGER, 0xC0));
            String t = "¿Seguro que quieres borrarlo?";
            c.drawText(tr, t, r[0] + (r[2] - tr.getWidth(t)) / 2, r[1] + 10, Theme.BRIGHT, false);
            String n = tr.trimToWidth("«" + deleting.name() + "» se borra para todos.", r[2] - 12);
            c.drawText(tr, n, r[0] + (r[2] - tr.getWidth(n)) / 2, r[1] + 24, Theme.MUTED, false);
            int bw = 70;
            int by = r[1] + r[3] - 24;
            int nx = r[0] + r[2] / 2 - bw - 4;
            int yx = r[0] + r[2] / 2 + 4;
            Theme.relief(c, tr, nx, by, bw, 16, "Cancelar", Theme.btn("cancel"),
                    mouseX >= nx && mouseX < nx + bw && mouseY >= by && mouseY < by + 16);
            Theme.relief(c, tr, yx, by, bw, 16, "Borrar", Theme.DANGER,
                    mouseX >= yx && mouseX < yx + bw && mouseY >= by && mouseY < by + 16);
            c.getMatrices().pop();
            return;
        }
        if (hoverName != null && mode == Mode.CHAT) {
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 400);
            c.drawTooltip(tr, List.of(Text.literal(hoverName)), mouseX, mouseY);
            c.getMatrices().pop();
        }
        hoverName = null;
    }

    boolean overlayClicked(double mx, double my, int button) {
        if (deleting == null) {
            return false;
        }
        int[] r = deleteCard();
        int bw = 70;
        int by = r[1] + r[3] - 24;
        int yx = r[0] + r[2] / 2 + 4;
        if (button == 0 && mx >= yx && mx < yx + bw && my >= by && my < by + 16) {
            Groups.simple("grp.del", deleting.id());
            owner.status("Borraste «" + deleting.name() + "».", Theme.MUTED);
            selected = -1;
        }
        // Cancelar, or any click outside: just closes the card.
        deleting = null;
        return true;
    }

    // ---- input ----

    boolean mouseClicked(double mx, double my, int button) {
        // Group list on the left.
        if (mx >= x && mx < x + LIST_W && my >= y + 14 && my < y + h - 20) {
            int i = (int) ((my - y - 14) / ROW);
            List<Groups.Group> all = Groups.list();
            if (i >= 0 && i < all.size()) {
                if (all.get(i).id() == selected && mode == Mode.CHAT) {
                    // Already open: clicking it again must not rebuild the box you type in.
                    return true;
                }
                selected = all.get(i).id();
                mode = Mode.CHAT;
                list.toBottom();
                owner.screen.relayout();
                return true;
            }
            return false;
        }
        int rx = x + LIST_W + 8;
        int rw = w - LIST_W - 8;
        if (mode != Mode.CHAT) {
            for (Object[] r : friendRows) {
                int ry = (int) r[0];
                String name = (String) r[1];
                if (my < ry || my >= ry + ROW || mx < rx || mx >= rx + rw) {
                    continue;
                }
                if (mode == Mode.CREATE) {
                    if (picked.contains(name)) {
                        picked.remove(name);
                    } else if (picked.size() < Groups.MAX_MEMBERS - 1) {
                        picked.add(name);
                    } else {
                        owner.status("Un grupo es de hasta " + Groups.MAX_MEMBERS + " personas contándote a ti.", Theme.WARN);
                    }
                    return true;
                }
                Groups.Group g = group();
                if (g != null && mx >= rx + rw - 50) {
                    Groups.invite(g.id(), name);
                    owner.status("Invitaste a " + name + ".", Theme.SUCCESS);
                    mode = Mode.CHAT;
                    owner.screen.relayout();
                }
                return true;
            }
            return false;
        }
        for (Object[] chip : memberChips) {
            int cx = (int) chip[0];
            int cy = (int) chip[1];
            int cw = (int) chip[2];
            String name = (String) chip[3];
            if (mx >= cx && mx < cx + cw && my >= cy && my < cy + 14) {
                Groups.Group g = group();
                if (button == 1 && !name.equalsIgnoreCase(ChatUtilitiesCore.self())) {
                    owner.openNameMenu(name, mx, my);
                } else if (button == 0 && g != null && g.mine() && !name.equalsIgnoreCase(ChatUtilitiesCore.self())) {
                    kick(g, name);
                }
                return true;
            }
        }
        if (replyTo() != null && button == 0) {
            int rh = replyH(net.minecraft.client.MinecraftClient.getInstance().textRenderer, rw);
            int by = y + h - INPUT_H - 4 - rh;
            if (mx >= rx + rw - 14 && mx < rx + rw && my >= by && my < by + rh) {
                answer(null);
                return true;
            }
        }
        if (list.clickJump(mx, my)) {
            return true;
        }
        if (button == 0) {
            String keep = list.saveAt(mx, my);
            if (keep != null) {
                owner.status(chatutilities.core.gif.GifSaved.toggleFavourite(keep) ? "GIF guardado en Favoritos." : "GIF quitado de Favoritos.", Theme.MUTED);
                return true;
            }
        }
        if (button == 0) {
            ChatEntry r = list.replyAt(mx, my);
            if (r != null) {
                answer(r);
                return true;
            }
        }
        if (button == 0) {
            ChatEntry pc = list.cardAt(mx, my);
            String gifUrl = pc == null ? null : chatutilities.core.pokemon.PokeShares.gifOf(pc);
            if (gifUrl != null) {
                // A double click answers it, below.
                chatutilities.core.gif.Gifs.tap(gifUrl);
            } else if (pc != null) {
                var mc = net.minecraft.client.MinecraftClient.getInstance();
                String from = pc.fromMe() ? "" : pc.sender();
                chatutilities.core.pokemon.PokeCard card = chatutilities.core.pokemon.PokeShares.of(pc);
                if (card != null) {
                    mc.setScreen(new chatutilities.ui.PokeCardScreen(mc.currentScreen, card, from));
                    return true;
                }
                net.minecraft.item.ItemStack s = chatutilities.core.pokemon.PokeShares.itemOf(pc);
                if (s != null) {
                    mc.setScreen(new chatutilities.ui.ItemCardScreen(mc.currentScreen, s, from));
                    return true;
                }
            }
        }
        if (button == 0) {
            // Double click on a message answers it, like in the other chats.
            ChatEntry e = list.entryAt(mx, my);
            long now = System.currentTimeMillis();
            if (e != null && e == lastClicked && now - lastClickAt < 350L && chatutilities.core.chat.Replies.canReply(e)) {
                lastClicked = null;
                answer(e);
                return true;
            }
            lastClicked = e;
            lastClickAt = now;
        }
        if (button == 1) {
            ChatEntry e = list.nameAt(mx, my);
            if (e != null && !e.fromMe()) {
                owner.openNameMenu(e.sender(), mx, my);
                return true;
            }
            ChatEntry m = list.entryAt(mx, my);
            if (m != null) {
                owner.openMessageMenu(m, mx, my, () -> answer(m), () -> deleteMessage(m));
                return true;
            }
        }
        return false;
    }

    private ChatEntry lastClicked;
    private long lastClickAt;

    private void saveName(Groups.Group g) {
        String n = renameDraft.strip();
        if (n.isEmpty()) {
            owner.status("Escribe un nombre para el grupo.", Theme.WARN);
            return;
        }
        if (n.equals(g.name())) {
            renaming = false;
            owner.screen.relayout();
            return;
        }
        if (!Groups.rename(g.id(), n)) {
            owner.status("Sin conexión con Amigos.", Theme.DANGER);
            return;
        }
        renaming = false;
        owner.status("El grupo ahora se llama «" + n + "».", Theme.SUCCESS);
        owner.screen.relayout();
    }

    private long kickAsked;
    private String kickName = "";

    private void kick(Groups.Group g, String name) {
        long now = System.currentTimeMillis();
        if (!name.equals(kickName) || now - kickAsked > 4000L) {
            kickName = name;
            kickAsked = now;
            owner.status("Pulsa otra vez en " + name + " para sacarlo del grupo.", Theme.WARN);
            return;
        }
        kickName = "";
        Groups.kick(g.id(), name);
        owner.status(name + " ya no está en «" + g.name() + "».", Theme.MUTED);
    }

    boolean mouseScrolled(double mx, double my, double amount) {
        if (mode != Mode.CHAT) {
            if (formCount > formRows) {
                formScroll = Math.max(0, Math.min(formCount - formRows, formScroll - (int) Math.signum(amount)));
            }
            return true;
        }
        return list.scroll(mx, my, amount);
    }

    boolean keyPressed(int key) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && input != null && input.isFocused()) {
            send();
            return true;
        }
        if (enter && nameField != null && nameField.isFocused()) {
            createGroup();
            return true;
        }
        return false;
    }
}
