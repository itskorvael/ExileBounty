package io.github.itskorvael.exilebounty.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LinesTest {

    private static double cents(double v) {
        return Math.floor(v * 100 + 1e-9) / 100.0;
    }

    private static double whole(double v) {
        return Math.floor(v + 1e-9);
    }

    @Test
    void percentOfHoldingsIncludesTheFee() {
        // 25% of 1000 = 250 budget; with a 7% fee the bounty is 250/1.07 = 233.64 so bounty+fee never exceeds the budget
        double amount = Lines.amountFor(1000, 25, 7, 1_000_000, LinesTest::cents);
        assertEquals(233.64, amount, 1e-9);
    }

    @Test
    void everythingNeverCostsMoreThanYouHold() {
        double amount = Lines.amountFor(100, 100, 7, 1_000_000, LinesTest::cents);
        double fee = Math.ceil(amount * 7) / 100.0;
        assertEquals(true, amount + fee <= 100.0 + 1e-9);
    }

    @Test
    void cappedAtTheServerMaximum() {
        assertEquals(500, Lines.amountFor(1_000_000, 50, 0, 500, LinesTest::cents), 1e-9);
    }

    @Test
    void wholeNumberCurrenciesRoundDown() {
        assertEquals(9, Lines.amountFor(30, 33, 0, 100, LinesTest::whole), 1e-9);
    }

    @Test
    void holdingNothingGivesZero() {
        assertEquals(0, Lines.amountFor(0, 50, 7, 100, LinesTest::cents), 1e-9);
    }
}
