package io.github.itskorvael.exilebounty.economy;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/** The currency bounties are placed and paid in. */
public interface Economy {

    String name();

    /** Human-readable amount, e.g. {@code 12 Diamond} or {@code $12.50}. */
    String format(double amount);

    /** Rounds a payout down to something this economy can represent. */
    double roundDown(double amount);

    /** Rounds a charge (fees) up to something this economy can represent. */
    double roundUp(double amount);

    /** How much the player has. */
    double balance(Player player);

    boolean has(Player player, double amount);

    /** Takes {@code amount} from the player; false (and nothing taken) if they can't afford it. */
    boolean withdraw(Player player, double amount);

    /**
     * Pays {@code amount} to the player. Returns false when it can't be done
     * right now (e.g. an item economy and the player is offline); the caller
     * then keeps the money as a credit and delivers it on their next join.
     */
    boolean deposit(OfflinePlayer player, double amount);
}
