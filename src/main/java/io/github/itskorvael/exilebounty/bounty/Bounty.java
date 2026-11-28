package io.github.itskorvael.exilebounty.bounty;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One pooled bounty on one target, in one currency. All funders' contributions are tracked for refunds. */
public final class Bounty {

    private final long id;
    private final UUID target;
    private final String currency;
    private final BountyMode mode;
    private final long createdAt;
    private final long expiresAt;
    private final long sentenceMillis;
    private final Map<UUID, Double> contributions = new LinkedHashMap<>();
    private final java.util.Set<UUID> anonymous = new java.util.HashSet<>();
    private BountyStatus status = BountyStatus.ACTIVE;
    private @Nullable UUID claimedBy;

    public Bounty(long id, UUID target, String currency, BountyMode mode, long createdAt, long expiresAt) {
        this(id, target, currency, mode, createdAt, expiresAt, 0);
    }

    /** {@code sentenceMillis} is how long the first funder asked a captured target to serve; 0 means the server's minimum. */
    public Bounty(long id, UUID target, String currency, BountyMode mode, long createdAt, long expiresAt, long sentenceMillis) {
        this.id = id;
        this.sentenceMillis = Math.max(0, sentenceMillis);
        this.target = target;
        this.currency = currency;
        this.mode = mode;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public long id() {
        return id;
    }

    public UUID target() {
        return target;
    }

    /** The currency this bounty is paid in (an id the money backend understands). */
    public String currency() {
        return currency;
    }

    public BountyMode mode() {
        return mode;
    }

    public long createdAt() {
        return createdAt;
    }

    public long expiresAt() {
        return expiresAt;
    }

    /** The sentence the first funder asked for when a writ exiles the target for this bounty, or 0 for the server's minimum. */
    public long sentenceMillis() {
        return sentenceMillis;
    }

    public BountyStatus status() {
        return status;
    }

    public void status(BountyStatus status) {
        this.status = status;
    }

    public @Nullable UUID claimedBy() {
        return claimedBy;
    }

    public void claimedBy(UUID claimedBy) {
        this.claimedBy = claimedBy;
    }

    public Map<UUID, Double> contributions() {
        return Collections.unmodifiableMap(contributions);
    }

    public double contribution(UUID funder) {
        return contributions.getOrDefault(funder, 0.0);
    }

    public void addContribution(UUID funder, double amount) {
        contributions.merge(funder, amount, Double::sum);
    }

    public void removeContribution(UUID funder) {
        contributions.remove(funder);
        anonymous.remove(funder);
    }

    /** True if this funder asked to stay unnamed. */
    public boolean isAnonymous(UUID funder) {
        return anonymous.contains(funder);
    }

    public void markAnonymous(UUID funder) {
        anonymous.add(funder);
    }

    /** Contributions of funders who gave their name. */
    public Map<UUID, Double> namedContributions() {
        Map<UUID, Double> named = new LinkedHashMap<>(contributions);
        named.keySet().removeAll(anonymous);
        return named;
    }

    /** How many funders stayed unnamed. */
    public int anonymousCount() {
        return (int) contributions.keySet().stream().filter(anonymous::contains).count();
    }

    /** What the unnamed funders put in together. */
    public double anonymousTotal() {
        double sum = 0;
        for (UUID funder : anonymous) {
            sum += contributions.getOrDefault(funder, 0.0);
        }
        return sum;
    }

    public double total() {
        double sum = 0;
        for (double amount : contributions.values()) {
            sum += amount;
        }
        return sum;
    }

    public boolean isFundedBy(UUID player) {
        return contributions.containsKey(player);
    }
}
