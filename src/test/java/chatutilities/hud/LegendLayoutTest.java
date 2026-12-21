package chatutilities.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LegendLayoutTest {
    @Test
    void eightLegendariesAllGetAPlace() {
        for (int near = 0; near <= 8; near++) {
            int[] h = HudOverlay.legendLayout(near, 8, 260);
            int sum = 0;
            for (int i = 0; i < 8; i++) {
                assertTrue(h[i] > 0, near + " cerca, tarjeta " + i);
                // The ones in your world never shrink to the one-line row: the distance stays big.
                assertTrue(i >= near || h[i] >= HudOverlay.LEG_MID_H, near + " cerca, tarjeta " + i);
                sum += h[i];
            }
            assertTrue(sum <= 260);
        }
    }

    @Test
    void fewOnesAreAllBig() {
        int[] h = HudOverlay.legendLayout(1, 2, 260);
        assertEquals(h[0], h[1]);
        assertTrue(h[0] > HudOverlay.LEG_MID_H);
    }
}
