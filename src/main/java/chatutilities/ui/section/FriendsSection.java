package chatutilities.ui.section;

import chatutilities.core.ChatText;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.friends.FriendsService.Device;
import chatutilities.core.friends.FriendsService.Friend;
import chatutilities.core.friends.FriendsService.Person;
import chatutilities.core.friends.FriendsService.Snapshot;
import chatutilities.core.friends.FriendsService.Status;
import chatutilities.core.players.PlayerHeads;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Friends through the friends server: your friend code, friends (online, raid, join), requests,
 * your PCs ("new PC" alerts, lock to known PCs) and, for admins, moderation.
 */
public class FriendsSection extends Section {
    private int SIDE = 150;
    private static final int ROW = 26;
    private static final int BTN_H = 12;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());

    private enum Tab { FRIENDS, DEVICES, ADMIN }

    /** Clickable areas drawn by hand this frame. */
    private record Hit(int x, int y, int w, int h, Runnable action) {
    }

    private final List<Hit> hits = new ArrayList<>();
    /** Friend rows, for the right-click name menu. */
    private final List<Hit> rows = new ArrayList<>();
    private double lastMx;
    private double lastMy;
    private Tab tab = Tab.FRIENDS;
    private String builtMode = "";
    private String addDraft = "";
    private String urlDraft = "";
    private String adminDraft = "";
    private UiField addField;
    private UiField urlField;
    private UiField adminField;
    private int scroll;
    private String confirmRemove;
    private long confirmUntil;
    private FriendsService.Notice shownNotice;
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    @Override
    public String id() {
        return "amigos";
    }

    @Override
    public String title() {
        return "Amigos";
    }

    @Override
    public ItemStack icon() {
        return new ItemStack(Items.POPPY);
    }

    @Override
    public String headerTag() {
        return "BETA";
    }

    /** "Copiado" bubble over the Copiar button: when it was pressed and where. */
    private long copiedAt;
    private int copiedX;
    private int copiedY;

    @Override
    public String header() {
        Snapshot s = FriendsService.snapshot();
        if (s == null) {
            return "Amigos";
        }
        long on = s.friends().stream().filter(Friend::online).count();
        return "Amigos · " + on + " conectado" + (on == 1 ? "" : "s");
    }

    @Override
    public int badge() {
        Snapshot s = FriendsService.snapshot();
        return s == null ? 0 : s.incoming().size() + s.alerts().size();
    }

    @Override
    public List<String> tabs() {
        Snapshot s = FriendsService.snapshot();
        return s != null && s.admin() ? List.of("Amigos", "Equipos", "Admin") : List.of("Amigos", "Equipos");
    }

    @Override
    public int selectedTab() {
        return tab.ordinal();
    }

    @Override
    public void selectTab(int index) {
        Tab next = Tab.values()[Math.max(0, Math.min(Tab.values().length - 1, index))];
        if (next != tab) {
            tab = next;
            screen.relayout();
        }
    }

    @Override
    public int tabBadge(int index) {
        Snapshot s = FriendsService.snapshot();
        if (s == null) {
            return 0;
        }
        return index == 0 ? s.incoming().size() : index == 1 ? s.alerts().size() : 0;
    }

    /** Widgets depend on the tab and on whether a server address is set. */
    private String mode() {
        Snapshot s = FriendsService.snapshot();
        if (tab == Tab.ADMIN && (s == null || !s.admin())) {
            tab = Tab.FRIENDS;
        }
        return FriendsService.status() == Status.NOT_CONFIGURED ? "setup" : tab.name();
    }

    @Override
    public int minBodyH() {
        return 150;
    }

    @Override
    protected void build() {
        SIDE = Math.max(110, Math.min(150, w * 2 / 5));
        builtMode = mode();
        addField = null;
        urlField = null;
        adminField = null;
        if (builtMode.equals("setup")) {
            int fy = y + 70;
            urlField = add(new UiField(tr, x, fy, w - 84, 20, "https://chatutilities-amigos.TU-USUARIO.workers.dev"));
            urlField.setMaxLength(200);
            urlField.setText(urlDraft);
            urlField.setChangedListener(t -> urlDraft = t);
            add(new UiButton(x + w - 80, fy, 80, 20, "Guardar", UiButton.Style.ACCENT, this::saveUrl));
            return;
        }
        if (tab == Tab.FRIENDS) {
            int fy = y + h - 20;
            addField = add(new UiField(tr, x, fy, w - 84, 20, "Código de amigo o nombre del jugador…"));
            addField.setMaxLength(24);
            addField.setTextPredicate(s -> s.matches("[A-Za-z0-9_\\-]{0,24}"));
            addField.setText(addDraft);
            addField.setChangedListener(t -> addDraft = t);
            add(new UiButton(x + w - 80, fy, 80, 20, "Agregar", UiButton.Style.ACCENT, this::addFriend).solid())
                    .tooltip("Envía una solicitud de amistad.\nSolo llega a jugadores que usan el mod.");
        } else if (tab == Tab.ADMIN) {
            int fy = y + 30;
            adminField = add(new UiField(tr, x, fy, 140, 20, "Nombre del jugador…"));
            adminField.setMaxLength(16);
            adminField.setText(adminDraft);
            adminField.setChangedListener(t -> adminDraft = t);
            int bx = x + 146;
            add(new UiButton(bx, fy, 64, 20, "Bloquear", UiButton.Style.DANGER, () -> admin("ban")).solid())
                    .tooltip("La cuenta no puede usar Amigos.");
            add(new UiButton(bx + 68, fy, 76, 20, "Desbloquear", UiButton.Style.NORMAL, () -> admin("unban")).solid());
            add(new UiButton(bx + 148, fy, 92, 20, "Liberar nombre", UiButton.Style.NORMAL, () -> admin("reset")).solid())
                    .tooltip("Borra la cuenta (amigos y equipos).\nEl próximo que entre con ese nombre crea una nueva.");
        }
    }

    private void saveUrl() {
        String url = urlDraft.strip();
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            status("La dirección debe empezar con https://", Theme.WARN);
            return;
        }
        ModConfig.get().friendsServer = url;
        ModConfig.save();
        FriendsService.retryNow();
        status("Dirección guardada. Conectando…", Theme.SUCCESS);
    }

    private void addFriend() {
        String text = addDraft.strip();
        Snapshot s = FriendsService.snapshot();
        if (text.isEmpty()) {
            status("Escribe un código de amigo o un nombre.", Theme.WARN);
            return;
        }
        if (!text.contains("-") && !ChatText.validName(text)) {
            status("Ese nombre no es válido.", Theme.WARN);
            return;
        }
        if (s != null && (text.equalsIgnoreCase(s.name()) || text.equalsIgnoreCase(s.code()))) {
            status("Ese eres tú.", Theme.WARN);
            return;
        }
        if (FriendsService.add(text)) {
            addDraft = "";
            if (addField != null) {
                addField.setText("");
            }
        }
    }

    private void admin(String op) {
        String name = adminDraft.strip();
        if (!ChatText.validName(name)) {
            status("Escribe un nombre válido.", Theme.WARN);
            return;
        }
        FriendsService.admin(op, name);
    }

    @Override
    public void tick() {
        if (!mode().equals(builtMode)) {
            screen.relayout();
            return;
        }
        FriendsService.Notice n = FriendsService.notice();
        if (n != null && n != shownNotice && System.currentTimeMillis() - n.at() < 6000L) {
            shownNotice = n;
            status(n.text(), n.error() ? Theme.DANGER : Theme.SUCCESS);
        }
    }

    // ---------- drawing ----------

    /** Small button drawn by hand, clickable until the next frame. */
    /** Action button with relief (TPA, MSG, Unirme), in the colour chosen in Tema. */
    private void relief(DrawContext c, int bx, int by, int bw, String text, int color, int mouseX, int mouseY, Runnable action) {
        boolean hover = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + BTN_H;
        Theme.relief(c, tr, bx, by, bw, BTN_H, text, color, hover);
        hits.add(new Hit(bx, by, bw, BTN_H, action));
    }

    private void mini(DrawContext c, int bx, int by, int bw, String text, int accent, int mouseX, int mouseY, Runnable action) {
        boolean hover = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + BTN_H;
        Theme.box(c, bx, by, bw, BTN_H, Theme.R_SMALL, hover ? Theme.CARD_HOVER : Theme.withAlpha(Theme.BASE, 0x99),
                hover ? Theme.BORDER_STRONG : Theme.BORDER);
        c.drawText(tr, text, bx + (bw - tr.getWidth(text)) / 2, by + 2, hover ? Theme.BRIGHT : Theme.TEXT, false);
        hits.add(new Hit(bx, by, bw, BTN_H, action));
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        hits.clear();
        rows.clear();
        if (builtMode.equals("setup")) {
            renderSetup(c);
            return;
        }
        Snapshot s = FriendsService.snapshot();
        Status st = FriendsService.status();
        if (s == null || st != Status.ONLINE) {
            renderOffline(c, st, mouseX, mouseY);
            return;
        }
        switch (tab) {
            case FRIENDS -> renderFriends(c, s, mouseX, mouseY);
            case DEVICES -> renderDevices(c, s, mouseX, mouseY);
            case ADMIN -> renderAdmin(c);
        }
    }

    private void renderSetup(DrawContext c) {
        heading(c, "Servidor de amigos", x, y + 2);
        String[] lines = {
                "Amigos funciona con un servidor externo (Cloudflare Worker), sin usar el chat.",
                "Pega aquí la dirección del servidor que desplegaste con \"npx wrangler deploy\".",
                "Ejemplo: https://chatutilities-amigos.tu-usuario.workers.dev",
        };
        int ly = y + 18;
        for (String l : lines) {
            c.drawText(tr, tr.trimToWidth(l, w), x, ly, Theme.MUTED, false);
            ly += 11;
        }
        drawStatus(c, x, y + 96);
    }

    private void renderOffline(DrawContext c, Status st, int mouseX, int mouseY) {
        int cy = y + h / 2 - 20;
        String text;
        int color = Theme.MUTED;
        switch (st) {
            case DISABLED -> text = "Amigos está desactivado.";
            case WAITING -> text = FriendsService.awaitingLogin()
                    ? "Esperando a que inicies sesi\u00f3n en DiosesMon\u2026"
                    : "Entra a DiosesMon para conectarte con tus amigos.";
            case CONNECTING -> text = "Conectando con el servidor de amigos…";
            case ERROR -> {
                text = FriendsService.error();
                color = Theme.DANGER;
            }
            default -> text = "Conectando…";
        }
        int tw = Math.min(w - 20, tr.getWidth(text));
        c.drawText(tr, tr.trimToWidth(text, w - 20), x + (w - tw) / 2, cy, color, false);
        if (st == Status.ERROR) {
            mini(c, x + (w - 70) / 2, cy + 16, 70, "Reintentar", Theme.ACCENT, mouseX, mouseY, FriendsService::retryNow);
        } else if (st == Status.DISABLED) {
            mini(c, x + (w - 70) / 2, cy + 16, 70, "Activar", Theme.ACCENT, mouseX, mouseY, () -> {
                ModConfig.get().friendsEnabled = true;
                ModConfig.save();
            });
        }
        drawStatus(c, x, y + h - 32);
    }

    private void renderFriends(DrawContext c, Snapshot s, int mouseX, int mouseY) {
        // Your code.
        c.drawText(tr, "Tu código:", x, y + 3, Theme.MUTED, false);
        int cx = x + tr.getWidth("Tu código:") + 5;
        c.drawText(tr, s.code(), cx, y + 3, Theme.GOLD, false);
        cx += tr.getWidth(s.code()) + 6;
        int copyX = cx;
        mini(c, cx, y + 1, 40, "Copiar", Theme.ACCENT, mouseX, mouseY, () -> {
            mc.keyboard.setClipboard(s.code());
            copiedAt = System.currentTimeMillis();
            copiedX = copyX + 20;
            copiedY = y + 1;
        });
        // Whether your friends see the raid you lead.
        boolean share = chatutilities.core.config.ModConfig.get().shareRaid;
        String raidLabel = share ? "Mi raid: visible" : "Mi raid: oculta";
        int raidW = Math.min(96, Math.max(tr.getWidth(raidLabel) + 10, x + w - copyX - 46));
        if (x + w - copyX - 46 < tr.getWidth(raidLabel) + 10) {
            raidLabel = share ? "Raid: visible" : "Raid: oculta";
            raidW = tr.getWidth(raidLabel) + 10;
        }
        int raidEnd = copyX + 46 + raidW;
        mini(c, copyX + 46, y + 1, raidW, raidLabel, share ? Theme.SUCCESS : Theme.FAINT,
                mouseX, mouseY, () -> {
                    chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
                    cfg.shareRaid = !cfg.shareRaid;
                    chatutilities.core.config.ModConfig.save();
                    FriendsService.refreshRaid();
                    status(cfg.shareRaid ? "Tus amigos ver\u00e1n tu raid y podr\u00e1n pedir unirse."
                            : "Tus amigos ya no ven tu raid.", Theme.MUTED);
                });
        // Appear offline to friends: green while they see you, red while hidden.
        boolean hidden = chatutilities.core.config.ModConfig.get().appearOffline;
        String hideLabel = hidden ? "Desconectado" : "En línea";
        int hideW = tr.getWidth(hideLabel) + 10;
        if (raidEnd + 4 + hideW <= x + w) {
            relief(c, raidEnd + 4, y + 1, hideW, hideLabel, hidden ? Theme.DANGER : Theme.SUCCESS, mouseX, mouseY, () -> {
                chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
                cfg.appearOffline = !cfg.appearOffline;
                chatutilities.core.config.ModConfig.save();
                FriendsService.appearOffline(cfg.appearOffline);
                status(cfg.appearOffline ? "Tus amigos te ven desconectado." : "Tus amigos te ven en línea.", Theme.MUTED);
            });
            raidEnd += 4 + hideW;
        }
        String badge = s.premium() ? "Premium" : "No premium";
        // Only when it fits beside the raid button.
        if (x + w - tr.getWidth(badge) >= raidEnd + 6) {
            c.drawText(tr, badge, x + w - tr.getWidth(badge), y + 3, s.premium() ? Theme.SUCCESS : Theme.DANGER, false);
        }

        int top = y + 18;
        // "New PC" alerts.
        for (Device d : s.alerts()) {
            if (top + 20 > y + h - 40) {
                break;
            }
            Theme.box(c, x, top, w, 18, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0x99), Theme.BORDER_STRONG);
            String msg = "⚠ Tu cuenta entró desde otro equipo (" + WHEN.format(Instant.ofEpochMilli(d.created())) + ")";
            c.drawText(tr, tr.trimToWidth(msg, w - 130), x + 6, top + 5, Theme.WARN, false);
            mini(c, x + w - 124, top + 3, 50, "Fui yo", Theme.SUCCESS, mouseX, mouseY, () -> FriendsService.deviceOk(d.id()));
            mini(c, x + w - 70, top + 3, 64, "No fui yo", Theme.DANGER, mouseX, mouseY, () -> {
                FriendsService.deviceBlock(d.id());
                status("Equipo bloqueado. Tu cuenta solo acepta tus equipos conocidos.", Theme.WARN);
            });
            top += 22;
        }

        // Two cards: your friends on the left, the requests on the right.
        int bottom = y + h - 30;
        int sideX = x + w - SIDE - 8;
        column(c, x, top, sideX - 6 - x, bottom - top, "Tus amigos", null);
        column(c, sideX, top, SIDE + 8, bottom - top, "Solicitudes", null);
        listX = x + 6;
        listY = top + COLUMN_HEAD + 5;
        listW = sideX - 6 - x - 16;
        listH = bottom - 4 - listY;
        renderFriendList(c, s, mouseX, mouseY);
        renderRequests(c, s, sideX + 4, top + COLUMN_HEAD + 3, bottom - 3, mouseX, mouseY);
        drawStatusBox(c, x + 4, y + h - 31);
        renderCopied(c);
    }

    /** Small bubble with a tail over the Copiar button, fading out after a moment. */
    private void renderCopied(DrawContext c) {
        long age = System.currentTimeMillis() - copiedAt;
        if (copiedAt == 0 || age > 1400) {
            return;
        }
        int alpha = age < 1000 ? 0xFF : (int) (0xFF * (1400 - age) / 400);
        String text = "Copiado";
        int bw = tr.getWidth(text) + 10;
        int bx = copiedX - bw / 2;
        int by = copiedY - 16 - (int) Math.min(3, age / 60);
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 300);
        Theme.round(c, bx, by, bw, 13, 6, Theme.withAlpha(Theme.ACCENT, alpha * 0xE6 / 0xFF));
        // Tail pointing at the button.
        c.fill(copiedX - 2, by + 13, copiedX + 2, by + 14, Theme.withAlpha(Theme.ACCENT, alpha * 0xE6 / 0xFF));
        c.fill(copiedX - 1, by + 14, copiedX + 1, by + 15, Theme.withAlpha(Theme.ACCENT, alpha * 0xE6 / 0xFF));
        c.drawText(tr, text, bx + 5, by + 3, Theme.withAlpha(0x0A1F12, alpha), false);
        c.getMatrices().pop();
    }

    /** Friend being dragged to a new place (left button held on its row), or null. */
    private String dragName;
    private double dragStartY;
    private boolean dragMoved;
    /** Rows of the friend list as drawn: y and name, to drop a dragged friend. */
    private final List<Object[]> friendRowsY = new ArrayList<>();
    private List<Friend> shownFriends = List.of();

    private void renderFriendList(DrawContext c, Snapshot s, int mouseX, int mouseY) {
        List<Friend> list = chatutilities.core.friends.Favorites.sort(s.friends());
        shownFriends = list;
        friendRowsY.clear();
        if (list.isEmpty()) {
            c.drawText(tr, "Aún no tienes amigos agregados.", listX + 4, listY + 6, Theme.MUTED, false);
            c.drawText(tr, tr.trimToWidth("Pasa tu código o agrega a alguien por su código o nombre.", listW - 8),
                    listX + 4, listY + 18, Theme.FAINT, false);
            c.drawText(tr, tr.trimToWidth("También: clic derecho en un nombre del chat → + Amigo.", listW - 8),
                    listX + 4, listY + 30, Theme.FAINT, false);
            return;
        }
        int visible = Math.max(1, listH / ROW);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - visible)));
        long now = System.currentTimeMillis();
        Theme.scissor(c, listX, listY, listX + listW, listY + listH);
        int ry = listY;
        for (int i = scroll; i < list.size() && ry + ROW <= listY + listH; i++) {
            Friend f = list.get(i);
            boolean hover = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW;
            Theme.round(c, listX, ry, listW, ROW - 2, Theme.R_SMALL, hover ? Theme.CARD_HOVER : Theme.withAlpha(Theme.BASE, 0x99));
            if (f.raid() != null) {
                Theme.round(c, listX + 2, ry + 4, 2, ROW - 10, 1, Theme.GOLD);
            }
            friendRowsY.add(new Object[]{ry, f.name()});
            if (dragMoved && f.name().equals(dragName)) {
                Theme.outline(c, listX, ry, listW, ROW - 2, Theme.R_SMALL, Theme.ACCENT);
            }
            PlayerSkinDrawer.draw(c, PlayerHeads.get(f.name()), listX + 7, ry + 4, 16);
            int tx = listX + 28;
            c.drawText(tr, f.name(), tx, ry + 3, f.online() ? Theme.TEXT : Theme.DIM, false);
            c.drawText(tr, "●", tx + tr.getWidth(f.name()) + 4, ry + 3, f.online() ? Theme.SUCCESS : Theme.FAINT, false);
            // Star: favourite or not (favourites go first everywhere).
            boolean fav = chatutilities.core.friends.Favorites.is(f.name());
            int sx = tx + tr.getWidth(f.name()) + 12;
            boolean onStar = mouseX >= sx - 1 && mouseX < sx + 9 && mouseY >= ry + 1 && mouseY < ry + 12;
            c.drawText(tr, fav ? "★" : "☆", sx, ry + 3, fav ? 0xFFFFD34D : onStar ? Theme.TEXT : Theme.FAINT, false);
            String starName = f.name();
            hits.add(new Hit(sx - 1, ry + 1, 10, 11, () -> chatutilities.core.friends.Favorites.toggle(starName)));

            // Buttons, right to left.
            int bx = listX + listW - 6;
            int by = ry + (ROW - 2 - BTN_H) / 2;
            boolean confirming = f.code().equals(confirmRemove) && now < confirmUntil;
            int rw = confirming ? 46 : 14;
            bx -= rw;
            mini(c, bx, by, rw, confirming ? "¿Quitar?" : "✕", Theme.DANGER, mouseX, mouseY, () -> {
                if (f.code().equals(confirmRemove) && System.currentTimeMillis() < confirmUntil) {
                    confirmRemove = null;
                    FriendsService.remove(f.code());
                } else {
                    confirmRemove = f.code();
                    confirmUntil = System.currentTimeMillis() + 3000L;
                }
            });
            bx -= 32;
            relief(c, bx, by, 28, "MSG", Theme.btn("msg"), mouseX, mouseY, () -> screen.openPrivate(f.name()));
            if (f.online()) {
                // TPA turns into Cancel while your request to this friend is waiting.
                boolean waiting = chatutilities.ui.PlayerActions.openTp(f.name()) != null;
                bx -= 40;
                relief(c, bx, by, 36, waiting ? "Cancel" : "TPA", waiting ? Theme.btn("cancel") : Theme.btn("tpa"), mouseX, mouseY,
                        () -> chatutilities.ui.PlayerActions.tpOrCancel(f.name(), this::status));
            }
            if (f.raid() != null && f.raid().joinable()) {
                bx -= 48;
                if (FriendsService.joinAsked(f.code())) {
                    // Already asked: no button until the request runs out.
                    String asked = "Pedido";
                    c.drawText(tr, asked, bx + (44 - tr.getWidth(asked)) / 2, by + 3, Theme.FAINT, false);
                } else {
                    relief(c, bx, by, 44, "Unirme", Theme.btn("join"), mouseX, mouseY, () -> {
                        if (FriendsService.join(f.code(), f.name())) {
                            status("Pidiendo unirte a la raid de " + f.name() + "…", Theme.SUCCESS);
                        }
                    });
                }
            }
            String line = f.raid() != null ? f.raid().label() : f.online() ? "Conectado" : "Desconectado";
            int lineColor = f.raid() != null ? Theme.GOLD : f.online() ? Theme.MUTED : Theme.FAINT;
            c.drawText(tr, tr.trimToWidth(line, Math.max(0, bx - 6 - tx)), tx, ry + 13, lineColor, false);
            String friendName = f.name();
            rows.add(new Hit(listX, ry, listW, ROW - 2, () -> openNameMenu(friendName, lastMx, lastMy)));
            ry += ROW;
        }
        c.disableScissor();
        if (list.size() > visible) {
            int thumb = Math.max(8, listH * visible / list.size());
            int pos = (int) ((long) (listH - thumb) * scroll / Math.max(1, list.size() - visible));
            Theme.round(c, listX + listW + 2, listY + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
    }

    private void renderRequests(DrawContext c, Snapshot s, int sx, int top, int bottom, int mouseX, int mouseY) {
        int cy = top + 2;
        if (s.incoming().isEmpty() && s.outgoing().isEmpty()) {
            c.drawText(tr, "Sin solicitudes.", sx + 2, cy, Theme.FAINT, false);
            return;
        }
        for (Person p : s.incoming()) {
            if (cy + 14 > bottom) {
                return;
            }
            PlayerSkinDrawer.draw(c, PlayerHeads.get(p.name()), sx + 2, cy + 2, 8);
            c.drawText(tr, tr.trimToWidth(p.name(), SIDE - 66), sx + 14, cy + 2, Theme.TEXT, false);
            int bx = sx + SIDE - 14;
            mini(c, bx, cy, 14, "⛔", Theme.DANGER, mouseX, mouseY, () -> {
                FriendsService.block(p.code());
                status(p.name() + " bloqueado: no podrá enviarte solicitudes.", Theme.MUTED);
            });
            bx -= 16;
            mini(c, bx, cy, 14, "✕", Theme.DANGER, mouseX, mouseY, () -> FriendsService.decline(p.code()));
            bx -= 16;
            mini(c, bx, cy, 14, "✔", Theme.SUCCESS, mouseX, mouseY, () -> FriendsService.accept(p.code()));
            cy += 15;
        }
        if (!s.outgoing().isEmpty() && cy + 26 <= bottom) {
            cy += 4;
            c.drawText(tr, "Enviadas", sx + 2, cy, Theme.INFO, false);
            cy += 12;
            for (Person p : s.outgoing()) {
                if (cy + 14 > bottom) {
                    return;
                }
                PlayerSkinDrawer.draw(c, PlayerHeads.get(p.name()), sx + 2, cy + 2, 8);
                c.drawText(tr, tr.trimToWidth(p.name(), SIDE - 66), sx + 14, cy + 2, Theme.MUTED, false);
                mini(c, sx + SIDE - 50, cy, 50, "Cancelar", Theme.DANGER, mouseX, mouseY, () -> FriendsService.cancel(p.code()));
                cy += 15;
            }
        }
    }

    private void renderDevices(DrawContext c, Snapshot s, int mouseX, int mouseY) {
        heading(c, "Tus equipos", x, y + 2);
        int cy = y + 16;
        int n = 1;
        for (Device d : s.devices()) {
            if (cy + 22 > y + h - 90) {
                break;
            }
            boolean current = d.id().equals(s.device());
            Theme.round(c, x, cy, w, 20, Theme.R_SMALL, Theme.CARD);
            String name = current ? "Este equipo" : "Equipo " + n;
            c.drawText(tr, "●", x + 6, cy + 6, d.online() ? Theme.SUCCESS : Theme.FAINT, false);
            c.drawText(tr, name, x + 16, cy + 6, current ? Theme.ACCENT : Theme.TEXT, false);
            String info = "desde " + WHEN.format(Instant.ofEpochMilli(d.created())) + " · visto "
                    + WHEN.format(Instant.ofEpochMilli(d.lastSeen())) + (d.alert() ? " · ⚠ sin confirmar" : "");
            c.drawText(tr, tr.trimToWidth(info, w - 150), x + 90, cy + 6, d.alert() ? Theme.WARN : Theme.MUTED, false);
            if (!current) {
                mini(c, x + w - 50, cy + 4, 46, "Quitar", Theme.DANGER, mouseX, mouseY, () -> FriendsService.deviceRemove(d.id()));
            }
            cy += 23;
            n++;
        }
        cy += 6;
        c.fill(x, cy, x + w, cy + 1, Theme.BORDER);
        cy += 8;
        c.drawText(tr, "Solo equipos conocidos:", x, cy + 2, Theme.TEXT, false);
        int bx = x + tr.getWidth("Solo equipos conocidos:") + 6;
        relief(c, bx, cy, 70, s.locked() ? "Activado" : "Desactivado", s.locked() ? 0xFF16A34A : Theme.btn("neutral"), mouseX, mouseY,
                () -> FriendsService.lock(!s.locked()));
        long now = System.currentTimeMillis();
        if (s.locked()) {
            if (s.allowUntil() > now) {
                long min = (s.allowUntil() - now) / 60_000L + 1;
                c.drawText(tr, "Equipo nuevo permitido por " + min + " min", bx + 78, cy + 2, Theme.SUCCESS, false);
            } else {
                mini(c, bx + 78, cy, 150, "Permitir equipo nuevo (10 min)", Theme.ACCENT, mouseX, mouseY,
                        FriendsService::allowNewDevice);
            }
        }
        cy += 18;
        String help = s.premium()
                ? "Cuenta premium: Mojang verifica tu nombre, nadie más puede usarlo."
                : "Si aparece un equipo que no reconoces, pulsa \"No fui yo\" en el aviso.";
        c.drawText(tr, tr.trimToWidth(help, w), x, cy, Theme.FAINT, false);
        cy += 14;
        if (!s.blocked().isEmpty()) {
            heading(c, "Bloqueados", x, cy);
            cy += 12;
            for (Person p : s.blocked()) {
                if (cy + 14 > y + h - 14) {
                    break;
                }
                c.drawText(tr, p.name(), x + 4, cy + 2, Theme.MUTED, false);
                relief(c, x + 8 + tr.getWidth(p.name()) + 6, cy, 70, "Desbloquear", Theme.btn("neutral"), mouseX, mouseY,
                        () -> FriendsService.unblock(p.code()));
                cy += 15;
            }
        }
        drawStatusBox(c, x + 4, y + h - 12);
    }

    private void renderAdmin(DrawContext c) {
        heading(c, "Administración", x, y + 2);
        c.drawText(tr, "Para quien se hace pasar por otro o molesta. Solo lo ven los admins.", x, y + 15, Theme.MUTED, false);
        drawStatusBox(c, x + 4, y + 60);
    }

    // ---------- input ----------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 1) {
            for (Hit row : List.copyOf(rows)) {
                if (mx >= row.x() && mx < row.x() + row.w() && my >= row.y() && my < row.y() + row.h()) {
                    lastMx = mx;
                    lastMy = my;
                    row.action().run();
                    return true;
                }
            }
            return false;
        }
        if (button != 0) {
            return false;
        }
        for (Hit hit : List.copyOf(hits)) {
            if (mx >= hit.x() && mx < hit.x() + hit.w() && my >= hit.y() && my < hit.y() + hit.h()) {
                hit.action().run();
                return true;
            }
        }
        // Pressed on a friend row (not a button): it may be dragged to a new place.
        if (tab == Tab.FRIENDS && mx >= listX && mx < listX + listW) {
            for (Object[] r : friendRowsY) {
                int ry = (Integer) r[0];
                if (my >= ry && my < ry + ROW - 2) {
                    dragName = (String) r[1];
                    dragStartY = my;
                    dragMoved = false;
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button) {
        if (dragName == null) {
            return false;
        }
        if (Math.abs(my - dragStartY) > 4) {
            dragMoved = true;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragName == null) {
            return false;
        }
        String name = dragName;
        dragName = null;
        if (!dragMoved) {
            return true;
        }
        dragMoved = false;
        // Dropped on another row: take its place. Below the last row: go last.
        String before = null;
        boolean found = false;
        for (Object[] r : friendRowsY) {
            int ry = (Integer) r[0];
            if (my < ry + (ROW - 2) / 2.0) {
                before = (String) r[1];
                found = true;
                break;
            }
        }
        if (!found && !friendRowsY.isEmpty() && my < (Integer) friendRowsY.get(0)[0]) {
            before = (String) friendRowsY.get(0)[1];
        }
        if (!name.equals(before)) {
            chatutilities.core.friends.Favorites.move(shownFriends, name, before);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (tab == Tab.FRIENDS && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            scroll = Math.max(0, scroll - (int) Math.signum(amount));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            if (addField != null && addField.isFocused()) {
                addFriend();
                return true;
            }
            if (urlField != null && urlField.isFocused()) {
                saveUrl();
                return true;
            }
        }
        return false;
    }
}
