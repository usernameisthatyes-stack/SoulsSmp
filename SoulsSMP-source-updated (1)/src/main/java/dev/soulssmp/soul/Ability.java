package dev.soulssmp.soul;

import java.time.Duration;
import org.bukkit.entity.Player;

/** An active ability. Implement this and add it to a soul's abilities() list. */
public interface Ability {
    /** Stable unique id, used to save the cooldown (for example "flame.example"). */
    String id();
    String name();
    String description();
    Trigger trigger();
    Duration cooldown();
    /** Ticks the player must keep holding the soul before activation. 0 = instant. */
    default int chargeTicks() { return 0; }
    /** Action bar character from the soulssmp:icons font; null uses the soul's emblem. */
    default String icon() { return null; }
    /** Runs on the server thread after every check has passed. */
    void activate(Player player);
}
