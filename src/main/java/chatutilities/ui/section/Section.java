package chatutilities.ui.section;

import chatutilities.ui.MainPanelScreen;
import chatutilities.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.item.ItemStack;

/**
 * One page of the panel. To add a new tool, extend this class and register it in
 * {@link MainPanelScreen#createSections()}.
 */
public abstract class Section {
    protected MainPanelScreen screen;
    protected MinecraftClient mc;
    protected TextRenderer tr;
    protected int x;
    protected int y;
    protected int w;
    protected int h;
    private String status = "";
    private int statusColor = Theme.MUTED;
    private long statusUntil;

    public abstract String id();

    public abstract String title();

    public abstract ItemStack icon();

    /** Short label for the sidebar; defaults to {@link #title()}. */
    public String tabLabel() {
        return title();
    }

    /** Folder tabs shown above the panel while this section is open. */
    public java.util.List<String> tabs() {
        return java.util.List.of(title());
    }

    public int selectedTab() {
        return 0;
    }

    public void selectTab(int index) {
    }

    /** Unread count drawn on a folder tab. */
    /** True when the folder tabs can be reordered by dragging them with the right mouse button. */
    public boolean tabsMovable() {
        return false;
    }

    /** Moves folder tab {@code from} to the place of tab {@code to}; true when the order changed. */
    public boolean moveTab(int from, int to) {
        return false;
    }

    public int tabBadge(int index) {
        return 0;
    }

    /** Smallest body width this section needs; the panel never gets narrower while it is open. */
    public int minBodyW() {
        return 300;
    }

    /** Smallest body height this section needs; the panel never gets shorter while it is open. */
    public int minBodyH() {
        return 130;
    }

    /** Small pill after the header title, such as "BETA"; empty for none. */
    public String headerTag() {
        return "";
    }

    /** Text next to the icon in the panel header. */
    public String header() {
        return title();
    }

    /** Header area the section may use for its own widgets (search box): top and right limit. */
    protected int headerY;
    protected int headerRight;

    public final void setHeader(int top, int right) {
        this.headerY = top;
        this.headerRight = right;
    }

    /** Text that wraps to the width it has; returns the height used. */
    protected int wrap(DrawContext c, String text, int tx, int ty, int tw, int color) {
        var lines = tr.wrapLines(net.minecraft.text.Text.literal(text), Math.max(20, tw));
        for (int i = 0; i < lines.size(); i++) {
            c.drawText(tr, lines.get(i), tx, ty + i * 10, color, false);
        }
        return lines.size() * 10;
    }

    /** One line cut with "…" when it does not fit. */
    protected void line(DrawContext c, String text, int tx, int ty, int tw, int color) {
        if (tr.getWidth(text) > tw) {
            text = tr.trimToWidth(text, Math.max(0, tw - tr.getWidth("…"))).stripTrailing() + "…";
        }
        c.drawText(tr, text, tx, ty, color, false);
    }

    /** Called on every (re)layout; create widgets here with {@link #add}. */
    protected abstract void build();

    public final void init(MainPanelScreen screen, int x, int y, int w, int h) {
        this.screen = screen;
        this.mc = MinecraftClient.getInstance();
        this.tr = mc.textRenderer;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        build();
    }

    public void tick() {
    }

    public void onShow() {
    }

    /** Drawn before widgets. */
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
    }

    /** Drawn after widgets (dropdowns, tooltips). */
    public void renderOverlay(DrawContext c, int mouseX, int mouseY, float delta) {
    }

    /** Clicks checked before widgets (used by dropdowns). */
    public boolean overlayClicked(double mx, double my, int button) {
        return false;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        return false;
    }

    /** Drag inside the section body (after a click the section took); true if handled. */
    public boolean mouseDragged(double mx, double my, int button) {
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double amount) {
        return false;
    }

    public boolean keyPressed(int key, int scan, int modifiers) {
        return false;
    }

    /** Unread or pending count shown on the sidebar. */
    public int badge() {
        return 0;
    }

    /** Right-click menu on player names; drawn and clicked by the panel above everything else. */
    protected final chatutilities.ui.widget.NameMenu nameMenu = new chatutilities.ui.widget.NameMenu();

    public chatutilities.ui.widget.NameMenu nameMenu() {
        return nameMenu;
    }

    /** What the name menu does in this section; Chat overrides the raid invite. */
    public chatutilities.ui.widget.NameMenu.Host menuHost() {
        return new chatutilities.ui.widget.NameMenu.Host() {
            @Override
            public void status(String text, int color) {
                Section.this.status(text, color);
            }

            @Override
            public void openPrivate(String name) {
                screen.openPrivate(name);
            }

            @Override
            public void openPay(String name) {
                screen.openPay(name);
            }

            @Override
            public void raidInvite(String name) {
                chatutilities.ui.PlayerActions.raidInvite(name, Section.this::status);
            }
        };
    }

    /** Emoji grid of the message box. */
    protected final chatutilities.ui.widget.EmojiPicker emojiPicker = new chatutilities.ui.widget.EmojiPicker();

    public chatutilities.ui.widget.EmojiPicker emojiPicker() {
        return emojiPicker;
    }

    /** The emoji button beside a message box (😀 drawn by the mod's colour font). */
    public chatutilities.ui.widget.UiButton emojiButton(int bx, int by, int size, java.util.function.Supplier<chatutilities.ui.widget.UiField> field) {
        return add(new chatutilities.ui.widget.UiButton(bx, by, size, size, "\uD83D\uDE00", chatutilities.ui.widget.UiButton.Style.NORMAL,
                () -> {
                    gifPicker.close();
                    emojiPicker.toggle(field.get(), bx, by, x, y, w, h);
                }).tooltip("Emojis"));
    }

    /** Saved GIFs of the message box (Recientes and Favoritos). */
    protected final chatutilities.ui.widget.GifPicker gifPicker = new chatutilities.ui.widget.GifPicker();

    public chatutilities.ui.widget.GifPicker gifPicker() {
        return gifPicker;
    }

    /** The GIF button beside a message box: opens the saved GIFs; {@code send} sends the one picked. */
    public chatutilities.ui.widget.UiButton gifButton(int bx, int by, int size, java.util.function.Consumer<String> send) {
        return add(new chatutilities.ui.widget.UiButton(bx, by, size, size, "GIF", chatutilities.ui.widget.UiButton.Style.NORMAL,
                () -> {
                    emojiPicker.close();
                    gifPicker.toggle(send, bx, by, x, y, w, h);
                }).tooltip("GIFs guardados"));
    }

    /** Right-click menu on a message: copy or forward it. */
    protected final chatutilities.ui.widget.MessageMenu messageMenu = new chatutilities.ui.widget.MessageMenu();

    public chatutilities.ui.widget.MessageMenu messageMenu() {
        return messageMenu;
    }

    public void messageStatus(String text, int color) {
        status(text, color);
    }

    /** Right click on a message inside this section; {@code reply} and {@code delete} may be null. */
    public void openMessageMenu(chatutilities.core.chat.ChatEntry e, double mx, double my, Runnable reply, Runnable delete) {
        nameMenu.close();
        messageMenu.open(e, mx, my, x, y, w, h, reply, delete, this::messageStatus);
    }

    /** Right click on a player name inside this section. */
    protected void openNameMenu(String name, double mx, double my) {
        nameMenu.open(name, mx, my, x, y, w, h);
    }

    protected <T extends Element & Drawable & Selectable> T add(T widget) {
        return screen.addChild(widget);
    }

    protected void status(String text, int color) {
        status = text;
        statusColor = color;
        statusUntil = System.currentTimeMillis() + 6000L;
    }

    protected void drawStatus(DrawContext c, int sx, int sy) {
        drawStatusToast(c);
    }

    protected void drawStatusBox(DrawContext c, int sx, int sy) {
        drawStatusToast(c);
    }

    /**
     * Short floating note centered at the bottom of the section: dark pill, a small dot in the
     * state color and plain text. It slides in, then fades out; no colored frame.
     */
    private void drawStatusToast(DrawContext c) {
        long now = System.currentTimeMillis();
        if (status.isEmpty() || now >= statusUntil) {
            return;
        }
        long shown = 6000L - (statusUntil - now);
        float in = Math.min(1f, shown / 180f);
        float out = Math.min(1f, (statusUntil - now) / 400f);
        float alpha = Math.min(in, out);
        int a = Math.round(alpha * 255);
        if (a < 8) {
            return;
        }
        String text = tr.trimToWidth(status, w - 40);
        int tw = tr.getWidth(text);
        int bw = tw + 22;
        int bh = 16;
        int bx = x + (w - bw) / 2;
        int by = y + h - bh - 6 + Math.round((1f - in) * 6);
        var m = c.getMatrices();
        m.push();
        m.translate(0, 0, 400);
        Theme.round(c, bx, by, bw, bh, bh / 2, Theme.withAlpha(Theme.BASE, Math.round(a * 0.92f)));
        Theme.round(c, bx + 7, by + 6, 4, 4, 2, Theme.withAlpha(statusColor, a));
        c.drawText(tr, text, bx + 15, by + 4, Theme.withAlpha(Theme.BRIGHT, a), false);
        m.pop();
    }

    protected void heading(DrawContext c, String text, int hx, int hy) {
        c.drawText(tr, text, hx, hy, Theme.ACCENT, false);
    }

    /** Height of the title strip of a {@link #column} card. */
    protected static final int COLUMN_HEAD = 20;

    /** Card that holds one column of a section: soft plate, title on top, thin line under it. */
    protected void column(DrawContext c, int cx, int cy, int cw, int ch, String title, String note) {
        Theme.box(c, cx, cy, cw, ch, Theme.R_CARD, Theme.CARD, Theme.BORDER);
        c.drawText(tr, title, cx + 8, cy + 7, Theme.ACCENT, false);
        if (note != null && !note.isEmpty()) {
            c.drawText(tr, note, cx + cw - 8 - tr.getWidth(note), cy + 7, Theme.MUTED, false);
        }
        c.fill(cx + 6, cy + COLUMN_HEAD, cx + cw - 6, cy + COLUMN_HEAD + 1, Theme.BORDER);
    }
}
