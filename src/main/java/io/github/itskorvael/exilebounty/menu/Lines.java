package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.BountyMode;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.util.TimeFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;

import java.util.Locale;
import java.util.UUID;

/** Text and icons shared by the bounty screens. */
final class Lines {

    private Lines() {
    }

    /** "exiled" / "immune" tag for a target (empty if neither). */
    static Component flags(ExileBountyPlugin plugin, UUID target) {
        Messages messages = plugin.messages();
        if (plugin.exile().isExiled(target)) {
            return messages.get("bounty.flag-exiled");
        }
        return plugin.exile().isImmune(target) ? messages.get("bounty.flag-immune") : Component.empty();
    }

    static Material modeIcon(BountyMode mode) {
        return switch (mode) {
            case KILL -> Material.IRON_SWORD;
            case CAPTURE -> Material.ENDER_PEARL;
            case EITHER -> Material.GOLDEN_SWORD;
        };
    }

    static String modeName(BountyMode mode) {
        return mode.name().toLowerCase(Locale.ROOT);
    }

    static String expires(Bounty bounty) {
        return TimeFormat.format(bounty.expiresAt() - System.currentTimeMillis());
    }

    /**
     * How much the player would put in to spend {@code percent}% of {@code held} in total, fee included, rounded down to
     * something the currency can hold and capped at the server's maximum. Pure arithmetic, kept separate so it can be tested.
     */
    static double amountFor(double held, int percent, double feePercent, double max, java.util.function.DoubleUnaryOperator roundDown) {
        double budget = held * percent / 100.0;
        return Math.min(roundDown.applyAsDouble(budget / (1 + feePercent / 100.0)), max);
    }
}
