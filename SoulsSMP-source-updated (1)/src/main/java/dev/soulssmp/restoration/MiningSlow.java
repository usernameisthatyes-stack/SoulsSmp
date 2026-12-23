package dev.soulssmp.restoration;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** A short-lived break speed modifier, removed again after a quarter second unless renewed. */
final class MiningSlow {
    private MiningSlow() {}

    static void apply(Plugin plugin, Player player, double factor) {
        AttributeInstance speed = player.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if (speed == null) return;
        NamespacedKey key = new NamespacedKey(plugin, "shrine_mining");
        double amount = factor - 1;
        AttributeModifier current = speed.getModifier(key);
        if (current == null || current.getAmount() != amount) {
            speed.removeModifier(key);
            speed.addTransientModifier(new AttributeModifier(key, amount,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
        int token = Bukkit.getCurrentTick();
        LAST.put(player.getUniqueId(), token);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (LAST.remove(player.getUniqueId(), token)) speed.removeModifier(key);
        }, 5);
    }

    private static final java.util.Map<java.util.UUID, Integer> LAST = new java.util.HashMap<>();
}
