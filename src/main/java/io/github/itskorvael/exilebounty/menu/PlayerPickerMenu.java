package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.config.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.List;

/** Choose who the bounty is for. Shows the heads of the candidates (online players by default). */
public final class PlayerPickerMenu extends Menu {

    private static final int PER_PAGE = 45;

    private final int page;
    private final List<OfflinePlayer> candidates;

    public PlayerPickerMenu(ExileBountyPlugin plugin, Player viewer, int page, List<? extends OfflinePlayer> candidates) {
        super(plugin, viewer, 6, plugin.messages().get("menu.picker-title"));
        this.page = page;
        this.candidates = candidates.stream().filter(p -> !p.getUniqueId().equals(viewer.getUniqueId()))
                .sorted(Comparator.comparing(p -> String.valueOf(p.getName()).toLowerCase())).map(p -> (OfflinePlayer) p).toList();
    }

    /** The players online right now. */
    public static PlayerPickerMenu online(ExileBountyPlugin plugin, Player viewer, int page) {
        return new PlayerPickerMenu(plugin, viewer, page, List.copyOf(Bukkit.getOnlinePlayers()));
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        int start = page * PER_PAGE;
        if (candidates.isEmpty()) {
            set(22, Icons.item(Material.BARRIER, messages.get("menu.picker-empty-name"), messages.getList("menu.picker-empty-lore")));
        }
        for (int i = 0; i < PER_PAGE && start + i < candidates.size(); i++) {
            OfflinePlayer target = candidates.get(start + i);
            var existing = plugin.bounties().activeFor(target.getUniqueId());
            set(i, Icons.head(target, messages.get("menu.head-name", Messages.p("player", String.valueOf(target.getName())),
                            Messages.c("flags", Lines.flags(plugin, target.getUniqueId()))),
                    messages.getList("menu.picker-lore", Messages.p("count", existing.size()))), click -> {
                var money = plugin.economies().current();
                if (money == null) {
                    messages.send(viewer, "generic.no-economy");
                } else if (money.multiCurrency()) {
                    new CurrencyPickerMenu(plugin, viewer, target.getUniqueId()).open();
                } else {
                    new AmountMenu(plugin, viewer, target.getUniqueId(), money.onlyCurrency()).open();
                }
            });
        }
        if (page > 0) {
            set(45, Icons.item(Material.ARROW, messages.get("menu.prev")), click -> new PlayerPickerMenu(plugin, viewer, page - 1, candidates).open());
        }
        set(49, Icons.item(Material.BARRIER, messages.get("menu.back")), click -> new BountyHubMenu(plugin, viewer).open());
        if (start + PER_PAGE < candidates.size()) {
            set(53, Icons.item(Material.ARROW, messages.get("menu.next")), click -> new PlayerPickerMenu(plugin, viewer, page + 1, candidates).open());
        }
    }
}
