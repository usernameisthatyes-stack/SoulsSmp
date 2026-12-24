package dev.soulssmp.soul;

import java.time.Duration;
import org.bukkit.entity.Player;

/** An active ability. Implement this and add it to a soul's abilities() list. */
public interface Ability {
    /** Stable unique id, used to save the cooldown (for example "flame.example"). */
    String id();
    String name();
    String description();
    /** Extra restrictions, shown as bullets in the tooltip. */
    default java.util.List<String> details() { return java.util.List.of(); }
    Trigger trigger();
    Duration cooldown();
    /** Ticks the player must keep holding the soul before activation. 0 = instant. */
    default int chargeTicks() { return 0; }
    /** Action bar character from the soulssmp:icons font; null uses the soul's emblem. */
    default String icon() { return null; }
    /** Runs after every check has passed. Return false (no target) to keep the cooldown unused. */
    boolean activate(Player player);
}
