package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.github.itskorvael.exilebounty.config.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/** Choose which currency the bounty is in: the ones you hold. */
public final class CurrencyPickerMenu extends Menu {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16};

    private final UUID target;

    public CurrencyPickerMenu(ExileBountyPlugin plugin, Player viewer, UUID target) {
        super(plugin, viewer, 3, plugin.messages().get("menu.currency-title", Messages.p("player", ExileBountyPlugin.nameOf(target))));
        this.target = target;
    }

    @Override
    protected void render() {
        Messages messages = plugin.messages();
        var money = plugin.economies().current();
        List<String> held = money == null ? List.of() : money.held(viewer);

        set(4, Icons.head(Bukkit.getOfflinePlayer(target), messages.get("menu.head-name", Messages.p("player", ExileBountyPlugin.nameOf(target)),
                Messages.c("flags", Lines.flags(plugin, target))), List.of()));
        if (held.isEmpty()) {
            set(13, Icons.item(Material.BARRIER, messages.get("menu.currency-empty-name"), messages.getList("menu.currency-empty-lore")));
        }
        for (int i = 0; i < SLOTS.length && i < held.size(); i++) {
            String currency = held.get(i);
            var existing = plugin.bounties().activeFor(target, currency);
            set(SLOTS[i], Icons.item(Icons.forCurrency(currency), messages.get("menu.currency-name", Messages.p("name", money.displayName(currency))),
                    messages.getList("menu.currency-lore", Messages.p("held", plugin.format(currency, money.balance(viewer, currency))),
                            Messages.p("existing", existing.map(b -> plugin.format(currency, b.total())).orElse("-")))),
                    click -> new AmountMenu(plugin, viewer, target, currency).open());
        }
        set(22, Icons.item(Material.BARRIER, messages.get("menu.back")), click -> new BountyHubMenu(plugin, viewer).open());
    }
}
