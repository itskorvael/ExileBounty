package io.github.itskorvael.exilebounty.bounty;

import java.util.Set;
import java.util.UUID;

/**
 * The anti-abuse checks run before a bounty is paid. Pure logic over plain
 * values so it can be unit-tested without a server.
 */
public final class ClaimRules {

    public enum Verdict {
        OK,
        SELF,
        TARGET_EXILED,
        TARGET_IMMUNE,
        KILLER_EXILED,
        CONTRIBUTOR,
        SAME_IP,
        PAIR_COOLDOWN,
        PAIR_LIMIT,
        FUNDER_IP,
        TRADED_KILLS,
        RATE_LIMIT,
        LOW_PLAYTIME
    }

    /** Thresholds from {@code rules.*} in the config. */
    public record Limits(long pairCooldownMillis, long minTargetPlaytimeMinutes,
                         boolean blockContributors, boolean blockSameIp,
                         int maxPairClaims, boolean blockFunderIp, boolean blockTradedKills, int maxClaimsPerHour) {
        /** Without the newer checks. */
        public Limits(long pairCooldownMillis, long minTargetPlaytimeMinutes, boolean blockContributors, boolean blockSameIp) {
            this(pairCooldownMillis, minTargetPlaytimeMinutes, blockContributors, blockSameIp, 0, false, false, 0);
        }
    }

    /** Everything known about one attempted claim. */
    public record Attempt(UUID killer, UUID target, Set<UUID> contributors, boolean sameIp,
                          long targetPlaytimeMinutes, long lastPairClaimAt, long now,
                          boolean targetExiled, boolean targetImmune, boolean killerExiled,
                          int pairClaimsInWindow, boolean funderSharesIp, boolean targetClaimedOnKillerRecently, int killerClaimsLastHour) {
        /** Without the newer facts. */
        public Attempt(UUID killer, UUID target, Set<UUID> contributors, boolean sameIp, long targetPlaytimeMinutes,
                       long lastPairClaimAt, long now, boolean targetExiled, boolean targetImmune, boolean killerExiled) {
            this(killer, target, contributors, sameIp, targetPlaytimeMinutes, lastPairClaimAt, now, targetExiled,
                    targetImmune, killerExiled, 0, false, false, 0);
        }
    }

    private ClaimRules() {
    }

    public static Verdict evaluate(Limits limits, Attempt a) {
        if (a.killer().equals(a.target())) {
            return Verdict.SELF;
        }
        if (a.targetExiled()) {
            return Verdict.TARGET_EXILED;
        }
        if (a.targetImmune()) {
            return Verdict.TARGET_IMMUNE;
        }
        if (a.killerExiled()) {
            return Verdict.KILLER_EXILED;
        }
        if (limits.blockContributors() && a.contributors().contains(a.killer())) {
            return Verdict.CONTRIBUTOR;
        }
        if (limits.blockSameIp() && a.sameIp()) {
            return Verdict.SAME_IP;
        }
        if (limits.blockFunderIp() && a.funderSharesIp()) {
            return Verdict.FUNDER_IP;
        }
        if (a.lastPairClaimAt() > 0 && a.now() - a.lastPairClaimAt() < limits.pairCooldownMillis()) {
            return Verdict.PAIR_COOLDOWN;
        }
        if (limits.maxPairClaims() > 0 && a.pairClaimsInWindow() >= limits.maxPairClaims()) {
            return Verdict.PAIR_LIMIT;
        }
        if (limits.blockTradedKills() && a.targetClaimedOnKillerRecently()) {
            return Verdict.TRADED_KILLS;
        }
        if (limits.maxClaimsPerHour() > 0 && a.killerClaimsLastHour() >= limits.maxClaimsPerHour()) {
            return Verdict.RATE_LIMIT;
        }
        if (a.targetPlaytimeMinutes() < limits.minTargetPlaytimeMinutes()) {
            return Verdict.LOW_PLAYTIME;
        }
        return Verdict.OK;
    }
}
