package chatutilities.core;

import chatutilities.core.sound.Notifier;

/**
 * Short on-screen notices of the newer features (new offer in Comercio, added to or removed from a
 * protection, group messages, events, the creator's stream). Every kind keeps its own newest notice
 * and has its own place on screen (moved in the HUD editor), so one never hides another.
 */
public final class Notices {
    public enum Kind { LISTING, PROTECTION, GROUP, EVENT, LIVE, RAID }

    public record Notice(Kind kind, String title, String line, long at) {
    }

    private static final Notice[] newest = new Notice[Kind.values().length];

    private Notices() {
    }

    /** Newest notice of one kind, or null. */
    public static Notice get(Kind kind) {
        return newest[kind.ordinal()];
    }

    /** Shows a notice and plays its sound, unless it is turned off in the settings. */
    public static void push(Kind kind, String title, String line) {
        var cfg = chatutilities.core.config.ModConfig.get();
        boolean on = switch (kind) {
            case LISTING -> cfg.noticeNewListing;
            case PROTECTION -> cfg.noticeProtection;
            case GROUP -> cfg.noticeGroups;
            case EVENT -> cfg.noticeEvents;
            case LIVE -> cfg.noticeLive;
            case RAID -> cfg.noticeFriendRaid;
        };
        if (!on) {
            return;
        }
        Notice n = new Notice(kind, title, line, System.currentTimeMillis());
        newest[kind.ordinal()] = n;
        Notifier.play(switch (kind) {
            case LISTING -> Notifier.Category.NEW_LISTING;
            case PROTECTION -> Notifier.Category.PROTECTION;
            case GROUP -> Notifier.Category.GROUP;
            case EVENT, LIVE -> Notifier.Category.EVENT;
            case RAID -> Notifier.Category.RAID_INVITE;
        });
    }

    /** Takes one kind's notice off the screen (seen). */
    public static void dismiss(Kind kind) {
        newest[kind.ordinal()] = null;
    }

    public static void clear() {
        java.util.Arrays.fill(newest, null);
    }
}
