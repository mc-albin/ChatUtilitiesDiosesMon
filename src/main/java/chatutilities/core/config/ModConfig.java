package chatutilities.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Persistent settings stored in config/chatutilitiesdiosesmon.json. */
public final class ModConfig {
    /** Floating notices of the server's short answers: paid, healed (you or your team), repaired, wait, night vision. */
    public boolean quickPaid = true;
    public boolean quickHeal = true;
    public boolean quickRepair = true;
    public boolean quickWait = true;
    public boolean quickNight = true;
    /** No notices or sounds while in one of the server's lobbies. */
    public boolean lobbyQuiet = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static ModConfig instance = new ModConfig();
    /** Set by the loader module before {@link #load()}. */
    public static Path configDir = Path.of("config");

    public boolean tpNotifications = true;
    public boolean messageNotifications = true;
    public boolean notifyPrivate = true;
    public boolean notifyClan = true;
    /** Notification anchors as screen fractions (0..1). */
    public float tpX = 0.5f;
    public float tpY = 0.02f;
    public float msgX = 0.99f;
    public float msgY = 0.35f;
    /** Fixed "unread private messages" pill: stays on screen until they are read. */
    public boolean pendingPill = true;
    public float pendX = 0.99f;
    public float pendY = 0.22f;
    public int notificationSeconds = 6;
    /** Panel background alpha (60..255). */
    public int panelOpacity = 205;
    public boolean hideClanInVanilla = false;
    /** Floating clan chat viewer. */
    public boolean clanViewer = true;
    public int clanViewerLines = 5;
    /** Sits right above the vanilla chat instead of a free position. */
    public boolean clanAttach = true;
    public float clanX = 0f;
    public float clanY = 0.5f;
    /** Clan viewer shows only the heads of who wrote, with how many unread messages each. */
    public boolean clanHeads = false;
    /** Friend request / "new PC" notice and its position. */
    public boolean friendNotice = true;
    public float frX = 0.99f;
    public float frY = 0.5f;
    /** Notification tones (Notifier.Tone names) and volumes 0..100. */
    public String soundTp = "BELL";
    public String soundPrivate = "PLING";
    public String soundClan = "NONE";
    public int volumeTp = 70;
    public int volumePrivate = 70;
    public int volumeClan = 50;
    /** Raid invitation sound, and the sound for new posts in the Raids tab (off until chosen). */
    public String soundRaidInvite = "BELL";
    public String soundRaidPost = "NONE";
    public int volumeRaidInvite = 70;
    public int volumeRaidPost = 60;
    /** Raid invitation notice: stays on screen until accepted or expired, with the key to accept. */
    public boolean raidInviteNotice = true;
    public String lastSection = "chat";
    /** True once the "press H to open the panel" welcome notice has been shown after installing. */
    public boolean welcomeShown = false;
    /** Panel size: 0 small, 1 normal, 2 large. */
    public int panelSize = 1;
    /** Width of the floating notices (private messages, TP, raids). */
    public int toastWidth = 190;
    /** Width of the floating clan viewer; 0 = same as the vanilla chat. */
    public int clanWidth = 0;
    /** Whole-notice scale (box, head and text) of the private-message notice, 0.5..2. */
    public float toastScale = 1f;
    /** Whole-notice scale of the TP and raid notices, independent from the private one. */
    public float tpScale = 1f;
    /** Clan messages on screen at the same time (the rest wait their turn). */
    public int clanMaxShown = 2;
    /** Hide Minecraft's chat messages (opening the chat with T shows only the typing box). */
    public boolean hideVanillaChat = true;
    /** Size of the scoreboard sidebar, 0.4..1 (never hidden). */
    public float scoreboardScale = 1f;
    /** Whole-notice scale of the clan messages, 0.5..2. */
    public float clanScale = 1f;
    /** Colour theme: a Theme.Preset name (OCEANO, ESMERALDA, ..., CUSTOM). */
    public String theme = "OCEANO";
    /** Custom theme accent and background (RGB 0xRRGGBB), used when theme is CUSTOM. */
    public int customAccent = 0x5CC8FF;
    public int customBase = 0x06121F;
    /** True once the user has picked custom colours (otherwise they start from the active theme). */
    public boolean customSet = false;
    /** Friends and friends' raids through the friends server. */
    public boolean friendsEnabled = true;
    /** Your friends see the raid you lead, with a Unirme button. */
    public boolean shareRaid = true;
    /** "Aparecer desconectado": friends see you offline (the mod icon still shows to everyone). */
    public boolean appearOffline = false;
    /** Friends server address; empty = the built-in one. */
    public String friendsServer = "";
    /** Panel layout: 0 side bar on the right, 1 quick commands on top and sections at the bottom. */
    public int panelLayout = 0;
    /** Lateral layout: side of the section dock, 0 left, 1 right. */
    public int panelSide = 0;
    /** Lateral layout: side of the quick command dock, 0 left, 1 right. */
    public int quickSide = 0;
    /** Quick commands turned off by the player (QuickCommand ids). */
    public java.util.List<String> quickOff = new java.util.ArrayList<>();
    /** Quick commands the player added: the ones that start turned off (QuickCommand ids). */
    public java.util.List<String> quickOn = new java.util.ArrayList<>();
    /** Order of the quick commands chosen by dragging them (QuickCommand ids); missing ids go last. */
    public java.util.List<String> quickOrder = new java.util.ArrayList<>();
    /** Order of the panel sections (Section ids) and the ones turned off. */
    public java.util.List<String> sectionOrder = new java.util.ArrayList<>();
    public java.util.List<String> sectionOff = new java.util.ArrayList<>();
    /** Panel moved with the right mouse button: offset from its centred place, in panel pixels. */
    public int panelDX = 0;
    public int panelDY = 0;
    /** Quick command dock and section dock: offset from their default place and orientation. */
    public int quickDX = 0;
    public int quickDY = 0;
    public int secDX = 0;
    public int secDY = 0;
    /** 0 = as the layout says, 1 = vertical, 2 = horizontal. */
    public int quickOrient = 0;
    public int secOrient = 0;
    /** Trade posts (the Comercio filter of the chat) and raid posts from players who have a raid. */
    public String soundTrade = "NONE";
    public int volumeTrade = 60;
    public String soundRaidOffer = "NONE";
    public int volumeRaidOffer = 60;
    /** Breeding: notices (started, collected, hatched), the egg-ready notice in the centre and the timers. */
    public boolean breedNotices = true;
    public boolean eggReadyNotice = true;
    /** Eggs the server said are waiting ("Tienes N huevos listos"), kept until they are collected. */
    public int eggsWaiting;
    public boolean breedTimer = true;
    /** The mod's icon beside players who have it: in the Tab list and above their heads. */
    public boolean modIconTab = true;
    public boolean modIconHead = true;
    /** Where the profile bookmark sticks out of the panel: 0 left edge, 100 right edge. */
    public int profileMark = 90;
    /** Side of the panel the profile box sticks out of (0 top, 1 left, 2 right, 3 bottom) and its place along it. */
    public int profileSide = 1;
    /** Version whose "what's new" walk was already offered. */
    public String seenNews = "";
    public int profilePos = 0;
    /** Side of the creator's box (0 = next to the profile box, else like profileSide) and its place along it. */
    public int creatorSide = 0;
    public int creatorPos = 0;
    /** Events already shown in the "new event" pop-up when the panel opens (each one only once). */
    public java.util.List<Long> seenEvents = new java.util.ArrayList<>();
    /** Events whose "it is on now" notice this player already got. */
    public java.util.List<Long> toldEvents = new java.util.ArrayList<>();
    public String soundBreed = "CHIME";
    public int volumeBreed = 60;
    public String soundEgg = "LEVEL";
    public int volumeEgg = 70;
    public float breedX = 0.99f;
    public float breedY = 0.65f;
    public float timerX = 0.005f;
    /** Own size of every notice, 0.5..2 (the editor's corner handle). */
    public float frScale = 1f;
    public float pendScale = 1f;
    public float breedScale = 1f;
    public float legScale = 1f;
    /** Width of the legendary card set in Mover avisos (130-300); 0 grows it to fit the text. */
    public int legWidth = 0;
    public float eggScale = 1f;
    public float timerScale = 1f;
    /** "Only heads" clan viewer: its own position, apart from the full messages. */
    public float headsX = 0.01f;
    public float headsY = 0.62f;
    /** Legendary spawn notice: on/off, sound and position. */
    public boolean legendNotice = true;
    /** Hide the server's legendary boss bar while the card above shows the same countdown. */
    public boolean hideLegendBar = true;
    public String soundLegend = "BIG_BELL";
    public int volumeLegend = 70;
    public float legX = 0.5f;
    public float legY = 0.12f;
    /**
     * Cobblemon's party bar: shown while the panel is open, moved (pixels from its own place),
     * resized and faded from the HUD editor and Config > Equipo.
     */
    /** Favourite friends and the dragged order of the friend list (lower-case names). */
    public java.util.List<String> favFriends = new java.util.ArrayList<>();
    public java.util.List<String> friendOrder = new java.util.ArrayList<>();
    /** Christmas decorations: 0 automatic (1 Dec to 6 Jan), 1 always, 2 never; lights blink. */
    public int xmasDecor = 0;
    /** Notice when the mod's creator starts streaming on Twitch. */
    public boolean noticeLive = true;
    public boolean xmasLights = true;
    /** Santa hat on your head in the panel and the profile. */
    public boolean xmasHat = true;
    public boolean partyInPanel = true;
    public boolean partyEdit = true;
    public int partyDX = 0;
    public int partyDY = 0;
    public float partyScale = 1f;
    /** Party bar as a row instead of a column. */
    public boolean partyHorizontal = false;
    public float partyAlpha = 1f;
    /** Group message notice: its own place, right side under the breeding notice by default. */
    public float grpX = 0.99f;
    public float grpY = 0.82f;
    public float grpScale = 1f;
    /** Own places of the Comercio, Protecciones, Eventos and Twitch notices (they used to share the breeding one). */
    public float shopX = 0.99f;
    public float shopY = 0.48f;
    public float shopScale = 1f;
    public float protX = 0.99f;
    public float protY = 0.31f;
    public float protScale = 1f;
    public float evtX = 0.5f;
    public float evtY = 0.27f;
    public float evtScale = 1f;
    public float liveX = 0.5f;
    public float liveY = 0.38f;
    public float liveScale = 1f;
    public float fraidX = 0.5f;
    public float fraidY = 0.49f;
    public float fraidScale = 1f;
    /** Clan home names read from the server's /clan home menu the last time it was opened. */
    public java.util.List<String> clanHomes = new java.util.ArrayList<>();
    /** The player's order of the homes in "Todos": "home" and "clan" lists of names. */
    public java.util.Map<String, java.util.List<String>> homeOrder = new java.util.HashMap<>();
    /** The player's own groups of homes: a name, the tab (0 own homes, 1 clan) and the homes in order. */
    public java.util.List<HomeCategory> homeCats = new java.util.ArrayList<>();
    /** Protection id (upper case) to the alias set for it, as the server confirmed it. */
    public java.util.Map<String, String> protAliases = new java.util.HashMap<>();
    /** Last protection list the server sent: "ID|owner(1/0)|x|y|z|size", kept between sessions. */
    public java.util.List<String> protList = new java.util.ArrayList<>();
    /** Icon chosen by the player: "home:name", "clan:name" or "prot:ID" to an item id. */
    public java.util.Map<String, String> icons = new java.util.HashMap<>();
    /** Colour of each kind of action button (TP, MSG, Pagar...), chosen in Tema; missing = default. */
    public java.util.Map<String, Integer> btnColors = new java.util.HashMap<>();
    /** GIFs from Giphy, Tenor, Imgur and Discord sent by mod users: shown in the chat. */
    public boolean gifShow = true;
    /** GIFs load only when clicked (nothing is downloaded until then). */
    public boolean gifTap = false;
    /** GIFs you sent, newest first (canonical links), for the GIF picker. */
    public java.util.List<String> gifRecent = new java.util.ArrayList<>();
    /** GIFs saved with right click, newest first. */
    public java.util.List<String> gifFav = new java.util.ArrayList<>();
    /** How often each emoji was picked (key: code point in hex), for the Frecuentes tab of the picker. */
    public java.util.Map<String, Integer> emojiUse = new java.util.HashMap<>();
    /** Emojis marked as favourite (right click in the picker), in hex; they lead the Frecuentes tab. */
    public java.util.List<String> emojiFav = new java.util.ArrayList<>();

    public static class HomeCategory {
        public String name = "";
        public int tab;
        public java.util.List<String> homes = new java.util.ArrayList<>();

        public HomeCategory() {
        }

        public HomeCategory(String name, int tab) {
            this.name = name;
            this.tab = tab;
        }
    }
    // ---- 1.5.0 ----
    /** Players ignored with the Ignorar button (lower case): the server's ignore plus hidden in the mod. */
    public java.util.List<String> ignored = new java.util.ArrayList<>();
    /** Private messages only from friends and the players allowed below; the rest are hidden. */
    public boolean pmBlock = false;
    public java.util.List<String> pmAllow = new java.util.ArrayList<>();
    /** Order of the chat tabs (ChatSection.Tab names), dragged with the right mouse button. */
    public java.util.List<String> chatTabOrder = new java.util.ArrayList<>();
    /** Text size of the chat lists in the panel, 0.75..1.5. */
    public float chatTextScale = 1f;
    /** Panel size dragged from its corner (0 = the size chosen in panelSize). */
    public int panelW = 0;
    public int panelH = 0;
    /** Radial quick menu: first key held with its key (0 none, 1 Ctrl, 2 Alt, 3 Shift, or a GLFW key code). */
    /** Wheel key codes from here up are mouse buttons: MOUSE_BASE + GLFW button. */
    public static final int MOUSE_BASE = 1000;
    public int wheelMod = 1;
    /** Key of the quick menu (GLFW key code), G by default. */
    /** Order of the actions on a player in the quick wheel, by id; null keeps the usual order. */
    public java.util.List<String> wheelPlayerSlots;
    public int wheelKey = 71;
    /** Quick wheel without a player: the actions in order (ids, see QuickWheelScreen); null = the usual ones. */
    public java.util.List<String> wheelSlots = null;
    /** Notices: new offer in Comercio, added to / removed from a protection, group messages. */
    public boolean noticeNewListing = true;
    /** Notices of Eventos: a new event, one to review (admins) and 10 minutes before a marked one. */
    public boolean noticeEvents = true;
    public boolean noticeProtection = true;
    public boolean noticeGroups = true;
    /** Notice when a friend is in a raid with room, to ask to join it. */
    public boolean noticeFriendRaid = true;
    /** Servidor tab: which kinds of server announcements it keeps. */
    public boolean srvTreasure = true;
    public boolean srvShop = true;
    public boolean srvLegend = true;
    public boolean srvSanction = true;
    /** Sounds of the categories added later: Notifier.Category name to tone name / volume. */
    public java.util.Map<String, String> sounds = new java.util.HashMap<>();
    public java.util.Map<String, Integer> volumes = new java.util.HashMap<>();
    /** Last stats the server sent for each player scanned with the Pokédex (lower case name). */
    public java.util.Map<String, ScanStats> scans = new java.util.HashMap<>();

    public static class ScanStats {
        public String name = "";
        public int shinies;
        public int legendaries;
        public int medals;
        public long battlesWon;
        public int towerStreak;
        public int caught;
        public int seen;
        public java.util.List<String> medalIds = new java.util.ArrayList<>();
        public long at;
    }

    /** "Huevo listo" notice, in the middle of the screen by default. */
    public float eggX = 0.5f;
    public float eggY = 0.4f;
    public float timerY = 0.01f;

    public static ModConfig get() {
        return instance;
    }

    private static Path path() {
        return configDir.resolve("chatutilitiesdiosesmon.json");
    }

    public static void load() {
        Path p = path();
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                ModConfig loaded = GSON.fromJson(r, ModConfig.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("[ChatUtilities] Config corrupta, usando valores por defecto: " + e.getMessage());
            }
        }
        instance.sanitize();
        save();
    }

    private static String savedText;

    /** Saves in the background; the file is written only when something changed. */
    public static void save() {
        String text = GSON.toJson(instance);
        if (!text.equals(savedText)) {
            savedText = text;
            chatutilities.core.Disk.write(path(), text);
        }
    }

    static com.google.gson.JsonObject tree() {
        return GSON.toJsonTree(instance).getAsJsonObject();
    }

    /** The current settings with the ones of a copy on top; unknown names are left out. */
    static ModConfig merged(com.google.gson.JsonObject incoming) {
        com.google.gson.JsonObject all = tree();
        for (java.lang.reflect.Field f : ModConfig.class.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && incoming.has(f.getName())) {
                all.add(f.getName(), incoming.get(f.getName()));
            }
        }
        ModConfig next = GSON.fromJson(all, ModConfig.class);
        next.sanitize();
        return next;
    }

    /** Uses the settings of a copy (see Backup); throws, changing nothing, when they do not fit. */
    static void replace(com.google.gson.JsonObject incoming) {
        instance = merged(incoming);
        save();
    }

    public void resetPositions() {
        ModConfig d = new ModConfig();
        tpX = d.tpX;
        tpY = d.tpY;
        msgX = d.msgX;
        msgY = d.msgY;
        pendX = d.pendX;
        pendY = d.pendY;
        clanX = d.clanX;
        clanY = d.clanY;
        frX = d.frX;
        frY = d.frY;
        breedX = d.breedX;
        breedY = d.breedY;
        timerX = d.timerX;
        timerY = d.timerY;
        eggX = d.eggX;
        eggY = d.eggY;
        legX = d.legX;
        grpX = d.grpX;
        grpY = d.grpY;
        shopX = d.shopX;
        shopY = d.shopY;
        protX = d.protX;
        protY = d.protY;
        evtX = d.evtX;
        evtY = d.evtY;
        liveX = d.liveX;
        liveY = d.liveY;
        fraidX = d.fraidX;
        fraidY = d.fraidY;
        legY = d.legY;
        headsX = d.headsX;
        headsY = d.headsY;
    }

    /** Panel and docks back to their default places, orientation and order. */
    public void resetPanel() {
        panelDX = 0;
        panelDY = 0;
        quickDX = 0;
        quickDY = 0;
        secDX = 0;
        secDY = 0;
        quickOrient = 0;
        secOrient = 0;
        quickOrder = new java.util.ArrayList<>();
        sectionOrder = new java.util.ArrayList<>();
        chatTabOrder = new java.util.ArrayList<>();
        panelW = 0;
        panelH = 0;
    }

    public void sanitize() {
        tpX = clamp01(tpX);
        tpY = clamp01(tpY);
        msgX = clamp01(msgX);
        msgY = clamp01(msgY);
        pendX = clamp01(pendX);
        pendY = clamp01(pendY);
        clanX = clamp01(clanX);
        clanY = clamp01(clanY);
        frX = clamp01(frX);
        frY = clamp01(frY);
        clanViewerLines = Math.max(2, Math.min(12, clanViewerLines));
        volumeTp = Math.max(0, Math.min(100, volumeTp));
        volumePrivate = Math.max(0, Math.min(100, volumePrivate));
        volumeClan = Math.max(0, Math.min(100, volumeClan));
        volumeRaidInvite = Math.max(0, Math.min(100, volumeRaidInvite));
        volumeRaidPost = Math.max(0, Math.min(100, volumeRaidPost));
        notificationSeconds = Math.max(1, Math.min(20, notificationSeconds));
        panelOpacity = Math.max(60, Math.min(255, panelOpacity));
        if (lastSection == null) {
            lastSection = "chat";
        }
        panelSize = Math.max(0, Math.min(2, panelSize));
        toastWidth = Math.max(160, Math.min(320, toastWidth));
        clanWidth = clanWidth <= 0 ? 0 : Math.max(180, Math.min(400, clanWidth));
        toastScale = clampScale(toastScale);
        tpScale = clampScale(tpScale);
        scoreboardScale = Float.isNaN(scoreboardScale) ? 1f : Math.max(0.4f, Math.min(1f, scoreboardScale));
        clanMaxShown = Math.max(1, Math.min(5, clanMaxShown));
        clanScale = clampScale(clanScale);
        // The gold theme was removed: old configs that still name it get the default theme.
        if (theme == null || theme.isBlank() || theme.equalsIgnoreCase("DORADO")) {
            theme = "OCEANO";
        }
        if (friendsServer == null) {
            friendsServer = "";
        }
        panelLayout = Math.max(0, Math.min(1, panelLayout));
        panelSide = Math.max(0, Math.min(1, panelSide));
        quickSide = Math.max(0, Math.min(1, quickSide));
        if (favFriends == null) {
            favFriends = new java.util.ArrayList<>();
        }
        if (friendOrder == null) {
            friendOrder = new java.util.ArrayList<>();
        }
        if (quickOn == null) {
            quickOn = new java.util.ArrayList<>();
        }
        if (quickOff == null) {
            quickOff = new java.util.ArrayList<>();
        }
        if (quickOrder == null) {
            quickOrder = new java.util.ArrayList<>();
        }
        if (sectionOrder == null) {
            sectionOrder = new java.util.ArrayList<>();
        }
        if (toldEvents == null) {
            toldEvents = new java.util.ArrayList<>();
        }
        if (seenEvents == null) {
            seenEvents = new java.util.ArrayList<>();
        }
        if (sectionOff == null) {
            sectionOff = new java.util.ArrayList<>();
        }
        quickOrient = Math.max(0, Math.min(2, quickOrient));
        secOrient = Math.max(0, Math.min(2, secOrient));
        volumeTrade = Math.max(0, Math.min(100, volumeTrade));
        volumeRaidOffer = Math.max(0, Math.min(100, volumeRaidOffer));
        volumeBreed = Math.max(0, Math.min(100, volumeBreed));
        volumeEgg = Math.max(0, Math.min(100, volumeEgg));
        breedX = clamp01(breedX);
        breedY = clamp01(breedY);
        timerX = clamp01(timerX);
        eggX = clamp01(eggX);
        legX = clamp01(legX);
        headsX = clamp01(headsX);
        headsY = clamp01(headsY);
        frScale = clampScale(frScale);
        pendScale = clampScale(pendScale);
        breedScale = clampScale(breedScale);
        legScale = clampScale(legScale);
        legWidth = legWidth <= 0 ? 0 : Math.max(130, Math.min(300, legWidth));
        eggScale = clampScale(eggScale);
        timerScale = clampScale(timerScale);
        legY = clamp01(legY);
        grpX = clamp01(grpX);
        grpY = clamp01(grpY);
        grpScale = clampScale(grpScale);
        shopX = clamp01(shopX);
        shopY = clamp01(shopY);
        shopScale = clampScale(shopScale);
        protX = clamp01(protX);
        protY = clamp01(protY);
        protScale = clampScale(protScale);
        evtX = clamp01(evtX);
        evtY = clamp01(evtY);
        evtScale = clampScale(evtScale);
        liveX = clamp01(liveX);
        liveY = clamp01(liveY);
        liveScale = clampScale(liveScale);
        fraidX = clamp01(fraidX);
        fraidY = clamp01(fraidY);
        fraidScale = clampScale(fraidScale);
        partyScale = clampScale(partyScale);
        partyAlpha = Float.isNaN(partyAlpha) ? 1f : Math.max(0.2f, Math.min(1f, partyAlpha));
        volumeLegend = Math.max(0, Math.min(100, volumeLegend));
        gifRecent = chatutilities.core.gif.GifSaved.clean(gifRecent, chatutilities.core.gif.GifSaved.MAX_RECENT);
        gifFav = chatutilities.core.gif.GifSaved.clean(gifFav, chatutilities.core.gif.GifSaved.MAX_FAV);
        if (emojiUse == null) {
            emojiUse = new java.util.HashMap<>();
        }
        if (emojiFav == null) {
            emojiFav = new java.util.ArrayList<>();
        }
        if (btnColors == null) {
            btnColors = new java.util.HashMap<>();
        }
        if (icons == null) {
            icons = new java.util.HashMap<>();
        }
        if (protList == null) {
            protList = new java.util.ArrayList<>();
        }
        if (protAliases == null) {
            protAliases = new java.util.HashMap<>();
        }
        if (homeCats == null) {
            homeCats = new java.util.ArrayList<>();
        }
        homeCats.removeIf(java.util.Objects::isNull);
        for (HomeCategory hc : homeCats) {
            if (hc.name == null) {
                hc.name = "";
            }
            if (hc.homes == null) {
                hc.homes = new java.util.ArrayList<>();
            }
            hc.tab = hc.tab >= 0 && hc.tab <= 2 ? hc.tab : 0;
        }
        if (homeOrder == null) {
            homeOrder = new java.util.HashMap<>();
        }
        homeOrder.values().removeIf(java.util.Objects::isNull);
        if (clanHomes == null) {
            clanHomes = new java.util.ArrayList<>();
        }
        eggY = clamp01(eggY);
        timerY = clamp01(timerY);
        if (ignored == null) {
            ignored = new java.util.ArrayList<>();
        }
        if (pmAllow == null) {
            pmAllow = new java.util.ArrayList<>();
        }
        if (chatTabOrder == null) {
            chatTabOrder = new java.util.ArrayList<>();
        }
        if (sounds == null) {
            sounds = new java.util.HashMap<>();
        }
        if (volumes == null) {
            volumes = new java.util.HashMap<>();
        }
        if (scans == null) {
            scans = new java.util.HashMap<>();
        }
        scans.values().removeIf(java.util.Objects::isNull);
        chatTextScale = Float.isNaN(chatTextScale) || chatTextScale <= 0 ? 1f : Math.max(0.5f, Math.min(2f, chatTextScale));
        panelW = panelW <= 0 ? 0 : Math.max(280, Math.min(4000, panelW));
        panelH = panelH <= 0 ? 0 : Math.max(170, Math.min(3000, panelH));
        wheelMod = wheelMod < 0 || wheelMod > 3 && wheelMod < 32 || wheelMod > MOUSE_BASE + 7 ? 1 : wheelMod;
        customAccent &= 0xFFFFFF;
        customBase &= 0xFFFFFF;
    }

    public static float clampScale(float v) {
        return Float.isNaN(v) || v <= 0 ? 1f : Math.max(0.5f, Math.min(2f, v));
    }

    private static float clamp01(float v) {
        return Float.isNaN(v) ? 0.5f : Math.max(0f, Math.min(1f, v));
    }
}
