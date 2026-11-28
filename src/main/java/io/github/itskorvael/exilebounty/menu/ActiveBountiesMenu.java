package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.bounty.Bounty;
import io.github.itskorvael.exilebounty.config.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every player with a price on their head, shown as their head. One head per target; its lore has a line for each bounty
 * (one per currency) on them. Most-wanted first. Click a head for the details.
 */
public final class ActiveBountiesMenu extends Menu {

    private static final int PER_PAGE = 45;
    private static final int MAX_LINES = 8;

    private final int page;

    public ActiveBountiesMenu(ExileBountyPlugin plugin, Player viewer, int page) {
        super(plugin, viewer, 6, title(plugin, page));
        this.page = page;
    }

    /** Active bounties grouped by target, most bounties first and then the newest. */
    static Map<UUID, List<Bounty>> byTarget(ExileBountyPlugin plugin) {
        Map<UUID, List<Bounty>> grouped = new LinkedHashMap<>();
        for (Bounty bounty : plugin.bounties().ranked()) {
            grouped.computeIfAbsent(bounty.target(), k -> new ArrayList<>()).add(bounty);
        }
        List<Map.Entry<UUID, List<Bounty>>> entries = new ArrayList<>(grouped.entrySet());
        entries.sort(Comparator.<Map.Entry<UUID, List<Bounty>>>comparingInt(e -> e.getValue().size()).reversed());
        Map<UUID, List<Bounty>> sorted = new LinkedHashMap<>();
        entries.forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return sorted;
    }

    private static Component title(ExileBountyPlugin plugin, int page) {
        int pages = Math.max(1, (byTarget(plugin).size() + PER_PAGE - 1) / PER_PAGE);
        return plugin.messages().get("menu.active-title", Messages.p("page", page + 1), Messages.p("pages", pages));
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        List<Map.Entry<UUID, List<Bounty>>> targets = new ArrayList<>(byTarget(plugin).entrySet());
        int start = page * PER_PAGE;

        if (targets.isEmpty()) {
            set(22, Icons.item(Material.BARRIER, messages.get("menu.active-empty-name"), messages.getList("menu.active-empty-lore")));
        }
        for (int i = 0; i < PER_PAGE && start + i < targets.size(); i++) {
            var entry = targets.get(start + i);
            UUID target = entry.getKey();
            set(i, targetHead(target, entry.getValue()), click -> new TargetMenu(plugin, viewer, target).open());
        }
        if (page > 0) {
            set(45, Icons.item(Material.ARROW, messages.get("menu.prev")), click -> new ActiveBountiesMenu(plugin, viewer, page - 1).open());
        }
        set(49, Icons.item(Material.BARRIER, messages.get("menu.back")), click -> new BountyHubMenu(plugin, viewer).open());
        if (start + PER_PAGE < targets.size()) {
            set(53, Icons.item(Material.ARROW, messages.get("menu.next")), click -> new ActiveBountiesMenu(plugin, viewer, page + 1).open());
        }
    }

    private ItemStack targetHead(UUID target, List<Bounty> bounties) {
        Messages messages = plugin.messages();
        List<Component> lore = new ArrayList<>();
        int shown = 0;
        for (Bounty bounty : bounties) {
            if (shown++ >= MAX_LINES) {
                lore.add(messages.get("menu.active-more", Messages.p("count", bounties.size() - MAX_LINES)));
                break;
            }
            lore.add(messages.get("menu.active-line", Messages.p("pool", plugin.format(bounty.currency(), bounty.total())),
                    Messages.p("mode", Lines.modeName(bounty.mode())), Messages.p("funders", bounty.contributions().size()),
                    Messages.p("expires", Lines.expires(bounty))));
            double yours = bounty.contribution(viewer.getUniqueId());
            if (yours > 0) {
                lore.add(messages.get("menu.active-yours", Messages.p("amount", plugin.format(bounty.currency(), yours))));
            }
        }
        lore.add(Component.empty());
        lore.add(messages.get("menu.click-details"));
        return Icons.head(org.bukkit.Bukkit.getOfflinePlayer(target),
                messages.get("menu.head-name", Messages.p("player", ExileBountyPlugin.nameOf(target)),
                        Messages.c("flags", Lines.flags(plugin, target))), lore);
    }
}
