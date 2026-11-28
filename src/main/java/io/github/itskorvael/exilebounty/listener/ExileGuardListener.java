package io.github.itskorvael.exilebounty.listener;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.Locale;
import java.util.UUID;

/**
 * Keeps exiles in the exile world: no teleporting out (other plugins, ender
 * pearls into other worlds, /tp commands), no escape commands, and every
 * respawn lands back in exile no matter where their bed or anchor is.
 */
public final class ExileGuardListener implements Listener {

    static final String BYPASS = "exilebounty.bypass";

    private final ExileBountyPlugin plugin;

    public ExileGuardListener(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (!plugin.exile().isExiled(id) || plugin.exile().isOwnTeleport(id) || player.hasPermission(BYPASS)) {
            return;
        }
        var exileWorld = plugin.exile().exileWorld();
        var destination = event.getTo().getWorld();
        if (exileWorld != null && destination != null && !destination.equals(exileWorld)) {
            event.setCancelled(true);
            plugin.messages().send(player, "exile.teleport-blocked");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!plugin.exile().isExiled(player.getUniqueId()) || player.hasPermission(BYPASS)) {
            return;
        }
        String message = event.getMessage();
        int end = message.indexOf(' ');
        String label = (end < 0 ? message.substring(1) : message.substring(1, end)).toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1); // essentials:home -> home
        }
        if (plugin.settings().exile().blockedCommands().contains(label)) {
            event.setCancelled(true);
            plugin.messages().send(player, "exile.command-blocked");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!plugin.exile().isExiled(player.getUniqueId()) || plugin.exile().exileWorld() == null) {
            return;
        }
        event.setRespawnLocation(plugin.exile().consumeArrival(player.getUniqueId(), player.getLocation()));
    }
}
