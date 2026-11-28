package io.github.itskorvael.exilebounty.bounty;

import io.github.itskorvael.exilebounty.config.Settings;
import io.github.itskorvael.exilebounty.economy.Economies;
import io.github.itskorvael.exilebounty.economy.Money;
import io.github.itskorvael.exilebounty.exile.ExileService;
import io.github.itskorvael.exilebounty.storage.Storage;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Bounty lifecycle: place, pool, claim, cancel, expire. Every bounty is in one currency, and a target can have
 * one bounty per currency (funders in the same currency pool together). Funds are escrowed the moment a bounty is
 * placed, so a bounty can never turn out unpayable.
 */
public final class BountyService {

    public enum PlaceResult { OK, SELF, TOO_LOW, TOO_HIGH, NO_FUNDS, NO_ECONOMY, UNKNOWN_CURRENCY, ANONYMOUS_OFF, BAD_SENTENCE }

    /** Outcome of {@link #place}. {@code created} is false when the amount joined an existing pool. */
    public record Placement(PlaceResult result, @Nullable Bounty bounty, boolean created,
                            String currency, double amount, double fee, double cost) {
        static Placement failed(PlaceResult result, String currency) {
            return new Placement(result, null, false, currency, 0, 0, 0);
        }
    }

    public record Cancellation(boolean cancelled, double refund, double penalty) {
    }

    private final Storage storage;
    private final ExileService exile;
    private final Economies economies;
    private final Supplier<Settings> settings;

    private final Map<Long, Bounty> active = new LinkedHashMap<>();
    /** target -> currency -> that bounty */
    private final Map<UUID, Map<String, Bounty>> byTarget = new HashMap<>();
    /** player -> currency -> money owed to them that couldn't be delivered yet */
    private final Map<UUID, Map<String, Double>> credits = new HashMap<>();
    private final Map<String, Long> pairClaims = new HashMap<>();
    private final ClaimLog log;

    public BountyService(Storage storage, ExileService exile, Economies economies, Supplier<Settings> settings) {
        this.storage = storage;
        this.exile = exile;
        this.economies = economies;
        this.settings = settings;
        this.log = new ClaimLog(storage);
    }

    /** The record of attempted claims, and the connections players were seen on. */
    public ClaimLog log() {
        return log;
    }

    public void load() {
        active.clear();
        byTarget.clear();
        credits.clear();
        pairClaims.clear();

        for (Bounty bounty : storage.query("SELECT * FROM bounties WHERE status = 'ACTIVE'", rs -> new Bounty(
                rs.getLong("id"), UUID.fromString(rs.getString("target")), rs.getString("currency"),
                BountyMode.valueOf(rs.getString("mode")), rs.getLong("created_at"), rs.getLong("expires_at"),
                rs.getLong("sentence_ms")))) {
            active.put(bounty.id(), bounty);
            byTarget.computeIfAbsent(bounty.target(), k -> new LinkedHashMap<>()).put(bounty.currency(), bounty);
        }
        storage.query("SELECT bounty_id, funder, amount, anonymous FROM contributions", rs -> {
            Bounty bounty = active.get(rs.getLong(1));
            if (bounty != null) {
                UUID funder = UUID.fromString(rs.getString(2));
                bounty.addContribution(funder, rs.getDouble(3));
                if (rs.getInt(4) == 1) {
                    bounty.markAnonymous(funder);
                }
            }
            return null;
        });
        // A bounty whose contributions vanished (manual DB edit) has nothing to pay out.
        for (Bounty bounty : List.copyOf(active.values())) {
            if (bounty.contributions().isEmpty()) {
                drop(bounty, BountyStatus.CLOSED);
            }
        }
        storage.query("SELECT player, currency, amount FROM credits", rs -> {
            credits.computeIfAbsent(UUID.fromString(rs.getString(1)), k -> new LinkedHashMap<>())
                    .put(rs.getString(2), rs.getDouble(3));
            return null;
        });
        for (var entry : storage.query("SELECT killer, target, ts FROM pair_claims",
                rs -> Map.entry(rs.getString(1) + ":" + rs.getString(2), rs.getLong(3)))) {
            pairClaims.put(entry.getKey(), entry.getValue());
        }
    }

    // ── queries ────────────────────────────────────────────────────────────

    public Collection<Bounty> active() {
        return List.copyOf(active.values());
    }

    /** Active bounties, newest first (amounts in different currencies can't be ranked against each other). */
    public List<Bounty> ranked() {
        List<Bounty> list = new ArrayList<>(active.values());
        list.sort(Comparator.comparingLong(Bounty::id).reversed());
        return list;
    }

    /** Every active bounty on a target, one per currency. */
    public List<Bounty> activeFor(UUID target) {
        Map<String, Bounty> bounties = byTarget.get(target);
        return bounties == null ? List.of() : List.copyOf(bounties.values());
    }

    public Optional<Bounty> activeFor(UUID target, String currency) {
        Map<String, Bounty> bounties = byTarget.get(target);
        return bounties == null ? Optional.empty() : Optional.ofNullable(bounties.get(currency));
    }

    public Optional<Bounty> byId(long id) {
        return Optional.ofNullable(active.get(id));
    }

    /** Money owed to a player that couldn't be delivered yet, by currency. */
    public Map<String, Double> credits(UUID player) {
        return Map.copyOf(credits.getOrDefault(player, Map.of()));
    }

    // ── placing ────────────────────────────────────────────────────────────

    public Placement place(Player placer, OfflinePlayer target, double requested, String currency, @Nullable BountyMode mode) {
        return place(placer, target, requested, currency, mode, false);
    }

    /** As above; an {@code anonymous} funder is not named in menus or announcements and pays the extra anonymity fee. */
    public Placement place(Player placer, OfflinePlayer target, double requested, String currency, @Nullable BountyMode mode,
                           boolean anonymous) {
        return place(placer, target, requested, currency, mode, anonymous, 0);
    }

    /**
     * The placement fee, in percent, for adding to a bounty of this mode and sentence ({@code sentenceMillis} 0 = the shortest). A
     * capture or either bounty costs more because it can exile someone, and more again for every hour of sentence above the shortest.
     */
    public double feePercentFor(BountyMode mode, long sentenceMillis, boolean anonymous) {
        Settings.Bounty rules = settings.get().bounty();
        return Fees.percent(rules.feePercent(), rules.captureExtraFeePercent(), rules.sentenceFeePercentPerHour(),
                rules.anonymousEnabled() ? rules.anonymousExtraFeePercent() : 0, mode, sentenceMillis, minSentenceMillis(), anonymous);
    }

    /** The shortest sentence a bounty can ask for: what any writ capture serves anyway. */
    public long minSentenceMillis() {
        return settings.get().writ().minSentenceMillis();
    }

    /** The longest sentence a bounty can ask for (never below the minimum, whatever the config says). */
    public long maxSentenceMillis() {
        return Math.max(minSentenceMillis(), settings.get().bounty().maxSentenceMillis());
    }

    /**
     * As above; {@code sentenceMillis} is how long a captured target must serve before any exit gate lets them out, between
     * {@link #minSentenceMillis} and {@link #maxSentenceMillis}, or 0 for the minimum. Only the first funder of a bounty sets it,
     * and only for capture and either bounties (the others never exile anyone); it is ignored otherwise.
     */
    public Placement place(Player placer, OfflinePlayer target, double requested, String currency, @Nullable BountyMode mode,
                           boolean anonymous, long sentenceMillis) {
        Money money = economies.current();
        if (money == null) {
            return Placement.failed(PlaceResult.NO_ECONOMY, currency);
        }
        if (money.currencies().stream().noneMatch(c -> c.id().equals(currency))) {
            return Placement.failed(PlaceResult.UNKNOWN_CURRENCY, currency);
        }
        Settings.Bounty rules = settings.get().bounty();
        if (placer.getUniqueId().equals(target.getUniqueId())) {
            return Placement.failed(PlaceResult.SELF, currency);
        }
        double amount = money.roundDown(currency, requested);
        if (amount < rules.minAmount()) {
            return Placement.failed(PlaceResult.TOO_LOW, currency);
        }
        if (amount > rules.maxAmount()) {
            return Placement.failed(PlaceResult.TOO_HIGH, currency);
        }
        if (anonymous && !rules.anonymousEnabled()) {
            return Placement.failed(PlaceResult.ANONYMOUS_OFF, currency);
        }
        BountyMode starting = mode != null ? mode : rules.defaultMode();
        boolean startsNew = activeFor(target.getUniqueId(), currency).isEmpty();
        long sentence = 0;
        if (startsNew && starting.allowsExile() && sentenceMillis > 0) {
            if (sentenceMillis < minSentenceMillis() || sentenceMillis > maxSentenceMillis()) {
                return Placement.failed(PlaceResult.BAD_SENTENCE, currency);
            }
            sentence = sentenceMillis;
        }
        Bounty joining = activeFor(target.getUniqueId(), currency).orElse(null);
        // Joining a bounty costs what its own mode and sentence cost; a new one costs what the funder chose.
        double feePercent = joining != null ? feePercentFor(joining.mode(), joining.sentenceMillis(), anonymous)
                : feePercentFor(starting, sentence, anonymous);
        double fee = money.roundUp(currency, amount * feePercent / 100.0);
        double cost = amount + fee;
        if (!money.escrow(placer, currency, amount, fee)) {
            return new Placement(PlaceResult.NO_FUNDS, null, false, currency, amount, fee, cost);
        }

        UUID funder = placer.getUniqueId();
        Bounty bounty = activeFor(target.getUniqueId(), currency).orElse(null);
        boolean created = bounty == null;
        if (created) {
            long now = System.currentTimeMillis();
            BountyMode chosen = mode != null ? mode : rules.defaultMode();
            long id = storage.insert("INSERT INTO bounties(target, currency, mode, status, created_at, expires_at, sentence_ms) VALUES(?, ?, ?, 'ACTIVE', ?, ?, ?)",
                    target.getUniqueId().toString(), currency, chosen.name(), now, now + rules.expiryMillis(), sentence);
            bounty = new Bounty(id, target.getUniqueId(), currency, chosen, now, now + rules.expiryMillis(), sentence);
            active.put(id, bounty);
            byTarget.computeIfAbsent(target.getUniqueId(), k -> new LinkedHashMap<>()).put(currency, bounty);
        }
        bounty.addContribution(funder, amount);
        if (anonymous) {
            bounty.markAnonymous(funder);
        }
        persistContribution(bounty, funder);
        storage.audit("PLACE", funder.toString(), "bounty " + bounty.id() + " on " + target.getUniqueId()
                + " +" + amount + " " + currency + " fee " + fee + (anonymous ? " anonymous" : ""));
        return new Placement(PlaceResult.OK, bounty, created, currency, amount, fee, cost);
    }

    /** Withdraws the player's own contribution; the configured penalty is not returned. */
    public Cancellation cancel(Player funder, long id) {
        Bounty bounty = active.get(id);
        Money money = economies.current();
        if (bounty == null || money == null || !bounty.isFundedBy(funder.getUniqueId())) {
            return new Cancellation(false, 0, 0);
        }
        String currency = bounty.currency();
        double contributed = bounty.contribution(funder.getUniqueId());
        double refund = money.roundDown(currency, contributed * (1 - settings.get().bounty().cancelPenaltyPercent() / 100.0));
        double penalty = contributed - refund;
        bounty.removeContribution(funder.getUniqueId());
        storage.update("DELETE FROM contributions WHERE bounty_id = ? AND funder = ?", id, funder.getUniqueId().toString());
        payOut(funder.getUniqueId(), currency, refund);
        if (penalty > 0) {
            money.forfeit(currency, penalty);
        }
        storage.audit("CANCEL", funder.getUniqueId().toString(), "bounty " + id + " refund " + refund + " " + currency);
        if (bounty.contributions().isEmpty()) {
            drop(bounty, BountyStatus.CLOSED);
        }
        return new Cancellation(true, refund, penalty);
    }

    // ── claiming ───────────────────────────────────────────────────────────

    public ClaimRules.Verdict evaluate(Bounty bounty, Player killer, Player victim) {
        Settings.Rules rules = settings.get().rules();
        ClaimRules.Limits limits = new ClaimRules.Limits(rules.pairCooldownMillis(),
                rules.minTargetPlaytimeMinutes(), rules.blockContributorClaims(), rules.blockSameIpClaims(),
                rules.maxPairClaims(), rules.blockFunderIpClaims(), rules.blockTradedKills(), rules.maxClaimsPerHour());
        long ticks = victim.getStatistic(Statistic.PLAY_ONE_MINUTE);
        long now = System.currentTimeMillis();
        String killerAddress = killer.getAddress() == null ? log.addressOf(killer.getUniqueId()) : log.hash(killer.getAddress().getAddress());
        boolean funderIp = killerAddress != null && bounty.contributions().keySet().stream()
                .filter(funder -> !funder.equals(killer.getUniqueId()))
                .anyMatch(funder -> killerAddress.equals(log.addressOf(funder)));
        ClaimRules.Attempt attempt = new ClaimRules.Attempt(
                killer.getUniqueId(), victim.getUniqueId(), bounty.contributions().keySet(),
                sameAddress(killer, victim), ticks / 1200,
                pairClaims.getOrDefault(pairKey(killer.getUniqueId(), victim.getUniqueId()), 0L),
                now, exile.isExiled(victim.getUniqueId()),
                exile.isImmune(victim.getUniqueId()), exile.isExiled(killer.getUniqueId()),
                log.paid(killer.getUniqueId(), victim.getUniqueId(), now - rules.pairWindowMillis()),
                funderIp,
                log.paid(victim.getUniqueId(), killer.getUniqueId(), now - rules.tradedKillsMillis()) > 0,
                log.paidBy(killer.getUniqueId(), now - 3_600_000L));
        return ClaimRules.evaluate(limits, attempt);
    }

    /** Marks the bounty claimed and pays the whole pool to the hunter, in the bounty's currency. Returns the amount paid. */
    public double claim(Bounty bounty, Player killer) {
        double payout = bounty.total();
        drop(bounty, BountyStatus.CLAIMED);
        bounty.claimedBy(killer.getUniqueId());
        storage.update("UPDATE bounties SET claimed_by = ?, claimed_at = ? WHERE id = ?",
                killer.getUniqueId().toString(), System.currentTimeMillis(), bounty.id());

        String key = pairKey(killer.getUniqueId(), bounty.target());
        long now = System.currentTimeMillis();
        pairClaims.put(key, now);
        storage.update("INSERT OR REPLACE INTO pair_claims(killer, target, ts) VALUES(?, ?, ?)",
                killer.getUniqueId().toString(), bounty.target().toString(), now);

        payOut(killer.getUniqueId(), bounty.currency(), payout);
        log.record(killer.getUniqueId(), bounty.target(), bounty.id(), "PAID", payout + " " + bounty.currency());
        storage.audit("CLAIM", killer.getUniqueId().toString(), "bounty " + bounty.id() + " on "
                + bounty.target() + " paid " + payout + " " + bounty.currency());
        return payout;
    }

    // ── expiry / staff ─────────────────────────────────────────────────────

    /** Refunds and closes bounties past their expiry. Time stands still while the target is exiled. */
    public List<Bounty> expireDue() {
        long now = System.currentTimeMillis();
        List<Bounty> expired = new ArrayList<>();
        for (Bounty bounty : List.copyOf(active.values())) {
            if (bounty.expiresAt() <= now && !exile.isExiled(bounty.target())) {
                refundAll(bounty);
                drop(bounty, BountyStatus.CLOSED);
                storage.audit("EXPIRE", "system", "bounty " + bounty.id());
                expired.add(bounty);
            }
        }
        return expired;
    }

    /** Staff void: full refund of every contribution. */
    public boolean voidBounty(long id, String actor) {
        Bounty bounty = active.get(id);
        if (bounty == null) {
            return false;
        }
        refundAll(bounty);
        drop(bounty, BountyStatus.CLOSED);
        storage.audit("VOID", actor, "bounty " + id);
        return true;
    }

    private void refundAll(Bounty bounty) {
        for (Map.Entry<UUID, Double> entry : bounty.contributions().entrySet()) {
            payOut(entry.getKey(), bounty.currency(), entry.getValue());
        }
    }

    // ── credits (money owed to players who couldn't be paid right away) ────

    /** Delivers anything owed to a player who just joined or asked for it. Returns what was delivered, by currency. */
    public Map<String, Double> deliverCredits(Player player) {
        Map<String, Double> owed = credits.get(player.getUniqueId());
        Money money = economies.current();
        Map<String, Double> delivered = new LinkedHashMap<>();
        if (owed == null || money == null) {
            return delivered;
        }
        for (Map.Entry<String, Double> entry : Map.copyOf(owed).entrySet()) {
            String currency = entry.getKey().isEmpty() ? money.onlyCurrency() : entry.getKey();
            if (currency == null || entry.getValue() <= 0 || !money.release(player, currency, entry.getValue())) {
                continue;
            }
            owed.remove(entry.getKey());
            storage.update("DELETE FROM credits WHERE player = ? AND currency = ?", player.getUniqueId().toString(), entry.getKey());
            delivered.merge(currency, entry.getValue(), Double::sum);
        }
        if (owed.isEmpty()) {
            credits.remove(player.getUniqueId());
        }
        return delivered;
    }

    private void payOut(UUID player, String currency, double amount) {
        if (amount <= 0) {
            return;
        }
        Money money = economies.current();
        OfflinePlayer target = Bukkit.getOfflinePlayer(player);
        if (money != null && money.release(target, currency, amount)) {
            return;
        }
        double total = credits.computeIfAbsent(player, k -> new LinkedHashMap<>()).merge(currency, amount, Double::sum);
        storage.update("INSERT OR REPLACE INTO credits(player, currency, amount) VALUES(?, ?, ?)", player.toString(), currency, total);
    }

    /**
     * A currency was removed from the economy, taking the money held in trust for bounties with it. Those bounties can no
     * longer be paid or refunded, so they are closed, and so are credits that were waiting in it. Returns the closed bounties.
     */
    public List<Bounty> dropCurrency(String currency) {
        List<Bounty> dropped = new ArrayList<>();
        for (Bounty bounty : List.copyOf(active.values())) {
            if (bounty.currency().equals(currency)) {
                drop(bounty, BountyStatus.CLOSED);
                storage.audit("CURRENCY_REMOVED", "system", "bounty " + bounty.id() + " closed, " + bounty.total() + " " + currency + " no longer exists");
                dropped.add(bounty);
            }
        }
        credits.values().forEach(owed -> owed.remove(currency));
        credits.values().removeIf(Map::isEmpty);
        storage.update("DELETE FROM credits WHERE currency = ?", currency);
        return dropped;
    }

    // ── internals ──────────────────────────────────────────────────────────

    private void drop(Bounty bounty, BountyStatus status) {
        bounty.status(status);
        active.remove(bounty.id());
        Map<String, Bounty> bounties = byTarget.get(bounty.target());
        if (bounties != null) {
            bounties.remove(bounty.currency(), bounty);
            if (bounties.isEmpty()) {
                byTarget.remove(bounty.target());
            }
        }
        storage.update("UPDATE bounties SET status = ? WHERE id = ?", status.name(), bounty.id());
        if (status == BountyStatus.CLOSED) {
            storage.update("DELETE FROM contributions WHERE bounty_id = ?", bounty.id());
        }
    }

    private void persistContribution(Bounty bounty, UUID funder) {
        storage.update("""
                INSERT INTO contributions(bounty_id, funder, amount, anonymous) VALUES(?, ?, ?, ?)
                ON CONFLICT(bounty_id, funder) DO UPDATE SET amount = excluded.amount, anonymous = excluded.anonymous""",
                bounty.id(), funder.toString(), bounty.contribution(funder), bounty.isAnonymous(funder) ? 1 : 0);
    }

    private static String pairKey(UUID killer, UUID target) {
        return killer + ":" + target;
    }

    private static boolean sameAddress(Player a, Player b) {
        InetSocketAddress left = a.getAddress();
        InetSocketAddress right = b.getAddress();
        return left != null && right != null && left.getAddress().equals(right.getAddress());
    }
}
