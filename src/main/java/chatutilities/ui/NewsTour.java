package chatutilities.ui;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.config.ModConfig;
import chatutilities.core.update.Updater;
import chatutilities.ui.widget.UiButton;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * "What's new" after an update: first a box with the mod's picture asking whether to see it,
 * then a guided walk that opens each new place of the panel and frames it.
 */
public final class NewsTour {
    /** One stop of the walk: which section/tab to open and what to frame (see {@link #target}). */
    private record Step(String section, int tab, String frame, String title, String text) {
    }

    private static final List<Step> STEPS = List.of(
            new Step("events", -1, "body", "Eventos",
                    "Nueva sección Eventos: mira los próximos eventos del servidor, marca Me interesa y te avisamos "
                            + "10 minutos antes. En Proponer puedes enviar tu evento con imagen y el enlace de tu canal."),
            new Step("stats", -1, "body", "Legendarios",
                    "El aviso de legendario ahora es una tarjeta navideña con el Pokémon, la cuenta atrás y quién lo capturó, en lugar de la barra. "
                            + "En Estadísticas, pestaña Legendarios, queda el historial de capturas."),
            new Step("chat", -1, "body", "Copiar, reenviar y emojis",
                    "Clic derecho en un mensaje para copiarlo o reenviarlo a un grupo, a un amigo o a un jugador. "
                            + "Con el botón de la carita eliges emojis por categorías. En privados los mensajes se separan por día."),
            new Step("amigos", -1, "body", "Amigos favoritos",
                    "Marca la estrella para dejar a un amigo arriba y arrastra para ordenar la lista. "
                            + "Pulsa En línea para aparecer desconectado: tus amigos no te verán conectado."),
            new Step(null, -1, null, "Raids renovadas",
                    "Raids tiene dos páginas: Mi sala, con el Pokémon en grande y el lobby con cabezas, y Anuncios, "
                            + "con los mensajes de raid. Si un amigo está en una raid con hueco, te avisamos y puedes unirte desde Mi sala."),
            new Step(null, -1, null, "Más cosas",
                    "El aviso de huevo listo se mantiene hasta que lo recojas, con un contador de huevos esperando. Botón para "
                            + "aceptar TP en los accesos rápidos, Recompensas Pokédex y Crianza. Ahora puedes renombrar grupos, "
                            + "ver tu equipo con el panel abierto y moverlo en el editor de avisos."),
            new Step(null, -1, null, "Directos del creador",
                    "Junto a tu perfil está la caja de iAlbin73, el creador del mod. Cuando está en vivo en Twitch "
                            + "tiene un punto rojo. Haz clic para ir a su canal o arrástrala para moverla."),
            new Step(null, -1, null, "¡Feliz Navidad!",
                    "Hasta el 6 de enero el panel trae adornos con luces. Se apagan o se quitan en Configuración, Tema."));

    private static final int BOX_W = 230;
    private static final Identifier ICON = Identifier.of(ChatUtilitiesCore.MOD_ID, "icon.png");

    private final MainPanelScreen screen;
    private final String version;
    /** -1: the question box; 0..n-1: a step of the walk. */
    private int step = -1;
    private final UiButton no;
    private final UiButton yes;
    private final UiButton skip;
    private final UiButton back;
    private final UiButton next;

    NewsTour(MainPanelScreen screen) {
        this.screen = screen;
        this.version = Updater.currentVersion();
        no = new UiButton(0, 0, 80, 16, "Ahora no", UiButton.Style.NORMAL, this::finish).solid();
        yes = new UiButton(0, 0, 96, 16, "Sí, muéstrame", UiButton.Style.ACCENT, () -> go(0)).solid();
        skip = new UiButton(0, 0, 50, 14, "Saltar", UiButton.Style.NORMAL, this::finish).solid();
        back = new UiButton(0, 0, 50, 14, "Atrás", UiButton.Style.NORMAL, () -> go(step - 1)).solid();
        next = new UiButton(0, 0, 66, 14, "Siguiente", UiButton.Style.ACCENT, () -> go(step + 1)).solid();
    }

    /** Shown once per version (also on a fresh install). */
    static boolean due() {
        return !Updater.currentVersion().equals(ModConfig.get().seenNews);
    }

    private void go(int i) {
        if (i < 0) {
            return;
        }
        if (i >= STEPS.size()) {
            finish();
            return;
        }
        step = i;
        Step s = STEPS.get(i);
        if (s.section() != null) {
            screen.tourShow(s.section(), s.tab());
        }
    }

    private void finish() {
        ModConfig.get().seenNews = version;
        ModConfig.save();
        screen.tourDone();
    }

    /** Esc: closes it for good. */
    void escape() {
        finish();
    }

    private int[] target(Step s) {
        if (s.frame() == null) {
            return null;
        }
        return switch (s.frame()) {
            case "head" -> screen.tourHead();
            case "body" -> screen.tourBody();
            case "section" -> screen.tourSectionButton(s.section());
            case "tab" -> screen.tourTab(s.tab());
            default -> null;
        };
    }

    void render(DrawContext c, TextRenderer tr, int mx, int my, int width, int height) {
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 600);
        if (step < 0) {
            renderAsk(c, tr, mx, my, width, height);
        } else {
            renderStep(c, tr, mx, my, width, height);
        }
        c.getMatrices().pop();
    }

    private void renderAsk(DrawContext c, TextRenderer tr, int mx, int my, int width, int height) {
        c.fill(0, 0, width, height, Theme.withAlpha(0, 0xB0));
        int w = 250;
        int h = 158;
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        Theme.box(c, x, y, w, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF6), Theme.withAlpha(Theme.ACCENT, 0xCC));
        // The mod's picture in the middle, inside its own frame.
        int f = 60;
        int fx = x + (w - f) / 2;
        int fy = y + 12;
        Theme.box(c, fx, fy, f, f, Theme.R_SMALL, Theme.withAlpha(0, 0x70), Theme.withAlpha(Theme.ACCENT, 0x99));
        c.drawTexture(ICON, fx + 6, fy + 6, 48, 48, 0, 0, 256, 256, 256, 256);
        String t = "¡ChatUtilities se actualizó!";
        c.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, fy + f + 10, Theme.ACCENT, true);
        String v = "Versión " + version + " · ¿Quieres ver lo nuevo?";
        c.drawText(tr, tr.trimToWidth(v, w - 16), x + (w - Math.min(tr.getWidth(v), w - 16)) / 2, fy + f + 23, Theme.TEXT, false);
        no.setPosition(x + w / 2 - 4 - no.getWidth(), y + h - 26);
        yes.setPosition(x + w / 2 + 4, y + h - 26);
        no.render(c, mx, my, 0);
        yes.render(c, mx, my, 0);
    }

    private void renderStep(DrawContext c, TextRenderer tr, int mx, int my, int width, int height) {
        Step s = STEPS.get(step);
        int[] r = target(s);
        int dim = Theme.withAlpha(0, 0xA8);
        if (r == null) {
            c.fill(0, 0, width, height, dim);
        } else {
            // Spotlight: everything dark except the framed place.
            int p = 3;
            int x0 = r[0] - p;
            int y0 = r[1] - p;
            int x1 = r[0] + r[2] + p;
            int y1 = r[1] + r[3] + p;
            c.fill(0, 0, width, y0, dim);
            c.fill(0, y1, width, height, dim);
            c.fill(0, y0, x0, y1, dim);
            c.fill(x1, y0, width, y1, dim);
            long t = System.currentTimeMillis() % 1200;
            int a = 0x90 + (int) (0x6F * Math.abs(600 - t) / 600);
            Theme.box(c, x0, y0, x1 - x0, y1 - y0, Theme.R_SMALL, 0, Theme.withAlpha(Theme.ACCENT, a));
        }
        List<OrderedText> lines = tr.wrapLines(Text.literal(s.text()), BOX_W - 16);
        int h = 30 + lines.size() * 10 + 26;
        int bx;
        int by;
        if (r == null) {
            bx = (width - BOX_W) / 2;
            by = (height - h) / 2;
        } else if (r[1] + r[3] + 10 + h <= height) {
            bx = r[0] + r[2] / 2 - BOX_W / 2;
            by = r[1] + r[3] + 10;
        } else if (r[1] - 10 - h >= 0) {
            bx = r[0] + r[2] / 2 - BOX_W / 2;
            by = r[1] - 10 - h;
        } else {
            bx = r[0] + r[2] + 10 + BOX_W <= width ? r[0] + r[2] + 10 : r[0] - 10 - BOX_W;
            by = r[1] + r[3] / 2 - h / 2;
        }
        bx = Math.max(4, Math.min(bx, width - BOX_W - 4));
        by = Math.max(4, Math.min(by, height - h - 4));
        Theme.box(c, bx, by, BOX_W, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF6), Theme.withAlpha(Theme.ACCENT, 0xCC));
        String head = "Novedades " + version + " · " + (step + 1) + "/" + STEPS.size();
        c.drawText(tr, head, bx + 8, by + 7, Theme.FAINT, false);
        c.drawText(tr, s.title(), bx + 8, by + 18, Theme.ACCENT, true);
        int ly = by + 30;
        for (OrderedText o : lines) {
            c.drawText(tr, o, bx + 8, ly, Theme.TEXT, false);
            ly += 10;
        }
        boolean last = step == STEPS.size() - 1;
        next.setMessage(Text.literal(last ? "Terminar" : "Siguiente"));
        int rowY = by + h - 20;
        next.setPosition(bx + BOX_W - 8 - next.getWidth(), rowY);
        back.setPosition(next.getX() - 4 - back.getWidth(), rowY);
        skip.setPosition(bx + 8, rowY);
        back.visible = step > 0;
        skip.visible = !last;
        next.render(c, mx, my, 0);
        back.render(c, mx, my, 0);
        skip.render(c, mx, my, 0);
    }

    /** Every click goes here while the tour is open. */
    void click(double mx, double my, int button) {
        if (button != 0) {
            return;
        }
        UiButton[] list = step < 0 ? new UiButton[]{no, yes} : new UiButton[]{next, back, skip};
        for (UiButton b : list) {
            if (b.visible && b.isMouseOver(mx, my)) {
                b.mouseClicked(mx, my, 0);
                return;
            }
        }
    }
}
