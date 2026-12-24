package dev.soulssmp.core;

/** What the action bar shows for one ability. DISABLED beats READY and countdowns. */
public record AbilityStatus(Kind kind, long seconds) {
    public enum Kind { READY, COOLDOWN, DISABLED }

    public static AbilityStatus of(boolean disabled, long remainingMillis) {
        if (disabled) return new AbilityStatus(Kind.DISABLED, 0);
        if (remainingMillis <= 0) return new AbilityStatus(Kind.READY, 0);
        return new AbilityStatus(Kind.COOLDOWN, (remainingMillis + 999) / 1000);
    }

    public String text() {
        return switch (kind) {
            case READY -> "READY";
            case DISABLED -> "DISABLED";
            case COOLDOWN -> seconds + "s";
        };
    }
}
