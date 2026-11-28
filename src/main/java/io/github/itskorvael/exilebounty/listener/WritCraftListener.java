package io.github.itskorvael.exilebounty.listener;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

/**
 * Guards the writ recipe. A writ is a piece of paper, so without this a
 * finished writ would also work as one of the recipe's paper ingredients;
 * and crafting can be switched off per player with {@code exilebounty.writ.craft}.
 */
public final class WritCraftListener implements Listener {

    private final ExileBountyPlugin plugin;

    public WritCraftListener(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent event) {
        Recipe recipe = event.getRecipe();
        if (!(recipe instanceof CraftingRecipe crafting) || !crafting.getKey().equals(plugin.writ().recipeKey())) {
            return;
        }
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (ingredient != null && plugin.writ().isWrit(ingredient)) {
                event.getInventory().setResult(null);
                return;
            }
        }
        for (HumanEntity viewer : event.getViewers()) {
            if (!viewer.hasPermission("exilebounty.writ.craft")) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }
}
