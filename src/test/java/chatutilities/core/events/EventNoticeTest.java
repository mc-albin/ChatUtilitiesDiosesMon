package chatutilities.core.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import chatutilities.core.events.Events.Say;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventNoticeTest {
    private static final long AT = 1_000_000_000L;
    private static final long MIN = 60_000L;

    private static Events.Event event(int status, boolean interested, long deleted) {
        return new Events.Event(1, "Ana", AT, status, 0, interested, false, "Torneo", "", "", "", List.of(), deleted);
    }

    @Test
    void everyoneIsToldOnceThatItIsOn() {
        assertEquals(Say.LIVE, Events.say(event(1, false, 0), AT, false, false));
        // Someone who comes in two hours later is told as well.
        assertEquals(Say.LIVE, Events.say(event(1, false, 0), AT + 120 * MIN, false, false));
        assertEquals(Say.NOTHING, Events.say(event(1, false, 0), AT + 120 * MIN, false, true));
        assertEquals(Say.NOTHING, Events.say(event(1, true, 0), AT + 181 * MIN, false, false));
    }

    @Test
    void theReminderIsOnlyForTheInterested() {
        assertEquals(Say.SOON, Events.say(event(1, true, 0), AT - 9 * MIN, false, false));
        assertEquals(Say.NOTHING, Events.say(event(1, true, 0), AT - 9 * MIN, true, false));
        assertEquals(Say.NOTHING, Events.say(event(1, false, 0), AT - 9 * MIN, false, false));
        assertEquals(Say.NOTHING, Events.say(event(1, true, 0), AT - 11 * MIN, false, false));
    }

    @Test
    void nothingForEventsNotApprovedOrDeleted() {
        assertEquals(Say.NOTHING, Events.say(event(0, true, 0), AT, false, false));
        assertEquals(Say.NOTHING, Events.say(event(1, true, 5), AT, false, false));
    }
}
