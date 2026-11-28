package io.github.itskorvael.exilebounty.command;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.BountyService;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.util.TimeFormat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Locale;

/** What a player is told after trying to place a bounty. Shared by {@code /bounty place} and the bounty menu. */
public final class PlacementReport {

    private PlacementReport() {
    }

    /** Sends the outcome to the placer and, for a big bounty, announces it to the server. Returns true on success. */
    public static boolean send(ExileBountyPlugin plugin, Player placer, String targetName,
                               BountyService.Placement result, String currency) {
        return send(plugin, placer, targetName, result, currency, false);
    }

    /** As above; {@code anonymous} says the placer asked to stay unnamed. */
    public static boolean send(ExileBountyPlugin plugin, Player placer, String targetName,
                               BountyService.Placement result, String currency, boolean anonymous) {
        Messages messages = plugin.messages();
        var rules = plugin.settings().bounty();
        switch (result.result()) {
            case SELF -> messages.send(placer, "bounty.self");
            case TOO_LOW -> messages.send(placer, "bounty.too-low", Messages.p("min", plugin.format(currency, rules.minAmount())));
            case TOO_HIGH -> messages.send(placer, "bounty.too-high", Messages.p("max", plugin.format(currency, rules.maxAmount())));
            case NO_FUNDS -> messages.send(placer, "bounty.no-funds", Messages.p("cost", plugin.format(currency, result.cost())));
            case NO_ECONOMY -> messages.send(placer, "generic.no-economy");
            case UNKNOWN_CURRENCY -> messages.send(placer, "generic.unknown-currency", Messages.p("currency", currency));
            case ANONYMOUS_OFF -> messages.send(placer, "bounty.anonymous-off");
            case BAD_SENTENCE -> messages.send(placer, "bounty.bad-sentence",
                    Messages.p("min", TimeFormat.format(plugin.bounties().minSentenceMillis())),
                    Messages.p("max", TimeFormat.format(plugin.bounties().maxSentenceMillis())));
            case OK -> {
                Bounty placed = result.bounty();
                messages.send(placer, result.created() ? "bounty.placed" : "bounty.added",
                        Messages.p("player", targetName), Messages.p("amount", plugin.format(currency, result.amount())),
                        Messages.p("fee", plugin.format(currency, result.fee())), Messages.p("pool", plugin.format(currency, placed.total())),
                        Messages.p("mode", placed.mode().name().toLowerCase(Locale.ROOT)));
                if (anonymous) {
                    messages.send(placer, "bounty.anonymous-note");
                }
                if (result.created() && placed.mode().allowsExile()) {
                    messages.send(placer, "bounty.sentence-note", Messages.p("sentence", TimeFormat.format(
                            Math.max(plugin.bounties().minSentenceMillis(), placed.sentenceMillis()))));
                }
                announce(plugin, placed, targetName, placer.getName(), anonymous);
                return true;
            }
        }
        return false;
    }

    private static void announce(ExileBountyPlugin plugin, Bounty bounty, String targetName, String placerName, boolean anonymous) {
        var rules = plugin.settings().bounty();
        var money = plugin.economies().current();
        if (money == null || !money.isNotable(bounty.currency(), bounty.total(), rules.announceThreshold(), rules.announceSupplyPercent())) {
            return;
        }
        Bukkit.broadcast(plugin.messages().prefixed("bounty.announce", Messages.p("player", targetName),
                Messages.p("pool", plugin.format(bounty.currency(), bounty.total())),
                Messages.p("mode", bounty.mode().name().toLowerCase(Locale.ROOT)),
                Messages.c("by", anonymous ? plugin.messages().get("bounty.by-anonymous")
                        : plugin.messages().get("bounty.by-named", Messages.p("player", placerName)))));
    }
}
