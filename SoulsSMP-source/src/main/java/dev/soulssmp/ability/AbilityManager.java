package dev.soulssmp.ability;

import dev.soulssmp.core.Energy;
import dev.soulssmp.core.EnvironmentRules;
import dev.soulssmp.energy.EnergyService;
import dev.soulssmp.item.CustomItems;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.SoulType;
import dev.soulssmp.item.SoulItems;
import dev.soulssmp.ritual.RitualManager;
import dev.soulssmp.soul.Ability;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.Passive;
import dev.soulssmp.soul.Soul;
import dev.soulssmp.soul.SoulRegistry;
import dev.soulssmp.soul.Trigger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Server-side rules for passives, abilities, charging and cooldowns. */
public final class AbilityManager implements Listener {
    private record Charge(Ability ability, EquipmentSlot hand, int ticksLeft) {}

    private final PlayerStore store;
    private final SoulItems items;
    private final SoulRegistry registry;
    private final RitualManager rituals;
    private final EnergyService energy;
    private final Powers powers;
    private final Map<UUID, List<Passive>> running = new HashMap<>();
    private final Map<UUID, Charge> charging = new HashMap<>();
    private final Map<UUID, Integer> lastTrigger = new HashMap<>();

    public AbilityManager(PlayerStore store, SoulItems items, SoulRegistry registry, RitualManager rituals,
            EnergyService energy, Powers powers) {
        this.powers = powers;
        this.energy = energy;
        this.store = store;
        this.items = items;
        this.registry = registry;
        this.rituals = rituals;
    }

    /** The player's usable soul, or null while unassigned or in the ritual. */
    public SoulType soulOf(Player player) {
        UUID id = player.getUniqueId();
        return !rituals.active(player) && store.revealed(id) ? store.soul(id) : null;
    }

    /** Switched off by surroundings or by low Energy. */
    public boolean disabled(Player player, SoulType soul) {
        return !Energy.abilitiesAllowed(energy.energy(player.getUniqueId())) || powers.silenced(player)
                || EnvironmentRules.abilitiesOff(soul, surroundings(player));
    }

    private static EnvironmentRules.Surroundings surroundings(Player player) {
        return new EnvironmentRules.Surroundings(player.getWorld().getEnvironment() == World.Environment.NETHER,
                player.isInWater(), player.isInRain(), player.getFireTicks() > 0, player.isInLava());
    }

    private boolean isOwn(Player player, ItemStack item) {
        SoulType soul = soulOf(player);
        return soul != null && soul.id().equals(items.soulId(item))
                && player.getUniqueId().toString().equals(items.owner(item));
    }

    public boolean inHotbarOrOffhand(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int slot = 0; slot < 9; slot++) if (isOwn(player, inv.getItem(slot))) return true;
        return isOwn(player, inv.getItemInOffHand());
    }

    /** Use this from event-based passives: it checks the live state, not last tick's. */
    public boolean passivesActive(Player player) {
        SoulType soul = soulOf(player);
        return soul != null && !player.isDead() && !powers.silenced(player)
                && !EnvironmentRules.passivesOff(soul, surroundings(player))
                && Energy.passivesAllowed(energy.energy(player.getUniqueId())) && inHotbarOrOffhand(player);
    }

    public void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            tickPassives(player);
            tickCharge(player);
        }
        registry.all().forEach(Soul::tick);
    }

    private void tickPassives(Player player) {
        UUID id = player.getUniqueId();
        SoulType soul = soulOf(player);
        List<Passive> wanted = soul == null || registry.get(soul).passives().isEmpty() || !passivesActive(player)
                ? List.of() : registry.get(soul).passives();
        List<Passive> current = running.getOrDefault(id, List.of());
        if (!current.equals(wanted)) {
            current.forEach(p -> p.disable(player));
            wanted.forEach(p -> p.enable(player));
            if (wanted.isEmpty()) running.remove(id);
            else running.put(id, wanted);
        }
        wanted.forEach(p -> p.tick(player));
    }

    private void tickCharge(Player player) {
        Charge c = charging.get(player.getUniqueId());
        if (c == null) return;
        SoulType soul = soulOf(player);
        boolean held = isOwn(player, player.getInventory().getItemInMainHand())
                || isOwn(player, player.getInventory().getItemInOffHand());
        // Switching the soul out of the hand it was started in cancels.
        boolean sameHand = isOwn(player, player.getInventory().getItem(c.hand()));
        if (player.isDead() || soul == null || !held || !sameHand || disabled(player, soul)) {
            charging.remove(player.getUniqueId());
        } else if (c.ticksLeft() <= 1) {
            charging.remove(player.getUniqueId());
            fire(player, c.ability());
        } else {
            charging.put(player.getUniqueId(), new Charge(c.ability(), c.hand(), c.ticksLeft() - 1));
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        Action action = e.getAction();
        if (!action.isRightClick()) return;
        Block block = e.getClickedBlock();
        // Opening a door or chest should not also fire an ability.
        if (action == Action.RIGHT_CLICK_BLOCK && !player.isSneaking() && block != null
                && block.getType().isInteractable()) return;
        rightClick(player);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        rightClick(e.getPlayer());
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        Charge c = charging.get(e.getPlayer().getUniqueId());
        if (c != null && c.hand() == EquipmentSlot.HAND) charging.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        charging.remove(e.getPlayer().getUniqueId());
    }

    private void rightClick(Player player) {
        SoulType soul = soulOf(player);
        if (soul == null || registry.get(soul).abilities().isEmpty()) return;
        // Right-clicking with a custom item in the main hand uses that item, not the ability.
        if (CustomItems.id(player.getInventory().getItemInMainHand()) != null) return;
        EquipmentSlot hand;
        if (isOwn(player, player.getInventory().getItemInMainHand())) hand = EquipmentSlot.HAND;
        else if (isOwn(player, player.getInventory().getItemInOffHand())) hand = EquipmentSlot.OFF_HAND;
        else return;

        Trigger trigger = player.isSneaking() ? Trigger.SNEAK_RIGHT_CLICK : Trigger.RIGHT_CLICK;
        Integer now = Bukkit.getCurrentTick();
        if (now.equals(lastTrigger.put(player.getUniqueId(), now))) return;
        for (Ability ability : registry.get(soul).abilities()) {
            if (ability.trigger() == trigger) {
                use(player, soul, ability, hand);
                return;
            }
        }
    }

    private void use(Player player, SoulType soul, Ability ability, EquipmentSlot hand) {
        if (charging.containsKey(player.getUniqueId()) || disabled(player, soul) || cooling(player, ability)) return;
        if (ability.chargeTicks() > 0) {
            charging.put(player.getUniqueId(), new Charge(ability, hand, ability.chargeTicks()));
        } else {
            fire(player, ability);
        }
    }

    private boolean cooling(Player player, Ability ability) {
        return store.remainingCooldown(player.getUniqueId(), ability.id(), System.currentTimeMillis()) > 0;
    }

    private void fire(Player player, Ability ability) {
        if (!ability.activate(player)) return;
        store.setCooldown(player.getUniqueId(), ability.id(),
                System.currentTimeMillis()
                        + Math.round(ability.cooldown().toMillis() * energy.cooldownFactor(player.getUniqueId())));
    }

    /** Switches passives off and forgets transient state (quit, shutdown). */
    public void forget(Player player) {
        List<Passive> current = running.remove(player.getUniqueId());
        if (current != null) current.forEach(p -> p.disable(player));
        charging.remove(player.getUniqueId());
        lastTrigger.remove(player.getUniqueId());
        registry.all().forEach(s -> s.cleanup(player));
    }
}
