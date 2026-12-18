package com.soulssmp;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

/** Soul Shard charges (0-5). Abilities spend them, shard items refill them. Also holds shattered stages. */
final class SoulChargeManager {
    static final int MAX = 5;
    private final SoulsPlugin plugin;

    SoulChargeManager(SoulsPlugin plugin) { this.plugin = plugin; }

    int cost(Soul soul) {
        return Math.max(0, plugin.getConfig().getInt("souls." + soul.id() + ".shard-cost", 1));
    }

    /** &b&lSOUL SHARDS &8» &b■■■&7□□ &f(3/5) */
    static String bar(int charges) {
        int n = Math.max(0, Math.min(MAX, charges));
        return "&b&lSOUL SHARDS &8» &b" + "■".repeat(n) + "&7" + "□".repeat(MAX - n) + " &f(" + n + "/" + MAX + ")";
    }

    void showBar(Player p) {
        if (!plugin.getConfig().getBoolean("bar.enabled", true)) return;
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened || p.isDead()) return;
        p.sendActionBar(Text.of(bar(d.shards)));
    }

    /** Sets the charges, saves, and refreshes the bar at once. */
    void set(Player p, int value) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        d.shards = Math.max(0, Math.min(MAX, value));
        plugin.data.save(d);
        showBar(p);
    }

    /** Spends charges that the caller has already checked. Nothing is spent for a cost of 0. */
    boolean spend(Player p, int cost) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (cost <= 0) return true;
        if (d.shards < cost) return false;
        set(p, d.shards - cost);
        plugin.sounds.eventLater(p, "shard-consume", 4L);
        return true;
    }

    // ---------------------------------------------------------------- shattered stages (admin and shards)

    /** Moves a Soul one stage deeper. Only an administrator can do this now. */
    void shatter(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened) return;
        int max = Math.max(1, Math.min(5, plugin.getConfig().getInt("shattered.max-stage", 5)));
        d.depletions = Math.min(max, d.depletions + 1);
        d.stage = Math.max(d.depletions, Math.min(max, d.stage + 1));
        d.strikeArmed = false;
        d.wardUntil = 0;
        d.surgeLeft = 0;
        if (d.soul == Soul.SPEED) { p.removePotionEffect(PotionEffectType.SPEED); p.removePotionEffect(PotionEffectType.HASTE); }
        if (d.soul == Soul.DETERMINATION) p.removePotionEffect(PotionEffectType.RESISTANCE);
        plugin.passives.clear(p);
        plugin.data.save(d);
        plugin.items.sync(p);
        plugin.particles.shattered(p);
        plugin.sounds.play(p, "block.glass.break", 0.5f);
        Msg.send(p, Msg.Kind.ERROR, "SOUL SHATTERED", "Stage <white>" + d.stage + "/5</white>. All Soul powers are disabled. Use Soul Shards to restore it.");
    }

    /** The caller has already consumed exactly one shard item. */
    void restoreStage(Player p) {
        PlayerData d = plugin.data.get(p.getUniqueId());
        if (d.stage <= 0) return;
        d.stage--;
        plugin.data.save(d);
        plugin.items.sync(p);
        plugin.passives.refresh(p);
        plugin.particles.absorb(p, d.soul);
        plugin.sounds.event(p, "shard-restore");
        if (d.stage == 0) Msg.send(p, Msg.Kind.SUCCESS, "SOUL RESTORED", "Your Soul is whole again.");
        else Msg.send(p, Msg.Kind.SHARD, "SOUL REPAIRED", "Shattered stage lowered to <white>" + d.stage + "/5</white>.");
    }
}
