package io.github.itskorvael.exilebounty.listener;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.config.Messages;
import io.github.itskorvael.exilebounty.menu.Menu;
import io.github.itskorvael.geoeconomy.event.CurrencyDeletedEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.List;

/**
 * Staff removed a GeoEconomy currency. The money held in trust for bounties in it is gone with it, so those bounties are
 * closed (nobody can be paid or refunded), and the people who funded them are told. Only registered when GeoEconomy is installed.
 */
public final class CurrencyRemovalListener implements Listener {

    private final ExileBountyPlugin plugin;

    public CurrencyRemovalListener(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onCurrencyDeleted(CurrencyDeletedEvent event) {
        List<Bounty> closed = plugin.bounties().dropCurrency(event.id());
        for (Bounty bounty : closed) {
            for (var funder : bounty.contributions().keySet()) {
                Player online = Bukkit.getPlayer(funder);
                if (online != null) {
                    plugin.messages().send(online, "bounty.currency-removed", Messages.p("player", ExileBountyPlugin.nameOf(bounty.target())),
                            Messages.p("currency", event.name()));
                }
            }
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                online.closeInventory(); // it may be showing a bounty that no longer exists
            }
        }
        if (!closed.isEmpty()) {
            plugin.getLogger().info(closed.size() + " bounty(ies) in the removed currency " + event.name() + " were closed.");
        }
    }
}
