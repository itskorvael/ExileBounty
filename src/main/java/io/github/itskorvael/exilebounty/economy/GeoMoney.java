package io.github.itskorvael.exilebounty.economy;

import io.github.itskorvael.geoeconomy.GeoEconomyPlugin;
import io.github.itskorvael.geoeconomy.ledger.Currency;
import io.github.itskorvael.geoeconomy.ledger.Ledger;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * GeoEconomy used directly, so a bounty can be in any of its currencies.
 *
 * <p>An open bounty's money sits in an escrow account inside GeoEconomy: it is the funders' money, held in trust, and it
 * still counts toward the currency's supply, so nothing is created or destroyed while a bounty is open. Fees and
 * penalties are paid into the currency's bank, which grows its issuer's treasury. GeoEconomy amounts are whole
 * hundredths ("minor units"); this class converts to and from the major units the rest of ExileBounty uses.
 *
 * <p>This class is only ever loaded when GeoEconomy is installed.
 */
public final class GeoMoney implements Money {

    private final GeoEconomyPlugin geo;
    private final Ledger ledger;
    private final UUID escrow;

    public GeoMoney(Plugin geoEconomy) {
        this.geo = (GeoEconomyPlugin) geoEconomy;
        this.ledger = geo.ledger();
        this.escrow = Ledger.escrowAccount("exilebounty");
        ledger.registerSystemAccount(escrow, "exilebounty");
    }

    /** Money held in trust for open bounties, per currency, in minor units (used to check the books balance). */
    public long escrowed(String currency) {
        return ledger.balance(escrow, currency);
    }

    private static long minor(double major) {
        return Math.round(major * 100.0);
    }

    @Override
    public String name() {
        return "GeoEconomy";
    }

    @Override
    public boolean multiCurrency() {
        return true;
    }

    @Override
    public List<CurrencyInfo> currencies() {
        return ledger.currencies().stream().map(c -> new CurrencyInfo(c.id(), c.name(), c.symbol())).toList();
    }

    @Override
    public @Nullable String onlyCurrency() {
        return null;
    }

    @Override
    public Optional<String> resolve(String input) {
        return ledger.resolve(input);
    }

    @Override
    public List<String> held(Player player) {
        return List.copyOf(ledger.balances(player.getUniqueId()).keySet());
    }

    @Override
    public String displayName(String currency) {
        return geo.nameOf(currency);
    }

    @Override
    public String format(String currency, double amount) {
        return geo.format(currency, minor(amount));
    }

    @Override
    public double roundDown(String currency, double amount) {
        return Math.floor(amount * 100.0 + 1e-9) / 100.0;
    }

    @Override
    public double roundUp(String currency, double amount) {
        return Math.ceil(amount * 100.0 - 1e-9) / 100.0;
    }

    @Override
    public double balance(Player player, String currency) {
        return ledger.balance(player.getUniqueId(), currency) / 100.0;
    }

    @Override
    public boolean has(Player player, String currency, double amount) {
        return ledger.balance(player.getUniqueId(), currency) >= minor(amount);
    }

    @Override
    public boolean escrow(Player player, String currency, double amount, double fee) {
        return ledger.escrow(player.getUniqueId(), escrow, currency, minor(amount), minor(fee), "bounty placement fee")
                == Ledger.TransferResult.OK;
    }

    @Override
    public boolean release(OfflinePlayer to, String currency, double amount) {
        return ledger.transfer(escrow, to.getUniqueId(), currency, minor(amount)) == Ledger.TransferResult.OK;
    }

    @Override
    public void forfeit(String currency, double amount) {
        if (minor(amount) > 0) {
            ledger.payIntoBank("bounty cancel penalty", escrow, currency, minor(amount));
        }
    }

    @Override
    public boolean charge(Player player, String currency, double amount) {
        return ledger.payIntoBank("exit portal toll", player.getUniqueId(), currency, minor(amount)) == Ledger.BankResult.OK;
    }

    @Override
    public boolean isNotable(String currency, double amount, double threshold, double supplyPercent) {
        if (supplyPercent < 0) {
            return false;
        }
        Currency c = ledger.currency(currency).orElse(null);
        return c != null && minor(amount) >= Math.max(1, (long) (c.supply() * supplyPercent / 100.0));
    }
}
