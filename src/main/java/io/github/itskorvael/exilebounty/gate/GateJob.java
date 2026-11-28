package io.github.itskorvael.exilebounty.gate;

import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Optional;

/**
 * What one registered gate does: step into it to travel ({@link #ENTRY} into the exile world, {@link #EXIT} out of it) or
 * arrive beside it ({@link #ENTRY_LANDING} inside the exile world, {@link #EXIT_LANDING} outside it). A job is a gate's
 * {@link GateType} together with its {@link GateRole}, so it decides which side of the exile world the portal has to stand on.
 *
 * <p>One physical portal can do two jobs, for example be the entry people step into <em>and</em> the place the exit from the
 * exile world lands. Each job is its own registered gate sharing the same portal sheet, so each has its own partner.
 */
public enum GateJob {
    ENTRY(GateType.ENTRY, GateRole.SOURCE),
    EXIT(GateType.EXIT, GateRole.SOURCE),
    ENTRY_LANDING(GateType.ENTRY, GateRole.LANDING),
    EXIT_LANDING(GateType.EXIT, GateRole.LANDING);

    private final GateType type;
    private final GateRole role;

    GateJob(GateType type, GateRole role) {
        this.type = type;
        this.role = role;
    }

    public GateType type() {
        return type;
    }

    public GateRole role() {
        return role;
    }

    /** True if a portal with this job stands in the exile world, false if it stands outside it. */
    public boolean inExileWorld() {
        return (type == GateType.ENTRY) == (role == GateRole.LANDING);
    }

    /** {@code entry}, {@code exit}, {@code entry-landing} or {@code exit-landing}. */
    public String label() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static GateJob of(GateType type, GateRole role) {
        for (GateJob job : values()) {
            if (job.type == type && job.role == role) {
                return job;
            }
        }
        throw new IllegalArgumentException(type + " " + role);
    }

    /** Reads {@code entry}, {@code exit}, {@code entry-landing}, {@code exit_landing} and so on, in any case. */
    public static Optional<GateJob> parse(@Nullable String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String key = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        for (GateJob job : values()) {
            if (job.name().equals(key)) {
                return Optional.of(job);
            }
        }
        return Optional.empty();
    }
}
