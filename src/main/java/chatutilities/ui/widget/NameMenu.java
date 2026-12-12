package chatutilities.ui.widget;

import chatutilities.core.ChatText;
import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.MessageType;
import chatutilities.core.friends.FriendsService;
import chatutilities.core.players.PlayerHeads;
import chatutilities.ui.PlayerActions;
import chatutilities.ui.Theme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;

import java.util.function.BiConsumer;

/**
 * Right-click menu on a player name, the same in every section:
 * <pre>
 *  [ TPA | TPH ] [  MSG  ]
 *  [  PAGAR    ] [INV. RAID]
 *  [  + AMIGO   ] [ PERFIL  ]
 *  [  IGNORAR   ] [PERMITIR MSG]
 * </pre>
 * TPA and TPH share one button; while your TP request to that player is waiting it becomes
 * "Cancelar TP".
 */
public final class NameMenu {
    /** What the menu needs from the section that opened it. */
    public interface Host {
        void status(String text, int color);

        void openPrivate(String name);

        void openPay(String name);

        void raidInvite(String name);
    }

    private static final int W = 164;
    private static final int H = 106;
    private static final int BTN_H = 16;

    private String name;
    private int mx;
    private int my;

    public boolean isOpen() {
        return name != null;
    }

    public void close() {
        name = null;
    }

    /** Opens the menu next to the mouse, kept inside the given area. */
    public void open(String player, double mouseX, double mouseY, int areaX, int areaY, int areaW, int areaH) {
        if (!ChatText.validName(player) || player.equalsIgnoreCase(ChatUtilitiesCore.self())) {
            return;
        }
        name = player;
        mx = (int) Math.max(areaX, Math.min(mouseX + 2, areaX + areaW - W));
        my = (int) Math.max(areaY, Math.min(mouseY + 2, areaY + areaH - H));
    }

    private int half() {
        return (W - 16) / 2;
    }

    /** Button under the mouse: 0 TPA, 1 TPH, 2 MSG, 3 PAGAR, 4 INV. RAID, 5 AMIGO, 6 PERFIL, 7 IGNORAR, 8 PERMITIR, -1 none. */
    private int at(double x, double y) {
        int bw = half();
        int left = mx + 6;
        int right = left + bw + 4;
        int r0 = my + 24;
        int r1 = r0 + BTN_H + 4;
        int r2 = r1 + BTN_H + 4;
        if (y >= r0 && y < r0 + BTN_H) {
            if (x >= left && x < left + bw) {
                return x < left + bw / 2 ? 0 : 1;
            }
            if (x >= right && x < right + bw) {
                return 2;
            }
        } else if (y >= r1 && y < r1 + BTN_H) {
            if (x >= left && x < left + bw) {
                return 3;
            }
            if (x >= right && x < right + bw) {
                return 4;
            }
        } else if (y >= r2 && y < r2 + BTN_H) {
            if (x >= left && x < left + bw) {
                return 5;
            }
            if (x >= right && x < right + bw) {
                return 6;
            }
        } else if (y >= r2 + BTN_H + 4 && y < r2 + 2 * BTN_H + 4) {
            if (x >= left && x < left + bw) {
                return 7;
            }
            if (x >= right && x < right + bw) {
                return 8;
            }
        }
        return -1;
    }

    private static void box(DrawContext c, TextRenderer tr, int x, int y, int w, String label, int color, boolean on) {
        Theme.relief(c, tr, x, y, w, BTN_H, label, color, on);
    }

    public void render(DrawContext c, TextRenderer tr, int mouseX, int mouseY) {
        if (name == null) {
            return;
        }
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 400);
        Theme.round(c, mx + 1, my + 2, W, H, Theme.R_PANEL, Theme.withAlpha(0, 0x50));
        Theme.box(c, mx, my, W, H, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF4), Theme.withAlpha(Theme.ACCENT, 0xA0));
        PlayerSkinDrawer.draw(c, PlayerHeads.get(name), mx + 7, my + 6, 12);
        c.drawText(tr, tr.trimToWidth(name, W - 40), mx + 24, my + 8, Theme.TEXT, false);
        boolean onClose = mouseX >= mx + W - 16 && mouseX < mx + W && mouseY >= my && mouseY < my + 20;
        c.drawText(tr, "✕", mx + W - 12, my + 7, onClose ? Theme.DANGER : Theme.FAINT, false);
        c.fill(mx + 6, my + 21, mx + W - 6, my + 22, Theme.BORDER);

        int hover = at(mouseX, mouseY);
        int bw = half();
        int left = mx + 6;
        int right = left + bw + 4;
        int r0 = my + 24;
        int r1 = r0 + BTN_H + 4;
        int r2 = r1 + BTN_H + 4;
        if (PlayerActions.openTp(name) != null) {
            box(c, tr, left, r0, bw, "Cancelar TP", Theme.btn("cancel"), hover == 0 || hover == 1);
        } else {
            // One button split in two halves: TPA on the left, TPAHERE on the right.
            int h1 = (bw - 2) / 2;
            box(c, tr, left, r0, h1, "TPA", Theme.btn("tpa"), hover == 0);
            box(c, tr, left + h1 + 2, r0, bw - h1 - 2, "TPH", Theme.btn("tpa"), hover == 1);
        }
        box(c, tr, right, r0, bw, "MSG", Theme.btn("msg"), hover == 2);
        box(c, tr, left, r1, bw, "PAGAR", Theme.btn("pay"), hover == 3);
        boolean canRaid = chatutilities.core.raids.RaidParty.canInvite();
        box(c, tr, right, r1, bw, "INV. RAID", canRaid ? Theme.btn("raid") : Theme.shade(Theme.btn("raid"), 0.45f), hover == 4 && canRaid);
        boolean friend = FriendsService.isFriend(name);
        box(c, tr, left, r2, bw, friend ? "♥ Amigo" : "+ AMIGO",
                friend ? Theme.shade(Theme.btn("friend"), 0.6f) : Theme.btn("friend"), hover == 5 && !friend);
        box(c, tr, right, r2, bw, "PERFIL", Theme.btn("profile"), hover == 6);
        int r3 = r2 + BTN_H + 4;
        boolean ign = chatutilities.core.chat.Blocks.ignored(name);
        box(c, tr, left, r3, bw, ign ? "✔ IGNORADO" : "IGNORAR", ign ? Theme.shade(Theme.btn("cancel"), 0.6f) : Theme.btn("cancel"),
                hover == 7);
        boolean ok = chatutilities.core.chat.Blocks.allowed(name);
        box(c, tr, right, r3, bw, ok ? "✔ PERMITIDO" : "PERMITIR MSG", ok ? Theme.shade(Theme.btn("msg"), 0.6f) : Theme.btn("msg"),
                hover == 8);
        c.getMatrices().pop();
    }

    /**
     * @return true when the click was used by the menu; a click outside closes it and goes through
     */
    public boolean mouseClicked(double x, double y, int button, Host host) {
        if (name == null) {
            return false;
        }
        boolean inside = x >= mx && x < mx + W && y >= my && y < my + H;
        if (!inside) {
            name = null;
            return false;
        }
        if (button != 0) {
            return true;
        }
        if (x >= mx + W - 16 && y < my + 20) {
            name = null;
            return true;
        }
        int i = at(x, y);
        if (i < 0) {
            return true;
        }
        String player = name;
        name = null;
        BiConsumer<String, Integer> status = host::status;
        switch (i) {
            case 0, 1 -> {
                if (PlayerActions.openTp(player) != null) {
                    PlayerActions.cancelTp(player, status);
                } else {
                    PlayerActions.tp(player, i == 1, status);
                }
            }
            case 2 -> host.openPrivate(player);
            case 3 -> host.openPay(player);
            case 4 -> host.raidInvite(player);
            case 6 -> {
                var mc = net.minecraft.client.MinecraftClient.getInstance();
                mc.setScreen(new chatutilities.ui.ProfileScreen(mc.currentScreen, player));
            }
            case 7 -> host.status(chatutilities.core.chat.Blocks.toggleIgnore(player)
                    ? "Ignoraste a " + player + ". Ya no verás sus mensajes." : "Ya no ignoras a " + player + ".",
                    Theme.MUTED);
            case 8 -> host.status(chatutilities.core.chat.Blocks.toggleAllowed(player)
                    ? player + " puede escribirte siempre, aunque bloquees los privados."
                    : player + " ya no está en tus permitidos.", Theme.MUTED);
            default -> {
                if (!FriendsService.isFriend(player)) {
                    PlayerActions.addFriend(player, status);
                }
            }
        }
        return true;
    }
}
