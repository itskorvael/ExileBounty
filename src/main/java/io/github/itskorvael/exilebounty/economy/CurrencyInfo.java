package io.github.itskorvael.exilebounty.economy;

/** A currency a bounty can be placed in. {@code symbol} may be empty for a single-currency economy. */
public record CurrencyInfo(String id, String name, String symbol) {
}
