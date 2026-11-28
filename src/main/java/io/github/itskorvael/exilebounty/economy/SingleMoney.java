package io.github.itskorvael.exilebounty.economy;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/** Vault or an item, presented as a {@link Money} with exactly one currency. */
public final class SingleMoney implements Money {

    private final Economy economy;
    private final String id;

    public SingleMoney(Economy economy, String id) {
        this.economy = economy;
        this.id = id;
    }

    @Override
    public String name() {
        return economy.name();
    }

    @Override
    public boolean multiCurrency() {
        return false;
    }

    @Override
    public List<CurrencyInfo> currencies() {
        return List.of(new CurrencyInfo(id, economy.name(), ""));
    }

    @Override
    public @Nullable String onlyCurrency() {
        return id;
    }

    @Override
    public Optional<String> resolve(String input) {
        return input.equalsIgnoreCase(id) || input.equalsIgnoreCase(economy.name()) ? Optional.of(id) : Optional.empty();
    }

    @Override
    public List<String> held(Player player) {
        return List.of(id);
    }

    @Override
    public String displayName(String currency) {
        return economy.name();
    }

    @Override
    public String format(String currency, double amount) {
        return economy.format(amount);
    }

    @Override
    public double roundDown(String currency, double amount) {
        return economy.roundDown(amount);
    }

    @Override
    public double roundUp(String currency, double amount) {
        return economy.roundUp(amount);
    }

    @Override
    public double balance(Player player, String currency) {
        return economy.balance(player);
    }

    @Override
    public boolean has(Player player, String currency, double amount) {
        return economy.has(player, amount);
    }

    @Override
    public boolean escrow(Player player, String currency, double amount, double fee) {
        double cost = amount + fee;
        return economy.has(player, cost) && economy.withdraw(player, cost);
    }

    @Override
    public boolean release(OfflinePlayer to, String currency, double amount) {
        return economy.deposit(to, amount);
    }

    @Override
    public void forfeit(String currency, double amount) {
        // The money left the economy when it was escrowed, so there is nothing more to do.
    }

    @Override
    public boolean charge(Player player, String currency, double amount) {
        return economy.has(player, amount) && economy.withdraw(player, amount);
    }

    @Override
    public boolean isNotable(String currency, double amount, double threshold, double supplyPercent) {
        return threshold >= 0 && amount >= threshold;
    }
}
