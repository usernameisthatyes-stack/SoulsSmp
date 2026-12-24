package dev.soulssmp.energy;

import dev.soulssmp.core.Energy;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.item.InventoryKeeper;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** The only way Energy and multipliers change, so cooldowns and textures always follow. */
public final class EnergyService {
    private final PlayerStore store;
    private final InventoryKeeper keeper;
    private final int starting;
    private final boolean cracked;

    public EnergyService(PlayerStore store, InventoryKeeper keeper, int starting, boolean cracked) {
        this.store = store;
        this.keeper = keeper;
        this.starting = starting;
        this.cracked = cracked;
    }

    public int energy(UUID id) { return store.energy(id, starting); }

    public double cooldownFactor(UUID id) {
        return Energy.cooldownFactor(energy(id), cracked, store.multiplier(id));
    }

    public void setEnergy(UUID id, int value) { change(id, () -> store.setEnergy(id, value)); }

    public void setMultiplier(UUID id, int value) { change(id, () -> store.setMultiplier(id, value)); }

    private void change(UUID id, Runnable edit) {
        double before = cooldownFactor(id);
        edit.run();
        double after = cooldownFactor(id);
        store.scaleCooldowns(id, before == 0 ? 1 : after / before, System.currentTimeMillis());
        Player player = Bukkit.getPlayer(id);
        if (player != null) keeper.reconcile(player);
    }
}
