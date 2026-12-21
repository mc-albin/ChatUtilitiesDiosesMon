package chatutilities.core.info;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import chatutilities.core.ChatUtilitiesCore.QuickKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServerRepliesTest {
    private static void is(QuickKind kind, String text, String line) {
        ServerReplies.Reply r = ServerReplies.read(line);
        assertEquals(kind, r == null ? null : r.kind(), line);
        assertEquals(text, r.text());
    }

    @Test
    void readsTheServerAnswers() {
        is(QuickKind.PAID, "Ana te pagó 1000$", "§aHas recibido §f1000$ §ade §eAna§a.");
        is(QuickKind.TEAM, "Tu equipo Pokémon está curado", "Tu equipo ha sido curado por completo");
        is(QuickKind.HEAL, "Vida restaurada", "Vida restaurada.");
        is(QuickKind.REPAIR, "Reparaste 7 ítems", "Reparados 7 items.");
        is(QuickKind.REPAIR, "Reparaste 1 ítem", "Reparados 1 items.");
        is(QuickKind.WAIT, "Espera 15 s para comer de nuevo", "Debes esperar 15s antes de usar /feed de nuevo.");
        is(QuickKind.WAIT, "Espera un momento antes de otra acción", "(!) Espera antes de volver a ejecutar un comando.");
        is(QuickKind.NO, "No estás en una protección", "No hay ninguna protección en tu posición.");
    }

    @Test
    void ignoresPlayersAndOtherLines() {
        assertNull(ServerReplies.read("Ana » Has recibido 1000$ de Pepe."));
        assertNull(ServerReplies.read("Bienvenido al servidor"));
        assertNull(ServerReplies.read(""));
        assertNull(ServerReplies.read(null));
    }

    @Test
    void readsAnyLobbyNumber() {
        assertEquals(1, Place.read(List.of("DIOSESMON", "Lobby: #1", "Online: 300")));
        assertEquals(12, Place.read(List.of("  Lobby #12  ")));
        assertEquals(0, Place.read(List.of("Mundo: survival", "Dinero: 1200", "Clan: LobbyKings")));
        assertEquals(0, Place.read(List.of()));
    }
}
