package io.github.itskorvael.exilebounty.exile;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExileRecordTest {

    private static ExileRecord record(long left) {
        return new ExileRecord(UUID.randomUUID(), 1000L, null, "test", left);
    }

    @Test
    void servingTimeShortensTheSentence() {
        ExileRecord served = record(60_000).served(15_000);
        assertEquals(45_000, served.remainingSentence());
        assertEquals(1000L, served.since());
    }

    @Test
    void theSentenceNeverGoesBelowZeroAndNegativeTimeCountsForNothing() {
        assertEquals(0, record(10_000).served(60_000).remainingSentence());
        assertEquals(10_000, record(10_000).served(-5_000).remainingSentence());
        assertEquals(0, record(0).served(1).remainingSentence());
    }
}
