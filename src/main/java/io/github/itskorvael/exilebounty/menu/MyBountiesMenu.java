package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.config.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** The bounties you have put money into. Click one to cancel your share (after a confirmation). */
public final class MyBountiesMenu extends Menu {

    private static final int PER_PAGE = 45;

    private final int page;

    public MyBountiesMenu(ExileBountyPlugin plugin, Player viewer, int page) {
        super(plugin, viewer, 6, plugin.messages().get("menu.mine-title"));
        this.page = page;
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        List<Bounty> mine = plugin.bounties().ranked().stream().filter(b -> b.isFundedBy(viewer.getUniqueId())).toList();
        int start = page * PER_PAGE;

        if (mine.isEmpty()) {
            set(22, Icons.item(Material.BARRIER, messages.get("menu.mine-empty-name"), messages.getList("menu.mine-empty-lore")));
        }
        for (int i = 0; i < PER_PAGE && start + i < mine.size(); i++) {
            Bounty bounty = mine.get(start + i);
            set(i, Icons.head(Bukkit.getOfflinePlayer(bounty.target()),
                    messages.get("menu.head-name", Messages.p("player", ExileBountyPlugin.nameOf(bounty.target())),
                            Messages.c("flags", Lines.flags(plugin, bounty.target()))),
                    messages.getList("menu.mine-lore",
                            Messages.p("yours", plugin.format(bounty.currency(), bounty.contribution(viewer.getUniqueId()))),
                            Messages.p("pool", plugin.format(bounty.currency(), bounty.total())),
                            Messages.p("mode", Lines.modeName(bounty.mode())), Messages.p("expires", Lines.expires(bounty)))),
                    click -> new ConfirmCancelMenu(plugin, viewer, bounty.id()).open());
        }
        if (page > 0) {
            set(45, Icons.item(Material.ARROW, messages.get("menu.prev")), click -> new MyBountiesMenu(plugin, viewer, page - 1).open());
        }
        set(49, Icons.item(Material.BARRIER, messages.get("menu.back")), click -> new BountyHubMenu(plugin, viewer).open());
        if (start + PER_PAGE < mine.size()) {
            set(53, Icons.item(Material.ARROW, messages.get("menu.next")), click -> new MyBountiesMenu(plugin, viewer, page + 1).open());
        }
    }
}
