package chatutilities.core.gif;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which GIF links the mod may download, and turns each one into a fixed canonical URL.
 *
 * <p>Only four sites are trusted: Giphy, Tenor, Imgur and Discord. A link must be plain ASCII,
 * https, without user, password or port, with a host that is exactly one of {@link #HOSTS} (so
 * "media.giphy.com.evil.net", "evil-media.giphy.com" and look-alike letters are refused), and a path
 * of that site's own shape. The URL that is downloaded is rebuilt from the pieces that matched,
 * never copied from what was pasted, so nothing extra can ride along.
 */
public final class GifLinks {
    /** The only hosts a GIF is ever downloaded from. */
    static final Set<String> HOSTS = Set.of(
            "giphy.com", "media.giphy.com", "media0.giphy.com", "media1.giphy.com", "media2.giphy.com",
            "media3.giphy.com", "media4.giphy.com", "i.giphy.com",
            "media.tenor.com", "media1.tenor.com",
            "i.imgur.com",
            "cdn.discordapp.com", "media.discordapp.net");

    private static final int MAX_LEN = 400;
    private static final Pattern GIPHY_MEDIA = Pattern.compile(
            "^/media/(?:v1\\.[A-Za-z0-9_\\-.]{1,300}/)?([A-Za-z0-9]{4,40})/[A-Za-z0-9_\\-]{1,40}\\.(?:gif|webp)$");
    private static final Pattern GIPHY_SHORT = Pattern.compile("^/([A-Za-z0-9]{4,40})\\.(?:gif|webp)$");
    /** Page links such as giphy.com/gifs/pokemon-pikachu-xT9IgG50Fb7Mi0prBC: the id is the last piece. */
    private static final Pattern GIPHY_PAGE = Pattern.compile("^/(?:gifs|stickers)/(?:[A-Za-z0-9\\-]{0,200}-)?([A-Za-z0-9]{4,40})/?$");
    /** Tenor's share links carry an extra "/m/" (media1.tenor.com/m/ID/name.gif) that its files do not. */
    private static final Pattern TENOR = Pattern.compile("^(?:/m)?/([A-Za-z0-9_\\-]{6,40})/([A-Za-z0-9_\\-.]{1,100})\\.gif$");
    /** Tenor ids end in "AAAA" and a letter for the size; M is the small GIF (about 220 px, a tenth of the weight). */
    private static final Pattern TENOR_SIZE = Pattern.compile("^([A-Za-z0-9_\\-]{2,35}AAAA)[A-Za-z]$");
    private static final Pattern IMGUR = Pattern.compile("^/([A-Za-z0-9]{5,10})\\.(?:gif|gifv)$");
    private static final Pattern DISCORD = Pattern.compile(
            "^/attachments/([0-9]{5,20})/([0-9]{5,20})/([A-Za-z0-9_\\-.]{1,100})\\.gif$");
    private static final Pattern HEX = Pattern.compile("^[0-9a-fA-F]{1,80}$");
    /** Any http(s) word inside a message, to stop GIF links from going to the server chat. */
    private static final Pattern ANY_LINK = Pattern.compile(
            "(?i)(?:^|[\\s(<\\[])(?:https?://)?(?:[a-z0-9\\-]+\\.)*(?:giphy\\.com|tenor\\.com|imgur\\.com|klipy\\.com|discordapp\\.(?:com|net))(?:/\\S*)?");

    private GifLinks() {
    }

    /**
     * The canonical URL to download for a pasted link, or null when the link is not a GIF from a
     * trusted site. Giphy links become the 200 px wide version, which is small and always exists.
     */
    public static String canonical(String text) {
        if (text == null) {
            return null;
        }
        String s = text.strip();
        if (s.isEmpty() || s.length() > MAX_LEN) {
            return null;
        }
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            // Plain printable ASCII only: no spaces, no control characters, no look-alike letters.
            if (ch <= 0x20 || ch >= 0x7F || ch == '\\') {
                return null;
            }
        }
        URI u;
        try {
            u = new URI(s);
        } catch (URISyntaxException e) {
            return null;
        }
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getRawUserInfo() != null || u.getRawFragment() != null
                || u.getPort() != -1 && u.getPort() != 443 || u.getHost() == null || u.getRawPath() == null) {
            return null;
        }
        // The authority must be the bare host: "host@other", "host:port:x" and the like are refused.
        String authority = u.getRawAuthority();
        String host = u.getHost().toLowerCase(Locale.ROOT);
        if (authority == null || !(authority.equalsIgnoreCase(host) || authority.equalsIgnoreCase(host + ":443"))) {
            return null;
        }
        if (!HOSTS.contains(host)) {
            return null;
        }
        String path = u.getRawPath();
        String query = u.getRawQuery();
        if (path.contains("%") || path.contains("//") || path.contains("/../") || path.contains("/./")) {
            return null;
        }
        Matcher m;
        switch (host) {
            case "giphy.com" -> {
                if (query != null) {
                    return null;
                }
                m = GIPHY_PAGE.matcher(path);
                return m.matches() ? giphy(m.group(1)) : null;
            }
            case "i.giphy.com" -> {
                if (query != null) {
                    return null;
                }
                m = GIPHY_SHORT.matcher(path);
                return m.matches() ? giphy(m.group(1)) : null;
            }
            case "media.tenor.com", "media1.tenor.com" -> {
                if (query != null) {
                    return null;
                }
                m = TENOR.matcher(path);
                if (!m.matches()) {
                    return null;
                }
                String id = m.group(1);
                Matcher size = TENOR_SIZE.matcher(id);
                if (size.matches()) {
                    id = size.group(1) + "M";
                }
                return "https://media.tenor.com/" + id + "/" + m.group(2) + ".gif";
            }
            case "i.imgur.com" -> {
                if (query != null) {
                    return null;
                }
                m = IMGUR.matcher(path);
                return m.matches() ? "https://i.imgur.com/" + m.group(1) + ".gif" : null;
            }
            case "cdn.discordapp.com", "media.discordapp.net" -> {
                m = DISCORD.matcher(path);
                if (!m.matches()) {
                    return null;
                }
                String q = discordQuery(query);
                if (q == null) {
                    return null;
                }
                return "https://cdn.discordapp.com/attachments/" + m.group(1) + "/" + m.group(2) + "/" + m.group(3)
                        + ".gif" + q;
            }
            default -> {
                // media.giphy.com and media0-4.giphy.com
                if (query != null && !query.matches("^[A-Za-z0-9=&_\\-.]{0,200}$")) {
                    return null;
                }
                m = GIPHY_MEDIA.matcher(path);
                return m.matches() ? giphy(m.group(1)) : null;
            }
        }
    }

    private static String giphy(String id) {
        return "https://media.giphy.com/media/" + id + "/200w.gif";
    }

    /** Discord signs its links with ex, is and hm (hex); only those are kept. "" without a query. */
    private static String discordQuery(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        String ex = null;
        String is = null;
        String hm = null;
        for (String part : query.split("&")) {
            if (part.isEmpty()) {
                continue;
            }
            int eq = part.indexOf('=');
            if (eq <= 0) {
                return null;
            }
            String k = part.substring(0, eq);
            String v = part.substring(eq + 1);
            if (!HEX.matcher(v).matches()) {
                return null;
            }
            switch (k) {
                case "ex" -> ex = v;
                case "is" -> is = v;
                case "hm" -> hm = v;
                default -> {
                    // Discord's own size hints are dropped; anything else is refused.
                    if (!k.equals("width") && !k.equals("height")) {
                        return null;
                    }
                }
            }
        }
        if (ex == null && is == null && hm == null) {
            return "";
        }
        if (ex == null || is == null || hm == null) {
            return null;
        }
        return "?ex=" + ex + "&is=" + is + "&hm=" + hm;
    }

    /** True when the URL is already in canonical form (what a GIF card may carry). */
    public static boolean isCanonical(String url) {
        return url != null && url.equals(canonical(url));
    }

    /** What to tell the player when a GIF-site link cannot be sent; null when it can. */
    public static String refusal(String text) {
        if (text == null || canonical(text) != null || !mentionsGifSite(text)) {
            return null;
        }
        String t = text.strip();
        if (t.contains(" ")) {
            return "Manda el enlace del GIF solo, sin texto.";
        }
        if (t.toLowerCase(Locale.ROOT).contains("klipy.com")) {
            return "Los GIFs de Klipy no se pueden mandar. Usa Giphy, Tenor, Imgur o Discord.";
        }
        return "Ese enlace no sirve como GIF. Copia el enlace directo del GIF (clic derecho, copiar direcci\u00f3n de imagen).";
    }

    /** True when the text holds a link to one of the GIF sites (it must not go to the server chat). */
    public static boolean mentionsGifSite(String text) {
        return text != null && ANY_LINK.matcher(text).find();
    }
}
