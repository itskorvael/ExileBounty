package io.github.itskorvael.exilebounty.menu;

import io.github.itskorvael.exilebounty.ExileBountyPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Lets a menu ask for something to be typed. The player's screen closes, they type one line in chat, and that line (which nobody
 * else sees) goes to the menu instead of the chat. It is dropped after {@link #SECONDS}, if they type {@code cancel} or a command,
 * or if they leave. Only one question is open per player: asking again replaces the earlier one.
 */
public final class Prompts implements Listener {

    private static final int SECONDS = 30;

    private record Pending(Consumer<String> answer, Runnable otherwise, long expiresAt) {
    }

    private final ExileBountyPlugin plugin;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    public Prompts(ExileBountyPlugin plugin) {
        this.plugin = plugin;
    }

    /** Closes the player's screen and waits for their next line. {@code otherwise} runs if they cancel or it times out. */
    public void ask(Player player, Consumer<String> answer, Runnable otherwise) {
        player.closeInventory();
        pending.put(player.getUniqueId(), new Pending(answer, otherwise, System.currentTimeMillis() + SECONDS * 1000L));
    }

    public boolean waiting(Player player) {
        return pending.containsKey(player.getUniqueId());
    }

    /** Gives the player's typed line to the open question, on the server thread. Returns true if there was one to answer. */
    public boolean answer(Player player, String line) {
        Pending question = pending.remove(player.getUniqueId());
        if (question == null) {
            return false;
        }
        if (System.currentTimeMillis() > question.expiresAt()) {
            plugin.messages().send(player, "menu.type-expired");
            question.otherwise().run();
            return true;
        }
        String text = line.trim();
        if (text.equalsIgnoreCase("cancel")) {
            plugin.messages().send(player, "menu.type-cancelled");
            question.otherwise().run();
            return true;
        }
        question.answer().accept(text);
        return true;
    }

    /**
     * An amount typed by a player: {@code 12}, {@code 1,250.5}. Returns -1 if it is not a usable amount (not a number, not finite,
     * or not above zero). The caller rounds it to what the currency can hold.
     */
    public static double amount(String typed) {
        String text = typed.trim().toLowerCase(Locale.ROOT).replace(",", "").replace(" ", "");
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) && value > 0 ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ── events ─────────────────────────────────────────────────────────────

    /** Takes the line before it reaches anyone else's chat. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!pending.containsKey(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String line = PlainTextComponentSerializer.plainText().serialize(event.message());
        Bukkit.getScheduler().runTask(plugin, () -> answer(player, line));
    }

    /** Typing a command instead of an answer drops the question. */
    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }
}
