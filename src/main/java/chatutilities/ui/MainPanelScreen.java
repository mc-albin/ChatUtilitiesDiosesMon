package chatutilities.ui;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.commands.QuickCommand;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.ModConfig;
import chatutilities.hud.HudOverlay;
import chatutilities.ui.section.ChatSection;
import chatutilities.ui.section.PaySection;
import chatutilities.ui.section.Section;
import chatutilities.ui.section.TeleportSection;
import chatutilities.ui.widget.UiButton;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The panel: folder tabs on top, a borderless body with a header (icon, title, search, layout,
 * settings, close) and the active section, plus the section buttons and the quick commands.
 *
 * <p>The panel moves by holding the right mouse button on its header or folder tabs; each dock moves
 * the same way (or by its grip), a click on the grip turns it vertical or horizontal, and the
 * buttons of a dock are reordered by dragging them with the right button.
 *
 * <p>Two layouts, switched with the ⇄ button or in the settings:
 * <ul>
 *   <li>Lateral: the section dock and the quick command dock beside the panel, each on the side
 *   chosen in the settings; on the same side they stack, the sections on top. Never a grid: the buttons shrink a little and, when they still do not fit,
 *   the commands scroll with the mouse wheel or the small arrows.</li>
 *   <li>Horizontal: the quick commands in a dock above the panel and the sections in a strip
 *   inside its bottom.</li>
 * </ul>
 */
public class MainPanelScreen extends ScaledScreen {
    private static final int TAB_H = 18;
    private static final int HEADER = 22;
    private static final int BAR_W = 24;
    /** Size of the quick command buttons and the chat toggle, smaller than the section buttons. */
    private int QW = 20;
    /** First quick command shown when the lateral column scrolls; kept while the game runs. */
    private static int quickScroll;
    /** Length of the grip at the start of a dock (drag it to move the dock, click it to turn it). */
    private static final int GRIP = 7;
    /** Length of the turn button at the end of a dock (vertical or horizontal). */
    private static final int TURN = 10;
    /** Height of the section strip inside the bottom of the panel (horizontal layout). */
    private static final int STRIP = 26;
    private static final int BAR_GAP = 4;
    private static final int ROW_GAP = 4;
    private static final int HATCH_BTN = 14;
    /** Inner padding of a dock, the rounded plate that holds a group of buttons. */
    private static final int PAD = 4;
    private static final int DOCK_GAP = 6;

    private static ItemStack item(String namespace, String path, Item fallback) {
        Item item = Registries.ITEM.get(Identifier.of(namespace, path));
        return new ItemStack(item == Items.AIR ? fallback : item);
    }

    /** Icon of a quick command (also used by the quick menu). */
    public static ItemStack quickIcon(QuickCommand q) {
        return icon(q);
    }

    private static ItemStack icon(QuickCommand q) {
        return switch (q.id) {
            case "pokeheal" -> Art.of("curar_pokemon");
            case "feed" -> Art.of("comer");
            case "repair" -> Art.of("reparar_todo");
            case "afk" -> Art.of("modo_afk");
            case "pc" -> Art.of("abrir_pc");
            case "guarderia" -> Art.of("guarderia");
            case "heal" -> Art.of("curarme");
            case "back" -> Art.of("volver_atras");
            case "bayas" -> Art.of("abrir_bayas");
            case "hatch" -> Art.of("eclosionar");
            case "gts" -> Art.of("abrir_gts");
            case "pv" -> Art.of("mochila");
            case "enderchest" -> Art.of("cofre_ender");
            case "dexrewards" -> Art.of("recompensas_pokedex");
            case "crianza" -> Art.of("crianza");
            case "sit" -> Art.of("sentarse");
            case "tpaccept" -> Art.of("aceptar_tp");
            case "spawn" -> Art.of("ir_al_spawn");
            case "rtp:casas" -> Art.of("tp_casas");
            case "rtp:construcciones" -> Art.of("tp_construccion");
            case "rtp:explorar" -> Art.of("tp_explorar");
            case "clan" -> Art.of("menu_clan");
            case "gimnasios" -> Art.of("gimnasios");
            case "gymsalir" -> new ItemStack(Items.SPRUCE_DOOR);
            case "torresalir" -> new ItemStack(Items.IRON_DOOR);
            case "rey" -> Art.of("rey_de_la_pista");
            case "pvp" -> Art.of("pvp");
            case "tesoros" -> Art.of("tesoros");
            case "medallero" -> Art.of("medallero");
            case "kit" -> Art.of("kit_diario");
            case "kits" -> Art.of("kits");
            case "shop" -> Art.of("tienda");
            case "hat" -> Art.of("usar_de_sombrero");
            case "nv" -> net.minecraft.component.type.PotionContentsComponent.createStack(Items.POTION,
                    net.minecraft.potion.Potions.NIGHT_VISION);
            // Warps.
            case "warp:centro" -> new ItemStack(Items.BELL);
            case "warp:centropokemon" -> Art.of("curar_pokemon");
            case "warp:crianza" -> Art.of("crianza");
            case "warp:escuela" -> new ItemStack(Items.BOOKSHELF);
            case "warp:gimnasios" -> Art.of("gimnasios");
            case "warp:guarderia" -> Art.of("guarderia");
            case "warp:laboratorio" -> new ItemStack(Items.BREWING_STAND);
            case "warp:metro" -> new ItemStack(Items.MINECART);
            case "warp:tejados" -> new ItemStack(Items.BRICK_STAIRS);
            case "warp:tesoros" -> Art.of("tesoros");
            case "warp:torrebatalla" -> new ItemStack(Items.DIAMOND_SWORD);
            default -> Art.of("warp");
        };
    }

    /** Sections survive reopening so their state (typed text, selected player) is kept. */
    private static List<Section> sections;

    private final KeyBinding openKey;
    private final List<UiButton> sectionButtons = new ArrayList<>();
    private final List<UiButton> quickButtons = new ArrayList<>();
    private final List<QuickCommand> quickShown = new ArrayList<>();
    private final List<int[]> tabRects = new ArrayList<>();
    private Section current;
    private int px;
    private int py;
    private int pw;
    private int ph;
    private int bodyY;
    private boolean horizontal;
    private UiButton chatToggle;
    private UiButton updateButton;
    /** A plate holding a group of buttons: kind 0 the sections, 1 the quick commands. */
    private static final class Dock {
        int kind;
        int x;
        int y;
        int w;
        int h;
        boolean vertical;
        /** Button size and gap, the space before the first button and the button side across the dock. */
        int btn;
        int step;
        int lead;
        int cross;
        /** Scroll: first item shown, items shown, all items and the arrow length (0 when all fit). */
        int first;
        int shown;
        int total;
        int arrows;
        int[] grip;
        int[] turn;
        int[] prev;
        int[] next;
    }

    /** Section dock (lateral layout only) and quick command dock. */
    private Dock secDock;
    private Dock quickDock;
    /** Sections shown, in the player's order. */
    private List<Section> shown = new ArrayList<>();
    /** Slot buttons of /hatch, open under or beside the hatch button. */
    private UiButton hatchButton;
    private boolean hatchOpen;

    public MainPanelScreen(KeyBinding openKey) {
        super(Text.literal("ChatUtilities DiosesMon"));
        this.openKey = openKey;
        allSections();
        String last = ModConfig.get().lastSection;
        current = sections.stream().filter(s -> s.id().equals(last)).findFirst().orElse(sections.get(0));
        if (NewsTour.due()) {
            tour = new NewsTour(this);
        }
    }

    // ---- "what's new" walk ----

    private NewsTour tour;
    /** "New event" pop-up, once per event, when no walk is showing. */
    private chatutilities.ui.widget.EventShowcase showcase;
    private long showcaseCheck;

    private void openEvent(long id) {
        for (Section s : sections) {
            if (s instanceof chatutilities.ui.section.EventsSection ev) {
                ev.openEvent(id);
                if (current != ev) {
                    select(ev);
                } else {
                    clearAndInit();
                }
                return;
            }
        }
    }

    void tourDone() {
        tour = null;
    }

    /** Opens a section (and one of its tabs) for the walk. */
    void tourShow(String id, int tab) {
        sections.stream().filter(s -> s.id().equals(id) && shown.contains(s)).findFirst().ifPresent(this::select);
        if (tab >= 0 && current.id().equals(id) && current.selectedTab() != tab) {
            current.selectTab(tab);
        }
    }

    int[] tourHead() {
        return headRect();
    }

    int[] tourBody() {
        return new int[]{px, bodyY, pw, py + ph - bodyY};
    }

    int[] tourSectionButton(String id) {
        for (int i = 0; i < shown.size() && i < sectionButtons.size(); i++) {
            if (shown.get(i).id().equals(id)) {
                UiButton b = sectionButtons.get(i);
                return new int[]{b.getX(), b.getY(), b.getWidth(), b.getHeight()};
            }
        }
        return tourBody();
    }

    int[] tourTab(int index) {
        for (int[] r : tabRects) {
            if (r[2] == index) {
                return new int[]{r[0], py, r[1], bodyY - py};
            }
        }
        return tourBody();
    }

    /**
     * Panel opened with the key: straight to TP while a TP notice is on screen, then to the Raids
     * tab while a raid invitation is open, then to the conversation with unread private messages
     * (even after its notice is gone), otherwise the last section.
     */
    /** Panel opened straight on one section and tab (keys for Homes and clan Homes). */
    public static MainPanelScreen openSection(String id, int tab) {
        MainPanelScreen s = new MainPanelScreen(null);
        sections.stream().filter(x -> x.id().equals(id)).findFirst().ifPresent(x -> s.current = x);
        s.pendingTab = tab;
        return s;
    }

    /** Tab to select once the panel is laid out; -1 for none. */
    private int pendingTab = -1;

    public static MainPanelScreen openFromKey(KeyBinding key) {
        MainPanelScreen s = new MainPanelScreen(key);
        long now = System.currentTimeMillis();
        long window = ModConfig.get().notificationSeconds * 1000L;
        ChatSection chat = null;
        for (Section sec : sections) {
            if (sec instanceof ChatSection c) {
                chat = c;
            }
        }
        if (!ChatUtilitiesCore.TELEPORTS.pending().isEmpty() && now - ChatUtilitiesCore.lastTpNotice < window + 3000L) {
            s.current = sections.stream().filter(x -> x.id().equals("tp")).findFirst().orElse(s.current);
        } else if (chat != null && now - chatutilities.core.friends.FriendsService.raidFriendAt() < window + 4_000L
                && chatutilities.core.raids.RaidParty.invite() == null) {
            chat.openRaidRoom();
            s.current = chat;
            chatutilities.core.friends.FriendsService.raidFriendSeen();
        } else if (chat != null && (chatutilities.core.raids.RaidParty.invite() != null
                || chatutilities.core.raids.RaidParty.hasRecentFriendRequest(now))) {
            chat.openRaids();
            s.current = chat;
        } else if (now - chatutilities.core.friends.FriendsService.lastIncomingAt() < 30_000L) {
            // A friend request or a "new PC" alert just arrived.
            s.current = sections.stream().filter(x -> x.id().equals("amigos")).findFirst().orElse(s.current);
        } else if (chat != null && ChatUtilitiesCore.LOG.unreadPrivate() > 0) {
            String peer = null;
            ChatEntry last = ChatUtilitiesCore.lastMessageNotice;
            if (last != null && ChatUtilitiesCore.LOG.unreadPrivate(last.peer()) > 0) {
                peer = last.peer();
            } else {
                for (String p : ChatUtilitiesCore.LOG.peers()) {
                    if (ChatUtilitiesCore.LOG.unreadPrivate(p) > 0) {
                        peer = p;
                        break;
                    }
                }
            }
            if (peer != null) {
                chat.openPrivate(peer);
                s.current = chat;
            }
        }
        return s;
    }

    /** Registry of panel pages. New tools only need to be added here. */
    private static List<Section> createSections() {
        return List.of(new ChatSection(), new TeleportSection(), new PaySection(),
                new chatutilities.ui.section.FriendsSection(), new chatutilities.ui.section.StatsSection(),
                new chatutilities.ui.section.HomesSection(), new chatutilities.ui.section.ProtectionsSection(),
                new chatutilities.ui.section.TradeSection(), new chatutilities.ui.section.EventsSection());
    }

    public <T extends Element & Drawable & Selectable> T addChild(T widget) {
        return addDrawableChild(widget);
    }

    /** Rebuilds the widgets (used by sections that switch their own sub-views). */
    public void relayout() {
        clearAndInit();
    }

    public void select(Section section) {
        if (section == current) {
            return;
        }
        current.nameMenu().close();
        current = section;
        ModConfig.get().lastSection = section.id();
        ModConfig.save();
        clearAndInit();
        current.onShow();
    }

    /** Opens the chat section on a private conversation (used by Raids, TP and the name menu). */
    public void openPrivate(String name) {
        for (Section s : sections) {
            if (s instanceof ChatSection chat) {
                chat.openPrivate(name);
                if (current != chat) {
                    select(chat);
                } else {
                    clearAndInit();
                }
                return;
            }
        }
    }

    /** Opens Pagos with this player already in the name field (used by the name menu). */
    public void openPay(String name) {
        for (Section s : sections) {
            if (s instanceof PaySection pay) {
                pay.prefill(name);
                if (current != pay) {
                    select(pay);
                } else {
                    clearAndInit();
                }
                return;
            }
        }
    }

    // ---------- layout ----------

    /** Sections in the player's order, without the ones turned off (never empty). */
    public static List<Section> shownSections() {
        List<Section> all = allSections();
        ModConfig cfg = ModConfig.get();
        List<Section> out = new ArrayList<>();
        for (Section s : all) {
            if (!cfg.sectionOff.contains(s.id())) {
                out.add(s);
            }
        }
        if (out.isEmpty()) {
            out.addAll(all);
        }
        out.sort(java.util.Comparator.comparingInt(s -> rank(cfg.sectionOrder, s.id(), all.indexOf(s))));
        return out;
    }

    /** Every section, in the default order. */
    public static List<Section> allSections() {
        if (sections == null) {
            sections = createSections();
        }
        return sections;
    }

    /** Every quick command in the player's order (turned off and missing ones included). */
    public static List<QuickCommand> orderedQuick() {
        List<QuickCommand> out = QuickCommand.values();
        List<String> order = ModConfig.get().quickOrder;
        List<QuickCommand> usual = List.copyOf(out);
        out.sort(java.util.Comparator.comparingInt(q -> rank(order, q.id, usual.indexOf(q))));
        return out;
    }

    private static int rank(List<String> order, String id, int fallback) {
        int i = order.indexOf(id);
        return i >= 0 ? i : 1000 + fallback;
    }

    private UiButton quickButton(QuickCommand q, int x, int y) {
        UiButton b = new UiButton(x, y, QW, QW, "", UiButton.Style.NAV, () -> runQuick(q))
                .icon(icon(q)).tooltip(q == QuickCommand.HATCH ? "Abrir todos los huevos\nShift+clic: elegir un hueco" : q.label);
        if (q == QuickCommand.AFK) {
            // Red while AFK, green while active; the tooltip shows the AFK timer.
            b.tint(() -> ChatUtilitiesCore.afk ? Theme.DANGER : Theme.SUCCESS);
        }
        if (q == QuickCommand.HATCH) {
            hatchButton = b;
        }
        if (q == QuickCommand.TPACCEPT) {
            // The head of whoever asked; the tooltip says who.
            b.head(() -> {
                var r = PlayerActions.newestIncoming();
                return r == null ? null : r.nick();
            }).tint(() -> Theme.SUCCESS);
        }
        quickButtons.add(addDrawableChild(b));
        quickShown.add(q);
        return b;
    }

    private void runQuick(QuickCommand q) {
        if (q == QuickCommand.HATCH && ServerCommands.takesArgument("hatch")) {
            // One click hatches every egg in the party; Shift+click chooses one party slot.
            if (hasShiftDown()) {
                hatchOpen = !hatchOpen;
                return;
            }
            hatchOpen = false;
            hatchAll();
            return;
        }
        hatchOpen = false;
        if (q == QuickCommand.TPACCEPT) {
            PlayerActions.acceptNewestTp((t, col) -> ChatUtilitiesCore.notice(ChatUtilitiesCore.QuickKind.INFO, t));
            clearAndInit();
            return;
        }
        ChatUtilitiesCore.quickRequested(q.command);
        ServerCommands.send(q.command);
    }

    /** Hatches every egg in the party and says how many (or that there are none). */
    public static void hatchAll() {
        if (chatutilities.core.breeding.Hatch.running()) {
            ChatUtilitiesCore.notice(ChatUtilitiesCore.QuickKind.HATCH, "Ya se están abriendo los huevos");
            return;
        }
        int n = chatutilities.core.breeding.Hatch.hatchAll();
        ChatUtilitiesCore.notice(ChatUtilitiesCore.QuickKind.HATCH, n == 0 ? "No llevas huevos en el equipo"
                : n == 1 ? "Abriendo 1 huevo" : "Abriendo " + n + " huevos");
    }

    private UiButton chatToggleButton(int x, int y) {
        // Minecraft's own chat on the HUD: green = visible, red = hidden (T still opens it).
        return addDrawableChild(new UiButton(x, y, QW, QW, "", UiButton.Style.NAV, () -> {
            ModConfig cfg = ModConfig.get();
            cfg.hideVanillaChat = !cfg.hideVanillaChat;
            ModConfig.save();
        }).icon(Art.of("chat")).tint(() -> ModConfig.get().hideVanillaChat ? Theme.DANGER : Theme.SUCCESS));
    }

    @Override
    protected void initScaled() {
        ModConfig cfg = ModConfig.get();
        horizontal = cfg.panelLayout == 1;
        int size = cfg.panelSize;
        int maxW = size == 0 ? 440 : size == 2 ? 620 : 520;
        int maxH = size == 0 ? 250 : size == 2 ? 360 : 300;
        if (cfg.panelW > 0 && cfg.panelH > 0) {
            // Size dragged from the panel's corner.
            maxW = cfg.panelW;
            maxH = cfg.panelH;
        }
        // Never smaller than what the open section needs (the window still limits it).
        maxW = Math.max(maxW, current.minBodyW() + 16);
        maxH = Math.max(maxH, current.minBodyH() + TAB_H + HEADER + 12 + STRIP);
        sectionButtons.clear();
        quickButtons.clear();
        quickShown.clear();
        hatchButton = null;
        chatToggle = null;
        secDock = null;
        quickDock = null;
        shown = shownSections();
        if (!shown.contains(current)) {
            current = shown.get(0);
        }
        List<QuickCommand> quick = new ArrayList<>();
        for (QuickCommand q : orderedQuick()) {
            if (q.shown()) {
                quick.add(q);
            }
        }
        if (horizontal) {
            layoutHorizontal(quick, maxW, maxH);
        } else {
            layoutLateral(quick, maxW, maxH);
        }
        if (hatchButton == null) {
            hatchOpen = false;
        }
        refreshQuick();

        int bx = px + pw - 22;
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "", UiButton.Style.NORMAL, this::close)
                .icon(Art.of("cerrar")).tooltip("Cerrar"));
        bx -= 20;
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "", UiButton.Style.NORMAL,
                () -> client.setScreen(new ConfigScreen(this, ConfigScreen.Tab.GENERAL)))
                .icon(Art.of("configuracion")).tooltip("Configuración"));
        bx -= 20;
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "", UiButton.Style.NORMAL, () -> {
            ModConfig c = ModConfig.get();
            c.panelLayout = c.panelLayout == 1 ? 0 : 1;
            ModConfig.save();
            clearAndInit();
        }).icon(Art.of(horizontal ? "diseno_horizontal" : "diseno_lateral")).tooltip(horizontal ? "Diseño horizontal\nClic: pasar al diseño lateral"
                : "Diseño lateral\nClic: pasar al diseño horizontal"));
        bx -= 20;
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "", UiButton.Style.NORMAL, () -> {
            tour = new NewsTour(this);
            tour.begin();
        }).icon(Art.of("novedades")).tooltip("Novedades\nClic: ver otra vez lo nuevo de esta versi\u00f3n"));

        // Update available: an arrow outside the panel, just above the first tab (General), so it
        // does not sit in the middle of the header. With no room above the panel it stays in the header.
        updateButton = null;
        var us = chatutilities.core.update.Updater.state();
        if (us == chatutilities.core.update.Updater.State.AVAILABLE || us == chatutilities.core.update.Updater.State.DOWNLOADING
                || us == chatutilities.core.update.Updater.State.READY || us == chatutilities.core.update.Updater.State.ERROR) {
            int uw = 20;
            int ux = px + 4;
            int uy = py - 18;
            if (uy < 2 || horizontal) {
                // Horizontal layout: the quick dock sits above the panel, so the arrow stays in the header.
                ux = bx - 6 - 140 - 22 - uw;
                uy = bodyY + 3;
            }
            updateButton = addDrawableChild(new UiButton(ux, uy, uw, 16, "", UiButton.Style.ACCENT, () -> {
                var st = chatutilities.core.update.Updater.state();
                if (st == chatutilities.core.update.Updater.State.READY) {
                    updateCard = !updateCard;
                } else {
                    chatutilities.core.update.Updater.downloadAsync();
                }
            }));
            refreshUpdate();
        }
        current.setHeader(bodyY + 3, bx - 6);
        current.init(this, px + 8, bodyY + HEADER + 6, pw - 16, ph - TAB_H - HEADER - 12 - (horizontal ? STRIP : 0));
        if (pendingTab >= 0) {
            int t = pendingTab;
            pendingTab = -1;
            if (current.selectedTab() != t && t < current.tabs().size()) {
                current.selectTab(t);
            }
        }
    }

    /** Moves the panel by the player's offset, kept inside the screen; the offset is stored clamped. */
    private void applyPanelOffset(int minTop) {
        ModConfig cfg = ModConfig.get();
        int nx = Math.max(2, Math.min(width - pw - 2, px + cfg.panelDX));
        int ny = Math.max(minTop, Math.min(height - ph - 2, py + cfg.panelDY));
        cfg.panelDX += nx - (px + cfg.panelDX);
        cfg.panelDY += ny - (py + cfg.panelDY);
        px = nx;
        py = ny;
    }

    /**
     * Measures a dock of {@code n} buttons: a grip at the start, then the buttons in a row or a
     * column. Buttons shrink from {@code btn} to {@code minBtn} and then scroll with arrows when
     * the dock would be longer than {@code limit}.
     */
    private Dock measure(int kind, int n, int btn, int minBtn, boolean vertical, int limit, int scrollFirst) {
        Dock d = new Dock();
        d.kind = kind;
        d.vertical = vertical;
        d.total = n;
        int step = kind == 0 ? 3 : 2;
        int lead = PAD + GRIP + 2;
        while (btn > minBtn && lead + n * btn + (n - 1) * step + PAD + TURN > limit) {
            btn -= 2;
            step = 1;
        }
        d.btn = btn;
        d.step = step;
        d.first = 0;
        d.shown = n;
        int arrows = 0;
        if (lead + n * btn + (n - 1) * step + PAD + TURN > limit) {
            arrows = 10;
            d.shown = Math.max(1, (limit - lead - PAD - TURN - 2 * arrows + step) / (btn + step));
            d.first = Math.max(0, Math.min(scrollFirst, n - d.shown));
        }
        d.arrows = arrows;
        d.lead = lead;
        d.cross = kind == 0 || vertical ? BAR_W : btn;
        int main = lead + arrows + d.shown * btn + (d.shown - 1) * step + arrows + TURN + PAD;
        int cross = 2 * PAD + d.cross;
        d.w = vertical ? cross : main;
        d.h = vertical ? main : cross;
        return d;
    }

    /** Places a measured dock at its default spot plus the player's offset, inside the screen. */
    private void place(Dock d, int baseX, int baseY) {
        ModConfig cfg = ModConfig.get();
        int dx = d.kind == 0 ? cfg.secDX : cfg.quickDX;
        int dy = d.kind == 0 ? cfg.secDY : cfg.quickDY;
        int nx = Math.max(2, Math.min(width - d.w - 2, baseX + dx));
        int ny = Math.max(2, Math.min(height - d.h - 2, baseY + dy));
        if (d.kind == 0) {
            cfg.secDX = nx - baseX;
            cfg.secDY = ny - baseY;
        } else {
            cfg.quickDX = nx - baseX;
            cfg.quickDY = ny - baseY;
        }
        d.x = nx;
        d.y = ny;
        int mainEnd = (d.vertical ? d.h : d.w) - PAD - TURN;
        d.grip = d.vertical ? new int[]{d.x + PAD, d.y + PAD, d.cross, GRIP} : new int[]{d.x + PAD, d.y + PAD, GRIP, d.cross};
        int t = mainEnd + 1;
        d.turn = d.vertical ? new int[]{d.x + PAD, d.y + t, d.cross, TURN - 1} : new int[]{d.x + t, d.y + PAD, TURN - 1, d.cross};
        if (d.arrows > 0) {
            int a = d.lead;
            int b = mainEnd - 9;
            d.prev = d.vertical ? new int[]{d.x + PAD, d.y + a, d.cross, 9} : new int[]{d.x + a, d.y + PAD, 9, d.cross};
            d.next = d.vertical ? new int[]{d.x + PAD, d.y + b, d.cross, 9} : new int[]{d.x + b, d.y + PAD, 9, d.cross};
        }
    }

    /** Top-left corner of the k-th visible button of a dock. */
    private static int[] slot(Dock d, int k) {
        int main = d.lead + d.arrows + k * (d.btn + d.step);
        int cross = PAD + (d.cross - d.btn) / 2;
        return d.vertical ? new int[]{d.x + cross, d.y + main} : new int[]{d.x + main, d.y + cross};
    }

    /** Dock with the section buttons (lateral layout). */
    private void buildSectionDock(int baseX, int baseY, boolean vertical) {
        Dock d = measure(0, shown.size(), BAR_W, BAR_W, vertical, vertical ? height - 4 : width - 4, 0);
        place(d, baseX, baseY);
        for (int k = 0; k < d.shown; k++) {
            Section s = shown.get(k);
            int[] p = slot(d, k);
            sectionButtons.add(addDrawableChild(new UiButton(p[0], p[1], BAR_W, BAR_W, "", UiButton.Style.NAV,
                    () -> select(s)).icon(s.icon()).tooltip(s.title()).selected(s == current)));
        }
        secDock = d;
    }

    /** Dock with the quick commands and, last, the chat toggle. */
    private void buildQuickDock(List<QuickCommand> quick, Dock d, int baseX, int baseY) {
        place(d, baseX, baseY);
        QW = d.btn;
        quickScroll = d.first;
        for (int k = 0; k < d.shown; k++) {
            int i = d.first + k;
            int[] p = slot(d, k);
            if (i < quick.size()) {
                quickButton(quick.get(i), p[0], p[1]);
            } else {
                chatToggle = chatToggleButton(p[0], p[1]);
            }
        }
        quickDock = d;
    }

    /** The quick dock sits where the layout puts it, unless the player moved or turned it. */
    private static boolean quickAttached() {
        ModConfig cfg = ModConfig.get();
        return cfg.quickDX == 0 && cfg.quickDY == 0 && cfg.quickOrient == 0;
    }

    /**
     * Lateral layout: the section dock beside the panel and the quick command dock below it (same
     * side) or at the top of the other side, down to the bottom of the panel. Each dock can be moved
     * with the right mouse button and turned with its grip.
     */
    private void layoutLateral(List<QuickCommand> quick, int maxW, int maxH) {
        ModConfig cfg = ModConfig.get();
        boolean secRight = cfg.panelSide == 1;
        boolean quickRight = cfg.quickSide == 1;
        boolean sameSide = secRight == quickRight;
        ph = Math.min(height - 16, maxH);
        int dockW = 2 * PAD + BAR_W;
        int sideW = dockW + BAR_GAP;
        boolean anyLeft = !secRight || !quickRight;
        boolean anyRight = secRight || quickRight;
        int extra = (anyLeft ? sideW : 0) + (anyRight ? sideW : 0);
        pw = Math.min(width - 16 - extra, maxW);
        int start = (width - pw - extra) / 2;
        px = start + (anyLeft ? sideW : 0);
        py = (height - ph) / 2;
        applyPanelOffset(2);
        bodyY = py + TAB_H;
        int leftX = px - sideW;
        int rightX = px + pw + BAR_GAP;
        buildSectionDock(secRight ? rightX : leftX, py, cfg.secOrient != 2);
        boolean vertical = cfg.quickOrient != 2;
        int qy = sameSide ? py + secDock.h + DOCK_GAP : py;
        int limit = !quickAttached() ? (vertical ? height - 4 : width - 4) : py + ph - qy;
        Dock d = measure(1, quick.size() + 1, 20, 16, vertical, limit, quickScroll);
        buildQuickDock(quick, d, quickRight ? rightX : leftX, qy);
    }

    /** Quick commands in a dock above the panel, the sections in a strip inside its bottom. */
    private void layoutHorizontal(List<QuickCommand> quick, int maxW, int maxH) {
        ModConfig cfg = ModConfig.get();
        int step = 3;
        int rowH = 20 + 2 * PAD;
        pw = Math.min(width - 16, maxW);
        ph = Math.min(height - 16 - rowH - DOCK_GAP, maxH);
        px = (width - pw) / 2;
        py = (height - ph - rowH - DOCK_GAP) / 2 + rowH + DOCK_GAP;
        applyPanelOffset(2);
        bodyY = py + TAB_H;
        boolean vertical = cfg.quickOrient == 1;
        int limit = !quickAttached() ? (vertical ? height - 4 : width - 4) : pw;
        Dock d = measure(1, quick.size() + 1, 20, 16, vertical, limit, quickScroll);
        int baseX = vertical ? px + pw + BAR_GAP : px + pw - d.w;
        int baseY = vertical ? py : py - rowH - DOCK_GAP;
        buildQuickDock(quick, d, baseX, baseY);
        // Section strip across the bottom of the panel: each button as wide as its icon and name
        // need, the spare room shared out; when the names do not fit, icons only (name on hover).
        int n = shown.size();
        int sy = py + ph - STRIP + 2;
        int inner = pw - 12;
        int[] need = new int[n];
        int sum = (n - 1) * step;
        for (int i = 0; i < n; i++) {
            need[i] = 20 + textRenderer.getWidth(shown.get(i).tabLabel()) + 12;
            sum += need[i];
        }
        boolean names = sum <= inner;
        int spare = names ? (inner - sum) / n : 0;
        int iconW = (inner - (n - 1) * step) / n;
        int sx = px + 6;
        for (int i = 0; i < n; i++) {
            Section s = shown.get(i);
            int w = i == n - 1 ? px + 6 + inner - sx : names ? need[i] + spare : iconW;
            UiButton b = new UiButton(sx, sy, w, STRIP - 6, names ? s.tabLabel() : "", UiButton.Style.NAV,
                    () -> select(s)).icon(s.icon()).selected(s == current);
            if (!names) {
                b.tooltip(s.title());
            }
            sectionButtons.add(addDrawableChild(b));
            sx += w + step;
        }
    }

    private static boolean inside(int[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    private static boolean inside(Dock d, double mx, double my) {
        return d != null && mx >= d.x && mx < d.x + d.w && my >= d.y && my < d.y + d.h;
    }

    private void scrollQuick(int delta) {
        quickScroll = Math.max(0, quickScroll + delta);
        hatchOpen = false;
        clearAndInit();
    }

    /** Label and state of the update button, following the download. */
    private void refreshUpdate() {
        if (updateButton == null) {
            return;
        }
        // Only an arrow; what it brings shows in the card under it (see drawUpdateCard).
        switch (chatutilities.core.update.Updater.state()) {
            case AVAILABLE -> {
                updateButton.setLabel("⬇");
                updateButton.setStyle(UiButton.Style.ACCENT);
                updateButton.active = true;
            }
            case DOWNLOADING -> {
                updateButton.setLabel((System.currentTimeMillis() / 300) % 2 == 0 ? "⬇" : "↓");
                updateButton.active = false;
            }
            case READY -> {
                updateButton.setLabel("✔");
                updateButton.setStyle(UiButton.Style.SUCCESS);
                updateButton.active = true;
                // The card opens by itself once when the download ends.
                if (!updateReadySeen) {
                    updateReadySeen = true;
                    updateCard = true;
                }
            }
            case ERROR -> {
                updateButton.setLabel("↻");
                updateButton.setStyle(UiButton.Style.DANGER);
                updateButton.active = true;
            }
            default -> updateButton.visible = false;
        }
    }

    private void refreshQuick() {
        refreshUpdate();
        if (chatToggle != null) {
            chatToggle.tooltip(ModConfig.get().hideVanillaChat
                    ? "Chat de Minecraft: oculto\nClic para mostrarlo"
                    : "Chat de Minecraft: visible\nClic para ocultarlo");
        }
        for (int i = 0; i < quickButtons.size(); i++) {
            QuickCommand q = quickShown.get(i);
            UiButton b = quickButtons.get(i);
            b.active = ServerCommands.usable(q.literal());
            if (q == QuickCommand.TPACCEPT) {
                var r = PlayerActions.newestIncoming();
                b.active = r != null;
                b.tooltip(r == null ? "Aceptar TP" : "Aceptar TP de " + r.nick() + "\n" + r.kind().label);
            }
            if (q == QuickCommand.AFK) {
                b.tooltip(ChatUtilitiesCore.afk ? "Estás AFK ahora · " + ChatUtilitiesCore.afkElapsed() : "No estás AFK");
            }
        }
    }

    // ---------- moving and reordering with the right mouse button ----------

    private static final int DRAG_PANEL = 1;
    private static final int DRAG_SEC_DOCK = 2;
    private static final int DRAG_QUICK_DOCK = 3;
    private static final int DRAG_QUICK_ITEM = 4;
    private static final int DRAG_SEC_ITEM = 5;
    private static final int DRAG_TAB = 6;
    private static final int DRAG_RESIZE = 7;
    /** Corner handle that resizes the panel. */
    private static final int GRAB = 10;

    private int[] resizeRect() {
        return new int[]{px + pw - GRAB, py + ph - GRAB, GRAB, GRAB};
    }

    /** Folder tab under the mouse (its index), or -1. */
    private int tabAt(double mx, double my) {
        if (my < py || my >= bodyY) {
            return -1;
        }
        for (int[] r : tabRects) {
            if (mx >= r[0] && mx < r[0] + r[1]) {
                return r[2];
            }
        }
        return -1;
    }

    /** Nearest folder tab along the row (for dropping a dragged tab). */
    private int nearestTab(double mx) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int[] r : tabRects) {
            double d = Math.abs(mx - (r[0] + r[1] / 2.0));
            if (d < bestD) {
                bestD = d;
                best = r[2];
            }
        }
        return best;
    }

    /**
     * Panel size while the corner is dragged: from 280 x 170 up to the whole screen. Past the screen's
     * edge the panel is moved back in when it is laid out again.
     */
    private int[] resized() {
        int nw = (int) Math.round(pw + dragX - dragSX);
        int nh = (int) Math.round(ph + dragY - dragSY);
        nw = Math.max(current.minBodyW() + 16, Math.min(width - 8, nw));
        nh = Math.max(current.minBodyH() + TAB_H + HEADER + 12 + STRIP, Math.min(height - 8, nh));
        return new int[]{nw, nh};
    }

    private int dragMode;
    private boolean dragGrip;
    private boolean dragMoved;
    private double dragSX;
    private double dragSY;
    private double dragX;
    private double dragY;
    /** Index of the dragged button in quickButtons or sectionButtons. */
    private int dragFrom;

    /**
     * Right button held on the header or the folder tabs moves the panel; on a dock (or its grip
     * with either button) moves the dock; on a button reorders it. A click on a grip without moving
     * turns the dock between vertical and horizontal.
     */
    private boolean beginDrag(double mx, double my, int button) {
        if (button != 0 && button != 1) {
            return false;
        }
        int mode = 0;
        boolean grip = false;
        int from = -1;
        for (Dock d : new Dock[]{secDock, quickDock}) {
            if (d != null && button == 0 && inside(d.turn, mx, my)) {
                // Own button to turn the dock; the grip only moves it.
                ModConfig cfg = ModConfig.get();
                int orient = d.vertical ? 2 : 1;
                if (d.kind == 0) {
                    cfg.secOrient = orient;
                } else {
                    cfg.quickOrient = orient;
                }
                ModConfig.save();
                clearAndInit();
                return true;
            }
        }
        if (button == 0 && inside(resizeRect(), mx, my)) {
            mode = DRAG_RESIZE;
        }
        if (mode == 0 && button == 1 && current.tabsMovable()) {
            int t = tabAt(mx, my);
            if (t >= 0) {
                mode = DRAG_TAB;
                from = t;
            }
        }
        for (Dock d : new Dock[]{secDock, quickDock}) {
            if (mode == 0 && d != null && inside(d.grip, mx, my)) {
                mode = d.kind == 0 ? DRAG_SEC_DOCK : DRAG_QUICK_DOCK;
                grip = true;
            }
        }
        if (mode == 0 && button == 1) {
            for (int i = 0; i < quickButtons.size() && mode == 0; i++) {
                if (quickButtons.get(i).isMouseOver(mx, my)) {
                    mode = DRAG_QUICK_ITEM;
                    from = i;
                }
            }
            for (int i = 0; i < sectionButtons.size() && mode == 0; i++) {
                if (sectionButtons.get(i).isMouseOver(mx, my)) {
                    mode = DRAG_SEC_ITEM;
                    from = i;
                }
            }
            if (mode == 0 && inside(quickDock, mx, my) && !inside(quickDock.prev, mx, my) && !inside(quickDock.next, mx, my)) {
                mode = DRAG_QUICK_DOCK;
            } else if (mode == 0 && inside(secDock, mx, my)) {
                mode = DRAG_SEC_DOCK;
            } else if (mode == 0 && mx >= px && mx < px + pw && my >= py && my < bodyY + HEADER) {
                mode = DRAG_PANEL;
            }
        }
        if (mode == 0) {
            return false;
        }
        current.nameMenu().close();
        hatchOpen = false;
        dragMode = mode;
        dragGrip = grip;
        dragFrom = from;
        dragMoved = false;
        dragSX = dragX = mx;
        dragSY = dragY = my;
        return true;
    }

    @Override
    protected boolean mouseDraggedScaled(double mx, double my, int button, double dx, double dy) {
        if (creatorPress) {
            creatorMX = mx;
            creatorMY = my;
            if (Math.abs(mx - creatorSX) + Math.abs(my - creatorSY) > 3) {
                creatorDrag = true;
            }
            return true;
        }
        if (headPress) {
            headMX = mx;
            headMY = my;
            if (Math.abs(mx - headSX) + Math.abs(my - headSY) > 3) {
                headDrag = true;
            }
            return true;
        }
        if (dragMode != 0) {
            dragX = mx;
            dragY = my;
            if (Math.abs(mx - dragSX) + Math.abs(my - dragSY) > 3) {
                dragMoved = true;
            }
            return true;
        }
        if (current.mouseDragged(mx, my, button)) {
            return true;
        }
        return super.mouseDraggedScaled(mx, my, button, dx, dy);
    }

    @Override
    protected boolean mouseReleasedScaled(double mx, double my, int button) {
        if (creatorPress) {
            creatorPress = false;
            if (creatorDrag) {
                int[] sp = snapHead(mx, my);
                creatorDrag = false;
                chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
                cfg.creatorSide = sp[0];
                cfg.creatorPos = sp[1];
                chatutilities.core.config.ModConfig.save();
            } else {
                net.minecraft.util.Util.getOperatingSystem().open(chatutilities.core.live.Twitch.URL);
            }
            return true;
        }
        if (headPress) {
            headPress = false;
            if (headDrag) {
                int[] sp = snapHead(mx, my);
                headDrag = false;
                chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
                cfg.profileSide = sp[0];
                cfg.profilePos = sp[1];
                chatutilities.core.config.ModConfig.save();
            } else {
                client.setScreen(new ProfileScreen(this, chatutilities.core.ChatUtilitiesCore.self()));
            }
            return true;
        }
        if (dragMode == 0) {
            if (current.mouseReleased(mx, my, button)) {
                return true;
            }
            return super.mouseReleasedScaled(mx, my, button);
        }
        dragX = mx;
        dragY = my;
        int[] mv = snappedMove();
        int mode = dragMode;
        dragMode = 0;
        guideX = -1;
        guideY = -1;
        ModConfig cfg = ModConfig.get();
        int dx = mv[0];
        int dy = mv[1];
        boolean changed = false;
        switch (mode) {
            case DRAG_PANEL -> {
                if (dragMoved) {
                    cfg.panelDX += dx;
                    cfg.panelDY += dy;
                    changed = true;
                }
            }
            case DRAG_SEC_DOCK, DRAG_QUICK_DOCK -> {
                boolean sec = mode == DRAG_SEC_DOCK;
                Dock d = sec ? secDock : quickDock;
                if (dragMoved) {
                    if (sec) {
                        cfg.secDX += dx;
                        cfg.secDY += dy;
                    } else {
                        cfg.quickDX += dx;
                        cfg.quickDY += dy;
                    }
                    changed = true;
                }
            }
            case DRAG_RESIZE -> {
                if (dragMoved) {
                    int[] sz = resized();
                    cfg.panelW = sz[0];
                    cfg.panelH = sz[1];
                    changed = true;
                }
            }
            case DRAG_TAB -> {
                int to = nearestTab(mx);
                if (dragMoved && to >= 0) {
                    changed = current.moveTab(dragFrom, to);
                } else if (!dragMoved && dragFrom >= 0) {
                    current.selectTab(dragFrom);
                }
            }
            case DRAG_QUICK_ITEM -> changed = dragMoved && reorderQuick(dragFrom, nearest(quickButtons, mx, my));
            case DRAG_SEC_ITEM -> changed = dragMoved && reorderSections(dragFrom, nearest(sectionButtons, mx, my));
            default -> {
            }
        }
        if (changed) {
            ModConfig.save();
            clearAndInit();
        }
        return true;
    }

    /** Button closest to the mouse, or -1 when the mouse is far from all of them. */
    private static int nearest(List<UiButton> buttons, double mx, double my) {
        int best = -1;
        double bestD = 30 * 30;
        for (int i = 0; i < buttons.size(); i++) {
            UiButton b = buttons.get(i);
            double cx = b.getX() + b.getWidth() / 2.0;
            double cy = b.getY() + b.getHeight() / 2.0;
            double ex = Math.max(0, Math.abs(mx - cx) - b.getWidth() / 2.0);
            double ey = Math.max(0, Math.abs(my - cy) - b.getHeight() / 2.0);
            double d = ex * ex + ey * ey;
            if (d < bestD || d == 0 && best < 0) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** Moves an id in front of (or after, when moving forward) another one in a full order list. */
    private static List<String> move(List<String> ids, String from, String to) {
        List<String> out = new ArrayList<>(ids);
        int a = out.indexOf(from);
        int b = out.indexOf(to);
        if (a < 0 || b < 0 || a == b) {
            return null;
        }
        out.remove(a);
        b = out.indexOf(to);
        out.add(a < b + 1 ? b + 1 : b, from);
        return out;
    }

    private boolean reorderQuick(int from, int to) {
        if (from < 0 || to < 0 || from >= quickShown.size() || to >= quickShown.size()) {
            return false;
        }
        List<String> ids = new ArrayList<>();
        for (QuickCommand q : orderedQuick()) {
            ids.add(q.id);
        }
        List<String> out = move(ids, quickShown.get(from).id, quickShown.get(to).id);
        if (out == null) {
            return false;
        }
        ModConfig.get().quickOrder = out;
        return true;
    }

    private boolean reorderSections(int from, int to) {
        if (from < 0 || to < 0 || from >= shown.size() || to >= shown.size()) {
            return false;
        }
        List<String> ids = new ArrayList<>();
        List<Section> all = new ArrayList<>(allSections());
        ModConfig cfg = ModConfig.get();
        all.sort(java.util.Comparator.comparingInt(s -> rank(cfg.sectionOrder, s.id(), allSections().indexOf(s))));
        for (Section s : all) {
            ids.add(s.id());
        }
        List<String> out = move(ids, shown.get(from).id(), shown.get(to).id());
        if (out == null) {
            return false;
        }
        cfg.sectionOrder = out;
        return true;
    }

    private static final int SNAP_GRID = 10;
    private static final int SNAP_NEAR = 6;
    private int guideX = -1;
    private int guideY = -1;

    /** The box being dragged ({x, y, w, h}) before the move, or null for buttons. */
    private int[] dragBox() {
        return switch (dragMode) {
            case DRAG_PANEL -> new int[]{px, py, pw, ph};
            case DRAG_SEC_DOCK -> secDock == null ? null : new int[]{secDock.x, secDock.y, secDock.w, secDock.h};
            case DRAG_QUICK_DOCK -> quickDock == null ? null : new int[]{quickDock.x, quickDock.y, quickDock.w, quickDock.h};
            default -> null;
        };
    }

    /**
     * Move of the dragged panel or dock after snapping: to the screen center and edges, to the
     * edges of the other boxes (or right next to them), otherwise to a 10 px grid. Shift: free.
     */
    private int[] snappedMove() {
        int dx = (int) Math.round(dragX - dragSX);
        int dy = (int) Math.round(dragY - dragSY);
        guideX = -1;
        guideY = -1;
        int[] b = dragBox();
        if (b == null || hasShiftDown()) {
            return new int[]{dx, dy};
        }
        List<int[]> others = new ArrayList<>();
        if (dragMode != DRAG_PANEL) {
            others.add(new int[]{px, py, pw, ph});
        }
        if (dragMode != DRAG_SEC_DOCK && secDock != null) {
            others.add(new int[]{secDock.x, secDock.y, secDock.w, secDock.h});
        }
        if (dragMode != DRAG_QUICK_DOCK && quickDock != null) {
            others.add(new int[]{quickDock.x, quickDock.y, quickDock.w, quickDock.h});
        }
        int[] sx = snapAxis(b[0] + dx, b[2], width, others, true);
        int[] sy = snapAxis(b[1] + dy, b[3], height, others, false);
        guideX = sx[1];
        guideY = sy[1];
        return new int[]{sx[0] - b[0], sy[0] - b[1]};
    }

    /** {snapped start, guide line or -1} for one axis. */
    private static int[] snapAxis(int pos, int size, int screen, List<int[]> others, boolean xAxis) {
        List<int[]> t = new ArrayList<>();
        t.add(new int[]{2, 2});
        t.add(new int[]{screen - size - 2, screen - 2});
        t.add(new int[]{(screen - size) / 2, screen / 2});
        for (int[] o : others) {
            int os = xAxis ? o[0] : o[1];
            int ol = xAxis ? o[2] : o[3];
            t.add(new int[]{os, os});
            t.add(new int[]{os + ol - size, os + ol});
            t.add(new int[]{os + ol + BAR_GAP, os + ol});
            t.add(new int[]{os - size - BAR_GAP, os});
        }
        int best = SNAP_NEAR + 1;
        int[] out = {Math.round(pos / (float) SNAP_GRID) * SNAP_GRID, -1};
        for (int[] c : t) {
            int d = Math.abs(c[0] - pos);
            if (d < best) {
                best = d;
                out = new int[]{c[0], c[1]};
            }
        }
        return out;
    }

    /** Faint grid, brighter center lines and the guide hit, while a panel or dock is dragged. */
    private void renderGrid(DrawContext c) {
        int line = Theme.withAlpha(0xFFFFFF, 0x0E);
        for (int gx = 0; gx < width; gx += SNAP_GRID * 2) {
            c.fill(gx, 0, gx + 1, height, line);
        }
        for (int gy = 0; gy < height; gy += SNAP_GRID * 2) {
            c.fill(0, gy, width, gy + 1, line);
        }
        int mid = Theme.withAlpha(Theme.ACCENT, 0x40);
        c.fill(width / 2, 0, width / 2 + 1, height, mid);
        c.fill(0, height / 2, width, height / 2 + 1, mid);
        int hit = Theme.withAlpha(Theme.ACCENT, 0xD0);
        if (guideX >= 0) {
            c.fill(guideX, 0, guideX + 1, height, hit);
        }
        if (guideY >= 0) {
            c.fill(0, guideY, width, guideY + 1, hit);
        }
    }

    /** Outline where the panel or dock will go, or the dragged button under the mouse. */
    private void renderDrag(DrawContext c) {
        if (dragMode == 0 || !dragMoved) {
            return;
        }
        int[] mv = snappedMove();
        int dx = mv[0];
        int dy = mv[1];
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 500);
        if (dragBox() != null) {
            renderGrid(c);
        }
        int edge = Theme.withAlpha(Theme.ACCENT, 0xD0);
        switch (dragMode) {
            case DRAG_RESIZE -> {
                int[] sz = resized();
                Theme.outline(c, px, py, sz[0], sz[1], Theme.R_PANEL, edge);
                String t = sz[0] + " × " + sz[1];
                c.drawText(textRenderer, t, px + sz[0] - textRenderer.getWidth(t) - 6, py + sz[1] - 12, Theme.ACCENT, true);
            }
            case DRAG_TAB -> {
                int to = nearestTab(dragX);
                for (int[] r : tabRects) {
                    if (r[2] == to) {
                        Theme.outline(c, r[0] - 1, py - 1, r[1] + 2, TAB_H + 1, Theme.R_SMALL, edge);
                    }
                }
                String label = dragFrom >= 0 && dragFrom < current.tabs().size() ? current.tabs().get(dragFrom) : "";
                int lw = textRenderer.getWidth(label) + 12;
                Theme.box(c, (int) dragX - lw / 2, (int) dragY - 7, lw, 14, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0xE8), edge);
                c.drawText(textRenderer, label, (int) dragX - lw / 2 + 6, (int) dragY - 4, Theme.TEXT, false);
            }
            case DRAG_PANEL -> Theme.outline(c, px + dx, py + dy, pw, ph, Theme.R_PANEL, edge);
            case DRAG_SEC_DOCK, DRAG_QUICK_DOCK -> {
                Dock d = dragMode == DRAG_SEC_DOCK ? secDock : quickDock;
                if (d != null) {
                    Theme.outline(c, d.x + dx, d.y + dy, d.w, d.h, Theme.R_PANEL, edge);
                }
            }
            default -> {
                List<UiButton> list = dragMode == DRAG_QUICK_ITEM ? quickButtons : sectionButtons;
                int to = nearest(list, dragX, dragY);
                if (to >= 0) {
                    UiButton t = list.get(to);
                    Theme.outline(c, t.getX() - 1, t.getY() - 1, t.getWidth() + 2, t.getHeight() + 2, Theme.R_SMALL, edge);
                }
                ItemStack icon = dragMode == DRAG_QUICK_ITEM ? icon(quickShown.get(dragFrom)) : shown.get(dragFrom).icon();
                int ix = (int) dragX - 8;
                int iy = (int) dragY - 8;
                Theme.box(c, ix - 3, iy - 3, 22, 22, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, 0xE0), edge);
                Art.draw(c, icon, ix, iy);
            }
        }
        c.getMatrices().pop();
    }
    // ---------- rendering ----------

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0x30000000);
    }

    /** Slot buttons 1-6 of /hatch: {x, y} of the first one, the others follow to the right. */
    private int[] hatchOrigin() {
        int popW = 6 * (HATCH_BTN + 2);
        if (quickDock == null || !quickDock.vertical) {
            int x = Math.max(4, Math.min(width - popW - 4, hatchButton.getX()));
            int below = hatchButton.getY() + QW + PAD + 2;
            int y = below + HATCH_BTN + 4 < height ? below : hatchButton.getY() - PAD - 2 - HATCH_BTN;
            return new int[]{x, y};
        }
        int y = hatchButton.getY() + (QW - HATCH_BTN) / 2;
        if (quickDock.x + quickDock.w / 2 > width / 2) {
            return new int[]{quickDock.x - 6 - popW, y};
        }
        return new int[]{quickDock.x + quickDock.w + 6, y};
    }

    private void renderHatch(DrawContext c, int mouseX, int mouseY) {
        if (!hatchOpen || hatchButton == null) {
            return;
        }
        int[] o = hatchOrigin();
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 400);
        Theme.box(c, o[0] - 3, o[1] - 3, 6 * (HATCH_BTN + 2) + 4, HATCH_BTN + 6, Theme.R_SMALL,
                Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(Theme.ACCENT, 0xA0));
        for (int i = 0; i < 6; i++) {
            int x = o[0] + i * (HATCH_BTN + 2);
            boolean hover = mouseX >= x && mouseX < x + HATCH_BTN && mouseY >= o[1] && mouseY < o[1] + HATCH_BTN;
            Theme.box(c, x, o[1], HATCH_BTN, HATCH_BTN, Theme.R_SMALL, Theme.withAlpha(Theme.ACCENT, hover ? 0x60 : 0x22),
                    Theme.withAlpha(Theme.ACCENT, hover ? 0xCC : 0x70));
            String n = Integer.toString(i + 1);
            c.drawText(textRenderer, n, x + (HATCH_BTN - textRenderer.getWidth(n)) / 2 + 1, o[1] + 3,
                    hover ? Theme.BRIGHT : Theme.TEXT, false);
        }
        c.getMatrices().pop();
    }

    /** Christmas pixel art around the panel (see {@link Xmas}). */
    private void renderXmas(DrawContext c) {
        Xmas.batch(c, () -> drawXmas(c));
    }

    private void drawXmas(DrawContext c) {
        long now = System.currentTimeMillis();
        for (int[] t : tabRects) {
            Xmas.snow(c, t[0], py, t[1]);
        }
        for (Dock d : new Dock[]{secDock, quickDock}) {
            if (d != null) {
                Xmas.snow(c, d.x, d.y, d.w);
            }
        }
        // Lights along the top edge, right of the tabs, and under the panel's bottom edge.
        int tabsEnd = px + 6;
        for (int[] t : tabRects) {
            tabsEnd = Math.max(tabsEnd, t[0] + t[1] + 6);
        }
        if (px + pw - 18 - tabsEnd > 40) {
            Xmas.garland(c, tabsEnd, px + pw - 18, bodyY, false, now);
        }
        Xmas.holly(c, px + pw - 15, bodyY - 2);
        Xmas.garland(c, px + 8, px + pw - 8, py + ph, true, now);
        Xmas.flake(c, px - 3, py + ph - 4);
        Xmas.flake(c, px + pw - 4, py + ph - 4);
    }

    /** Plate of a dock with the grip: three small dots across its start. */
    private void renderDock(DrawContext c, Dock d, int body, int mouseX, int mouseY) {
        if (d == null) {
            return;
        }
        Theme.box(c, d.x, d.y, d.w, d.h, Theme.R_PANEL, body, Theme.BORDER);
        int[] g = d.grip;
        int color = inside(g, mouseX, mouseY) || dragMode != 0 && dragGrip ? Theme.ACCENT : Theme.FAINT;
        int cx = g[0] + g[2] / 2;
        int cy = g[1] + g[3] / 2;
        for (int k = -1; k <= 1; k++) {
            int ox = d.vertical ? cx - 1 + k * 4 : cx - 1;
            int oy = d.vertical ? cy - 1 : cy - 1 + k * 4;
            c.fill(ox, oy, ox + 2, oy + 2, color);
        }
        if (d.turn != null) {
            int[] r = d.turn;
            boolean on = inside(r, mouseX, mouseY);
            if (on) {
                Theme.round(c, r[0], r[1], r[2], r[3], 2, Theme.withAlpha(Theme.ACCENT, 0x30));
            }
            Icons.refresh(c, r[0] + (r[2] - Icons.REFRESH_SIZE) / 2, r[1] + (r[3] - Icons.REFRESH_SIZE) / 2,
                    on ? Theme.ACCENT : Theme.FAINT);
        }
        for (int[] r : new int[][]{d.prev, d.next}) {
            if (r != null) {
                boolean hover = inside(r, mouseX, mouseY);
                String a = d.vertical ? (r == d.prev ? "▲" : "▼") : (r == d.prev ? "◀" : "▶");
                c.drawText(textRenderer, a, r[0] + (r[2] - textRenderer.getWidth(a)) / 2 + 1, r[1] + (r[3] - 8) / 2,
                        hover ? Theme.ACCENT : Theme.DIM, false);
            }
        }
    }

    @Override
    protected void renderScaled(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBackground(c, mouseX, mouseY, delta);
        int body = Theme.panel();
        Theme.round(c, px, bodyY, pw, ph - TAB_H, Theme.R_PANEL, body);
        drawBookmark(c, mouseX, mouseY);
        renderTabs(c, mouseX, mouseY, body);
        // Header: icon, title, thin line below.
        Art.draw(c, current.icon(), px + 6, bodyY + 3);
        int titleX = px + 26;
        int titleMax = updateButton != null && updateButton.visible ? updateButton.getX() - titleX - 6 : pw / 2;
        String title = textRenderer.trimToWidth(current.header(), Math.max(20, titleMax));
        c.drawText(textRenderer, title, titleX, bodyY + 7, Theme.TEXT, false);
        String tag = current.headerTag();
        if (!tag.isEmpty()) {
            int tx = titleX + textRenderer.getWidth(title) + 6;
            int tw = textRenderer.getWidth(tag) + 8;
            Theme.box(c, tx, bodyY + 5, tw, 12, Theme.R_SMALL, Theme.withAlpha(Theme.WARN, 0x30), Theme.withAlpha(Theme.WARN, 0xB0));
            c.drawText(textRenderer, tag, tx + 4, bodyY + 7, Theme.WARN, false);
        }
        c.fill(px + 6, bodyY + HEADER, px + pw - 6, bodyY + HEADER + 1, Theme.BORDER);
        renderDock(c, secDock, body, mouseX, mouseY);
        renderDock(c, quickDock, body, mouseX, mouseY);
        if (Xmas.on()) {
            renderXmas(c);
        }
        if (horizontal) {
            int lineY = py + ph - STRIP - 2;
            c.fill(px + 6, lineY, px + pw - 6, lineY + 1, Theme.BORDER);
        } else if (secDock != null) {
            // Mark on the open section: a short accent bar on the outer edge of its dock.
            for (int i = 0; i < sectionButtons.size(); i++) {
                UiButton b = sectionButtons.get(i);
                if (shown.get(i) == current) {
                    if (secDock.vertical) {
                        Theme.round(c, b.getX() - PAD + 1, b.getY() + 5, 2, b.getHeight() - 10, 1, Theme.ACCENT);
                    } else {
                        Theme.round(c, b.getX() + 5, b.getY() - PAD + 1, b.getWidth() - 10, 2, 1, Theme.ACCENT);
                    }
                }
            }
        }
        current.render(c, mouseX, mouseY, delta);
        drawResizeGrip(c, mouseX, mouseY);
        for (Element e : children()) {
            if (e instanceof Drawable d) {
                d.render(c, mouseX, mouseY, delta);
            }
        }
        for (int i = 0; i < sectionButtons.size(); i++) {
            UiButton b = sectionButtons.get(i);
            Theme.badge(c, textRenderer, b.getX() + b.getWidth() + 2, b.getY() - 2, shown.get(i).badge(), Theme.ACCENT);
        }
        if (ChatUtilitiesCore.afk) {
            int afkIndex = quickShown.indexOf(QuickCommand.AFK);
            if (afkIndex >= 0) {
                // The AFK time in small letters across the bottom of the AFK button itself.
                UiButton afk = quickButtons.get(afkIndex);
                String t = ChatUtilitiesCore.afkElapsed();
                float f = 0.5f;
                int tw = Math.round(textRenderer.getWidth(t) * f);
                int bx = afk.getX() + (afk.getWidth() - tw) / 2;
                int by = afk.getY() + afk.getHeight() - 6;
                c.fill(afk.getX() + 1, by - 1, afk.getX() + afk.getWidth() - 1, afk.getY() + afk.getHeight() - 1,
                        Theme.withAlpha(Theme.BASE, 0xC0));
                c.getMatrices().push();
                c.getMatrices().translate(bx, by, 200);
                c.getMatrices().scale(f, f, 1f);
                c.drawText(textRenderer, t, 0, 0, Theme.DANGER_SOFT, false);
                c.getMatrices().pop();
            }
        }
        current.renderOverlay(c, mouseX, mouseY, delta);
        current.nameMenu().render(c, textRenderer, mouseX, mouseY);
        current.messageMenu().render(c, textRenderer, mouseX, mouseY);
        current.emojiPicker().render(c, textRenderer, mouseX, mouseY);
        current.gifPicker().render(c, textRenderer, mouseX, mouseY);
        renderHatch(c, mouseX, mouseY);
        renderDrag(c);
        drawUpdateCard(c, mouseX, mouseY);
        drawHeadTip(c, mouseX, mouseY);
        drawCreatorTip(c, mouseX, mouseY);
        if (tour != null) {
            tour.render(c, textRenderer, mouseX, mouseY, width, height);
        } else {
            long now = System.currentTimeMillis();
            if (showcase == null && now - showcaseCheck > 1000L) {
                showcaseCheck = now;
                showcase = chatutilities.ui.widget.EventShowcase.due(this::openEvent);
            }
            if (showcase != null) {
                showcase.render(c, textRenderer, mouseX, mouseY, width, height);
            }
        }
    }

    @Override
    protected void renderUnscaled(DrawContext c, int mouseX, int mouseY, float delta) {
        HudOverlay.renderQuick(c);
    }

    @Override
    protected int minWidth() {
        return 340;
    }

    @Override
    protected int minHeight() {
        return 230;
    }

    /** Three small diagonal dots in the bottom-right corner: drag them to resize the panel. */
    private void drawResizeGrip(DrawContext c, int mouseX, int mouseY) {
        int[] r = resizeRect();
        boolean on = inside(r, mouseX, mouseY) || dragMode == DRAG_RESIZE;
        int color = on ? Theme.ACCENT : Theme.withAlpha(Theme.FAINT, 0xB0);
        int bx = r[0] + r[2] - 3;
        int by = r[1] + r[3] - 3;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j <= i; j++) {
                c.fill(bx - i * 3 + j * 3 - 1, by - j * 3 - 1, bx - i * 3 + j * 3 + 1, by - j * 3 + 1, color);
            }
        }
        if (on && dragMode == 0) {
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 500);
            c.drawTooltip(textRenderer, List.of(Text.literal("Arrastra para cambiar el tamaño"),
                    Text.literal("Doble clic: tamaño normal").withColor(Theme.FAINT)), mouseX, mouseY);
            c.getMatrices().pop();
        }
    }

    private long gripClickAt;
    private static boolean updateCard;
    private static boolean updateReadySeen;

    /** The update's points, without Markdown marks, at most six. */
    private static List<String> updateNotes() {
        List<String> out = new ArrayList<>();
        String n = chatutilities.core.update.Updater.notes();
        if (n == null) {
            return out;
        }
        for (String l : n.split("\\r?\\n")) {
            String t = l.trim().replaceFirst("^[#*\\-•\\s]+", "").replace("**", "").trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
            if (out.size() >= 6) {
                break;
            }
        }
        return out;
    }

    /** Card under the update arrow: version, what to do and the notes. Shown on hover or when opened. */
    private void drawUpdateCard(DrawContext c, int mouseX, int mouseY) {
        if (updateButton == null || !updateButton.visible) {
            return;
        }
        boolean hover = updateButton.isMouseOver(mouseX, mouseY);
        var st = chatutilities.core.update.Updater.state();
        if (st == chatutilities.core.update.Updater.State.AVAILABLE && (System.currentTimeMillis() / 600) % 2 == 0) {
            // Blinking dot: something new.
            Theme.round(c, updateButton.getX() + updateButton.getWidth() - 5, updateButton.getY() + 1, 4, 4, 2, 0xFFFFD54F);
        }
        if (!hover && !updateCard) {
            return;
        }
        boolean ready = st == chatutilities.core.update.Updater.State.READY;
        boolean err = st == chatutilities.core.update.Updater.State.ERROR;
        int accent = ready ? Theme.SUCCESS : err ? Theme.DANGER : 0xFFFFD54F;
        int w = Math.min(190, width - 8);
        List<String> notes = updateNotes();
        List<List<net.minecraft.text.OrderedText>> wrapped = new ArrayList<>();
        int h = 34;
        for (String l : notes) {
            var lines = textRenderer.wrapLines(Text.literal(l), w - 22);
            wrapped.add(lines);
            h += lines.size() * 10 + 2;
        }
        if (!notes.isEmpty()) {
            h += 12;
        }
        int x = Math.max(4, Math.min(width - w - 4, updateButton.getX() + updateButton.getWidth() - w));
        int y = updateButton.getY() + updateButton.getHeight() + 3;
        if (y + h > height - 4) {
            y = Math.max(4, height - h - 4);
        }
        var m = c.getMatrices();
        m.push();
        m.translate(0, 0, 450);
        Theme.box(c, x, y, w, h, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(accent, 0xB0));
        c.fill(x + 3, y + 1, x + w - 3, y + 3, accent);
        String v = "v" + chatutilities.core.update.Updater.latestVersion();
        String title = switch (st) {
            case READY -> v + " descargada";
            case DOWNLOADING -> "Descargando " + v;
            case ERROR -> "No se pudo descargar";
            default -> "Nueva versión " + v;
        };
        c.drawText(textRenderer, textRenderer.trimToWidth(title, w - 16), x + 8, y + 8, Theme.BRIGHT, false);
        String sub = switch (st) {
            case READY -> "Se instala al cerrar el juego.";
            case DOWNLOADING -> "Un momento…";
            case ERROR -> "Pulsa la flecha para intentarlo otra vez.";
            default -> "Pulsa la flecha para descargarla. Tienes la " + chatutilities.core.update.Updater.currentVersion() + ".";
        };
        c.drawText(textRenderer, textRenderer.trimToWidth(sub, w - 16), x + 8, y + 20, ready ? Theme.SUCCESS : Theme.MUTED, false);
        int ty = y + 33;
        if (!notes.isEmpty()) {
            c.fill(x + 6, ty - 2, x + w - 6, ty - 1, Theme.BORDER);
            c.drawText(textRenderer, "Novedades", x + 8, ty + 2, Theme.DIM, false);
            ty += 13;
            for (var lines : wrapped) {
                Theme.round(c, x + 9, ty + 3, 3, 3, 1, accent);
                for (var line : lines) {
                    c.drawText(textRenderer, line, x + 16, ty, Theme.TEXT, false);
                    ty += 10;
                }
                ty += 2;
            }
        }
        m.pop();
    }

    /** Folder tabs of the current section, joined to the body when selected. */
    private void renderTabs(DrawContext c, int mouseX, int mouseY, int body) {
        tabRects.clear();
        List<String> tabs = current.tabs();
        int tx = px + 4;
        // When the tabs do not fit the panel, every label is cut to an equal share of the room.
        int natural = 0;
        for (int i = 0; i < tabs.size(); i++) {
            int b = current.tabBadge(i);
            natural += textRenderer.getWidth(tabs.get(i)) + 18 + 2
                    + (b > 0 ? Math.max(11, textRenderer.getWidth(b > 99 ? "99+" : Integer.toString(b)) + 6) + 4 : 0);
        }
        int roomW = pw - 8;
        int labelMax = natural <= roomW || tabs.isEmpty() ? Integer.MAX_VALUE : Math.max(14, roomW / tabs.size() - 20);
        int pad = natural <= roomW ? 18 : 10;
        for (int i = 0; i < tabs.size(); i++) {
            String label = tabs.get(i);
            int badge = current.tabBadge(i);
            String count = badge > 99 ? "99+" : Integer.toString(badge);
            int pillW = badge > 0 ? Math.max(11, textRenderer.getWidth(count) + 6) : 0;
            String text = textRenderer.getWidth(label) > labelMax ? textRenderer.trimToWidth(label, labelMax - 4) + "…" : label;
            int tw = textRenderer.getWidth(text) + pad + (badge > 0 ? pillW + 4 : 0);
            boolean sel = i == current.selectedTab();
            boolean hover = mouseX >= tx && mouseX < tx + tw && mouseY >= py && mouseY < bodyY;
            int fill = sel ? body : Theme.withAlpha(Theme.BASE, hover ? 0xC8 : 0x96);
            // Clip the bottom so the tab has rounded top corners and a flat base on the body.
            Theme.scissor(c, tx, py, tx + tw, bodyY);
            Theme.round(c, tx, py, tw, TAB_H + 8, Theme.R_CARD, fill);
            c.disableScissor();
            if (sel) {
                if (Xmas.on()) {
                    Xmas.candy(c, tx + 3, py + 1, tw - 6);
                } else {
                    c.fill(tx + 3, py, tx + tw - 3, py + 1, Theme.ACCENT);
                }
            }
            c.drawText(textRenderer, text, tx + pad / 2, py + 6, sel ? Theme.TEXT : hover ? Theme.MUTED : Theme.DIM, false);
            if (badge > 0) {
                // Pill after the label with the unread count.
                int bx = tx + pad / 2 + textRenderer.getWidth(text) + 4;
                Theme.round(c, bx, py + 4, pillW, 11, 5, Theme.ACCENT);
                c.drawText(textRenderer, count, bx + (pillW - textRenderer.getWidth(count)) / 2 + 1, py + 6,
                        Theme.ON_ACCENT, false);
            }
            tabRects.add(new int[]{tx, tw, i});
            tx += tw + 2;
        }
    }

    @Override
    public void tick() {
        if (updateButton == null
                && chatutilities.core.update.Updater.state() == chatutilities.core.update.Updater.State.AVAILABLE) {
            clearAndInit();
        }
        if (QuickCommand.TPACCEPT.shown() != quickShown.contains(QuickCommand.TPACCEPT)) {
            // A TP request arrived or ended: show or hide its accept button.
            clearAndInit();
            return;
        }
        refreshQuick();
        current.tick();
    }

    // ---------- input ----------

    /** Click on a /hatch slot: sends {@code /hatch N}. */
    private boolean hatchClicked(double mx, double my) {
        if (!hatchOpen || hatchButton == null) {
            return false;
        }
        int[] o = hatchOrigin();
        for (int i = 0; i < 6; i++) {
            int x = o[0] + i * (HATCH_BTN + 2);
            if (mx >= x && mx < x + HATCH_BTN && my >= o[1] && my < o[1] + HATCH_BTN) {
                hatchOpen = false;
                ServerCommands.send("hatch " + (i + 1));
                return true;
            }
        }
        boolean onButton = mx >= hatchButton.getX() && mx < hatchButton.getX() + QW
                && my >= hatchButton.getY() && my < hatchButton.getY() + QW;
        if (!onButton) {
            hatchOpen = false;
        }
        return false;
    }

    private static final int MARK = 26;

    /** Profile box being pressed / dragged along the panel edges. */
    private boolean headPress;
    private boolean headDrag;
    private double headSX;
    private double headSY;
    private double headMX;
    private double headMY;

    /** Your profile: a small framed box with your head, stuck to the panel's edge (drag it to move it). */
    private int[] headRect() {
        if (headDrag) {
            int[] sp = snapHead(headMX, headMY);
            return headAt(sp[0], sp[1]);
        }
        chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
        return headAt(cfg.profileSide, cfg.profilePos);
    }

    /**
     * Box joined to the outside of the panel's frame (not over it): on side 1 (left) or 2 (right)
     * at {@code pos} percent of its height, or 3 (below) at {@code pos} percent of its width.
     * Moves to the other side when it would leave the screen.
     */
    private int[] headAt(int side, int pos) {
        pos = Math.max(0, Math.min(100, pos));
        if (side != 2 && side != 3) {
            side = 1;
        }
        if (side == 1 && px < MARK) {
            side = 2;
        } else if (side == 2 && px + pw + MARK > width) {
            side = 1;
        } else if (side == 3 && py + ph + MARK > height) {
            side = 1;
        }
        int top = bodyY + 4;
        int along = side == 3 ? px + 6 + (pw - 12 - MARK) * pos / 100 : top + (py + ph - 4 - MARK - top) * pos / 100;
        return switch (side) {
            case 3 -> new int[]{along, py + ph, MARK, MARK};
            case 2 -> new int[]{px + pw, along, MARK, MARK};
            default -> new int[]{px - MARK, along, MARK, MARK};
        };
    }

    /** Nearest side of the frame to the mouse and the place along it: {side, pos}. */
    private int[] snapHead(double mx, double my) {
        double dBottom = my > py + ph ? my - (py + ph) : Double.MAX_VALUE;
        double dLeft = Math.abs(mx - px);
        double dRight = Math.abs(mx - (px + pw));
        int side = dBottom < Math.min(dLeft, dRight) ? 3 : dLeft <= dRight ? 1 : 2;
        int top = bodyY + 4;
        double pos = side == 3
                ? (mx - px - 6 - MARK / 2.0) * 100 / Math.max(1, pw - 12 - MARK)
                : (my - top - MARK / 2.0) * 100 / Math.max(1, py + ph - 4 - MARK - top);
        return new int[]{side, (int) Math.round(Math.max(0, Math.min(100, pos)))};
    }

    private void drawBookmark(DrawContext c, int mouseX, int mouseY) {
        int[] r = headRect();
        boolean hover = inside(r, mouseX, mouseY);
        // Outer frame like the panel, then an inner square around the head.
        Theme.box(c, r[0], r[1], r[2], r[3], Theme.R_SMALL, Theme.panel(),
                hover ? Theme.withAlpha(Theme.ACCENT, 0xDD) : Theme.BORDER_STRONG);
        Theme.box(c, r[0] + 3, r[1] + 3, r[2] - 6, r[3] - 6, Theme.R_SMALL, Theme.withAlpha(0, 0x70),
                hover ? Theme.withAlpha(Theme.ACCENT, 0x99) : Theme.BORDER);
        net.minecraft.client.gui.PlayerSkinDrawer.draw(c,
                chatutilities.core.players.PlayerHeads.get(chatutilities.core.ChatUtilitiesCore.self()), r[0] + 5, r[1] + 5, 16);
        if (Xmas.on()) {
            Xmas.batch(c, () -> Xmas.hat(c, r[0] + 5, r[1] + 5, 16));
        }
        headHover = hover && !headDrag;
        drawCreator(c, mouseX, mouseY);
    }

    // ---- creator's box: iAlbin73 on Twitch ----

    private static final int TWITCH = 0xFF9146FF;
    private boolean creatorHover;

    private boolean creatorPress;
    private boolean creatorDrag;
    private double creatorSX;
    private double creatorSY;
    private double creatorMX;
    private double creatorMY;

    /**
     * Its own place on the panel's frame once dragged (saved apart from the profile box);
     * until then next to the profile box: below it on the sides (above when there is no room), right of it below the panel.
     */
    private int[] creatorRect() {
        if (creatorDrag) {
            int[] sp = snapHead(creatorMX, creatorMY);
            return headAt(sp[0], sp[1]);
        }
        chatutilities.core.config.ModConfig cfg = chatutilities.core.config.ModConfig.get();
        if (cfg.creatorSide != 0) {
            return headAt(cfg.creatorSide, cfg.creatorPos);
        }
        int[] r = headRect();
        if (r[1] == py + ph) {
            int x = r[0] + MARK + 3 + MARK <= px + pw ? r[0] + MARK + 3 : r[0] - MARK - 3;
            return new int[]{x, r[1], MARK, MARK};
        }
        int y = r[1] + MARK + 3 + MARK <= py + ph ? r[1] + MARK + 3 : r[1] - MARK - 3;
        return new int[]{r[0], y, MARK, MARK};
    }

    private void drawCreator(DrawContext c, int mouseX, int mouseY) {
        if (headDrag && chatutilities.core.config.ModConfig.get().creatorSide == 0) {
            creatorHover = false;
            return;
        }
        int[] r = creatorRect();
        boolean hover = inside(r, mouseX, mouseY);
        boolean live = chatutilities.core.live.Twitch.live();
        long now = System.currentTimeMillis();
        Theme.box(c, r[0], r[1], r[2], r[3], Theme.R_SMALL, Theme.panel(),
                Theme.withAlpha(TWITCH, hover ? 0xFF : live ? 0xDD : 0x88));
        Theme.box(c, r[0] + 3, r[1] + 3, r[2] - 6, r[3] - 6, Theme.R_SMALL, Theme.withAlpha(0, 0x70),
                Theme.withAlpha(TWITCH, hover ? 0xAA : 0x55));
        net.minecraft.client.gui.PlayerSkinDrawer.draw(c,
                chatutilities.core.players.PlayerHeads.get(chatutilities.core.live.Twitch.NAME), r[0] + 5, r[1] + 5, 16);
        if (live) {
            // Live: a pixel dot on the corner that blinks twice every 3 seconds.
            long t = now % 3000L;
            boolean on = !(t >= 2300 && t < 2450) && !(t >= 2600 && t < 2750);
            int dx = r[0] + r[2] - 8;
            int dy = r[1] + 1;
            c.fill(dx - 1, dy - 1, dx + 6, dy + 6, 0xFF101215);
            c.fill(dx, dy, dx + 5, dy + 5, on ? 0xFFFF2A2A : 0xFF5A2A2E);
            if (on) {
                c.fill(dx + 1, dy + 1, dx + 2, dy + 2, 0xFFFFB0B0);
            }
        }
        creatorHover = hover && !creatorDrag;
    }

    private void drawCreatorTip(DrawContext c, int mouseX, int mouseY) {
        if (!creatorHover) {
            return;
        }
        boolean live = chatutilities.core.live.Twitch.live();
        var name = net.minecraft.text.Text.literal(chatutilities.core.live.Twitch.NAME)
                .setStyle(net.minecraft.text.Style.EMPTY.withBold(true).withColor(TWITCH & 0xFFFFFF));
        List<net.minecraft.text.Text> tip = List.of(
                net.minecraft.text.Text.literal("Creador del mod ").withColor(Theme.TEXT & 0xFFFFFF).append(name),
                live ? net.minecraft.text.Text.literal("\u25cf EN VIVO en Twitch")
                        .setStyle(net.minecraft.text.Style.EMPTY.withBold(true).withColor(0xFF4D4D))
                        : net.minecraft.text.Text.literal("\u25cf No est\u00e1 en vivo ahora").withColor(Theme.FAINT & 0xFFFFFF),
                net.minecraft.text.Text.literal("Clic para ir a su canal").withColor(TWITCH & 0xFFFFFF),
                net.minecraft.text.Text.literal("Arrastra para moverlo").withColor(Theme.FAINT & 0xFFFFFF));
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 500);
        c.drawTooltip(textRenderer, tip, mouseX, mouseY);
        c.getMatrices().pop();
    }

    private boolean headHover;

    /** Tooltip of the profile box, drawn last so nothing covers it. */
    private void drawHeadTip(DrawContext c, int mouseX, int mouseY) {
        if (headHover) {
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 500);
            c.drawTooltip(textRenderer, List.of(net.minecraft.text.Text.literal("Mi perfil"),
                    net.minecraft.text.Text.literal("Arrastra para moverlo").withColor(Theme.FAINT)), mouseX, mouseY);
            c.getMatrices().pop();
        }
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (tour != null) {
            tour.click(mx, my, button);
            return true;
        }
        if (showcase != null) {
            if (!showcase.click(mx, my, button)) {
                showcase = null;
                showcaseCheck = System.currentTimeMillis();
            }
            return true;
        }
        if (updateCard && (updateButton == null || !updateButton.isMouseOver(mx, my))) {
            updateCard = false;
        }
        if (current.nameMenu().mouseClicked(mx, my, button, current.menuHost())) {
            return true;
        }
        if (current.messageMenu().mouseClicked(mx, my, button, current::messageStatus)) {
            return true;
        }
        if (current.emojiPicker().mouseClicked(mx, my, button)) {
            return true;
        }
        if (current.gifPicker().mouseClicked(mx, my, button)) {
            return true;
        }
        if (button == 0 && inside(creatorRect(), mx, my)) {
            creatorPress = true;
            creatorDrag = false;
            creatorSX = creatorMX = mx;
            creatorSY = creatorMY = my;
            return true;
        }
        if (button == 0 && inside(headRect(), mx, my)) {
            headPress = true;
            headDrag = false;
            headSX = headMX = mx;
            headSY = headMY = my;
            return true;
        }
        if (hatchClicked(mx, my)) {
            return true;
        }
        if (quickDock != null && button == 0 && inside(quickDock.prev, mx, my)) {
            scrollQuick(-3);
            return true;
        }
        if (quickDock != null && button == 0 && inside(quickDock.next, mx, my)) {
            scrollQuick(3);
            return true;
        }
        if (button == 0 && inside(resizeRect(), mx, my)) {
            long now = System.currentTimeMillis();
            if (now - gripClickAt < 350L) {
                gripClickAt = 0;
                ModConfig cfg = ModConfig.get();
                cfg.panelW = 0;
                cfg.panelH = 0;
                ModConfig.save();
                clearAndInit();
                return true;
            }
            gripClickAt = now;
        }
        if (beginDrag(mx, my, button)) {
            return true;
        }
        if (current.overlayClicked(mx, my, button)) {
            return true;
        }
        if (my >= py && my < bodyY) {
            for (int[] r : tabRects) {
                if (mx >= r[0] && mx < r[0] + r[1]) {
                    current.nameMenu().close();
                    current.selectTab(r[2]);
                    return true;
                }
            }
        }
        if (super.mouseClickedScaled(mx, my, button)) {
            return true;
        }
        setFocused(null);
        return current.mouseClicked(mx, my, button);
    }

    @Override
    protected boolean mouseScrolledScaled(double mx, double my, double horizontalAmount, double vertical) {
        if (showcase != null) {
            return true;
        }
        if (quickDock != null && quickDock.arrows > 0 && inside(quickDock, mx, my)) {
            scrollQuick(-(int) Math.signum(vertical));
            return true;
        }
        if (current.emojiPicker().mouseScrolled(mx, my, vertical)) {
            return true;
        }
        if (current.gifPicker().mouseScrolled(mx, my, vertical)) {
            return true;
        }
        if (current.messageMenu().mouseScrolled(mx, my, vertical)) {
            return true;
        }
        return current.mouseScrolled(mx, my, vertical) || super.mouseScrolledScaled(mx, my, horizontalAmount, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tour != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                tour.escape();
            }
            return true;
        }
        if (showcase != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE && !showcase.next()) {
                showcase = null;
                showcaseCheck = System.currentTimeMillis();
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && dragMode != 0) {
            dragMode = 0;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && current.emojiPicker().isOpen()) {
            current.emojiPicker().close();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && current.gifPicker().isOpen()) {
            current.gifPicker().close();
            return true;
        }
        if (current.messageMenu().keyPressed(key, current::messageStatus)) {
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && current.messageMenu().isOpen()) {
            current.messageMenu().close();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (current.nameMenu().isOpen() || hatchOpen)) {
            current.nameMenu().close();
            hatchOpen = false;
            return true;
        }
        if (current.keyPressed(key, scan, modifiers)) {
            return true;
        }
        boolean typing = getFocused() instanceof TextFieldWidget;
        if (!typing && (openKey != null && openKey.matchesKey(key, scan)
                || chatutilities.fabric.ChatUtilitiesFabric.panelKeyPressed(key, scan))) {
            close();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        if (showcase != null) {
            return true;
        }
        if (current.messageMenu().charTyped(ch)) {
            return true;
        }
        return super.charTyped(ch, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
