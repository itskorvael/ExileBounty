package io.github.itskorvael.exilebounty.config;

import io.github.itskorvael.exilebounty.bounty.BountyMode;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable snapshot of {@code config.yml}. Invalid values fall back to their
 * defaults and add a line to the warnings list (shown by {@code /exile reload}).
 */
public record Settings(
        Economy economy,
        Bounty bounty,
        Rules rules,
        Writ writ,
        Exile exile,
        Gates gates,
        Menu menu,
        Backups backups) {

    /** Automatic copies of the database: how often, and how many to keep. */
    public record Backups(boolean enabled, int intervalHours, int keep) {
    }

    public enum Provider { AUTO, GEOECONOMY, VAULT, ITEM }

    public record Economy(Provider provider, Material item) {
    }

    /**
     * {@code announceThreshold} (single-currency economies) and {@code announceSupplyPercent} (GeoEconomy) say when a
     * bounty is big enough to announce. {@code defaultCurrency} is used when a player doesn't name one.
     */
    public record Bounty(double minAmount, double maxAmount, double feePercent, double cancelPenaltyPercent,
                         long expiryMillis, BountyMode defaultMode, double announceThreshold,
                         double announceSupplyPercent, String defaultCurrency,
                         boolean anonymousEnabled, double anonymousExtraFeePercent, long maxSentenceMillis,
                         double captureExtraFeePercent, double sentenceFeePercentPerHour) {

        /** The placement fee for a bounty, in percent: the extra fee is added when the funder stays unnamed. */
        public double feeFor(boolean anonymous) {
            return feePercent + (anonymous && anonymousEnabled ? anonymousExtraFeePercent : 0);
        }
    }

    /**
     * The anti-abuse rules. Besides the first four: a hunter may be paid at most {@code maxPairClaims} times on one target within
     * {@code pairWindowMillis}; a hunter who shares a connection with a funder is refused ({@code blockFunderIpClaims}); two players
     * who collect on each other within {@code tradedKillsMillis} are refused ({@code blockTradedKills}); and a hunter is paid at most
     * {@code maxClaimsPerHour} times an hour. Staff online are told of refusals for these reasons ({@code notifyStaff}).
     */
    public record Rules(long pairCooldownMillis, long minTargetPlaytimeMinutes,
                        boolean blockContributorClaims, boolean blockSameIpClaims,
                        int maxPairClaims, long pairWindowMillis, boolean blockFunderIpClaims,
                        boolean blockTradedKills, long tradedKillsMillis, int maxClaimsPerHour, boolean notifyStaff) {
    }

    public record Writ(Material material, boolean requireBounty, long minSentenceMillis, Recipe recipe) {
    }

    /** The crafting recipe for a Writ of Exile. {@code shape} rows use the letters keyed in {@code ingredients}. */
    public record Recipe(boolean enabled, List<String> shape, Map<Character, Material> ingredients) {
    }

    public record Exile(String world, long minSentenceMillis, long releaseImmunityMillis,
                        Set<String> blockedCommands) {
    }

    public record Gates(boolean exitAllowNonExiled, double exitToll, String exitTollCurrency,
                        boolean particles, int particleRange) {
    }

    /** The bounty menu's amount buttons spend these percentages of what the player holds (1-99, up to three). */
    public record Menu(List<Integer> amountPercents) {
    }

    private static final long HOUR = 3_600_000L;
    private static final long MINUTE = 60_000L;
    private static final long DAY = 24 * HOUR;

    public static Settings load(FileConfiguration c, List<String> warnings) {
        Provider provider = enumValue(c.getString("economy.provider", "GEOECONOMY"), Provider.class, Provider.GEOECONOMY,
                "economy.provider", warnings);
        Material item = material(c.getString("economy.item", "DIAMOND"), Material.DIAMOND, "economy.item", warnings);

        double min = Math.max(0.01, c.getDouble("bounty.min-amount", 5));
        double max = Math.max(min, c.getDouble("bounty.max-amount", 100_000));
        double fee = clamp(c.getDouble("bounty.placement-fee-percent", 7), 0, 100);
        double penalty = clamp(c.getDouble("bounty.cancel-penalty-percent", 25), 0, 100);
        long expiry = (long) (Math.max(0.0001, c.getDouble("bounty.expiry-days", 14)) * DAY);
        BountyMode mode = enumValue(c.getString("bounty.default-mode", "EITHER"), BountyMode.class,
                BountyMode.EITHER, "bounty.default-mode", warnings);
        double announce = c.getDouble("bounty.announce-threshold", 25);
        double announcePercent = c.getDouble("bounty.announce-supply-percent", 0.05);
        String defaultCurrency = c.getString("bounty.default-currency", "").trim();
        boolean anonymous = c.getBoolean("bounty.anonymous.enabled", true);
        double anonymousFee = clamp(c.getDouble("bounty.anonymous.extra-fee-percent", 10), 0, 100);
        double captureExtraFee = clamp(c.getDouble("bounty.capture-extra-fee-percent", 5), 0, 100);
        double sentenceFeePerHour = clamp(c.getDouble("bounty.sentence-extra-fee-percent-per-hour", 2), 0, 100);
        long maxSentence = (long) (clamp(c.getDouble("bounty.max-sentence-hours", 6), 0, 24 * 365) * HOUR);

        Rules rules = new Rules(
                (long) (Math.max(0, c.getDouble("rules.pair-cooldown-hours", 12)) * HOUR),
                Math.max(0, c.getLong("rules.min-target-playtime-minutes", 60)),
                c.getBoolean("rules.block-contributor-claims", true),
                c.getBoolean("rules.block-same-ip-claims", true),
                Math.max(0, c.getInt("rules.max-claims-per-pair", 3)),
                (long) (clamp(c.getDouble("rules.pair-window-days", 7), 0.01, 30) * DAY),
                c.getBoolean("rules.block-funder-ip-claims", true),
                c.getBoolean("rules.block-traded-kills", true),
                (long) (clamp(c.getDouble("rules.traded-kills-hours", 24), 0.01, 720) * HOUR),
                Math.max(0, c.getInt("rules.max-claims-per-hour", 6)),
                c.getBoolean("rules.notify-staff", true));

        Writ writ = new Writ(
                material(c.getString("writ.material", "PAPER"), Material.PAPER, "writ.material", warnings),
                c.getBoolean("writ.require-bounty", true),
                (long) (Math.max(0, c.getDouble("writ.min-sentence-minutes", 60)) * MINUTE),
                recipe(c, warnings));

        Set<String> blocked = new HashSet<>();
        for (String command : c.getStringList("exile.blocked-commands")) {
            blocked.add(command.toLowerCase(Locale.ROOT).replaceFirst("^/", ""));
        }
        Exile exile = new Exile(
                c.getString("exile.world", "").trim(),
                (long) (Math.max(0, c.getDouble("exile.min-sentence-minutes", 0)) * MINUTE),
                (long) (Math.max(0, c.getDouble("exile.release-immunity-hours", 6)) * HOUR),
                Set.copyOf(blocked));

        Gates gates = new Gates(
                c.getBoolean("gates.exit.allow-non-exiled", true),
                Math.max(0, c.getDouble("gates.exit.toll", 0)),
                c.getString("gates.exit.toll-currency", "").trim(),
                c.getBoolean("gates.particles", true),
                Math.max(4, c.getInt("gates.particle-range", 32)));

        List<Integer> percents = new java.util.ArrayList<>();
        for (Integer percent : c.getIntegerList("menu.amount-percents")) {
            if (percents.size() < 3 && percent >= 1 && percent < 100) {
                percents.add(percent);
            }
        }
        if (percents.isEmpty()) {
            percents = List.of(10, 25, 50);
        }

        return new Settings(new Economy(provider, item),
                new Bounty(min, max, fee, penalty, expiry, mode, announce, announcePercent, defaultCurrency, anonymous, anonymousFee, maxSentence, captureExtraFee, sentenceFeePerHour),
                rules, writ, exile, gates, new Menu(List.copyOf(percents)),
                new Backups(c.getBoolean("backups.enabled", true), Math.max(1, Math.min(720, c.getInt("backups.interval-hours", 6))),
                        Math.max(1, Math.min(1000, c.getInt("backups.keep", 10)))));
    }

    private static final List<String> DEFAULT_SHAPE = List.of("PPP", "PEP", "POP");
    private static final Map<Character, Material> DEFAULT_INGREDIENTS = Map.of(
            'P', Material.PAPER, 'E', Material.ENDER_PEARL, 'O', Material.OBSIDIAN);

    /** Reads {@code writ.recipe}; anything invalid falls back to the default recipe with a warning. */
    private static Recipe recipe(FileConfiguration c, List<String> warnings) {
        boolean enabled = c.getBoolean("writ.recipe.enabled", true);
        List<String> shape = c.getStringList("writ.recipe.shape");
        Map<Character, Material> ingredients = new LinkedHashMap<>();
        var section = c.getConfigurationSection("writ.recipe.ingredients");
        String problem = null;

        if (shape.isEmpty() || shape.size() > 3) {
            problem = "writ.recipe.shape needs 1-3 rows";
        } else {
            for (String row : shape) {
                if (row.isEmpty() || row.length() > 3) {
                    problem = "writ.recipe.shape rows need 1-3 characters";
                }
            }
        }
        if (problem == null && section != null) {
            for (String key : section.getKeys(false)) {
                Material material = key.length() == 1 ? Material.matchMaterial(section.getString(key, "")) : null;
                if (material == null || !material.isItem()) {
                    problem = "writ.recipe.ingredients." + key + " must be a single character mapped to an item";
                    break;
                }
                ingredients.put(key.charAt(0), material);
            }
        }
        if (problem == null) {
            boolean any = false;
            for (String row : shape) {
                for (char ch : row.toCharArray()) {
                    if (ch != ' ') {
                        any = true;
                        if (!ingredients.containsKey(ch)) {
                            problem = "writ.recipe.shape uses '" + ch + "' but it has no ingredient";
                        }
                    }
                }
            }
            if (!any) {
                problem = "writ.recipe.shape has no ingredients";
            }
        }
        if (problem != null) {
            warnings.add(problem + "; using the default writ recipe");
            return new Recipe(enabled, DEFAULT_SHAPE, DEFAULT_INGREDIENTS);
        }
        return new Recipe(enabled, List.copyOf(shape), Map.copyOf(ingredients));
    }

    private static double clamp(double value, double lo, double hi) {
        return Math.max(lo, Math.min(hi, value));
    }

    private static Material material(String name, Material fallback, String path, List<String> warnings) {
        Material material = name == null ? null : Material.matchMaterial(name);
        if (material == null || !material.isItem()) {
            warnings.add(path + ": '" + name + "' is not an item, using " + fallback);
            return fallback;
        }
        return material;
    }

    private static <E extends Enum<E>> E enumValue(String raw, Class<E> type, E fallback, String path,
                                                   List<String> warnings) {
        if (raw != null) {
            try {
                return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // fall through to the warning
            }
        }
        warnings.add(path + ": '" + raw + "' is not valid, using " + fallback);
        return fallback;
    }
}
