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
            new Step(null, -1, null, "Configuración nueva",
                    "Los ajustes están ordenados en secciones, cada uno con su explicación. "
                            + "Escribe en el buscador de arriba para encontrar cualquiera. Se abre con el engranaje del panel."),
            new Step(null, -1, null, "Tus ajustes en otro equipo",
                    "En Configuración, Copia, guarda tus ajustes en tu cuenta de Amigos o en un archivo. "
                            + "En el archivo eliges si van tus chats y con qué personas. Al cargarlo no se borra ninguno."),
            new Step("chat", -1, "body", "GIFs sin esperas",
                    "Los GIFs se descargan al llegar y quedan guardados, así que se ven al momento. "
                            + "El marcador que tienen al lado los guarda en tus favoritos."),
            new Step("chat", -1, "body", "Responder en grupos",
                    "En los grupos, haz doble clic en un mensaje para responderlo, igual que en privados."),
            new Step(null, -1, null, "Todos los legendarios",
                    "Verás una tarjeta por cada legendario que haya. Los de tu mundo salen arriba, "
                            + "del más cercano al más lejano, con la distancia en grande."),
            new Step(null, -1, null, "Avisos cortos",
                    "Un aviso breve te dice quién te pagó, si tu equipo se curó, qué se reparó o cuánto debes esperar. "
                            + "Cada uno se apaga en Configuración, Avisos."),
            new Step("amigos", -1, "body", "En el lobby",
                    "Mientras estás en un lobby no salen avisos ni sonidos. "
                            + "Tus amigos con el mod ven en qué lobby estás, y tú en cuál están ellos."),
            new Step(null, -1, null, "Pwarps en la rueda",
                    "Al agregar un pwarp escribes el nick del dueño y el nombre del pwarp. "
                            + "Con el nick puesto, te mostramos los que tiene."),
            new Step("protections", -1, "body", "Protecciones más cómodas",
                    "Un clic en cualquier parte de la tarjeta te lleva allí. "
                            + "Para cambiar íconos, nombres u orden, pulsa Editar."),
            new Step(null, -1, null, "¡Feliz Navidad!",
                    "Hasta el 6 de enero el panel trae adornos con luces. Se quitan en Configuración, Apariencia."));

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

    /** Starts the walk at its first step, skipping the question box (the Novedades button). */
    void begin() {
        go(0);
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
