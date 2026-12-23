package dev.soulssmp.restoration;

import dev.soulssmp.core.Restoration.Phase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;

/** One registered Soul Shrine and the ritual on it, if any. */
final class Shrine {
    final String world;
    final int x, y, z;

    // Saved to shrines.yml.
    Phase phase = Phase.IDLE;
    UUID owner;
    int shards;
    int ticksLeft;
    int health;
    boolean pushed;
    long cooldownUntil;

    // Rebuilt while running.
    BossBar bar;
    Item offering;
    int offeringTicks;
    double angle;
    final ItemDisplay[] souls = new ItemDisplay[9];
    final boolean[] gone = new boolean[9];
    final List<ItemDisplay> beam = new ArrayList<>();
    final List<ItemDisplay> circle = new ArrayList<>();

    Shrine(String world, int x, int y, int z) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    static String key(String world, int x, int y, int z) { return world + "," + x + "," + y + "," + z; }

    String key() { return key(world, x, y, z); }

    /** Centre of the beacon block, or null while its world is not loaded. */
    Location centre() {
        World w = Bukkit.getWorld(world);
        return w == null ? null : new Location(w, x + 0.5, y + 0.5, z + 0.5);
    }

    void removeVisuals() {
        for (int i = 0; i < souls.length; i++) {
            if (souls[i] != null) souls[i].remove();
            souls[i] = null;
            gone[i] = false;
        }
        beam.forEach(ItemDisplay::remove);
        beam.clear();
        circle.forEach(ItemDisplay::remove);
        circle.clear();
    }
}
