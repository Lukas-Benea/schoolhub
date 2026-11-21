package at.schoolhub.ical;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Schreibt iCalendar (RFC 5545): Zeiten in UTC, Text maskiert, Zeilen nach 75 Byte gefaltet. */
public class IcalWriter {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final StringBuilder out = new StringBuilder();
    private final String stamp;

    public IcalWriter(String calendarName, Instant now) {
        this.stamp = UTC.format(now);
        line("BEGIN:VCALENDAR");
        line("VERSION:2.0");
        line("PRODID:-//SchoolHub//Stundenplan//DE");
        line("CALSCALE:GREGORIAN");
        line("METHOD:PUBLISH");
        line("X-WR-CALNAME:" + escape(calendarName));
        line("X-WR-TIMEZONE:Europe/Vienna");
        line("REFRESH-INTERVAL;VALUE=DURATION:PT1H");
        line("X-PUBLISHED-TTL:PT1H");
    }

    public void timed(String uid, String summary, String location, String description, LocalDate date, LocalTime start,
                      LocalTime end, ZoneId zone, boolean cancelled) {
        line("BEGIN:VEVENT");
        line("UID:" + escape(uid) + "@schoolhub");
        line("DTSTAMP:" + stamp);
        line("DTSTART:" + UTC.format(date.atTime(start).atZone(zone).toInstant()));
        line("DTEND:" + UTC.format(date.atTime(end).atZone(zone).toInstant()));
        line("SUMMARY:" + escape(summary));
        if (location != null && !location.isBlank()) line("LOCATION:" + escape(location));
        if (description != null && !description.isBlank()) line("DESCRIPTION:" + escape(description));
        if (cancelled) line("STATUS:CANCELLED");
        line("END:VEVENT");
    }

    public void allDay(String uid, String summary, String description, LocalDate date) {
        line("BEGIN:VEVENT");
        line("UID:" + escape(uid) + "@schoolhub");
        line("DTSTAMP:" + stamp);
        line("DTSTART;VALUE=DATE:" + DATE.format(date));
        line("DTEND;VALUE=DATE:" + DATE.format(date.plusDays(1)));
        line("SUMMARY:" + escape(summary));
        if (description != null && !description.isBlank()) line("DESCRIPTION:" + escape(description));
        line("TRANSP:TRANSPARENT");
        line("END:VEVENT");
    }

    public String build() {
        line("END:VCALENDAR");
        return out.toString();
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
    }

    /** Faltet lange Zeilen (max. 75 Byte, UTF-8-Zeichen werden nicht zerteilt). */
    private void line(String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 75) {
            out.append(s).append("\r\n");
            return;
        }
        int count = 0;
        StringBuilder current = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int len = ch.getBytes(StandardCharsets.UTF_8).length;
            int limit = first ? 75 : 74;
            if (count + len > limit) {
                out.append(first ? "" : " ").append(current).append("\r\n");
                current.setLength(0);
                count = 0;
                first = false;
            }
            current.append(ch);
            count += len;
            i += Character.charCount(cp);
        }
        out.append(first ? "" : " ").append(current).append("\r\n");
    }
}
