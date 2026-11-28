package io.github.itskorvael.exilebounty.bounty;

import io.github.itskorvael.exilebounty.bounty.ClaimRules.Attempt;
import io.github.itskorvael.exilebounty.bounty.ClaimRules.Limits;
import io.github.itskorvael.exilebounty.bounty.ClaimRules.Verdict;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaimRulesTest {

    private static final long HOUR = 3_600_000L;
    private static final Limits LIMITS = new Limits(12 * HOUR, 60, true, true);

    private final UUID killer = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final long now = 1_000_000_000_000L;

    private Attempt attempt(Set<UUID> contributors, boolean sameIp, long playtime, long lastClaim,
                            boolean targetExiled, boolean targetImmune, boolean killerExiled) {
        return new Attempt(killer, target, contributors, sameIp, playtime, lastClaim, now,
                targetExiled, targetImmune, killerExiled);
    }

    private Attempt clean() {
        return attempt(Set.of(UUID.randomUUID()), false, 600, 0, false, false, false);
    }

    @Test
    void cleanClaimIsAllowed() {
        assertEquals(Verdict.OK, ClaimRules.evaluate(LIMITS, clean()));
    }

    @Test
    void selfClaimIsRejected() {
        Attempt self = new Attempt(killer, killer, Set.of(), false, 600, 0, now, false, false, false);
        assertEquals(Verdict.SELF, ClaimRules.evaluate(LIMITS, self));
    }

    @Test
    void bountiesAreSuspendedWhileTheTargetIsExiled() {
        assertEquals(Verdict.TARGET_EXILED,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 600, 0, true, false, false)));
    }

    @Test
    void recentlyReleasedTargetsAreImmune() {
        assertEquals(Verdict.TARGET_IMMUNE,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 600, 0, false, true, false)));
    }

    @Test
    void exilesCannotCollectBounties() {
        assertEquals(Verdict.KILLER_EXILED,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 600, 0, false, false, true)));
    }

    @Test
    void fundersCannotClaimTheirOwnBounty() {
        assertEquals(Verdict.CONTRIBUTOR,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(killer), false, 600, 0, false, false, false)));
    }

    @Test
    void contributorRuleCanBeDisabled() {
        Limits relaxed = new Limits(12 * HOUR, 60, false, true);
        assertEquals(Verdict.OK,
                ClaimRules.evaluate(relaxed, attempt(Set.of(killer), false, 600, 0, false, false, false)));
    }

    @Test
    void sharedConnectionIsRejected() {
        assertEquals(Verdict.SAME_IP,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), true, 600, 0, false, false, false)));
    }

    @Test
    void pairCooldownBlocksRepeatClaims() {
        long recent = now - 2 * HOUR;
        assertEquals(Verdict.PAIR_COOLDOWN,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 600, recent, false, false, false)));
        long old = now - 13 * HOUR;
        assertEquals(Verdict.OK,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 600, old, false, false, false)));
    }

    @Test
    void freshAccountsCannotBeFarmed() {
        assertEquals(Verdict.LOW_PLAYTIME,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 59, 0, false, false, false)));
        assertEquals(Verdict.OK,
                ClaimRules.evaluate(LIMITS, attempt(Set.of(), false, 60, 0, false, false, false)));
    }

    // ── the newer anti-abuse checks ────────────────────────────────────────

    private static final Limits STRICT = new Limits(12 * HOUR, 60, true, true, 3, true, true, 6);

    private Attempt withHistory(int pairClaims, boolean funderIp, boolean traded, int perHour) {
        return new Attempt(killer, target, Set.of(UUID.randomUUID()), false, 600, 0, now, false, false, false,
                pairClaims, funderIp, traded, perHour);
    }

    @Test
    void theNewChecksAreOffWithTheOldConstructor() {
        assertEquals(Verdict.OK, ClaimRules.evaluate(LIMITS, withHistory(50, true, true, 50)));
    }

    @Test
    void aHunterMayCollectOnTheSameTargetOnlySoOften() {
        assertEquals(Verdict.OK, ClaimRules.evaluate(STRICT, withHistory(2, false, false, 0)));
        assertEquals(Verdict.PAIR_LIMIT, ClaimRules.evaluate(STRICT, withHistory(3, false, false, 0)));
    }

    @Test
    void aHunterOnTheSameConnectionAsAFunderIsRefused() {
        assertEquals(Verdict.FUNDER_IP, ClaimRules.evaluate(STRICT, withHistory(0, true, false, 0)));
    }

    @Test
    void twoPlayersCollectingOnEachOtherAreRefused() {
        assertEquals(Verdict.TRADED_KILLS, ClaimRules.evaluate(STRICT, withHistory(0, false, true, 0)));
    }

    @Test
    void aHunterIsPaidOnlyAFewTimesAnHour() {
        assertEquals(Verdict.OK, ClaimRules.evaluate(STRICT, withHistory(0, false, false, 5)));
        assertEquals(Verdict.RATE_LIMIT, ClaimRules.evaluate(STRICT, withHistory(0, false, false, 6)));
    }

    @Test
    void theOlderChecksStillComeFirst() {
        Attempt both = new Attempt(killer, target, Set.of(killer), false, 600, 0, now, false, false, false, 9, true, true, 9);
        assertEquals(Verdict.CONTRIBUTOR, ClaimRules.evaluate(STRICT, both));
    }
}
