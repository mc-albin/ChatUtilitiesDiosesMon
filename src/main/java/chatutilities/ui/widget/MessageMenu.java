package chatutilities.ui.widget;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.friends.Groups;
import chatutilities.core.players.PlayerDirectory;
import chatutilities.core.players.PlayerHeads;
import chatutilities.core.pokemon.PokeShares;
import chatutilities.ui.Theme;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Right-click menu on a message: answer it, copy it (the link of a GIF), keep a GIF, "Reenviar" (lists
 * groups, friends and connected players and sends the same message or card to the one chosen) and
 * "Borrar para mí", which takes it out of this computer's history after a second click.
 */
public final class MessageMenu {
    private static final int W = 124;
    private static final int ROW = 16;
    private static final int LIST_ROWS = 8;
    /** A chat command may hold 256 characters, "msg name " included. */
    private static final int MAX_CHAT = 256;
    /** Top of the list in forward mode: title, then the search box. */
    private static final int LIST_Y = 38;
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{3,16}");

    /** One place to forward to: a group (id >= 0) or a player. */
    private record Target(String label, String player, long group) {
    }

    /** One line of the menu. */
    private record Item(String label, boolean danger, Runnable action) {
    }

    private final List<Item> items = new ArrayList<>();
    /** What answers and what deletes the message; null when it cannot be done here. */
    private Runnable reply;
    private Runnable delete;
    private boolean sure;

    private ChatEntry entry;
    private int mx;
    private int my;
    private int areaX;
    private int areaY;
    private int areaW;
    private int areaH;
    private boolean forwarding;
    private int scroll;
    private final List<Target> targets = new ArrayList<>();
    /** Targets that match the search, plus the typed name itself when it is a valid player name. */
    private final List<Target> shown = new ArrayList<>();
    private String query = "";

    public boolean isOpen() {
        return entry != null;
    }

    public void close() {
        entry = null;
        forwarding = false;
    }

    /** Opens the menu next to the mouse, kept inside the given area. */
    public void open(ChatEntry e, double mouseX, double mouseY, int ax, int ay, int aw, int ah, Runnable onReply,
                     Runnable onDelete, BiConsumer<String, Integer> status) {
        if (e == null || text(e).isEmpty()) {
            return;
        }
        entry = e;
        forwarding = false;
        reply = onReply;
        delete = onDelete;
        sure = false;
        fillItems(status);
        areaX = ax;
        areaY = ay;
        areaW = aw;
        areaH = ah;
        place(mouseX, mouseY, height());
    }

    private void fillItems(BiConsumer<String, Integer> status) {
        items.clear();
        ChatEntry e = entry;
        String gif = PokeShares.gifOf(e);
        if (reply != null && chatutilities.core.chat.Replies.canReply(e)) {
            items.add(new Item("Responder", false, () -> {
                close();
                reply.run();
            }));
        }
        items.add(new Item(gif == null ? "Copiar" : "Copiar enlace", false, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(gif == null ? text(e) : gif);
            status.accept("Copiado", Theme.SUCCESS);
            close();
        }));
        if (gif != null) {
            items.add(new Item(chatutilities.core.gif.GifSaved.isFavourite(gif) ? "Quitar de guardados" : "Guardar GIF", false, () -> {
                status.accept(chatutilities.core.gif.GifSaved.toggleFavourite(gif) ? "GIF guardado en Favoritos."
                        : "GIF quitado de Favoritos.", Theme.MUTED);
                close();
            }));
        }
        items.add(new Item("Reenviar", false, () -> {
            forwarding = true;
            scroll = 0;
            query = "";
            fillTargets();
            filter();
            place(mx, my, height());
        }));
        if (delete != null) {
            items.add(new Item(sure ? "¿Seguro? Borrar" : "Borrar para mí", true, () -> {
                if (!sure) {
                    sure = true;
                    fillItems(status);
                    return;
                }
                close();
                delete.run();
                status.accept("Mensaje borrado solo para ti.", Theme.MUTED);
            }));
        }
    }

    private void place(double mouseX, double mouseY, int h) {
        mx = (int) Math.max(areaX, Math.min(mouseX + 2, areaX + areaW - W));
        my = (int) Math.max(areaY, Math.min(mouseY + 2, areaY + areaH - h));
    }

    private int height() {
        return forwarding ? LIST_Y + LIST_ROWS * ROW + 4 : items.size() * ROW + 8;
    }

    /** Clean text of a message: what is copied and what is forwarded. */
    private static String text(ChatEntry e) {
        String b = e.body() == null ? "" : e.body().strip();
        if (b.isEmpty() && e.original() != null) {
            b = e.original().getString().strip();
        }
        return b;
    }

    private void fillTargets() {
        targets.clear();
        for (Groups.Group g : Groups.list()) {
            if (g.joined()) {
                targets.add(new Target("Grupo: " + g.name(), "", g.id()));
            }
        }
        Set<String> seen = new LinkedHashSet<>();
        String self = ChatUtilitiesCore.self().toLowerCase(Locale.ROOT);
        FriendsService.Snapshot s = FriendsService.snapshot();
        if (s != null) {
            for (FriendsService.Friend f : s.friends()) {
                if (f.online()) {
                    seen.add(f.name());
                }
            }
            for (FriendsService.Friend f : s.friends()) {
                seen.add(f.name());
            }
        }
        seen.addAll(PlayerDirectory.tabNames());
        for (String n : seen) {
            if (!n.toLowerCase(Locale.ROOT).equals(self)) {
                targets.add(new Target(n, n, -1));
            }
        }
    }

    private void filter() {
        shown.clear();
        String q = query.strip().toLowerCase(Locale.ROOT);
        boolean exact = false;
        for (Target t : targets) {
            if (q.isEmpty() || t.label().toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(t);
                exact |= t.group() < 0 && t.player().equalsIgnoreCase(q);
            }
        }
        String typed = query.strip();
        if (!exact && NAME.matcher(typed).matches() && !typed.equalsIgnoreCase(ChatUtilitiesCore.self())) {
            shown.add(new Target(typed, typed, -1));
        }
        scroll = Math.max(0, Math.min(scroll, shown.size() - LIST_ROWS));
    }

    /** Typing goes to the search box while the forward list is open. */
    public boolean charTyped(char ch) {
        if (entry == null || !forwarding) {
            return false;
        }
        if (query.length() < 16 && (Character.isLetterOrDigit(ch) || ch == '_' || ch == ' ' || ch == ':')) {
            query += ch;
            scroll = 0;
            filter();
        }
        return true;
    }

    /** Backspace edits the search; Enter forwards to the first match. */
    public boolean keyPressed(int key, BiConsumer<String, Integer> status) {
        if (entry == null || !forwarding) {
            return false;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
            if (!query.isEmpty()) {
                query = query.substring(0, query.length() - 1);
                filter();
            }
            return true;
        }
        if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && !shown.isEmpty()) {
            forward(shown.get(0), status);
            close();
            return true;
        }
        return key != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
    }

    public void render(DrawContext c, TextRenderer tr, int mouseX, int mouseY) {
        if (entry == null) {
            return;
        }
        int h = height();
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 400);
        Theme.round(c, mx + 1, my + 2, W, h, Theme.R_PANEL, Theme.withAlpha(0, 0x50));
        Theme.box(c, mx, my, W, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(Theme.ACCENT, 0xA0));
        if (!forwarding) {
            for (int i = 0; i < items.size(); i++) {
                row(c, tr, my + 4 + i * ROW, items.get(i), mouseX, mouseY);
            }
        } else {
            c.drawText(tr, "Reenviar a…", mx + 6, my + 6, Theme.DIM, false);
            // Search box: type a name to filter, or any player's full name to send to them.
            Theme.box(c, mx + 4, my + 18, W - 8, 15, 3, Theme.withAlpha(0, 0x70), Theme.withAlpha(Theme.ACCENT, 0x80));
            boolean caret = System.currentTimeMillis() / 500 % 2 == 0;
            if (query.isEmpty()) {
                c.drawText(tr, "Buscar jugador…", mx + 8, my + 22, Theme.FAINT, false);
            } else {
                String q = tr.trimToWidth(query, W - 20, true);
                c.drawText(tr, q, mx + 8, my + 22, Theme.TEXT, false);
                if (caret) {
                    c.fill(mx + 9 + tr.getWidth(q), my + 21, mx + 10 + tr.getWidth(q), my + 31, Theme.TEXT);
                }
            }
            if (shown.isEmpty()) {
                c.drawText(tr, query.isEmpty() ? "Nadie conectado" : "Sin resultados", mx + 6, my + LIST_Y + 4, Theme.FAINT, false);
            }
            int count = Math.min(LIST_ROWS, shown.size() - scroll);
            for (int i = 0; i < count; i++) {
                Target t = shown.get(i + scroll);
                int ry = my + LIST_Y + i * ROW;
                boolean on = mouseX >= mx && mouseX < mx + W && mouseY >= ry && mouseY < ry + ROW;
                if (on) {
                    Theme.round(c, mx + 3, ry, W - 6, ROW, 3, Theme.CARD_HOVER);
                }
                int tx = mx + 6;
                if (t.group() < 0) {
                    PlayerSkinDrawer.draw(c, PlayerHeads.get(t.player()), tx, ry + 4, 8);
                    tx += 12;
                }
                c.drawText(tr, tr.trimToWidth(t.label(), mx + W - 6 - tx), tx, ry + 4, Theme.TEXT, false);
            }
        }
        c.getMatrices().pop();
    }

    private void row(DrawContext c, TextRenderer tr, int ry, Item item, int mouseX, int mouseY) {
        boolean on = mouseX >= mx && mouseX < mx + W && mouseY >= ry && mouseY < ry + ROW;
        if (on) {
            Theme.round(c, mx + 3, ry, W - 6, ROW, 3, Theme.CARD_HOVER);
        }
        c.drawText(tr, item.label(), mx + 8, ry + 4, item.danger() ? Theme.DANGER : on ? Theme.TEXT : Theme.DIM, false);
    }

    /** @return true when the click was used; a click outside closes the menu and goes through */
    public boolean mouseClicked(double x, double y, int button, BiConsumer<String, Integer> status) {
        if (entry == null) {
            return false;
        }
        int h = height();
        if (x < mx || x >= mx + W || y < my || y >= my + h) {
            close();
            return false;
        }
        if (button != 0) {
            return true;
        }
        if (!forwarding) {
            int i = (int) Math.floor((y - my - 4) / ROW);
            if (i >= 0 && i < items.size()) {
                items.get(i).action().run();
            }
            return true;
        }
        int i = (int) ((y - my - LIST_Y) / ROW);
        if (y >= my + LIST_Y && i >= 0 && i < Math.min(LIST_ROWS, shown.size() - scroll)) {
            forward(shown.get(i + scroll), status);
            close();
        }
        return true;
    }

    public boolean mouseScrolled(double x, double y, double amount) {
        if (entry == null || !forwarding || x < mx || x >= mx + W || y < my || y >= my + height()) {
            return false;
        }
        scroll = (int) Math.max(0, Math.min(Math.max(0, shown.size() - LIST_ROWS), scroll - Math.signum(amount)));
        return true;
    }

    private void forward(Target t, BiConsumer<String, Integer> status) {
        String body = text(entry);
        JsonObject card = PokeShares.cardJson(entry);
        boolean ok;
        if (t.group() >= 0) {
            ok = Groups.send(t.group(), body, card);
        } else if (card != null) {
            ok = PokeShares.sendPrivate(t.player(), card, body);
        } else {
            String cmd = ServerCommands.privateCommand() + " " + t.player() + " ";
            String msg = body.length() > MAX_CHAT - cmd.length() ? body.substring(0, MAX_CHAT - cmd.length()) : body;
            ok = ServerCommands.send(cmd + msg);
        }
        status.accept(ok ? "Reenviado a " + (t.group() >= 0 ? t.label().substring(7) : t.player())
                : "No se pudo reenviar.", ok ? Theme.SUCCESS : Theme.DANGER);
    }
}
