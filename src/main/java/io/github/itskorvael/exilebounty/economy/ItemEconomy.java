package io.github.itskorvael.exilebounty.economy;

import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Locale;

/** Pays in a stack of items (default: diamonds). Needs no economy plugin. */
public final class ItemEconomy implements Economy {

    private final Material material;

    public ItemEconomy(Material material) {
        this.material = material;
    }

    @Override
    public String name() {
        return "item:" + material.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public String format(double amount) {
        String pretty = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return (long) amount + " " + pretty;
    }

    @Override
    public double roundDown(double amount) {
        return Math.floor(amount + 1e-9);
    }

    @Override
    public double roundUp(double amount) {
        return Math.ceil(amount - 1e-9);
    }

    @Override
    public double balance(Player player) {
        return count(player.getInventory());
    }

    @Override
    public boolean has(Player player, double amount) {
        return count(player.getInventory()) >= (long) amount;
    }

    @Override
    public boolean withdraw(Player player, double amount) {
        long needed = (long) amount;
        PlayerInventory inventory = player.getInventory();
        if (count(inventory) < needed) {
            return false;
        }
        while (needed > 0) {
            int chunk = (int) Math.min(needed, material.getMaxStackSize());
            var leftover = inventory.removeItem(new ItemStack(material, chunk));
            int notRemoved = leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
            needed -= chunk - notRemoved;
            if (notRemoved > 0) {
                return false; // can't happen after the count check; bail rather than loop
            }
        }
        return true;
    }

    @Override
    public boolean deposit(OfflinePlayer target, double amount) {
        Player player = target.getPlayer();
        if (player == null) {
            return false;
        }
        long remaining = (long) amount;
        while (remaining > 0) {
            int chunk = (int) Math.min(remaining, material.getMaxStackSize());
            var overflow = player.getInventory().addItem(new ItemStack(material, chunk));
            for (ItemStack leftover : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
            remaining -= chunk;
        }
        return true;
    }

    private long count(PlayerInventory inventory) {
        long total = 0;
        for (ItemStack stack : inventory.getStorageContents()) {
            if (stack != null && stack.getType() == material && !stack.hasItemMeta()) {
                total += stack.getAmount();
            }
        }
        return total;
    }
}
