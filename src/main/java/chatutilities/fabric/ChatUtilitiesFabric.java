package chatutilities.fabric;

import chatutilities.core.ChatText;
import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.chat.MessageClassifier;
import chatutilities.core.config.ModConfig;
import chatutilities.hud.HudOverlay;
import chatutilities.ui.ConfigScreen;
import chatutilities.ui.MainPanelScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Fabric glue: forwards events to the loader-independent core. */
public class ChatUtilitiesFabric implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("ChatUtilitiesDiosesMon");
    private static final String CATEGORY = "category.chatutilitiesdiosesmon";

    private static KeyBinding panelKey;
    private static KeyBinding configKey;
    private static KeyBinding homesKey;

    /** The panel keys (panel, homes, clan homes): pressed again inside the panel, they close it. */
    public static boolean panelKeyPressed(int key, int scan) {
        return panelKey != null && panelKey.matchesKey(key, scan) || homesKey != null && homesKey.matchesKey(key, scan)
                || clanHomesKey != null && clanHomesKey.matchesKey(key, scan);
    }

    /** The settings key: pressed again inside the settings or the HUD editor, it closes them. */
    public static boolean configKeyPressed(int key, int scan) {
        return configKey != null && configKey.matchesKey(key, scan);
    }
    private static KeyBinding clanHomesKey;
    private static KeyBinding tpAcceptKey;

    @Override
    public void onInitializeClient() {
        ModConfig.configDir = FabricLoader.getInstance().getConfigDir();
        ModConfig.load();
        chatutilities.ui.Theme.apply();
        ChatUtilitiesCore.init();

        panelKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.chatutilitiesdiosesmon.panel",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY));
        configKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.chatutilitiesdiosesmon.config",
                InputUtil.Type.KEYSYM, InputUtil.UNKNOWN_KEY.getCode(), CATEGORY));
        // Unbound by default: each player picks a key if they want one.
        homesKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.chatutilitiesdiosesmon.homes",
                InputUtil.Type.KEYSYM, InputUtil.UNKNOWN_KEY.getCode(), CATEGORY));
        clanHomesKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.chatutilitiesdiosesmon.clanhomes",
                InputUtil.Type.KEYSYM, InputUtil.UNKNOWN_KEY.getCode(), CATEGORY));
        tpAcceptKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.chatutilitiesdiosesmon.tpaccept",
                InputUtil.Type.KEYSYM, InputUtil.UNKNOWN_KEY.getCode(), CATEGORY));
        HudOverlay.setPanelKey(panelKey);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            safe(ChatUtilitiesCore::shutdown);
            safe(chatutilities.core.update.Updater::applyOnExit);
        });
        chatutilities.core.update.Updater.checkAsync();

        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            if (overlay || message == null) {
                return true;
            }
            String clean = ChatText.clean(message.getString());
            try {
                // Ignored players and blocked private messages stay out of Minecraft's chat too.
                if (chatutilities.core.chat.Blocks.hidden(MessageClassifier.classify(clean, ChatUtilitiesCore.self()))) {
                    return false;
                }
            } catch (RuntimeException ignored) {
                // never lose a message because of the filter
            }
            return !ModConfig.get().hideClanInVanilla || !MessageClassifier.isClan(clean);
        });
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) ->
                sender == null || !chatutilities.core.chat.Blocks.ignored(sender.getName()));
        // GAME fires when the message is shown, GAME_CANCELED when any mod hid it: log both.
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                safe(() -> ChatUtilitiesCore.onGameMessage(message));
            }
        });
        ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> {
            if (!overlay) {
                safe(() -> ChatUtilitiesCore.onGameMessage(message));
            }
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) ->
                safe(() -> ChatUtilitiesCore.onChatMessage(message, sender == null ? null : sender.getName())));
        ClientReceiveMessageEvents.CHAT_CANCELED.register((message, signed, sender, params, time) ->
                safe(() -> ChatUtilitiesCore.onChatMessage(message, sender == null ? null : sender.getName())));

        // Every command the player sends (typed or from the panel) refines the TP and payment history.
        ClientSendMessageEvents.COMMAND.register(command -> safe(() -> ChatUtilitiesCore.onCommand(command)));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            HudOverlay.resetClanFeed();
            ChatUtilitiesCore.onJoin();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            HudOverlay.resetClanFeed();
            ChatUtilitiesCore.onDisconnect();
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            long t0 = chatutilities.core.Perf.start();
            ChatUtilitiesCore.tick();
            chatutilities.core.friends.ModPresence.tick(client.world != null);
            chatutilities.core.Perf.end(chatutilities.core.Perf.Part.TICK, t0);
            boolean wheel = wheelPressed(client);
            while (panelKey.wasPressed()) {
                // The quick menu's combination may use the panel's key: then only the menu opens. Holding the
                // modifier alone (Ctrl to sprint) never blocks the panel.
                boolean sameKey = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(panelKey).getCode()
                        == ModConfig.get().wheelKey;
                if (client.player != null && client.currentScreen == null && !wheel
                        && !(sameKey && ModConfig.get().wheelMod != 0 && wheelModifierDown(client))) {
                    client.setScreen(MainPanelScreen.openFromKey(panelKey));
                }
            }
            if (wheel && client.player != null && client.currentScreen == null) {
                client.setScreen(new chatutilities.ui.QuickWheelScreen(chatutilities.ui.QuickWheelScreen.lookedAtPlayer()));
            }
            while (homesKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(MainPanelScreen.openSection("homes", 0));
                }
            }
            while (clanHomesKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(MainPanelScreen.openSection("homes", 1));
                }
            }
            while (tpAcceptKey.wasPressed()) {
                if (client.player != null) {
                    chatutilities.ui.PlayerActions.acceptNewestTp((t, col) ->
                            ChatUtilitiesCore.notice(ChatUtilitiesCore.QuickKind.INFO, t));
                }
            }
            while (configKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new ConfigScreen(null));
                }
            }
        });

        HudRenderCallback.EVENT.register((context, tickCounter) -> {
            long t0 = chatutilities.core.Perf.start();
            safe(() -> HudOverlay.render(context, tickCounter.getTickDelta(false)));
            chatutilities.core.Perf.end(chatutilities.core.Perf.Part.HUD, t0);
            chatutilities.core.Perf.frame();
        });
        // Legendary cards go last, after the other mods' HUD overlays (Jade's block tooltip sits at the top).
        net.minecraft.util.Identifier late = net.minecraft.util.Identifier.of("chatutilitiesdiosesmon", "late");
        HudRenderCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, late);
        HudRenderCallback.EVENT.register(late, (context, tickCounter) -> {
            long t0 = chatutilities.core.Perf.start();
            safe(() -> HudOverlay.renderLegends(context));
            chatutilities.core.Perf.end(chatutilities.core.Perf.Part.LEGENDS, t0);
        });
        LOG.info("ChatUtilitiesDiosesMon cargado.");
    }

    private static boolean wheelWasDown;

    /** The wheel was closed with its own key: that press must not open it again. */
    public static void wheelClosedByKey() {
        wheelWasDown = true;
    }

    /** True on the tick the quick menu's key combination is pressed (no screen open). */
    private static boolean wheelPressed(net.minecraft.client.MinecraftClient client) {
        long window = client.getWindow().getHandle();
        int key = ModConfig.get().wheelKey;
        boolean down = key > 0 && held(window, key) && wheelModifierDown(client);
        boolean pressed = down && !wheelWasDown && client.currentScreen == null;
        wheelWasDown = down;
        return pressed;
    }

    /** The modifier chosen for the quick menu is held (always true when none is chosen). */
    private static boolean wheelModifierDown(net.minecraft.client.MinecraftClient client) {
        long w = client.getWindow().getHandle();
        return switch (ModConfig.get().wheelMod) {
            case 1 -> InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_LEFT_CONTROL) || InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_RIGHT_CONTROL);
            case 2 -> InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_LEFT_ALT) || InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_RIGHT_ALT);
            case 3 -> InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_LEFT_SHIFT) || InputUtil.isKeyPressed(w, GLFW.GLFW_KEY_RIGHT_SHIFT);
            case 0 -> true;
            // Any other key chosen as the first key of the combination.
            default -> held(w, ModConfig.get().wheelMod);
        };
    }

    /** A keyboard key, or a mouse button when the code is MOUSE_BASE or more, is held. */
    private static boolean held(long window, int code) {
        if (code >= ModConfig.MOUSE_BASE) {
            return GLFW.glfwGetMouseButton(window, code - ModConfig.MOUSE_BASE) == GLFW.GLFW_PRESS;
        }
        return InputUtil.isKeyPressed(window, code);
    }

    private static void safe(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            LOG.warn("Error en ChatUtilitiesDiosesMon: {}", e.toString());
        }
    }
}
