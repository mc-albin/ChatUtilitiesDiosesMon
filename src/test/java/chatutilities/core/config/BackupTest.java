package chatutilities.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class BackupTest {
    private static JsonObject root(String settings) {
        return JsonParser.parseString("{\"app\":\"ChatUtilitiesDiosesMon\",\"settings\":" + settings + "}").getAsJsonObject();
    }

    @Test
    void nothingPrivateTravels() {
        JsonObject s = Backup.settings();
        for (String k : Backup.LOCAL) {
            assertFalse(s.has(k), k);
        }
        assertTrue(s.has("theme") && s.has("gifFav") && s.has("tpX") && s.has("homeCats"));
    }

    @Test
    void packedTextComesBackTheSame() throws IOException {
        String text = Backup.settings().toString() + " ñ ★";
        assertEquals(text, Backup.unpack(Backup.pack(text)));
        assertTrue(Backup.pack(text).length() < 48_000);
        assertThrows(IOException.class, () -> Backup.unpack(Backup.pack("a".repeat(3_000_000))));
    }

    @Test
    void loadsSettingsAndRepairsBadValues() throws IOException {
        ModConfig c = ModConfig.merged(Backup.checked(root(
                "{\"theme\":\"ESMERALDA\",\"notificationSeconds\":900,\"tpX\":-4,\"gifFav\":[\"https://evil.example/x.gif\"],"
                        + "\"wheelSlots\":[\"pw:Ana\\n tienda\",null],\"unknown\":1}")));
        assertEquals("ESMERALDA", c.theme);
        assertEquals(20, c.notificationSeconds);
        assertEquals(0f, c.tpX);
        assertTrue(c.gifFav.isEmpty());
        assertEquals(java.util.List.of("pw:Ana tienda"), c.wheelSlots);
    }

    @Test
    void aCopyCannotChangeTheFriendsServer() throws IOException {
        JsonObject s = Backup.checked(root("{\"friendsServer\":\"https://evil.example\"}"));
        assertFalse(s.has("friendsServer"));
        assertEquals("", ModConfig.merged(s).friendsServer);
    }

    @Test
    void refusesOtherFilesAndWrongTypes() {
        assertThrows(IOException.class, () -> Backup.checked(JsonParser.parseString("{\"a\":1}").getAsJsonObject()));
        assertThrows(RuntimeException.class, () -> ModConfig.merged(Backup.checked(root("{\"tpX\":\"hola\"}"))));
    }
}
