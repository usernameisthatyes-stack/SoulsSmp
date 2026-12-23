package dev.soulssmp.energy;

import dev.soulssmp.core.Energy;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.item.CustomItems;
import dev.soulssmp.ritual.RitualManager;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** /soul withdraw: Energy out, the same number of Soul Fragments in. */
public final class WithdrawCommand {
    private final PlayerStore store;
    private final EnergyService energy;
    private final RitualManager rituals;

    public WithdrawCommand(PlayerStore store, EnergyService energy, RitualManager rituals) {
        this.store = store;
        this.energy = energy;
        this.rituals = rituals;
    }

    public void withdraw(Player player, String[] args) {
        if (args.length != 2 || !args[0].equalsIgnoreCase("withdraw")) {
            fail(player, "Usage: /soul withdraw <amount>");
            return;
        }
        UUID id = player.getUniqueId();
        int amount = Energy.parseAmount(args[1]);
        if (amount < 0) {
            fail(player, "The amount must be a whole number from 1 to 10.");
        } else if (rituals.active(player) || !store.revealed(id)) {
            fail(player, "You do not have a soul yet.");
        } else if (player.isDead() || player.getGameMode() == GameMode.CREATIVE
                || player.getGameMode() == GameMode.SPECTATOR) {
            fail(player, "You cannot withdraw right now.");
        } else if (amount > energy.energy(id) - Energy.MIN) {
            fail(player, "Not enough Energy. You have " + energy.energy(id) + " and must keep at least 1.");
        } else {
            ItemStack fragments = CustomItems.create(CustomItems.FRAGMENT);
            fragments.setAmount(amount);
            if (!fits(player, fragments)) {
                fail(player, "Free up an inventory slot first.");
                return;
            }
            energy.setEnergy(id, energy.energy(id) - amount);
            player.getInventory().addItem(fragments).values()
                    .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
            player.sendMessage(Component.text("Withdrew " + amount + " Soul Fragment(s). Energy: "
                    + energy.energy(id) + "/10", NamedTextColor.GREEN));
        }
    }

    private static boolean fits(Player player, ItemStack stack) {
        int room = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) return true;
            if (item.isSimilar(stack)) room += item.getMaxStackSize() - item.getAmount();
        }
        return room >= stack.getAmount();
    }

    private static void fail(Player player, String message) {
        player.sendMessage(Component.text(message, NamedTextColor.RED));
    }
}
