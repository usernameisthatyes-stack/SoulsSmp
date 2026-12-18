package com.soulssmp;

/**
 * Every cooldown goes through here. Soul Shards held at the moment a cooldown starts shorten it
 * (see SoulShardManager.cooldownReduction); they are never spent.
 */
final class CooldownManager {
    private final SoulsPlugin plugin;

    CooldownManager(SoulsPlugin plugin) { this.plugin = plugin; }

    long remainingMillis(PlayerData d) {
        return Math.max(0, d.cooldowns.getOrDefault(d.soul, 0L) - System.currentTimeMillis());
    }

    /** A base cooldown in seconds, shortened by the player's Soul Shards, in milliseconds. */
    long scaledMillis(PlayerData d, double baseSeconds) {
        return Math.round(baseSeconds * (1.0 - plugin.shards.cooldownReduction(d.shards)) * 1000);
    }

    void start(PlayerData d) {
        double base = plugin.getConfig().getDouble("souls." + d.soul.id() + ".cooldown", d.soul.cooldown);
        d.cooldowns.put(d.soul, System.currentTimeMillis() + scaledMillis(d, base));
    }
}
