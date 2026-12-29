package chatutilities.core.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import chatutilities.core.pokemon.PokeShares;
import java.util.List;
import net.minecraft.text.Text;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RepliesTest {
    @TempDir
    static java.nio.file.Path dir;

    @BeforeAll
    static void isolate() {
        chatutilities.core.config.ModConfig.configDir = dir;
    }

    @AfterAll
    static void finishWriting() {
        chatutilities.core.Disk.flush();
    }

    private static ChatEntry pm(long at, String who, String body) {
        return new ChatEntry(at, MessageType.PRIVATE_IN, who, who, body, "", "", false, Text.literal(body));
    }

    private static ChatEntry gif(long at, String who, String id) {
        ChatEntry e = pm(at, who, PokeShares.GIF_LINE);
        PokeShares.attach(e, PokeShares.gifCard("https://media.giphy.com/media/" + id + "/giphy.gif"));
        return e;
    }

    @Test
    void anAnswerStaysInItsOwnConversation() {
        ChatEntry m = pm(1, "GeraSyl", "hola");
        Replies.setReplyTo("PRIVATE:gerasyl", m);
        assertNull(Replies.replyTo("PRIVATE:axelgamer27"));
        assertSame(m, Replies.replyTo("PRIVATE:gerasyl"));
        // Sending in another chat does not use it up; a failed sending gives it back.
        Replies.onSend("PRIVATE:axelgamer27");
        assertSame(m, Replies.replyTo("PRIVATE:gerasyl"));
        Replies.onSend("PRIVATE:gerasyl");
        assertNull(Replies.replyTo("PRIVATE:gerasyl"));
        Replies.undoSend("PRIVATE:gerasyl");
        assertSame(m, Replies.replyTo("PRIVATE:gerasyl"));
        Replies.forget(m);
        assertNull(Replies.replyTo("PRIVATE:gerasyl"));
    }

    @Test
    void theQuoteOnlyGoesToTheSameChat() {
        ChatEntry a = pm(1, "GeraSyl", "hola");
        ChatEntry toA = new ChatEntry(2, MessageType.PRIVATE_OUT, "Yo", "gerasyl", "qué tal", "", "", true, Text.literal(""));
        ChatEntry toB = new ChatEntry(2, MessageType.PRIVATE_OUT, "Yo", "AxelGamer27", "qué tal", "", "", true, Text.literal(""));
        ChatEntry clan = new ChatEntry(2, MessageType.CLAN, "Yo", "", "qué tal", "", "", true, Text.literal(""));
        assertTrue(Replies.sameChat(a, toA));
        assertFalse(Replies.sameChat(a, toB));
        assertFalse(Replies.sameChat(a, clan));
    }

    @Test
    void gifsAreToldApartByTheirLink() {
        String one = "aBcD1234efgh";
        ChatEntry first = gif(10, "Ana", one);
        ChatEntry second = gif(20, "Ana", "zYxW9876vuts");
        String print = Replies.hash("gif:" + PokeShares.gifOf(first));
        assertSame(first, Replies.find(List.of(first, second), "Ana", print, e -> true));
        assertNull(Replies.find(List.of(second), "Ana", print, e -> true));
        assertNull(Replies.find(List.of(first), "Leo", print, e -> true));
    }

    @Test
    void deletesOnlyThatMessage() {
        ChatLog log = new ChatLog();
        ChatEntry one = pm(5, "Ana", "hola");
        ChatEntry same = pm(5, "Ana", "hola");
        log.add(one);
        log.add(same);
        log.takeDirty();
        assertTrue(log.remove(same));
        assertFalse(log.remove(same));
        assertTrue(log.takeDirty());
        List<ChatEntry> left = log.all(ChatLog.Channel.PRIVATE);
        assertEquals(1, left.size());
        assertSame(one, left.get(0));
    }

    @Test
    void deletingAGifForgetsItsLink() {
        ChatEntry g = gif(77, "Leo", "qWeR5678tyui");
        assertTrue(PokeShares.has(g));
        PokeShares.remove(g);
        assertFalse(PokeShares.has(g));
        assertNull(PokeShares.gifOf(g));
    }
}
