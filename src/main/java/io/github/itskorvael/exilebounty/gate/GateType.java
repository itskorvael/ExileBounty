package io.github.itskorvael.exilebounty.gate;

import java.util.Locale;
import java.util.Optional;

public enum GateType {
    /** In the normal world: takes the banished into the exile world. */
    ENTRY,
    /** In the exile world: the only way an exile can walk back out. */
    EXIT;

    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<GateType> parse(String raw) {
        try {
            return Optional.of(valueOf(raw.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
