package chatutilities.hud;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.raids.RaidParty;
import chatutilities.core.chat.ChatEntry;
import chatutilities.core.chat.ChatLog;
import chatutilities.core.chat.MessageType;
import chatutilities.core.config.ModConfig;
import chatutilities.core.players.PlayerDirectory;
import chatutilities.core.tp.TeleportTracker;
import chatutilities.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Floating HUD: TP requests, private messages, quick-action confirmations and clan viewer. */
public final class HudOverlay {
    /** Toast width from the settings ("Tamaño avisos"). */
    public static int toastW() {
        return ModConfig.get().toastWidth;
    }
    public static final int TOAST_H = 32;
    public static final int CLAN_W = 240;
    /** Allied clans' colour in the clan viewer (same as the panel). */
    public static final int ALLY_COLOR = 0xFF7DD3FC;

    private static KeyBinding panelKey;

    private HudOverlay() {
    }

    public static void setPanelKey(KeyBinding key) {
        panelKey = key;
    }

    /** Scale of the private/TP/raid notices. */
    public static float toastScale() {
        return ModConfig.get().toastScale;
    }

    public static float clanScale() {
        return ModConfig.get().clanScale;
    }

    /** On-screen size of a one-line notice, after the scale. */
    public static int toastBoxW() {
        return Math.round(toastW() * toastScale());
    }

    public static int toastBoxH() {
        return Math.round(TOAST_H * toastScale());
    }

    public static int clanBoxW() {
        return Math.round(clanWidth() * clanScale());
    }

    /** TP and raid notices have their own scale, separate from private messages. */
    public static float tpScale() {
        return ModConfig.get().tpScale;
    }

    public static int tpBoxW() {
        return Math.round(toastW() * tpScale());
    }

    public static int tpBoxH() {
        return Math.round(TOAST_H * tpScale());
    }

    public static int[] tpRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.tpX, cfg.tpY, tpBoxW(), tpBoxH(), sw, sh);
    }

    /** On-screen size of a one-line notice at scale {@code s}. */
    public static int noticeW(float s) {
        return Math.round(toastW() * s);
    }

    public static int noticeH(float s) {
        return Math.round(TOAST_H * s);
    }

    public static int[] friendRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.frX, cfg.frY, noticeW(cfg.frScale), noticeH(cfg.frScale), sw, sh);
    }

    public static int[] groupRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.grpX, cfg.grpY, noticeW(cfg.grpScale), noticeH(cfg.grpScale), sw, sh);
    }

    public static int[] shopRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.shopX, cfg.shopY, noticeW(cfg.shopScale), noticeH(cfg.shopScale), sw, sh);
    }

    public static int[] protRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.protX, cfg.protY, noticeW(cfg.protScale), noticeH(cfg.protScale), sw, sh);
    }

    public static int[] eventRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.evtX, cfg.evtY, noticeW(cfg.evtScale), noticeH(cfg.evtScale), sw, sh);
    }

    public static int[] friendRaidRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.fraidX, cfg.fraidY, noticeW(cfg.fraidScale), noticeH(cfg.fraidScale), sw, sh);
    }

    public static int[] liveRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.liveX, cfg.liveY, noticeW(cfg.liveScale), noticeH(cfg.liveScale), sw, sh);
    }

    /** Size of one legendary card (before its scale). */
    public static final int LEG_W = 170;
    public static final int LEG_H = 42;
    /** Purple of the legendary card (frame, pill and bar). */
    /** Twitch purple, for the creator's live notice. */
    static final int TWITCH = 0xFF9146FF;
    public static final int LEG_COLOR = 0xFFA77BFF;

    public static int[] legendRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.legX, cfg.legY, Math.round(legBase() * cfg.legScale), Math.round(LEG_H * cfg.legScale), sw, sh);
    }

    /** Width of the card before its scale: the one chosen in Mover avisos, or LEG_W. */
    public static int legBase() {
        int w = ModConfig.get().legWidth;
        return w > 0 ? w : LEG_W;
    }

    /** Height of the middle card (several in your world) and of the one-line row (other worlds). */
    static final int LEG_MID_H = 24;
    static final int LEG_ROW_H = 15;
    private static final int LEG_GAP = 3;

    /**
     * How each legendary is drawn, in order: its height, LEG_H (card), LEG_MID_H (name, distance and
     * time), LEG_ROW_H (one line, other worlds) or 0 when there is no room. Up to three are always
     * cards. The ones in your world never become a line: their distance is what matters.
     */
    public static int[] legendLayout(int near, int total, int room) {
        int[] out = new int[total];
        if (total <= 3 && total * (LEG_H + LEG_GAP) <= room) {
            java.util.Arrays.fill(out, LEG_H);
            return out;
        }
        int far = total - near;
        // Big cards for the nearest ones as long as everything still fits.
        int need = near * (LEG_MID_H + LEG_GAP) + far * (LEG_ROW_H + LEG_GAP);
        int big = Math.max(0, Math.min(near, (room - need) / (LEG_H - LEG_MID_H)));
        int used = 0;
        for (int i = 0; i < total; i++) {
            int h = i < big ? LEG_H : i < near ? LEG_MID_H : LEG_ROW_H;
            if (used + h > room) {
                break;
            }
            out[i] = h;
            used += h + LEG_GAP;
        }
        return out;
    }

    private static void drawLegendList(DrawContext c, TextRenderer tr, int[] r, int sh, float s,
                                       List<chatutilities.core.legend.Legends.Entry> list, long now) {
        if (list.isEmpty()) {
            return;
        }
        int near = 0;
        for (var e : list) {
            if (e.near()) {
                near++;
            }
        }
        boolean up = r[1] > sh / 2;
        int room = Math.round((up ? r[1] + r[3] - 4 : sh - 4 - r[1]) / s);
        int[] hs = legendLayout(near, list.size(), room);
        int off = 0;
        for (int i = 0; i < hs.length; i++) {
            var e = list.get(i);
            e.shown = hs[i] > 0;
            if (!e.shown) {
                continue;
            }
            float alpha = Math.min(1f, (now - e.at) / 250f);
            if (e.end != chatutilities.core.legend.Legends.End.NONE) {
                alpha = Math.min(alpha, Math.min(1f, (chatutilities.core.legend.Legends.RESULT_MS - (now - e.endAt)) / 500f));
            } else if (e.leftMs(now) < 500L) {
                alpha = Math.min(alpha, e.leftMs(now) / 500f);
            }
            alpha = Math.max(0f, alpha);
            int y = up ? r[1] + r[3] - Math.round((off + hs[i]) * s) : r[1] + Math.round(off * s);
            if (hs[i] == LEG_H) {
                drawLegendCard(c, tr, r[0], y, s, e, now, alpha);
            } else {
                drawLegendRow(c, tr, r[0], y, s, e, now, alpha, hs[i]);
            }
            off += hs[i] + LEG_GAP;
        }
    }

    /** A legendary in little room: with its distance big when it is in your world, or in one line. */
    private static void drawLegendRow(DrawContext c, TextRenderer tr, int x, int y, float s,
                                      chatutilities.core.legend.Legends.Entry e, long now, float alpha, int h) {
        int a = (int) (alpha * 255);
        if (a < 30) {
            return;
        }
        boolean xmas = chatutilities.ui.Xmas.on();
        int w = legBase();
        int type = typeColor(e.pokemon);
        var m = c.getMatrices();
        m.push();
        m.translate(x, y, 0);
        m.scale(s, s, 1f);
        boolean mid = h == LEG_MID_H;
        Theme.batch(c, () -> {
            Theme.box(c, 0, 0, w, h, 4, Theme.withAlpha(xmas ? 0xFF0E2A1D : 0xFF15101F, (int) (a * (mid ? 0.93f : 0.8f))),
                    Theme.withAlpha(type, (int) (a * (mid ? 0.85f : 0.45f))));
            c.fill(1, 3, 3, h - 3, Theme.withAlpha(type, a));
        });
        m.push();
        float is = mid ? 1.15f : 0.8f;
        m.translate(5, (h - 16 * is) / 2f, 0);
        m.scale(is, is, 1f);
        c.drawItem(pokemonIcon(e.pokemon), 0, 0);
        m.pop();
        boolean running = e.end == chatutilities.core.legend.Legends.End.NONE;
        long left = e.leftMs(now);
        String time = running ? chatutilities.core.breeding.Breeding.format(left / 1000) : "";
        int tcol = Theme.withAlpha(left < 60_000L ? 0xFFFF6B6B : 0xFFFFC94C, a);
        int soft = Theme.withAlpha(xmas ? 0xFF9FD3B4 : 0xFFB9A9D6, a);
        int tx = mid ? 27 : 21;
        if (!running) {
            String t = e.pokemon + ": " + e.result(now);
            c.drawText(tr, tr.trimToWidth(t, w - tx - 5), tx, (h - 8) / 2, soft, false);
        } else if (mid && e.near()) {
            int dw = Math.round(tr.getWidth(e.distance) * 1.5f);
            c.drawText(tr, tr.trimToWidth(e.pokemon, w - tx - dw - 10), tx, 3, Theme.withAlpha(0xFFFFFFFF, a), true);
            c.drawText(tr, time, tx, 13, tcol, false);
            m.push();
            m.translate(w - dw - 5, 7, 0);
            m.scale(1.5f, 1.5f, 1f);
            c.drawText(tr, e.distance, 0, 0, Theme.withAlpha(0xFFFFFFFF, a), true);
            m.pop();
        } else {
            int tw = tr.getWidth(time);
            String name = tr.trimToWidth(e.pokemon, w - tx - tw - 10);
            c.drawText(tr, name, tx, (h - 8) / 2, Theme.withAlpha(0xFFFFFFFF, a), false);
            int bx = tx + tr.getWidth(name) + 6;
            c.drawText(tr, tr.trimToWidth(e.biome, Math.max(0, w - bx - tw - 9)), bx, (h - 8) / 2, soft, false);
            c.drawText(tr, time, w - tw - 5, (h - 8) / 2, tcol, false);
        }
        m.pop();
    }

    /**
     * Legendary card: the Pokémon, its name and a "Legendario" pill, then the time left (from the
     * server's 10 minutes) with a bar that empties, or how it ended.
     */
    /** Width the card needs so the name and "Capturado por …" fit whole: at least LEG_W, at most 300. */
    public static int legendW(TextRenderer tr, chatutilities.core.legend.Legends.Entry e, long now) {
        if (ModConfig.get().legWidth > 0) {
            // Width chosen by the player: the text is cut to fit.
            return legBase();
        }
        int tag = tr.getWidth("LEGENDARIO") + 9;
        int top = 42 + tr.getWidth(e.pokemon) + 8 + tag + 8;
        int bottom;
        if (e.end == chatutilities.core.legend.Legends.End.NONE) {
            bottom = e.near() ? 42 + Math.max(tr.getWidth(e.biome), tr.getWidth(e.distance) * 3 / 2 + 8 + tr.getWidth("00:00")) + 8
                    : 42 + tr.getWidth("Quedan 00:00") + 6 + tr.getWidth(e.biome) + 8;
        } else {
            bottom = 42 + tr.getWidth(e.result(now)) + 8;
        }
        return Math.max(LEG_W, Math.min(300, Math.max(top, bottom)));
    }

    public static void drawLegendCard(DrawContext c, TextRenderer tr, int x, int y, float s,
                                      chatutilities.core.legend.Legends.Entry e, long now, float alpha) {
        if (alpha <= 0.02f) {
            return;
        }
        int w = legendW(tr, e, now);
        // A wider card grows around its place: from the left edge on the left of the screen, from
        // the right edge on the right, so it never leaves the screen.
        x -= Math.round((w - legBase()) * s * ModConfig.get().legX);
        int a = (int) (alpha * 255);
        boolean xmas = chatutilities.ui.Xmas.on();
        // Christmas: pine green card, red bauble, gold tag. Otherwise the same shape in purple.
        int body = xmas ? 0xFF0E2A1D : 0xFF15101F;
        int edge = xmas ? 0xFFC8343C : LEG_COLOR;
        // The bauble takes the colour of the Pokémon's first type.
        int ball = typeColor(e.pokemon);
        int ballLight = Theme.shade(ball, 1.35f);
        int ballDark = Theme.shade(ball, 0.6f);
        int gold = 0xFFFFC94C;
        var m = c.getMatrices();
        m.push();
        m.translate(x, y, 0);
        m.scale(s, s, 1f);
        int h = LEG_H;
        long left = e.leftMs(now);
        boolean running = e.end == chatutilities.core.legend.Legends.End.NONE;
        Theme.batch(c, () -> {
            Theme.round(c, 1, 2, w, h, 8, Theme.withAlpha(0, (int) (a * 0.35f)));
            Theme.box(c, 0, 0, w, h, 8, Theme.withAlpha(body, (int) (a * 0.93f)), Theme.withAlpha(edge, (int) (a * 0.85f)));
            if (xmas) {
                // Candy-cane stripe just inside the bottom edge and snow on the top one.
                stripes(c, 8, h - 4, w - 16, a);
                chatutilities.ui.Xmas.snow(c, 0, 0, w, a);
            }
            // Bauble hanging from the top edge on a thin string, with a gold cap.
            int cx = 21;
            int cy = 22;
            int r = 14;
            c.fill(cx, 1, cx + 1, cy - r - 2, Theme.withAlpha(gold, (int) (a * 0.7f)));
            c.fill(cx - 3, cy - r - 3, cx + 4, cy - r + 1, Theme.withAlpha(gold, a));
            c.fill(cx - 2, cy - r - 4, cx + 3, cy - r - 3, Theme.withAlpha(0xFFB8860B, a));
            for (int dy = -r; dy <= r; dy++) {
                int half = (int) Math.round(Math.sqrt(r * r - dy * dy));
                int col = dy < -r / 3 ? ballLight : dy > r / 2 ? ballDark : ball;
                c.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, Theme.withAlpha(col, a));
            }
            c.fill(cx - 8, cy - 8, cx - 5, cy - 5, Theme.withAlpha(0xFFFFFFFF, (int) (a * 0.55f)));
        });
        if (xmas && a > 8) {
            chatutilities.ui.Xmas.hollySmall(c, w - 11, -1, a);
        }
        // The Pokémon inside the bauble.
        m.push();
        m.translate(21 - 12, 22 - 12, 0);
        m.scale(1.5f, 1.5f, 1f);
        c.drawItem(pokemonIcon(e.pokemon), 0, 0);
        m.pop();
        if (a >= 30) {
            int tx = 42;
            c.drawText(tr, tr.trimToWidth(e.pokemon, w - tx - 70), tx, 5, Theme.withAlpha(0xFFFFFFFF, a), true);
            // Gold gift tag with a notch on its left end.
            String tag = "LEGENDARIO";
            int tw = tr.getWidth(tag) + 9;
            int gx = w - tw - 8;
            Theme.batch(c, () -> {
                c.fill(gx + 2, 4, gx + tw, 15, Theme.withAlpha(gold, a));
                c.fill(gx, 6, gx + 2, 13, Theme.withAlpha(gold, a));
                c.fill(gx + 2, 9, gx + 4, 10, Theme.withAlpha(body, a));
                c.fill(gx + 2, 15, gx + tw, 16, Theme.withAlpha(0xFFB8860B, a));
            });
            c.drawText(tr, tag, gx + 6, 6, Theme.withAlpha(0xFF3A2400, a), false);
            if (running && e.near()) {
                // In your world: the distance is what the hunter looks at, so it is the biggest text.
                String time = chatutilities.core.breeding.Breeding.format(left / 1000);
                m.push();
                m.translate(tx, 16, 0);
                m.scale(1.5f, 1.5f, 1f);
                c.drawText(tr, e.distance, 0, 0, Theme.withAlpha(0xFFFFFFFF, a), true);
                m.pop();
                int qx = tx + Math.round(tr.getWidth(e.distance) * 1.5f) + 8;
                c.drawText(tr, time, qx, 19, Theme.withAlpha(left < 60_000L ? 0xFFFF6B6B : gold, a), true);
                c.drawText(tr, tr.trimToWidth(e.biome, Math.max(0, w - 8 - tx)), tx, 29,
                        Theme.withAlpha(xmas ? 0xFF9FD3B4 : 0xFFB9A9D6, a), false);
            } else if (running) {
                String time = chatutilities.core.breeding.Breeding.format(left / 1000);
                int tcol = left < 60_000L ? 0xFFFF6B6B : gold;
                c.drawText(tr, "Quedan ", tx, 17, Theme.withAlpha(0xFFCFE3D6, a), false);
                int qx = tx + tr.getWidth("Quedan ");
                c.drawText(tr, time, qx, 17, Theme.withAlpha(tcol, a), true);
                int bx = qx + tr.getWidth(time) + 6;
                c.drawText(tr, tr.trimToWidth(e.biome, Math.max(0, w - 8 - bx)), bx, 17, Theme.withAlpha(xmas ? 0xFF9FD3B4 : 0xFFB9A9D6, a), false);
            } else {
                int col = switch (e.end) {
                    case CAUGHT -> Theme.SUCCESS;
                    case KILLED -> 0xFFFF6B6B;
                    default -> 0xFFCFE3D6;
                };
                c.drawText(tr, tr.trimToWidth(e.result(now), w - tx - 6), tx, 17, Theme.withAlpha(col, a), false);
            }
        }
        m.pop();
    }

    private static final java.util.Map<String, Integer> TYPE_COLORS = new java.util.HashMap<>();

    /** Colour of a species' first type (Cobblemon's types), red when the name is not a species. */
    static int typeColor(String pokemon) {
        String key = pokemon == null ? "" : pokemon.strip().toLowerCase(java.util.Locale.ROOT);
        if (key.contains(" ")) {
            key = key.substring(0, key.indexOf(' '));
        }
        key = key.replaceAll("[^a-z0-9]", "");
        return TYPE_COLORS.computeIfAbsent(key, k -> {
            String type = "";
            try {
                var sp = com.cobblemon.mod.common.api.pokemon.PokemonSpecies.INSTANCE.getByName(k);
                if (sp != null) {
                    type = sp.getPrimaryType().getName().toLowerCase(java.util.Locale.ROOT);
                }
            } catch (Throwable ignored) {
                // Unknown species: the Christmas red.
            }
            return switch (type) {
                case "normal" -> 0xFFA8A77A;
                case "fire" -> 0xFFEE8130;
                case "water" -> 0xFF6390F0;
                case "electric" -> 0xFFF7D02C;
                case "grass" -> 0xFF7AC74C;
                case "ice" -> 0xFF96D9D6;
                case "fighting" -> 0xFFC22E28;
                case "poison" -> 0xFFA33EA1;
                case "ground" -> 0xFFE2BF65;
                case "flying" -> 0xFFA98FF3;
                case "psychic" -> 0xFFF95587;
                case "bug" -> 0xFFA6B91A;
                case "rock" -> 0xFFB6A136;
                case "ghost" -> 0xFF735797;
                case "dragon" -> 0xFF6F35FC;
                case "dark" -> 0xFF705746;
                case "steel" -> 0xFFB7B7CE;
                case "fairy" -> 0xFFD685AD;
                default -> 0xFFC8343C;
            };
        });
    }

    /** Red and white diagonal stripes, 2 px high, faded by {@code a}. */
    private static void stripes(DrawContext c, int x, int y, int w, int a) {
        for (int i = 0; i < w; i += 2) {
            int col = Theme.withAlpha((i / 2) % 2 == 0 ? 0xFFD32F2F : 0xFFF5F5F5, (int) (a * 0.8f));
            c.fill(x + i, y, Math.min(x + w, x + i + 2), y + 1, col);
            c.fill(x + i + 1, y + 1, Math.min(x + w, x + i + 3), y + 2, col);
        }
    }

    private static ItemStack legendIcon;

    public static ItemStack legendIcon() {
        if (legendIcon == null) {
            var item = net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of("cobblemon", "master_ball"));
            legendIcon = new ItemStack(item == Items.AIR ? Items.NETHER_STAR : item);
        }
        return legendIcon;
    }

    private static final java.util.Map<String, ItemStack> POKEMON_ICONS = new java.util.HashMap<>();

    /**
     * The Pokémon itself as an icon (Cobblemon's own pokemon_model item, the same one its menus
     * use), or the Master Ball when the name is not a species Cobblemon knows.
     */
    public static ItemStack pokemonIcon(String name) {
        String full = name == null ? "" : name.strip();
        ItemStack found = speciesIcon(full);
        if (found == null && full.contains(" ")) {
            // "Zapdos de Galar" and the like: the first word is the species.
            found = speciesIcon(full.substring(0, full.indexOf(' ')));
        }
        return found == null ? legendIcon() : found;
    }

    private static ItemStack speciesIcon(String name) {
        String key = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (key.isEmpty()) {
            return null;
        }
        ItemStack icon = POKEMON_ICONS.computeIfAbsent(key, k -> {
            try {
                Class<?> species = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
                Object sp = species.getMethod("getByName", String.class).invoke(null, k);
                if (sp == null) {
                    return ItemStack.EMPTY;
                }
                Class<?> item = Class.forName("com.cobblemon.mod.common.item.PokemonItem");
                Object companion = item.getField("Companion").get(null);
                Class<?> spClass = Class.forName("com.cobblemon.mod.common.pokemon.Species");
                Object stack = companion.getClass().getMethod("from", spClass, String[].class)
                        .invoke(companion, sp, new String[0]);
                return stack instanceof ItemStack s ? s : ItemStack.EMPTY;
            } catch (Throwable t) {
                return ItemStack.EMPTY;
            }
        });
        return icon.isEmpty() ? null : icon;
    }

    public static int[] breedRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.breedX, cfg.breedY, noticeW(cfg.breedScale), noticeH(cfg.breedScale), sw, sh);
    }

    public static int[] msgRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.msgX, cfg.msgY, toastBoxW(), toastBoxH(), sw, sh);
    }

    // ---- fixed "pending" pill: unread private messages, stays until they are read ----

    public static final int PEND_H = 16;

    public static String pendingText(int count) {
        String key = panelKey == null ? "G" : panelKey.getBoundKeyLocalizedText().getString();
        return count + (count == 1 ? " privado pendiente" : " privados pendientes") + " \u00b7 " + key;
    }

    public static int pendingW(TextRenderer tr, int count) {
        return tr.getWidth(pendingText(count)) + 24;
    }

    /** Player who sent the newest unread private message, or null. */
    public static String pendingSender() {
        ChatEntry last = ChatUtilitiesCore.lastMessageNotice;
        if (last != null && ChatUtilitiesCore.LOG.unreadPrivate(last.peer()) > 0) {
            return last.peer();
        }
        for (String p : ChatUtilitiesCore.LOG.peers()) {
            if (ChatUtilitiesCore.LOG.unreadPrivate(p) > 0) {
                return p;
            }
        }
        return null;
    }

    public static int[] pendingRect(int sw, int sh, int w) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.pendX, cfg.pendY, Math.round(w * cfg.pendScale), Math.round(PEND_H * cfg.pendScale), sw, sh);
    }

    /**
     * Box with slightly rounded corners, the head of the newest sender and "3 privados pendientes \u00b7 G"; a thin
     * pulsing bar on the left draws the eye.
     */
    public static void drawPending(DrawContext c, TextRenderer tr, int px, int py, int count, String sender, float alpha) {
        var pm = c.getMatrices();
        pm.push();
        pm.translate(px, py, 0);
        float ps = ModConfig.get().pendScale;
        pm.scale(ps, ps, 1f);
        drawPendingAt(c, tr, 0, 0, count, sender, alpha);
        pm.pop();
    }

    private static void drawPendingAt(DrawContext c, TextRenderer tr, int x, int y, int count, String sender, float alpha) {
        int a = Math.round(alpha * 255);
        int w = pendingW(tr, count);
        int color = MessageType.PRIVATE_IN.color;
        Theme.round(c, x + 1, y + 2, w, PEND_H, Theme.R_SMALL, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, x, y, w, PEND_H, Theme.R_SMALL, Theme.withAlpha(Theme.BASE, (int) (a * 0.9f)),
                Theme.withAlpha(color, (int) (a * 0.75f)));
        xmasCard(c, x, y, w, a);
        double pulse = 0.45 + 0.55 * Math.abs(Math.sin(System.currentTimeMillis() / 400.0));
        c.fill(x + 2, y + 3, x + 4, y + PEND_H - 3, Theme.withAlpha(color, (int) (a * pulse)));
        if (alpha > 0.4f && sender != null) {
            PlayerSkinDrawer.draw(c, chatutilities.core.players.PlayerHeads.get(sender), x + 6, y + 4, 8);
        }
        if (a >= 30) {
            c.drawText(tr, pendingText(count), x + 18, y + 4, Theme.withAlpha(Theme.TEXT, a), false);
        }
    }

    /** Height of the clan anchor slot (the newest message sits here), after the scale. */
    public static int clanHeight() {
        return Math.round(TOAST_H * clanScale());
    }

    /** Clan viewer box: right above the vanilla chat when attached, otherwise the saved position. */
    public static int[] clanRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        if (cfg.clanAttach) {
            MinecraftClient mc = MinecraftClient.getInstance();
            var chat = mc.inGameHud.getChatHud();
            double scale = chat.getChatScale();
            int chatTop = sh - 40 - (int) Math.ceil(chat.getHeight() * scale);
            return new int[]{2, Math.max(0, chatTop - 6 - clanHeight())};
        }
        return rect(cfg.clanX, cfg.clanY, clanBoxW(), clanHeight(), sw, sh);
    }

    /** Width chosen in the settings; 0 means "same as the vanilla chat" (or CLAN_W when free). */
    public static int clanWidth() {
        int chosen = ModConfig.get().clanWidth;
        if (chosen > 0) {
            return chosen;
        }
        if (ModConfig.get().clanAttach) {
            var chat = MinecraftClient.getInstance().inGameHud.getChatHud();
            return Math.max(160, (int) Math.ceil((chat.getWidth() + 8) * chat.getChatScale()));
        }
        return CLAN_W;
    }

    private static int[] rect(float fx, float fy, int w, int h, int sw, int sh) {
        int x = Math.round(fx * Math.max(0, sw - w));
        int y = Math.round(fy * Math.max(0, sh - h));
        return new int[]{x, y};
    }

    /**
     * Legendary cards, drawn in a late HUD pass (after Jade, JEI and other mods' overlays) and
     * lifted in depth, so a block tooltip at the top of the screen never covers them.
     */
    public static void renderLegends(DrawContext c) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) {
            // No cards now: the server's own bars must be seen.
            chatutilities.core.legend.Legends.noneShown();
            return;
        }
        if (mc.currentScreen instanceof chatutilities.ui.HudEditorScreen) {
            // The editor draws its own sample card there; the server's bars stay as they were.
            return;
        }
        ModConfig cfg = ModConfig.get();
        int sw = c.getScaledWindowWidth();
        int sh = c.getScaledWindowHeight();
        long now = System.currentTimeMillis();
        var lm = c.getMatrices();
        lm.push();
        lm.translate(0, 0, 1000);
        var cards = chatutilities.core.legend.Legends.cards(now);
        if (cfg.legendNotice && !chatutilities.core.info.Place.quiet()) {
            drawLegendList(c, mc.textRenderer, legendRect(sw, sh), sh, cfg.legScale, cards, now);
        } else {
            for (var e : cards) {
                e.shown = false;
            }
        }
        lm.pop();
    }

    public static void render(DrawContext c, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden) {
            return;
        }
        ModConfig cfg = ModConfig.get();
        int sw = c.getScaledWindowWidth();
        int sh = c.getScaledWindowHeight();
        if (mc.currentScreen != null) {
            return;
        }
        if (cfg.clanViewer) {
            if (cfg.clanHeads) {
                drawClanHeads(c, mc.textRenderer, sw, sh, false);
            } else {
                drawClanViewer(c, mc.textRenderer, sw, sh, false);
            }
        }
        renderQuick(c);
        renderWelcome(c, mc.textRenderer);
        renderUpdateNotice(c, mc.textRenderer);
        if (chatutilities.core.info.Place.quiet()) {
            // In the server's lobby: no notices (everything is still kept in the panel).
            return;
        }
        long now = System.currentTimeMillis();
        long window = cfg.notificationSeconds * 1000L;
        String hint = panelKey == null ? "" : "Pulsa " + panelKey.getBoundKeyLocalizedText().getString() + " para responder";

        List<TeleportTracker.Request> pending = ChatUtilitiesCore.TELEPORTS.pending();
        boolean tpShown = cfg.tpNotifications && !pending.isEmpty() && now - ChatUtilitiesCore.lastTpNotice < window;
        RaidParty.Invite invite = RaidParty.invite();
        // Stays until the invitation is accepted or expires (90 s), with a countdown.
        long raidWindow = RaidParty.INVITE_MS;
        if (cfg.raidInviteNotice && invite != null && now - invite.time() < raidWindow) {
            int[] r = tpRect(sw, sh);
            String what = invite.stars() + "★" + (invite.pokemon().isEmpty() ? "" : " " + invite.pokemon());
            long left = Math.max(0, (raidWindow - (now - invite.time())) / 1000);
            String key = panelKey == null ? "" : panelKey.getBoundKeyLocalizedText().getString();
            drawSlideToast(c, mc.textRenderer, r[0], r[1] + (tpShown ? tpBoxH() + 6 : 0), toastW(), tpScale(), Theme.GOLD,
                    "INVITACIÓN A RAID · " + invite.from(),
                    what + (key.isEmpty() ? "" : " · Pulsa " + key + " para aceptar") + " · " + left + "s",
                    invite.from(), now - RaidParty.inviteNoticeAt(), raidWindow - (RaidParty.inviteNoticeAt() - invite.time()));
        }
        if (tpShown) {
            TeleportTracker.Request last = pending.get(pending.size() - 1);
            int[] r = tpRect(sw, sh);
            // "Nombre quiere ir hacia ti" / "Pulsa G para responder".
            String label = last.kind().label;
            String title = last.nick() + " " + Character.toLowerCase(label.charAt(0)) + label.substring(1);
            String line = (hint.isEmpty() ? "" : hint + ".") + (pending.size() > 1 ? " +" + (pending.size() - 1) + " más" : "");
            drawSlideToast(c, mc.textRenderer, r[0], r[1], toastW(), tpScale(),
                    last.kind() == TeleportTracker.Kind.TO_YOU ? Theme.INFO : Theme.WARN,
                    title, line.strip(), last.nick(), now - ChatUtilitiesCore.lastTpNotice, window);
        }

        ChatEntry msg = ChatUtilitiesCore.lastMessageNotice;
        if (cfg.messageNotifications && msg != null && msg.type() == MessageType.PRIVATE_IN
                && now - ChatUtilitiesCore.lastMessageNoticeAt < window + 7_500L) {
            int unread = ChatUtilitiesCore.LOG.unreadPrivate();
            if (unread > 0) {
                int[] r = msgRect(sw, sh);
                String title = "PRIVADO · " + msg.sender() + (unread > 1 ? "  +" + (unread - 1) : "");
                drawSlideToast(c, mc.textRenderer, r[0], r[1], msg.type().color, title, msg.body(), msg.sender(),
                        now - ChatUtilitiesCore.lastMessageNoticeAt, window);
            }
        }

        // Friend request or "new PC" alert of the friends system.
        long frAt = chatutilities.core.friends.FriendsService.lastIncomingAt();
        long frWindow = window + 4_000L;
        if (cfg.friendNotice && frAt > 0 && now - frAt < frWindow) {
            int[] r = friendRect(sw, sh);
            String who = chatutilities.core.friends.FriendsService.lastIncomingName();
            var kind = chatutilities.core.friends.FriendsService.lastIncomingKind();
            int waiting = chatutilities.core.friends.FriendsService.pendingAtLogin();
            String key = panelKey == null ? "" : " \u00b7 Pulsa " + panelKey.getBoundKeyLocalizedText().getString();
            String title = switch (kind) {
                case DEVICE -> "AMIGOS \u00b7 AVISO";
                case ACCEPTED -> "NUEVO AMIGO";
                case PENDING -> waiting > 1 ? "SOLICITUDES DE AMISTAD" : "SOLICITUD DE AMISTAD";
                case REQUEST -> "SOLICITUD DE AMISTAD";
            };
            String line = switch (kind) {
                case DEVICE -> "Tu cuenta entr\u00f3 desde otro equipo";
                case ACCEPTED -> who + " acept\u00f3 tu solicitud";
                case PENDING -> waiting > 1 ? "Tienes " + waiting + " solicitudes esperando" : who + " quiere ser tu amigo";
                case REQUEST -> who + " quiere ser tu amigo";
            } + (kind == chatutilities.core.friends.FriendsService.IncomingKind.ACCEPTED ? "" : key);
            drawSlideToast(c, mc.textRenderer, r[0], r[1], toastW(), cfg.frScale, who.isEmpty() ? Theme.WARN : FRIEND_COLOR,
                    title, line, who, now - frAt, frWindow);
        }

        // Breeding notice (started, eggs waiting, collected, hatched).
        chatutilities.core.breeding.Breeding.Notice bn = chatutilities.core.breeding.Breeding.notice();
        if (cfg.breedNotices && bn != null && now - bn.at() < window + 2_000L) {
            int[] r = breedRect(sw, sh);
            ItemStack icon = switch (bn.kind()) {
                case HATCHED, COLLECTED, READY_MANY -> chatutilities.ui.Art.of("eclosionar");
                default -> chatutilities.ui.Art.of("guarderia");
            };
            long life = life(Layout.of(mc.textRenderer, bn.title(), bn.line(), toastW()), window);
            drawNotice(c, mc.textRenderer, r[0], r[1], toastW(), cfg.breedScale, Theme.ACCENT, bn.title(), bn.line(), "",
                    now - bn.at(), life, icon);
        }
        // Comercio: trade board notices (a note waits on screen until Recados is opened; "Busco"
        // matches fade), then new offers. Their own place, apart from the breeding notice.
        chatutilities.core.trade.Trade.Notice nn = chatutilities.core.trade.Trade.noteNotice();
        chatutilities.core.trade.Trade.Notice tn = chatutilities.core.trade.Trade.notice();
        boolean tradeShown = nn != null || tn != null && now - tn.at() < window + 2_000L;
        if (nn != null) {
            int[] r = shopRect(sw, sh);
            drawNotice(c, mc.textRenderer, r[0], r[1], toastW(), cfg.shopScale, Theme.ACCENT, nn.title(), nn.line(), "",
                    Math.min(now - nn.at(), 1_000L), Long.MAX_VALUE / 4, new ItemStack(Items.WRITABLE_BOOK));
        } else if (tradeShown) {
            int[] r = shopRect(sw, sh);
            long life = life(Layout.of(mc.textRenderer, tn.title(), tn.line(), toastW()), window);
            drawNotice(c, mc.textRenderer, r[0], r[1], toastW(), cfg.shopScale, Theme.ACCENT, tn.title(), tn.line(), "",
                    now - tn.at(), life, new ItemStack(Items.SPYGLASS));
        }
        // Group messages: their own place, look and size.
        chatutilities.core.Notices.Notice grp = chatutilities.core.Notices.get(chatutilities.core.Notices.Kind.GROUP);
        if (grp != null && now - grp.at() < window + 2_000L) {
            int[] r = groupRect(sw, sh);
            int colon = grp.line().indexOf(':');
            String who = colon > 0 && colon <= 16 ? grp.line().substring(0, colon) : "";
            String head = who.matches("[A-Za-z0-9_]{3,16}") ? who : "#item:pasture";
            drawSlideToast(c, mc.textRenderer, r[0], r[1], toastW(), cfg.grpScale, GROUP_COLOR, grp.title(), grp.line(),
                    head, now - grp.at(), window);
        }
        // Comercio offers (when no trade board notice holds that place), Protecciones, Eventos and
        // Twitch: each in its own place.
        if (!tradeShown) {
            kindNotice(c, mc.textRenderer, chatutilities.core.Notices.Kind.LISTING, shopRect(sw, sh), cfg.shopScale, now, window);
        }
        kindNotice(c, mc.textRenderer, chatutilities.core.Notices.Kind.PROTECTION, protRect(sw, sh), cfg.protScale, now, window);
        kindNotice(c, mc.textRenderer, chatutilities.core.Notices.Kind.EVENT, eventRect(sw, sh), cfg.evtScale, now, window);
        // A friend is in a raid with room: the panel key opens Raids, Mi sala, with a Unirme button.
        chatutilities.core.Notices.Notice fr = chatutilities.core.Notices.get(chatutilities.core.Notices.Kind.RAID);
        if (fr != null && now - fr.at() < window + 4_000L) {
            int[] r = friendRaidRect(sw, sh);
            String key = panelKey == null ? "" : " \u00b7 Pulsa " + panelKey.getBoundKeyLocalizedText().getString() + " para unirte";
            // A notice that grows to as many lines as its text needs, so nothing is cut.
            drawNotice(c, mc.textRenderer, r[0], r[1], toastW(), cfg.fraidScale, 0xFFFFD34D, fr.title(), fr.line() + key,
                    chatutilities.core.friends.FriendsService.raidFriend(), now - fr.at(), window + 4_000L);
        }
        if (cfg.breedTimer) {
            drawBreedTimer(c, mc.textRenderer, sw, sh, false);
        }
        renderEggReady(c, mc.textRenderer, sw, sh, now);

        int pendingCount = ChatUtilitiesCore.LOG.unreadPrivate();
        if (cfg.pendingPill && pendingCount > 0) {
            int[] r = pendingRect(sw, sh, pendingW(mc.textRenderer, pendingCount));
            drawPending(c, mc.textRenderer, r[0], r[1], pendingCount, pendingSender(), 1f);
        }

    }



    /** Event notices stay a little longer: they say something is about to start. */
    private static void kindNotice(DrawContext c, TextRenderer tr, chatutilities.core.Notices.Kind kind, int[] r, float s,
                                   long now, long window) {
        chatutilities.core.Notices.Notice n = chatutilities.core.Notices.get(kind);
        if (n == null) {
            return;
        }
        long life = life(Layout.of(tr, n.title(), n.line(), toastW()), window)
                + (kind == chatutilities.core.Notices.Kind.EVENT ? 4_000L : 0L);
        if (now - n.at() >= life + 2_000L) {
            return;
        }
        boolean live = kind == chatutilities.core.Notices.Kind.LIVE;
        ItemStack icon = switch (kind) {
            case LISTING -> chatutilities.ui.Art.of("comercio");
            case EVENT -> chatutilities.ui.Art.of("cohete");
            default -> chatutilities.ui.Art.of("protecciones");
        };
        drawNotice(c, tr, r[0], r[1], toastW(), s, live ? TWITCH : kind == chatutilities.core.Notices.Kind.EVENT ? Theme.GOLD : Theme.ACCENT,
                n.title(), n.line(), live ? chatutilities.core.live.Twitch.NAME : "", now - n.at(), life, live ? null : icon);
    }

    // ---- breeding timers: one short line per slot, top left by default ----

    private static final int TIMER_LINE = 18;

    private static List<String[]> timerLines(boolean preview) {
        List<String[]> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        if (preview) {
            out.add(new String[]{"1", "12:34", "0"});
            out.add(new String[]{"2", "Listo", "1"});
            return out;
        }
        for (chatutilities.core.breeding.Breeding.Slot s : chatutilities.core.breeding.Breeding.slots()) {
            boolean ready = s.ready() || s.left(now) == 0;
            out.add(new String[]{Integer.toString(s.index() + 1),
                    ready ? "Listo" : chatutilities.core.breeding.Breeding.format(s.left(now)), ready ? "1" : "0"});
        }
        return out;
    }

    /** Size of the timer box for {@code lines} lines. */
    public static int[] timerSize(TextRenderer tr, int lines) {
        int w = 4 + 16 + 4 + tr.getWidth("00:00") + 6;
        return new int[]{w, 3 + Math.max(1, lines) * TIMER_LINE + 1};
    }

    public static int[] timerRect(int sw, int sh, int w, int h) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.timerX, cfg.timerY, w, h, sw, sh);
    }

    /** One row per slot: the egg sprite (breeding or ready) and "12:34" or "Listo"; hidden when no slot is breeding. */
    public static void drawBreedTimer(DrawContext c, TextRenderer tr, int sw, int sh, boolean preview) {
        List<String[]> lines = timerLines(preview);
        int readyRows = 0;
        for (String[] l : lines) {
            if (l[2].equals("1")) {
                readyRows++;
            }
        }
        // Eggs the server said are waiting but no "Listo" row shows them: an egg tile with a red count.
        int waiting = preview ? 0 : chatutilities.core.breeding.Breeding.waiting();
        boolean tile = readyRows == 0 && waiting > 0;
        if (lines.isEmpty() && !tile) {
            return;
        }
        int[] size = timerSize(tr, lines.size());
        float ts = ModConfig.get().timerScale;
        int fullH = (lines.isEmpty() ? 0 : size[1] + 3) + (tile ? EGG_TILE + 4 : 0);
        int[] r = timerRect(sw, sh, Math.round(size[0] * ts), Math.round(fullH * ts));
        var tm = c.getMatrices();
        tm.push();
        tm.translate(r[0], r[1], 0);
        tm.scale(ts, ts, 1f);
        if (tile) {
            drawEggTile(c, tr, 0, lines.isEmpty() ? 0 : size[1] + 3, waiting);
        }
        if (lines.isEmpty()) {
            tm.pop();
            return;
        }
        int x = 0;
        int y = 0;
        Theme.box(c, x, y, size[0], size[1], Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xB8),
                Theme.withAlpha(Theme.EDGE, 0x55));
        int ly = y + 3;
        for (String[] l : lines) {
            boolean ready = l[2].equals("1");
            c.drawItem(ready ? chatutilities.ui.Icons.eggReady() : chatutilities.ui.Icons.eggBreeding(), x + 4, ly + 1);
            c.drawText(tr, l[1], x + 24, ly + 5, ready ? Theme.ACCENT : Theme.TEXT, true);
            ly += TIMER_LINE;
        }
        tm.pop();
    }

    private static final int EGG_TILE = 24;

    /** Egg on a nest in a dark tile, with a red badge that says how many eggs wait. */
    private static void drawEggTile(DrawContext c, TextRenderer tr, int x, int y, int count) {
        int t = EGG_TILE;
        Theme.round(c, x + 1, y + 2, t, t, 3, 0x55000000);
        Theme.box(c, x, y, t, t, 3, Theme.withAlpha(Theme.BASE, 0xE0), Theme.withAlpha(Theme.EDGE, 0x88));
        // Nest: brown bowl at the bottom.
        c.fill(x + 3, y + t - 8, x + t - 3, y + t - 4, 0xFF7A4A24);
        c.fill(x + 4, y + t - 4, x + t - 4, y + t - 3, 0xFF5A3418);
        c.fill(x + 3, y + t - 8, x + t - 3, y + t - 7, 0xFF9C6534);
        c.drawItem(chatutilities.ui.Icons.eggReady(), x + 4, y + 2);
        String n = count > 99 ? "99+" : Integer.toString(count);
        int bw = Math.max(9, tr.getWidth(n) + 4);
        int bx = x + t - bw + 3;
        int by = y - 3;
        var m = c.getMatrices();
        m.push();
        m.translate(0, 0, 200);
        Theme.box(c, bx, by, bw, 10, 2, 0xFFE53935, 0xFFFFFFFF);
        c.drawText(tr, n, bx + (bw - tr.getWidth(n)) / 2 + 1, by + 1, 0xFFFFFFFF, false);
        m.pop();
    }

    /** "\u00a1Huevo listo!" in the middle of the screen, small, for 4 seconds. */
    private static final String EGG_TITLE = "\u00a1Huevo listo!";
    private static final String EGG_LINE = "Rec\u00f3gelo en la guarder\u00eda";
    public static final int EGG_H = 28;

    public static int eggW(TextRenderer tr) {
        return Math.max(tr.getWidth(EGG_TITLE), tr.getWidth(EGG_LINE)) + 36;
    }

    public static int[] eggRect(TextRenderer tr, int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        return rect(cfg.eggX, cfg.eggY, Math.round(eggW(tr) * cfg.eggScale), Math.round(EGG_H * cfg.eggScale), sw, sh);
    }

    /** The "Huevo listo" box at (x, y) with the given opacity (also the editor preview). */
    public static void drawEggBox(DrawContext c, TextRenderer tr, int ex, int ey, float alpha) {
        var em = c.getMatrices();
        em.push();
        em.translate(ex, ey, 0);
        float es = ModConfig.get().eggScale;
        em.scale(es, es, 1f);
        drawEggAt(c, tr, 0, 0, alpha);
        em.pop();
    }

    private static void drawEggAt(DrawContext c, TextRenderer tr, int x, int y, float alpha) {
        int a = (int) (alpha * 255);
        int w = eggW(tr);
        int h = EGG_H;
        Theme.round(c, x + 1, y + 2, w, h, Theme.R_PANEL, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, x, y, w, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, (int) (a * 0.92f)),
                Theme.withAlpha(Theme.EDGE, (int) (a * 0.34f)));
        xmasCard(c, x, y, w, a);
        if (alpha > 0.4f) {
            c.drawItem(chatutilities.ui.Icons.eggReady(), x + 7, y + 6);
        }
        if (a >= 30) {
            c.drawText(tr, EGG_TITLE, x + 28, y + 5, Theme.withAlpha(Theme.ACCENT, a), false);
            c.drawText(tr, EGG_LINE, x + 28, y + 16, Theme.withAlpha(Theme.MUTED, a), false);
        }
    }

    private static void renderEggReady(DrawContext c, TextRenderer tr, int sw, int sh, long now) {
        long at = chatutilities.core.breeding.Breeding.eggReadyAt();
        long life = 4_000L;
        if (at <= 0 || now - at > life || !ModConfig.get().eggReadyNotice) {
            return;
        }
        long age = now - at;
        float in = easeOut(age / 250f);
        float out = Math.min(1f, (life - age) / 500f);
        float alpha = Math.max(0f, Math.min(in, out));
        if (alpha < 0.03f) {
            return;
        }
        int[] r = eggRect(tr, sw, sh);
        drawEggBox(c, tr, r[0], r[1] - Math.round((1f - in) * 8f), alpha);
    }

    public static String stars(int n) {
        return "★".repeat(Math.max(0, Math.min(5, n)));
    }

    private static float fade(long now, long start, long window) {
        long age = now - start;
        float in = Math.min(1f, age / 150f);
        float out = Math.min(1f, (window - age) / 400f);
        return Math.max(0f, Math.min(in, out));
    }

    private static final long WELCOME_MS = 12_000L;
    private static long welcomeAt;

    /**
     * Shown once after installing: top-left card that tells which key opens the panel. It slides
     * in from the left, stays 12 seconds and is not shown again (config "welcomeShown").
     */
    private static long updateNoticeAt;

    /** "Actualización disponible" card, top left, once per session for 12 seconds. */
    static void renderUpdateNotice(DrawContext c, TextRenderer tr) {
        if (chatutilities.core.update.Updater.state() != chatutilities.core.update.Updater.State.AVAILABLE
                || !ModConfig.get().welcomeShown) {
            return;
        }
        long now = System.currentTimeMillis();
        if (updateNoticeAt == 0) {
            updateNoticeAt = now;
        }
        long age = now - updateNoticeAt;
        if (age > WELCOME_MS) {
            return;
        }
        String key = panelKey == null ? "H" : panelKey.getBoundKeyLocalizedText().getString();
        topLeftCard(c, tr, "⬇ v" + chatutilities.core.update.Updater.latestVersion(),
                "Pulsa " + key, age, chatutilities.ui.Art.of("buscar_version"));
    }

    /** Card that slides in from the left at the top-left corner and fades out (welcome, update). */
    private static void topLeftCard(DrawContext c, TextRenderer tr, String title, String line, long age, ItemStack icon) {
        float in = Math.min(1f, age / 300f);
        float out = Math.min(1f, (WELCOME_MS - age) / 500f);
        float alpha = Math.max(0f, Math.min(in, out));
        if (alpha < 0.03f) {
            return;
        }
        int w = Math.max(tr.getWidth(title), tr.getWidth(line)) + 38;
        int h = 30;
        int x = 6 - Math.round((1f - in) * (w + 6));
        int y = 6;
        int a = (int) (alpha * 255);
        Theme.round(c, x + 1, y + 2, w, h, Theme.R_PANEL, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, x, y, w, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, (int) (a * 0.92f)),
                Theme.withAlpha(Theme.ACCENT, (int) (a * 0.7f)));
        xmasCard(c, x, y, w, a);
        Theme.round(c, x + 3, y + 5, 2, h - 10, 1, Theme.withAlpha(Theme.ACCENT, a));
        if (alpha > 0.4f) {
            chatutilities.ui.Art.draw(c, icon, x + 9, y + 7);
        }
        if (a >= 30) {
            c.drawText(tr, title, x + 30, y + 6, Theme.withAlpha(Theme.ACCENT, a), false);
            c.drawText(tr, line, x + 30, y + 17, Theme.withAlpha(Theme.TEXT, a), false);
        }
    }

    static void renderWelcome(DrawContext c, TextRenderer tr) {
        ModConfig cfg = ModConfig.get();
        if (cfg.welcomeShown) {
            return;
        }
        long now = System.currentTimeMillis();
        if (welcomeAt == 0) {
            welcomeAt = now;
        }
        long age = now - welcomeAt;
        if (age > WELCOME_MS) {
            cfg.welcomeShown = true;
            ModConfig.save();
            return;
        }
        float in = Math.min(1f, age / 300f);
        float out = Math.min(1f, (WELCOME_MS - age) / 500f);
        float alpha = Math.max(0f, Math.min(in, out));
        if (alpha < 0.03f) {
            return;
        }
        String key = panelKey == null ? "H" : panelKey.getBoundKeyLocalizedText().getString();
        String title = "☀ ChatUtilities DiosesMon instalado";
        String line = "Pulsa " + key + " para abrir el panel";
        int w = Math.max(tr.getWidth(title), tr.getWidth(line)) + 38;
        int h = 30;
        int x = 6 - Math.round((1f - in) * (w + 6));
        int y = 6;
        int a = (int) (alpha * 255);
        Theme.round(c, x + 1, y + 2, w, h, Theme.R_PANEL, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, x, y, w, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, (int) (a * 0.92f)),
                Theme.withAlpha(Theme.ACCENT, (int) (a * 0.7f)));
        xmasCard(c, x, y, w, a);
        Theme.round(c, x + 3, y + 5, 2, h - 10, 1, Theme.withAlpha(Theme.ACCENT, a));
        if (alpha > 0.4f) {
            chatutilities.ui.Art.draw(c, chatutilities.ui.Art.of("general"), x + 9, y + 7);
        }
        if (a >= 30) {
            c.drawText(tr, title, x + 30, y + 6, Theme.withAlpha(Theme.ACCENT, a), false);
            c.drawText(tr, line, x + 30, y + 17, Theme.withAlpha(Theme.TEXT, a), false);
        }
    }

    /** "Te pusiste AFK" / "Hambre restaurada": small pill at the top that floats in and fades out. */
    public static void renderQuick(DrawContext c) {
        ChatUtilitiesCore.QuickNotice q = ChatUtilitiesCore.quickNotice;
        if (q == null) {
            return;
        }
        long age = System.currentTimeMillis() - q.at();
        long life = 3000L;
        if (age < 0 || age > life) {
            return;
        }
        float in = Math.min(1f, age / 220f);
        float out = Math.min(1f, (life - age) / 500f);
        float alpha = Math.max(0f, Math.min(in, out));
        if (alpha < 0.03f) {
            return;
        }
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int a = (int) (alpha * 255);
        int w = tr.getWidth(q.text()) + 36;
        int h = 22;
        int x = (c.getScaledWindowWidth() - w) / 2;
        int y = 22 - Math.round((1f - in) * 10f) - Math.round((1f - out) * 6f);
        int accent = switch (q.kind()) {
            case AFK_ON, WAIT -> Theme.WARN;
            case NO -> Theme.DANGER;
            default -> Theme.SUCCESS;
        };
        Theme.round(c, x + 1, y + 2, w, h, h / 2, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, x, y, w, h, h / 2, Theme.withAlpha(Theme.BASE, (int) (a * 0.9f)), Theme.withAlpha(accent, (int) (a * 0.6f)));
        if (alpha > 0.4f) {
            chatutilities.ui.Art.draw(c, switch (q.kind()) {
                case HATCH -> chatutilities.ui.Art.of("eclosionar");
                case INFO -> new ItemStack(Items.BOOK);
                case FEED -> chatutilities.ui.Art.of("comer");
                case PAID -> chatutilities.ui.Art.of("pagos");
                case HEAL -> chatutilities.ui.Art.of("curarme");
                case TEAM -> chatutilities.ui.Art.of("curar_pokemon");
                case REPAIR -> chatutilities.ui.Art.of("reparar_todo");
                case WAIT -> new ItemStack(Items.CLOCK);
                case NIGHT -> new ItemStack(Items.ENDER_EYE);
                case NO -> new ItemStack(Items.BARRIER);
                default -> chatutilities.ui.Art.of("modo_afk");
            }, x + 7, y + 3);
        }
        if (a >= 30) {
            c.drawText(tr, q.text(), x + 27, y + 7, Theme.withAlpha(Theme.TEXT, a), false);
        }
    }

    /** Milliseconds each clan message stays on screen. */
    public static final long CLAN_LINE_MS = 10_000L;
    private static final int STACK_GAP = 4;

    static net.minecraft.client.util.SkinTextures skinOf(String name) {
        PlayerListEntry entry = name == null || name.isEmpty() ? null : PlayerDirectory.entry(name);
        return entry != null ? entry.getSkinTextures()
                : net.minecraft.client.util.DefaultSkinHelper.getSkinTextures(java.util.UUID.nameUUIDFromBytes(
                ("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    // ---- clan feed: at most N messages on screen, the rest wait their turn ----

    /** A visible clan notice: when it appeared and, if a newer one pushed it out, its shortened life. */
    private static final class Shown {
        final ChatEntry entry;
        final long shownAt;
        long forcedLife = -1;

        Shown(ChatEntry entry, long shownAt) {
            this.entry = entry;
            this.shownAt = shownAt;
        }
    }

    /** A visible message is replaced only after it has been on screen at least this long. */
    public static final long CLAN_MIN_SHOW_MS = 2_000L;
    private static final List<Shown> clanShown = new ArrayList<>();
    private static final java.util.ArrayDeque<ChatEntry> clanWaiting = new java.util.ArrayDeque<>();
    private static final java.util.Set<ChatEntry> clanSeen = new java.util.HashSet<>();
    /** Messages older than this (history loaded from disk, before joining) are never shown. */
    private static long clanSince = System.currentTimeMillis();

    private static long clanLife(TextRenderer tr, Shown s, int width) {
        if (s.forcedLife > 0) {
            return s.forcedLife;
        }
        return life(Layout.of(tr, "X", s.entry.body(), width), CLAN_LINE_MS);
    }

    private static void updateClanFeed(TextRenderer tr, long now, int width) {
        int max = ModConfig.get().clanMaxShown;
        for (ChatEntry e : ChatUtilitiesCore.LOG.tail(ChatLog.Channel.CLAN, 20)) {
            // Only fresh messages, each once. Anything older than 30 s is never queued, so
            // forgetting old entries below can never bring a message back (that caused a loop).
            // Your own clan/alliance messages are never shown on screen (only in the panel).
            boolean mine = e.fromMe() || e.sender().equalsIgnoreCase(ChatUtilitiesCore.self());
            if (!mine && e.time() >= clanSince && now - e.time() < 30_000L
                    && !ChatUtilitiesCore.LOG.readInPanel(e) && clanSeen.add(e)) {
                clanWaiting.add(e);
            }
        }
        clanSeen.removeIf(e -> now - e.time() > 120_000L);
        clanWaiting.removeIf(e -> now - e.time() > 60_000L);
        clanShown.removeIf(s -> now - s.shownAt > clanLife(tr, s, width) || ChatUtilitiesCore.LOG.readInPanel(s.entry));
        clanWaiting.removeIf(ChatUtilitiesCore.LOG::readInPanel);
        while (!clanWaiting.isEmpty() && clanShown.size() < max) {
            clanShown.add(new Shown(clanWaiting.poll(), now));
        }
        if (!clanWaiting.isEmpty() && !clanShown.isEmpty()) {
            // Full: the oldest visible message closes once it has been seen for 2 s, then the next one comes in.
            Shown oldest = clanShown.get(0);
            long age = now - oldest.shownAt;
            long closing = Arrival.HIDE + Arrival.STAY + Arrival.FADE;
            if (age >= CLAN_MIN_SHOW_MS && clanLife(tr, oldest, width) > age + closing) {
                oldest.forcedLife = age + closing;
            }
        }
    }

    /**
     * Clan chat, one notice per message with the same arrival animation as private messages.
     * The newest is at the bottom (the anchor slot) and older ones stack upwards, up to the
     * configured number; allied clans are shown in blue with their tag.
     *
     * @param preview draw numbered sample slots, without expiring (position editor)
     */
    public static void drawClanViewer(DrawContext c, TextRenderer tr, int sw, int sh, boolean preview) {
        int width = clanWidth();
        float scale = clanScale();
        int[] r = clanRect(sw, sh);
        int bottom = r[1] + clanHeight();
        int gap = Math.round(STACK_GAP * scale);
        if (preview) {
            // One sample per slot so you can see where every message will appear.
            int max = ModConfig.get().clanMaxShown;
            int y = bottom;
            for (int i = 0; i < max; i++) {
                y -= clanHeight();
                String title = i == 0 ? "CLAN · Mensaje más nuevo" : "CLAN · Mensaje " + (i + 1);
                drawNotice(c, tr, r[0], y, width, scale, MessageType.CLAN.color, title, "Vista previa", "",
                        2_000L, Long.MAX_VALUE / 4);
                y -= gap;
            }
            return;
        }
        long now = System.currentTimeMillis();
        updateClanFeed(tr, now, width);
        int y = bottom;
        for (int i = clanShown.size() - 1; i >= 0; i--) {
            Shown s = clanShown.get(i);
            ChatEntry e = s.entry;
            long age = now - s.shownAt;
            long lifeMs = clanLife(tr, s, width);
            boolean ally = ChatLog.isAlly(e);
            String title = (ally ? "[" + e.tag() + "] " : "") + e.sender();
            int th = noticeHeight(tr, e.body(), width, scale, age, lifeMs);
            if (th <= 0) {
                continue;
            }
            y -= th;
            if (y < 0) {
                break;
            }
            drawNotice(c, tr, r[0], y, width, scale, ally ? ALLY_COLOR : MessageType.CLAN.color, title, e.body(),
                    e.sender(), age, lifeMs);
            y -= gap;
        }
    }

    // ---- clan viewer, "only heads" mode ----

    public static final int FRIEND_COLOR = 0xFFF472B6;
    /** Sender -> {unread count, 1 if allied clan}, in order of arrival. */
    private static final java.util.LinkedHashMap<String, int[]> clanHeads = new java.util.LinkedHashMap<>();
    private static long clanHeadsLast;
    private static final int HEAD = 14;

    private static void updateClanHeads(long now) {
        for (ChatEntry e : ChatUtilitiesCore.LOG.tail(ChatLog.Channel.CLAN, 20)) {
            boolean mine = e.fromMe() || e.sender().equalsIgnoreCase(ChatUtilitiesCore.self());
            if (!mine && e.time() >= clanSince && now - e.time() < 30_000L
                    && !ChatUtilitiesCore.LOG.readInPanel(e) && clanSeen.add(e)) {
                boolean ally = ChatLog.isAlly(e);
                // The newest sender goes to the end, so it is drawn on top of the pile.
                int[] v = clanHeads.remove(e.sender());
                if (v == null) {
                    v = new int[]{0, ally ? 1 : 0};
                }
                v[0]++;
                clanHeads.put(e.sender(), v);
                clanHeadsLast = now;
            }
        }
        clanSeen.removeIf(e -> now - e.time() > 120_000L);
        // Gone once read in the panel, or a while after the last message.
        long hold = Math.max(15_000L, ModConfig.get().notificationSeconds * 3_000L);
        boolean read = ChatUtilitiesCore.LOG.unreadClan() + ChatUtilitiesCore.LOG.unreadAlly() == 0;
        if (read || now - clanHeadsLast > hold) {
            clanHeads.clear();
        }
    }

    /** Heads drawn in the pile at most, and how far each one sits from the next. */
    private static final int PILE = 3;
    private static final int PILE_STEP = 4;

    /** Size of the heads pile (with room for the count), after the clan scale. */
    public static int[] headsSize() {
        float scale = clanScale();
        int size = Math.round(HEAD * scale);
        int step = Math.round(PILE_STEP * scale);
        return new int[]{size + (PILE - 1) * step + 6 + Math.round(10 * scale), size + (PILE - 1) * step + 6};
    }

    public static int[] headsRect(int sw, int sh) {
        ModConfig cfg = ModConfig.get();
        int[] s = headsSize();
        if (cfg.clanAttach) {
            int[] c = clanRect(sw, sh);
            return new int[]{c[0], Math.max(0, c[1] + clanHeight() - s[1])};
        }
        return rect(cfg.headsX, cfg.headsY, s[0], s[1], sw, sh);
    }

    /**
     * Clan viewer without the messages: the heads of who wrote, piled one on top of the other with
     * the newest sender on top, and one number with all the messages not read yet.
     */
    public static void drawClanHeads(DrawContext c, TextRenderer tr, int sw, int sh, boolean preview) {
        float scale = clanScale();
        int size = Math.round(HEAD * scale);
        int step = Math.round(PILE_STEP * scale);
        int[] r = headsRect(sw, sh);
        java.util.List<java.util.Map.Entry<String, int[]>> list = new ArrayList<>();
        float alpha = 1f;
        if (preview) {
            String self = ChatUtilitiesCore.self();
            list.add(java.util.Map.entry(self.isEmpty() ? "Steve" : self, new int[]{3, 0}));
            list.add(java.util.Map.entry("Alex", new int[]{1, 1}));
        } else {
            long now = System.currentTimeMillis();
            updateClanHeads(now);
            list.addAll(clanHeads.entrySet());
            long hold = Math.max(15_000L, ModConfig.get().notificationSeconds * 3_000L);
            alpha = Math.max(0f, Math.min(1f, (hold - (now - clanHeadsLast)) / 600f));
        }
        if (list.isEmpty() || alpha <= 0f) {
            return;
        }
        int a = Math.round(alpha * 255);
        int total = 0;
        for (var e : list) {
            total += e.getValue()[0];
        }
        int from = Math.max(0, list.size() - PILE);
        int shown = list.size() - from;
        // Older heads sit lower-left, the newest on top at the upper right of the pile.
        int baseX = r[0] + 3;
        int baseY = r[1] + 3 + (PILE - 1) * step;
        int topX = baseX + (shown - 1) * step;
        int topY = baseY - (shown - 1) * step;
        for (int i = from; i < list.size(); i++) {
            var e = list.get(i);
            int k = i - from;
            int hx = baseX + k * step;
            int hy = baseY - k * step;
            int color = e.getValue()[1] == 1 ? ALLY_COLOR : MessageType.CLAN.color;
            Theme.round(c, hx - 2, hy - 2, size + 4, size + 4, 2, Theme.withAlpha(Theme.BASE, (int) (a * 0.85f)));
            Theme.outline(c, hx - 1, hy - 1, size + 2, size + 2, 2, Theme.withAlpha(color, a));
            if (alpha < 1f) {
                c.setShaderColor(1f, 1f, 1f, alpha);
            }
            PlayerSkinDrawer.draw(c, skinOf(e.getKey()), hx, hy, size);
            c.setShaderColor(1f, 1f, 1f, 1f);
        }
        if (a > 60) {
            int color = list.get(list.size() - 1).getValue()[1] == 1 ? ALLY_COLOR : MessageType.CLAN.color;
            Theme.badge(c, tr, topX + size + 2, topY - 4, total, color);
        }
    }

    /** Forget queued clan messages (disconnect). */
    public static void resetClanFeed() {
        clanHeads.clear();
        clanShown.clear();
        clanWaiting.clear();
        clanSeen.clear();
        clanSince = System.currentTimeMillis();
    }

    /**
     * Arrival animation shared by the clan viewer and the message toasts:
     * the head pops in, the box opens to the right and shows the message, then the message hides
     * from right to left back into the head, the head stays a moment and fades out.
     *
     * @param open      0 = only the head, 1 = fully open
     * @param headScale pop-in size of the head (0..1)
     * @param headAlpha opacity of the head and box
     * @param textAlpha opacity of the text
     */
    record Arrival(float open, float headScale, float headAlpha, float textAlpha) {
        static final long POP = 220;
        static final long GROW = 380;
        static final long HIDE = 450;
        static final long STAY = 350;
        static final long FADE = 300;

        static Arrival of(long age, long life) {
            if (age < 0 || age > life) {
                return new Arrival(0, 0, 0, 0);
            }
            float scale = easeOut(age / (float) POP);
            float grow = age < POP ? 0f : easeOut((age - POP) / (float) GROW);
            long hideStart = life - FADE - STAY - HIDE;
            float hide = age < hideStart ? 0f : easeOut((age - hideStart) / (float) HIDE);
            float open = Math.min(grow, 1f - hide);
            float fade = Math.max(0f, Math.min(1f, (life - age) / (float) FADE));
            float text = Math.max(0f, Math.min(1f, open * 1.6f - 0.4f));
            return new Arrival(open, scale, Math.min(fade, Math.min(1f, scale * 1.5f)), text);
        }
    }

    /** Player head centred on (cx, cy), scaled for the pop-in. */
    private static void drawHead(DrawContext c, String name, int cx, int cy, int size, float scale, float alpha) {
        int s = Math.max(1, Math.round(size * Math.min(1f, scale)));
        if (alpha < 1f) {
            c.setShaderColor(1f, 1f, 1f, alpha);
        }
        PlayerSkinDrawer.draw(c, skinOf(name), cx - s / 2, cy - s / 2, s);
        c.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static float easeOut(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
    }


    // ---- notices: full message, whole-notice scale ----

    /** Accent of the group notices. */
    public static final int GROUP_COLOR = 0xFF2DD4BF;
    private static final int TEXT_X = 31;
    private static final int HEAD_BOX = 32;

    /** Wrapped title and body of a notice; nothing is cut, the box grows to fit the whole message. */
    private record Layout(List<OrderedText> title, List<OrderedText> body, int height) {
        static Layout of(TextRenderer tr, String title, String line, int width) {
            int textW = Math.max(40, width - TEXT_X - 8);
            List<OrderedText> t = tr.wrapLines(Text.literal(title), textW);
            List<OrderedText> b = line == null || line.isEmpty() ? List.of() : tr.wrapLines(Text.literal(line), textW);
            int h = Math.max(TOAST_H, 7 + t.size() * 10 + 1 + b.size() * 10 + 5);
            return new Layout(t, b, h);
        }

        int lines() {
            return title.size() + body.size();
        }
    }

    /** Longer messages stay longer on screen so they can be read. */
    private static long life(Layout l, long window) {
        return window + Math.max(0, l.lines() - 2) * 1500L;
    }

    public static void drawSlideToast(DrawContext c, TextRenderer tr, int x, int y, int accent, String title,
                                      String line, String head, long age, long window) {
        drawSlideToast(c, tr, x, y, toastW(), toastScale(), accent, title, line, head, age, window);
    }

    /** Current on-screen height of a notice with an exact life (0 when not visible), used to stack. */
    static int noticeHeight(TextRenderer tr, String line, int width, float scale, long age, long lifeMs) {
        Layout l = Layout.of(tr, "X", line, width);
        Arrival an = Arrival.of(age, lifeMs);
        if (an.headAlpha() * 255 < 6) {
            return 0;
        }
        return Math.round((TOAST_H + (l.height() - TOAST_H) * an.open()) * scale);
    }

    /** Scissor in screen pixels for a rectangle given in the notice's own (unscaled) coordinates. */
    private static void clip(DrawContext c, int x, int y, float s, int l, int t, int r, int b) {
        c.enableScissor(x + (int) Math.floor(l * s), y + (int) Math.floor(t * s),
                x + (int) Math.ceil(r * s), y + (int) Math.ceil(b * s));
    }

    /**
     * Notice with the sender's head and the arrival animation. Everything (box, head and text) is
     * drawn at {@code scale}; title and message wrap to as many lines as they need.
     *
     * @param fullW width before scaling
     */
    public static void drawSlideToast(DrawContext c, TextRenderer tr, int x, int y, int fullW, float scale, int accent,
                                      String title, String line, String head, long age, long window) {
        long lifeMs = life(Layout.of(tr, title, line, fullW), window);
        drawNotice(c, tr, x, y, fullW, scale, accent, title, line, head, age, lifeMs);
    }

    /** Same as {@link #drawSlideToast} with an exact life (the clan feed shortens it when replaced). */
    static void drawNotice(DrawContext c, TextRenderer tr, int x, int y, int fullW, float scale, int accent,
                           String title, String line, String head, long age, long lifeMs) {
        drawNotice(c, tr, x, y, fullW, scale, accent, title, line, head, age, lifeMs, null);
    }

    /** Notice with an item icon in place of the head when {@code icon} is given. */
    static void drawNotice(DrawContext c, TextRenderer tr, int x, int y, int fullW, float scale, int accent,
                           String title, String line, String head, long age, long lifeMs, ItemStack icon) {
        Layout l = Layout.of(tr, title, line, fullW);
        if (age < 0 || age > lifeMs) {
            return;
        }
        Arrival an = Arrival.of(age, lifeMs);
        int a = (int) (255 * an.headAlpha());
        if (a < 6) {
            return;
        }
        // Head first (a small square box), then the box opens to the right; at the end it closes
        // from right to left back to the head, which fades out.
        int w = Math.round(HEAD_BOX + (fullW - HEAD_BOX) * an.open());
        int h = Math.round(TOAST_H + (l.height() - TOAST_H) * an.open());
        var m = c.getMatrices();
        m.push();
        m.translate(x, y, 0);
        m.scale(scale, scale, 1f);
        Theme.round(c, 1, 2, w, h, Theme.R_PANEL, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, 0, 0, w, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, (int) (a * 0.9f)),
                Theme.withAlpha(Theme.EDGE, (int) (a * 0.34f)));
        xmasCard(c, 0, 0, w, a);
        if (an.open() > 0.05f) {
            Theme.round(c, 3, 7, 2, h - 14, 1, Theme.withAlpha(accent, (int) (a * an.open())));
        }
        if (icon != null) {
            if (an.headAlpha() > 0.4f) {
                var mm = c.getMatrices();
                mm.push();
                float hs = Math.min(1f, an.headScale());
                mm.translate(16 - 8 * hs, 16 - 8 * hs, 0);
                mm.scale(hs, hs, 1f);
                chatutilities.ui.Art.draw(c, icon, 0, 0);
                mm.pop();
            }
        } else {
            drawHead(c, head, 16, 16, 16, an.headScale(), an.headAlpha());
        }
        int textAlpha = (int) (255 * an.textAlpha());
        if (textAlpha >= 20 && w - 8 - TEXT_X > 4) {
            clip(c, x, y, scale, 0, 0, w - 4, h);
            int ly = 7;
            for (OrderedText o : l.title()) {
                c.drawText(tr, o, TEXT_X, ly, Theme.withAlpha(accent, textAlpha), false);
                ly += 10;
            }
            ly += 1;
            for (OrderedText o : l.body()) {
                c.drawText(tr, o, TEXT_X, ly, Theme.withAlpha(Theme.TEXT, textAlpha), false);
                ly += 10;
            }
            c.disableScissor();
        }
        m.pop();
    }

    /** Static preview used by the position editor, at the notices' scale. */
    public static void drawToast(DrawContext c, TextRenderer tr, int x, int y, float s, int accent, String title,
                                 String line, String head, float alpha) {
        if (alpha <= 0.02f) {
            return;
        }
        int w = toastW();
        Layout l = Layout.of(tr, title, line, w);
        int a = (int) (alpha * 255);
        var m = c.getMatrices();
        m.push();
        m.translate(x, y, 0);
        m.scale(s, s, 1f);
        Theme.round(c, 1, 2, w, l.height(), Theme.R_PANEL, Theme.withAlpha(0, (int) (a * 0.3f)));
        Theme.box(c, 0, 0, w, l.height(), Theme.R_PANEL, Theme.withAlpha(Theme.BASE, (int) (a * 0.88f)),
                Theme.withAlpha(Theme.EDGE, (int) (a * 0.34f)));
        xmasCard(c, 0, 0, w, a);
        Theme.round(c, 3, 7, 2, l.height() - 14, 1, Theme.withAlpha(accent, a));
        if (head != null && head.startsWith("#item:")) {
            chatutilities.ui.Art.draw(c, head.endsWith("legend") ? pokemonIcon("suicune") : head.endsWith("egg") ? chatutilities.ui.Art.of("eclosionar")
                    : head.endsWith("emerald") ? chatutilities.ui.Art.of("comercio")
                    : head.endsWith("shield") ? chatutilities.ui.Art.of("protecciones")
                    : head.endsWith("firework_rocket") ? chatutilities.ui.Art.of("cohete")
                    : chatutilities.ui.Art.of("guarderia"), 8, 8);
        } else {
            drawHead(c, head, 16, 16, 16, 1f, alpha);
        }
        if (a >= 30) {
            int ly = 7;
            for (OrderedText o : l.title()) {
                c.drawText(tr, o, TEXT_X, ly, Theme.withAlpha(accent, a), false);
                ly += 10;
            }
            ly += 1;
            for (OrderedText o : l.body()) {
                c.drawText(tr, o, TEXT_X, ly, Theme.withAlpha(Theme.TEXT, a), false);
                ly += 10;
            }
        }
        m.pop();
    }

    /** Christmas: snow and holly on the top edge of a notice; batched, nothing when it is not the season. */
    private static void xmasCard(DrawContext c, int x, int y, int w, int a) {
        if (a > 8 && chatutilities.ui.Xmas.on()) {
            chatutilities.ui.Xmas.batch(c, () -> chatutilities.ui.Xmas.card(c, x, y, w, a));
        }
    }
}
