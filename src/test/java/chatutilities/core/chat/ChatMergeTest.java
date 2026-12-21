package chatutilities.core.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;

class ChatMergeTest {
    private static ChatEntry pm(long at, String who, String body) {
        return new ChatEntry(at, MessageType.PRIVATE_IN, who, who, body, "", "", false, Text.literal(body));
    }

    @Test
    void addsWithoutDeletingOrRepeating() {
        ChatLog log = new ChatLog();
        log.add(pm(100, "Ana", "hola"));
        log.add(pm(300, "Ana", "adiós"));
        List<ChatEntry> copy = List.of(pm(100, "Ana", "hola"), pm(200, "Ana", "¿qué tal?"), pm(50, "Leo", "buenas"));
        assertEquals(2, log.merge(ChatLog.Channel.PRIVATE, copy, List.of("Leo", "Ana")));
        assertEquals(List.of("buenas", "hola", "¿qué tal?", "adiós"),
                log.all(ChatLog.Channel.PRIVATE).stream().map(ChatEntry::body).toList());
        assertEquals(List.of("Ana", "Leo"), log.peers());
        assertEquals(0, log.merge(ChatLog.Channel.PRIVATE, copy, List.of("Leo", "Ana")));
        assertEquals(4, log.all(ChatLog.Channel.PRIVATE).size());
    }

    @Test
    void textFromAFileCannotActWhenClicked() {
        String safe = ChatHistoryStore.harmless("{\"text\":\"a\",\"extra\":[{\"text\":\"b\",\"color\":\"red\","
                + "\"clickEvent\":{\"action\":\"run_command\",\"value\":\"/pay x 1\"}}]}");
        assertFalse(safe.contains("clickEvent") || safe.contains("/pay"));
        assertTrue(safe.contains("red"));
        assertNull(ChatHistoryStore.harmless("{no"));
    }
}
