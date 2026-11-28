package io.github.itskorvael.exilebounty.economy;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Vault (or VaultUnlocked) economy, reached by reflection so the plugin has
 * no compile-time or hard runtime dependency on it.
 */
public final class VaultEconomy implements Economy {

    private final Object provider;
    private final Method balance;
    private final Method has;
    private final Method withdraw;
    private final Method deposit;
    private final Method format;
    private final Method success;

    private VaultEconomy(Object provider, Class<?> type) throws ReflectiveOperationException {
        this.provider = provider;
        this.balance = type.getMethod("getBalance", OfflinePlayer.class);
        this.has = type.getMethod("has", OfflinePlayer.class, double.class);
        this.withdraw = type.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
        this.deposit = type.getMethod("depositPlayer", OfflinePlayer.class, double.class);
        this.format = type.getMethod("format", double.class);
        Class<?> response = Class.forName("net.milkbowl.vault.economy.EconomyResponse", true,
                type.getClassLoader());
        this.success = response.getMethod("transactionSuccess");
    }

    /** The registered Vault economy, or null if Vault or an economy plugin is missing. */
    @SuppressWarnings("unchecked")
    public static @Nullable VaultEconomy tryCreate() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return null;
        }
        try {
            Class<?> type = Class.forName("net.milkbowl.vault.economy.Economy", true,
                    VaultEconomy.class.getClassLoader());
            RegisteredServiceProvider<?> registration =
                    Bukkit.getServicesManager().getRegistration((Class<Object>) type);
            if (registration == null) {
                return null;
            }
            return new VaultEconomy(registration.getProvider(), type);
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    @Override
    public String name() {
        return "vault";
    }

    @Override
    public String format(double amount) {
        Object formatted = invoke(format, provider, amount);
        return formatted == null ? String.format(Locale.ROOT, "%.2f", amount) : formatted.toString();
    }

    @Override
    public double roundDown(double amount) {
        return Math.floor(amount * 100 + 1e-9) / 100.0;
    }

    @Override
    public double roundUp(double amount) {
        return Math.ceil(amount * 100 - 1e-9) / 100.0;
    }

    @Override
    public double balance(Player player) {
        Object value = invoke(balance, provider, player);
        return value instanceof Number number ? number.doubleValue() : 0;
    }

    @Override
    public boolean has(Player player, double amount) {
        return Boolean.TRUE.equals(invoke(has, provider, player, amount));
    }

    @Override
    public boolean withdraw(Player player, double amount) {
        Object response = invoke(withdraw, provider, player, amount);
        return response != null && Boolean.TRUE.equals(invoke(success, response));
    }

    @Override
    public boolean deposit(OfflinePlayer player, double amount) {
        Object response = invoke(deposit, provider, player, amount);
        return response != null && Boolean.TRUE.equals(invoke(success, response));
    }

    private static @Nullable Object invoke(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (IllegalAccessException | InvocationTargetException e) {
            return null;
        }
    }
}
