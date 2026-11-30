package chatutilities.core.friends;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Decides when the player has really logged in to the game server, so the friends system never
 * connects from the server's login room. Kept apart and not in plain text on purpose.
 */
final class Gate {
    private static final int[] A = {152, 192, 32, 0, 26, 28, 164};
    private static final int[] B = {50, 0, 27, 79, 31, 19, 237, 232, 251, 248, 196, 200, 142, 198, 217, 176, 163, 18, 107,
            177, 198, 136, 154, 219, 102, 96, 127, 100, 123, 86, 65, 92, 84};

    private Gate() {
    }

    private static String d(int[] v) {
        byte[] b = new byte[v.length];
        for (int i = 0; i < v.length; i++) {
            b[i] = (byte) (v[i] ^ (0x5A + i * 7));
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    /**
     * True for the server's own greeting after a successful login, addressed to this player. A
     * player's chat line never starts with it: chat lines start with the clan, rank or name.
     */
    static boolean opens(String clean, String self) {
        if (clean == null || self == null || self.isEmpty()) {
            return false;
        }
        String line = clean.strip();
        if (!line.startsWith(d(A) + self + "!")) {
            return false;
        }
        return line.toLowerCase(Locale.ROOT).contains(d(B));
    }
}
