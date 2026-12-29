package chatutilities.ui;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.commands.QuickCommand;
import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.ModConfig;
import chatutilities.core.players.PlayerHeads;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Quick menu in a ring around the crosshair, opened with its key combination (Ctrl + G by default).
 * Looking at a player: actions on that player (TP, message, pay, friend, profile, raid, ignore).
 * Otherwise: the quick commands (panel, raids, eggs, PC, daycare, heal, night vision, homes,
 * protections, player warps, AFK).
 */
public class QuickWheelScreen extends Screen {
    private record Slot(String id, String label, ItemStack icon, Runnable run) {
    }

    private final String target;
    /** The ring: always {@link #PER} places; null where a place is empty. */
    private final List<Slot> slots = new ArrayList<>();
    /** Every action; the ring shows {@link #PER} of them per page. */
    private final List<Slot> all = new ArrayList<>();
    /** Without a player: actions that can be added with "+". */
    private final List<Slot> spare = new ArrayList<>();
    private static final int PER = 8;
    private int page;
    private int hover = -1;
    /** The "+" list is open. */
    private boolean picking;
    private final List<int[]> pickRows = new ArrayList<>();
    /** Rows of the "+" card: actions, or the homes of one tab after "Home…". */
    private final List<Slot> pickList = new ArrayList<>();
    private int pickScroll;
    /** What the "+" card lists: -1 actions, 0 homes, 1 clan homes, 2 protections, 3 player warps, 4 server warps. */
    private int pickTab = -1;
    private static final int TAB_PROT = 2;
    private static final int TAB_PWARP = 3;
    private static final int TAB_WARP = 4;
    /** Name of the player warp being typed in the "+" card. */
    private net.minecraft.client.gui.widget.TextFieldWidget pwarpField;
    private int[] pwarpBox;
    /** The other box: the player who owns it ("visit <nick> <name>"). */
    private net.minecraft.client.gui.widget.TextFieldWidget pwarpNick;
    private int[] pwarpNickBox;
    /** What the server suggested after "pwarp visit " (key "") and after each nick. */
    private static final java.util.Map<String, List<String>> PWARPS = new java.util.HashMap<>();
    private static final java.util.Map<String, Long> PWARP_ASKED = new java.util.HashMap<>();
    private long nickTypedAt;
    /** One word of the command: a nick or a name. */
    private static final java.util.regex.Pattern PWARP_NAME = java.util.regex.Pattern.compile("[^\\s/\"]{1,32}");
    /** Action held with the left button; it moves when dragged, runs when released in place. */
    private Slot held;
    private double heldX;
    private double heldY;
    private boolean dragging;

    /** The usual actions without a player, in order. */
    private static final List<String> DEFAULT_SLOTS = List.of("panel", "raids", "hatch", "back", "pc", "pokeheal", "feed", "afk",
            "guarderia", "ec", "tpaccept");

    public QuickWheelScreen(String target) {
        super(Text.literal("Menú rápido"));
        this.target = target;
    }

    /** Player the crosshair points at (up to 24 blocks, a few degrees of margin), or null. */
    public static String lookedAtPlayer() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) {
            return null;
        }
        if (mc.targetedEntity instanceof PlayerEntity p && p != mc.player) {
            return p.getGameProfile().getName();
        }
        Vec3d eye = mc.player.getEyePos();
        Vec3d look = mc.player.getRotationVec(1f);
        String best = null;
        double bestCos = Math.cos(Math.toRadians(6));
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player || p.isInvisible()) {
                continue;
            }
            Vec3d to = p.getPos().add(0, p.getHeight() * 0.6, 0).subtract(eye);
            double dist = to.length();
            if (dist > 24 || dist < 0.5) {
                continue;
            }
            double cos = to.normalize().dotProduct(look);
            if (cos > bestCos) {
                bestCos = cos;
                best = p.getGameProfile().getName();
            }
        }
        return best;
    }

    private static void say(String text, Integer color) {
        ChatUtilitiesCore.notice(ChatUtilitiesCore.QuickKind.INFO, text);
    }

    private static final BiConsumer<String, Integer> STATUS = QuickWheelScreen::say;

    private static ItemStack item(String id, net.minecraft.item.Item fallback) {
        var it = net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(id));
        return new ItemStack(it == Items.AIR ? fallback : it);
    }

    private MainPanelScreen panel() {
        return MainPanelScreen.openFromKey(null);
    }

    private int pages() {
        int n = all.size() + (target == null ? 1 : 0);
        return Math.max(1, (n + PER - 1) / PER);
    }

    private void showPage(int p) {
        page = Math.floorMod(p, pages());
        slots.clear();
        for (int i = 0; i < PER; i++) {
            int k = page * PER + i;
            slots.add(k < all.size() ? all.get(k) : null);
        }
    }

    /** Index of the "+" place on this page, or -1. */
    private int plusAt() {
        if (target != null) {
            return -1;
        }
        int k = all.size() - page * PER;
        return k >= 0 && k < PER ? k : -1;
    }

    /** Protection actions on the player, for the protection you stand in; only the ones the server has. */
    private void protectionSlots(String n) {
        for (String sub : ServerCommands.playerSubs("p", "member")) {
            String s = sub.toLowerCase(java.util.Locale.ROOT);
            String label;
            ItemStack icon;
            if (s.matches("add|agregar|a[ñn]adir|invite|invitar")) {
                label = "Prote: agregar";
                icon = Art.of("protecciones");
            } else if (s.matches("remove|kick|del|delete|quitar|eliminar|expulsar|sacar")) {
                label = "Prote: quitar";
                icon = new ItemStack(Items.IRON_BARS);
            } else if (s.matches("promote|promover|ascender|rank|veteran|veterano")) {
                label = "Prote: ascender";
                icon = new ItemStack(Items.GOLDEN_HELMET);
            } else if (s.matches("demote|degradar|descender")) {
                label = "Prote: degradar";
                icon = new ItemStack(Items.LEATHER_HELMET);
            } else {
                continue;
            }
            all.add(new Slot("p:" + sub, label, icon, () -> {
                ServerCommands.send("p member " + sub + " " + n);
                // The notice waits: with no protection here the server refuses, and that is what is shown.
                ChatUtilitiesCore.protectionAsked("Pedido enviado: " + label.substring(7) + " a " + n);
            }));
        }
    }

    /** Every action the wheel can hold without a player, by id; only the ones this server has. */
    private java.util.Map<String, Slot> catalog() {
        java.util.Map<String, Slot> m = new java.util.LinkedHashMap<>();
        m.put("panel", new Slot("panel", "Panel", Art.of("chat"), () -> client.setScreen(panel())));
        if (chatutilities.core.raids.RaidParty.canOpenLobby()) {
            m.put("raids", new Slot("raids", "Sala de raids", Art.of("raids_y_amigos"),
                    () -> chatutilities.core.raids.RaidParty.openLobby()));
        }
        if (ServerCommands.usable("hatch")) {
            m.put("hatch", new Slot("hatch", "Abrir huevos", Art.of("eclosionar"), MainPanelScreen::hatchAll));
        }
        String ec = ServerCommands.usable("ec") ? "ec" : ServerCommands.usable("enderchest") ? "enderchest" : null;
        if (ec != null) {
            m.put("ec", new Slot("ec", "Cofre ender", Art.of("cofre_ender"), () -> {
                ChatUtilitiesCore.quickRequested(ec);
                ServerCommands.send(ec);
            }));
        }
        m.put("tpaccept", new Slot("tpaccept", "Aceptar TP", Art.of("aceptar_tp"),
                () -> PlayerActions.acceptNewestTp(STATUS)));
        String nv = ServerCommands.usable("nightvision") ? "nightvision" : ServerCommands.usable("nv") ? "nv" : null;
        if (nv != null) {
            m.put("nv", new Slot("nv", "Visión nocturna",
                    net.minecraft.component.type.PotionContentsComponent.createStack(Items.POTION,
                            net.minecraft.potion.Potions.NIGHT_VISION), () -> {
                ChatUtilitiesCore.quickRequested(nv);
                ServerCommands.send(nv);
            }));
        }
        for (QuickCommand q : QuickCommand.fixed()) {
            if (q == QuickCommand.HATCH || q == QuickCommand.ENDERCHEST || q == QuickCommand.TPACCEPT
                    || q == QuickCommand.NV || !ServerCommands.usable(q.literal())) {
                continue;
            }
            m.put(q.id, new Slot(q.id, q.label, MainPanelScreen.quickIcon(q), () -> {
                ChatUtilitiesCore.quickRequested(q.command);
                ServerCommands.send(q.command);
            }));
        }
        return m;
    }

    /** A wheel place that takes you to one home ("h0:name" or "h1:name"). */
    private static Slot homeSlot(String id) {
        int t = id.charAt(1) == '1' ? 1 : 0;
        String home = id.substring(3);
        return new Slot(id, (t == 1 ? "Clan: " : "") + home, chatutilities.ui.section.HomesSection.homeIcon(t, home), () -> {
            String cmd = chatutilities.ui.section.HomesSection.command(t, home);
            ChatUtilitiesCore.quickRequested(cmd);
            ServerCommands.send(cmd);
        });
    }

    /** A wheel place that takes you to one of your protections ("pt:ID"); shows its alias when it has one. */
    private static Slot protSlot(String id) {
        String prot = id.substring(3);
        String alias = ModConfig.get().protAliases.getOrDefault(prot.toUpperCase(java.util.Locale.ROOT), "");
        ItemStack icon = chatutilities.ui.IconPickerScreen.icon("prot:" + prot.toUpperCase(java.util.Locale.ROOT),
                Art.of("proteccion"));
        return new Slot(id, alias.isBlank() ? prot : alias, icon, () -> {
            String cmd = "p tp " + prot;
            ChatUtilitiesCore.quickRequested(cmd);
            ServerCommands.send(cmd);
        });
    }

    /** A wheel place that visits one player warp: "pw:nick name", or "pw:name" when one word is enough. */
    private static Slot pwarpSlot(String id) {
        String what = id.substring(3);
        int cut = what.indexOf(' ');
        String label = cut < 0 ? what : what.substring(cut + 1) + " \u00b7 " + what.substring(0, cut);
        return new Slot(id, label, Art.of("pwarp"), () -> {
            String cmd = "pwarp visit " + what;
            ChatUtilitiesCore.quickRequested(cmd);
            ServerCommands.send(cmd);
        });
    }

    /** A wheel place that goes to one of the server's warps ("warp:name"). */
    private static Slot warpSlot(QuickCommand q) {
        return new Slot(q.id, q.shortLabel(), MainPanelScreen.quickIcon(q), () -> {
            ChatUtilitiesCore.quickRequested(q.command);
            ServerCommands.send(q.command);
        });
    }

    /** Places saved by name (homes, protections, warps, player warps); null for the fixed actions. */
    private static Slot namedSlot(String id) {
        if (id.startsWith("h0:") || id.startsWith("h1:")) {
            return homeSlot(id);
        }
        if (id.startsWith("pt:") && id.length() > 3) {
            return ServerCommands.usable("p") ? protSlot(id) : null;
        }
        if (id.startsWith("pw:") && id.length() > 3) {
            return ServerCommands.usable("pwarp") ? pwarpSlot(id) : null;
        }
        if (id.startsWith(QuickCommand.WARP_ID)) {
            String name = id.substring(QuickCommand.WARP_ID.length());
            return ServerCommands.usable("warp") && chatutilities.core.commands.Warps.valid(name)
                    ? warpSlot(QuickCommand.warp(name)) : null;
        }
        return null;
    }

    private static boolean named(String id) {
        return id.startsWith("h0:") || id.startsWith("h1:") || id.startsWith("pt:") || id.startsWith("pw:")
                || id.startsWith(QuickCommand.WARP_ID);
    }

    /** Asks the server what it suggests after "pwarp visit " and, with a nick, that player's warps. */
    private static void fetchPwarps(String nick) {
        long now = System.currentTimeMillis();
        MinecraftClient mc = MinecraftClient.getInstance();
        var h = mc.getNetworkHandler();
        String key = nick.toLowerCase(java.util.Locale.ROOT);
        if (h == null || now - PWARP_ASKED.getOrDefault(key, 0L) < 30_000L) {
            return;
        }
        if (PWARP_ASKED.size() > 60) {
            PWARP_ASKED.clear();
            PWARPS.clear();
        }
        PWARP_ASKED.put(key, now);
        try {
            var d = h.getCommandDispatcher();
            var parse = d.parse("pwarp visit " + (nick.isEmpty() ? "" : nick + " "), h.getCommandSource());
            d.getCompletionSuggestions(parse).thenAccept(sug -> mc.execute(() -> {
                List<String> out = new ArrayList<>();
                for (var x : sug.getList()) {
                    String n = x.getText();
                    if (PWARP_NAME.matcher(n).matches() && !out.contains(n)) {
                        out.add(n);
                    }
                }
                PWARPS.put(key, out);
            }));
        } catch (RuntimeException e) {
            PWARPS.put(key, List.of());
        }
    }

    private static String word(net.minecraft.client.gui.widget.TextFieldWidget f) {
        String t = f == null ? "" : f.getText().strip();
        return PWARP_NAME.matcher(t).matches() ? t : "";
    }

    /** Id of the place for what is typed: nick and name, or only one of them; null when empty. */
    private String typedPwarp() {
        String nick = word(pwarpNick);
        String name = word(pwarpField);
        String both = (nick + " " + name).strip();
        return both.isEmpty() ? null : "pw:" + both;
    }

    private net.minecraft.client.gui.widget.TextFieldWidget pwarpBoxOf(String hint) {
        var f = new net.minecraft.client.gui.widget.TextFieldWidget(textRenderer, 0, 0, 120, 16, Text.literal(hint));
        f.setMaxLength(32);
        f.setPlaceholder(Text.literal(hint));
        return f;
    }

    private void focusPwarp(boolean nick) {
        pwarpNick.setFocused(nick);
        pwarpField.setFocused(!nick);
    }

    private void openPicker() {
        pwarpField = null;
        pwarpNick = null;
        picking = true;
        pickTab = -1;
        pickScroll = 0;
        pickList.clear();
        pickList.addAll(spare);
        if (chatutilities.ui.section.HomesSection.available(0)) {
            pickList.add(new Slot("@h0", "Home…", Art.of("home"), null));
        }
        if (chatutilities.ui.section.HomesSection.available(1)) {
            pickList.add(new Slot("@h1", "Home del clan…", Art.of("home_del_clan"), null));
        }
        if (ServerCommands.usable("p")) {
            pickList.add(new Slot("@pt", "Protección…", Art.of("proteccion"), null));
        }
        if (ServerCommands.usable("warp")) {
            pickList.add(new Slot("@wr", "Warp…", Art.of("warp"), null));
        }
        if (ServerCommands.usable("pwarp")) {
            pickList.add(new Slot("@pw", "Pwarp…", Art.of("pwarp"), null));
        }
    }

    private void openHomes(int t) {
        pickTab = t;
        pickScroll = 0;
        if (t == TAB_WARP) {
            chatutilities.core.commands.Warps.fetch();
        }
        if (t == TAB_PWARP) {
            fetchPwarps("");
            pwarpNick = pwarpBoxOf("Nick del dueño");
            pwarpField = pwarpBoxOf("Nombre del pwarp");
            pwarpNick.setChangedListener(typed -> {
                nickTypedAt = System.currentTimeMillis();
                pickScroll = 0;
            });
            focusPwarp(true);
        }
        refillHomes();
    }

    /** The places of the chosen list not already on the wheel (the list may arrive a moment later). */
    private void refillHomes() {
        pickList.clear();
        List<String> o = order();
        if (pickTab == TAB_WARP) {
            for (QuickCommand q : QuickCommand.warps()) {
                if (!o.contains(q.id)) {
                    pickList.add(warpSlot(q));
                }
            }
            return;
        }
        if (pickTab == TAB_PROT) {
            List<chatutilities.core.info.Protections.Entry> prots = chatutilities.core.info.Protections.list();
            if (prots != null) {
                for (var e : prots) {
                    String id = "pt:" + e.id();
                    if (!o.contains(id)) {
                        pickList.add(protSlot(id));
                    }
                }
            }
            return;
        }
        if (pickTab == TAB_PWARP) {
            String nick = word(pwarpNick);
            String name = word(pwarpField);
            String typed = typedPwarp();
            if (typed != null && !o.contains(typed)) {
                pickList.add(new Slot(typed, "+ " + (name.isEmpty() ? nick : nick.isEmpty() ? name : name + " \u00b7 " + nick),
                        Art.of("pwarp"), null));
            }
            if (!nick.isEmpty() && System.currentTimeMillis() - nickTypedAt > 500L) {
                // A moment after the last letter, so the server is asked once and not per letter.
                fetchPwarps(nick);
            }
            String lowNick = nick.toLowerCase(java.util.Locale.ROOT);
            String low = name.toLowerCase(java.util.Locale.ROOT);
            for (String n : PWARPS.getOrDefault(lowNick, List.of())) {
                String id = "pw:" + (nick.isEmpty() ? "" : nick + " ") + n;
                if (!id.equals(typed) && n.toLowerCase(java.util.Locale.ROOT).contains(low) && !o.contains(id)) {
                    pickList.add(pwarpSlot(id));
                }
            }
            if (!nick.isEmpty() && name.isEmpty()) {
                // Nicks (or names) that start like what is typed: a click fills the box.
                for (String n : PWARPS.getOrDefault("", List.of())) {
                    if (n.toLowerCase(java.util.Locale.ROOT).startsWith(lowNick) && !n.equalsIgnoreCase(nick)) {
                        pickList.add(new Slot("@nick:" + n, n, new ItemStack(Items.PLAYER_HEAD), null));
                    }
                }
            }
            return;
        }
        for (String h : chatutilities.ui.section.HomesSection.homesFor(pickTab)) {
            String id = "h" + pickTab + ":" + h;
            if (!o.contains(id)) {
                pickList.add(homeSlot(id));
            }
        }
    }

    private static List<String> order() {
        List<String> o = ModConfig.get().wheelSlots;
        return o == null ? DEFAULT_SLOTS : o;
    }

    @Override
    protected void init() {
        all.clear();
        spare.clear();
        List<Slot> slots = all;
        if (target != null) {
            String n = target;
            slots.add(new Slot("msg", "Mensaje", Art.of("chat"), () -> {
                MainPanelScreen p = panel();
                client.setScreen(p);
                p.openPrivate(n);
            }));
            slots.add(new Slot("pay", "Pagar", Art.of("pagos"), () -> {
                MainPanelScreen p = panel();
                client.setScreen(p);
                p.openPay(n);
            }));
            boolean friend = chatutilities.core.friends.FriendsService.isFriend(n);
            slots.add(new Slot("friend", friend ? "Ya es amigo" : "+ Amigo", Art.of("amigos"), () -> {
                if (!friend) {
                    PlayerActions.addFriend(n, STATUS);
                }
            }));
            slots.add(new Slot("profile", "Perfil", new ItemStack(Items.BOOK), () -> client.setScreen(new ProfileScreen(null, n))));
            if (chatutilities.core.raids.RaidParty.canInvite()) {
                slots.add(new Slot("raid", "Inv. raid", Art.of("raids_y_amigos"), () -> PlayerActions.raidInvite(n, STATUS)));
            }
            boolean ign = chatutilities.core.chat.Blocks.ignored(n);
            slots.add(new Slot("ignore", ign ? "Dejar de ignorar" : "Ignorar", new ItemStack(Items.BARRIER), () ->
                    say(chatutilities.core.chat.Blocks.toggleIgnore(n) ? "Ignoraste a " + n : "Ya no ignoras a " + n, 0)));
            protectionSlots(n);
            List<String> saved = ModConfig.get().wheelPlayerSlots;
            if (saved != null) {
                List<Slot> base = new ArrayList<>(all);
                all.sort(java.util.Comparator.comparingInt(x -> {
                    int k = saved.indexOf(x.id());
                    return k < 0 ? 1000 + base.indexOf(x) : k;
                }));
            }
        } else {
            java.util.Map<String, Slot> cat = catalog();
            for (String id : order()) {
                Slot s = named(id) ? namedSlot(id) : cat.remove(id);
                if (s != null) {
                    all.add(s);
                }
            }
            spare.addAll(cat.values());
        }
        showPage(page);
    }

    private void addSlot(String id) {
        ModConfig cfg = ModConfig.get();
        List<String> o = new ArrayList<>(order());
        o.remove(id);
        o.add(id);
        cfg.wheelSlots = o;
        ModConfig.save();
        picking = false;
        init();
        showPage(pages() - 1);
    }

    private void removeSlot(String id) {
        ModConfig cfg = ModConfig.get();
        List<String> o = new ArrayList<>(order());
        o.remove(id);
        cfg.wheelSlots = o;
        ModConfig.save();
        int keep = page;
        init();
        showPage(Math.min(keep, pages() - 1));
    }

    /** Swaps an action with the one at a place of the ring (counting every page) and keeps that order. */
    private void move(String id, int to) {
        List<String> ids = new ArrayList<>();
        for (Slot x : all) {
            ids.add(x.id());
        }
        int from = ids.indexOf(id);
        if (from < 0) {
            return;
        }
        if (to >= 0 && to < ids.size()) {
            // Dropped on another action: only those two trade places, the rest stays put.
            java.util.Collections.swap(ids, from, to);
        } else {
            // Dropped on an empty place: it goes last, the rest stays put.
            ids.remove(from);
            ids.add(id);
        }
        ModConfig cfg = ModConfig.get();
        if (target == null) {
            cfg.wheelSlots = ids;
        } else {
            cfg.wheelPlayerSlots = ids;
        }
        ModConfig.save();
        int keep = page;
        init();
        showPage(Math.min(keep, pages() - 1));
    }

    private int radius() {
        return Math.max(52, Math.min(78, Math.min(width, height) / 4));
    }

    private int at(double mx, double my) {
        double dx = mx - width / 2.0;
        double dy = my - height / 2.0;
        double d2 = dx * dx + dy * dy;
        int outer = radius() + 24;
        // Too close to the center or past the ring: no place (a click there closes the menu).
        if (d2 < 24 * 24 || d2 > outer * outer) {
            return -1;
        }
        double ang = Math.atan2(dy, dx) + Math.PI / 2;
        if (ang < 0) {
            ang += Math.PI * 2;
        }
        double step = Math.PI * 2 / PER;
        return (int) Math.floor((ang + step / 2) / step) % PER;
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0x40000000);
    }

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBackground(c, mouseX, mouseY, delta);
        int cx = width / 2;
        int cy = height / 2;
        int r = radius();
        hover = picking ? -1 : at(mouseX, mouseY);
        // Center: whose menu this is.
        Theme.box(c, cx - 22, cy - 22, 44, 44, 22, Theme.withAlpha(Theme.BASE, 0xE8), Theme.withAlpha(Theme.ACCENT, 0xA0));
        int below = cy + 26;
        if (target != null) {
            PlayerSkinDrawer.draw(c, PlayerHeads.get(target), cx - 8, cy - 8, 16);
            String n = textRenderer.trimToWidth(target, 80);
            c.drawText(textRenderer, n, cx - textRenderer.getWidth(n) / 2, below, Theme.BRIGHT, true);
            below += 11;
        } else {
            Art.draw(c, Art.of("accesos"), cx - 8, cy - 8);
        }
        if (pages() > 1) {
            // One dot per page under the center; the mouse wheel or Tab turns the page.
            int n = pages();
            int dx = cx - (n * 8 - 4) / 2;
            for (int i = 0; i < n; i++) {
                Theme.round(c, dx + i * 8, below + 2, 4, 4, 2, i == page ? Theme.ACCENT : Theme.withAlpha(Theme.MUTED, 0x90));
            }
        }
        int plus = plusAt();
        for (int i = 0; i < PER; i++) {
            double ang = Math.PI * 2 * i / PER - Math.PI / 2;
            int sx = cx + (int) Math.round(Math.cos(ang) * r);
            int sy = cy + (int) Math.round(Math.sin(ang) * r);
            Slot slot = slots.get(i);
            boolean on = i == hover && (slot != null || i == plus || dragging);
            if (dragging && slot == held) {
                Theme.box(c, sx - 15, sy - 15, 30, 30, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0x50),
                        Theme.withAlpha(Theme.ACCENT, 0x80));
                continue;
            }
            int bw = 30;
            if (slot == null) {
                // Empty place: an outline, or "+" to add an action.
                Theme.box(c, sx - bw / 2, sy - bw / 2, bw, bw, Theme.R_CARD, Theme.withAlpha(Theme.BASE, on ? 0xC0 : 0x70),
                        on ? Theme.ACCENT : Theme.withAlpha(Theme.BORDER_STRONG, 0x80));
                if (i == plus) {
                    c.drawText(textRenderer, "+", sx - textRenderer.getWidth("+") / 2, sy - 4, on ? Theme.ACCENT : Theme.MUTED, false);
                    if (on) {
                        String label = "Agregar";
                        int lw = textRenderer.getWidth(label);
                        Theme.round(c, sx - lw / 2 - 3, sy + bw / 2 + 1, lw + 6, 12, 3, Theme.withAlpha(Theme.BASE, 0xF0));
                        c.drawText(textRenderer, label, sx - lw / 2, sy + bw / 2 + 3, Theme.BRIGHT, false);
                    }
                }
                continue;
            }
            Theme.box(c, sx - bw / 2, sy - bw / 2, bw, bw, Theme.R_CARD, on ? Theme.withAlpha(Theme.ACCENT, 0x70)
                    : Theme.withAlpha(Theme.BASE, 0xE0), on ? Theme.ACCENT : Theme.BORDER_STRONG);
            Art.draw(c, slot.icon(), sx - 8, sy - 8);
            String label = slot.label();
            int lw = textRenderer.getWidth(label);
            int ly = sy + bw / 2 + 3;
            Theme.round(c, sx - lw / 2 - 3, ly - 2, lw + 6, 12, 3, Theme.withAlpha(Theme.BASE, on ? 0xF0 : 0xB0));
            c.drawText(textRenderer, label, sx - lw / 2, ly, on ? Theme.BRIGHT : Theme.TEXT, false);
        }
        // Two short lines under the ring.
        int hy = cy + r + 28;
        for (String hint : target == null ? new String[]{"Arrastra para mover", "Clic derecho para quitar"}
                : new String[]{"Arrastra para mover"}) {
            c.drawText(textRenderer, hint, cx - textRenderer.getWidth(hint) / 2, hy, Theme.withAlpha(Theme.MUTED, 0xB0), false);
            hy += 10;
        }
        if (dragging && held != null) {
            c.getMatrices().push();
            c.getMatrices().translate(0, 0, 200);
            Theme.box(c, mouseX - 15, mouseY - 15, 30, 30, Theme.R_CARD, Theme.withAlpha(Theme.ACCENT, 0x90), Theme.ACCENT);
            Art.draw(c, held.icon(), mouseX - 8, mouseY - 8);
            c.getMatrices().pop();
        }
        if (picking) {
            renderPicker(c, mouseX, mouseY, delta);
        }
    }

    /** List of the actions that can be added, in a card over the wheel; scrolls when long. */
    private void renderPicker(DrawContext c, int mouseX, int mouseY, float delta) {
        pickRows.clear();
        pwarpBox = null;
        pwarpNickBox = null;
        if (pickTab >= 0) {
            // The server's list may arrive after the card opened.
            refillHomes();
        }
        int w = 160;
        int rowH = 20;
        int fit = Math.max(1, (height - 40) / rowH);
        int field = pickTab == TAB_PWARP ? 42 : 0;
        fit = Math.max(1, (height - 40 - field) / rowH);
        int rows = Math.min(fit, Math.max(1, pickList.size()));
        pickScroll = Math.max(0, Math.min(pickScroll, pickList.size() - rows));
        int h = 22 + field + rows * rowH + 4;
        int x = (width - w) / 2;
        int y = Math.max(4, (height - h) / 2);
        c.getMatrices().push();
        c.getMatrices().translate(0, 0, 300);
        Theme.box(c, x, y, w, h, Theme.R_PANEL, Theme.withAlpha(Theme.BASE, 0xF6), Theme.withAlpha(Theme.ACCENT, 0xB0));
        String title = switch (pickTab) {
            case -1 -> "Agregar a la rueda";
            case 0 -> "Elige un home";
            case 1 -> "Elige un home del clan";
            case TAB_PROT -> "Elige una protección";
            case TAB_WARP -> "Elige un warp";
            default -> "Agregar un pwarp";
        };
        c.drawText(textRenderer, title, x + 8, y + 7, Theme.ACCENT, false);
        int ry = y + 20;
        if (pwarpField != null && pickTab == TAB_PWARP) {
            pwarpNick.setX(x + 8);
            pwarpNick.setY(ry + 1);
            pwarpNick.setWidth(w - 16);
            pwarpNick.render(c, mouseX, mouseY, delta);
            pwarpNickBox = new int[]{x + 8, ry + 1, w - 16, 16};
            pwarpField.setX(x + 8);
            pwarpField.setY(ry + 21);
            pwarpField.setWidth(w - 16);
            pwarpField.render(c, mouseX, mouseY, delta);
            pwarpBox = new int[]{x + 8, ry + 21, w - 16, 16};
            ry += field;
        }
        if (pickList.isEmpty()) {
            String empty = switch (pickTab) {
                case -1 -> "No hay más acciones.";
                case TAB_PROT -> chatutilities.core.info.Protections.list() == null
                        ? "Abre tus protecciones en el panel." : "No hay más protecciones.";
                case TAB_WARP -> "No hay más warps.";
                case TAB_PWARP -> "Escribe el nick y el nombre.";
                default -> "Buscando homes…";
            };
            c.drawText(textRenderer, textRenderer.trimToWidth(empty, w - 20), x + 10, ry + 6, Theme.FAINT, false);
        }
        for (int i = pickScroll; i < pickList.size() && i < pickScroll + rows; i++) {
            Slot s = pickList.get(i);
            boolean hv = mouseX >= x + 4 && mouseX < x + w - 4 && mouseY >= ry && mouseY < ry + rowH;
            if (hv) {
                Theme.round(c, x + 4, ry, w - 8, rowH, Theme.R_SMALL, Theme.CARD_HOVER);
            }
            Art.draw(c, s.icon(), x + 8, ry + 2);
            c.drawText(textRenderer, textRenderer.trimToWidth(s.label(), w - 40), x + 30, ry + 6, hv ? Theme.BRIGHT : Theme.TEXT, false);
            pickRows.add(new int[]{x + 4, ry, w - 8, rowH, i});
            ry += rowH;
        }
        if (pickList.size() > rows) {
            int track = rows * rowH;
            int thumb = Math.max(8, track * rows / pickList.size());
            int pos = (track - thumb) * pickScroll / Math.max(1, pickList.size() - rows);
            Theme.round(c, x + w - 4, y + 20 + field + pos, 2, thumb, 1, Theme.BORDER_STRONG);
        }
        c.getMatrices().pop();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (picking) {
            if (pwarpBox != null && mx >= pwarpBox[0] && mx < pwarpBox[0] + pwarpBox[2] && my >= pwarpBox[1]
                    && my < pwarpBox[1] + pwarpBox[3]) {
                pwarpField.mouseClicked(mx, my, button);
                focusPwarp(false);
                return true;
            }
            int[] nb = pwarpNickBox;
            if (nb != null && mx >= nb[0] && mx < nb[0] + nb[2] && my >= nb[1] && my < nb[1] + nb[3]) {
                pwarpNick.mouseClicked(mx, my, button);
                focusPwarp(true);
                return true;
            }
            for (int[] r : pickRows) {
                if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                    String id = pickList.get(r[4]).id();
                    if (id.equals("@h0") || id.equals("@h1")) {
                        openHomes(id.charAt(2) - '0');
                    } else if (id.equals("@pt")) {
                        openHomes(TAB_PROT);
                    } else if (id.equals("@wr")) {
                        openHomes(TAB_WARP);
                    } else if (id.equals("@pw")) {
                        openHomes(TAB_PWARP);
                    } else if (id.startsWith("@nick:")) {
                        pwarpNick.setText(id.substring(6));
                        nickTypedAt = 0;
                        focusPwarp(false);
                    } else {
                        addSlot(id);
                    }
                    return true;
                }
            }
            picking = false;
            return true;
        }
        if (button + ModConfig.MOUSE_BASE == ModConfig.get().wheelKey) {
            chatutilities.fabric.ChatUtilitiesFabric.wheelClosedByKey();
            close();
            return true;
        }
        int i = at(mx, my);
        Slot s = i < 0 ? null : slots.get(i);
        if (s == null) {
            if (i >= 0 && i == plusAt() && button == 0) {
                openPicker();
                return true;
            }
            // An empty place, the center or past the ring: closes.
            if (i < 0) {
                close();
            }
            return true;
        }
        if (button == 1) {
            if (target == null) {
                removeSlot(s.id());
            }
            return true;
        }
        if (button == 0) {
            held = s;
            heldX = mx;
            heldY = my;
            dragging = false;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (held != null && !dragging && (mx - heldX) * (mx - heldX) + (my - heldY) * (my - heldY) > 25) {
            dragging = true;
        }
        return held != null;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button != 0 || held == null) {
            return super.mouseReleased(mx, my, button);
        }
        Slot s = held;
        boolean moved = dragging;
        held = null;
        dragging = false;
        if (moved) {
            int i = at(mx, my);
            if (i >= 0) {
                move(s.id(), page * PER + i);
            }
            return true;
        }
        close();
        s.run().run();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (picking && key == GLFW.GLFW_KEY_ESCAPE) {
            // From the homes back to the actions, then closed.
            if (pickTab >= 0) {
                openPicker();
            } else {
                picking = false;
            }
            return true;
        }
        if (picking && pickTab == TAB_PWARP && pwarpField != null) {
            // Typing a name: every key goes to the box, so letters like G do not close the wheel.
            if (key == GLFW.GLFW_KEY_TAB) {
                focusPwarp(!pwarpNick.isFocused());
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (pwarpNick.isFocused() && !word(pwarpNick).isEmpty() && word(pwarpField).isEmpty()) {
                    focusPwarp(false);
                } else if (typedPwarp() != null) {
                    addSlot(typedPwarp());
                }
                return true;
            }
            (pwarpNick.isFocused() ? pwarpNick : pwarpField).keyPressed(key, scan, modifiers);
            return true;
        }
        if (key == ModConfig.get().wheelKey || key == GLFW.GLFW_KEY_ESCAPE) {
            // The same press would open it again on the next tick.
            chatutilities.fabric.ChatUtilitiesFabric.wheelClosedByKey();
            close();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB && pages() > 1) {
            showPage(page + ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1));
            return true;
        }
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_8 && slots.get(key - GLFW.GLFW_KEY_1) != null) {
            Slot s = slots.get(key - GLFW.GLFW_KEY_1);
            close();
            s.run().run();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        if (picking && pickTab == TAB_PWARP && pwarpField != null) {
            return (pwarpNick.isFocused() ? pwarpNick : pwarpField).charTyped(ch, modifiers);
        }
        return super.charTyped(ch, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (picking) {
            pickScroll += v < 0 ? 1 : -1;
            return true;
        }
        if (pages() > 1 && v != 0) {
            showPage(page + (v < 0 ? 1 : -1));
            return true;
        }
        return false;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
