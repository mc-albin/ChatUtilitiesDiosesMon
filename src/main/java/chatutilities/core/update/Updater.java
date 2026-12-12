package chatutilities.core.update;

import chatutilities.core.ChatUtilitiesCore;
import chatutilities.core.config.ModConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;

/**
 * Self-update from the clan's GitHub releases. On start it reads
 * {@code https://github.com/<repo>/releases/latest/download/latest.json}
 * ({@code {"version":"1.1.0","sha256":"...","notes":"..."}}). When that version is newer, the
 * panel offers an "Actualizar" button; the jar is downloaded from
 * {@code https://github.com/<repo>/releases/download/v<version>/ChatUtilitiesDiosesMon.jar}, its SHA-256
 * is checked against latest.json, and it replaces the installed jar when the game closes.
 * The download address is built here from the repository and the version, never taken from the
 * JSON, so latest.json cannot send players anywhere else.
 */
public final class Updater {
    public enum State { DISABLED, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY, ERROR }

    private static final String JAR_NAME = "ChatUtilitiesDiosesMon.jar";
    private static final long MAX_JAR_BYTES = 32L * 1024 * 1024;
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static volatile State state = State.DISABLED;
    private static volatile String latest = "";
    private static volatile String expectedSha = "";
    private static volatile String notes = "";
    private static volatile String error = "";
    private static volatile long availableAt;
    private static String repo = "";
    private static Path staged;

    private Updater() {
    }

    public static State state() {
        return state;
    }

    public static String latestVersion() {
        return latest;
    }

    public static String notes() {
        return notes;
    }

    public static String error() {
        return error;
    }

    /** When the update was found (for the one-time notice). */
    public static long availableAt() {
        return availableAt;
    }

    public static String currentVersion() {
        return FabricLoader.getInstance().getModContainer(ChatUtilitiesCore.MOD_ID)
                .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("0");
    }

    /** While playing, GitHub is asked again this often (only while no update was found yet). */
    public static final long RECHECK_MS = 30L * 60 * 1000;
    private static volatile long lastCheckAt;
    /** True when the last check could not reach GitHub (offline, GitHub down, no release). */
    private static volatile boolean lastCheckFailed;
    /** When the player last pressed "Buscar actualizaciones"; 0 when the check was automatic. */
    private static volatile long manualAt;

    public static boolean lastCheckFailed() {
        return lastCheckFailed;
    }

    /** When the player's own check finished (for the "ya tienes la última" message), or 0. */
    public static long manualAt() {
        return manualAt;
    }

    /** Reads the repository from chatutilitiesdiosesmon-update.properties and checks in the background. */
    public static void checkAsync() {
        repo = readRepo();
        if (!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
            state = State.DISABLED;
            return;
        }
        resumeStaged();
        if (state == State.READY) {
            startInstaller();
            return;
        }
        fetchLatest();
    }

    /** Called every client tick: asks GitHub again every 30 minutes while nothing was found. */
    public static void tick() {
        if (state == State.UP_TO_DATE && System.currentTimeMillis() - lastCheckAt > RECHECK_MS) {
            manualAt = 0;
            fetchLatest();
        }
    }

    /** "Buscar actualizaciones" button: checks now (does nothing while a check or download runs). */
    public static void checkNow() {
        if (state == State.UP_TO_DATE || state == State.ERROR && latest.isEmpty()) {
            manualAt = -1;
            fetchLatest();
        }
    }

    private static void fetchLatest() {
        lastCheckAt = System.currentTimeMillis();
        state = State.CHECKING;
        String url = "https://github.com/" + repo + "/releases/latest/download/latest.json";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "ChatUtilitiesDiosesMon-Updater").GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
            if (manualAt == -1) {
                manualAt = System.currentTimeMillis();
            }
            if (err != null || res.statusCode() != 200) {
                // No release yet, offline or GitHub down: just stay quiet (tried again later).
                lastCheckFailed = true;
                state = State.UP_TO_DATE;
                return;
            }
            lastCheckFailed = false;
            try {
                JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
                String v = o.get("version").getAsString().strip();
                String sha = o.get("sha256").getAsString().strip().toLowerCase(Locale.ROOT);
                if (!v.matches("[0-9A-Za-z.+-]{1,32}") || !sha.matches("[0-9a-f]{64}")) {
                    state = State.UP_TO_DATE;
                    return;
                }
                latest = v;
                expectedSha = sha;
                notes = o.has("notes") ? o.get("notes").getAsString() : "";
                if (newer(v, currentVersion())) {
                    availableAt = System.currentTimeMillis();
                    state = State.AVAILABLE;
                } else {
                    state = State.UP_TO_DATE;
                }
            } catch (RuntimeException e) {
                state = State.UP_TO_DATE;
            }
        });
    }

    /** Player pressed "Actualizar": download and verify; installed when the game closes. */
    public static void downloadAsync() {
        if (state != State.AVAILABLE && state != State.ERROR) {
            return;
        }
        state = State.DOWNLOADING;
        String url = "https://github.com/" + repo + "/releases/download/v" + latest + "/" + JAR_NAME;
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                .header("User-Agent", "ChatUtilitiesDiosesMon-Updater").GET().build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).whenComplete((res, err) -> {
            if (err != null || res.statusCode() != 200) {
                fail("No se pudo descargar la actualización.");
                return;
            }
            try (InputStream in = res.body()) {
                byte[] data = in.readNBytes((int) MAX_JAR_BYTES + 1);
                if (data.length == 0 || data.length > MAX_JAR_BYTES) {
                    fail("La descarga no es válida.");
                    return;
                }
                String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                if (!sha.equals(expectedSha)) {
                    fail("La huella del archivo no coincide; no se instaló.");
                    return;
                }
                Path dir = ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("update");
                Files.createDirectories(dir);
                Path file = dir.resolve("ChatUtilitiesDiosesMon-" + latest + ".jar");
                Files.write(file, data);
                staged = file;
                state = State.READY;
                startInstaller();
            } catch (IOException | NoSuchAlgorithmException e) {
                fail("No se pudo guardar la actualización.");
            }
        });
    }

    /** True once the helper that copies the jar after the game exits is running. */
    private static volatile boolean helperStarted;

    /** Game closing: make sure the helper that installs the download is running. */
    public static void applyOnExit() {
        startInstaller();
    }

    /**
     * Starts, as soon as a verified download is ready, a small helper that waits for the game to
     * exit and then copies the new jar over the installed one. Started right away (not when the
     * game closes) so it also works when the game is closed from the launcher or crashes.
     */
    private static synchronized void startInstaller() {
        if (helperStarted || state != State.READY || staged == null || !Files.isRegularFile(staged)) {
            return;
        }
        Optional<Path> target = installedJar();
        if (target.isEmpty()) {
            return;
        }
        helperStarted = copyAfterExit(staged, target.get());
    }

    /**
     * Starts the helper ({@link Installer}) that copies the download once the game has exited.
     * It runs with javaw, which has no console, so no window opens. It runs from its own copy of
     * this jar, because the installed jar is the file being replaced. Launchers such as
     * CurseForge run the game inside a Windows job and kill every process of that job when the
     * game ends, so on Windows the helper is created through WMI, which puts it outside the job.
     * If WMI fails, the helper is started directly. It writes instalar.log next to the download.
     */
    private static boolean copyAfterExit(Path from, Path to) {
        try {
            Path dir = from.getParent();
            Path log = dir.resolve("instalar.log");
            Files.deleteIfExists(log);
            Files.deleteIfExists(dir.resolve("instalar.ps1"));
            try (var old = Files.list(dir)) {
                for (Path f : old.toList()) {
                    if (f.getFileName().toString().startsWith("ayudante-")) {
                        try {
                            Files.deleteIfExists(f);
                        } catch (IOException ignored) {
                            // Still in use by a helper that is running.
                        }
                    }
                }
            }
            long pid = ProcessHandle.current().pid();
            Path helper = dir.resolve("ayudante-" + pid + ".jar");
            Files.copy(to, helper, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            List<String> cmd = List.of(javaBin().toString(), "-Xmx32m", "-cp", helper.toAbsolutePath().toString(),
                    Installer.class.getName(), String.valueOf(pid), from.toAbsolutePath().toString(),
                    to.toAbsolutePath().toString(), log.toAbsolutePath().toString());
            if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
                new ProcessBuilder(cmd).start();
                return true;
            }
            Thread t = new Thread(() -> startOutsideJob(cmd), "updater-installer");
            t.setDaemon(true);
            t.start();
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Creates the helper through WMI (outside the launcher's job); starts it directly if that fails. */
    private static void startOutsideJob(List<String> cmd) {
        StringBuilder line = new StringBuilder();
        for (String a : cmd) {
            line.append(line.isEmpty() ? "" : " ").append('"').append(a).append('"');
        }
        String launcher = "$c = '" + line.toString().replace("'", "''") + "'\n"
                + "$r = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{ CommandLine = $c }\n"
                + "if ($r -and $r.ReturnValue -eq 0) { exit 0 } else { exit 1 }\n";
        String encoded = java.util.Base64.getEncoder().encodeToString(launcher.getBytes(StandardCharsets.UTF_16LE));
        boolean ok = false;
        try {
            // Started by Java, this PowerShell gets no window; it only asks WMI to create the helper.
            Process p = new ProcessBuilder(List.of("powershell", "-NoProfile", "-NonInteractive",
                    "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded))
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (p.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)) {
                ok = p.exitValue() == 0;
            } else {
                p.destroyForcibly();
            }
        } catch (IOException e) {
            ok = false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!ok) {
            try {
                new ProcessBuilder(cmd).start();
            } catch (IOException ignored) {
                // Offered again on the next start.
            }
        }
    }

    /** javaw next to the game's own Java, so the helper has no console; java when there is none. */
    private static Path javaBin() {
        Path bin = ProcessHandle.current().info().command().map(Path::of).map(Path::getParent)
                .orElse(Path.of(System.getProperty("java.home"), "bin"));
        for (Path b : List.of(bin, Path.of(System.getProperty("java.home"), "bin"))) {
            for (String n : List.of("javaw.exe", "java.exe", "java")) {
                if (Files.isRegularFile(b.resolve(n))) {
                    return b.resolve(n);
                }
            }
        }
        return Path.of("java");
    }

    /**
     * A verified download left from last time (the copy did not happen): offer it again if it is
     * still newer than the installed version, otherwise delete it.
     */
    private static void resumeStaged() {
        Path dir = ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("update");
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var files = Files.list(dir)) {
            for (Path f : files.toList()) {
                String name = f.getFileName().toString();
                if (!name.startsWith("ChatUtilitiesDiosesMon-") || !name.endsWith(".jar")) {
                    continue;
                }
                String v = name.substring("ChatUtilitiesDiosesMon-".length(), name.length() - 4);
                if (newer(v, currentVersion())) {
                    latest = v;
                    staged = f;
                    state = State.READY;
                } else {
                    Files.deleteIfExists(f);
                }
            }
        } catch (IOException ignored) {
            // Nothing to resume.
        }
    }

    /** The jar this mod was loaded from (absent in the development environment). */
    private static Optional<Path> installedJar() {
        Optional<ModContainer> mod = FabricLoader.getInstance().getModContainer(ChatUtilitiesCore.MOD_ID);
        if (mod.isEmpty()) {
            return Optional.empty();
        }
        for (Path p : mod.get().getOrigin().getPaths()) {
            if (Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    private static void fail(String message) {
        error = message;
        state = State.ERROR;
    }

    private static String readRepo() {
        try (InputStream in = Updater.class.getResourceAsStream("/chatutilitiesdiosesmon-update.properties")) {
            if (in == null) {
                return "";
            }
            Properties p = new Properties();
            p.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            return p.getProperty("repo", "").strip();
        } catch (IOException e) {
            return "";
        }
    }

    /** True when {@code a} is a higher version than {@code b} (numbers compared part by part). */
    static boolean newer(String a, String b) {
        String[] x = a.split("[.+-]");
        String[] y = b.split("[.+-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? num(x[i]) : 0;
            int yi = i < y.length ? num(y[i]) : 0;
            if (xi != yi) {
                return xi > yi;
            }
        }
        return false;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
