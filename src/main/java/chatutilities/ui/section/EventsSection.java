package chatutilities.ui.section;

import chatutilities.core.events.EventImages;
import chatutilities.core.events.EventTime;
import chatutilities.core.events.Events;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.players.PlayerHeads;
import chatutilities.ui.Theme;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Eventos: events proposed by players, shown once an admin approves them. Big cards with the
 * event's picture, when it starts, who runs it, its description and a button per channel;
 * clicking a card opens the whole event (full picture and full description).
 */
public class EventsSection extends Section {
    private static final int CARD_H = 132;
    private static final int MAX_CHANNELS = 4;
    private static final int UPCOMING = 0;
    private static final int PROPOSE = 1;
    private static final int REVIEW = 2;
    private static final int TRASH = 3;

    /** Platforms a channel can be on: name, address before the user name, button colour. */
    private enum Platform {
        TWITCH("Twitch", "https://www.twitch.tv/", 0xFF9146FF),
        KICK("Kick", "https://kick.com/", 0xFF2E9E12),
        TIKTOK("TikTok", "https://www.tiktok.com/@", 0xFFE3245A),
        YOUTUBE("YouTube", "https://www.youtube.com/@", 0xFFD62020);

        final String label;
        final String base;
        final int color;

        Platform(String label, String base, int color) {
            this.label = label;
            this.base = base;
            this.color = color;
        }

        static Platform of(String url) {
            String u = url.toLowerCase(Locale.ROOT);
            if (u.contains("kick.com")) {
                return KICK;
            }
            if (u.contains("tiktok.com")) {
                return TIKTOK;
            }
            if (u.contains("youtube.com") || u.contains("youtu.be")) {
                return YOUTUBE;
            }
            return TWITCH;
        }
    }

    private record Hit(int x, int y, int w, int h, Runnable action) {
    }

    private final List<Hit> hits = new ArrayList<>();
    /** Open page: UPCOMING, PROPOSE, REVIEW or TRASH (not every player has the last two). */
    private int tab;
    /** Pages of the last layout, to rebuild the tabs when one comes or goes. */
    private List<Integer> shownPages = List.of();
    /** Event waiting for "¿Seguro?" in the card in the middle, or null. */
    private Events.Event deleting;
    private int scroll;
    /** Event opened in full, or -1 for the list. */
    private long openId = -1;
    private int detailScroll;
    private UiField title;
    private final String[] drafts = {"", "", "", "", ""};
    private final Platform[] chanPlatform = {Platform.TWITCH, Platform.TWITCH, Platform.TWITCH, Platform.TWITCH};
    private final String[] chanText = {"", "", "", ""};
    private int channels = 1;

    @Override
    public String id() {
        return "events";
    }

    /** Opens one event in full on the "Próximos" tab (from the new-event pop-up). */
    public void openEvent(long id) {
        tab = 0;
        scroll = 0;
        openId = id;
        detailScroll = 0;
    }

    @Override
    public String title() {
        return "Eventos";
    }

    @Override
    public ItemStack icon() {
        return chatutilities.ui.Art.of("eventos");
    }

    @Override
    public String headerTag() {
        return "BETA";
    }

    private List<Integer> pages() {
        List<Integer> out = new ArrayList<>(List.of(UPCOMING, PROPOSE));
        if (Events.admin()) {
            out.add(REVIEW);
        }
        if (Events.admin() || !Events.trash().isEmpty() || tab == TRASH) {
            out.add(TRASH);
        }
        return out;
    }

    @Override
    public List<String> tabs() {
        return pages().stream().map(p -> switch (p) {
            case PROPOSE -> "Proponer";
            case REVIEW -> "Revisar";
            case TRASH -> "Papelera";
            default -> "Próximos";
        }).toList();
    }

    @Override
    public int selectedTab() {
        return Math.max(0, pages().indexOf(tab));
    }

    @Override
    public int tabBadge(int index) {
        List<Integer> p = pages();
        return index >= 0 && index < p.size() && p.get(index) == REVIEW ? Events.pending().size() : 0;
    }

    @Override
    public void selectTab(int index) {
        List<Integer> p = pages();
        if (index >= 0 && index < p.size() && p.get(index) != tab) {
            tab = p.get(index);
            scroll = 0;
            openId = -1;
            deleting = null;
            screen.relayout();
        }
    }

    @Override
    public int minBodyH() {
        return 230;
    }

    @Override
    public void onShow() {
        Events.refresh();
    }

    @Override
    protected void build() {
        title = null;
        shownPages = pages();
        if (tab != PROPOSE) {
            return;
        }
        int fw = Math.min(w, 360);
        int fx = x;
        int fy = y + 2;
        title = field(fx, fy, fw, "Título del evento", 0, 48);
        fy += 22;
        field(fx, fy, 70, "dd/mm", 1, 5);
        field(fx + 74, fy, 60, "hh:mm", 2, 5);
        whenX = fx + 142;
        whenY = fy;
        fy += 22;
        field(fx, fy, fw, "Descripción (opcional)", 3, 800);
        fy += 22;
        // Channels: a platform picker and the user name (or the whole link) for each one.
        for (int i = 0; i < channels; i++) {
            int slot = i;
            Platform pl = chanPlatform[i];
            add(new UiButton(fx, fy, 62, 18, pl.label, UiButton.Style.NORMAL, () -> {
                chanPlatform[slot] = Platform.values()[(chanPlatform[slot].ordinal() + 1) % Platform.values().length];
                screen.relayout();
            }).relief(() -> chanPlatform[slot].color).tooltip("Clic para cambiar de plataforma"));
            int cw = fw - 66 - (channels > 1 ? 22 : 0);
            UiField f = add(new UiField(tr, fx + 66, fy, cw, 18, "Tu canal en " + pl.label + " (nombre o enlace)"));
            f.setMaxLength(200);
            f.setText(chanText[i]);
            f.setChangedListener(t -> chanText[slot] = t);
            if (channels > 1) {
                add(new UiButton(fx + fw - 18, fy, 18, 18, "×", UiButton.Style.DANGER, () -> removeChannel(slot)).tooltip("Quitar canal"));
            }
            fy += 22;
        }
        if (channels < MAX_CHANNELS) {
            add(new UiButton(fx, fy, 110, 18, "+ Añadir canal", UiButton.Style.NORMAL, () -> {
                chanPlatform[channels] = Platform.values()[Math.min(channels, Platform.values().length - 1)];
                chanText[channels] = "";
                channels++;
                screen.relayout();
            }));
            fy += 22;
        }
        field(fx, fy, fw, "Enlace de la imagen (png o jpg, opcional)", 4, 300);
        fy += 22;
        add(new UiButton(fx, fy, 130, 18, "Enviar a revisión", UiButton.Style.SUCCESS, this::propose).solid());
        formBottom = fy + 22;
    }

    private int formBottom;
    /** Beside the hour box: whose hour it is. */
    private int whenX;
    private int whenY;

    private void removeChannel(int slot) {
        for (int i = slot; i < channels - 1; i++) {
            chanPlatform[i] = chanPlatform[i + 1];
            chanText[i] = chanText[i + 1];
        }
        channels--;
        chanText[channels] = "";
        screen.relayout();
    }

    private UiField field(int fx, int fy, int fw, String hint, int slot, int max) {
        UiField f = add(new UiField(tr, fx, fy, fw, 18, hint));
        f.setMaxLength(max);
        f.setText(drafts[slot]);
        f.setChangedListener(s -> drafts[slot] = s);
        return f;
    }

    private long sentAt = Long.MAX_VALUE;
    private chatutilities.core.friends.FriendsService.Notice shownNotice;

    /** "twitch.tv/x" or "www.youtube.com/..." become https links; empty stays empty. */
    private static String https(String url) {
        if (url.isEmpty() || url.startsWith("https://")) {
            return url;
        }
        if (url.startsWith("http://")) {
            return "https://" + url.substring(7);
        }
        return "https://" + url;
    }

    /** A channel as typed: a whole link stays a link, a bare name goes after the platform address. */
    private static String channelLink(Platform p, String typed) {
        String t = typed.strip();
        if (t.isEmpty()) {
            return "";
        }
        if (t.contains(".") && t.contains("/")) {
            return https(t);
        }
        t = t.replace("@", "").replace(" ", "");
        return t.isEmpty() ? "" : p.base + t;
    }

    private void propose() {
        String t = drafts[0].strip();
        if (t.isEmpty()) {
            status("Escribe un título.", Theme.WARN);
            return;
        }
        long at = parseWhen(drafts[1].strip(), drafts[2].strip());
        if (at <= 0) {
            status("Escribe la fecha como 20/12 y la hora como 21:00.", Theme.WARN);
            return;
        }
        if (at < System.currentTimeMillis()) {
            status("Esa fecha ya pasó.", Theme.WARN);
            return;
        }
        List<String> links = new ArrayList<>();
        for (int i = 0; i < channels; i++) {
            String l = channelLink(chanPlatform[i], chanText[i]);
            if (!l.isEmpty() && !links.contains(l)) {
                links.add(l);
            }
        }
        String img = https(drafts[4].strip());
        if (!Events.add(t, at, drafts[3].strip(), links, img)) {
            status("Sin conexión con Amigos.", Theme.DANGER);
            return;
        }
        // The server answers with "sent" or what is wrong; shown by tick().
        status("Enviando el evento…", Theme.MUTED);
        sentAt = System.currentTimeMillis();
        java.util.Arrays.fill(drafts, "");
        java.util.Arrays.fill(chanText, "");
        channels = 1;
        screen.relayout();
    }

    /** "20/12" and "21:00" in the player's own time zone; this year, or next year if it passed. */
    private static long parseWhen(String d, String t) {
        try {
            String[] dp = d.split("/");
            String[] tp = t.split(":");
            int day = Integer.parseInt(dp[0].trim());
            int month = Integer.parseInt(dp[1].trim());
            int hour = Integer.parseInt(tp[0].trim());
            int min = tp.length > 1 ? Integer.parseInt(tp[1].trim()) : 0;
            LocalDate today = LocalDate.now();
            LocalDateTime when = LocalDateTime.of(today.getYear(), month, day, hour, min);
            if (when.toLocalDate().isBefore(today.minusDays(1))) {
                when = when.plusYears(1);
            }
            return when.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception e) {
            return -1;
        }
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        hits.clear();
        if (FriendsService.status() != FriendsService.Status.ONLINE) {
            wrap(c, "Conecta con Amigos para ver y proponer eventos.", x + 4, y + 6, w - 8, Theme.MUTED);
            return;
        }
        if (tab != PROPOSE && openId >= 0) {
            Events.Event e = find(tab == REVIEW ? Events.pending() : tab == TRASH ? Events.trash() : Events.list(), openId);
            if (e != null) {
                renderDetail(c, e, mouseX, mouseY);
                drawStatusBox(c, x + 4, y + h - 12);
                return;
            }
            openId = -1;
        }
        switch (tab) {
            case PROPOSE -> renderPropose(c, mouseX, mouseY);
            case REVIEW -> renderCards(c, Events.pending(), mouseX, mouseY, y);
            case TRASH -> {
                if (Events.trash().isEmpty()) {
                    wrap(c, "La papelera está vacía. Los eventos borrados se guardan aquí " + Events.TRASH_DAYS + " días.",
                            x + 4, y + 6, w - 8, Theme.MUTED);
                } else {
                    renderCards(c, Events.trash(), mouseX, mouseY, y);
                }
            }
            default -> {
                if (Events.list().isEmpty()) {
                    wrap(c, "No hay eventos próximos. Propón uno en la pestaña Proponer.", x + 4, y + 6, w - 8, Theme.MUTED);
                } else {
                    renderCards(c, Events.list(), mouseX, mouseY, y);
                }
            }
        }
        drawStatusBox(c, x + 4, y + h - 12);
    }

    private static Events.Event find(List<Events.Event> list, long id) {
        for (Events.Event e : list) {
            if (e.id() == id) {
                return e;
            }
        }
        return null;
    }

    private void renderPropose(DrawContext c, int mouseX, int mouseY) {
        int fw = Math.min(w, 360);
        int rx = x + fw + 10;
        int top = formBottom + 4;
        long at = drafts[1].isBlank() || drafts[2].isBlank() ? -1 : parseWhen(drafts[1].strip(), drafts[2].strip());
        line(c, "En tu hora: cada quien", whenX, whenY + 1, x + fw - whenX, Theme.MUTED);
        line(c, "verá la suya.", whenX, whenY + 10, x + fw - whenX, Theme.MUTED);
        if (rx + 120 <= x + w) {
            // Room on the right: how it works.
            int ty = y + 4;
            ty += wrap(c, "Un administrador revisa cada evento antes de publicarlo.", rx, ty, x + w - rx, Theme.MUTED) + 4;
            ty += wrap(c, "Cuando se aprueba, todos reciben un aviso.", rx, ty, x + w - rx, Theme.FAINT) + 4;
            ty += wrap(c, "Puedes poner hasta " + MAX_CHANNELS + " canales: pulsa la plataforma para cambiarla.", rx, ty, x + w - rx, Theme.FAINT) + 6;
            if (at > 0) {
                c.drawText(tr, "Se verá así:", rx, ty, Theme.ACCENT, false);
                ty += 11;
                for (String l : EventTime.countries(at)) {
                    ty += wrap(c, l, rx, ty, x + w - rx, Theme.TEXT);
                }
            }
        }
        if (top + 12 > y + h - 4) {
            return;
        }
        c.drawText(tr, "Mis eventos", x, top, Theme.ACCENT, false);
        int ry = top + 12;
        if (Events.own().isEmpty()) {
            c.drawText(tr, "Aún no has propuesto eventos.", x, ry + 2, Theme.FAINT, false);
            return;
        }
        for (Events.Event e : Events.own()) {
            if (ry + 14 > y + h - 4) {
                break;
            }
            String st = e.status() == 1 ? "Aprobado" : e.status() == 2 ? "Rechazado" : "Esperando";
            int col = e.status() == 1 ? Theme.SUCCESS : e.status() == 2 ? Theme.DANGER : Theme.WARN;
            int sw = tr.getWidth(st) + 8;
            Theme.box(c, x, ry, sw, 12, 6, Theme.withAlpha(col, 0x30), Theme.withAlpha(col, 0xA0));
            c.drawText(tr, st, x + 4, ry + 2, col, false);
            String when = EventTime.when(e.at());
            line(c, e.title() + " · " + when, x + sw + 6, ry + 2, w - sw - 60, Theme.TEXT);
            button(c, x + w - 48, ry - 1, 46, "Borrar", Theme.btn("cancel"), mouseX, mouseY, () -> deleting = e);
            ry += 15;
        }
    }

    /** Picture fitted inside a box, keeping its shape; the rocket while it loads. */
    private void picture(DrawContext c, Events.Event e, int bx, int by, int bw, int bh, int mouseX, int mouseY) {
        Theme.box(c, bx, by, bw, bh, Theme.R_SMALL, Theme.withAlpha(0xFF000000, 0x60), Theme.BORDER);
        EventImages.Picture p = EventImages.get(e.img());
        if (p != null) {
            float s = Math.min((bw - 2) / (float) p.w(), (bh - 2) / (float) p.h());
            int dw = Math.max(1, Math.round(p.w() * s));
            int dh = Math.max(1, Math.round(p.h() * s));
            c.drawTexture(p.id(), bx + (bw - dw) / 2, by + (bh - dh) / 2, dw, dh, 0, 0, p.w(), p.h(), p.w(), p.h());
            // A click on the picture opens it in full.
            if (deleting == null) {
                chatutilities.ui.widget.EventShowcase.enlargeHint(c, tr, new int[]{bx, by, bw, bh}, mouseX, mouseY);
            }
            hits.add(new Hit(bx, by, bw, bh, () ->
                    mc.setScreen(new chatutilities.ui.ImageViewScreen(mc.currentScreen, e.img(), e.title()))));
        } else {
            String why = EventImages.error(e.img());
            int iy = why == null ? by + bh / 2 - 8 : by + bh / 2 - 14;
            chatutilities.ui.Art.draw(c, chatutilities.ui.Art.of("cohete"), bx + bw / 2 - 8, iy);
            if (why != null) {
                String t = tr.trimToWidth(why, bw - 8);
                c.drawText(tr, t, bx + (bw - tr.getWidth(t)) / 2, iy + 20, Theme.FAINT, false);
            }
        }
    }

    /** Christmas: snow on the card, a sprig of holly, faint flakes and a snow drift along the bottom. */
    private static void decorate(DrawContext c, int bx, int by, int bw, int bh) {
        if (!chatutilities.ui.Xmas.on()) {
            return;
        }
        chatutilities.ui.Xmas.batch(c, () -> {
            chatutilities.ui.Xmas.backdrop(c, bx + 2, by + 2, bw - 4, bh - 4);
            chatutilities.ui.Xmas.snow(c, bx, by, bw);
            chatutilities.ui.Xmas.holly(c, bx + bw - 15, by - 2);
        });
    }

    /** Width of the picture box for a given height: the picture's own shape, within limits. */
    private int pictureW(Events.Event e, int bh, int max) {
        EventImages.Picture p = EventImages.get(e.img());
        float ratio = p != null ? p.w() / (float) p.h() : 16f / 9f;
        return Math.max(60, Math.min(max, Math.round(bh * ratio)));
    }

    private void renderCards(DrawContext c, List<Events.Event> list, int mouseX, int mouseY, int top) {
        if (tab == REVIEW && list.isEmpty()) {
            c.drawText(tr, "No hay eventos por revisar.", x + 4, top + 6, Theme.MUTED, false);
            return;
        }
        long now = System.currentTimeMillis();
        int rows = Math.max(1, (y + h - top) / (CARD_H + 4));
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rows)));
        int cy = top + 3;
        Theme.scissor(c, x, top, x + w, y + h);
        for (int i = scroll; i < list.size() && cy < y + h; i++) {
            Events.Event e = list.get(i);
            int ch = Math.min(CARD_H, y + h - cy);
            if (ch < 60) {
                break;
            }
            boolean live = e.deleted() == 0 && e.live(now);
            boolean hover = mouseX >= x && mouseX < x + w && mouseY >= cy && mouseY < cy + ch;
            Theme.box(c, x, cy, w, ch, Theme.R_CARD, Theme.withAlpha(Theme.BASE, hover ? 0xD8 : 0xB0),
                    live ? Theme.withAlpha(Theme.DANGER, 0xC0) : hover ? Theme.withAlpha(Theme.ACCENT, 0x90) : Theme.BORDER);
            decorate(c, x, cy, w, ch);
            int ih = ch - 10;
            int iw = pictureW(e, ih, Math.max(80, w * 2 / 5));
            picture(c, e, x + 5, cy + 5, iw, ih, mouseX, mouseY);
            int tx = x + iw + 13;
            int right = x + w - 8;
            header(c, e, tx, cy + 6, right, now, live);
            // Description: as many lines as fit above the buttons.
            int dy = cy + 42;
            int by = cy + ch - 19;
            if (!e.desc().isEmpty()) {
                var lines = tr.wrapLines(net.minecraft.text.Text.literal(e.desc()), Math.max(20, right - tx));
                int fit = Math.max(0, (by - 4 - dy) / 10);
                for (int k = 0; k < Math.min(fit, lines.size()); k++) {
                    c.drawText(tr, lines.get(k), tx, dy + k * 10, Theme.MUTED, false);
                }
                if (lines.size() > fit && fit > 0) {
                    c.drawText(tr, "Ver más…", right - tr.getWidth("Ver más…"), by - 12, Theme.ACCENT, false);
                }
            }
            buttons(c, e, tx, by, right, mouseX, mouseY);
            long id = e.id();
            hits.add(new Hit(x, cy, w, ch, () -> {
                openId = id;
                detailScroll = 0;
            }));
            cy += CARD_H + 4;
        }
        c.disableScissor();
    }

    /** Title, countdown or "EN VIVO", date and who runs it. */
    private void header(DrawContext c, Events.Event e, int tx, int ty, int right, long now, boolean live) {
        String when = EventTime.when(e.at()) + " (tu hora)";
        String left = live ? "EN VIVO" : e.deleted() > 0 ? trashLeft(e, now) : countdown(e.at() - now);
        int lw = tr.getWidth(left) + (live ? 8 : 0);
        line(c, e.title(), tx, ty, right - tx - lw - 6, 0xFFFFFFFF);
        if (live) {
            Theme.round(c, right - lw, ty - 1, lw, 11, 5, Theme.DANGER);
            c.drawText(tr, left, right - lw + 4, ty + 1, 0xFFFFFFFF, false);
        } else {
            c.drawText(tr, left, right - lw, ty, Theme.ACCENT, false);
        }
        line(c, when, tx, ty + 11, right - tx, Theme.MUTED);
        PlayerSkinDrawer.draw(c, PlayerHeads.get(e.by()), tx, ty + 23, 8);
        c.drawText(tr, e.by(), tx + 11, ty + 23, Theme.TEXT, false);
    }

    /** One button per channel, then interest, approve or delete. */
    private void buttons(DrawContext c, Events.Event e, int bx, int by, int right, int mouseX, int mouseY) {
        if (tab == TRASH) {
            button(c, bx, by, 66, "Recuperar", Theme.SUCCESS, mouseX, mouseY, () -> {
                status(Events.restore(e.id()) ? "Recuperando el evento…" : "Sin conexión con Amigos.", Theme.MUTED);
                sentAt = System.currentTimeMillis();
                openId = -1;
            });
            return;
        }
        for (String l : e.channels()) {
            Platform p = Platform.of(l);
            int bw = tr.getWidth(p.label) + 14;
            if (bx + bw > right) {
                break;
            }
            bx += button(c, bx, by, bw, p.label, p.color, mouseX, mouseY, () -> openLink(l)) + 4;
        }
        if (tab == REVIEW) {
            bx += button(c, bx, by, 56, "Aprobar", Theme.SUCCESS, mouseX, mouseY, () -> Events.review(e.id(), true)) + 4;
            button(c, bx, by, 60, "Rechazar", Theme.DANGER, mouseX, mouseY, () -> Events.review(e.id(), false));
            return;
        }
        String label = (e.mine() ? "★ Me interesa" : "☆ Me interesa") + (e.interested() > 0 ? " · " + e.interested() : "");
        int lw = tr.getWidth(label) + 12;
        bx += button(c, bx, by, lw, label, e.mine() ? Theme.SUCCESS : Theme.btn("neutral"), mouseX, mouseY,
                () -> Events.interest(e.id(), !e.mine())) + 4;
        if ((e.own() || Events.admin()) && bx + 46 <= right) {
            button(c, bx, by, 46, "Borrar", Theme.btn("cancel"), mouseX, mouseY, () -> deleting = e);
        }
    }

    /** The whole event: picture as big as it fits on the left, everything else on the right. */
    private void renderDetail(DrawContext c, Events.Event e, int mouseX, int mouseY) {
        long now = System.currentTimeMillis();
        button(c, x, y + 1, 54, "‹ Volver", Theme.btn("neutral"), mouseX, mouseY, () -> openId = -1);
        int top = y + 20;
        int bh = y + h - top - 2;
        int iw = e.img().isEmpty() ? 0 : pictureW(e, bh, w / 2);
        if (iw > 0) {
            picture(c, e, x, top, iw, bh, mouseX, mouseY);
            if (chatutilities.ui.Xmas.on()) {
                chatutilities.ui.Xmas.batch(c, () -> {
                    chatutilities.ui.Xmas.snow(c, x, top, iw);
                    chatutilities.ui.Xmas.hollySmall(c, x + iw - 10, top - 1, 255);
                });
            }
        }
        int tx = x + iw + (iw > 0 ? 10 : 2);
        int right = x + w - 4;
        header(c, e, tx, top + 2, right, now, e.deleted() == 0 && e.live(now));
        int by = y + h - 18;
        buttons(c, e, tx, by, right, mouseX, mouseY);
        // The same hour in the other countries, then the full description (the wheel scrolls it).
        int dy = top + 38;
        for (var l : tr.wrapLines(net.minecraft.text.Text.literal(String.join("  ·  ", EventTime.countries(e.at()))),
                Math.max(20, right - tx))) {
            if (dy + 30 > by) {
                break;
            }
            c.drawText(tr, l, tx, dy, Theme.FAINT, false);
            dy += 10;
        }
        dy += 5;
        int areaH = by - 6 - dy;
        var lines = tr.wrapLines(net.minecraft.text.Text.literal(e.desc().isEmpty() ? "Sin descripción." : e.desc()),
                Math.max(20, right - tx));
        int fit = Math.max(1, areaH / 10);
        detailScroll = Math.max(0, Math.min(detailScroll, Math.max(0, lines.size() - fit)));
        Theme.scissor(c, tx, dy, right, dy + areaH);
        for (int k = detailScroll; k < lines.size() && k - detailScroll < fit; k++) {
            c.drawText(tr, lines.get(k), tx, dy + (k - detailScroll) * 10, e.desc().isEmpty() ? Theme.FAINT : Theme.TEXT, false);
        }
        c.disableScissor();
        if (lines.size() > fit) {
            int track = areaH;
            int thumb = Math.max(10, track * fit / lines.size());
            int ty = dy + (track - thumb) * detailScroll / Math.max(1, lines.size() - fit);
            c.fill(right + 1, dy, right + 2, dy + track, Theme.withAlpha(Theme.BORDER, 0x80));
            c.fill(right, ty, right + 3, ty + thumb, Theme.withAlpha(Theme.ACCENT, 0xC0));
        }
    }

    private static String trashLeft(Events.Event e, long now) {
        long days = (e.deleted() + Events.TRASH_DAYS * 86_400_000L - now + 86_399_999L) / 86_400_000L;
        return days <= 1 ? "último día" : "quedan " + days + " días";
    }

    /** {x, y, w, h} of the delete card, in the middle of the section. */
    private int[] deleteCard() {
        int cw = Math.min(270, w - 12);
        return new int[]{x + (w - cw) / 2, y + (h - 100) / 2, cw, 100};
    }

    private static final int CARD_BTN = 76;

    @Override
    public void renderOverlay(DrawContext c, int mouseX, int mouseY, float delta) {
        if (deleting == null) {
            return;
        }
        int[] r = deleteCard();
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 400);
        c.fill(x, y, x + w, y + h, Theme.withAlpha(0, 0x90));
        Theme.box(c, r[0], r[1], r[2], r[3], Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF8), Theme.withAlpha(Theme.DANGER, 0xC0));
        int ty = r[1] + 9;
        for (var l : tr.wrapLines(net.minecraft.text.Text.literal("¿Estás seguro que quieres eliminar el evento?"), r[2] - 16)) {
            c.drawText(tr, l, r[0] + (r[2] - tr.getWidth(l)) / 2, ty, Theme.BRIGHT, false);
            ty += 10;
        }
        String name = tr.trimToWidth("«" + deleting.title() + "»", r[2] - 16);
        c.drawText(tr, name, r[0] + (r[2] - tr.getWidth(name)) / 2, ty + 2, Theme.ACCENT, false);
        ty += 15;
        for (var l : tr.wrapLines(net.minecraft.text.Text.literal("Queda " + Events.TRASH_DAYS
                + " días en la Papelera. Si lo recuperas, conserva a los interesados."), r[2] - 16)) {
            c.drawText(tr, l, r[0] + (r[2] - tr.getWidth(l)) / 2, ty, Theme.MUTED, false);
            ty += 10;
        }
        int by = r[1] + r[3] - 22;
        int no = r[0] + r[2] / 2 - CARD_BTN - 4;
        int yes = r[0] + r[2] / 2 + 4;
        boolean row = mouseY >= by && mouseY < by + 16;
        Theme.relief(c, tr, no, by, CARD_BTN, 16, "Cancelar", Theme.btn("neutral"), row && mouseX >= no && mouseX < no + CARD_BTN);
        Theme.relief(c, tr, yes, by, CARD_BTN, 16, "Eliminar", Theme.DANGER, row && mouseX >= yes && mouseX < yes + CARD_BTN);
        c.getMatrices().pop();
    }

    @Override
    public boolean overlayClicked(double mx, double my, int button) {
        if (deleting == null) {
            return false;
        }
        int[] r = deleteCard();
        int by = r[1] + r[3] - 22;
        int yes = r[0] + r[2] / 2 + 4;
        if (button == 0 && mx >= yes && mx < yes + CARD_BTN && my >= by && my < by + 16) {
            if (Events.delete(deleting.id())) {
                status("Evento eliminado. Puedes recuperarlo en Papelera.", Theme.MUTED);
                openId = -1;
            } else {
                status("Sin conexión con Amigos.", Theme.DANGER);
            }
        }
        // Cancelar, or any other click: only closes the card.
        deleting = null;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (deleting != null && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            deleting = null;
            return true;
        }
        return false;
    }

    private static String countdown(long ms) {
        if (ms <= 0) {
            return "Terminado";
        }
        long min = ms / 60_000L;
        if (min < 60) {
            return "en " + Math.max(1, min) + " min";
        }
        long hours = min / 60;
        if (hours < 48) {
            return "en " + hours + " h " + (min % 60) + " min";
        }
        return "en " + hours / 24 + " días";
    }

    /** Relief button drawn by the section; returns its width. */
    private int button(DrawContext c, int bx, int by, int bw, String text, int color, int mouseX, int mouseY, Runnable action) {
        boolean hover = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + 14;
        Theme.relief(c, tr, bx, by, bw, 14, text, color, hover);
        hits.add(new Hit(bx, by, bw, 14, action));
        return bw;
    }

    /** Opens a channel straight in the browser. */
    private static void openLink(String url) {
        if (url.startsWith("https://")) {
            net.minecraft.util.Util.getOperatingSystem().open(url);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        for (Hit hit : List.copyOf(hits)) {
            if (mx >= hit.x() && mx < hit.x() + hit.w() && my >= hit.y() && my < hit.y() + hit.h()) {
                hit.action().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        if (tab != PROPOSE && mx >= x && mx < x + w && my >= y && my < y + h) {
            if (openId >= 0) {
                detailScroll = Math.max(0, detailScroll - (int) Math.signum(amount) * 2);
            } else {
                scroll = Math.max(0, scroll - (int) Math.signum(amount));
            }
            return true;
        }
        return false;
    }

    @Override
    public void tick() {
        // Answer of the friends server to a proposal (sent, or what to fix).
        chatutilities.core.friends.FriendsService.Notice n = chatutilities.core.friends.FriendsService.notice();
        if (n != null && n != shownNotice && n.at() >= sentAt - 1000L && System.currentTimeMillis() - n.at() < 8000L) {
            shownNotice = n;
            status(n.text(), n.error() ? Theme.DANGER : Theme.SUCCESS);
        }
        if (!shownPages.equals(pages())) {
            // The trash got its first event, or you are an admin.
            screen.relayout();
        }
        // The list is asked when the section opens and after every change; refresh now and then.
        if (System.currentTimeMillis() / 1000 % 60 == 0) {
            Events.refresh();
        }
    }
}
