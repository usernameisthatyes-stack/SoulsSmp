package dev.soulssmp.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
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
