package io.github.itskorvael.exilebounty.exile;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * An active exile. {@code sentenceLeft} is how much longer, in milliseconds, they have to spend <em>online</em> before an exit gate
 * will open for them; the clock stands still while they are logged off.
 */
public record ExileRecord(UUID player, long since, @Nullable UUID exiledBy, String reason, long sentenceLeft) {

    /** The sentence still to serve, in milliseconds (0 once it is over). */
    public long remainingSentence() {
        return Math.max(0, sentenceLeft);
    }

    /** The same exile after {@code onlineMillis} more spent online. */
    public ExileRecord served(long onlineMillis) {
        return new ExileRecord(player, since, exiledBy, reason, Math.max(0, sentenceLeft - Math.max(0, onlineMillis)));
    }
}
