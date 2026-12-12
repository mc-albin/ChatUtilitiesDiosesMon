package chatutilities.core;

import chatutilities.core.sound.Notifier;

/**
 * Short on-screen notices of the newer features (new offer in Comercio, added to or removed from a
 * protection, group messages). Offers and protections share the breeding notice's place; group
 * messages have a place of their own.
 */
public final class Notices {
    public enum Kind { LISTING, PROTECTION, GROUP }

    public record Notice(Kind kind, String title, String line, long at) {
    }

    private static volatile Notice last;
    private static volatile Notice group;

    private Notices() {
    }

    /** Newest offer or protection notice. */
    public static Notice last() {
        return last;
    }

    /** Newest group message notice. */
    public static Notice group() {
        return group;
    }

    /** Shows a notice and plays its sound, unless it is turned off in the settings. */
    public static void push(Kind kind, String title, String line) {
        var cfg = chatutilities.core.config.ModConfig.get();
        boolean on = switch (kind) {
            case LISTING -> cfg.noticeNewListing;
            case PROTECTION -> cfg.noticeProtection;
            case GROUP -> cfg.noticeGroups;
        };
        if (!on) {
            return;
        }
        Notice n = new Notice(kind, title, line, System.currentTimeMillis());
        if (kind == Kind.GROUP) {
            group = n;
        } else {
            last = n;
        }
        Notifier.play(switch (kind) {
            case LISTING -> Notifier.Category.NEW_LISTING;
            case PROTECTION -> Notifier.Category.PROTECTION;
            case GROUP -> Notifier.Category.GROUP;
        });
    }

    public static void clear() {
        last = null;
        group = null;
    }
}
