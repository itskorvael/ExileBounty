package io.github.itskorvael.exilebounty.bounty;

import java.util.Locale;
import java.util.Optional;

/** How a bounty is collected. */
public enum BountyMode {
    /** Paid on a plain PvP kill. */
    KILL,
    /** Paid only when the target is exiled by a kill made while holding a Writ of Exile. */
    CAPTURE,
    /** Paid on any kill; a kill made with a writ in hand also exiles the target. */
    EITHER;

    public boolean paysOnPlainKill() {
        return this != CAPTURE;
    }

    public boolean allowsExile() {
        return this != KILL;
    }

    public static Optional<BountyMode> parse(String raw) {
        try {
            return Optional.of(valueOf(raw.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
