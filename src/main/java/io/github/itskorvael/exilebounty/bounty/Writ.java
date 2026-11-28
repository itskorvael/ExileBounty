package io.github.itskorvael.exilebounty.bounty;

import io.github.itskorvael.exilebounty.config.Settings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.function.Supplier;

/**
 * The Writ of Exile: the item a hunter must be carrying when they kill a
 * target for the kill to turn into an exile. Marked with persistent data so
 * renamed or re-lored copies of the paper still don't count.
 */
public final class Writ {

    private final NamespacedKey key;
    private final NamespacedKey recipeKey;
    private final Supplier<Settings> settings;

    public Writ(Plugin plugin, Supplier<Settings> settings) {
        this.key = new NamespacedKey(plugin, "writ_of_exile");
        this.recipeKey = new NamespacedKey(plugin, "writ_of_exile");
        this.settings = settings;
    }

    /** Key of the crafting recipe (also what the recipe book unlocks). */
    public NamespacedKey recipeKey() {
        return recipeKey;
    }

    /**
     * (Re)registers the crafting recipe from the current config, or just
     * removes it if {@code writ.recipe.enabled} is off. Safe to call repeatedly.
     */
    public void registerRecipe() {
        Bukkit.removeRecipe(recipeKey);
        Settings.Recipe config = settings.get().writ().recipe();
        if (!config.enabled()) {
            return;
        }
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, create(1));
        recipe.shape(config.shape().toArray(String[]::new));
        config.ingredients().forEach(recipe::setIngredient);
        recipe.setCategory(CraftingBookCategory.MISC);
        Bukkit.addRecipe(recipe);
    }

    public void unregisterRecipe() {
        Bukkit.removeRecipe(recipeKey);
    }

    public ItemStack create(int amount) {
        ItemStack item = new ItemStack(settings.get().writ().material(), Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Writ of Exile", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Carry this when you kill a wanted player", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("to banish them to the Nether instead.", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Consumed on use.", NamedTextColor.DARK_GRAY)
                        .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isWrit(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    public boolean has(Player player) {
        return slotOf(player.getInventory()) >= 0;
    }

    /** Removes one writ from the player's inventory. */
    public boolean consume(Player player) {
        PlayerInventory inventory = player.getInventory();
        int slot = slotOf(inventory);
        if (slot < 0) {
            return false;
        }
        ItemStack stack = inventory.getItem(slot);
        if (stack == null) {
            return false;
        }
        if (stack.getAmount() <= 1) {
            inventory.setItem(slot, null);
        } else {
            stack.setAmount(stack.getAmount() - 1);
        }
        return true;
    }

    private int slotOf(PlayerInventory inventory) {
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length; slot++) {
            if (isWrit(contents[slot])) {
                return slot;
            }
        }
        return -1;
    }
}
