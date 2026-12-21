package chatutilities.core.sound;

import chatutilities.core.config.ModConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

import java.util.function.Supplier;

/** Notification sounds: one tone and volume per category, chosen in the settings. */
public final class Notifier {
    public enum Tone {
        NONE("Sin sonido", null),
        BELL("Campanilla", () -> SoundEvents.BLOCK_NOTE_BLOCK_BELL.value()),
        PLING("Pling", () -> SoundEvents.BLOCK_NOTE_BLOCK_PLING.value()),
        CHIME("Carillón", () -> SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value()),
        XYLOPHONE("Xilófono", () -> SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value()),
        HARP("Arpa", () -> SoundEvents.BLOCK_NOTE_BLOCK_HARP.value()),
        AMETHYST("Amatista", () -> SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME),
        ORB("Experiencia", () -> SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP),
        LEVEL("Subir nivel", () -> SoundEvents.ENTITY_PLAYER_LEVELUP),
        BIG_BELL("Campana", () -> SoundEvents.BLOCK_BELL_USE);

        public final String label;
        private final Supplier<SoundEvent> sound;

        Tone(String label, Supplier<SoundEvent> sound) {
            this.label = label;
            this.sound = sound;
        }

        public Tone next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public static Tone parse(String name, Tone fallback) {
            try {
                return name == null ? fallback : valueOf(name);
            } catch (IllegalArgumentException e) {
                return fallback;
            }
        }
    }

    public enum Category {
        TP("TP"), PRIVATE("Privados"), CLAN("Clan"), RAID_INVITE("Inv. raid"), RAID_POST("Raids"),
        RAID_OFFER("Tiene raid"), TRADE("Comercio"), BREED("Crianza"), EGG("Huevo listo"), LEGEND("Legendario"),
        NEW_LISTING("Nueva oferta"), PROTECTION("Protecciones"), GROUP("Grupos"), EVENT("Eventos");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    private Notifier() {
    }

    public static Tone tone(Category c) {
        ModConfig cfg = ModConfig.get();
        return switch (c) {
            case TP -> Tone.parse(cfg.soundTp, Tone.BELL);
            case PRIVATE -> Tone.parse(cfg.soundPrivate, Tone.PLING);
            case CLAN -> Tone.parse(cfg.soundClan, Tone.NONE);
            case RAID_INVITE -> Tone.parse(cfg.soundRaidInvite, Tone.BELL);
            case RAID_POST -> Tone.parse(cfg.soundRaidPost, Tone.NONE);
            case RAID_OFFER -> Tone.parse(cfg.soundRaidOffer, Tone.NONE);
            case TRADE -> Tone.parse(cfg.soundTrade, Tone.NONE);
            case BREED -> Tone.parse(cfg.soundBreed, Tone.CHIME);
            case EGG -> Tone.parse(cfg.soundEgg, Tone.LEVEL);
            case LEGEND -> Tone.parse(cfg.soundLegend, Tone.BIG_BELL);
            case NEW_LISTING -> Tone.parse(cfg.sounds.get(c.name()), Tone.ORB);
            case PROTECTION -> Tone.parse(cfg.sounds.get(c.name()), Tone.CHIME);
            case GROUP -> Tone.parse(cfg.sounds.get(c.name()), Tone.PLING);
            case EVENT -> Tone.parse(cfg.sounds.get(c.name()), Tone.CHIME);
        };
    }

    public static void setTone(Category c, Tone t) {
        ModConfig cfg = ModConfig.get();
        switch (c) {
            case TP -> cfg.soundTp = t.name();
            case PRIVATE -> cfg.soundPrivate = t.name();
            case CLAN -> cfg.soundClan = t.name();
            case RAID_INVITE -> cfg.soundRaidInvite = t.name();
            case RAID_POST -> cfg.soundRaidPost = t.name();
            case RAID_OFFER -> cfg.soundRaidOffer = t.name();
            case TRADE -> cfg.soundTrade = t.name();
            case BREED -> cfg.soundBreed = t.name();
            case EGG -> cfg.soundEgg = t.name();
            case LEGEND -> cfg.soundLegend = t.name();
            default -> cfg.sounds.put(c.name(), t.name());
        }
    }

    /** Volume 0..100. */
    public static int volume(Category c) {
        ModConfig cfg = ModConfig.get();
        return switch (c) {
            case TP -> cfg.volumeTp;
            case PRIVATE -> cfg.volumePrivate;
            case CLAN -> cfg.volumeClan;
            case RAID_INVITE -> cfg.volumeRaidInvite;
            case RAID_POST -> cfg.volumeRaidPost;
            case RAID_OFFER -> cfg.volumeRaidOffer;
            case TRADE -> cfg.volumeTrade;
            case BREED -> cfg.volumeBreed;
            case EGG -> cfg.volumeEgg;
            case LEGEND -> cfg.volumeLegend;
            default -> Math.max(0, Math.min(100, cfg.volumes.getOrDefault(c.name(), 60)));
        };
    }

    public static void setVolume(Category c, int v) {
        int value = Math.max(0, Math.min(100, v));
        ModConfig cfg = ModConfig.get();
        switch (c) {
            case TP -> cfg.volumeTp = value;
            case PRIVATE -> cfg.volumePrivate = value;
            case CLAN -> cfg.volumeClan = value;
            case RAID_INVITE -> cfg.volumeRaidInvite = value;
            case RAID_POST -> cfg.volumeRaidPost = value;
            case RAID_OFFER -> cfg.volumeRaidOffer = value;
            case TRADE -> cfg.volumeTrade = value;
            case BREED -> cfg.volumeBreed = value;
            case EGG -> cfg.volumeEgg = value;
            case LEGEND -> cfg.volumeLegend = value;
            default -> cfg.volumes.put(c.name(), value);
        }
    }

    public static void play(Category c) {
        if (chatutilities.core.info.Place.quiet()
                && !(MinecraftClient.getInstance().currentScreen instanceof chatutilities.ui.ConfigScreen)) {
            // In the server's lobby (the settings still play their samples).
            return;
        }
        play(tone(c), volume(c));
    }

    public static void play(Tone tone, int volume) {
        if (tone == Tone.NONE || tone.sound == null || volume <= 0) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.execute(() -> mc.getSoundManager().play(
                PositionedSoundInstance.master(tone.sound.get(), 1f, volume / 100f)));
    }
}
