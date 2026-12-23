package dev.soulssmp.soul;

import org.bukkit.entity.Player;

/** A passive. It runs only while the soul item is in the hotbar or offhand and not disabled. */
public interface Passive {
    String name();
    String description();
    /** Called when the passive switches on. */
    default void enable(Player player) {}
    /** Called every tick while on. */
    default void tick(Player player) {}
    /** Called when it switches off. Undo everything enable()/tick() added. */
    default void disable(Player player) {}
}
