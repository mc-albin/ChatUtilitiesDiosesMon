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
    /** Lateral scroll arrows {x, y, w, h}, or null when everything fits. */
    private int[] arrowUp;
    private int[] arrowDown;
    private boolean rightSide;
    /** Height of the section strip inside the bottom of the panel (horizontal layout). */
    private static final int STRIP = 26;
    private static final int BAR_GAP = 4;
    private static final int ROW_GAP = 4;
    private static final int HATCH_BTN = 14;
    /** Inner padding of a dock, the rounded plate that holds a group of buttons. */
    private static final int PAD = 4;
    private static final int DOCK_GAP = 6;
    private static final Identifier GEAR = Identifier.of(ChatUtilitiesCore.MOD_ID, "textures/gui/gear.png");

    private static ItemStack item(String namespace, String path, Item fallback) {
        Item item = Registries.ITEM.get(Identifier.of(namespace, path));
        return new ItemStack(item == Items.AIR ? fallback : item);
    }

    private static ItemStack icon(QuickCommand q) {
        return switch (q) {
            case POKEHEAL -> item("cobblemon", "healing_machine", Items.GLISTERING_MELON_SLICE);
            case FEED -> new ItemStack(Items.COOKED_BEEF);
            case REPAIR -> new ItemStack(Items.ANVIL);
            case AFK -> new ItemStack(Items.RED_BED);
            case PC -> item("cobblemon", "pc", Items.ENDER_CHEST);
            case GUARDERIA -> new ItemStack(Items.EGG);
            case HEAL -> new ItemStack(Items.GOLDEN_APPLE);
            case BACK -> new ItemStack(Items.RECOVERY_COMPASS);
            case BAYAS -> item("cobblemon", "oran_berry", Items.SWEET_BERRIES);
            case HATCH -> new ItemStack(Items.TURTLE_EGG);
            case GTS -> new ItemStack(Items.EMERALD);
            case PV -> new ItemStack(Items.BUNDLE);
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
    /** Docks {x, y, w, h} drawn behind the button groups. */
    private final List<int[]> docks = new ArrayList<>();
    /** Slot buttons of /hatch, open under or beside the hatch button. */
    private UiButton hatchButton;
    private boolean hatchOpen;

    public MainPanelScreen(KeyBinding openKey) {
        super(Text.literal("ChatUtilities DiosesMon"));
        this.openKey = openKey;
        if (sections == null) {
            sections = createSections();
        }
        String last = ModConfig.get().lastSection;
        current = sections.stream().filter(s -> s.id().equals(last)).findFirst().orElse(sections.get(0));
    }

    /**
     * Panel opened with the key: straight to TP while a TP notice is on screen, then to the Raids
     * tab while a raid invitation is open, then to the conversation with unread private messages
     * (even after its notice is gone), otherwise the last section.
     */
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
                new chatutilities.ui.section.FriendsSection(), new chatutilities.ui.section.StatsSection());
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

    private UiButton quickButton(QuickCommand q, int x, int y) {
        UiButton b = new UiButton(x, y, QW, QW, "", UiButton.Style.NAV, () -> runQuick(q))
                .icon(icon(q)).tooltip(q.label);
        if (q == QuickCommand.AFK) {
            // Red while AFK, green while active; the tooltip shows the AFK timer.
            b.tint(() -> ChatUtilitiesCore.afk ? Theme.DANGER : Theme.SUCCESS);
        }
        if (q == QuickCommand.HATCH) {
            hatchButton = b;
        }
        quickButtons.add(addDrawableChild(b));
        quickShown.add(q);
        return b;
    }

    private void runQuick(QuickCommand q) {
        if (q == QuickCommand.HATCH && ServerCommands.takesArgument("hatch")) {
            // Choose the party slot first.
            hatchOpen = !hatchOpen;
            return;
        }
        hatchOpen = false;
        ChatUtilitiesCore.quickRequested(q.command);
        ServerCommands.send(q.command);
    }

    private UiButton chatToggleButton(int x, int y) {
        // Minecraft's own chat on the HUD: green = visible, red = hidden (T still opens it).
        return addDrawableChild(new UiButton(x, y, QW, QW, "", UiButton.Style.NAV, () -> {
            ModConfig cfg = ModConfig.get();
            cfg.hideVanillaChat = !cfg.hideVanillaChat;
            ModConfig.save();
        }).icon(new ItemStack(Items.OAK_SIGN)).tint(() -> ModConfig.get().hideVanillaChat ? Theme.DANGER : Theme.SUCCESS));
    }

    @Override
    protected void initScaled() {
        ModConfig cfg = ModConfig.get();
        horizontal = cfg.panelLayout == 1;
        int size = cfg.panelSize;
        int maxW = size == 0 ? 440 : size == 2 ? 620 : 520;
        int maxH = size == 0 ? 250 : size == 2 ? 360 : 300;
        sectionButtons.clear();
        quickButtons.clear();
        quickShown.clear();
        hatchButton = null;
        docks.clear();
        List<QuickCommand> quick = new ArrayList<>();
        for (QuickCommand q : QuickCommand.values()) {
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
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "✕", UiButton.Style.NORMAL, this::close).tooltip("Cerrar"));
        bx -= 20;
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "", UiButton.Style.NORMAL,
                () -> client.setScreen(new ConfigScreen(this, ConfigScreen.Tab.ALERTS)))
                .texture(GEAR).tooltip("Configuración"));
        bx -= 20;
        addDrawableChild(new UiButton(bx, bodyY + 3, 16, 16, "⇄", UiButton.Style.NORMAL, () -> {
            ModConfig c = ModConfig.get();
            c.panelLayout = c.panelLayout == 1 ? 0 : 1;
            ModConfig.save();
            clearAndInit();
        }).tooltip(horizontal ? "Diseño horizontal\nClic: pasar al diseño lateral"
                : "Diseño lateral\nClic: pasar al diseño horizontal"));

        // Update available: gold button in the header, left of the search box.
        updateButton = null;
        var us = chatutilities.core.update.Updater.state();
        if (us == chatutilities.core.update.Updater.State.AVAILABLE || us == chatutilities.core.update.Updater.State.DOWNLOADING
                || us == chatutilities.core.update.Updater.State.READY || us == chatutilities.core.update.Updater.State.ERROR) {
            int uw = 76;
            int ux = bx - 6 - 140 - 22 - uw;
            updateButton = addDrawableChild(new UiButton(ux, bodyY + 3, uw, 16, "", UiButton.Style.ACCENT,
                    chatutilities.core.update.Updater::downloadAsync));
            refreshUpdate();
        }
        current.setHeader(bodyY + 3, bx - 6);
        current.init(this, px + 8, bodyY + HEADER + 6, pw - 16, ph - TAB_H - HEADER - 12 - (horizontal ? STRIP : 0));
    }

    /**
     * One column beside the panel: the section dock on top, the quick command dock below it down to
     * the bottom of the panel. The command buttons shrink from 20 to 16 px before they scroll.
     */
    private void layoutLateral(List<QuickCommand> quick, int maxW, int maxH) {
        ModConfig cfg = ModConfig.get();
        boolean secRight = cfg.panelSide == 1;
        rightSide = cfg.quickSide == 1;
        boolean sameSide = secRight == rightSide;
        ph = Math.min(height - 16, maxH);
        int n = sections.size();
        int step = 3;
        int secH = 2 * PAD + n * BAR_W + (n - 1) * step;
        int dockW = 2 * PAD + BAR_W;
        int sideW = dockW + BAR_GAP;
        boolean anyLeft = !secRight || !rightSide;
        boolean anyRight = secRight || rightSide;
        int extra = (anyLeft ? sideW : 0) + (anyRight ? sideW : 0);
        pw = Math.min(width - 16 - extra, maxW);
        int start = (width - pw - extra) / 2;
        px = start + (anyLeft ? sideW : 0);
        int leftX = start;
        int rightX = px + pw + BAR_GAP;
        py = (height - ph) / 2;
        bodyY = py + TAB_H;
        // Each dock starts at the top of the folder tabs, so it uses the whole height.
        int top = py;
        int secX = secRight ? rightX : leftX;
        int barX = rightSide ? rightX : leftX;
        docks.add(new int[]{secX, top, dockW, secH});
        int by = top + PAD;
        for (Section s : sections) {
            sectionButtons.add(addDrawableChild(new UiButton(secX + PAD, by, BAR_W, BAR_W, "", UiButton.Style.NAV,
                    () -> select(s)).icon(s.icon()).tooltip(s.title()).selected(s == current)));
            by += BAR_W + step;
        }
        int qy = sameSide ? top + secH + DOCK_GAP : top;
        int inner = py + ph - qy - 2 * PAD;
        int items = quick.size() + 1;
        int qstep = 2;
        QW = 20;
        while (QW > 16 && items * (QW + qstep) - qstep > inner) {
            QW -= 2;
            qstep = 1;
        }
        arrowUp = null;
        arrowDown = null;
        int fits = Math.max(1, (inner + qstep) / (QW + qstep));
        int first = 0;
        int areaTop = qy + PAD;
        if (fits < items) {
            // Room for the arrows at both ends.
            fits = Math.max(1, (inner - 20 + qstep) / (QW + qstep));
            quickScroll = Math.max(0, Math.min(quickScroll, items - fits));
            first = quickScroll;
            arrowUp = new int[]{barX + PAD, qy + PAD, BAR_W, 9};
            arrowDown = new int[]{barX + PAD, py + ph - PAD - 9, BAR_W, 9};
            areaTop = qy + PAD + 10;
        } else {
            quickScroll = 0;
        }
        int shown = Math.min(items - first, fits);
        int used = shown * (QW + qstep) - qstep;
        int dockH = arrowUp != null ? py + ph - qy : 2 * PAD + used;
        docks.add(new int[]{barX, qy, dockW, dockH});
        int qx = barX + (dockW - QW) / 2;
        for (int k = 0; k < shown; k++) {
            int i = first + k;
            int gy = areaTop + k * (QW + qstep);
            if (i < quick.size()) {
                quickButton(quick.get(i), qx, gy);
            } else {
                chatToggle = chatToggleButton(qx, gy);
            }
        }
    }

    /** Quick commands in a dock above the panel, the sections in a strip inside its bottom. */
    private void layoutHorizontal(List<QuickCommand> quick, int maxW, int maxH) {
        QW = 20;
        arrowUp = null;
        arrowDown = null;
        int step = 3;
        int rowH = QW + 2 * PAD;
        pw = Math.min(width - 16, maxW);
        ph = Math.min(height - 16 - rowH - DOCK_GAP, maxH);
        px = (width - pw) / 2;
        int top = (height - ph - rowH - DOCK_GAP) / 2;
        py = top + rowH + DOCK_GAP;
        bodyY = py + TAB_H;
        int quickW = 2 * PAD + quick.size() * (QW + step) + (quick.isEmpty() ? 0 : 6) + QW;
        int qx = px + pw - quickW;
        docks.add(new int[]{qx, top, quickW, rowH});
        qx += PAD;
        for (QuickCommand q : quick) {
            quickButton(q, qx, top + PAD);
            qx += QW + step;
        }
        if (!quick.isEmpty()) {
            qx += 6;
        }
        chatToggle = chatToggleButton(qx, top + PAD);
        // Section strip: equal parts across the bottom of the panel.
        int n = sections.size();
        int sy = py + ph - STRIP + 2;
        int inner = pw - 12;
        int bw = (inner - (n - 1) * step) / n;
        int sx = px + 6;
        for (int i = 0; i < n; i++) {
            Section s = sections.get(i);
            int w = i == n - 1 ? px + 6 + inner - sx : bw;
            sectionButtons.add(addDrawableChild(new UiButton(sx, sy, w, STRIP - 6, s.tabLabel(), UiButton.Style.NAV,
                    () -> select(s)).icon(s.icon()).selected(s == current)));
            sx += w + step;
        }
    }

    private static boolean inside(int[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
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
        String v = chatutilities.core.update.Updater.latestVersion();
        switch (chatutilities.core.update.Updater.state()) {
            case AVAILABLE -> {
                updateButton.setLabel("⬇ v" + v);
                updateButton.setStyle(UiButton.Style.ACCENT);
                updateButton.active = true;
                String n = chatutilities.core.update.Updater.notes();
                updateButton.tooltip("Versión " + v + " disponible (tienes " + chatutilities.core.update.Updater.currentVersion()
                        + ")" + (n.isEmpty() ? "" : "\n" + n) + "\nSe descarga ahora y se instala al cerrar el juego.");
            }
            case DOWNLOADING -> {
                updateButton.setLabel("⬇ …");
                updateButton.active = false;
            }
            case READY -> {
                updateButton.setLabel("✔ Reinicia");
                updateButton.setStyle(UiButton.Style.SUCCESS);
                updateButton.active = true;
                updateButton.tooltip("La versión " + v + " se instala al cerrar Minecraft.");
            }
            case ERROR -> {
                updateButton.setLabel("↻ Reintentar");
                updateButton.setStyle(UiButton.Style.DANGER);
                updateButton.active = true;
                updateButton.tooltip(chatutilities.core.update.Updater.error());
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
            if (q == QuickCommand.AFK) {
                b.tooltip(ChatUtilitiesCore.afk ? "Estás AFK ahora · " + ChatUtilitiesCore.afkElapsed() : "No estás AFK");
            }
        }
    }

    // ---------- rendering ----------

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0x30000000);
    }

    /** Slot buttons 1-6 of /hatch: {x, y} of the first one, the others follow to the right. */
    private int[] hatchOrigin() {
        if (horizontal) {
            return new int[]{hatchButton.getX(), hatchButton.getY() + QW + PAD + 2};
        }
        int y = hatchButton.getY() + (QW - HATCH_BTN) / 2;
        if (rightSide) {
            return new int[]{hatchButton.getX() - PAD - 6 - 6 * (HATCH_BTN + 2), y};
        }
        return new int[]{hatchButton.getX() + QW + PAD + 6, y};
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

    @Override
    protected void renderScaled(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBackground(c, mouseX, mouseY, delta);
        int body = Theme.panel();
        Theme.round(c, px, bodyY, pw, ph - TAB_H, Theme.R_PANEL, body);
        renderTabs(c, mouseX, mouseY, body);
        // Header: icon, title, thin line below.
        c.drawItem(current.icon(), px + 6, bodyY + 3);
        int titleMax = updateButton != null && updateButton.visible ? updateButton.getX() - (px + 26) - 6 : pw / 2;
        String title = textRenderer.trimToWidth(current.header(), Math.max(20, titleMax));
        c.drawText(textRenderer, title, px + 26, bodyY + 7, Theme.TEXT, false);
        String tag = current.headerTag();
        if (!tag.isEmpty()) {
            int tx = px + 26 + textRenderer.getWidth(title) + 6;
            int tw = textRenderer.getWidth(tag) + 8;
            Theme.box(c, tx, bodyY + 5, tw, 12, Theme.R_SMALL, Theme.withAlpha(Theme.WARN, 0x30), Theme.withAlpha(Theme.WARN, 0xB0));
            c.drawText(textRenderer, tag, tx + 4, bodyY + 7, Theme.WARN, false);
        }
        c.fill(px + 6, bodyY + HEADER, px + pw - 6, bodyY + HEADER + 1, Theme.BORDER);
        for (int[] d : docks) {
            Theme.box(c, d[0], d[1], d[2], d[3], Theme.R_PANEL, body, Theme.BORDER);
        }
        if (horizontal) {
            int lineY = py + ph - STRIP - 2;
            c.fill(px + 6, lineY, px + pw - 6, lineY + 1, Theme.BORDER);
        } else {
            // Mark on the open section: a short accent bar on the left edge of its dock.
            for (int i = 0; i < sectionButtons.size(); i++) {
                UiButton b = sectionButtons.get(i);
                if (sections.get(i) == current) {
                    Theme.round(c, b.getX() - PAD + 1, b.getY() + 5, 2, b.getHeight() - 10, 1, Theme.ACCENT);
                }
            }
        }
        current.render(c, mouseX, mouseY, delta);
        for (Element e : children()) {
            if (e instanceof Drawable d) {
                d.render(c, mouseX, mouseY, delta);
            }
        }
        for (int i = 0; i < sectionButtons.size(); i++) {
            UiButton b = sectionButtons.get(i);
            Theme.badge(c, textRenderer, b.getX() + b.getWidth() + 2, b.getY() - 2, sections.get(i).badge(), Theme.ACCENT);
        }
        if (chatToggle != null && !quickButtons.isEmpty() && horizontal) {
            // Divider between the commands and the chat toggle.
            int lineX = chatToggle.getX() - 5;
            c.fill(lineX, chatToggle.getY() + 3, lineX + 1, chatToggle.getY() + QW - 3, Theme.BORDER_STRONG);
        }
        for (int[] r : new int[][]{arrowUp, arrowDown}) {
            if (r != null) {
                boolean hover = inside(r, mouseX, mouseY);
                String a = r == arrowUp ? "\u25b2" : "\u25bc";
                c.drawText(textRenderer, a, r[0] + (r[2] - textRenderer.getWidth(a)) / 2, r[1] + 1,
                        hover ? Theme.ACCENT : Theme.DIM, false);
            }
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
        renderHatch(c, mouseX, mouseY);
    }

    @Override
    protected void renderUnscaled(DrawContext c, int mouseX, int mouseY, float delta) {
        HudOverlay.renderQuick(c);
    }

    /** Folder tabs of the current section, joined to the body when selected. */
    private void renderTabs(DrawContext c, int mouseX, int mouseY, int body) {
        tabRects.clear();
        List<String> tabs = current.tabs();
        int tx = px + 4;
        for (int i = 0; i < tabs.size(); i++) {
            String label = tabs.get(i);
            int badge = current.tabBadge(i);
            String count = badge > 99 ? "99+" : Integer.toString(badge);
            int pillW = badge > 0 ? Math.max(11, textRenderer.getWidth(count) + 6) : 0;
            String text = label;
            int tw = textRenderer.getWidth(text) + 18 + (badge > 0 ? pillW + 4 : 0);
            boolean sel = i == current.selectedTab();
            boolean hover = mouseX >= tx && mouseX < tx + tw && mouseY >= py && mouseY < bodyY;
            int fill = sel ? body : Theme.withAlpha(Theme.BASE, hover ? 0xC8 : 0x96);
            // Clip the bottom so the tab has rounded top corners and a flat base on the body.
            Theme.scissor(c, tx, py, tx + tw, bodyY);
            Theme.round(c, tx, py, tw, TAB_H + 8, Theme.R_CARD, fill);
            c.disableScissor();
            if (sel) {
                c.fill(tx + 3, py, tx + tw - 3, py + 1, Theme.ACCENT);
            }
            c.drawText(textRenderer, text, tx + 9, py + 6, sel ? Theme.TEXT : hover ? Theme.MUTED : Theme.DIM, false);
            if (badge > 0) {
                // Pill after the label with the unread count.
                int bx = tx + 9 + textRenderer.getWidth(text) + 4;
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

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (current.nameMenu().mouseClicked(mx, my, button, current.menuHost())) {
            return true;
        }
        if (hatchClicked(mx, my)) {
            return true;
        }
        if (button == 0 && inside(arrowUp, mx, my)) {
            scrollQuick(-3);
            return true;
        }
        if (button == 0 && inside(arrowDown, mx, my)) {
            scrollQuick(3);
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
        if (!horizontal && arrowUp != null && docks.size() > 1 && inside(docks.get(1), mx, my)) {
            scrollQuick(-(int) Math.signum(vertical));
            return true;
        }
        return current.mouseScrolled(mx, my, vertical) || super.mouseScrolledScaled(mx, my, horizontalAmount, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && (current.nameMenu().isOpen() || hatchOpen)) {
            current.nameMenu().close();
            hatchOpen = false;
            return true;
        }
        if (current.keyPressed(key, scan, modifiers)) {
            return true;
        }
        boolean typing = getFocused() instanceof TextFieldWidget;
        if (!typing && openKey != null && openKey.matchesKey(key, scan)) {
            close();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
