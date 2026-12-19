package chatutilities.core.gif;

import chatutilities.core.config.ModConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * The player's GIFs at hand: the ones sent lately and the ones saved as favourite (right click on a
 * GIF in the chat or in the picker). Only links that pass {@link GifLinks} are kept.
 */
public final class GifSaved {
    public static final int MAX_RECENT = 24;
    public static final int MAX_FAV = 48;

    private GifSaved() {
    }

    /** A list from the config without broken, repeated or extra links. */
    public static List<String> clean(List<String> in, int max) {
        List<String> out = new ArrayList<>();
        if (in != null) {
            for (String u : in) {
                if (GifLinks.isCanonical(u) && !out.contains(u) && out.size() < max) {
                    out.add(u);
                }
            }
        }
        return out;
    }

    public static synchronized List<String> recent() {
        return List.copyOf(ModConfig.get().gifRecent);
    }

    public static synchronized List<String> favourites() {
        return List.copyOf(ModConfig.get().gifFav);
    }

    public static synchronized boolean isFavourite(String url) {
        return ModConfig.get().gifFav.contains(url);
    }

    /** A GIF was sent: it goes first in Recientes. */
    public static synchronized void sent(String url) {
        if (!GifLinks.isCanonical(url)) {
            return;
        }
        List<String> r = ModConfig.get().gifRecent;
        r.remove(url);
        r.add(0, url);
        while (r.size() > MAX_RECENT) {
            r.remove(r.size() - 1);
        }
        ModConfig.save();
    }

    /** Saves or removes a favourite; returns true when it is now saved. */
    public static synchronized boolean toggleFavourite(String url) {
        if (!GifLinks.isCanonical(url)) {
            return false;
        }
        List<String> f = ModConfig.get().gifFav;
        boolean now;
        if (f.remove(url)) {
            now = false;
        } else {
            f.add(0, url);
            while (f.size() > MAX_FAV) {
                f.remove(f.size() - 1);
            }
            now = true;
        }
        ModConfig.save();
        return now;
    }
}
