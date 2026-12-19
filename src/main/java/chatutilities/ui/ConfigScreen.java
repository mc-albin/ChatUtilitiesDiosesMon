package chatutilities.ui;

import chatutilities.core.update.Updater;
import chatutilities.core.config.ModConfig;
import chatutilities.core.sound.Notifier;
import chatutilities.ui.widget.UiButton;
import chatutilities.ui.widget.UiSlider;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.function.Consumer;
import java.util.function.Function;

/** Settings, independent from the main panel. Every change is saved immediately. */
public class ConfigScreen extends ScaledScreen {
    public enum Tab {
        ALERTS("Avisos"), CHAT("Chat"), SOUNDS("Sonidos"), SIZES("Tamaños"), COMMANDS("Panel"), THEME("Tema");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private static final int[] DURATIONS = {3, 5, 6, 8, 12, 20};
    private static final int[] CLAN_LINES = {3, 4, 5, 6, 8, 10, 12};
    private static final int[] OPACITIES = {120, 160, 205, 235, 255};
    private static final String[] PANEL_SIZES = {"Pequeño", "Normal", "Grande"};
    private static final int[] TOAST_WIDTHS = {160, 190, 220, 260, 300};
    /** 0 = same width as the vanilla chat. */
    private static final int[] CLAN_WIDTHS = {0, 200, 240, 280, 320, 360};

    private final Screen parent;
    private Tab tab;
    private String note = "";
    private final java.util.List<Object[]> labels = new java.util.ArrayList<>();
    private int noteY;
    private int px;
    private int py;
    private int pw;
    private int ph;
    /** Theme tab: preset tiles, the y of the custom colour labels and the preview box. */
    private final java.util.List<Swatch> swatches = new java.util.ArrayList<>();
    private int themeY;
    private int previewY;
    /** Chips of the action button colours (Tema): top of the row. */
    private int btnY = -1;

    private int[] btnChip(int i) {
        int bx = px + 12;
        int bw = pw - 24;
        int cols = 4;
        int cw = (bw - 4 * (cols - 1)) / cols;
        return new int[]{bx + (i % cols) * (cw + 4), btnY + 12 + (i / cols) * 20, cw, 16};
    }
    /** Custom theme: R, G, B sliders of the accent [0..2] and of the background [3..5], and the hex fields. */
    private final chatutilities.ui.widget.UiSlider[] rgb = new chatutilities.ui.widget.UiSlider[6];
    private chatutilities.ui.widget.UiField accentHex;
    private chatutilities.ui.widget.UiField baseHex;
    private static final int HEX_LABEL = 50;

    private record Swatch(Theme.Preset preset, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public ConfigScreen(Screen parent) {
        this(parent, Tab.ALERTS);
    }

    public ConfigScreen(Screen parent, Tab tab) {
        super(Text.literal("Configuración"));
        this.parent = parent;
        this.tab = tab;
    }

    @Override
    protected int minWidth() {
        return 426;
    }

    @Override
    protected int minHeight() {
        return 342;
    }

    @Override
    protected void initScaled() {
        pw = Math.min(width - 16, 410);
        ph = Math.min(height - 16, 326);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        int bx = px + 12;
        int bw = pw - 24;
        int tx = px + pw - 12;
        for (int i = Tab.values().length - 1; i >= 0; i--) {
            Tab t = Tab.values()[i];
            int tw = textRenderer.getWidth(t.label) + 16;
            tx -= tw;
            addDrawableChild(new UiButton(tx, py + 6, tw, 16, t.label, UiButton.Style.NORMAL, () -> {
                tab = t;
                clearAndInit();
            }).selected(t == tab));
            tx -= 4;
        }
        note = "";
        labels.clear();
        // Line between the switches of the tab and the action buttons at the bottom.
        sepY = py + ph - 36;
        int by = py + 34;
        int half = (bw - 4) / 2;
        ModConfig cfg = ModConfig.get();
        if (tab == Tab.ALERTS) {
            toggle(bx, by, half, "Avisos de TP", c -> c.tpNotifications, c -> c.tpNotifications = !c.tpNotifications);
            toggle(bx + half + 4, by, half, "Invitación raid", c -> c.raidInviteNotice, c -> c.raidInviteNotice = !c.raidInviteNotice);
            by += 22;
            toggle(bx, by, half, "Aviso de privados", c -> c.messageNotifications && c.notifyPrivate, c -> {
                boolean on = !(c.messageNotifications && c.notifyPrivate);
                c.messageNotifications = on;
                c.notifyPrivate = on;
            });
            toggle(bx + half + 4, by, half, "Pendientes fijo", c -> c.pendingPill, c -> c.pendingPill = !c.pendingPill);
            by += 22;
            toggle(bx, by, half, "Visor del clan", c -> c.clanViewer, c -> c.clanViewer = !c.clanViewer);
            slider(bx + half + 4, by, half, "En pantalla", 1, 5, 1, cfg.clanMaxShown,
                    v -> Integer.toString((int) v), v -> cfg.clanMaxShown = (int) v);
            by += 22;
            button(bx, by, half, "Clan: " + (cfg.clanAttach ? "junto al chat" : "posición libre"),
                    () -> cfg.clanAttach = !cfg.clanAttach);
            toggle(bx + half + 4, by, half, "Clan solo cabezas", c -> c.clanHeads, c -> c.clanHeads = !c.clanHeads);
            by += 22;
            slider(bx, by, half, "Avisos", 1, 20, 1, cfg.notificationSeconds,
                    v -> (int) v + " s", v -> cfg.notificationSeconds = (int) v);
            slider(bx + half + 4, by, half, "Opacidad", 25, 100, 1, Math.round(cfg.panelOpacity / 2.55f),
                    v -> (int) v + "%", v -> cfg.panelOpacity = (int) Math.round(v * 2.55));
            by += 22;
            toggle(bx, by, half, "Ocultar clan del chat", c -> c.hideClanInVanilla, c -> c.hideClanInVanilla = !c.hideClanInVanilla);
            toggle(bx + half + 4, by, half, "Ocultar chat MC", c -> c.hideVanillaChat, c -> c.hideVanillaChat = !c.hideVanillaChat);
            by += 22;
            toggle(bx, by, half, "Aviso de amistad", c -> c.friendNotice, c -> c.friendNotice = !c.friendNotice);
            toggle(bx + half + 4, by, half, "Avisos de crianza", c -> c.breedNotices, c -> c.breedNotices = !c.breedNotices);
            by += 22;
            int third = (bw - 8) / 3;
            toggle(bx, by, third, "Huevo listo", c -> c.eggReadyNotice, c -> c.eggReadyNotice = !c.eggReadyNotice);
            toggle(bx + third + 4, by, third, "Tiempos", c -> c.breedTimer, c -> c.breedTimer = !c.breedTimer);
            toggle(bx + 2 * (third + 4), by, bw - 2 * (third + 4), "Legendario", c -> c.legendNotice, c -> c.legendNotice = !c.legendNotice);
            by += 22;
            toggle(bx, by, third, "\u00cdcono en Tab", c -> c.modIconTab, c -> c.modIconTab = !c.modIconTab);
            toggle(bx + third + 4, by, third, "\u00cdcono en nombre", c -> c.modIconHead, c -> c.modIconHead = !c.modIconHead);
            toggle(bx + 2 * (third + 4), by, bw - 2 * (third + 4), "Ocultar barra legend.", c -> c.hideLegendBar,
                    c -> c.hideLegendBar = !c.hideLegendBar);
        }
        if (tab == Tab.CHAT) {
            buildChat(bx, by, bw, half, cfg);
        }
        if (tab == Tab.COMMANDS) {
            int resetW = 22;
            boolean lateral = cfg.panelLayout == 0;
            int third = lateral ? (bw - resetW - 12) / 3 : bw - resetW - 4;
            addDrawableChild(new UiButton(bx, by, third, 18, "Dise\u00f1o: " + (cfg.panelLayout == 1 ? "Horizontal" : "Lateral"),
                    UiButton.Style.NORMAL, () -> {
                cfg.panelLayout = cfg.panelLayout == 1 ? 0 : 1;
                save();
            }).tooltip("Clic para cambiar a " + (cfg.panelLayout == 1 ? "Lateral" : "Horizontal")
                    + "\nEn el panel: mant\u00e9n clic derecho en la cabecera para moverlo."));
            if (lateral) {
                addDrawableChild(new UiButton(bx + third + 4, by, third, 18, "Secciones: " + (cfg.panelSide == 1 ? "Derecha" : "Izquierda"),
                        UiButton.Style.NORMAL, () -> {
                    cfg.panelSide = cfg.panelSide == 1 ? 0 : 1;
                    cfg.secDX = 0;
                    cfg.secDY = 0;
                    save();
                }).tooltip("Clic para cambiar a " + (cfg.panelSide == 1 ? "Izquierda" : "Derecha")));
                addDrawableChild(new UiButton(bx + 2 * (third + 4), by, third, 18, "Comandos: " + (cfg.quickSide == 1 ? "Derecha" : "Izquierda"),
                        UiButton.Style.NORMAL, () -> {
                    cfg.quickSide = cfg.quickSide == 1 ? 0 : 1;
                    cfg.quickDX = 0;
                    cfg.quickDY = 0;
                    save();
                }).tooltip("Clic para cambiar a " + (cfg.quickSide == 1 ? "Izquierda" : "Derecha")));
            }
            addDrawableChild(new UiButton(bx + bw - resetW, by, resetW, 18, "\u21ba", UiButton.Style.NORMAL, () -> {
                cfg.resetPanel();
                save();
            }).tooltip("Restablecer el panel: posici\u00f3n, orientaci\u00f3n y orden de botones"));
            by += 24;
            labels.add(new Object[]{"Secciones", bx, by, Theme.ACCENT});
            by += 12;
            java.util.List<chatutilities.ui.section.Section> secs = MainPanelScreen.allSections();
            int scols = 3;
            int sw = (bw - 4 * (scols - 1)) / scols;
            for (int i = 0; i < secs.size(); i++) {
                chatutilities.ui.section.Section sec = secs.get(i);
                boolean on = !cfg.sectionOff.contains(sec.id());
                addDrawableChild(new UiButton(bx + (i % scols) * (sw + 4), by + (i / scols) * 21, sw, 18, sec.title(),
                        on ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                    if (cfg.sectionOff.contains(sec.id())) {
                        cfg.sectionOff.remove(sec.id());
                    } else if (secs.size() - cfg.sectionOff.size() > 1) {
                        cfg.sectionOff.add(sec.id());
                    }
                    save();
                }).icon(sec.icon()).tooltip(on ? "Visible \u00b7 clic para ocultarla" : "Oculta \u00b7 clic para mostrarla"));
            }
            by += ((secs.size() + scols - 1) / scols) * 21 + 2;
            labels.add(new Object[]{"Comandos r\u00e1pidos", bx, by, Theme.ACCENT});
            String hint = "Clic derecho y arrastra para ordenar";
            labels.add(new Object[]{hint, bx + bw - textRenderer.getWidth(hint), by, Theme.MUTED});
            by += 12;
            chatutilities.core.commands.QuickCommand[] all = chatutilities.core.commands.QuickCommand.values();
            // As many columns as needed to fit above the bottom buttons, whatever the window size.
            int room = py + ph - 42 - by;
            int cols = 3;
            while (cols < 5 && ((all.length + cols - 1) / cols) * 21 > room) {
                cols++;
            }
            int cw = (bw - 4 * (cols - 1)) / cols;
            for (int i = 0; i < all.length; i++) {
                chatutilities.core.commands.QuickCommand q = all[i];
                int cx = bx + (i % cols) * (cw + 4);
                int cy = by + (i / cols) * 21;
                boolean missing = chatutilities.core.commands.ServerCommands.support(q.literal())
                        == chatutilities.core.commands.ServerCommands.Support.NO;
                boolean on = q.enabled();
                UiButton b = addDrawableChild(new UiButton(cx, cy, cw, 18, textRenderer.trimToWidth(q.label, cw - 8),
                        on && !missing ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
                    q.setEnabled(!q.enabled());
                    save();
                }).tooltip(on ? "Activado \u00b7 clic para quitarlo" : "Desactivado \u00b7 clic para ponerlo"));
                if (missing) {
                    b.active = false;
                    b.tooltip("Este servidor no tiene el comando");
                }
            }
        }
        if (tab == Tab.SOUNDS) {
            Notifier.Category[] cats = Notifier.Category.values();
            int step = Math.max(14, Math.min(19, (sepY - 4 - by) / cats.length));
            int rowH = Math.min(18, step - 1);
            for (Notifier.Category cat : cats) {
                int toneX = bx + 74;
                int playW = 22;
                int volW = 96;
                int toneW = bw - 74 - 4 - volW - 4 - playW;
                Notifier.Tone tone = Notifier.tone(cat);
                addDrawableChild(new UiButton(toneX, by, toneW, rowH, tone.label, UiButton.Style.NORMAL, () -> {
                    Notifier.setTone(cat, Notifier.tone(cat).next());
                    Notifier.play(cat);
                    save();
                }).tooltip("Sonido de: " + cat.label + "\nClic para cambiarlo y oírlo"));
                int vx = toneX + toneW + 4;
                UiSlider vol = addDrawableChild(new UiSlider(vx, by, volW, rowH, "Vol", 0, 100, 1, Notifier.volume(cat),
                        v -> (int) v + "%", v -> Notifier.setVolume(cat, (int) v), () -> Notifier.play(cat)));
                describe(vol, "Volumen de: " + cat.label);
                addDrawableChild(new UiButton(vx + volW + 4, by, playW, rowH, "▶", UiButton.Style.NORMAL,
                        () -> Notifier.play(cat)).tooltip("Probar"));
                labels.add(new Object[]{cat.label, bx, by + (rowH - 8) / 2, Theme.TEXT});
                by += step;
            }
            if (by + 24 < py + ph - 30) {
                note(by + 4, "Pulsa el tono para cambiarlo y oírlo. Arrastra la barra para el volumen.");
            }
        }
        if (tab == Tab.SIZES) {
            slider(bx, by, bw, "Panel", 0, 2, 1, cfg.panelSize,
                    v -> PANEL_SIZES[(int) v], v -> {
                        cfg.panelSize = (int) v;
                        // A chosen size replaces the one dragged from the corner.
                        cfg.panelW = 0;
                        cfg.panelH = 0;
                    });
            by += 22;
            slider(bx, by, bw, "Ancho de privados y TP", 160, 320, 10, cfg.toastWidth,
                    v -> (int) v + " px", v -> cfg.toastWidth = (int) v);
            by += 22;
            // The leftmost position means "same width as Minecraft's chat".
            slider(bx, by, bw, "Ancho del clan", 170, 400, 10, cfg.clanWidth == 0 ? 170 : cfg.clanWidth,
                    v -> v <= 170 ? "igual que el chat" : (int) v + " px", v -> cfg.clanWidth = v <= 170 ? 0 : (int) v);
            by += 22;
            slider(bx, by, half, "Privados", 50, 200, 1, Math.round(cfg.toastScale * 100),
                    v -> (int) v + "%", v -> cfg.toastScale = (float) (v / 100.0));
            slider(bx + half + 4, by, half, "TP", 50, 200, 1, Math.round(cfg.tpScale * 100),
                    v -> (int) v + "%", v -> cfg.tpScale = (float) (v / 100.0));
            by += 22;
            slider(bx, by, half, "Clan", 50, 200, 1, Math.round(cfg.clanScale * 100),
                    v -> (int) v + "%", v -> cfg.clanScale = (float) (v / 100.0));
            slider(bx + half + 4, by, half, "Clan en pantalla", 1, 5, 1, cfg.clanMaxShown,
                    v -> Integer.toString((int) v), v -> cfg.clanMaxShown = (int) v);
            by += 22;
            slider(bx, by, bw, "Scoreboard", 40, 100, 1, Math.round(cfg.scoreboardScale * 100),
                    v -> (int) v + "%" + (v >= 100 ? " (normal)" : ""), v -> cfg.scoreboardScale = (float) (v / 100.0));
            by += 22;
            toggle(bx, by, half, "Equipo con el panel", c -> c.partyInPanel, c -> c.partyInPanel = !c.partyInPanel);
            toggle(bx + half + 4, by, half, "Equipo en fila", c -> c.partyHorizontal, c -> c.partyHorizontal = !c.partyHorizontal);
            by += 22;
            slider(bx, by, half, "Opacidad equipo", 20, 100, 5, Math.round(cfg.partyAlpha * 100),
                    v -> (int) v + "%", v -> cfg.partyAlpha = (float) (v / 100.0));

        }
        swatches.clear();
        btnY = -1;
        if (tab == Tab.THEME) {
            Theme.Preset[] presets = Theme.Preset.values();
            int cols = 4;
            int gap = 4;
            int tw = (bw - gap * (cols - 1)) / cols;
            for (int i = 0; i < presets.length; i++) {
                swatches.add(new Swatch(presets[i], bx + (i % cols) * (tw + gap), by + (i / cols) * 24, tw, 20));
            }
            by += ((presets.length + cols - 1) / cols) * 24 + 2;
            themeY = by;
            accentHex = null;
            baseHex = null;
            if (Theme.Preset.of(cfg.theme) == Theme.Preset.CUSTOM) {
                accentHex = hexField(bx + HEX_LABEL, by, half - HEX_LABEL, cfg.customAccent, true);
                baseHex = hexField(bx + half + 4 + HEX_LABEL, by, half - HEX_LABEL, cfg.customBase, false);
                by += 22;
                String[] names = {"Rojo", "Verde", "Azul"};
                for (int k = 0; k < 3; k++) {
                    int shift = 16 - k * 8;
                    rgb[k] = slider(bx, by, half, names[k], 0, 255, 1, (cfg.customAccent >> shift) & 0xFF,
                            v -> Integer.toString((int) v), v -> {
                                cfg.customAccent = withChannel(cfg.customAccent, shift, (int) v);
                                cfg.customSet = true;
                                Theme.apply();
                                setHexText(accentHex, cfg.customAccent);
                            });
                    rgb[k + 3] = slider(bx + half + 4, by, half, names[k], 0, 255, 1, (cfg.customBase >> shift) & 0xFF,
                            v -> Integer.toString((int) v), v -> {
                                cfg.customBase = withChannel(cfg.customBase, shift, (int) v);
                                cfg.customSet = true;
                                Theme.apply();
                                setHexText(baseHex, cfg.customBase);
                            });
                    by += 22;
                }
            }
            // Christmas decorations: the switch leaves automatic mode (1 Dec to 6 Jan) for a fixed choice.
            toggle(bx, by, half, "Adornos navideños", c -> chatutilities.ui.Xmas.on(),
                    c -> c.xmasDecor = chatutilities.ui.Xmas.on() ? 2 : 1);
            toggle(bx + half + 4, by, half, "Luces animadas", c -> c.xmasLights, c -> c.xmasLights = !c.xmasLights);
            by += 22;
            toggle(bx, by, half, "Gorro navideño", c -> c.xmasHat, c -> c.xmasHat = !c.xmasHat);
            by += 22;
            btnY = by + 4;
            by = btnY + 12 + ((Theme.BTN_KEYS.length + 3) / 4) * 20;
            previewY = by + 2;
        } else if (tab == Tab.ALERTS || tab == Tab.SIZES) {
            int ay = py + ph - 54;
            sepY = ay - 8;
            addDrawableChild(new UiButton(bx, ay, half, 20, "Mover avisos", UiButton.Style.NORMAL,
                    () -> client.setScreen(new HudEditorScreen(this))));
            addDrawableChild(new UiButton(bx + half + 4, ay, half, 20, "Restablecer posiciones", UiButton.Style.NORMAL, () -> {
                cfg.resetPositions();
                save();
            }));
        }
        int halfW = (bw - 4) / 2;
        updateButton = addDrawableChild(new UiButton(bx, py + ph - 28, halfW, 20, "", UiButton.Style.NORMAL, () -> {
            if (Updater.state() == Updater.State.AVAILABLE || Updater.state() == Updater.State.ERROR && !Updater.latestVersion().isEmpty()) {
                Updater.downloadAsync();
            } else {
                Updater.checkNow();
            }
        }));
        refreshUpdate();
        addDrawableChild(new UiButton(bx + halfW + 4, py + ph - 28, bw - halfW - 4, 20, "Listo", UiButton.Style.ACCENT, this::close));
    }

    private UiButton updateButton;
    private int sepY;

    /** Label of the update button, following the check and the download. */
    private void refreshUpdate() {
        if (updateButton == null) {
            return;
        }
        boolean justChecked = Updater.manualAt() > 0 && System.currentTimeMillis() - Updater.manualAt() < 6000L;
        String current = Updater.currentVersion();
        updateButton.active = true;
        updateButton.setStyle(UiButton.Style.NORMAL);
        switch (Updater.state()) {
            case CHECKING -> {
                updateButton.setLabel("\u21bb Buscando\u2026");
                updateButton.active = false;
            }
            case AVAILABLE -> {
                updateButton.setLabel("\u2b07 v" + Updater.latestVersion());
                updateButton.setStyle(UiButton.Style.ACCENT);
            }
            case DOWNLOADING -> {
                updateButton.setLabel("\u2b07 \u2026");
                updateButton.active = false;
            }
            case READY -> {
                updateButton.setLabel("\u2714 Reinicia");
                updateButton.setStyle(UiButton.Style.SUCCESS);
                updateButton.active = false;
            }
            case ERROR -> {
                updateButton.setLabel("\u21bb Reintentar");
                updateButton.setStyle(UiButton.Style.DANGER);
            }
            case DISABLED -> {
                updateButton.setLabel("\u2014");
                updateButton.active = false;
            }
            default -> {
                if (justChecked && Updater.lastCheckFailed()) {
                    updateButton.setLabel("\u2716 Sin red");
                    updateButton.setStyle(UiButton.Style.DANGER);
                } else if (justChecked) {
                    updateButton.setLabel("\u2714 Al d\u00eda");
                    updateButton.setStyle(UiButton.Style.SUCCESS);
                } else {
                    updateButton.setLabel("\u21bb Buscar");
                }
            }
        }
        updateButton.tooltip("Actualizaciones \u00b7 v" + current);
    }

    @Override
    public void tick() {
        super.tick();
        refreshUpdate();
    }

    private static int withChannel(int rgb, int shift, int value) {
        return (rgb & ~(0xFF << shift) & 0xFFFFFF) | ((value & 0xFF) << shift);
    }

    private void selectTheme(Theme.Preset preset) {
        ModConfig cfg = ModConfig.get();
        if (preset == Theme.Preset.CUSTOM && !cfg.customSet) {
            // The first time, the custom colours start from the theme in use.
            int[] cur = Theme.current();
            cfg.customAccent = cur[0];
            cfg.customBase = cur[1];
            cfg.customSet = true;
        }
        cfg.theme = preset.name();
        Theme.apply();
        client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(
                net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1f));
        save();
    }

    @Override
    protected boolean mouseClickedScaled(double mx, double my, int button) {
        if (capturing || capturingMod) {
            // Middle and side buttons are taken; left or right click cancels.
            ModConfig cfg = ModConfig.get();
            int code = ModConfig.MOUSE_BASE + button;
            if (button >= 2) {
                if (capturingMod && code != cfg.wheelKey) {
                    cfg.wheelMod = code;
                } else if (capturing && code != cfg.wheelMod) {
                    cfg.wheelKey = code;
                }
            }
            capturing = false;
            capturingMod = false;
            save();
            return true;
        }
        if (tab == Tab.THEME && btnY >= 0 && (button == 0 || button == 1)) {
            for (int i = 0; i < Theme.BTN_KEYS.length; i++) {
                int[] r = btnChip(i);
                if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                    String key = Theme.BTN_KEYS[i];
                    if (button == 1) {
                        ModConfig.get().btnColors.remove(key);
                    } else {
                        // Next colour of the palette.
                        int cur = Theme.btn(key);
                        int next = Theme.BTN_PALETTE[0];
                        for (int k = 0; k < Theme.BTN_PALETTE.length; k++) {
                            if (Theme.BTN_PALETTE[k] == cur) {
                                next = Theme.BTN_PALETTE[(k + 1) % Theme.BTN_PALETTE.length];
                                break;
                            }
                        }
                        ModConfig.get().btnColors.put(key, next & 0xFFFFFF);
                    }
                    client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(
                            net.minecraft.sound.SoundEvents.UI_BUTTON_CLICK, 1f));
                    save();
                    return true;
                }
            }
        }
        if (button == 0) {
            for (Swatch s : swatches) {
                if (s.contains(mx, my)) {
                    selectTheme(s.preset());
                    return true;
                }
            }
        }
        return super.mouseClickedScaled(mx, my, button);
    }

    /** Preset tiles, custom colour values and a small preview of the active palette. */
    private void renderTheme(DrawContext c, int mouseX, int mouseY) {
        ModConfig cfg = ModConfig.get();
        Theme.Preset active = Theme.Preset.of(cfg.theme);
        for (Swatch s : swatches) {
            boolean custom = s.preset() == Theme.Preset.CUSTOM;
            int accent = custom ? cfg.customAccent : s.preset().accent;
            int base = custom ? cfg.customBase : s.preset().base;
            boolean sel = s.preset() == active;
            boolean hover = s.contains(mouseX, mouseY);
            Theme.round(c, s.x(), s.y(), s.w(), s.h(), Theme.R_CARD, 0xFF000000 | base);
            int edge = sel ? 0xFF000000 | accent : Theme.withAlpha(accent, hover ? 0xAA : 0x55);
            Theme.outline(c, s.x(), s.y(), s.w(), s.h(), Theme.R_CARD, edge);
            if (sel) {
                Theme.outline(c, s.x() + 1, s.y() + 1, s.w() - 2, s.h() - 2, Theme.R_CARD - 1, edge);
            }
            Theme.round(c, s.x() + 5, s.y() + 6, 8, 8, 4, 0xFF000000 | accent);
            int ink = Theme.luminance(base) < 0.35 ? 0xFFFFFF : 0x000000;
            String label = textRenderer.trimToWidth(s.preset().label, s.w() - 20);
            c.drawText(textRenderer, label, s.x() + 16, s.y() + 6, 0xFF000000 | Theme.mix(accent, ink, 0.57), false);
        }
        int bx = px + 12;
        int bw = pw - 24;
        int half = (bw - 4) / 2;
        if (active == Theme.Preset.CUSTOM) {
            c.drawText(textRenderer, "Acento", bx, themeY + 5, Theme.TEXT, false);
            c.drawText(textRenderer, "Fondo", bx + half + 4, themeY + 5, Theme.TEXT, false);
        }
        if (btnY >= 0) {
            c.drawText(textRenderer, "Botones", bx, btnY, Theme.TEXT, false);
            String hint = "Clic: cambiar color \u00b7 Clic derecho: original";
            c.drawText(textRenderer, hint, bx + bw - textRenderer.getWidth(hint), btnY, Theme.FAINT, false);
            for (int i = 0; i < Theme.BTN_KEYS.length; i++) {
                int[] r = btnChip(i);
                boolean hover = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3];
                Theme.relief(c, textRenderer, r[0], r[1], r[2], r[3], Theme.BTN_NAMES[i], Theme.btn(Theme.BTN_KEYS[i]), hover);
            }
        }
        int bottom = py + ph - 42;
        int h = bottom - previewY;
        if (h < 30) {
            return;
        }
        // Preview: a little card drawn with the live palette.
        Theme.round(c, bx, previewY, bw, h, Theme.R_CARD, Theme.withAlpha(Theme.BASE, 0xF0));
        Theme.outline(c, bx, previewY, bw, h, Theme.R_CARD, Theme.BORDER_STRONG);
        int ty = previewY + 6;
        c.drawText(textRenderer, "Vista previa", bx + 8, ty, Theme.ACCENT, false);
        String pill = "Enviar";
        int pillW = textRenderer.getWidth(pill) + 12;
        Theme.round(c, bx + bw - 8 - pillW, ty - 2, pillW, 12, 4, Theme.ACCENT);
        c.drawText(textRenderer, pill, bx + bw - 8 - pillW + 6, ty, Theme.ON_ACCENT, false);
        Theme.badge(c, textRenderer, bx + bw - 14 - pillW, ty - 1, 3, Theme.ACCENT);
        ty += 13;
        if (ty + 9 <= bottom) {
            c.drawText(textRenderer, "Steve » ¡Hola a todos!", bx + 8, ty, Theme.PLAYER_TEXT, false);
            ty += 11;
        }
        if (ty + 9 <= bottom) {
            String hint = active == Theme.Preset.CUSTOM ? "Escribe un código hex o mueve las barras."
                    : "Elige Personalizado para usar tus colores RGB.";
            c.drawText(textRenderer, textRenderer.trimToWidth(hint, bw - 16), bx + 8, ty, Theme.MUTED, false);
        }
    }

    private static final float[] SCALES = {0.75f, 0.9f, 1f, 1.15f, 1.3f, 1.5f, 1.75f, 2f};

    /** Scoreboard sizes, from normal down to small (never hidden). */
    private static final float[] BOARD = {1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f, 0.4f};

    private static float nextBoard(float current) {
        for (float s : BOARD) {
            if (s < current - 0.01f) {
                return s;
            }
        }
        return BOARD[0];
    }

    private static float nextScale(float current) {
        for (float s : SCALES) {
            if (s > current + 0.01f) {
                return s;
            }
        }
        return SCALES[0];
    }

    /** Slider that updates the setting while dragging and saves when released. */
    private UiSlider slider(int x, int y, int w, String label, double min, double max, double step, double value,
                            java.util.function.DoubleFunction<String> format, java.util.function.DoubleConsumer set) {
        UiSlider s = addDrawableChild(new UiSlider(x, y, w, 18, label, min, max, step, value, format, set, this::persist));
        describe(s, DESC.get(label));
        return s;
    }

    private static void describe(net.minecraft.client.gui.widget.ClickableWidget w, String text) {
        if (text != null && !text.isEmpty()) {
            w.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal(text)));
        }
    }

    /** What every option does, shown when the mouse is over it. Keyed by the option's label. */
    private static final java.util.Map<String, String> DESC = java.util.Map.ofEntries(
            java.util.Map.entry("Avisos de TP", "Muestra un aviso cuando alguien te pide TP, con botones para aceptar o rechazar."),
            java.util.Map.entry("Invitación raid", "Avisa cuando te invitan a una raid."),
            java.util.Map.entry("Aviso de privados", "Muestra en pantalla los mensajes privados que te llegan."),
            java.util.Map.entry("Pendientes fijo", "Deja a la vista una pastilla con lo que tienes pendiente: TP, privados sin leer y raids."),
            java.util.Map.entry("Visor del clan", "Muestra los últimos mensajes del clan en pantalla, junto al chat."),
            java.util.Map.entry("En pantalla", "Cuántos mensajes del clan se ven a la vez."),
            java.util.Map.entry("Clan solo cabezas", "En el visor del clan se ve la cabeza del jugador en lugar de su nombre."),
            java.util.Map.entry("Avisos", "Cuántos segundos se queda cada aviso en pantalla."),
            java.util.Map.entry("Opacidad", "Transparencia del fondo del panel y de los avisos."),
            java.util.Map.entry("Ocultar clan del chat", "Quita los mensajes del clan del chat de Minecraft. Siguen en el panel y en el visor."),
            java.util.Map.entry("Ocultar chat MC", "Esconde el chat de Minecraft. Todo sigue llegando al panel del mod."),
            java.util.Map.entry("Aviso de amistad", "Avisa cuando alguien te manda una solicitud de amistad o la acepta."),
            java.util.Map.entry("Avisos de crianza", "Avisos de la guardería: huevos puestos y Pokémon listos."),
            java.util.Map.entry("Huevo listo", "Aviso grande en el centro cuando un huevo está listo para abrir."),
            java.util.Map.entry("Tiempos", "Muestra cuánto falta para el siguiente huevo de la guardería."),
            java.util.Map.entry("Legendario", "Avisa cuando aparece un Pokémon legendario en el servidor."),
            java.util.Map.entry("\u00cdcono del mod en Tab", "Marca en la lista de jugadores a quienes también usan el mod."),
            java.util.Map.entry("\u00cdcono junto al nombre", "Marca sobre la cabeza de los jugadores que usan el mod."),
            java.util.Map.entry("Panel", "Tamaño del panel. Al elegirlo se quita el tamaño que arrastraste desde la esquina."),
            java.util.Map.entry("Ancho de privados y TP", "Ancho de los avisos de mensajes privados y de TP."),
            java.util.Map.entry("Ancho del clan", "Ancho del visor del clan. Al mínimo usa el mismo ancho que el chat."),
            java.util.Map.entry("Privados", "Tamaño de los avisos de mensajes privados."),
            java.util.Map.entry("TP", "Tamaño de los avisos de TP."),
            java.util.Map.entry("Clan", "Tamaño del visor del clan."),
            java.util.Map.entry("Clan en pantalla", "Cuántos mensajes del clan se ven a la vez."),
            java.util.Map.entry("Scoreboard", "Tamaño de la tabla de la derecha de la pantalla."),
            java.util.Map.entry("Letra del chat", "Tamaño de la letra de los mensajes en el panel del chat."),
            java.util.Map.entry("Solo amigos en privados", "Solo te llegan privados de tus amigos y de los jugadores que permitas. El resto se oculta solo en tu PC."),
            java.util.Map.entry("Nueva oferta", "Avisa con sonido cuando alguien publica una oferta en Comercio."),
            java.util.Map.entry("Protecciones", "Avisa con sonido cuando te agregan, te ascienden o te quitan de una protección."),
            java.util.Map.entry("Grupos", "Avisa con sonido de los mensajes e invitaciones de tus grupos."),
            java.util.Map.entry("Avisarme de sus raids", "Muestra un aviso cuando un amigo está en una raid con sitio libre."),
            java.util.Map.entry("Mostrar GIFs", "Muestra los GIFs que te mandan otros jugadores con el mod. Solo se descargan de Giphy, Tenor, Imgur y Discord."),
            java.util.Map.entry("Cargar al tocar", "Los GIFs no se descargan hasta que haces clic en ellos."),
            java.util.Map.entry("Mostrar mi raid", "Tus amigos ven la raid que diriges y pueden pedir unirse."),
            java.util.Map.entry("Tesoros", "En la pestaña Servidor: cofres y tesoros abiertos por los jugadores."),
            java.util.Map.entry("Tienda", "En la pestaña Servidor: compras en la tienda de DCoins."),
            java.util.Map.entry("Legendarios", "En la pestaña Servidor: avisos de legendarios."),
            java.util.Map.entry("Sanciones", "En la pestaña Servidor: sanciones y sanciones retiradas."),
            java.util.Map.entry("Rojo", "Cantidad de rojo del color."),
            java.util.Map.entry("Verde", "Cantidad de verde del color."),
            java.util.Map.entry("Azul", "Cantidad de azul del color."));

    /** Rueda rápida: the key being chosen. */
    private boolean capturing;
    /** The first key of the combination is being chosen. */
    private boolean capturingMod;
    private chatutilities.ui.widget.UiField allowField;

    private static final String[] MODS = {"Ninguna", "Ctrl", "Alt", "Shift"};

    private static String keyName(int key) {
        if (key >= ModConfig.MOUSE_BASE) {
            return "Ratón " + (key - ModConfig.MOUSE_BASE + 1);
        }
        return net.minecraft.client.util.InputUtil.fromKeyCode(key, 0).getLocalizedText().getString();
    }

    /** Chat tab: text size, who can write to you in private, the quick wheel, new notices and the Servidor tab. */
    private void buildChat(int bx, int by, int bw, int half, ModConfig cfg) {
        slider(bx, by, bw, "Letra del chat", 50, 200, 1, Math.round(cfg.chatTextScale * 100),
                v -> (int) v + "%" + ((int) v == 100 ? " (normal)" : ""), v -> cfg.chatTextScale = (float) (v / 100.0));
        by += 22;
        toggle(bx, by, half, "Solo amigos en privados", c -> c.pmBlock, c -> c.pmBlock = !c.pmBlock);
        allowField = addDrawableChild(new chatutilities.ui.widget.UiField(textRenderer, bx + half + 4, by + 1, half - 54, 16, "Jugador…"));
        allowField.setMaxLength(16);
        allowField.setTextPredicate(t -> t.matches("[A-Za-z0-9_]*"));
        UiButton add = addDrawableChild(new UiButton(bx + bw - 46, by, 46, 18, "Permitir", UiButton.Style.NORMAL, () -> {
            String n = allowField.getText().strip();
            if (!n.isEmpty() && !chatutilities.core.chat.Blocks.allowed(n)) {
                chatutilities.core.chat.Blocks.toggleAllowed(n);
            }
            save();
        }));
        add.tooltip("Sus privados te llegan aunque no sea tu amigo.");
        by += 22;
        by = nameChips(bx, by, bw, "Permitidos", cfg.pmAllow, n -> chatutilities.core.chat.Blocks.toggleAllowed(n),
                "Clic para quitarlo de permitidos");
        by = nameChips(bx, by, bw, "Ignorados", cfg.ignored, n -> chatutilities.core.chat.Blocks.toggleIgnore(n),
                "Clic para dejar de ignorarlo");
        by += 2;
        labels.add(new Object[]{"Rueda rápida", bx, by + 5, Theme.ACCENT});
        int lw = 74;
        int cw = (bw - lw - 4) / 2;
        String mod = cfg.wheelMod <= 3 ? MODS[cfg.wheelMod] : keyName(cfg.wheelMod);
        addDrawableChild(new UiButton(bx + lw, by, cw, 18, capturingMod ? "Pulsa una tecla…" : "1.ª tecla: " + mod,
                capturingMod ? UiButton.Style.ACCENT : UiButton.Style.NORMAL, () -> {
            capturingMod = !capturingMod;
            capturing = false;
            clearAndInit();
        })).tooltip("Tecla que mantienes pulsada antes de la otra. Clic y pulsa cualquier tecla o botón del ratón."
                + "\nRetroceso: ninguna, para abrir la rueda con una sola tecla. Esc cancela.");
        addDrawableChild(new UiButton(bx + lw + cw + 4, by, bw - lw - cw - 4, 18,
                capturing ? "Pulsa una tecla…" : "Tecla: " + keyName(cfg.wheelKey),
                capturing ? UiButton.Style.ACCENT : UiButton.Style.NORMAL, () -> {
            capturing = !capturing;
            capturingMod = false;
            clearAndInit();
        })).tooltip("La rueda abre acciones del jugador que miras o accesos rápidos. Clic y pulsa la tecla nueva o un botón del ratón, como el central o los laterales; Esc cancela.");
        by += 22;
        labels.add(new Object[]{"Avisos nuevos", bx, by + 5, Theme.ACCENT});
        int tw = (bw - lw - 12) / 4;
        toggle(bx + lw, by, tw, "Nueva oferta", c -> c.noticeNewListing, c -> c.noticeNewListing = !c.noticeNewListing);
        toggle(bx + lw + tw + 4, by, tw, "Protecciones", c -> c.noticeProtection, c -> c.noticeProtection = !c.noticeProtection);
        toggle(bx + lw + 2 * (tw + 4), by, tw, "Grupos", c -> c.noticeGroups, c -> c.noticeGroups = !c.noticeGroups);
        toggle(bx + lw + 3 * (tw + 4), by, bw - lw - 3 * (tw + 4), "Eventos", c -> c.noticeEvents, c -> c.noticeEvents = !c.noticeEvents);
        by += 22;
        labels.add(new Object[]{"Raids de amigos", bx, by + 5, Theme.ACCENT});
        int rw = (bw - lw - 4) / 2;
        toggle(bx + lw, by, rw, "Avisarme de sus raids", c -> c.noticeFriendRaid,
                c -> c.noticeFriendRaid = !c.noticeFriendRaid);
        toggle(bx + lw + rw + 4, by, bw - lw - rw - 4, "Mostrar mi raid", c -> c.shareRaid, c -> {
            c.shareRaid = !c.shareRaid;
            chatutilities.core.friends.FriendsService.refreshRaid();
        });
        by += 22;
        labels.add(new Object[]{"GIFs", bx, by + 5, Theme.ACCENT});
        toggle(bx + lw, by, rw, "Mostrar GIFs", c -> c.gifShow, c -> c.gifShow = !c.gifShow);
        toggle(bx + lw + rw + 4, by, bw - lw - rw - 4, "Cargar al tocar", c -> c.gifTap, c -> c.gifTap = !c.gifTap);
        by += 22;
        labels.add(new Object[]{"Pestaña Servidor", bx, by + 5, Theme.ACCENT});
        by += 16;
        int qw = (bw - 12) / 4;
        toggle(bx, by, qw, "Tesoros", c -> c.srvTreasure, c -> c.srvTreasure = !c.srvTreasure);
        toggle(bx + qw + 4, by, qw, "Tienda", c -> c.srvShop, c -> c.srvShop = !c.srvShop);
        toggle(bx + 2 * (qw + 4), by, qw, "Legendarios", c -> c.srvLegend, c -> c.srvLegend = !c.srvLegend);
        toggle(bx + 3 * (qw + 4), by, bw - 3 * (qw + 4), "Sanciones", c -> c.srvSanction, c -> c.srvSanction = !c.srvSanction);
    }

    /** A label and one small chip per name; clicking a chip removes it. Returns the y below. */
    private int nameChips(int bx, int by, int bw, String title, java.util.List<String> names,
                          java.util.function.Consumer<String> remove, String tip) {
        labels.add(new Object[]{title + (names.isEmpty() ? ": ninguno" : ""), bx, by + 3, Theme.MUTED});
        int lw = 74;
        int cx = bx + lw;
        int cy = by;
        int rows = 1;
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            String label = n + " ✕";
            int w = textRenderer.getWidth(label) + 10;
            if (cx + w > bx + bw) {
                if (rows == 2) {
                    labels.add(new Object[]{"+" + (names.size() - i), cx, cy + 3, Theme.FAINT});
                    break;
                }
                rows++;
                cx = bx + lw;
                cy += 16;
            }
            addDrawableChild(new UiButton(cx, cy, w, 14, label, UiButton.Style.NORMAL, () -> {
                remove.accept(n);
                save();
            })).tooltip(tip);
            cx += w + 3;
        }
        return cy + 18;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (capturingMod) {
            capturingMod = false;
            ModConfig cfg = ModConfig.get();
            if (key == 259) {
                cfg.wheelMod = 0;
            } else if (key == 341 || key == 345) {
                cfg.wheelMod = 1;
            } else if (key == 342 || key == 346) {
                cfg.wheelMod = 2;
            } else if (key == 340 || key == 344) {
                cfg.wheelMod = 3;
            } else if (key != 256 && key != cfg.wheelKey) {
                cfg.wheelMod = key;
            }
            save();
            return true;
        }
        if (capturing) {
            capturing = false;
            ModConfig cfg = ModConfig.get();
            // Esc cancels; any other key (not the first key of the combination) is taken.
            if (key != 256 && key != cfg.wheelMod) {
                cfg.wheelKey = key;
            }
            save();
            return true;
        }
        if (!(getFocused() instanceof net.minecraft.client.gui.widget.TextFieldWidget)
                && chatutilities.fabric.ChatUtilitiesFabric.configKeyPressed(key, scan)) {
            // Same key that opened it: closes everything.
            persist();
            client.setScreen(null);
            return true;
        }
        if (allowField != null && allowField.isFocused() && (key == 257 || key == 335)) {
            String n = allowField.getText().strip();
            if (!n.isEmpty() && !chatutilities.core.chat.Blocks.allowed(n)) {
                chatutilities.core.chat.Blocks.toggleAllowed(n);
            }
            save();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    /**
     * Field for a hex colour code. A complete code (6 digits, or 3) is applied while typing:
     * the panel recolours and the R, G, B sliders follow. An incomplete code is shown in red.
     */
    private chatutilities.ui.widget.UiField hexField(int x, int y, int w, int value, boolean accent) {
        var f = new chatutilities.ui.widget.UiField(textRenderer, x, y, w, 18, "#RRGGBB");
        f.setMaxLength(7);
        f.setTextPredicate(s -> s.matches("#?[0-9A-Fa-f]{0,6}"));
        f.setText(Theme.hex(value));
        f.setEditableColor(Theme.TEXT);
        f.setChangedListener(s -> {
            int v = Theme.parseHex(s);
            f.setEditableColor(v < 0 ? Theme.DANGER : Theme.TEXT);
            if (v < 0) {
                return;
            }
            ModConfig cfg = ModConfig.get();
            if ((accent ? cfg.customAccent : cfg.customBase) == v) {
                return;
            }
            if (accent) {
                cfg.customAccent = v;
            } else {
                cfg.customBase = v;
            }
            cfg.customSet = true;
            Theme.apply();
            for (int k = 0; k < 3; k++) {
                UiSlider sl = rgb[(accent ? 0 : 3) + k];
                if (sl != null) {
                    sl.setValue((v >> (16 - k * 8)) & 0xFF);
                }
            }
            persist();
        });
        return addDrawableChild(f);
    }

    /** Shows a colour in a hex field unless the user is typing in it. */
    private static void setHexText(chatutilities.ui.widget.UiField f, int rgb) {
        if (f != null && !f.isFocused()) {
            f.setText(Theme.hex(rgb));
        }
    }

    private void persist() {
        ModConfig.get().sanitize();
        ModConfig.save();
    }

    private void button(int x, int y, int w, String label, Runnable change) {
        UiButton b = addDrawableChild(new UiButton(x, y, w, 18, label, UiButton.Style.NORMAL, () -> {
            change.run();
            save();
        }));
        if (label.startsWith("Clan: ")) {
            b.tooltip("Junto al chat: el visor del clan sigue al chat de Minecraft.\nPosición libre: lo colocas con Mover avisos.");
        }
    }

    private void toggle(int x, int y, int w, String label, Function<ModConfig, Boolean> get, Consumer<ModConfig> flip) {
        boolean on = get.apply(ModConfig.get());
        String text = textRenderer.getWidth(label + ": " + (on ? "Sí" : "No")) > w - 8 ? label : label + ": " + (on ? "Sí" : "No");
        addDrawableChild(new UiButton(x, y, w, 18, text,
                on ? UiButton.Style.SUCCESS : UiButton.Style.NORMAL, () -> {
            flip.accept(ModConfig.get());
            save();
        })).tooltip(DESC.getOrDefault(label, ""));
    }

    private void save() {
        ModConfig.save();
        clearAndInit();
    }

    private void note(int y, String text) {
        note = text;
        noteY = y;
    }

    private static int cycle(int[] values, int current) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                return values[(i + 1) % values.length];
            }
        }
        return values[0];
    }

    private static int next(int[] values, int current) {
        for (int v : values) {
            if (v > current) {
                return v;
            }
        }
        return values[0];
    }

    @Override
    public void renderBackground(DrawContext c, int mouseX, int mouseY, float delta) {
        c.fill(0, 0, width, height, 0x50000000);
    }

    @Override
    protected void renderScaled(DrawContext c, int mouseX, int mouseY, float delta) {
        renderBackground(c, mouseX, mouseY, delta);
        Theme.round(c, px, py, pw, ph, Theme.R_PANEL, Theme.panel());
        c.fill(px + 8, py + 27, px + pw - 8, py + 28, Theme.BORDER);
        c.drawText(textRenderer, title, px + 12, py + 10, Theme.TEXT, false);
        for (Object[] l : labels) {
            c.drawText(textRenderer, (String) l[0], (int) l[1], (int) l[2], (int) l[3], false);
        }
        if (!note.isEmpty()) {
            int ly = noteY;
            for (var line : textRenderer.wrapLines(Text.literal(note), pw - 24)) {
                c.drawText(textRenderer, line, px + 12, ly, Theme.MUTED, false);
                ly += 10;
            }
        }
        for (var child : children()) {
            if (child instanceof net.minecraft.client.gui.Drawable d) {
                d.render(c, mouseX, mouseY, delta);
            }
        }
        if (tab == Tab.THEME) {
            renderTheme(c, mouseX, mouseY);
        }
        c.fill(px + 12, sepY, px + pw - 12, sepY + 1, Theme.BORDER_STRONG);
    }

    @Override
    public void close() {
        persist();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
