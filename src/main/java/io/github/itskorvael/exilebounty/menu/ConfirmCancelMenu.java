package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.bounty.BountyService;
import io.github.itskorvael.exilebounty.config.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Cancelling costs a penalty, so it asks first and says exactly how much you get back. */
public final class ConfirmCancelMenu extends Menu {

    private final long bountyId;

    public ConfirmCancelMenu(ExileBountyPlugin plugin, Player viewer, long bountyId) {
        super(plugin, viewer, 3, plugin.messages().get("menu.confirm-title"));
        this.bountyId = bountyId;
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        Bounty bounty = plugin.bounties().byId(bountyId).orElse(null);
        var money = plugin.economies().current();
        if (bounty == null || money == null || !bounty.isFundedBy(viewer.getUniqueId())) {
            set(13, Icons.item(Material.BARRIER, messages.get("menu.confirm-gone")), click -> new MyBountiesMenu(plugin, viewer, 0).open());
            return;
        }
        String currency = bounty.currency();
        double yours = bounty.contribution(viewer.getUniqueId());
        double refund = money.roundDown(currency, yours * (1 - plugin.settings().bounty().cancelPenaltyPercent() / 100.0));

        set(13, Icons.head(Bukkit.getOfflinePlayer(bounty.target()),
                messages.get("menu.head-name", Messages.p("player", ExileBountyPlugin.nameOf(bounty.target())),
                        Messages.c("flags", Lines.flags(plugin, bounty.target()))),
                messages.getList("menu.confirm-info", Messages.p("yours", plugin.format(currency, yours)),
                        Messages.p("refund", plugin.format(currency, refund)),
                        Messages.p("penalty", plugin.format(currency, yours - refund)))));
        set(11, Icons.item(Material.LIME_STAINED_GLASS_PANE, messages.get("menu.confirm-yes"),
                messages.getList("menu.confirm-yes-lore", Messages.p("refund", plugin.format(currency, refund)))), click -> {
            BountyService.Cancellation result = plugin.bounties().cancel(viewer, bountyId);
            if (result.cancelled()) {
                messages.send(viewer, "bounty.cancel-ok", Messages.p("id", bountyId),
                        Messages.p("refund", plugin.format(currency, result.refund())),
                        Messages.p("penalty", plugin.format(currency, result.penalty())));
            } else {
                messages.send(viewer, "bounty.cancel-none", Messages.p("id", bountyId));
            }
            new MyBountiesMenu(plugin, viewer, 0).open();
        });
        set(15, Icons.item(Material.RED_STAINED_GLASS_PANE, messages.get("menu.confirm-no")), click -> new MyBountiesMenu(plugin, viewer, 0).open());
    }
}
