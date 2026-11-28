package io.github.itskorvael.exilebounty.listener;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.config.Messages;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * On join: hand over money that arrived while the player was offline, and
 * pull an exile who isn't in the exile world (exiled offline, or moved by
 * staff since) back into it.
 */
public final class SessionListener implements Listener {

    private final ExileBountyPlugin plugin;

    public SessionListener(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    /** Counts the last stretch against an exile's sentence and saves it: the clock stops while they are away. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.exile().isExiled(event.getPlayer().getUniqueId())) {
            plugin.exile().tick();
            plugin.exile().saveSentences();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.bounties().log().seen(player.getUniqueId(), player.getAddress() == null ? null : player.getAddress().getAddress());

        if (plugin.settings().writ().recipe().enabled()) {
            player.discoverRecipe(plugin.writ().recipeKey()); // shows up in their recipe book
        }

        plugin.bounties().deliverCredits(player).forEach((currency, amount) ->
                plugin.messages().send(player, "bounty.credits-delivered", Messages.p("amount", plugin.format(currency, amount))));

        var exile = plugin.exile();
        if (exile.isExiled(player.getUniqueId())) {
            // One tick later: teleporting from inside the join event is unreliable.
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || exile.exileWorld() == null || exile.isInExileWorld(player)
                        || player.hasPermission(ExileGuardListener.BYPASS)) {
                    return;
                }
                exile.teleport(player, exile.consumeArrival(player.getUniqueId(), player.getLocation()));
                plugin.messages().send(player, "exile.exiled");
            });
        }
    }
}
