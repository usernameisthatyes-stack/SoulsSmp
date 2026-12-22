package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

public final class SoulsPlugin extends JavaPlugin {
    PlayerDataManager data;
    CooldownManager cooldowns;
    SoulItemManager items;
    SoulInfo info;
    SoulShardManager shards;
    SoulChargeManager charges;
    SoulParticleManager particles;
    SoulSoundManager sounds;
    SoulPassiveManager passives;
    SoulAbilityManager abilities;
    SoulItemListener itemListener;
    FireballManager fireballs;
    AwakeningManager awakening;
    FreezeManager freeze;
    FriendManager friends;
    ColorGlowManager glow;
    SoulsGUI soulsGui;
    RecipeManager recipes;
    ReforgerManager reforger;
    LungeManager lunge;
    TidalChainsManager chains;
    NatureEmbraceManager embrace;
    EchoLocationManager echo;
    ManipulationManager manip;
    SoulRecipesGUI recipesGui;
    SoulAdminGUI adminGui;
    SovereignManager sovereign;
    SovereignAnnouncer announcer;
    SovereignMenus sovereignMenus;
    private int barRefresh = 40;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateShardConfig();
        migrateSoulConfig();
        Msg.setBarFont(getConfig().getBoolean("bar.small-text", true) ? getConfig().getString("bar.font", "soulssmp:small") : null);
        data = new PlayerDataManager(this);
        cooldowns = new CooldownManager(this);
        info = new SoulInfo(this);
        items = new SoulItemManager(this);
        shards = new SoulShardManager(this);
        charges = new SoulChargeManager(this);
        particles = new SoulParticleManager(this);
        sounds = new SoulSoundManager(this);
        passives = new SoulPassiveManager(this);
        abilities = new SoulAbilityManager(this);
        itemListener = new SoulItemListener(this);
        fireballs = new FireballManager(this);
        awakening = new AwakeningManager(this);
        freeze = new FreezeManager(this);
        friends = new FriendManager(this);
        glow = new ColorGlowManager(this);
        soulsGui = new SoulsGUI(this);
        recipes = new RecipeManager(this);
        reforger = new ReforgerManager(this);
        lunge = new LungeManager(this);
        chains = new TidalChainsManager(this);
        embrace = new NatureEmbraceManager(this);
        echo = new EchoLocationManager(this);
        manip = new ManipulationManager(this);
        recipesGui = new SoulRecipesGUI(this);
        adminGui = new SoulAdminGUI(this);
        sovereign = new SovereignManager(this);
        announcer = new SovereignAnnouncer(this);
        sovereignMenus = new SovereignMenus(this);

        for (Listener l : new Listener[]{new MenuListener(this), shards, passives, abilities, itemListener,
                fireballs, awakening, recipes, freeze, reforger, lunge, embrace, echo, manip, sovereign, sovereignMenus}) {
            Bukkit.getPluginManager().registerEvents(l, this);
        }
        barRefresh = Math.max(10, getConfig().getInt("bar.refresh-ticks", 40) / 5 * 5);
        recipes.load();
        reforger.loadRecipe();
        for (Player p : Bukkit.getOnlinePlayers()) join(p);
        Bukkit.getScheduler().runTaskTimer(this, new Runnable() {
            long ticks;
            @Override public void run() {
                ticks += 5;
                for (Player p : Bukkit.getOnlinePlayers()) {
                    freeze.tick(p);
                    if (p.isDead()) continue;
                    passives.tick(p, ticks);
                    if (ticks % 10 == 0) lunge.sweep(p);
                    if (ticks % barRefresh == 0) charges.showBar(p);   // keeps the Soul Fragment bar visible
                    if (ticks % 100 == 0) {          // every 5 seconds: sign new fragments, return waiting items
                        shards.stamp(p);
                        shards.flushReturns(p);
                    }
                }
                passives.tickGlobal(ticks);
            }
        }, 5L, 5L);
    }

    /**
     * Soul Shards used to be spent by abilities and cut cooldowns by only 0.9 - 6%. If an old config still holds
     * that shipped table, replace it with the new one so upgrading without deleting config.yml works.
     */
    private void migrateShardConfig() {
        String path = "shards.cooldown-reduction-percent.";
        if (getConfig().getDouble(path + "1", -1) == 0.9 && getConfig().getDouble(path + "5", -1) == 6) {
            double[] table = SoulShardManager.DEFAULT_REDUCTION;
            for (int i = 0; i < table.length; i++) getConfig().set(path + i, table[i]);
            saveConfig();
            getLogger().info("Updated shards.cooldown-reduction-percent to the new defaults (4/8/12/16/20%).");
        }
    }

    /** Config versions: 2 = Complete Soul Ability & Lore Update, 3 = Tidal Chains and Nature's Embrace, 4 = Ward Echo Location and the Manipulation Soul. */
    private static final int CONFIG_VERSION = 4;

    private void forceDefaults(String... keys) {
        var defaults = getConfig().getDefaults();
        if (defaults == null) return;
        for (String key : keys) if (defaults.contains(key)) getConfig().set(key, defaults.get(key));
    }

    /** Each step runs once, so settings an administrator changed afterwards are never overwritten again. */
    private void migrateSoulConfig() {
        int version = getConfig().getInt("config-version", 1);
        if (version >= CONFIG_VERSION) return;
        if (version < 2) {
            forceDefaults("souls.tuft.cooldown", "souls.flame.cooldown", "souls.ward.cooldown", "souls.life.surge-health",
                    "souls.flame.ember-chance", "souls.flame.ember-seconds", "souls.flame.fireball.damage-min",
                    "souls.flame.fireball.damage-max", "souls.speed.slow-radius", "souls.speed.slow-seconds", "souls.speed.slow-amplifier",
                    "souls.frost.biome-damage-reduction", "souls.frost.biome-attack-speed");
            for (String old : new String[]{"souls.frost.touch-chance", "souls.frost.touch-duration", "souls.frost.touch-cooldown",
                    "souls.frost.guard-reduction", "souls.frost.biome-damage-bonus", "souls.tuft.fall-reduction",
                    "souls.tuft.mace-damage-reduction", "souls.tuft.sprint-speed-bonus", "souls.speed.duration",
                    "souls.speed.water-efficiency", "souls.flame.burning-bonus", "souls.flame.volcanic-bonus",
                    "souls.flame.fireball.damage", "souls.ward.shield-duration", "souls.ward.shield-reduction", "souls.ward.dread"}) {
                getConfig().set(old, null);
            }
        }
        if (version < 3) {
            forceDefaults("souls.tide.range", "souls.life.cooldown", "souls.life.bonus-health",
                    "souls.life.embrace.radius", "souls.life.embrace.duration", "souls.life.embrace.interrupted-seconds",
                    "souls.life.embrace.cooldown-success", "souls.life.embrace.cooldown-interrupted");
            for (String old : new String[]{"souls.tide.undertow-damage-close", "souls.tide.undertow-damage-far", "souls.tide.close-range",
                    "souls.tide.undertow-damage", "souls.life.surge-health", "souls.life.surge-seconds", "souls.life.bloom-radius",
                    "souls.life.bonemeal", "souls.life.bonemeal-blocks"}) {
                getConfig().set(old, null);
            }
        }
        if (version < 4) {
            forceDefaults("souls.ward.cooldown", "souls.ward.focus.cooldown", "souls.ward.focus.duration", "souls.ward.focus.radius",
                    "souls.ward.focus.interval-seconds");
        }
        getConfig().set("config-version", CONFIG_VERSION);
        saveConfig();
        getLogger().info("Updated config.yml to the latest Soul ability defaults (version " + CONFIG_VERSION + ").");
    }

    @Override
    public void onDisable() {
        if (data == null) return;
        if (sovereign != null) sovereign.shutdown();      // hides, displays, items and invisibility are all undone first
        if (announcer != null) announcer.shutdown();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
            awakening.abort(p);
            reforger.quit(p);
            passives.clear(p);
        }
        reforger.unregister();
        lunge.clearAll();
        chains.shutdown();
        embrace.shutdown();
        echo.shutdown();
        manip.shutdown();
        fireballs.removeAll();
        freeze.releaseAll();
        glow.restoreAll();
        recipes.unregisterAll();
        shards.registry.save();
        data.saveAll();
    }

    /** Called on join, respawn and enable. */
    void join(Player p) {
        PlayerData d = data.get(p.getUniqueId());
        awakening.restore(p);        // recovers from a crash during an animation
        reforger.recover(p);         // finishes a Soul Reforger that was interrupted
        items.sync(p);
        shards.stamp(p);
        shards.flushReturns(p);
        passives.refresh(p);
        manip.join(p);
        charges.showBar(p);
        if (awakening.started() && !d.awakened) {
            // Give the client a moment to load before the animation starts.
            Bukkit.getScheduler().runTaskLater(this, () -> awakening.begin(p), 40L);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName();
        if (name.equals("soverign")) {              // spelled exactly like this on purpose; permissions are checked inside
            sovereign.command(sender, args);
            return true;
        }
        // Player commands: no permission needed.
        if (name.equals("soul") || name.equals("souls") || name.equals("friend") || name.equals("withdraw") || name.equals("shapeshift")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("This command can only be used by players.");
                return true;
            }
            switch (name) {
                case "soul" -> {
                    items.sync(p);          // gives back a missing Soul without moving an existing one
                    shards.flushReturns(p);
                    itemListener.openInfo(p);
                }
                case "souls" -> soulsGui.openMain(p);
                case "withdraw" -> withdraw(p, args);
                case "shapeshift" -> manip.select(p, args);
                default -> friends.command(p, args);
            }
            return true;
        }
        if (sender instanceof Player p && !isAdmin(p)) {
            Msg.noPermission(p);
            return true;
        }
        if (name.equals("reroll") || name.equals("soulfragment")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("This command can only be used by players.");
                return true;
            }
            if (name.equals("reroll")) {
                String problem = reforger.startCommand(p);
                if (problem != null) Msg.send(p, Msg.Kind.ERROR, "CANNOT REROLL", problem);
                else Msg.send(p, Msg.Kind.SUCCESS, "SOUL REFORGE", "Your Soul is being reforged.");
            } else {
                // The normal Soul Fragment item, registered in the ledger like any other fragment.
                var left = p.getInventory().addItem(shards.mint(p.getUniqueId(), 1));
                PlayerData d = data.get(p.getUniqueId());
                left.values().forEach(d.pendingReturns::add);
                data.save(d);
                Msg.send(p, Msg.Kind.SUCCESS, "SOUL FRAGMENT", left.isEmpty() ? "You received <white>1 Soul Fragment</white>."
                        : "Your inventory is full. The <white>Soul Fragment</white> will be handed over when there is room.");
            }
            return true;
        }
        if (name.equals("soulstart")) {
            Msg.send(sender, Msg.Kind.SUCCESS, "SOUL AWAKENING", "The awakening is now active. Started for <white>" + awakening.startEvent() + "</white> player(s).");
        } else if (sender instanceof Player p) {
            if (name.equals("soulsadmin")) adminGui.openPlayers(p, 0);
            else recipesGui.openMain(p, null);
        }
        return true;
    }

    /**
     * /withdraw [amount]: turns Soul Fragment charges into items. At least 1 charge always stays with the player.
     * The amount must be a plain whole number from 1 up; anything else (-1, 0, 2.5, text, huge numbers) is refused.
     * The charges are taken and saved BEFORE the items are created, all on the main thread, so nothing can be duplicated.
     */
    private void withdraw(Player p, String[] args) {
        PlayerData d = data.get(p.getUniqueId());
        if (d.soul == null || !d.awakened) {
            Msg.send(p, Msg.Kind.ERROR, "NO SOUL", "Your Soul must awaken first.");
            return;
        }
        if (args.length > 1) {
            Msg.send(p, Msg.Kind.ERROR, "USAGE", "Use <white>/withdraw [amount]</white>.");
            return;
        }
        int amount = 1;
        if (args.length == 1) {
            String raw = args[0].trim();
            if (!raw.matches("[0-9]{1,3}")) {
                Msg.send(p, Msg.Kind.ERROR, "INVALID AMOUNT", "Enter a whole number of <white>1</white> or more.");
                return;
            }
            amount = Integer.parseInt(raw);
        }
        if (amount < 1) {
            Msg.send(p, Msg.Kind.ERROR, "INVALID AMOUNT", "Enter a whole number of <white>1</white> or more.");
            return;
        }
        long now = System.currentTimeMillis();
        if (now - d.lastWithdraw < 1000) return;
        int available = d.shards - 1;                      // one charge always stays
        if (available < 1) {
            Msg.send(p, Msg.Kind.ERROR, "CANNOT WITHDRAW", "You must keep at least <white>1 Soul Fragment</white>.");
            return;
        }
        if (amount > available) {
            Msg.send(p, Msg.Kind.ERROR, "NOT ENOUGH", "You can withdraw at most <white>" + available + "</white> (you must keep 1).");
            return;
        }
        d.lastWithdraw = now;
        charges.set(p, d.shards - amount);                 // charges are removed and saved first
        shards.giveOrQueue(p, shards.mint(p.getUniqueId(), amount));
        Msg.send(p, Msg.Kind.SUCCESS, "SOUL FRAGMENT", "You withdrew <white>" + amount + " Soul Fragment" + (amount == 1 ? "" : "s")
                + "</white>. You now hold <white>" + data.get(p.getUniqueId()).shards + "/" + SoulChargeManager.MAX + "</white>.");
    }

    @Override
    public java.util.List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equals("soverign")) return sovereign.tab(sender, args);
        return super.onTabComplete(sender, command, alias, args);
    }

    static boolean isAdmin(Player p) {
        return p.isOp() || p.hasPermission("soulssmp.admin");
    }
}
