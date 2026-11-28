package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.config.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One player's bounties: the head on top, and one item per currency below it. Click a bounty to add to it. */
public final class TargetMenu extends Menu {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
    private static final int FUNDERS_SHOWN = 5;

    private final UUID target;

    public TargetMenu(ExileBountyPlugin plugin, Player viewer, UUID target) {
        super(plugin, viewer, 4, plugin.messages().get("menu.detail-title", Messages.p("player", ExileBountyPlugin.nameOf(target))));
        this.target = target;
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        List<Bounty> bounties = plugin.bounties().activeFor(target);
        boolean canPlace = viewer.hasPermission("exilebounty.bounty.place");

        set(4, Icons.head(Bukkit.getOfflinePlayer(target),
                messages.get("menu.head-name", Messages.p("player", ExileBountyPlugin.nameOf(target)),
                        Messages.c("flags", Lines.flags(plugin, target))),
                messages.getList("menu.detail-head-lore", Messages.p("count", bounties.size()))));

        if (bounties.isEmpty()) {
            set(13, Icons.item(Material.BARRIER, messages.get("menu.detail-gone-name"), messages.getList("menu.detail-gone-lore")));
        }
        for (int i = 0; i < SLOTS.length && i < bounties.size(); i++) {
            Bounty bounty = bounties.get(i);
            set(SLOTS[i], bountyItem(bounty, canPlace), click -> {
                if (!canPlace) {
                    messages.send(viewer, "menu.no-place-permission");
                } else {
                    new AmountMenu(plugin, viewer, target, bounty.currency()).open();
                }
            });
        }

        var money = plugin.economies().current();
        if (canPlace && money != null && money.multiCurrency()) {
            set(30, Icons.item(Material.NETHER_STAR, messages.get("menu.detail-other-name"), messages.getList("menu.detail-other-lore")),
                    click -> new CurrencyPickerMenu(plugin, viewer, target).open());
        }
        set(31, Icons.item(Material.BARRIER, messages.get("menu.back")), click -> new ActiveBountiesMenu(plugin, viewer, 0).open());
    }

    private ItemStack bountyItem(Bounty bounty, boolean canPlace) {
        Messages messages = plugin.messages();
        List<Component> lore = new ArrayList<>();
        lore.add(messages.get("menu.mode-" + Lines.modeName(bounty.mode())));
        if (bounty.mode().allowsExile()) {
            lore.add(messages.get("menu.detail-sentence", Messages.p("sentence", io.github.itskorvael.exilebounty.util.TimeFormat.format(
                    Math.max(bounty.sentenceMillis(), plugin.bounties().minSentenceMillis())))));
        }
        lore.add(Component.empty());
        lore.add(messages.get("menu.detail-funders", Messages.p("count", bounty.contributions().size())));
        var named = bounty.namedContributions();
        named.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(FUNDERS_SHOWN)
                .forEach(e -> lore.add(messages.get("menu.detail-funder", Messages.p("funder", ExileBountyPlugin.nameOf(e.getKey())),
                        Messages.p("amount", plugin.format(bounty.currency(), e.getValue())))));
        if (named.size() > FUNDERS_SHOWN) {
            lore.add(messages.get("menu.active-more", Messages.p("count", named.size() - FUNDERS_SHOWN)));
        }
        if (bounty.anonymousCount() > 0) {
            lore.add(messages.get("menu.detail-anonymous", Messages.p("count", bounty.anonymousCount()),
                    Messages.p("amount", plugin.format(bounty.currency(), bounty.anonymousTotal()))));
        }
        lore.add(Component.empty());
        lore.add(messages.get("menu.detail-expires", Messages.p("expires", Lines.expires(bounty))));
        if (canPlace) {
            lore.add(messages.get("menu.detail-add"));
        }
        return Icons.item(Lines.modeIcon(bounty.mode()),
                messages.get("menu.detail-bounty-name", Messages.p("pool", plugin.format(bounty.currency(), bounty.total())),
                        Messages.p("mode", Lines.modeName(bounty.mode()))), lore);
    }
}
