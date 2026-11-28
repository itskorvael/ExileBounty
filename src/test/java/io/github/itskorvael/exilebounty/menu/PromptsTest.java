package io.github.itskorvael.exilebounty.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PromptsTest {

    @Test
    void readsPlainAndFormattedNumbers() {
        assertEquals(250, Prompts.amount("250"), 1e-9);
        assertEquals(1250.5, Prompts.amount(" 1,250.5 "), 1e-9);
        assertEquals(0.25, Prompts.amount(".25"), 1e-9);
    }

    @Test
    void refusesAnythingThatIsNotAUsableAmount() {
        for (String typed : new String[]{"", "abc", "0", "-5", "NaN", "Infinity", "1e999", "12 gold"}) {
            assertEquals(-1, Prompts.amount(typed), 0, typed);
        }
    }
}
