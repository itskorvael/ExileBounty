package io.github.itskorvael.exilebounty.listener;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.ClaimRules;
import io.github.itskorvael.exilebounty.config.Messages;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a PvP kill into a bounty payout and, when the hunter carries a Writ
 * of Exile, into an exile. The victim still dies normally (the hunter keeps
 * the loot); the exile is applied at their respawn.
 */
public final class DeathListener implements Listener {

    private final ExileBountyPlugin plugin;

    public DeathListener(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) {
            return;
        }
        // Bounties are suspended while the target is in exile.
        if (plugin.exile().isExiled(victim.getUniqueId())) {
            return;
        }

        // A target can have one bounty per currency; a kill is judged against each of them.
        List<Bounty> bounties = plugin.bounties().activeFor(victim.getUniqueId());
        if (bounties.isEmpty()) {
            writOnly(killer, victim);
            return;
        }

        List<Bounty> eligible = new ArrayList<>();
        ClaimRules.Verdict firstDenial = null;
        ClaimRules.Verdict abuse = null;
        for (Bounty bounty : bounties) {
            ClaimRules.Verdict verdict = plugin.bounties().evaluate(bounty, killer, victim);
            if (verdict == ClaimRules.Verdict.OK) {
                eligible.add(bounty);
            } else {
                plugin.bounties().log().record(killer.getUniqueId(), victim.getUniqueId(), bounty.id(), "DENIED", verdict.name());
                if (ABUSE.contains(verdict) && abuse == null) {
                    abuse = verdict;
                }
                if (firstDenial == null) {
                    firstDenial = verdict;
                }
            }
        }
        if (abuse != null && plugin.settings().rules().notifyStaff()) {
            alertStaff(killer, victim, abuse);
        }
        if (firstDenial != null) {
            // e.g. the killer funded one of them: say why that one isn't paid (the others still are)
            plugin.messages().send(killer, denialKey(firstDenial), Messages.p("player", victim.getName()));
        }
        if (eligible.isEmpty()) {
            return;
        }

        // A writ turns the kill into an exile, which counts for every bounty that allows it.
        boolean wantsExile = plugin.writ().has(killer) && eligible.stream().anyMatch(b -> b.mode().allowsExile());
        boolean exiled = false;
        if (wantsExile) {
            // A captured player serves the longest of the server-wide sentence, the writ's minimum and what the bounties asked for.
            long sentence = Math.max(plugin.settings().exile().minSentenceMillis(), plugin.settings().writ().minSentenceMillis());
            for (Bounty bounty : eligible) {
                if (bounty.mode().allowsExile()) {
                    sentence = Math.max(sentence, bounty.sentenceMillis()); // the longest one any funder asked for
                }
            }
            exiled = plugin.exile().exile(victim.getUniqueId(), killer.getUniqueId(),
                    "Captured by " + killer.getName() + " for a bounty", true, sentence);
            if (exiled) {
                plugin.writ().consume(killer);
            }
        }

        // KILL and EITHER bounties pay on any kill; CAPTURE bounties only pay if the target was exiled.
        List<Bounty> payable = new ArrayList<>();
        boolean skippedCapture = false;
        for (Bounty bounty : eligible) {
            if (bounty.mode().paysOnPlainKill() || exiled) {
                payable.add(bounty);
            } else {
                skippedCapture = true;
            }
        }
        if (skippedCapture) {
            // CAPTURE bounty and no exile happened: the bounty is not burned, it stays for a proper capture.
            plugin.messages().send(killer, wantsExile ? "exile.no-world" : "bounty.needs-writ",
                    Messages.p("player", victim.getName()));
        }
        for (Bounty bounty : payable) {
            double paid = plugin.bounties().claim(bounty, killer);
            announce(killer, victim, bounty, paid, exiled && bounty.mode().allowsExile());
        }
        if (exiled) {
            plugin.messages().send(victim, "exile.exiled");
        }
    }

    /** With writ.require-bounty off, a writ exiles whoever it kills. */
    private void writOnly(Player killer, Player victim) {
        if (plugin.settings().writ().requireBounty() || !plugin.writ().has(killer)) {
            return;
        }
        if (plugin.exile().isImmune(victim.getUniqueId())) {
            return;
        }
        if (plugin.exile().exile(victim.getUniqueId(), killer.getUniqueId(),
                "Banished by " + killer.getName(), true)) {
            plugin.writ().consume(killer);
            plugin.messages().send(victim, "exile.exiled");
            plugin.messages().send(killer, "exile.exiled-sender", Messages.p("player", victim.getName()));
        }
    }

    private void announce(Player killer, Player victim, Bounty bounty, double paid, boolean exiled) {
        var messages = plugin.messages();
        String amount = plugin.format(bounty.currency(), paid);
        messages.send(killer, exiled ? "bounty.claimed-capture" : "bounty.claimed-kill",
                Messages.p("player", victim.getName()), Messages.p("amount", amount));

        var rules = plugin.settings().bounty();
        var money = plugin.economies().current();
        if (money != null && money.isNotable(bounty.currency(), paid, rules.announceThreshold(), rules.announceSupplyPercent())) {
            Bukkit.broadcast(messages.prefixed(exiled ? "bounty.claim-announce-capture" : "bounty.claim-announce",
                    Messages.p("killer", killer.getName()), Messages.p("player", victim.getName()),
                    Messages.p("amount", amount)));
        }
    }

    /** Refusals that suggest someone is farming bounties: staff online are told. */
    private static final java.util.Set<ClaimRules.Verdict> ABUSE = java.util.EnumSet.of(ClaimRules.Verdict.SAME_IP,
            ClaimRules.Verdict.FUNDER_IP, ClaimRules.Verdict.PAIR_LIMIT, ClaimRules.Verdict.TRADED_KILLS, ClaimRules.Verdict.RATE_LIMIT);

    private void alertStaff(Player killer, Player victim, ClaimRules.Verdict why) {
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("exilebounty.bounty.admin")) {
                plugin.messages().send(staff, "abuse.alert", Messages.p("hunter", killer.getName()), Messages.p("target", victim.getName()),
                        Messages.c("rule", plugin.messages().get("abuse.rule-" + why.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'))));
            }
        }
    }

    static String denialKey(ClaimRules.Verdict verdict) {
        return switch (verdict) {
            case SELF -> "bounty.denied-self";
            case TARGET_EXILED -> "bounty.denied-target-exiled";
            case TARGET_IMMUNE -> "bounty.denied-target-immune";
            case KILLER_EXILED -> "bounty.denied-killer-exiled";
            case CONTRIBUTOR -> "bounty.denied-contributor";
            case SAME_IP -> "bounty.denied-same-ip";
            case PAIR_COOLDOWN -> "bounty.denied-pair-cooldown";
            case PAIR_LIMIT -> "bounty.denied-pair-limit";
            case FUNDER_IP -> "bounty.denied-funder-ip";
            case TRADED_KILLS -> "bounty.denied-traded-kills";
            case RATE_LIMIT -> "bounty.denied-rate-limit";
            case LOW_PLAYTIME -> "bounty.denied-low-playtime";
            case OK -> throw new IllegalArgumentException("OK has no denial message");
        };
    }
}
