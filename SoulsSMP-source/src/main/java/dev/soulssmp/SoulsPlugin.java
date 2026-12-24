package dev.soulssmp;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.soulssmp.ability.AbilityManager;
import dev.soulssmp.core.Energy;
import dev.soulssmp.energy.EnergyListener;
import dev.soulssmp.energy.EnergyService;
import dev.soulssmp.energy.WithdrawCommand;
import dev.soulssmp.gui.AdminGui;
import dev.soulssmp.gui.RecipeGui;
import dev.soulssmp.item.CustomItems;
import dev.soulssmp.power.Powers;
import dev.soulssmp.recipe.RecipeManager;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.gui.SoulsGui;
import dev.soulssmp.hud.ActionBar;
import dev.soulssmp.item.InventoryKeeper;
import dev.soulssmp.item.ItemGuardListener;
import dev.soulssmp.item.SoulItems;
import dev.soulssmp.restoration.RestorationListener;
import dev.soulssmp.restoration.RestorationManager;
import dev.soulssmp.ritual.RitualListener;
import dev.soulssmp.ritual.RitualManager;
import dev.soulssmp.soul.SoulRegistry;
import java.io.File;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class SoulsPlugin extends JavaPlugin implements Listener {
    private PlayerStore store;
    private InventoryKeeper keeper;
    private RitualManager rituals;
    private AbilityManager abilities;
    private ActionBar actionBar;
    private SoulsGui gui;
    private AdminGui admin;
    private Powers powers;
    private SoulRegistry souls;
    private RestorationManager restoration;
    private RecipeManager recipes;
    private WithdrawCommand energyCommand;
    /** Joined players whose ritual waits for the resource pack to finish loading. */
    private final Set<UUID> awaitingPack = new HashSet<>();
    private int ticks;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            store = new PlayerStore(new File(getDataFolder(), "data.yml"));
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "data.yml is unreadable. Fix or restore it; refusing to start "
                    + "so that souls are not reassigned.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        powers = new Powers(this, store);
        SoulRegistry registry = new SoulRegistry(powers);
        souls = registry;
        int starting = Energy.clamp(getConfig().getInt("energy.starting", 10));
        boolean cracked = "CRACKED".equalsIgnoreCase(getConfig().getString("energy.four-state", "DIMMED"));
        CustomItems.init(this);
        SoulItems items = new SoulItems(this, store, starting, registry);
        keeper = new InventoryKeeper(items, store);
        rituals = new RitualManager(this, store, items, keeper);
        EnergyService energy = new EnergyService(store, keeper, starting, cracked);
        abilities = new AbilityManager(store, items, registry, rituals, energy, powers);
        powers.bind(abilities);
        Bukkit.getPluginManager().registerEvents(powers, this);
        registry.all().forEach(s -> s.listeners()
                .forEach(l -> Bukkit.getPluginManager().registerEvents(l, this)));
        restoration = new RestorationManager(this, store, items, keeper, energy, rituals);
        keeper.withhold(restoration::holdsSoul);
        actionBar = new ActionBar(store, registry, abilities);
        gui = new SoulsGui(this, items, registry);
        recipes = new RecipeManager(this);
        recipes.load();
        RecipeGui recipeGui = new RecipeGui(this, recipes, items);
        admin = new AdminGui(this, store, items, energy, abilities, rituals, recipeGui);
        recipeGui.onBack(admin::openRecipes);
        energyCommand = new WithdrawCommand(store, energy, rituals);
        RestorationListener shrineListener = new RestorationListener(restoration);
        Bukkit.getPluginManager().registerEvents(shrineListener, this);
        getCommand("soulshrine").setExecutor(shrineListener);
        restoration.load();
        Bukkit.getOnlinePlayers().forEach(restoration::join);
        for (Listener l : new Listener[] {this, gui, abilities, new ItemGuardListener(items, keeper, restoration),
                new RitualListener(rituals), recipes, recipeGui, admin,
                new EnergyListener(store, energy, rituals)}) {
            Bukkit.getPluginManager().registerEvents(l, this);
        }
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 1, 1);
        Bukkit.getOnlinePlayers().forEach(this::welcome);
    }

    @Override
    public void onDisable() {
        if (rituals == null) return;
        rituals.shutdown();
        restoration.shutdown();
        if (souls != null) souls.all().forEach(s -> s.shutdown());
        gui.closeAll();
        admin.closeAll();
        long now = System.currentTimeMillis();
        Bukkit.getOnlinePlayers().forEach(p -> store.seen(p.getUniqueId(), p.getName(), now));
        Bukkit.getOnlinePlayers().forEach(abilities::forget);
    }

    private void tick() {
        ticks++;
        rituals.tick();
        restoration.tick();
        abilities.tick();
        if (ticks % 4 == 0) actionBar.tick();
        if (ticks % 10 == 0) Bukkit.getOnlinePlayers().forEach(keeper::reconcile);
    }

    private void later(long delay, Runnable task) {
        Bukkit.getScheduler().runTaskLater(this, task, delay);
    }

    private void welcome(Player player) {
        store.seen(player.getUniqueId(), player.getName(), System.currentTimeMillis());
        // Left over from a crash in the middle of a ritual.
        rituals.restore(player);
        keeper.reconcile(player);
        String url = getConfig().getString("resource-pack.url", "");
        if (url.isBlank()) {
            later(40, () -> rituals.begin(player));
            return;
        }
        byte[] hash = null;
        String sha1 = getConfig().getString("resource-pack.sha1", "");
        if (sha1.length() == 40) hash = HexFormat.of().parseHex(sha1);
        awaitingPack.add(player.getUniqueId());
        player.setResourcePack(url, hash, Component.text("Souls SMP needs its resource pack."),
                getConfig().getBoolean("resource-pack.required", false));
        later(600, () -> startIfWaiting(player));
    }

    private void startIfWaiting(Player player) {
        if (awaitingPack.remove(player.getUniqueId())) rituals.begin(player);
    }

    @EventHandler
    public void onPack(PlayerResourcePackStatusEvent e) {
        switch (e.getStatus()) {
            case ACCEPTED, DOWNLOADED -> { }
            default -> later(20, () -> startIfWaiting(e.getPlayer()));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { welcome(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player player = e.getPlayer();
        store.seen(player.getUniqueId(), player.getName(), System.currentTimeMillis());
        awaitingPack.remove(player.getUniqueId());
        rituals.abort(player.getUniqueId(), player);
        abilities.forget(player);
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent e) {
        later(1, () -> {
            rituals.restore(e.getPlayer());
            keeper.reconcile(e.getPlayer());
            later(40, () -> rituals.begin(e.getPlayer()));
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Run this command in game.");
            return true;
        }
        switch (command.getName()) {
            case "soul" -> energyCommand.withdraw(player, args);
            case "souladmin" -> admin.open(player);
            case "souls" -> {
                if (!rituals.active(player)) gui.openList(player);
            }
            case "soulstart" -> {
                if (!player.isOp()) return deny(player);
                store.setStarted();
                int count = 0;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (rituals.needsRitual(p) && !rituals.active(p)) {
                        rituals.begin(p);
                        count++;
                    }
                }
                player.sendMessage(Component.text("Soul selection started for " + count + " player(s). "
                        + "Players who already have a soul keep it.", NamedTextColor.GREEN));
            }
            case "soulpreview" -> {
                if (!player.isOp()) return deny(player);
                actionBar.preview(player);
            }
            default -> { return false; }
        }
        return true;
    }

    private static boolean deny(Player player) {
        player.sendMessage(Component.text("Only operators can use this command.", NamedTextColor.RED));
        return true;
    }
}
