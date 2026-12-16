package chatutilities.core.live;

import chatutilities.core.Notices;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * Whether the mod's creator is streaming on Twitch right now. Asked every 2 minutes while you
 * are in a world (decapi's public uptime page: "... is offline" or the time live).
 * When the stream starts, one notice; the panel shows the creator's box with a live dot.
 */
public final class Twitch {
    public static final String CHANNEL = "ialbin73";
    public static final String NAME = "iAlbin73";
    public static final String URL = "https://www.twitch.tv/" + CHANNEL;
    private static final long EVERY_MS = 120_000L;

    private static volatile boolean live;
    private static volatile boolean checking;
    private static long checkedAt;
    /** The first answer only sets the state: no notice for a stream that was already on. */
    private static boolean known;
    private static HttpClient http;

    private Twitch() {
    }

    public static boolean live() {
        return live;
    }

    public static void tick(long now) {
        if (checking || now - checkedAt < EVERY_MS) {
            return;
        }
        checking = true;
        checkedAt = now;
        try {
            if (http == null) {
                http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://decapi.me/twitch/uptime/" + CHANNEL))
                    .timeout(Duration.ofSeconds(8)).header("User-Agent", "ChatUtilities").GET().build();
            http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
                if (err == null && res.statusCode() == 200) {
                    String b = res.body().toLowerCase(Locale.ROOT);
                    boolean now2 = !b.isBlank() && !b.contains("offline") && !b.contains("error") && !b.contains("not found");
                    // Only the red dot on the creator's box shows it; no on-screen notice.
                    live = now2;
                    known = true;
                }
                checking = false;
            });
        } catch (Exception e) {
            checking = false;
        }
    }
}
