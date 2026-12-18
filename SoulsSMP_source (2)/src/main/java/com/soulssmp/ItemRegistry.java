package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side ledger of every Soul Shard in circulation.
 * An item is only worth what the ledger says, so copying it gains nothing: the ledger
 * runs out before the copies do.
 */
final class ItemRegistry {
    record Entry(UUID owner, int remaining) {}

    private final SoulsPlugin plugin;
    private final File file;
    private final String section;
    private final Map<UUID, Entry> entries = new HashMap<>();
    private boolean dirty, scheduled;

    ItemRegistry(SoulsPlugin plugin, String name) {
        this.plugin = plugin;
        this.section = name;
        file = new File(plugin.getDataFolder(), name + "-registry.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection all = y.getConfigurationSection("entries");
        if (all == null) return;
        for (String key : all.getKeys(false)) {
            try {
                entries.put(UUID.fromString(key), new Entry(UUID.fromString(all.getString(key + ".owner", "")),
                        all.getInt(key + ".remaining")));
            } catch (IllegalArgumentException ignored) { }
        }
    }

    UUID register(UUID id, UUID owner, int amount) {
        entries.put(id, new Entry(owner, amount));
        changed();
        return id;
    }

    boolean known(UUID id) {
        Entry e = entries.get(id);
        return e != null && e.remaining > 0;
    }

    UUID ownerOf(UUID id) {
        Entry e = entries.get(id);
        return e == null ? null : e.owner;
    }

    /** Uses up one unit. False means this item is not backed by the ledger (a copy). */
    boolean consume(UUID id) {
        Entry e = entries.get(id);
        if (e == null || e.remaining <= 0) return false;
        if (e.remaining == 1) entries.remove(id);
        else entries.put(id, new Entry(e.owner, e.remaining - 1));
        changed();
        return true;
    }

    /** Uses the whole entry. */
    boolean consumeAll(UUID id) {
        boolean had = entries.remove(id) != null;
        if (had) changed();
        return had;
    }

    private void changed() {
        dirty = true;
        if (scheduled || !plugin.isEnabled()) return;
        scheduled = true;
        Bukkit.getScheduler().runTask(plugin, () -> { scheduled = false; save(); });   // coalesce writes
    }

    void save() {
        if (!dirty) return;
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        entries.forEach((id, e) -> {
            y.set("entries." + id + ".owner", e.owner.toString());
            y.set("entries." + id + ".remaining", e.remaining);
        });
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save " + section + " registry: " + ex.getMessage());
        }
    }
}
