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
    SoulRecipesGUI recipesGui;
    SoulAdminGUI adminGui;
    private int barRefresh = 40;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateShardConfig();
        Msg.setBarFont(getConfig().getBoolean("bar.small-text", true) ? getConfig().getString("bar.font", "soulssmp:small") : null);
        data = new PlayerDataManager(this);
        cooldowns = new CooldownManager(this);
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
        recipesGui = new SoulRecipesGUI(this);
        adminGui = new SoulAdminGUI(this);

        for (Listener l : new Listener[]{new MenuListener(this), shards, passives, abilities, itemListener,
                fireballs, awakening, recipes, freeze, reforger}) {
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
                    if (ticks % barRefresh == 0) charges.showBar(p);   // keeps the Soul Shard bar visible
                    if (ticks % 100 == 0) {          // every 5 seconds: sign new shards, return waiting items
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

    @Override
    public void onDisable() {
        if (data == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
            awakening.abort(p);
            reforger.quit(p);
            passives.clear(p);
        }
        reforger.unregister();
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
        charges.showBar(p);
        if (awakening.started() && !d.awakened) {
            // Give the client a moment to load before the animation starts.
            Bukkit.getScheduler().runTaskLater(this, () -> awakening.begin(p), 40L);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName();
        // Player commands: no permission needed.
        if (name.equals("soul") || name.equals("souls") || name.equals("friend")) {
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
                default -> friends.command(p, args);
            }
            return true;
        }
        if (sender instanceof Player p && !isAdmin(p)) {
            Msg.noPermission(p);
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

    static boolean isAdmin(Player p) {
        return p.isOp() || p.hasPermission("soulssmp.admin");
    }
}
