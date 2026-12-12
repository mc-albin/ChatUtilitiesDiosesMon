package chatutilities.core.chat;

import chatutilities.core.commands.ServerCommands;
import chatutilities.core.config.ModConfig;
import chatutilities.core.friends.FriendsService;

import java.util.Locale;

/**
 * Ignored players (the Ignorar button) and the private-message block (only friends and allowed
 * players). Both work on this PC: the mod hides those messages from its panel and from Minecraft's
 * chat; Ignorar also tells the server through its own ignore command.
 */
public final class Blocks {
    private Blocks() {
    }

    private static String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    public static boolean ignored(String name) {
        return name != null && !name.isEmpty() && ModConfig.get().ignored.contains(key(name));
    }

    /**
     * Ignores the player, or stops ignoring them. The server's ignore works as an on/off switch;
     * when it has a separate "unignore" command, that one is used to undo it.
     *
     * @return true when the player is ignored now
     */
    public static boolean toggleIgnore(String name) {
        ModConfig cfg = ModConfig.get();
        String k = key(name);
        boolean now = !cfg.ignored.contains(k);
        if (now) {
            cfg.ignored.add(k);
            ServerCommands.send("ignore " + name);
        } else {
            cfg.ignored.remove(k);
            ServerCommands.send(ServerCommands.usable("unignore") ? "unignore " + name : "ignore " + name);
        }
        ModConfig.save();
        return now;
    }

    public static boolean allowed(String name) {
        return name != null && ModConfig.get().pmAllow.contains(key(name));
    }

    /** Adds or removes a player from the players whose private messages always get through. */
    public static boolean toggleAllowed(String name) {
        ModConfig cfg = ModConfig.get();
        String k = key(name);
        boolean now = !cfg.pmAllow.contains(k);
        if (now) {
            cfg.pmAllow.add(k);
        } else {
            cfg.pmAllow.remove(k);
        }
        ModConfig.save();
        return now;
    }

    /** True when a private message from this player must not be shown. */
    public static boolean blockedPrivate(String sender) {
        if (sender == null || sender.isEmpty()) {
            return false;
        }
        if (ignored(sender)) {
            return true;
        }
        return ModConfig.get().pmBlock && !allowed(sender) && !FriendsService.isFriend(sender);
    }

    /** True when the message (already classified) must be hidden everywhere. */
    public static boolean hidden(MessageClassifier.Result r) {
        if (r == null) {
            return false;
        }
        if (r.type() == MessageType.PRIVATE_IN) {
            return blockedPrivate(r.sender());
        }
        return !r.sender().isEmpty() && ignored(r.sender());
    }
}
