package chatutilities.core.legend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LegendsTest {
    @TempDir
    static java.nio.file.Path dir;

    @BeforeAll
    static void isolate() {
        // The history file goes to a temporary folder, not the project's.
        chatutilities.core.config.ModConfig.configDir = dir;
    }

    @AfterAll
    static void finishWriting() {
        // The history is written in the background: done before the temporary folder is deleted.
        chatutilities.core.Disk.flush();
    }

    private static final Predicate<String> SPECIES = n -> Set.of("Victini", "Mewtwo", "Tapu Bulu").contains(n);

    @Test
    void readsPlainBar() {
        LegendBar.Read r = LegendBar.read("Zapdos | 04:40", n -> n.equals("Zapdos"));
        assertNotNull(r);
        assertEquals("Zapdos", r.name());
        assertEquals((4 * 60 + 40) * 1000L, r.leftMs());
        assertEquals("", r.distance());
    }

    @Test
    void readsBarWithDistance() {
        LegendBar.Read r = LegendBar.read("Victini | 08:50 | 132m", SPECIES);
        assertNotNull(r);
        assertEquals("Victini", r.name());
        assertEquals("132 m", r.distance());
        r = LegendBar.read("Tapu Bulu (45 bloques) | 01:05", SPECIES);
        assertNotNull(r);
        assertEquals("Tapu Bulu", r.name());
        assertEquals("45 m", r.distance());
    }

    @Test
    void ignoresOtherBars() {
        assertNull(LegendBar.read("Evento | 04:40", SPECIES));
        assertNull(LegendBar.read("Victini", SPECIES));
    }

    @Test
    void goneLineWithTailEndsTheCard() {
        long now = System.currentTimeMillis();
        Legends.onLine("POKÉMON LEGENDARIO ► Apareció un nuevo Pokémon Legendario Jirachi en el bioma Llanura.", now);
        assertTrue(Legends.cards(now).stream().anyMatch(e -> e.pokemon.equals("Jirachi") && e.active(now)));
        assertTrue(Legends.onLine("POKÉMON LEGENDARIO ► El Pokémon Legendario Jirachi ha desaparecido y no fue capturado...", now + 1000));
        assertTrue(Legends.cards(now + 1000).stream().noneMatch(e -> e.pokemon.equals("Jirachi") && e.active(now + 1000)));
    }

    @Test
    void showsEveryLegendaryNearestFirstAndTwinsApart() {
        long now = System.currentTimeMillis() + 3_600_000L;
        String[] far = {"Uxie", "Azelf", "Mesprit"};
        for (String n : far) {
            Legends.onBossbar(UUID.randomUUID(), n, 600_000L, "", -1, now);
        }
        int[] metres = {900, 45, 9033, 45_000, 300};
        String[] near = {"Mewtwo", "Zapdos", "Mewtwo", "Victini", "Lugia"};
        for (int i = 0; i < near.length; i++) {
            Legends.onBossbar(UUID.randomUUID(), near[i], 600_000L, metres[i] + " m", metres[i], now);
        }
        var cards = Legends.cards(now + 100).stream().filter(e -> e.active(now + 100)
                && java.util.List.of("Uxie", "Azelf", "Mesprit", "Mewtwo", "Zapdos", "Victini", "Lugia").contains(e.pokemon)).toList();
        assertEquals(8, cards.size());
        assertEquals(java.util.List.of(45d, 300d, 900d, 9033d, 45_000d), cards.subList(0, 5).stream().map(e -> e.metres).toList());
        assertEquals(2, cards.stream().filter(e -> e.pokemon.equals("Mewtwo")).count());
        assertTrue(cards.subList(5, 8).stream().noneMatch(Legends.Entry::near));
    }

    @Test
    void barBeforeTheLineIsTheSameLegendary() {
        long now = System.currentTimeMillis();
        Legends.onBossbar(UUID.randomUUID(), "Kyogre", 600_000L, "80 m", 80, now);
        Legends.onLine("POKÉMON LEGENDARIO ► Apareció un nuevo Pokémon Legendario Kyogre en el bioma Océano.", now + 400);
        var all = Legends.history().stream().filter(e -> e.pokemon.equals("Kyogre") && e.at <= now + 400).toList();
        assertEquals(1, all.size());
        assertEquals("Océano", all.get(0).biome);
    }

    @Test
    void captureAfterBarGoneKeepsOneEntry() {
        long now = System.currentTimeMillis();
        Legends.onLine("POKÉMON LEGENDARIO ► Apareció un nuevo Pokémon Legendario Celebi en el bioma Bosque.", now);
        UUID bar = UUID.randomUUID();
        Legends.onBossbar(bar, "Celebi", 599_000L, "120 m", 120, now + 500);
        Legends.barGone(bar, now + 1000);
        Legends.onLine("POKÉMON LEGENDARIO ► El jugador Ana ha capturado el Pokemon Legendario Celebi.", now + 2000);
        long celebis = Legends.history().stream().filter(e -> e.pokemon.equals("Celebi")).count();
        assertEquals(1, celebis);
        assertEquals(Legends.End.CAUGHT, Legends.history().stream().filter(e -> e.pokemon.equals("Celebi")).findFirst().get().end);
    }
}
