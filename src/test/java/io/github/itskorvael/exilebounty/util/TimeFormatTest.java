package io.github.itskorvael.exilebounty.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TimeFormatTest {

    @Test
    void formatsEachMagnitude() {
        assertEquals("0s", TimeFormat.format(-5));
        assertEquals("30s", TimeFormat.format(30_000));
        assertEquals("45m", TimeFormat.format(45 * 60_000L));
        assertEquals("2h", TimeFormat.format(2 * 3_600_000L));
        assertEquals("2h 5m", TimeFormat.format(2 * 3_600_000L + 5 * 60_000L));
        assertEquals("3d", TimeFormat.format(3 * 86_400_000L));
        assertEquals("1d 4h", TimeFormat.format(86_400_000L + 4 * 3_600_000L));
    }

    @Test
    void parsesLengthsOfTime() {
        assertEquals(90 * 60_000L, TimeFormat.parse("90m", false));
        assertEquals(2 * 3_600_000L, TimeFormat.parse("2H", false));
        assertEquals(86_400_000L + 12 * 3_600_000L, TimeFormat.parse("1d12h", false));
        assertEquals(3_600_000L + 30 * 60_000L, TimeFormat.parse("1h 30m", false));
        assertEquals(45_000L, TimeFormat.parse("45s", false));
    }

    @Test
    void aBareNumberIsMinutesOnlyWhenAsked() {
        assertEquals(45 * 60_000L, TimeFormat.parse("45", true));
        assertEquals(-1, TimeFormat.parse("45", false));
    }

    @Test
    void refusesWhatIsNotADuration() {
        for (String text : new String[]{"", "abc", "0m", "-5m", "1.5h", "5x", "h", "1d12", "999999999999h"}) {
            assertEquals(-1, TimeFormat.parse(text, true), text);
        }
    }

    @Test
    void aFormattedLengthReadsBackInAsTheSameTime() {
        for (long minutes : new long[]{1, 59, 90, 600, 1440, 1500, 4320}) {
            long millis = minutes * 60_000L;
            String shown = TimeFormat.format(millis).replace(" ", "");
            assertEquals(millis, TimeFormat.parse(shown, false), shown);
        }
    }
}
