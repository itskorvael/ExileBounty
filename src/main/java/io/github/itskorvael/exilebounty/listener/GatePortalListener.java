package io.github.itskorvael.exilebounty.listener;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.economy.Money;
import io.github.itskorvael.exilebounty.exile.ExileRecord;
import io.github.itskorvael.exilebounty.gate.Gate;
import io.github.itskorvael.exilebounty.gate.GateRole;
import io.github.itskorvael.exilebounty.util.TimeFormat;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What happens when someone walks into a lit portal.
 *
 * <ul>
 *   <li>An <b>entry</b> portal (outside the exile world) is a one-way trip into
 *       the exile world, open to everybody. It puts you at the spawn point of the
 *       landing portal it is linked to.</li>
 *   <li>An <b>exit</b> portal (inside the exile world) is a one-way trip out. It
 *       is the only thing that frees an exile, and an ordinary way out for
 *       everyone else.</li>
 *   <li>The <b>landing</b> end of a pair is only where you arrive: it never sends
 *       anyone anywhere.</li>
 *   <li>Any other portal does nothing for an exile: the event is cancelled, so a
 *       hand-lit nether portal can't be used to escape.</li>
 * </ul>
 */
public final class GatePortalListener implements Listener {

    private static final long MESSAGE_COOLDOWN_MS = 1500L;

    private final ExileBountyPlugin plugin;
    private final Map<UUID, Long> lastDenied = new HashMap<>();
    private boolean warnedAboutToll;

    public GatePortalListener(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPortal(PlayerPortalEvent event) {
        Player player = event.getPlayer();
        World exile = plugin.exile().exileWorld();
        Gate gate = plugin.gates().at(event.getFrom(), exile == null ? null : exile.getName());

        if (gate == null) {
            if (plugin.exile().isExiled(player.getUniqueId()) && !player.hasPermission(ExileGuardListener.BYPASS)) {
                event.setCancelled(true);
                deny(player, "exile.portal-blocked", null);
            }
            return;
        }

        // We do the teleport ourselves; vanilla must not also try to link the portal.
        event.setCancelled(true);

        World exileWorld = plugin.exile().exileWorld();
        if (exileWorld == null) {
            deny(player, "exile.no-world", gate);
            return;
        }
        if (gate.role(exileWorld.getName()) == GateRole.LANDING) {
            deny(player, "gate.landing-only", gate);
            return;
        }
        switch (gate.type()) {
            case ENTRY -> useEntry(player, gate, exileWorld);
            case EXIT -> useExit(player, gate);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastDenied.remove(event.getPlayer().getUniqueId());
    }

    // ── entry ──────────────────────────────────────────────────────────────

    /** Overworld -> exile world, for anyone. Linked: the landing portal's spawn. Unlinked: the global arrival point. */
    private void useEntry(Player player, Gate gate, World exileWorld) {
        Location target = plugin.gates().targetOf(gate);
        if (target == null) {
            target = plugin.exile().globalArrival();
        }
        if (!target.getWorld().equals(exileWorld)) {
            plugin.getLogger().warning("Entry gate " + gate.name() + " is linked to a spawn outside the exile world ("
                    + target.getWorld().getName() + "); refusing to send anyone through it.");
            deny(player, "gate.misconfigured", gate);
            return;
        }
        plugin.exile().teleport(player, target);
    }

    // ── exit ───────────────────────────────────────────────────────────────

    /** Exile world -> out. Frees an exile (sentence and toll permitting); ordinary travel for everyone else. */
    private void useExit(Player player, Gate gate) {
        var exile = plugin.exile();
        UUID id = player.getUniqueId();

        Location target = plugin.gates().targetOf(gate);
        if (target == null) {
            target = Bukkit.getWorlds().get(0).getSpawnLocation(); // unlinked exit: the main world's spawn
        }

        ExileRecord record = exile.record(id);
        if (record == null) {
            if (!plugin.settings().gates().exitAllowNonExiled()) {
                deny(player, "gate.exit-denied", gate);
                return;
            }
            exile.teleport(player, target);
            return;
        }

        exile.tick();
        record = exile.record(id);
        long remaining = record == null ? 0 : record.remainingSentence();
        if (remaining > 0) {
            deny(player, "gate.exit-sentence", gate, Messages.p("remaining", TimeFormat.format(remaining)));
            return;
        }

        double toll = plugin.settings().gates().exitToll();
        if (toll > 0) {
            Money money = plugin.economies().current();
            String currency = plugin.tollCurrency();
            if (currency == null) {
                if (!warnedAboutToll) {
                    warnedAboutToll = true;
                    plugin.getLogger().warning("gates.exit.toll is set but no currency could be worked out for it; "
                            + "set gates.exit.toll-currency. Exits are free until you do.");
                }
            } else if (money == null || !money.charge(player, currency, toll)) {
                deny(player, "gate.exit-toll", gate, Messages.p("toll", plugin.format(currency, toll)));
                return;
            }
        }

        exile.release(id, "gate:" + gate.name());
        exile.teleport(player, target);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.2f);
        plugin.messages().send(player, "gate.exit-ok");
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private void deny(Player player, String messageKey, Gate gate, TagResolver... resolvers) {
        long now = System.currentTimeMillis();
        Long last = lastDenied.get(player.getUniqueId());
        if (last == null || now - last >= MESSAGE_COOLDOWN_MS) {
            lastDenied.put(player.getUniqueId(), now);
            plugin.messages().send(player, messageKey, resolvers);
        }
        if (gate != null) {
            pushBack(player, gate);
        }
    }

    /** Shoves the player out of the portal sheet, away from the side they're on. */
    private static void pushBack(Player player, Gate gate) {
        double offset = gate.axis() == Axis.X
                ? player.getZ() - gate.centerZ()
                : player.getX() - gate.centerX();
        double side = offset >= 0 ? 1 : -1;
        Vector away = gate.axis() == Axis.X ? new Vector(0, 0.25, side * 0.7) : new Vector(side * 0.7, 0.25, 0);
        player.setVelocity(away);
    }
}
