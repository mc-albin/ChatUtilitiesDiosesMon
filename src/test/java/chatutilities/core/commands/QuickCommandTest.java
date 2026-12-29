package chatutilities.core.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class QuickCommandTest {
    @Test
    void newOnesStartOffAndTheUsualOnesOn() {
        assertTrue(QuickCommand.POKEHEAL.enabled());
        assertFalse(QuickCommand.SPAWN.enabled());
        for (QuickCommand q : new QuickCommand[]{QuickCommand.POKEHEAL, QuickCommand.SPAWN}) {
            boolean before = q.enabled();
            q.setEnabled(!before);
            assertTrue(q.enabled() != before, q.id);
            q.setEnabled(before);
            assertTrue(q.enabled() == before, q.id);
        }
    }

    @Test
    void warpsCanBeChosenAndKeepTheirPlace() {
        QuickCommand q = QuickCommand.warp("centropokemon");
        assertSame(q, QuickCommand.warp("centropokemon"));
        assertEquals("warp centropokemon", q.command);
        assertEquals("warp", q.literal());
        assertEquals("Centro Pokémon", q.shortLabel());
        assertFalse(q.enabled());
        assertTrue(QuickCommand.values().contains(q));
        // One the list does not have stays while it is turned on, so it can be turned off again.
        QuickCommand other = QuickCommand.warp("castrar");
        assertFalse(QuickCommand.warps().contains(other));
        other.setEnabled(true);
        assertTrue(QuickCommand.warps().contains(other));
        other.setEnabled(false);
        assertFalse(QuickCommand.warps().contains(other));
    }

    @Test
    void randomTeleportHasItsThreePlacesAndNoLabelShowsACommand() {
        assertEquals(java.util.List.of("rtp casas", "rtp construcciones", "rtp explorar"),
                QuickCommand.fixed().stream().filter(QuickCommand::isRtp).map(q -> q.command).toList());
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (QuickCommand q : QuickCommand.values()) {
            assertTrue(ids.add(q.id), q.id);
            assertFalse(q.label.contains("/"), q.label);
        }
        assertFalse(ids.contains("ranked"));
    }
}
