package io.github.itskorvael.exilebounty.bounty;

/**
 * The placement fee for a bounty, in percent of the amount. It starts from the base fee, then adds a surcharge for the
 * capture and either modes (they can exile someone), a surcharge for every hour of sentence above the shortest one, and the
 * anonymity surcharge. Never more than 100%.
 */
public final class Fees {

    private Fees() {
    }

    /**
     * @param baseFeePercent        the plain placement fee
     * @param captureExtraPercent   added when the mode can exile (capture, either)
     * @param perHourPercent        added for each hour of sentence beyond {@code minSentenceMillis}
     * @param anonymousExtraPercent added when the funder stays unnamed
     * @param sentenceMillis        the bounty's sentence, 0 for the shortest one
     */
    public static double percent(double baseFeePercent, double captureExtraPercent, double perHourPercent, double anonymousExtraPercent,
                                 BountyMode mode, long sentenceMillis, long minSentenceMillis, boolean anonymous) {
        double fee = baseFeePercent;
        if (mode.allowsExile()) {
            fee += captureExtraPercent;
            long above = Math.max(sentenceMillis, minSentenceMillis) - minSentenceMillis;
            fee += perHourPercent * (above / 3_600_000.0);
        }
        if (anonymous) {
            fee += anonymousExtraPercent;
        }
        return Math.min(100.0, Math.max(0.0, fee));
    }
}
