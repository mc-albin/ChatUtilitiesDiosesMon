package chatutilities.core.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventTimeTest {
    /** 3 pm in Ecuador. */
    private static final long AT = Instant.parse("2026-12-27T20:00:00Z").toEpochMilli();

    @Test
    void eachReaderSeesTheirOwnHour() {
        assertEquals("domingo 27/12 · 15:00", EventTime.when(AT, ZoneId.of("America/Guayaquil")));
        assertEquals("domingo 27/12 · 14:00", EventTime.when(AT, ZoneId.of("America/Mexico_City")));
    }

    @Test
    void countriesWithTheSameHourGoTogether() {
        assertEquals(List.of("14:00 México", "15:00 Colombia, Ecuador, Perú", "16:00 Venezuela, Bolivia",
                "17:00 Chile, Argentina", "21:00 España"), EventTime.countries(AT, ZoneId.of("America/Guayaquil")));
    }

    @Test
    void saysWhenItIsAnotherDayThere() {
        long late = Instant.parse("2026-12-28T02:00:00Z").toEpochMilli();
        List<String> l = EventTime.countries(late, ZoneId.of("America/Guayaquil"));
        assertEquals("21:00 Colombia, Ecuador, Perú", l.get(1));
        assertTrue(l.get(l.size() - 1).startsWith("03:00 España (lun") && l.get(l.size() - 1).endsWith("28)"), l.toString());
    }
}
