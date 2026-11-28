package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.config.Messages;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** The front page: active bounties, the ones you funded, and placing a new one. */
public final class BountyHubMenu extends Menu {

    public BountyHubMenu(ExileBountyPlugin plugin, Player viewer) {
        super(plugin, viewer, 3, plugin.messages().get("menu.hub-title"));
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        Set<UUID> targets = new HashSet<>();
        int mine = 0;
        for (Bounty bounty : plugin.bounties().active()) {
            targets.add(bounty.target());
            if (bounty.isFundedBy(viewer.getUniqueId())) {
                mine++;
            }
        }

        set(11, Icons.item(Material.IRON_SWORD, messages.get("menu.hub-active-name"),
                messages.getList("menu.hub-active-lore", Messages.p("targets", targets.size()),
                        Messages.p("bounties", plugin.bounties().active().size()))),
                click -> new ActiveBountiesMenu(plugin, viewer, 0).open());
        set(13, Icons.item(Material.NETHER_STAR, messages.get("menu.hub-place-name"), messages.getList("menu.hub-place-lore")),
                click -> {
                    if (!viewer.hasPermission("exilebounty.bounty.place")) {
                        messages.send(viewer, "menu.no-place-permission");
                    } else {
                        PlayerPickerMenu.online(plugin, viewer, 0).open();
                    }
                });
        set(15, Icons.item(Material.BOOK, messages.get("menu.hub-mine-name"),
                messages.getList("menu.hub-mine-lore", Messages.p("count", mine))),
                click -> new MyBountiesMenu(plugin, viewer, 0).open());
    }
}
