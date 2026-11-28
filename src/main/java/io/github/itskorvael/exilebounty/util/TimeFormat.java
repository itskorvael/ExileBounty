package io.github.itskorvael.exilebounty.util;

/** Compact durations for chat: {@code 2d 3h}, {@code 45m}, {@code 30s}. */
public final class TimeFormat {

    private TimeFormat() {
    }

    public static String format(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        if (seconds < 60) {
            return seconds + "s";
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes + "m";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            long restMinutes = minutes % 60;
            return restMinutes == 0 ? hours + "h" : hours + "h " + restMinutes + "m";
        }
        long days = hours / 24;
        long restHours = hours % 24;
        return restHours == 0 ? days + "d" : days + "d " + restHours + "h";
    }

    /**
     * Reads a length of time such as {@code 90m}, {@code 2h}, {@code 1d12h} or {@code 1h30m} (units d, h, m, s; spaces and case
     * ignored). A bare number such as {@code 45} counts as minutes when {@code bareIsMinutes}. Returns -1 if it is not a duration
     * or is zero.
     */
    public static long parse(String text, boolean bareIsMinutes) {
        String compact = text.trim().toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        if (compact.isEmpty()) {
            return -1;
        }
        if (bareIsMinutes && compact.matches("\\d{1,9}")) {
            compact += "m";
        }
        if (!compact.matches("(\\d{1,9}[dhms])+")) {
            return -1;
        }
        long total = 0;
        var matcher = java.util.regex.Pattern.compile("(\\d{1,9})([dhms])").matcher(compact);
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            total += amount * switch (matcher.group(2).charAt(0)) {
                case 'd' -> 86_400_000L;
                case 'h' -> 3_600_000L;
                case 'm' -> 60_000L;
                default -> 1_000L;
            };
        }
        return total > 0 ? total : -1;
    }
}
