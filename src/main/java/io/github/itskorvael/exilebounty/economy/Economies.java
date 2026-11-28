package io.github.itskorvael.exilebounty.economy;

import io.github.itskorvael.exilebounty.config.Settings;
import org.bukkit.Bukkit;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Picks the money backend according to {@code economy.provider}:
 * GEOECONOMY (many currencies), VAULT or ITEM (one currency each), or AUTO (the first of those that is available).
 * Resolved lazily, because other plugins' economies can register after this plugin has enabled.
 */
public final class Economies {

    private final Supplier<Settings> settings;
    private final Logger logger;
    private @Nullable Money geo;
    private @Nullable Money vault;
    private @Nullable Money item;
    private boolean geoFailed;

    public Economies(Supplier<Settings> settings, Logger logger) {
        this.settings = settings;
        this.logger = logger;
    }

    /** Drops cached backends so a config reload takes effect. */
    public void reset() {
        geo = null;
        vault = null;
        item = null;
        geoFailed = false;
    }

    /** The money backend to use now, or null if none is available. */
    public @Nullable Money current() {
        Settings.Economy config = settings.get().economy();
        switch (config.provider()) {
            case GEOECONOMY -> {
                return geo();
            }
            case VAULT -> {
                return vault();
            }
            case ITEM -> {
                return item(config);
            }
            default -> {
                Money found = geo();
                if (found == null) {
                    found = vault();
                }
                return found != null ? found : item(config);
            }
        }
    }

    private @Nullable Money geo() {
        if (geo == null && !geoFailed && Bukkit.getPluginManager().isPluginEnabled("GeoEconomy")) {
            try {
                geo = new GeoMoney(Bukkit.getPluginManager().getPlugin("GeoEconomy"));
            } catch (LinkageError | RuntimeException e) {
                geoFailed = true;
                logger.warning("GeoEconomy is installed but its API could not be used: " + e);
            }
        }
        return geo;
    }

    private @Nullable Money vault() {
        if (vault == null) {
            VaultEconomy economy = VaultEconomy.tryCreate();
            if (economy != null) {
                vault = new SingleMoney(economy, "vault");
            }
        }
        return vault;
    }

    private Money item(Settings.Economy config) {
        if (item == null) {
            item = new SingleMoney(new ItemEconomy(config.item()), "item");
        }
        return item;
    }
}
