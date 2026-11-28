package io.github.itskorvael.exilebounty.bounty;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FeesTest {

    private static final long HOUR = 3_600_000L;

    private static double fee(BountyMode mode, long sentence, boolean anonymous) {
        // base 7%, capture +5%, +2% per hour above a one-hour minimum, anonymous +10%
        return Fees.percent(7, 5, 2, 10, mode, sentence, HOUR, anonymous);
    }

    @Test
    void aKillBountyPaysOnlyTheBaseFee() {
        assertEquals(7, fee(BountyMode.KILL, 0, false), 1e-9);
        assertEquals(7, fee(BountyMode.KILL, 6 * HOUR, false), 1e-9, "a sentence means nothing on a kill bounty");
    }

    @Test
    void captureAndEitherPayTheSurchargeEvenWithTheShortestSentence() {
        assertEquals(12, fee(BountyMode.CAPTURE, 0, false), 1e-9);
        assertEquals(12, fee(BountyMode.EITHER, HOUR, false), 1e-9);
        assertEquals(12, fee(BountyMode.EITHER, 30 * 60_000L, false), 1e-9, "never below the shortest sentence");
    }

    @Test
    void everyHourAboveTheShortestAddsToTheFee() {
        assertEquals(14, fee(BountyMode.CAPTURE, 2 * HOUR, false), 1e-9);
        assertEquals(22, fee(BountyMode.CAPTURE, 6 * HOUR, false), 1e-9);
        assertEquals(13, fee(BountyMode.CAPTURE, HOUR + 30 * 60_000L, false), 1e-9);
    }

    @Test
    void anonymousAddsOnTopAndTheTotalStopsAtOneHundred() {
        assertEquals(32, fee(BountyMode.CAPTURE, 6 * HOUR, true), 1e-9);
        assertEquals(100, Fees.percent(90, 5, 2, 10, BountyMode.CAPTURE, 24 * HOUR, HOUR, true), 1e-9);
    }
}
