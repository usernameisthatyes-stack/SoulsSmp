package dev.soulssmp.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Persistent data in data.yml. Every change is written at once, through a temporary file. */
public final class PlayerStore {
    /** Player state from before the ritual, kept on disk so a crash cannot leave them floating. */
    public record Saved(String world, double x, double y, double z, float yaw, float pitch,
                        boolean allowFlight, boolean flying, boolean gravity, boolean invulnerable) {}

    private final File file;
    private final YamlConfiguration yaml = new YamlConfiguration();

    /** Throws rather than starting empty on a damaged file, which would reroll everyone. */
    public PlayerStore(File file) throws IOException, InvalidConfigurationException {
        this.file = file;
        if (file.exists()) yaml.loadFromString(Files.readString(file.toPath(), StandardCharsets.UTF_8));
    }

    private static String key(UUID id, String sub) { return "players." + id + "." + sub; }

    public boolean started() { return yaml.getBoolean("started"); }
    public void setStarted() { yaml.set("started", true); save(); }

    /** The assigned soul, or null. */
    public SoulType soul(UUID id) { return SoulType.byId(yaml.getString(key(id, "soul"), "")); }

    /** True once the ritual has finished and the player has been told their soul. */
    public boolean revealed(UUID id) { return yaml.getBoolean(key(id, "revealed")); }

    /** Assigns a soul once. Later calls return the first choice, so there are no rerolls. */
    public SoulType assign(UUID id, SoulType choice) {
        SoulType existing = soul(id);
        if (existing != null) return existing;
        yaml.set(key(id, "soul"), choice.id());
        save();
        return choice;
    }

    public void setRevealed(UUID id) { yaml.set(key(id, "revealed"), true); save(); }

    public long remainingCooldown(UUID id, String ability, long now) {
        return Math.max(0, yaml.getLong(key(id, "cooldowns." + ability)) - now);
    }

    public void setCooldown(UUID id, String ability, long readyAt) {
        yaml.set(key(id, "cooldowns." + ability), readyAt);
        save();
    }

    // ---- energy, admin settings and recent players ----

    public int energy(UUID id, int starting) { return Energy.clamp(yaml.getInt(key(id, "energy"), starting)); }

    public void setEnergy(UUID id, int energy) { yaml.set(key(id, "energy"), Energy.clamp(energy)); save(); }

    public int multiplier(UUID id) { return Math.max(1, Math.min(10, yaml.getInt(key(id, "multiplier"), 1))); }

    public void setMultiplier(UUID id, int m) { yaml.set(key(id, "multiplier"), m); save(); }

    /** Admin assignment. Cooldowns are kept so that switching souls cannot clear them. */
    public void setSoul(UUID id, SoulType soul) {
        yaml.set(key(id, "soul"), soul.id());
        yaml.set(key(id, "revealed"), true);
        save();
    }

    /** Multiplies every remaining cooldown by ratio, so a change of speed never stacks. */
    public void scaleCooldowns(UUID id, double ratio, long now) {
        var section = yaml.getConfigurationSection(key(id, "cooldowns"));
        if (section == null || ratio == 1) return;
        for (String soul : section.getKeys(true)) {
            if (section.isConfigurationSection(soul)) continue;
            long left = section.getLong(soul) - now;
            if (left > 0) section.set(soul, now + Math.round(left * ratio));
        }
        save();
    }

    /** Brings every running cooldown closer. Not written to disk each tick; the next save carries it. */
    public void advanceCooldowns(UUID id, long millis) {
        var section = yaml.getConfigurationSection(key(id, "cooldowns"));
        if (section == null) return;
        for (String k : section.getKeys(true)) {
            if (!section.isConfigurationSection(k)) section.set(k, section.getLong(k) - millis);
        }
    }

    public void resetCooldowns(UUID id) { yaml.set(key(id, "cooldowns"), null); save(); }

    public void seen(UUID id, String name, long now) {
        yaml.set(key(id, "name"), name);
        yaml.set(key(id, "seen"), now);
        save();
    }

    public String name(UUID id) { return yaml.getString(key(id, "name"), id.toString().substring(0, 8)); }

    /** Players last seen at or after the given time. */
    public List<UUID> seenSince(long since) {
        List<UUID> out = new ArrayList<>();
        var players = yaml.getConfigurationSection("players");
        if (players == null) return out;
        for (String k : players.getKeys(false)) {
            if (yaml.getLong("players." + k + ".seen") >= since) out.add(UUID.fromString(k));
        }
        return out;
    }

    public void saveState(UUID id, Saved s) {
        String k = key(id, "ritual.");
        yaml.set(k + "world", s.world());
        yaml.set(k + "x", s.x());
        yaml.set(k + "y", s.y());
        yaml.set(k + "z", s.z());
        yaml.set(k + "yaw", (double) s.yaw());
        yaml.set(k + "pitch", (double) s.pitch());
        yaml.set(k + "allowFlight", s.allowFlight());
        yaml.set(k + "flying", s.flying());
        yaml.set(k + "gravity", s.gravity());
        yaml.set(k + "invulnerable", s.invulnerable());
        save();
    }

    public Saved state(UUID id) {
        String k = key(id, "ritual.");
        String world = yaml.getString(k + "world");
        if (world == null) return null;
        return new Saved(world, yaml.getDouble(k + "x"), yaml.getDouble(k + "y"), yaml.getDouble(k + "z"),
                (float) yaml.getDouble(k + "yaw"), (float) yaml.getDouble(k + "pitch"),
                yaml.getBoolean(k + "allowFlight"), yaml.getBoolean(k + "flying"),
                yaml.getBoolean(k + "gravity"), yaml.getBoolean(k + "invulnerable"));
    }

    public void clearState(UUID id) { yaml.set(key(id, "ritual"), null); save(); }

    private void save() {
        try {
            File parent = file.getAbsoluteFile().getParentFile();
            Files.createDirectories(parent.toPath());
            File tmp = new File(parent, file.getName() + ".tmp");
            Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not save " + file, e);
        }
    }
}
