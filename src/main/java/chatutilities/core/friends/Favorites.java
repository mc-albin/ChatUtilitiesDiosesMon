package chatutilities.core.friends;

import chatutilities.core.config.ModConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Favourite friends and the player's own order of the friend list. Favourites go first, then
 * the rest; inside each part the order dragged by the player is kept. Stored in the config.
 */
public final class Favorites {
    private Favorites() {
    }

    private static String key(String n) {
        return n == null ? "" : n.toLowerCase(Locale.ROOT);
    }

    public static boolean is(String name) {
        return ModConfig.get().favFriends.contains(key(name));
    }

    public static void toggle(String name) {
        ModConfig cfg = ModConfig.get();
        String k = key(name);
        if (!cfg.favFriends.remove(k)) {
            cfg.favFriends.add(k);
        }
        ModConfig.save();
    }

    private static int rank(String name, int fallback) {
        int i = ModConfig.get().friendOrder.indexOf(key(name));
        return i >= 0 ? i : 10_000 + fallback;
    }

    /** The friends in the player's order: favourites first. */
    public static List<FriendsService.Friend> sort(List<FriendsService.Friend> in) {
        List<FriendsService.Friend> out = new ArrayList<>(in);
        out.sort(java.util.Comparator.<FriendsService.Friend>comparingInt(f -> is(f.name()) ? 0 : 1)
                .thenComparingInt(f -> rank(f.name(), in.indexOf(f))));
        return out;
    }

    /** Puts {@code name} where {@code before} is (null: at the end), keeping everyone else's place. */
    public static void move(List<FriendsService.Friend> shown, String name, String before) {
        List<String> order = new ArrayList<>();
        for (FriendsService.Friend f : shown) {
            order.add(key(f.name()));
        }
        String k = key(name);
        if (!order.remove(k)) {
            return;
        }
        int at = before == null ? -1 : order.indexOf(key(before));
        order.add(at < 0 ? order.size() : at, k);
        ModConfig cfg = ModConfig.get();
        cfg.friendOrder = order;
        ModConfig.save();
    }
}
