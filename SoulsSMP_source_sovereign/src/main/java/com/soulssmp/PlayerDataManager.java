package com.soulssmp;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class PlayerDataManager {
    private final SoulsPlugin plugin;
    private final File dir;
    private final Map<UUID, PlayerData> cache = new HashMap<>();

    PlayerDataManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        dir = new File(plugin.getDataFolder(), "playerdata");
        dir.mkdirs();
    }

    PlayerData get(UUID id) {
        return cache.computeIfAbsent(id, this::load);
    }

    private PlayerData load(UUID id) {
        PlayerData d = new PlayerData(id);
        File file = new File(dir, id + ".yml");
        if (!file.exists()) return d;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        try {
            String soul = y.getString("soul");
            if (soul != null) d.soul = Soul.valueOf(soul);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Unknown soul in " + file.getName());
        }
        d.shards = Math.max(0, Math.min(5, y.getInt("shards")));
        d.cooldownMultiplier = Math.max(1, Math.min(10, y.getInt("cooldown-multiplier", 1)));
        d.blessed = y.getBoolean("blessed", false);
        d.stage = Math.max(0, Math.min(5, y.getInt("stage")));
        d.depletions = Math.max(d.stage, Math.min(5, y.getInt("depletions")));
        d.awakened = y.getBoolean("awakened");
        d.rewarded = y.getBoolean("rewarded");
        d.floating = y.getBoolean("floating");
        d.flightBefore = y.getBoolean("flight-before");
        d.soulSlot = y.getInt("soul-slot", -1);
        d.dreadReady = y.getLong("dread-ready");
        d.frozenUntil = y.getLong("frozen-until");
        try {
            String pending = y.getString("pending-soul");
            if (pending != null) d.pendingSoul = Soul.valueOf(pending);
        } catch (IllegalArgumentException ignored) { }
        try {
            String reforge = y.getString("reforge-to");
            if (reforge != null) d.reforgeTo = Soul.valueOf(reforge);
        } catch (IllegalArgumentException ignored) { }
        for (String friend : y.getStringList("friends")) {
            try { d.friends.add(UUID.fromString(friend)); } catch (IllegalArgumentException ignored) { }
        }
        for (Object o : y.getList("pending-returns", java.util.List.of())) {
            if (o instanceof org.bukkit.inventory.ItemStack item) d.pendingReturns.add(item);
        }
        d.dreadInside = y.getBoolean("dread-inside");
        d.strikeArmed = y.getBoolean("strike-armed");
        d.wardUntil = y.getLong("ward-until");
        d.surgeLeft = y.getDouble("surge-left");
        d.unbrokenReady = y.getLong("unbroken-ready");
        d.hungerCarry = y.getDouble("hunger-carry");
        ConfigurationSection cd = y.getConfigurationSection("cooldowns");
        if (cd != null) {
            for (Soul s : Soul.values()) if (cd.contains(s.name())) d.cooldowns.put(s, cd.getLong(s.name()));
        }
        ConfigurationSection sc = y.getConfigurationSection("secondary-cooldowns");
        if (sc != null) {
            for (Soul s : Soul.values()) if (sc.contains(s.name())) d.secondaryCooldowns.put(s, sc.getLong(s.name()));
        }
        try {
            String copied = y.getString("shape.soul");
            if (copied != null) d.copiedSoul = Soul.valueOf(copied);
        } catch (IllegalArgumentException ignored) { }
        String st = y.getString("shape.target");
        if (st != null && d.copiedSoul != null) {
            try { d.shapeTarget = UUID.fromString(st); } catch (IllegalArgumentException e) { d.copiedSoul = null; }
        }
        d.shapeName = y.getString("shape.name");
        d.shapeTexture = y.getString("shape.texture");
        d.shapeSignature = y.getString("shape.signature");
        if (d.shapeTarget == null || d.shapeName == null) d.copiedSoul = null;
        d.manipSelected = y.getInt("manip.selected");
        String pid = y.getString("manip.pending-id");
        if (pid != null) { try { d.pendingShapeId = UUID.fromString(pid); } catch (IllegalArgumentException ignored) { } }
        d.pendingShapeName = y.getString("manip.pending-name");
        d.pendingShapeTexture = y.getString("manip.pending-texture");
        d.pendingShapeSignature = y.getString("manip.pending-signature");
        ConfigurationSection mc = y.getConfigurationSection("manip.cooldowns");
        if (mc != null) for (String k : mc.getKeys(false)) d.manipCooldowns.put(k, mc.getLong(k));
        return d;
    }

    void save(PlayerData d) {
        YamlConfiguration y = new YamlConfiguration();
        if (d.soul != null) y.set("soul", d.soul.name());
        y.set("shards", d.shards);
        y.set("cooldown-multiplier", d.cooldownMultiplier);
        y.set("blessed", d.blessed);
        y.set("stage", d.stage);
        y.set("depletions", d.depletions);
        y.set("awakened", d.awakened);
        y.set("rewarded", d.rewarded);
        y.set("floating", d.floating);
        y.set("flight-before", d.flightBefore);
        y.set("soul-slot", d.soulSlot);
        y.set("dread-ready", d.dreadReady);
        y.set("frozen-until", d.frozenUntil);
        if (d.pendingSoul != null) y.set("pending-soul", d.pendingSoul.name());
        if (d.reforgeTo != null) y.set("reforge-to", d.reforgeTo.name());
        y.set("friends", d.friends.stream().map(UUID::toString).toList());
        y.set("pending-returns", new java.util.ArrayList<>(d.pendingReturns));
        y.set("dread-inside", d.dreadInside);
        y.set("strike-armed", d.strikeArmed);
        y.set("ward-until", d.wardUntil);
        y.set("surge-left", d.surgeLeft);
        y.set("unbroken-ready", d.unbrokenReady);
        y.set("hunger-carry", d.hungerCarry);
        d.cooldowns.forEach((s, t) -> y.set("cooldowns." + s.name(), t));
        d.secondaryCooldowns.forEach((s, t) -> y.set("secondary-cooldowns." + s.name(), t));
        if (d.copiedSoul != null && d.shapeTarget != null) {
            y.set("shape.soul", d.copiedSoul.name());
            y.set("shape.target", d.shapeTarget.toString());
            y.set("shape.name", d.shapeName);
            y.set("shape.texture", d.shapeTexture);
            y.set("shape.signature", d.shapeSignature);
        }
        y.set("manip.selected", d.manipSelected);
        if (d.pendingShapeId != null) {
            y.set("manip.pending-id", d.pendingShapeId.toString());
            y.set("manip.pending-name", d.pendingShapeName);
            y.set("manip.pending-texture", d.pendingShapeTexture);
            y.set("manip.pending-signature", d.pendingShapeSignature);
        }
        d.manipCooldowns.forEach((k, t) -> y.set("manip.cooldowns." + k, t));
        try {
            File tmp = new File(dir, d.id + ".tmp");
            y.save(tmp);
            Files.move(tmp.toPath(), new File(dir, d.id + ".yml").toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save player " + d.id + ": " + e.getMessage());
        }
    }

    void unload(UUID id) {
        // cleanup of anything that only lives in memory is done by the quit handler
        PlayerData d = cache.remove(id);
        if (d != null) save(d);
    }

    void saveAll() { cache.values().forEach(this::save); }
}
