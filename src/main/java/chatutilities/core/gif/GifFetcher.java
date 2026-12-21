package chatutilities.core.gif;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.OptionalLong;

/**
 * Downloads one GIF with hard limits. Only canonical links from {@link GifLinks} are fetched;
 * redirects are not followed by the HTTP client: each one is checked against the same list and at
 * most {@link #MAX_HOPS} are taken. The body is cut at {@link #MAX_BYTES} whatever the server says,
 * and the file must start like a GIF. No cookies, no player name, nothing but the request itself.
 */
public final class GifFetcher {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    static final int MAX_HOPS = 2;
    private static final Duration CONNECT = Duration.ofSeconds(5);
    private static final Duration TOTAL = Duration.ofSeconds(15);

    /** Why a download failed, shown to the player in plain words. */
    public static final class Failure extends Exception {
        /** True when asking again later may work (the connection failed, not the GIF). */
        public final boolean again;

        public Failure(String message) {
            this(message, false);
        }

        public Failure(String message, boolean again) {
            super(message);
            this.again = again;
        }
    }

    private final HttpClient http;
    private final java.util.function.UnaryOperator<String> check;

    public GifFetcher() {
        this(GifLinks::canonical);
    }

    /** {@code check} turns a URL into the one allowed to be fetched, or null; tests pass their own. */
    GifFetcher(java.util.function.UnaryOperator<String> check) {
        this.check = check;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(CONNECT)
                .build();
    }

    public byte[] fetch(String url) throws Failure {
        String at = check.apply(url);
        if (at == null) {
            throw new Failure("Enlace no permitido");
        }
        for (int hop = 0; hop <= MAX_HOPS; hop++) {
            HttpResponse<InputStream> r;
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(at))
                        .timeout(TOTAL)
                        .header("User-Agent", "Mozilla/5.0 (compatible; ChatUtilities)")
                        .header("Accept", "image/gif")
                        .GET().build();
                r = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            } catch (IOException e) {
                throw new Failure("No se pudo descargar", true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Failure("Cancelado");
            } catch (IllegalArgumentException e) {
                throw new Failure("Enlace no permitido");
            }
            int code = r.statusCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                close(r);
                String loc = r.headers().firstValue("location").orElse("");
                String next;
                try {
                    next = URI.create(at).resolve(loc).toString();
                } catch (IllegalArgumentException e) {
                    next = null;
                }
                if (loc.endsWith("/removed.png")) {
                    // Imgur sends deleted files to this picture.
                    throw new Failure("El GIF ya no existe");
                }
                if (next == null || check.apply(next) == null) {
                    // Sent somewhere that is not on the list (or not shaped like a GIF there): not followed.
                    throw new Failure("Enlace no permitido");
                }
                // The checked address itself is followed (Giphy moves files between its own servers).
                at = next;
                continue;
            }
            if (code != 200) {
                close(r);
                throw new Failure(code == 404 || code == 410 ? "El GIF ya no existe" : "No se pudo descargar", code == 429 || code >= 500);
            }
            OptionalLong len = r.headers().firstValueAsLong("content-length");
            if (len.isPresent() && len.getAsLong() > MAX_BYTES) {
                close(r);
                throw new Failure("GIF demasiado grande");
            }
            // A server that sends slowly cannot hold the download: the body is closed after 20 s.
            InputStream body = r.body();
            java.util.concurrent.CompletableFuture.delayedExecutor(20, java.util.concurrent.TimeUnit.SECONDS)
                    .execute(() -> {
                        try {
                            body.close();
                        } catch (IOException ignored) {
                            // already closed
                        }
                    });
            return readCapped(body);
        }
        throw new Failure("Demasiadas redirecciones");
    }

    /** Reads at most MAX_BYTES; more than that, or something that is not a GIF, is refused. */
    static byte[] readCapped(InputStream in) throws Failure {
        try (in) {
            byte[] buf = new byte[64 * 1024];
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > MAX_BYTES) {
                    throw new Failure("GIF demasiado grande");
                }
                out.write(buf, 0, n);
                if (out.size() >= 6 && out.size() - n < 6 && !looksLikeGif(out.toByteArray())) {
                    throw new Failure("No es un GIF");
                }
            }
            byte[] all = out.toByteArray();
            if (!looksLikeGif(all)) {
                throw new Failure("No es un GIF");
            }
            return all;
        } catch (IOException e) {
            throw new Failure("No se pudo descargar", true);
        }
    }

    static boolean looksLikeGif(byte[] b) {
        return b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a';
    }

    private static void close(HttpResponse<InputStream> r) {
        try {
            r.body().close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
