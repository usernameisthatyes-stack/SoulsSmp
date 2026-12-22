package com.soulssmp;

/**
 * Every cooldown goes through here. Soul Fragments held at the moment a cooldown starts shorten it
 * (see SoulShardManager.cooldownReduction); they are never spent.
 */
final class CooldownManager {
    private final SoulsPlugin plugin;

    CooldownManager(SoulsPlugin plugin) { this.plugin = plugin; }

    /** Base cooldown of the main active ability, in seconds, exactly as enforced and as shown in lore. */
    double baseSeconds(Soul s) {
        // Life's Nature's Embrace shows its normal (successful) cooldown; being hit makes it longer, see SoulInfo.
        if (s == Soul.LIFE) return plugin.getConfig().getDouble("souls.life.embrace.cooldown-success", 60);
        if (s == Soul.WARD) return plugin.getConfig().getDouble("souls.ward.cooldown", 100);
        return plugin.getConfig().getDouble("souls." + s.id() + ".cooldown", s.cooldown);
    }

    /** Base cooldown of a Soul's secondary ability, in seconds (Life: friend heal, Ward: Focus). */
    double secondaryBaseSeconds(Soul s) {
        return switch (s) {
            case LIFE -> plugin.getConfig().getDouble("souls.life.friend.cooldown", 60);
            case WARD -> plugin.getConfig().getDouble("souls.ward.focus.cooldown", 60);
            default -> 0;
        };
    }

    long remainingMillis(PlayerData d) {
        return Math.max(0, d.cooldowns.getOrDefault(d.acting(), 0L) - System.currentTimeMillis());
    }

    long secondaryRemainingMillis(PlayerData d) {
        return Math.max(0, d.secondaryCooldowns.getOrDefault(d.acting(), 0L) - System.currentTimeMillis());
    }

    /**
     * A base cooldown in seconds, shortened by the player's Soul Fragments and lengthened by the multiplier the Soul
     * Sovereign set (1.0x = normal, 10.0x = ten times as long), in milliseconds. Only Soul ability cooldowns use this.
     */
    long scaledMillis(PlayerData d, double baseSeconds) {
        return Math.round(baseSeconds * (1.0 - plugin.shards.cooldownReduction(d.shards)) * Math.max(1, d.cooldownMultiplier) * 1000);
    }

    void start(PlayerData d) {
        d.cooldowns.put(d.acting(), System.currentTimeMillis() + scaledMillis(d, baseSeconds(d.acting())));
    }

    void startSecondary(PlayerData d) {
        d.secondaryCooldowns.put(d.acting(), System.currentTimeMillis() + scaledMillis(d, secondaryBaseSeconds(d.acting())));
    }
}
