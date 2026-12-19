package chatutilities.core.legend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.function.Predicate;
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
    void captureAfterBarGoneKeepsOneEntry() {
        long now = System.currentTimeMillis();
        Legends.onLine("POKÉMON LEGENDARIO ► Apareció un nuevo Pokémon Legendario Celebi en el bioma Bosque.", now);
        Legends.barGone("Celebi", now + 1000);
        Legends.onLine("POKÉMON LEGENDARIO ► El jugador Ana ha capturado el Pokemon Legendario Celebi.", now + 2000);
        long celebis = Legends.history().stream().filter(e -> e.pokemon.equals("Celebi")).count();
        assertEquals(1, celebis);
        assertEquals(Legends.End.CAUGHT, Legends.history().stream().filter(e -> e.pokemon.equals("Celebi")).findFirst().get().end);
    }
}
