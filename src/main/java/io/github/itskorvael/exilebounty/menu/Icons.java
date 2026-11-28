package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/** Builds the items menus are made of. */
final class Icons {

    /** Each currency gets a stable icon from this set, picked from its id. */
    private static final Material[] CURRENCY_ICONS = {
            Material.GOLD_INGOT, Material.EMERALD, Material.DIAMOND, Material.IRON_INGOT, Material.COPPER_INGOT,
            Material.AMETHYST_SHARD, Material.LAPIS_LAZULI, Material.QUARTZ, Material.NETHERITE_INGOT,
            Material.REDSTONE, Material.PRISMARINE_CRYSTALS, Material.ECHO_SHARD
    };

    private Icons() {
    }

    static ItemStack item(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    static ItemStack item(Material material, Component name) {
        return item(material, name, List.of());
    }

    /** A player's head, showing their skin. Works for offline players too. */
    static ItemStack head(OfflinePlayer player, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        meta.setOwningPlayer(player);
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    static ItemStack filler(ExileBountyPlugin plugin) {
        return item(Material.GRAY_STAINED_GLASS_PANE, plugin.messages().get("menu.filler"));
    }

    static Material forCurrency(String id) {
        return CURRENCY_ICONS[Math.floorMod(id.hashCode(), CURRENCY_ICONS.length)];
    }
}
