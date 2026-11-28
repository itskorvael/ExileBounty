package io.github.itskorvael.exilebounty.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shape of {@code /bounty place <player> <amount> [currency] [mode] [sentence <time>] [anonymous]}, without a server. */
class PlaceSyntaxTest {

    private static CommandDispatcher<CommandSourceStack> dispatcher;

    @BeforeAll
    static void build() {
        dispatcher = new CommandDispatcher<>();
        dispatcher.getRoot().addChild(Commands.literal("place")
                .then(Commands.argument("player", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(BountyCommand.placeTail(null))).build());
    }

    private static boolean accepts(String line) {
        ParseResults<CommandSourceStack> parsed = dispatcher.parse(line, null);
        return !parsed.getReader().canRead() && parsed.getExceptions().isEmpty()
                && parsed.getContext().getCommand() != null;
    }

    private static List<String> nodes(String line) {
        return dispatcher.parse(line, null).getContext().getNodes().stream().map(n -> n.getNode().getName()).toList();
    }

    @Test
    void acceptsTheUsualForms() {
        assertTrue(accepts("place Bob 50"));
        assertTrue(accepts("place Bob 50 gold"));
        assertTrue(accepts("place Bob 50 gold capture"));
        assertTrue(accepts("place Bob 50 capture"));
        assertTrue(accepts("place Bob 50 gold capture sentence 3h"));
        assertTrue(accepts("place Bob 50 gold capture anonymous"));
        assertTrue(accepts("place Bob 50 gold capture sentence 3h anonymous"));
        assertTrue(accepts("place Bob 50 gold capture anonymous sentence 3h"));
    }

    @Test
    void theKeywordsMayFollowTheAmountOrTheCurrency() {
        assertTrue(accepts("place Bob 50 sentence 90m"));
        assertTrue(accepts("place Bob 50 anonymous"));
        assertTrue(accepts("place Bob 50 gold sentence 2h"));
        assertTrue(accepts("place Bob 50 anonymous sentence 2h"));
    }

    @Test
    void aKeywordCannotBeUsedTwiceOrWithoutItsTime() {
        assertFalse(accepts("place Bob 50 sentence 1h sentence 2h"));
        assertFalse(accepts("place Bob 50 anonymous anonymous"));
        assertFalse(accepts("place Bob 50 gold capture sentence"));
    }

    @Test
    void aBareLengthOfTimeIsNotAGuessedWord() {
        // "3h" straight after the mode is not a sentence any more; the keyword is required.
        assertFalse(accepts("place Bob 50 gold capture 3h"));
        assertFalse(nodes("place Bob 50 capture 3h").contains("time"));
    }

    @Test
    void keywordsShowUpAsNodesTheCommandCanReadBack() {
        assertTrue(nodes("place Bob 50 gold capture sentence 3h anonymous").containsAll(List.of("sentence", "time", "anonymous")));
    }
}
