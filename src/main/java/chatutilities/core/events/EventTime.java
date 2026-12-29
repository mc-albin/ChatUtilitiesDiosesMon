package chatutilities.core.events;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * When an event is, in the hour of whoever reads it. Events travel as one moment in time, so each
 * computer shows its own hour; here it is also said so, with the hour in the other countries.
 */
public final class EventTime {
    private static final Locale ES = Locale.forLanguageTag("es");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE dd/MM · HH:mm", ES);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", ES);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d", ES);
    private static final String[][] COUNTRIES = {
            {"México", "America/Mexico_City"}, {"Colombia", "America/Bogota"}, {"Ecuador", "America/Guayaquil"},
            {"Perú", "America/Lima"}, {"Venezuela", "America/Caracas"}, {"Bolivia", "America/La_Paz"},
            {"Chile", "America/Santiago"}, {"Argentina", "America/Argentina/Buenos_Aires"}, {"España", "Europe/Madrid"}};

    private EventTime() {
    }

    /** Day and hour on this computer: "sábado 27/12 · 15:00". */
    public static String when(long at) {
        return when(at, ZoneId.systemDefault());
    }

    static String when(long at, ZoneId zone) {
        return Instant.ofEpochMilli(at).atZone(zone).format(WHEN);
    }

    /** The hour in each country, earliest first, the ones that match together: "14:00 México". */
    public static List<String> countries(long at) {
        return countries(at, ZoneId.systemDefault());
    }

    static List<String> countries(long at, ZoneId reader) {
        Instant moment = Instant.ofEpochMilli(at);
        Map<LocalDateTime, List<String>> byHour = new TreeMap<>();
        for (String[] c : COUNTRIES) {
            byHour.computeIfAbsent(moment.atZone(ZoneId.of(c[1])).toLocalDateTime(), k -> new ArrayList<>()).add(c[0]);
        }
        LocalDateTime own = moment.atZone(reader).toLocalDateTime();
        List<String> out = new ArrayList<>();
        byHour.forEach((time, names) -> out.add(time.format(HOUR) + " " + String.join(", ", names)
                // Another day over there: said, or the hour alone would mislead.
                + (time.toLocalDate().equals(own.toLocalDate()) ? "" : " (" + time.format(DAY) + ")")));
        return out;
    }

}
