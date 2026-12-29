package chatutilities.ui;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.Blocks;
import chatutilities.core.commands.QuickCommand;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.Backup;
import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.sound.Notifier;
import chatutilities.core.update.Updater;
import chatutilities.ui.section.Section;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiField;
import chatutilities.ui.widget.UiSlider;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Predicate;

/**
 * Settings, independent from the main panel: sections on the left, a search box on top and one row
 * per option with its explanation. Every change is saved immediately.
 */
public class ConfigScreen extends ScaledScreen {
    public enum Tab {
        GENERAL("General", "El panel, su tamaño y los íconos del mod.", "general"),
        CHAT("Chat", "Privados, clan, GIFs y la pestaña Servidor.", "chat"),
        ALERTS("Avisos", "Qué sale en pantalla, cuánto dura y dónde.", "avisos"),
        SOUNDS("Sonidos", "Un sonido y un volumen para cada cosa.", "sonidos"),
        POKEMON("Pokémon", "Legendarios, crianza y tu equipo.", "pokemon"),
        RAIDS("Raids y amigos", "Invitaciones, raids de amigos y tu estado.", "raids_y_amigos"),
        QUICK("Accesos", "La rueda y los comandos rápidos.", "accesos"),
        THEME("Apariencia", "Colores del mod y adornos navideños.", "apariencia"),
        BACKUP("Copia", "Lleva tus ajustes a otro equipo.", "copia");

        final String label;
        final String about;
        /** Name of its picture (see Art). */
        final String icon;

        Tab(String label, String about, String icon) {
            this.label = label;
            this.about = about;
            this.icon = icon;
        }
    }

    private static final String[] PANEL_SIZES = {"Pequeño", "Normal", "Grande"};
    private static final int MENU_W = 112;
    private static final int GAP = 4;
    private static final int CTRL_H = 18;

    /** One line of the list: an option with its explanation, or a block of its own height. */
    private final class Row {
        final Tab sec;
        final String title;
        final String desc;
        int h;
        int y;
        boolean head;
        List<OrderedText> lines = List.of();
        final List<Part> parts = new ArrayList<>();
        Painter paint;
        Clicker click;

        Row(Tab sec, String title, String desc) {
            this.sec = sec;
            this.title = title;
            this.desc = desc;
        }

        Row add(ClickableWidget w, int dx, int dy) {
            parts.add(new Part(w, dx, dy));
            return this;
        }
    }

    private record Part(ClickableWidget w, int dx, int dy) {
    }

    private interface Painter {
        void paint(DrawContext c, int x, int y, int mouseX, int mouseY);
    }

    private interface Clicker {
        boolean click(int dx, int dy, int button);
    }

    private final Screen parent;
    private Tab tab;
    private String query = "";
    private int px;
    private int py;
    private int pw;
    private int ph;
    /** The list: left edge, width, top and bottom of what is visible. */
    private int cx;
    private int cw;
    private int top;
    private int bottom;
    private int scroll;
    private int contentH;
    private boolean dragBar;
    private final List<Row> rows = new ArrayList<>();
    private final List<ClickableWidget> rowWidgets = new ArrayList<>();
    /** Section being built (a search builds them all). */
    private Tab building;
    private final List<UiButton> menu = new ArrayList<>();
    private UiField search;
    private UiButton updateButton;

    public ConfigScreen(Screen parent) {
        this(parent, Tab.GENERAL);
    }

    public ConfigScreen(Screen parent, Tab tab) {
        super(Text.literal("Configuración"));
        this.parent = parent;
        this.tab = tab;
    }

    @Override
    protected int minWidth() {
        return 466;
    }

    @Override
    protected int minHeight() {
        return 300;
    }

    @Override
    protected void initScaled() {
        pw = Math.min(width - 16, 500);
        ph = Math.min(height - 16, 350);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + MENU_W + 18;
        cw = px + pw - 16 - cx;
        top = py + 48;
        bottom = py + ph - 34;
        rowWidgets.clear();
        menu.clear();
        int my = py + 30;
        int step = Math.min(21, (py + ph - 34 - my) / Tab.values().length);
        for (Tab t : Tab.values()) {
            menu.add(addDrawableChild(new UiButton(px + 8, my, MENU_W, step - 1, t.label, UiButton.Style.TAB, () -> {
                tab = t;
                query = "";
                scroll = 0;
                clearAndInit();
            }).icon(Art.of(t.icon)).tooltip(t.about)));
            my += step;
        }
        search = addDrawableChild(new UiField(textRenderer, cx, py + 7, cw, 16, "Buscar un ajuste…"));
        search.setMaxLength(40);
        search.setText(query);
        search.setChangedListener(s -> {
            query = s.strip();
            scroll = 0;
            rebuildRows();
        });
        updateButton = addDrawableChild(new UiButton(px + 8, py + ph - 26, MENU_W, 18, "", UiButton.Style.NORMAL, () -> {
            if (Updater.state() == Updater.State.AVAILABLE || Updater.state() == Updater.State.ERROR && !Updater.latestVersion().isEmpty()) {
                Updater.downloadAsync();
            } else {
                Updater.checkNow();
            }
        }).icon(Art.of("buscar_version")));
        refreshUpdate();
        addDrawableChild(new UiButton(px + pw - 12 - 90, py + ph - 26, 90, 18, "Listo", UiButton.Style.ACCENT, this::close));
        rebuildRows();
    }

    // ---- the list ----

    private void rebuildRows() {
        for (ClickableWidget w : rowWidgets) {
            remove(w);
        }
        rowWidgets.clear();
        rows.clear();
        allowField = null;
        accentHex = null;
        baseHex = null;
        String q = plain(query);
        for (int i = 0; i < menu.size(); i++) {
            // A search looks in every section: none is marked.
            menu.get(i).selected(q.isEmpty() && Tab.values()[i] == tab);
        }
        for (Tab t : Tab.values()) {
            if (q.isEmpty() && t != tab) {
                continue;
            }
            building = t;
            int from = rows.size();
            build(t);
            if (!q.isEmpty()) {
                List<Row> mine = rows.subList(from, rows.size());
                mine.removeIf(r -> r.head || !matches(r, q));
                if (!mine.isEmpty()) {
                    Row h = new Row(t, t.label, "");
                    h.head = true;
                    h.h = 17;
                    rows.add(from, h);
                }
            }
        }
        int y = 0;
        for (Row r : rows) {
            r.y = y;
            y += r.h;
            for (Part p : r.parts) {
                rowWidgets.add(p.w());
                addDrawableChild(p.w());
            }
        }
        contentH = y;
        place();
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).strip();
    }

    private static boolean matches(Row r, String q) {
        String all = plain(r.title + " " + r.desc + " " + r.sec.label);
        for (String word : q.split("\\s+")) {
            if (!all.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /** Puts every control where the scroll says; the ones out of sight cannot be clicked. */
    private void place() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - (bottom - top))));
        for (Row r : rows) {
            for (Part p : r.parts) {
                int x = cx + p.dx();
                int y = top + r.y - scroll + p.dy();
                if (p.w() instanceof UiField f) {
                    f.moveTo(x, y);
                } else {
                    p.w().setPosition(x, y);
                }
                boolean seen = y + CTRL_H > top && y < bottom;
                if (p.w() instanceof UiField f) {
                    f.setVisible(seen);
                } else {
                    p.w().visible = seen;
                }
            }
        }
    }

    private Row row(String title, String desc, int ctrlW) {
        Row r = new Row(building, title, desc);
        r.lines = desc.isEmpty() ? List.of() : textRenderer.wrapLines(Text.literal(desc), cw - ctrlW - 12);
        r.h = Math.max(24, 16 + r.lines.size() * 9 + 4);
        rows.add(r);
        return r;
    }

    private void head(String title) {
        Row r = new Row(building, title, "");
        r.head = true;
        r.h = 17;
        rows.add(r);
    }

    private Row block(String title, String desc, int h) {
        Row r = new Row(building, title, desc);
        r.lines = desc.isEmpty() ? List.of() : textRenderer.wrapLines(Text.literal(desc), cw - 4);
        r.h = under(r) + h + 5;
        rows.add(r);
        return r;
    }

    /** Where the controls of a block start, under its title and explanation. */
    private static int under(Row r) {
        return 16 + r.lines.size() * 9 + (r.lines.isEmpty() ? 0 : 3);
    }

    private void toggle(String title, String desc, Predicate<ModConfig> get, Consumer<ModConfig> flip) {
        boolean on = get.test(ModConfig.get());
        Row r = row(title, desc, 40);
        r.add(new UiButton(0, 0, 40, 16, on ? "Sí" : "No", on ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
            flip.accept(ModConfig.get());
            changed();
        }), cw - 40, 4);
    }

    private Row action(String title, String desc, int w, String label, UiButton.Style style, Runnable run) {
        Row r = row(title, desc, w);
        r.add(new UiButton(0, 0, w, 16, label, style, run), cw - w, 4);
        return r;
    }

    private void choice(String title, String desc, String current, Runnable next) {
        action(title, desc, 100, current, UiButton.Style.NORMAL, () -> {
            next.run();
            changed();
        });
    }

    private UiSlider slider(String title, String desc, double min, double max, double step, double value,
                            DoubleFunction<String> format, DoubleConsumer set) {
        int w = 136;
        Row r = row(title, desc, w);
        UiSlider s = new UiSlider(0, 0, w, 16, "", min, max, step, value, format, set, this::persist);
        r.add(s, cw - w, 4);
        return s;
    }

    private void percent(String title, String desc, int min, float value, Consumer<Float> set) {
        slider(title, desc, min, 200, 1, Math.round(value * 100), v -> (int) v + "%", v -> set.accept((float) (v / 100.0)));
    }

    /** Small buttons in lines, as many per line as fit. */
    private Row chips(String title, String desc, List<UiButton> list) {
        int x = 0;
        int y = 0;
        List<int[]> at = new ArrayList<>();
        for (UiButton b : list) {
            if (x > 0 && x + b.getWidth() > cw) {
                x = 0;
                y += 18;
            }
            at.add(new int[]{x, y});
            x += b.getWidth() + 3;
        }
        Row r = block(title, desc, list.isEmpty() ? 0 : y + 18);
        for (int i = 0; i < list.size(); i++) {
            r.add(list.get(i), at.get(i)[0], under(r) + at.get(i)[1]);
        }
        return r;
    }

    private Row grid(String title, String desc, int cols, List<UiButton> list) {
        int h = (list.size() + cols - 1) / cols * 20;
        Row r = block(title, desc, h);
        int w = (cw - GAP * (cols - 1)) / cols;
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setWidth(w);
            r.add(list.get(i), i % cols * (w + GAP), under(r) + i / cols * 20);
        }
        return r;
    }

    // ---- sections ----

    private void build(Tab t) {
        switch (t) {
            case GENERAL -> buildGeneral();
            case CHAT -> buildChat();
            case ALERTS -> buildAlerts();
            case SOUNDS -> buildSounds();
            case POKEMON -> buildPokemon();
            case RAIDS -> buildRaids();
            case QUICK -> buildQuick();
            case THEME -> buildTheme();
            case BACKUP -> buildBackup();
        }
    }

    private void buildGeneral() {
        ModConfig cfg = ModConfig.get();
        head("Panel");
        slider("Tamaño del panel", "Al elegirlo se quita el tamaño que arrastraste desde la esquina.", 0, 2, 1, cfg.panelSize,
                v -> PANEL_SIZES[(int) v], v -> {
                    ModConfig.get().panelSize = (int) v;
                    ModConfig.get().panelW = 0;
                    ModConfig.get().panelH = 0;
                });
        slider("Opacidad", "Fondo del panel y de los avisos: menos es más transparente.", 25, 100, 1,
                Math.round(cfg.panelOpacity / 2.55f), v -> (int) v + "%",
                v -> ModConfig.get().panelOpacity = (int) Math.round(v * 2.55));
        choice("Diseño", "Lateral: secciones a un lado. Horizontal: secciones abajo.",
                cfg.panelLayout == 1 ? "Horizontal" : "Lateral", () -> cfg.panelLayout = cfg.panelLayout == 1 ? 0 : 1);
        if (cfg.panelLayout == 0) {
            choice("Lado de las secciones", "Dónde va la barra con las secciones.", cfg.panelSide == 1 ? "Derecha" : "Izquierda", () -> {
                cfg.panelSide = cfg.panelSide == 1 ? 0 : 1;
                cfg.secDX = 0;
                cfg.secDY = 0;
            });
            choice("Lado de los comandos", "Dónde va la barra de comandos rápidos.", cfg.quickSide == 1 ? "Derecha" : "Izquierda", () -> {
                cfg.quickSide = cfg.quickSide == 1 ? 0 : 1;
                cfg.quickDX = 0;
                cfg.quickDY = 0;
            });
        }
        List<Section> secs = MainPanelScreen.allSections();
        List<UiButton> buttons = new ArrayList<>();
        for (Section s : secs) {
            boolean on = !cfg.sectionOff.contains(s.id());
            buttons.add(new UiButton(0, 0, 60, 18, s.title(), on ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                if (cfg.sectionOff.contains(s.id())) {
                    cfg.sectionOff.remove(s.id());
                } else if (secs.size() - cfg.sectionOff.size() > 1) {
                    cfg.sectionOff.add(s.id());
                }
                changed();
            }).icon(s.icon()).tooltip(on ? "Visible · clic para ocultarla" : "Oculta · clic para mostrarla"));
        }
        grid("Secciones visibles", "Clic para mostrar u ocultar cada una.", 3, buttons);
        action("Restablecer el panel", "Vuelve a su posición, orientación y orden de botones.", 100, "Restablecer",
                UiButton.Style.NORMAL, () -> {
                    cfg.resetPanel();
                    changed();
                });
        head("Pantalla");
        slider("Tabla de la derecha", "Tamaño del marcador del servidor.", 40, 100, 1, Math.round(cfg.scoreboardScale * 100),
                v -> (int) v + "%" , v -> ModConfig.get().scoreboardScale = (float) (v / 100.0));
        toggle("Ícono en la lista de jugadores", "Marca con el ícono del mod a quienes también lo usan.",
                c -> c.modIconTab, c -> c.modIconTab = !c.modIconTab);
        toggle("Ícono junto al nombre", "Marca sobre la cabeza a los jugadores que usan el mod.",
                c -> c.modIconHead, c -> c.modIconHead = !c.modIconHead);
    }

    private UiField allowField;

    private void allowTyped() {
        String n = allowField == null ? "" : allowField.getText().strip();
        if (!n.isEmpty() && !Blocks.allowed(n)) {
            Blocks.toggleAllowed(n);
        }
        changed();
    }

    private void buildChat() {
        ModConfig cfg = ModConfig.get();
        head("Lectura");
        slider("Letra del chat", "Tamaño de los mensajes en el panel.", 50, 200, 1, Math.round(cfg.chatTextScale * 100),
                v -> (int) v + "%" , v -> ModConfig.get().chatTextScale = (float) (v / 100.0));
        toggle("Ocultar el chat de Minecraft", "Todo sigue llegando al panel del mod.",
                c -> c.hideVanillaChat, c -> c.hideVanillaChat = !c.hideVanillaChat);
        head("Privados");
        toggle("Solo de amigos", "Te llegan los de tus amigos y los jugadores permitidos. El resto se oculta solo en tu PC.",
                c -> c.pmBlock, c -> c.pmBlock = !c.pmBlock);
        Row allow = row("Permitir a un jugador", "Sus privados te llegan aunque no sea tu amigo.", 150);
        allowField = new UiField(textRenderer, 0, 0, 98, 16, "Jugador…");
        allowField.setMaxLength(16);
        allowField.setTextPredicate(s -> s.matches("[A-Za-z0-9_]*"));
        allow.add(allowField, cw - 150, 4);
        allow.add(new UiButton(0, 0, 48, 16, "Permitir", UiButton.Style.NORMAL, this::allowTyped), cw - 48, 4);
        names("Permitidos", "Clic en un nombre para quitarlo.", cfg.pmAllow, Blocks::toggleAllowed);
        names("Ignorados", "Clic en un nombre para dejar de ignorarlo.", cfg.ignored, Blocks::toggleIgnore);
        head("Clan");
        toggle("Visor del clan", "Los últimos mensajes del clan en pantalla.", c -> c.clanViewer, c -> c.clanViewer = !c.clanViewer);
        slider("Mensajes a la vez", "Cuántos mensajes del clan se ven juntos.", 1, 5, 1, cfg.clanMaxShown,
                v -> Integer.toString((int) v), v -> ModConfig.get().clanMaxShown = (int) v);
        choice("Posición del visor", "Junto al chat lo sigue; libre se coloca con Mover avisos.",
                cfg.clanAttach ? "Junto al chat" : "Libre", () -> cfg.clanAttach = !cfg.clanAttach);
        toggle("Solo cabezas", "Se ve la cabeza de quien escribe y cuántos mensajes tiene.",
                c -> c.clanHeads, c -> c.clanHeads = !c.clanHeads);
        // The leftmost position means "same width as Minecraft's chat".
        slider("Ancho del visor", "Al mínimo usa el mismo ancho que el chat.", 170, 400, 10, cfg.clanWidth == 0 ? 170 : cfg.clanWidth,
                v -> v <= 170 ? "auto" : (int) v + " px", v -> ModConfig.get().clanWidth = v <= 170 ? 0 : (int) v);
        percent("Tamaño del visor", "Escala de los mensajes del clan en pantalla.", 50, cfg.clanScale, v -> ModConfig.get().clanScale = v);
        toggle("Quitar el clan del chat de Minecraft", "Sus mensajes siguen en el panel y en el visor.",
                c -> c.hideClanInVanilla, c -> c.hideClanInVanilla = !c.hideClanInVanilla);
        head("GIFs");
        toggle("Mostrar GIFs", "Los que te mandan otros jugadores con el mod. Solo de Giphy, Tenor, Imgur y Discord.",
                c -> c.gifShow, c -> c.gifShow = !c.gifShow);
        toggle("Cargar al tocar", "No se descarga ninguno hasta que haces clic en él.", c -> c.gifTap, c -> c.gifTap = !c.gifTap);
        head("Pestaña Servidor");
        toggle("Tesoros", "Cofres y tesoros abiertos por los jugadores.", c -> c.srvTreasure, c -> c.srvTreasure = !c.srvTreasure);
        toggle("Tienda", "Compras en la tienda de DCoins.", c -> c.srvShop, c -> c.srvShop = !c.srvShop);
        toggle("Legendarios en Servidor", "Apariciones y capturas de legendarios.", c -> c.srvLegend, c -> c.srvLegend = !c.srvLegend);
        toggle("Sanciones", "Sanciones y sanciones retiradas.", c -> c.srvSanction, c -> c.srvSanction = !c.srvSanction);
    }

    private void names(String title, String desc, List<String> names, Consumer<String> remove) {
        List<UiButton> list = new ArrayList<>();
        for (String n : names) {
            String label = n + " ✕";
            list.add(new UiButton(0, 0, textRenderer.getWidth(label) + 10, 15, label, UiButton.Style.NORMAL, () -> {
                remove.accept(n);
                changed();
            }));
        }
        chips(names.isEmpty() ? title + ": ninguno" : title, names.isEmpty() ? "" : desc, list);
    }

    private void buildAlerts() {
        ModConfig cfg = ModConfig.get();
        head("Cómo se ven");
        toggle("Silencio en el lobby", "Sin avisos ni sonidos mientras estás en un lobby del servidor.",
                c -> c.lobbyQuiet, c -> c.lobbyQuiet = !c.lobbyQuiet);
        slider("Duración", "Cuánto se queda cada aviso en pantalla.", 1, 20, 1, cfg.notificationSeconds,
                v -> (int) v + " s", v -> ModConfig.get().notificationSeconds = (int) v);
        action("Mover avisos", "Coloca cada aviso donde quieras y cambia su tamaño.", 100, "Mover", UiButton.Style.ACCENT,
                () -> client.setScreen(new HudEditorScreen(this)));
        action("Restablecer posiciones", "Todos los avisos vuelven a su sitio.", 100, "Restablecer", UiButton.Style.NORMAL, () -> {
            cfg.resetPositions();
            changed();
        });
        slider("Ancho de privados y TP", "Ancho de la caja de esos avisos.", 160, 320, 10, cfg.toastWidth,
                v -> (int) v + " px", v -> ModConfig.get().toastWidth = (int) v);
        percent("Tamaño de los privados", "Escala del aviso de mensaje privado.", 50, cfg.toastScale, v -> ModConfig.get().toastScale = v);
        percent("Tamaño de los de TP", "Escala de los avisos de TP y de raid.", 50, cfg.tpScale, v -> ModConfig.get().tpScale = v);
        head("Jugadores");
        toggle("Peticiones de TP", "Aviso con botones para aceptar o rechazar.",
                c -> c.tpNotifications, c -> c.tpNotifications = !c.tpNotifications);
        toggle("Mensajes privados", "Muestra en pantalla los privados que te llegan.", c -> c.messageNotifications && c.notifyPrivate, c -> {
            boolean on = !(c.messageNotifications && c.notifyPrivate);
            c.messageNotifications = on;
            c.notifyPrivate = on;
        });
        toggle("Pendientes a la vista", "Una pastilla fija con tus TP, privados sin leer y raids.",
                c -> c.pendingPill, c -> c.pendingPill = !c.pendingPill);
        toggle("Amistad", "Cuando te mandan una solicitud o aceptan la tuya.", c -> c.friendNotice, c -> c.friendNotice = !c.friendNotice);
        toggle("Grupos", "Mensajes e invitaciones de tus grupos.", c -> c.noticeGroups, c -> c.noticeGroups = !c.noticeGroups);
        head("Servidor");
        toggle("Protecciones", "Cuando te agregan, te ascienden o te quitan de una.",
                c -> c.noticeProtection, c -> c.noticeProtection = !c.noticeProtection);
        toggle("Ofertas nuevas", "Cuando alguien publica en Comercio.", c -> c.noticeNewListing, c -> c.noticeNewListing = !c.noticeNewListing);
        toggle("Eventos", "Eventos nuevos y 10 minutos antes de los que marcaste.", c -> c.noticeEvents, c -> c.noticeEvents = !c.noticeEvents);
        toggle("Directo del creador", "Cuando el creador del mod transmite en Twitch.", c -> c.noticeLive, c -> c.noticeLive = !c.noticeLive);
        head("Avisos cortos");
        toggle("Pagos recibidos", "Quién te pagó y cuánto.", c -> c.quickPaid, c -> c.quickPaid = !c.quickPaid);
        toggle("Curación", "Tu vida o tu equipo Pokémon curados.", c -> c.quickHeal, c -> c.quickHeal = !c.quickHeal);
        toggle("Reparación", "Cuántos objetos se repararon.", c -> c.quickRepair, c -> c.quickRepair = !c.quickRepair);
        toggle("Tiempo de espera", "Cuánto falta para repetir una acción.", c -> c.quickWait, c -> c.quickWait = !c.quickWait);
        toggle("Visión nocturna", "Cuando se activa o se quita.", c -> c.quickNight, c -> c.quickNight = !c.quickNight);
    }

    private static String about(Notifier.Category c) {
        return switch (c) {
            case TP -> "Te piden TP.";
            case PRIVATE -> "Te llega un privado.";
            case CLAN -> "Alguien escribe en el clan.";
            case RAID_INVITE -> "Te invitan a una raid.";
            case RAID_POST -> "Un mensaje nuevo en Raids.";
            case RAID_OFFER -> "Alguien dice que tiene raid.";
            case TRADE -> "Un mensaje en Comercio.";
            case BREED -> "Novedades de la guardería.";
            case EGG -> "Un huevo está listo.";
            case LEGEND -> "Aparece un legendario.";
            case NEW_LISTING -> "Publican una oferta.";
            case PROTECTION -> "Cambios en protecciones.";
            case GROUP -> "Mensajes de tus grupos.";
            case EVENT -> "Eventos de la comunidad.";
        };
    }

    private void buildSounds() {
        for (Notifier.Category cat : Notifier.Category.values()) {
            int play = 18;
            int vol = 100;
            int tone = 70;
            int all = play + vol + tone + 2 * GAP;
            Row r = row(cat.label, about(cat), all);
            r.add(new UiButton(0, 0, tone, 16, Notifier.tone(cat).label, UiButton.Style.NORMAL, () -> {
                Notifier.setTone(cat, Notifier.tone(cat).next());
                Notifier.play(cat);
                changed();
            }).tooltip("Clic para cambiar el sonido y oírlo"), cw - all, 4);
            r.add(new UiSlider(0, 0, vol, 16, "", 0, 100, 1, Notifier.volume(cat), v -> (int) v + "%",
                    v -> Notifier.setVolume(cat, (int) v), () -> {
                        Notifier.play(cat);
                        persist();
                    }), cw - play - GAP - vol, 4);
            r.add(new UiButton(0, 0, play, 16, "▶", UiButton.Style.NORMAL, () -> Notifier.play(cat)).tooltip("Probar"), cw - play, 4);
        }
    }

    private void buildPokemon() {
        ModConfig cfg = ModConfig.get();
        head("Legendarios");
        toggle("Tarjetas de legendarios", "Todos los que hay, con la distancia y el tiempo que les queda.",
                c -> c.legendNotice, c -> c.legendNotice = !c.legendNotice);
        toggle("Quitar la barra del servidor", "Se oculta solo la del legendario que ya sale en una tarjeta.",
                c -> c.hideLegendBar, c -> c.hideLegendBar = !c.hideLegendBar);
        head("Crianza");
        toggle("Avisos de crianza", "Huevos puestos, recogidos y Pokémon listos.", c -> c.breedNotices, c -> c.breedNotices = !c.breedNotices);
        toggle("Huevo listo", "Aviso grande en el centro cuando ya puedes abrirlo.", c -> c.eggReadyNotice, c -> c.eggReadyNotice = !c.eggReadyNotice);
        toggle("Tiempos de la guardería", "Cuánto falta para el siguiente huevo.", c -> c.breedTimer, c -> c.breedTimer = !c.breedTimer);
        head("Tu equipo");
        toggle("Equipo con el panel abierto", "Tus seis Pokémon se siguen viendo con el panel.",
                c -> c.partyInPanel, c -> c.partyInPanel = !c.partyInPanel);
        toggle("Equipo en fila", "En horizontal en lugar de en columna.", c -> c.partyHorizontal, c -> c.partyHorizontal = !c.partyHorizontal);
        slider("Opacidad del equipo", "Menos es más transparente.", 20, 100, 5, Math.round(cfg.partyAlpha * 100),
                v -> (int) v + "%", v -> ModConfig.get().partyAlpha = (float) (v / 100.0));
    }

    private void buildRaids() {
        head("Raids");
        toggle("Invitaciones a raids", "Aviso fijo hasta que aceptas o vence.", c -> c.raidInviteNotice, c -> c.raidInviteNotice = !c.raidInviteNotice);
        toggle("Raids de tus amigos", "Aviso cuando un amigo está en una raid con sitio.",
                c -> c.noticeFriendRaid, c -> c.noticeFriendRaid = !c.noticeFriendRaid);
        toggle("Mostrar mi raid", "Tus amigos ven la que diriges y pueden pedir unirse.", c -> c.shareRaid, c -> {
            c.shareRaid = !c.shareRaid;
            FriendsService.refreshRaid();
        });
        head("Amigos");
        toggle("Aparecer desconectado", "Tus amigos no ven que estás jugando.", c -> c.appearOffline, c -> {
            c.appearOffline = !c.appearOffline;
            FriendsService.appearOffline(c.appearOffline);
        });
    }

    /** Rueda rápida: the key being chosen, and the first key of the combination. */
    private boolean capturing;
    private boolean capturingMod;
    private static final String[] MODS = {"Ninguna", "Ctrl", "Alt", "Shift"};

    private static String keyName(int key) {
        if (key >= ModConfig.MOUSE_BASE) {
            return "Ratón " + (key - ModConfig.MOUSE_BASE + 1);
        }
        return net.minecraft.client.util.InputUtil.fromKeyCode(key, 0).getLocalizedText().getString();
    }

    private void buildQuick() {
        ModConfig cfg = ModConfig.get();
        head("Rueda");
        String mod = cfg.wheelMod <= 3 ? MODS[cfg.wheelMod] : keyName(cfg.wheelMod);
        action("Primera tecla", "La que mantienes pulsada. Clic y pulsa una tecla o un botón del ratón; Retroceso la quita y Esc cancela.",
                100, capturingMod ? "Pulsa una…" : mod, capturingMod ? UiButton.Style.ACCENT : UiButton.Style.NORMAL, () -> {
                    capturingMod = !capturingMod;
                    capturing = false;
                    rebuildRows();
                });
        action("Tecla de la rueda", "Abre acciones del jugador que miras o tus accesos. También vale un botón del ratón.",
                100, capturing ? "Pulsa una…" : keyName(cfg.wheelKey), capturing ? UiButton.Style.ACCENT : UiButton.Style.NORMAL, () -> {
                    capturing = !capturing;
                    capturingMod = false;
                    rebuildRows();
                });
        chatutilities.core.commands.Warps.fetch();
        warpsSeen = chatutilities.core.commands.Warps.changes();
        head("Botones del panel");
        List<QuickCommand> usual = new ArrayList<>(QuickCommand.fixed());
        List<QuickCommand> random = new ArrayList<>(usual);
        random.removeIf(q -> !q.isRtp());
        usual.removeAll(random);
        grid("Comandos rápidos", "En el panel, clic derecho y arrastra para ordenarlos.", 3, quickSwitches(usual));
        grid("TP aleatorio", "Elige a qué tipo de lugar te lleva cada botón.", 3, quickSwitches(random));
        grid("Warps", "Pon en el panel los que más uses. En la rueda, agrégalos con +.", 3, quickSwitches(QuickCommand.warps()));
    }

    /** Version of the warp list on screen; the server's may arrive after the list was built. */
    private int warpsSeen;

    /** One on/off button per command. */
    private List<UiButton> quickSwitches(List<QuickCommand> commands) {
        List<UiButton> list = new ArrayList<>();
        for (QuickCommand q : commands) {
            boolean missing = ServerCommands.support(q.literal()) == ServerCommands.Support.NO;
            boolean on = q.enabled();
            UiButton b = new UiButton(0, 0, 60, 18, q.shortLabel(), on && !missing ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                q.setEnabled(!q.enabled());
                changed();
            }).tooltip(missing ? "Este servidor no lo tiene" : on ? "Activado · clic para quitarlo" : "Desactivado · clic para ponerlo");
            b.active = !missing;
            list.add(b);
        }
        return list;
    }

    // ---- Apariencia ----

    /** Custom theme: R, G, B sliders of the accent [0..2] and of the background [3..5], and the hex fields. */
    private final UiSlider[] rgb = new UiSlider[6];
    private UiField accentHex;
    private UiField baseHex;

    private void buildTheme() {
        ModConfig cfg = ModConfig.get();
        Theme.Preset[] presets = Theme.Preset.values();
        int cols = 3;
        int tw = (cw - GAP * (cols - 1)) / cols;
        Row themes = block("Tema", "Colores del panel y de los avisos.", (presets.length + cols - 1) / cols * 22);
        int y0 = under(themes);
        themes.paint = (c, x, y, mx, my) -> {
            for (int i = 0; i < presets.length; i++) {
                swatch(c, presets[i], x + i % cols * (tw + GAP), y + y0 + i / cols * 22, tw, 19, mx, my);
            }
        };
        themes.click = (dx, dy, button) -> {
            for (int i = 0; i < presets.length && button == 0; i++) {
                int sx = i % cols * (tw + GAP);
                int sy = y0 + i / cols * 22;
                if (dx >= sx && dx < sx + tw && dy >= sy && dy < sy + 19) {
                    selectTheme(presets[i]);
                    return true;
                }
            }
            return false;
        };
        if (Theme.Preset.of(cfg.theme) == Theme.Preset.CUSTOM) {
            int half = (cw - GAP) / 2;
            Row own = block("Tus colores", "Acento a la izquierda, fondo a la derecha. Escribe un código o mueve las barras.", 80);
            int y = under(own);
            accentHex = hexField(half, cfg.customAccent, true);
            baseHex = hexField(half, cfg.customBase, false);
            own.add(accentHex, 0, y).add(baseHex, half + GAP, y);
            String[] names = {"Rojo", "Verde", "Azul"};
            for (int k = 0; k < 3; k++) {
                int shift = 16 - k * 8;
                y += 20;
                rgb[k] = colour(names[k], half, cfg.customAccent >> shift & 0xFF, v -> {
                    ModConfig m = ModConfig.get();
                    m.customAccent = withChannel(m.customAccent, shift, v);
                    setHexText(accentHex, m.customAccent);
                });
                rgb[k + 3] = colour(names[k], half, cfg.customBase >> shift & 0xFF, v -> {
                    ModConfig m = ModConfig.get();
                    m.customBase = withChannel(m.customBase, shift, v);
                    setHexText(baseHex, m.customBase);
                });
                own.add(rgb[k], 0, y).add(rgb[k + 3], half + GAP, y);
            }
        }
        int bcols = 5;
        int bw = (cw - GAP * (bcols - 1)) / bcols;
        Row btns = block("Colores de los botones", "Clic para cambiar el color; clic derecho para volver al original.",
                (Theme.BTN_KEYS.length + bcols - 1) / bcols * 20);
        int b0 = under(btns);
        btns.paint = (c, x, y, mx, my) -> {
            for (int i = 0; i < Theme.BTN_KEYS.length; i++) {
                int bx = x + i % bcols * (bw + GAP);
                int by = y + b0 + i / bcols * 20;
                boolean hover = mx >= bx && mx < bx + bw && my >= by && my < by + 16;
                Theme.relief(c, textRenderer, bx, by, bw, 16, Theme.BTN_NAMES[i], Theme.btn(Theme.BTN_KEYS[i]), hover);
            }
        };
        btns.click = (dx, dy, button) -> {
            for (int i = 0; i < Theme.BTN_KEYS.length; i++) {
                int bx = i % bcols * (bw + GAP);
                int by = b0 + i / bcols * 20;
                if (dx >= bx && dx < bx + bw && dy >= by && dy < by + 16 && (button == 0 || button == 1)) {
                    nextColour(Theme.BTN_KEYS[i], button == 1);
                    return true;
                }
            }
            return false;
        };
        Row view = block("Vista previa", "", 40);
        view.paint = this::preview;
        head("Navidad");
        // The switch leaves automatic mode (1 Dec to 6 Jan) for a fixed choice.
        toggle("Adornos navideños", "Nieve y luces en el panel. Solos van del 1 de diciembre al 6 de enero.",
                c -> Xmas.on(), c -> c.xmasDecor = Xmas.on() ? 2 : 1);
        toggle("Luces animadas", "Las luces parpadean.", c -> c.xmasLights, c -> c.xmasLights = !c.xmasLights);
        toggle("Gorro navideño", "En tu cabeza, en el panel y en tu perfil.", c -> c.xmasHat, c -> c.xmasHat = !c.xmasHat);
    }

    private UiSlider colour(String name, int w, int value, java.util.function.IntConsumer set) {
        return new UiSlider(0, 0, w, 16, name, 0, 255, 1, value, v -> Integer.toString((int) v), v -> {
            ModConfig.get().customSet = true;
            set.accept((int) v);
            Theme.apply();
        }, this::persist);
    }

    private void swatch(DrawContext c, Theme.Preset p, int x, int y, int w, int h, int mx, int my) {
        ModConfig cfg = ModConfig.get();
        boolean custom = p == Theme.Preset.CUSTOM;
        int accent = custom ? cfg.customAccent : p.accent;
        int base = custom ? cfg.customBase : p.base;
        boolean sel = p == Theme.Preset.of(cfg.theme);
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        Theme.round(c, x, y, w, h, Theme.R_CARD, 0xFF000000 | base);
        int edge = sel ? 0xFF000000 | accent : Theme.withAlpha(accent, hover ? 0xAA : 0x55);
        Theme.outline(c, x, y, w, h, Theme.R_CARD, edge);
        if (sel) {
            Theme.outline(c, x + 1, y + 1, w - 2, h - 2, Theme.R_CARD - 1, edge);
        }
        Theme.round(c, x + 5, y + 6, 8, 8, 4, 0xFF000000 | accent);
        int ink = Theme.luminance(base) < 0.35 ? 0xFFFFFF : 0x000000;
        c.drawText(textRenderer, textRenderer.trimToWidth(p.label, w - 20), x + 16, y + 6,
                0xFF000000 | Theme.mix(accent, ink, 0.57), false);
    }

    private void nextColour(String key, boolean original) {
        if (original) {
            ModConfig.get().btnColors.remove(key);
        } else {
            int cur = Theme.btn(key);
            int next = Theme.BTN_PALETTE[0];
            for (int k = 0; k < Theme.BTN_PALETTE.length; k++) {
                if (Theme.BTN_PALETTE[k] == cur) {
                    next = Theme.BTN_PALETTE[(k + 1) % Theme.BTN_PALETTE.length];
                    break;
                }
            }
            ModConfig.get().btnColors.put(key, next & 0xFFFFFF);
        }
        clickSound();
        changed();
    }

    /** A little card drawn with the live palette. */
    private void preview(DrawContext c, int x, int y, int mx, int my) {
        int by = y + 15;
        Theme.round(c, x, by, cw, 36, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xF0));
        Theme.outline(c, x, by, cw, 36, Theme.R_CARD, Theme.BORDER_STRONG);
        c.drawText(textRenderer, "Privados", x + 8, by + 7, Theme.ACCENT, false);
        c.drawText(textRenderer, "Steve » ¡Hola a todos!", x + 8, by + 20, Theme.PLAYER_TEXT, false);
        String pill = "Enviar";
        int w = textRenderer.getWidth(pill) + 12;
        Theme.round(c, x + cw - 8 - w, by + 5, w, 12, 4, Theme.ACCENT);
        c.drawText(textRenderer, pill, x + cw - 2 - w, by + 7, Theme.ON_ACCENT, false);
        Theme.badge(c, textRenderer, x + cw - 14 - w, by + 6, 3, Theme.ACCENT);
    }

    private void selectTheme(Theme.Preset preset) {
        ModConfig cfg = ModConfig.get();
        if (preset == Theme.Preset.CUSTOM && !cfg.customSet) {
            // The first time, the custom colours start from the theme in use.
            int[] cur = Theme.current();
            cfg.customAccent = cur[0];
            cfg.customBase = cur[1];
            cfg.customSet = true;
        }
        cfg.theme = preset.name();
        Theme.apply();
        clickSound();
        changed();
    }

    private void clickSound() {
        client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(
                net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    private static int withChannel(int rgb, int shift, int value) {
        return (rgb & ~(0xFF << shift) & 0xFFFFFF) | ((value & 0xFF) << shift);
    }

    /**
     * Field for a hex colour code. A complete code (6 digits, or 3) is applied while typing:
     * the panel recolours and the R, G, B sliders follow. An incomplete code is shown in red.
     */
    private UiField hexField(int w, int value, boolean accent) {
        UiField f = new UiField(textRenderer, 0, 0, w, 16, "#RRGGBB");
        f.setMaxLength(7);
        f.setTextPredicate(s -> s.matches("#?[0-9A-Fa-f]{0,6}"));
        f.setText(Theme.hex(value));
        f.setEditableColor(Theme.TEXT);
        f.setChangedListener(s -> {
            int v = Theme.parseHex(s);
            f.setEditableColor(v < 0 ? Theme.DANGER : Theme.TEXT);
            ModConfig cfg = ModConfig.get();
            if (v < 0 || (accent ? cfg.customAccent : cfg.customBase) == v) {
                return;
            }
            if (accent) {
                cfg.customAccent = v;
            } else {
                cfg.customBase = v;
            }
            cfg.customSet = true;
            Theme.apply();
            for (int k = 0; k < 3; k++) {
                UiSlider sl = rgb[(accent ? 0 : 3) + k];
                if (sl != null) {
                    sl.setValue((v >> (16 - k * 8)) & 0xFF);
                }
            }
            persist();
        });
        return f;
    }

    /** Shows a colour in a hex field unless the user is typing in it. */
    private static void setHexText(UiField f, int rgb) {
        if (f != null && !f.isFocused()) {
            f.setText(Theme.hex(rgb));
        }
    }

    // ---- Copia ----

    /** What the file takes besides the settings; back to "no chats" every time the settings open. */
    private boolean withChats;
    private boolean withPrivates = true;
    private boolean onlySome;
    private final Set<String> someone = new HashSet<>();
    private boolean withGroups = true;
    private boolean withClan;
    private Backup.Message shownMessage;
    private Backup.Pending shownPending;

    /** A switch of this screen, not a saved setting. */
    private void local(String title, String desc, boolean on, Runnable flip) {
        action(title, desc, 40, on ? "Sí" : "No", on ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
            flip.run();
            rebuildRows();
        });
    }

    private void buildBackup() {
        head("Con tu cuenta de Amigos");
        action("Guardar mis ajustes", "Ajustes, posiciones, categorías, rueda y GIFs favoritos. Sin chats.", 80, "Guardar",
                UiButton.Style.ACCENT, Backup::saveToAccount);
        action("Cargar mis ajustes", "En tu otro equipo, entra al servidor con el mismo nick y cárgalos aquí.", 80, "Cargar",
                UiButton.Style.NORMAL, Backup::loadFromAccount);
        head("Crear un archivo");
        boolean ready = ChatUtilitiesCore.chatsReady();
        local("¿Incluir chats?", ready ? "Los chats solo van en el archivo, nunca a internet." : "Entra al servidor para poder incluirlos.",
                withChats && ready, () -> withChats = ready && !withChats);
        if (withChats && ready) {
            local("Privados", "Tus conversaciones privadas.", withPrivates, () -> withPrivates = !withPrivates);
            if (withPrivates) {
                action("Con quién", "Todas las conversaciones o solo las que marques.", 80, onlySome ? "Marcadas" : "Todas",
                        UiButton.Style.NORMAL, () -> {
                            onlySome = !onlySome;
                            rebuildRows();
                        });
                if (onlySome) {
                    List<UiButton> list = new ArrayList<>();
                    for (String n : ChatUtilitiesCore.LOG.peers()) {
                        String k = n.toLowerCase(Locale.ROOT);
                        list.add(new UiButton(0, 0, textRenderer.getWidth(n) + 12, 15, n,
                                someone.contains(k) ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                            if (!someone.remove(k)) {
                                someone.add(k);
                            }
                            rebuildRows();
                        }));
                    }
                    chips(list.isEmpty() ? "No tienes conversaciones" : "Marca a las personas", "", list);
                }
            }
            local("Chats de grupos", "Los mensajes de tus grupos.", withGroups, () -> withGroups = !withGroups);
            local("Chat del clan", "Los mensajes del clan.", withClan, () -> withClan = !withClan);
        }
        action("Crear el archivo", "No va cifrado: quien lo tenga puede leer lo que incluya.", 80, "Crear", UiButton.Style.ACCENT, () -> {
            boolean pm = withPrivates && (!onlySome || !someone.isEmpty());
            Backup.export(withChats && ready
                    ? new Backup.Chats(pm, onlySome ? Set.copyOf(someone) : null, withGroups, withClan) : Backup.Chats.NONE);
        });
        head("Cargar un archivo");
        action("Carpeta de copias", "Pon ahí el archivo, o arrástralo a esta ventana. Los chats se añaden: no se borra ninguno.",
                80, "Abrir", UiButton.Style.NORMAL, Backup::openFolder);
        for (Path p : Backup.files()) {
            action(textRenderer.trimToWidth(p.getFileName().toString().replaceFirst("\\.json$", ""), cw - 70), "", 60, "Cargar",
                    UiButton.Style.NORMAL, () -> Backup.open(p));
        }
    }

    private static final int CARD_W = 270;
    private static final int CARD_H = 104;

    private int[] card() {
        return new int[]{px + (pw - CARD_W) / 2, py + (ph - CARD_H) / 2};
    }

    private void renderPending(DrawContext c, Backup.Pending p, int mouseX, int mouseY) {
        int[] r = card();
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 300);
        c.fill(px, py, px + pw, py + ph, 0x90000000);
        Theme.box(c, r[0], r[1], CARD_W, CARD_H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xFA), Theme.withAlpha(Theme.ACCENT, 0xC0));
        centred(c, "¿Cargar esta copia?", r[1] + 10, Theme.BRIGHT);
        centred(c, p.from(), r[1] + 24, Theme.TEXT);
        boolean other = !p.nick().isEmpty() && !p.nick().equalsIgnoreCase(ChatUtilitiesCore.self());
        String who = p.nick().isEmpty() ? "" : "De " + p.nick();
        centred(c, who + (who.isEmpty() || p.when().isEmpty() ? "" : " · ") + p.when(), r[1] + 36, other ? Theme.GOLD : Theme.MUTED);
        centred(c, p.lines() > 0 ? "Ajustes y " + p.lines() + " mensajes, que se añaden a los tuyos" : "Solo ajustes", r[1] + 48, Theme.MUTED);
        centred(c, "Antes se guarda una copia de los de ahora.", r[1] + 60, Theme.MUTED);
        int by = r[1] + CARD_H - 24;
        int mid = r[0] + CARD_W / 2;
        Theme.relief(c, textRenderer, mid - 84, by, 80, 16, "No", Theme.btn("cancel"), in(mouseX, mouseY, mid - 84, by));
        Theme.relief(c, textRenderer, mid + 4, by, 80, 16, "Sí, cargar", 0xFF16A34A, in(mouseX, mouseY, mid + 4, by));
        c.getMatrices().pop();
    }

    private static boolean in(double mx, double my, int x, int y) {
        return mx >= x && mx < x + 80 && my >= y && my < y + 16;
    }

    private void centred(DrawContext c, String text, int y, int color) {
        String t = textRenderer.trimToWidth(text, CARD_W - 12);
        c.drawText(textRenderer, t, px + (pw - textRenderer.getWidth(t)) / 2, y, color, false);
    }

    private void loaded() {
        Theme.apply();
        if (client.currentScreen == this) {
            clearAndInit();
        }
    }

    @Override
    public void filesDragged(List<Path> paths) {
        if (!paths.isEmpty()) {
            tab = Tab.BACKUP;
            query = "";
            scroll = 0;
            clearAndInit();
            Backup.open(paths.get(0));
        }
    }

    // ---- update button ----

    /** Label of the update button, following the check and the download. */
    private void refreshUpdate() {
        if (updateButton == null) {
            return;
        }
        boolean justChecked = Updater.manualAt() > 0 && System.currentTimeMillis() - Updater.manualAt() < 6000L;
        String current = Updater.currentVersion();
        updateButton.active = true;
        updateButton.setStyle(UiButton.Style.NORMAL);
        switch (Updater.state()) {
            case CHECKING -> {
                updateButton.setLabel("Buscando…");
                updateButton.active = false;
            }
            case AVAILABLE -> {
                updateButton.setLabel("⬇ Bajar v" + Updater.latestVersion());
                updateButton.setStyle(UiButton.Style.ACCENT);
            }
            case DOWNLOADING -> {
                updateButton.setLabel("⬇ …");
                updateButton.active = false;
            }
            case READY -> {
                updateButton.setLabel("✔ Reinicia");
                updateButton.setStyle(UiButton.Style.SUCCESS);
                updateButton.active = false;
            }
            case ERROR -> {
                updateButton.setLabel("Reintentar");
                updateButton.setStyle(UiButton.Style.DANGER);
            }
            case DISABLED -> {
                updateButton.setLabel("v" + current);
                updateButton.active = false;
            }
            default -> {
                if (justChecked && Updater.lastCheckFailed()) {
                    updateButton.setLabel("✖ Sin red");
                    updateButton.setStyle(UiButton.Style.DANGER);
                } else if (justChecked) {
                    updateButton.setLabel("✔ Al día");
                    updateButton.setStyle(UiButton.Style.SUCCESS);
                } else {
                    updateButton.setLabel("Buscar versión");
                }
            }
        }
        updateButton.tooltip("Actualizaciones · v" + current);
    }

    @Override
    public void tick() {
        super.tick();
        if (tab == Tab.QUICK && warpsSeen != chatutilities.core.commands.Warps.changes()) {
            rebuildRows();
        }
        refreshUpdate();
        Backup.Message m = Backup.message();
        Backup.Pending p = Backup.pending();
        if (m != shownMessage || p != shownPending) {
            shownMessage = m;
            shownPending = p;
            if (tab == Tab.BACKUP && query.isEmpty()) {
                rebuildRows(); // a new file may be in the list
            }
        }
    }

    // ---- input ----

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (Backup.pending() != null) {
            int[] r = card();
            int by = r[1] + CARD_H - 24;
            int mid = r[0] + CARD_W / 2;
            if (button == 0 && in(mx, my, mid + 4, by)) {
                Backup.accept(this::loaded);
            } else if (button == 0 && in(mx, my, mid - 84, by)) {
                Backup.cancel();
            }
            return true;
        }
        if (capturing || capturingMod) {
            // Middle and side buttons are taken; left or right click cancels.
            ModConfig cfg = ModConfig.get();
            int code = ModConfig.MOUSE_BASE + button;
            if (button >= 2) {
                if (capturingMod && code != cfg.wheelKey) {
                    cfg.wheelMod = code;
                } else if (capturing && code != cfg.wheelMod) {
                    cfg.wheelKey = code;
                }
            }
            capturing = false;
            capturingMod = false;
            changed();
            return true;
        }
        if (button == 0 && contentH > bottom - top && mx >= cx + cw + 2 && mx < cx + cw + 12 && my >= top && my < bottom) {
            dragBar = true;
            scrollTo(my);
            return true;
        }
        boolean inside = my >= top && my < bottom;
        if (inside && mx >= cx && mx < cx + cw) {
            for (Row r : new ArrayList<>(rows)) {
                int ry = top + r.y - scroll;
                if (r.click != null && my >= ry && my < ry + r.h && r.click.click((int) mx - cx, (int) my - ry, button)) {
                    return true;
                }
            }
        }
        if (!inside) {
            // A control half hidden by the edge of the list must not take clicks outside it.
            for (ClickableWidget w : rowWidgets) {
                w.visible = false;
            }
            boolean used = super.mouseClickedScaled(mx, my, button);
            place();
            return used;
        }
        return super.mouseClickedScaled(mx, my, button);
    }

    private void scrollTo(double my) {
        int view = bottom - top;
        int thumb = Math.max(14, view * view / Math.max(1, contentH));
        scroll = (int) Math.round((my - top - thumb / 2.0) / Math.max(1, view - thumb) * (contentH - view));
        place();
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (dragBar) {
            scrollTo(my);
            return true;
        }
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        dragBar = false;
        return super.mouseReleasedScaled(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double horizontal, double vertical) {
        if (mx >= cx && Backup.pending() == null) {
            scroll -= (int) Math.round(vertical * 26);
            place();
            return true;
        }
        return super.mouseScrolledScaled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (capturingMod) {
            capturingMod = false;
            ModConfig cfg = ModConfig.get();
            if (key == 259) {
                cfg.wheelMod = 0;
            } else if (key == 341 || key == 345) {
                cfg.wheelMod = 1;
            } else if (key == 342 || key == 346) {
                cfg.wheelMod = 2;
            } else if (key == 340 || key == 344) {
                cfg.wheelMod = 3;
            } else if (key != 256 && key != cfg.wheelKey) {
                cfg.wheelMod = key;
            }
            changed();
            return true;
        }
        if (capturing) {
            capturing = false;
            ModConfig cfg = ModConfig.get();
            // Esc cancels; any other key (not the first key of the combination) is taken.
            if (key != 256 && key != cfg.wheelMod) {
                cfg.wheelKey = key;
            }
            changed();
            return true;
        }
        if (Backup.pending() != null) {
            if (key == 256) {
                Backup.cancel();
            }
            return true;
        }
        if (!(getFocused() instanceof TextFieldWidget)
                && chatutilities.fabric.ChatUtilitiesFabric.configKeyPressed(key, scan)) {
            // Same key that opened it: closes everything.
            persist();
            client.setScreen(null);
            return true;
        }
        if (allowField != null && allowField.isFocused() && (key == 257 || key == 335)) {
            allowTyped();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void persist() {
        ModConfig.get().sanitize();
        ModConfig.save();
    }

    /** A setting changed: saved, and the list drawn again without moving. */
    private void changed() {
        persist();
        rebuildRows();
    }

    // ---- drawing ----

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0x50000000);
    }

    @Override
    protected void renderScaled(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBackground(c, mouseX, mouseY, delta);
        Backup.Pending pending = Backup.pending();
        int mx = pending == null ? mouseX : -1000;
        int my = pending == null ? mouseY : -1000;
        Theme.round(c, px, py, pw, ph, Theme.R_PANEL, Theme.panel());
        c.drawText(textRenderer, title, px + 12, py + 11, Theme.BRIGHT, false);
        c.fill(cx - 7, py + 30, cx - 6, py + ph - 8, Theme.BORDER);
        String line = query.isEmpty() ? tab.about : rows.isEmpty() ? "Nada con ese nombre. Prueba otra palabra."
                : "Resultados en todas las secciones";
        c.drawText(textRenderer, textRenderer.trimToWidth(line, cw), cx, py + 32, Theme.MUTED, false);
        c.fill(cx, top - 3, cx + cw, top - 2, Theme.BORDER);
        for (var child : children()) {
            if (child instanceof Drawable d && !(child instanceof ClickableWidget w && rowWidgets.contains(w))) {
                d.render(c, mx, my, delta);
            }
        }
        boolean over = my >= top && my < bottom;
        renderRows(c, over ? mx : -1000, over ? my : -1000, delta);
        if (contentH > bottom - top) {
            int view = bottom - top;
            int thumb = Math.max(14, view * view / contentH);
            int ty = top + (view - thumb) * scroll / Math.max(1, contentH - view);
            Theme.round(c, cx + cw + 5, ty, 3, thumb, 1, dragBar ? Theme.ACCENT : Theme.BORDER_STRONG);
        }
        Backup.Message m = Backup.message();
        if (m != null && tab == Tab.BACKUP) {
            c.drawText(textRenderer, textRenderer.trimToWidth(m.text(), cw - 100), cx, py + ph - 21,
                    m.error() ? Theme.DANGER : Theme.SUCCESS, false);
        }
        if (pending != null) {
            renderPending(c, pending, mouseX, mouseY);
        }
    }

    private void renderRows(DrawContext c, int mx, int my, float delta) {
        for (Row r : rows) {
            int y = top + r.y - scroll;
            if (y + r.h <= top || y >= bottom) {
                continue;
            }
            // Only the rows cut by an edge are clipped: hovering does not work inside a clip in a scaled screen.
            boolean cut = y < top || y + r.h > bottom;
            if (cut) {
                Theme.scissor(c, cx - 2, top, cx + cw + 2, bottom);
            }
            if (r.head) {
                c.drawText(textRenderer, r.title, cx, y + 6, Theme.ACCENT, false);
            } else {
                c.drawText(textRenderer, textRenderer.trimToWidth(r.title, cw), cx, y + 5, Theme.TEXT, false);
                int ly = y + 16;
                for (OrderedText l : r.lines) {
                    c.drawText(textRenderer, l, cx, ly, Theme.MUTED, false);
                    ly += 9;
                }
                c.fill(cx, y + r.h - 1, cx + cw, y + r.h, Theme.withAlpha(Theme.BORDER_STRONG, 0x28));
            }
            if (r.paint != null) {
                r.paint.paint(c, cx, y, mx, my);
            }
            for (Part p : r.parts) {
                p.w().render(c, mx, my, delta);
            }
            if (cut) {
                c.draw();
                c.disableScissor();
            }
        }
    }

    @Override
    public void close() {
        Backup.cancel();
        persist();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
