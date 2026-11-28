package io.github.itskorvael.exilebounty.economy;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * What ExileBounty needs from whatever holds the money. Every bounty is in one currency, so every call says which.
 *
 * <p>With GeoEconomy there are many currencies and the money really moves between wallets (an open bounty's pool sits
 * in an escrow account). With Vault or an item there is just one currency, and money is taken from the funder when a
 * bounty is placed and paid out when it ends.
 *
 * <p>Amounts are in major units (50.0 is fifty of the currency).
 */
public interface Money {

    String name();

    /** True if players can choose between several currencies. */
    boolean multiCurrency();

    List<CurrencyInfo> currencies();

    /** The only currency, for single-currency economies; null when there are several. */
    @Nullable String onlyCurrency();

    /** Turns what a player typed (a name or a symbol) into a currency id. */
    Optional<String> resolve(String input);

    /** Currencies this player currently holds some of. */
    List<String> held(Player player);

    String displayName(String currency);

    /** Human-readable amount, e.g. {@code 12.50 GLD}. */
    String format(String currency, double amount);

    /** Rounds a payout down to something this currency can represent. */
    double roundDown(String currency, double amount);

    /** Rounds a charge (fees) up to something this currency can represent. */
    double roundUp(String currency, double amount);

    /** How much of the currency the player has. */
    double balance(Player player, String currency);

    /** True if the player has {@code amount} of the currency. */
    boolean has(Player player, String currency, double amount);

    /**
     * Takes {@code amount + fee} from the player in one step: {@code amount} is held in trust for the bounty and
     * {@code fee} is paid away (burned, or paid into the currency's bank). False, and nothing taken, if they can't afford both.
     */
    boolean escrow(Player player, String currency, double amount, double fee);

    /**
     * Pays held money out to a player (a payout or a refund). False when it can't be done right now (an item economy and
     * the player is offline); the caller then keeps it as a credit and delivers it later.
     */
    boolean release(OfflinePlayer to, String currency, double amount);

    /** Disposes of held money that is not returned to anyone (the cancel penalty). */
    void forfeit(String currency, double amount);

    /** Takes a one-off charge that is not held for anything (a portal toll). False, and nothing taken, if they can't pay. */
    boolean charge(Player player, String currency, double amount);

    /**
     * True if an amount is big enough to announce to the server. A single-currency economy compares with {@code threshold};
     * with many currencies a flat number means nothing, so the amount is compared with {@code supplyPercent} of the supply.
     */
    boolean isNotable(String currency, double amount, double threshold, double supplyPercent);
}
