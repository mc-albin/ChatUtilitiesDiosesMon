package chatutilities.core.breeding;

import chatutilities.core.config.ModConfig;
import chatutilities.core.sound.Notifier;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Breeding (guardería) notices and slot timers.
 *
 * <p>Chat lines verified in the player's logs, all prefixed with "[🥚]":
 * "¡Crianza iniciada! Te avisaremos cuando el huevo esté listo.",
 * "¡Tu huevo está listo! Recogelo en un bloque de pasto o usa /guarderia.",
 * "¡Tienes 2 huevo(s) listo(s) para recoger! ...", "Recogiste un huevo de swablu. ¡Camina para eclosionarlo!",
 * "¡Tu huevo eclosionó! Obtuviste un Magnemite." and "Los padres se han quedado en la guardería..." (ignored).
 *
 * <p>Timers come from the DiosesMon client mod's own guardería state
 * ({@code net.diosesmon.client.pokepad.modules.guarderia.ClientGuarderiaState}), read by reflection.
 * The slot list is asked from the server only once after login, once after a breeding starts and
 * once when a local countdown reaches zero; between those the time is counted here.
 */
public final class Breeding {
    public enum Kind { STARTED, READY_MANY, COLLECTED, HATCHED }

    /** A notice for the HUD: short title and line. */
    public record Notice(Kind kind, String title, String line, long at) {
    }

    /** One breeding slot: state name of the client mod, seconds left when read, when it was read. */
    public record Slot(int index, String state, long secondsLeft, long readAt) {
        public boolean ready() {
            return state.equals("EGG_READY");
        }

        public boolean breeding() {
            return state.equals("BREEDING");
        }

        /** Seconds left now, counted down locally. */
        public long left(long now) {
            return Math.max(0, secondsLeft - (now - readAt) / 1000);
        }
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    /** System line with a short bracket prefix such as "[🥚]" (players' messages carry "»"). */
    private static final Pattern PREFIX = Pattern.compile("^\\[[^\\]]{0,6}\\]\\s*(.+)$");
    private static final Pattern STARTED = Pattern.compile("^¡?Crianza iniciada!?", FLAGS);
    private static final Pattern READY = Pattern.compile("^¡?Tu huevo está listo!?", FLAGS);
    private static final Pattern READY_MANY = Pattern.compile("^¡?Tienes (\\d+) huevo\\(?s?\\)? listo", FLAGS);
    private static final Pattern COLLECTED = Pattern.compile("^Recogiste un huevo de ([^.!]+)", FLAGS);
    private static final Pattern HATCHED = Pattern.compile("^¡?Tu huevo eclosionó!?\\s*Obtuviste (?:un|una|a)?\\s*([^.!]+)", FLAGS);

    /** Minimum time between two slot requests to the server. */
    private static final long MIN_REQUEST_GAP = 20_000L;

    private static volatile Notice notice;
    private static volatile long eggReadyAt;
    private static volatile int eggReadyCount;
    private static volatile List<Slot> slots = List.of();
    private static Object lastList;
    private static long lastRequest;
    private static long requestAt;
    private static boolean firstDone;
    private static boolean logged;
    private static int pollTicks;
    private static boolean loaded;
    /**
     * Slot requests sent since login without an answer yet. DiosesMon drops a request silently while
     * its channel is not ready (right after joining), so the first one is retried a few times.
     */
    private static int loginTries;
    private static boolean answered;
    private static final int MAX_LOGIN_TRIES = 4;
    /** A slot list asked by this mod (or by opening the guardería) is trusted even when empty. */
    private static final long TRUST_MS = 15_000L;

    private Breeding() {
    }

    public static Notice notice() {
        return notice;
    }

    public static long eggReadyAt() {
        return eggReadyAt;
    }

    public static int eggReadyCount() {
        return eggReadyCount;
    }

    /** Eggs waiting to be collected: what the server said, or the ready slots when they are more. */
    public static int waiting() {
        int ready = 0;
        for (Slot s : slots()) {
            if (s.ready()) {
                ready++;
            }
        }
        return Math.max(ready, Math.max(0, ModConfig.get().eggsWaiting));
    }

    private static void setWaiting(int n) {
        ModConfig cfg = ModConfig.get();
        int v = Math.max(0, n);
        if (cfg.eggsWaiting != v) {
            cfg.eggsWaiting = v;
            ModConfig.save();
        }
    }

    /** Slots that are breeding or have an egg ready, in slot order. */
    public static List<Slot> slots() {
        load();
        return slots;
    }

    /** A system chat line; true when it was a breeding line. */
    public static boolean onLine(String clean, long now) {
        Matcher p = PREFIX.matcher(clean);
        if (!p.matches() || clean.contains("»")) {
            return false;
        }
        String text = p.group(1).strip();
        ModConfig cfg = ModConfig.get();
        Matcher m;
        if (STARTED.matcher(text).find()) {
            show(Kind.STARTED, "CRIANZA INICIADA", "", now);
            // Ask the slot list once so the timer appears.
            requestAt = now + 2_000L;
            return true;
        }
        if (READY.matcher(text).find()) {
            if (cfg.eggReadyNotice) {
                eggReadyAt = now;
                eggReadyCount = 1;
                Notifier.play(Notifier.Category.EGG);
            }
            setWaiting(ModConfig.get().eggsWaiting + 1);
            requestAt = now + 1_500L;
            return true;
        }
        if ((m = READY_MANY.matcher(text)).find()) {
            // Sent by the server when you join with eggs waiting: the egg box stays until they are collected.
            int n = parse(m.group(1));
            show(Kind.READY_MANY, n == 1 ? "HUEVO LISTO" : n + " HUEVOS LISTOS", "Rec\u00f3gelos en la guarder\u00eda", now);
            if (cfg.eggReadyNotice) {
                eggReadyAt = now;
                eggReadyCount = n;
                Notifier.play(Notifier.Category.EGG);
            }
            setWaiting(n);
            requestAt = now + 1_500L;
            return true;
        }
        if ((m = COLLECTED.matcher(text)).find()) {
            show(Kind.COLLECTED, "HUEVO RECOGIDO", capital(m.group(1)), now);
            dropOneReady(now);
            setWaiting(ModConfig.get().eggsWaiting - 1);
            requestAt = now + 1_500L;
            return true;
        }
        if ((m = HATCHED.matcher(text)).find()) {
            show(Kind.HATCHED, "¡ECLOSIONÓ!", capital(m.group(1)), now);
            return true;
        }
        return false;
    }

    private static void show(Kind kind, String title, String line, long now) {
        if (!ModConfig.get().breedNotices) {
            return;
        }
        notice = new Notice(kind, title, line, now);
        Notifier.play(Notifier.Category.BREED);
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private static String capital(String s) {
        String t = s.strip();
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** Every client tick. */
    public static void tick(boolean loggedIn) {
        if (++pollTicks < 20) {
            return;
        }
        pollTicks = 0;
        long now = System.currentTimeMillis();
        load();
        readState(now);
        // Not where the server says it has no /guarderia (still tried while its commands are not known),
        // and only with the timers turned on.
        if (!loggedIn || !ModConfig.get().breedTimer
                || chatutilities.core.commands.ServerCommands.support("guarderia")
                == chatutilities.core.commands.ServerCommands.Support.NO) {
            return;
        }
        if (!firstDone) {
            firstDone = true;
            requestAt = now + 5_000L;
        }
        // No answer to the login request yet: ask again (every 20 s, a few times).
        if (!answered && loginTries > 0 && loginTries < MAX_LOGIN_TRIES && requestAt == 0
                && now - lastRequest >= MIN_REQUEST_GAP) {
            requestAt = now;
        }
        // A countdown reached zero: ask once to learn whether the egg is ready.
        for (Slot s : slots) {
            if (s.breeding() && s.left(now) == 0 && now - s.readAt() > 3_000L && requestAt == 0
                    && now - lastRequest >= MIN_REQUEST_GAP) {
                requestAt = now;
            }
        }
        if (requestAt != 0 && now >= requestAt && now - lastRequest >= MIN_REQUEST_GAP) {
            requestAt = 0;
            lastRequest = now;
            if (!answered) {
                loginTries++;
            }
            ClientMod.requestSlots();
        }
    }

    /**
     * Leaving the server or changing world. The slots are kept (and saved): the egg notice stays
     * until the egg is collected, even where the guardería is not offered.
     */
    public static void reset() {
        lastList = null;
        firstDone = false;
        requestAt = 0;
        loginTries = 0;
        answered = false;
        notice = null;
        eggReadyAt = 0;
    }

    /** Takes a new slot list when the client mod received one (also when the player opens the guardería). */
    private static void readState(long now) {
        Object list = ClientMod.slotList();
        if (list == null || list == lastList) {
            return;
        }
        lastList = list;
        if (now - lastRequest < TRUST_MS) {
            answered = true;
        }
        // DiosesMon clears its own copy when the world changes: an empty list nobody asked for
        // must not wipe the eggs this mod remembers.
        boolean asked = now - lastRequest < TRUST_MS;
        if (list instanceof List<?> l0 && l0.isEmpty() && !asked && !slots.isEmpty()) {
            return;
        }
        List<Slot> out = new ArrayList<>();
        int total = ClientMod.breedingSeconds();
        if (list instanceof List<?> l) {
            for (Object v : l) {
                Slot s = ClientMod.slot(v, total, now);
                if (s != null && (s.breeding() || s.ready())) {
                    out.add(s);
                }
            }
        }
        slots = List.copyOf(out);
        save();
    }

    /** "Recogiste un huevo": that ready slot is gone right away (the server list confirms later). */
    private static void dropOneReady(long now) {
        List<Slot> out = new ArrayList<>(slots);
        for (int i = 0; i < out.size(); i++) {
            Slot s = out.get(i);
            if (s.ready() || s.breeding() && s.left(now) == 0) {
                out.remove(i);
                slots = List.copyOf(out);
                save();
                return;
            }
        }
    }

    private static java.nio.file.Path file() {
        return ModConfig.configDir == null ? null
                : ModConfig.configDir.resolve("chatutilitiesdiosesmon").resolve("guarderia.json");
    }

    /** Slots saved by an earlier session (their countdown went on while the game was closed). */
    private static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        java.nio.file.Path f = file();
        if (f == null || !java.nio.file.Files.exists(f)) {
            return;
        }
        try {
            Slot[] saved = new com.google.gson.Gson().fromJson(java.nio.file.Files.readString(f), Slot[].class);
            if (saved != null && slots.isEmpty()) {
                List<Slot> out = new ArrayList<>();
                for (Slot s : saved) {
                    if (s != null && s.state() != null) {
                        out.add(s);
                    }
                }
                slots = List.copyOf(out);
            }
        } catch (Exception ignored) {
            // A broken file only loses the remembered eggs.
        }
    }

    private static void save() {
        java.nio.file.Path f = file();
        if (f == null) {
            return;
        }
        try {
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.writeString(f, new com.google.gson.Gson().toJson(slots.toArray(new Slot[0])));
        } catch (Exception ignored) {
            // Not saved: the notice still works for this session.
        }
    }

    /** "12:34" or "1:02:03". */
    public static String format(long seconds) {
        long s = Math.max(0, seconds);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format("%d:%02d", s / 60, s % 60);
    }

    /** Reflection bridge to the DiosesMon client mod (read-only, plus its own slot request). */
    private static final class ClientMod {
        private static final String PKG = "net.diosesmon.client.pokepad.modules.guarderia.";
        private static boolean resolved;
        private static Object state;
        private static Method requestSlots;

        private static Object state() {
            if (!resolved) {
                resolved = true;
                try {
                    Class<?> c = Class.forName(PKG + "ClientGuarderiaState");
                    state = c.getMethod("get").invoke(null);
                    requestSlots = Class.forName(PKG + "GuarderiaClientNetwork").getMethod("requestSlots");
                } catch (Throwable ignored) {
                    state = null;
                }
            }
            return state;
        }

        private static Object call(Object target, String method) throws Exception {
            Method m = target.getClass().getMethod(method);
            m.setAccessible(true);
            return m.invoke(target);
        }

        static Object slotList() {
            Object s = state();
            if (s == null) {
                return null;
            }
            try {
                return call(s, "slots");
            } catch (Throwable e) {
                return null;
            }
        }

        static int breedingSeconds() {
            Object s = state();
            try {
                return s == null ? 0 : ((Number) call(s, "breedingSeconds")).intValue();
            } catch (Throwable e) {
                return 0;
            }
        }

        static Slot slot(Object v, int total, long now) {
            try {
                int index = ((Number) call(v, "index")).intValue();
                Object st = call(v, "state");
                String state = st == null ? "" : ((Enum<?>) st).name();
                long remaining = ((Number) call(v, "remaining")).longValue();
                double progress = ((Number) call(v, "progress")).doubleValue();
                long seconds = seconds(remaining, progress, total);
                if (!logged && state.equals("BREEDING")) {
                    logged = true;
                    System.out.println("[ChatUtilities] Guardería: slot " + index + " remaining=" + remaining
                            + " progress=" + progress + " breedingSeconds=" + total + " -> " + seconds + " s");
                }
                return new Slot(index, state, seconds, now);
            } catch (Throwable e) {
                return null;
            }
        }

        /**
         * The unit of "remaining" is not documented: take the reading (seconds or milliseconds)
         * closest to what the progress and the total breeding time say.
         */
        private static long seconds(long remaining, double progress, int total) {
            if (remaining <= 0) {
                return 0;
            }
            long asMs = remaining / 1000;
            if (total > 0 && progress >= 0 && progress <= 1) {
                double expect = (1 - progress) * total;
                return Math.abs(asMs - expect) < Math.abs(remaining - expect) ? asMs : remaining;
            }
            // Without a total: more than 2 days in seconds is surely milliseconds.
            return remaining > 172_800L ? asMs : remaining;
        }

        static void requestSlots() {
            if (state() == null || requestSlots == null) {
                return;
            }
            try {
                requestSlots.invoke(null);
            } catch (Throwable ignored) {
                // The server may not offer the guardería here; the timer simply stays empty.
            }
        }
    }
}
