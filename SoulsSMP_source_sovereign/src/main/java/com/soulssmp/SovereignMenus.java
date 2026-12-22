package com.soulssmp;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every Soul Sovereign screen. A screen is a {@link Menu}, so MenuListener already cancels every click, drag, shift-click,
 * hotkey and drop in it: nothing can be taken out or duplicated. On top of that every button re-checks, at click time,
 * that the clicker is still a Sovereign, that the menu they clicked is still the one they have open, and that the target
 * is still online.
 *
 * Flow: item -> Main -> Blessings (heads) -> Player -> Effects | Souls, with a Back button on every screen.
 */
final class SovereignMenus implements Listener {
    private static final int PAGE = 45;

    private record Session(String kind, UUID target, int page, Menu menu) {}

    private static final Map<String, String> DESCRIPTIONS = new HashMap<>();
    static {
        String[][] d = {
                {"speed", "Move faster."}, {"slowness", "Move slower."}, {"haste", "Mine and swing faster."},
                {"mining_fatigue", "Mine and swing slower."}, {"strength", "Deal more melee damage."},
                {"instant_health", "Heal at once."}, {"instant_damage", "Take damage at once."},
                {"jump_boost", "Jump higher."}, {"nausea", "Wobbling, distorted vision."},
                {"regeneration", "Slowly regain health."}, {"resistance", "Take less damage."},
                {"fire_resistance", "Immune to fire and lava."}, {"water_breathing", "Breathe underwater."},
                {"invisibility", "Become invisible."}, {"blindness", "Cannot see far."},
                {"night_vision", "See clearly in the dark."}, {"hunger", "Food drains faster."},
                {"weakness", "Deal less melee damage."}, {"poison", "Lose health over time (not fatal)."},
                {"wither", "Lose health over time (can kill)."}, {"health_boost", "More maximum health."},
                {"absorption", "Extra golden hearts."}, {"saturation", "Instantly restore hunger."},
                {"glowing", "Outlined and visible through walls."}, {"levitation", "Float upward."},
                {"luck", "Better loot."}, {"unluck", "Worse loot."}, {"slow_falling", "Fall slowly, no fall damage."},
                {"conduit_power", "Underwater breathing, vision and mining."}, {"dolphins_grace", "Swim much faster."},
                {"bad_omen", "Starts a raid near a village."}, {"hero_of_the_village", "Villagers give big discounts."},
                {"darkness", "Vision pulses dark."}, {"trial_omen", "Makes trial spawners stronger."},
                {"raid_omen", "Starts a raid when entering a village."}, {"wind_charged", "Bursts of wind when hurt."},
                {"weaving", "Cobwebs spawn when you die."}, {"oozing", "Slimes spawn when you die."},
                {"infested", "Silverfish may spawn when hurt."}};
        for (String[] e : d) DESCRIPTIONS.put(e[0], e[1]);
    }

    private final SoulsPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();       // Sovereigns whose next chat message is a whisper
    private final Set<UUID> processing = ConcurrentHashMap.newKeySet();

    SovereignMenus(SoulsPlugin plugin) { this.plugin = plugin; }

    private String cfgString(String path, String def) { return plugin.getConfig().getString("sovereign." + path, def); }

    /** Forgets everything about one Sovereign (form ended, quit, death). */
    void forget(UUID id) {
        sessions.remove(id);
        pending.remove(id);
        processing.remove(id);
    }

    // ---------------------------------------------------------------- guards

    private boolean allowed(Player p) { return p.isOnline() && plugin.sovereign.isSovereign(p) && SovereignManager.canUse(p); }

    /** Runs at click time: still a Sovereign, still looking at this very menu. */
    private boolean valid(Player p, Menu menu) {
        return allowed(p) && p.getOpenInventory().getTopInventory().getHolder() == menu;
    }

    /** The selected player, or null (after telling the Sovereign and sending them back to the heads). */
    private Player online(Player sovereign, UUID id) {
        Player t = Bukkit.getPlayer(id);
        if (t != null && t.isOnline()) return t;
        Msg.bar(sovereign, Msg.Kind.ERROR, "PLAYER LEFT", "That player is no longer online.");
        openHeads(sovereign, 0);
        return null;
    }

    private static ItemStack button(Material m, String name, String... lore) { return SoulItemManager.icon(m, name, lore); }

    private static String soulLine(PlayerData d) { return d.soul == null ? "&7None yet" : d.soul.display; }

    // ---------------------------------------------------------------- main menu

    void openMain(Player p) {
        if (!allowed(p)) return;
        Menu menu = new Menu(27, "&5&lSoul Sovereign");
        menu.set(11, button(Material.WRITABLE_BOOK, "&d&lAnnounce Whisper", "&7Speak as the Sovereign. Only players within",
                "&710 blocks hear it, as a large message.", "", "&eClick, then type in chat"), c -> {
            if (!valid(p, menu)) return;
            pending.add(p.getUniqueId());
            sessions.remove(p.getUniqueId());
            p.closeInventory();
            Msg.send(p, Msg.Kind.INFO, "ANNOUNCE WHISPER", "Type in chat what you want to say");
            Msg.bar(p, Msg.Kind.INFO, "WHISPER", "Type in chat what you want to say  <dark_gray>(type</dark_gray> <white>" + cfgString("cancel-word", "cancel") + "</white> <dark_gray>to cancel)</dark_gray>");
        });
        menu.set(15, button(Material.NETHER_STAR, "&f&lBlessings", "&7Bless any player who is online:", "&7status effects, cooldowns and Souls.", "", "&eClick to choose a player"), c -> {
            if (valid(p, menu)) openHeads(p, 0);
        });
        remember(p, new Session("main", null, 0, menu));
        menu.open(p);
    }

    private void remember(Player p, Session s) { sessions.put(p.getUniqueId(), s); }

    // ---------------------------------------------------------------- whisper capture

    /**
     * The Sovereign's next chat message is theirs alone: the event is cancelled before anything else can see it, so it
     * never reaches public chat, other plugins' formatting or the console. Only the pending Sovereign is intercepted.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void chat(AsyncChatEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (!pending.contains(id)) return;
        e.setCancelled(true);
        e.viewers().clear();
        if (!processing.add(id)) return;                                  // a second message in the same tick is dropped, never published
        String message = PlainTextComponentSerializer.plainText().serialize(e.message());
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try { submit(p, message); } finally { processing.remove(id); }
        });
    }

    private void submit(Player p, String message) {
        UUID id = p.getUniqueId();
        if (!allowed(p)) { forget(id); return; }
        if (message.trim().equalsIgnoreCase(cfgString("cancel-word", "cancel"))) {
            pending.remove(id);
            Msg.bar(p, Msg.Kind.INFO, "WHISPER CANCELLED", "Nothing was said.");
            openMain(p);
            return;
        }
        boolean anger = plugin.sovereign.mode(p) == SovereignManager.Mode.ANGER;
        if (!plugin.announcer.announce(p, message, anger)) {
            Msg.send(p, Msg.Kind.ERROR, "NOTHING TO SAY", "That message had no characters the Sovereign's font can show. Type again, or <white>" + cfgString("cancel-word", "cancel") + "</white>.");
            return;                                                       // stays pending, still never public
        }
        pending.remove(id);
        openMain(p);
    }

    // ---------------------------------------------------------------- Blessings: online player heads

    private ItemStack head(Player t) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) item.getItemMeta();
        try {
            var profile = t.getPlayerProfile();                             // the real skin, straight from the online player
            boolean hasSkin = profile.getProperties().stream().anyMatch(x -> x.getName().equals("textures"));
            if (hasSkin) meta.setPlayerProfile(profile);
            else meta.setOwningPlayer(t);                                   // lets the client look the skin up; unknown skins show the default head
        } catch (RuntimeException ex) {
            meta.setOwningPlayer(t);
        }
        PlayerData d = plugin.data.get(t.getUniqueId());
        meta.displayName(Text.of("&f&l" + t.getName()));
        meta.lore(List.of(Text.of("&7Soul: " + soulLine(d)), Text.of(""), Text.of("&eClick to manage blessings")));
        item.setItemMeta(meta);
        return item;
    }

    void openHeads(Player p, int page) {
        if (!allowed(p)) return;
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort(Comparator.comparing(x -> x.getName().toLowerCase(Locale.ROOT)));
        int pages = Math.max(1, (online.size() + PAGE - 1) / PAGE);
        int current = Math.max(0, Math.min(page, pages - 1));
        Menu menu = new Menu(54, "&5&lBlessings &8(" + online.size() + " online)");
        for (int i = 0; i < PAGE && current * PAGE + i < online.size(); i++) {
            Player target = online.get(current * PAGE + i);
            UUID id = target.getUniqueId();
            menu.set(i, head(target), c -> {
                if (!valid(p, menu)) return;
                Player t = online(p, id);
                if (t != null) openPlayer(p, id);
            });
        }
        nav(menu, p, current, pages, () -> openMain(p), pg -> openHeads(p, pg));
        remember(p, new Session("heads", null, current, menu));
        menu.open(p);
    }

    /** Previous / Back / Next along the bottom row. */
    private void nav(Menu menu, Player p, int page, int pages, Runnable back, java.util.function.IntConsumer go) {
        if (page > 0) menu.set(45, button(Material.ARROW, "&e\u25C0 Previous page", "&7Page " + page + " of " + pages), c -> { if (valid(p, menu)) go.accept(page - 1); });
        menu.set(49, button(Material.BARRIER, "&c&lBack"), c -> { if (valid(p, menu)) back.run(); });
        menu.set(48, button(Material.PAPER, "&7Page &f" + (page + 1) + "&7 of &f" + pages));
        if (page < pages - 1) menu.set(53, button(Material.ARROW, "&eNext page \u25B6", "&7Page " + (page + 2) + " of " + pages), c -> { if (valid(p, menu)) go.accept(page + 1); });
    }

    // ---------------------------------------------------------------- one player

    void openPlayer(Player p, UUID targetId) {
        Player target = online(p, targetId);
        if (target == null || !allowed(p)) return;
        PlayerData d = plugin.data.get(targetId);
        Menu menu = new Menu(27, "&5&l" + target.getName());
        menu.set(4, head(target));
        menu.set(11, button(Material.TIPPED_ARROW, "&b&lEffects", "&7Give " + target.getName() + " any status effect.", "", "&eClick to open"), c -> {
            if (valid(p, menu) && online(p, targetId) != null) openEffects(p, targetId, 0);
        });
        menu.set(15, button(Material.NETHER_STAR, "&d&lSouls", "&7Current Soul: " + soulLine(d), "&7Cooldown multiplier, reroll and blessing.", "", "&eClick to open"), c -> {
            if (valid(p, menu) && online(p, targetId) != null) openSouls(p, targetId);
        });
        menu.set(22, button(Material.BARRIER, "&c&lBack"), c -> { if (valid(p, menu)) openHeads(p, 0); });
        remember(p, new Session("player", targetId, 0, menu));
        menu.open(p);
    }

    // ---------------------------------------------------------------- effects

    private static List<PotionEffectType> allEffects() {
        List<PotionEffectType> list = new ArrayList<>();
        for (PotionEffectType t : Registry.EFFECT) list.add(t);
        list.sort(Comparator.comparing(t -> t.getKey().getKey()));
        return list;
    }

    private static String pretty(String key) {
        StringBuilder sb = new StringBuilder();
        for (String w : key.split("_")) sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return sb.toString().trim();
    }

    /** Duration (seconds) and amplifier used when an effect is clicked: configurable defaults with per-effect overrides. */
    private int[] settings(PotionEffectType type) {
        String base = "sovereign.effects.overrides." + type.getKey().getKey();
        int seconds = plugin.getConfig().getInt(base + ".seconds", plugin.getConfig().getInt("sovereign.effects.default-seconds", 60));
        int amplifier = plugin.getConfig().getInt(base + ".amplifier", plugin.getConfig().getInt("sovereign.effects.default-amplifier", 0));
        return new int[]{Math.max(1, Math.min(86400, seconds)), Math.max(0, Math.min(255, amplifier))};
    }

    private ItemStack effectIcon(PotionEffectType type) {
        ItemStack item = new ItemStack(Material.TIPPED_ARROW);
        PotionMeta meta = (PotionMeta) item.getItemMeta();
        meta.setColor(type.getColor());
        String key = type.getKey().getKey();
        int[] s = settings(type);
        meta.displayName(Text.of("&f&l" + pretty(key)));
        meta.lore(List.of(Text.of("&7" + DESCRIPTIONS.getOrDefault(key, "Applies the " + pretty(key) + " effect.")), Text.of(""),
                Text.of(type.isInstant() ? "&8Instant effect" : "&8Duration: &7" + s[0] + "s &8Level: &7" + (s[1] + 1)), Text.of("&eClick to apply")));
        meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    void openEffects(Player p, UUID targetId, int page) {
        Player target = online(p, targetId);
        if (target == null || !allowed(p)) return;
        List<PotionEffectType> all = allEffects();
        int pages = Math.max(1, (all.size() + PAGE - 1) / PAGE);
        int current = Math.max(0, Math.min(page, pages - 1));
        Menu menu = new Menu(54, "&5&lEffects &8\u2192 " + target.getName());
        for (int i = 0; i < PAGE && current * PAGE + i < all.size(); i++) {
            PotionEffectType type = all.get(current * PAGE + i);
            menu.set(i, effectIcon(type), c -> {
                if (!valid(p, menu)) return;
                Player t = online(p, targetId);
                if (t != null) applyEffect(p, t, type);
            });
        }
        nav(menu, p, current, pages, () -> openPlayer(p, targetId), pg -> openEffects(p, targetId, pg));
        remember(p, new Session("effects", targetId, current, menu));
        menu.open(p);
    }

    /** Validates the effect and the target, then applies it to the SELECTED player (never to the Sovereign, unless they chose themselves). */
    private void applyEffect(Player sovereign, Player target, PotionEffectType type) {
        if (type == null || Registry.EFFECT.get(type.getKey()) == null || !target.isOnline() || target.isDead()) {
            Msg.bar(sovereign, Msg.Kind.ERROR, "CANNOT APPLY", "That effect or player is not valid right now.");
            return;
        }
        int[] s = settings(type);
        int ticks = type.isInstant() ? 1 : s[0] * 20;
        target.addPotionEffect(new PotionEffect(type, ticks, s[1], false, true, true));
        String name = pretty(type.getKey().getKey());
        Msg.bar(sovereign, Msg.Kind.SUCCESS, "BLESSED", "<white>" + Msg.esc(target.getName()) + "</white> received <white>" + name + "</white>"
                + (type.isInstant() ? "" : " <gray>(" + s[0] + "s, level " + (s[1] + 1) + ")</gray>"));
        if (!target.equals(sovereign)) Msg.bar(target, Msg.Kind.SHARD, "THE SOVEREIGN BLESSES YOU", "You received <white>" + name + "</white>.");
    }

    // ---------------------------------------------------------------- Souls: cooldown multiplier, reroll, blessing

    private static ItemStack cooldownIcon(Player target, PlayerData d) {
        return button(Material.CLOCK, "&e&l" + String.format(Locale.ROOT, "%.1fx", (double) d.cooldownMultiplier) + " Cooldown",
                "&7All of " + target.getName() + "'s Soul ability cooldowns",
                "&7last &f" + d.cooldownMultiplier + "&7 times as long as normal.", "",
                "&8Each click: 1.0x \u2192 2.0x \u2192 ... \u2192 10.0x \u2192 1.0x", "&eClick to raise");
    }

    private static ItemStack blessingIcon(Player target, PlayerData d) {
        return button(d.blessed ? Material.ENCHANTED_BOOK : Material.BOOK, (d.blessed ? "&d&l\u2726 Soul Blessed" : "&7&lSoul Not Blessed"),
                "&7A blessed Soul item shines in its own colour.", "&7Its texture and abilities do not change.", "",
                d.blessed ? "&eClick to remove the blessing" : "&eClick to bless " + target.getName() + "'s Soul");
    }

    void openSouls(Player p, UUID targetId) {
        Player target = online(p, targetId);
        if (target == null || !allowed(p)) return;
        PlayerData d = plugin.data.get(targetId);
        Menu menu = new Menu(27, "&5&lSouls &8\u2192 " + target.getName());
        menu.set(4, head(target));
        menu.set(11, cooldownIcon(target, d), c -> {
            if (!valid(p, menu)) return;
            Player t = online(p, targetId);
            if (t == null) return;
            PlayerData data = plugin.data.get(targetId);
            data.cooldownMultiplier = data.cooldownMultiplier % 10 + 1;          // 1 -> 2 -> ... -> 10 -> 1
            plugin.data.save(data);
            menu.getInventory().setItem(11, cooldownIcon(t, data));              // updated at once, in place
            Msg.bar(p, Msg.Kind.SUCCESS, "COOLDOWN", "<white>" + Msg.esc(t.getName()) + "</white> now has <white>" + String.format(Locale.ROOT, "%.1fx", (double) data.cooldownMultiplier) + "</white> cooldowns.");
        });
        menu.set(13, blessingIcon(target, d), c -> {
            if (!valid(p, menu)) return;
            Player t = online(p, targetId);
            if (t == null) return;
            PlayerData data = plugin.data.get(targetId);
            if (data.soul == null) { Msg.bar(p, Msg.Kind.ERROR, "NO SOUL", Msg.esc(t.getName()) + " has no Soul to bless."); return; }
            data.blessed = !data.blessed;
            plugin.data.save(data);
            plugin.items.sync(t);                                                // swaps the Soul item to/from its shining model
            menu.getInventory().setItem(13, blessingIcon(t, data));
            Msg.bar(p, Msg.Kind.SUCCESS, data.blessed ? "SOUL BLESSED" : "BLESSING REMOVED", "<white>" + Msg.esc(t.getName()) + "</white>'s Soul " + (data.blessed ? "now shines." : "is plain again."));
        });
        menu.set(15, button(Material.ENDER_EYE, "&6&lReroll", "&7Reforge " + target.getName() + "'s Soul into a different one,",
                "&7with the normal Soul Reforger animation.", "", "&eClick to reroll"), c -> {
            if (!valid(p, menu)) return;
            Player t = online(p, targetId);
            if (t == null) return;
            String problem = plugin.reforger.startForced(t);                    // the existing animation; it refuses duplicates itself
            if (problem != null) Msg.bar(p, Msg.Kind.ERROR, "CANNOT REROLL", problem);
            else Msg.bar(p, Msg.Kind.SUCCESS, "REROLL STARTED", "<white>" + Msg.esc(t.getName()) + "</white>'s Soul is being reforged.");
        });
        menu.set(22, button(Material.BARRIER, "&c&lBack"), c -> { if (valid(p, menu)) openPlayer(p, targetId); });
        remember(p, new Session("souls", targetId, 0, menu));
        menu.open(p);
    }

    // ---------------------------------------------------------------- live updates

    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent e) { Bukkit.getScheduler().runTask(plugin, this::refresh); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void quit(PlayerQuitEvent e) {
        UUID gone = e.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> refresh());
        pending.remove(gone);
    }

    /** Redraws the heads for every Sovereign looking at them, and sends anyone viewing a player who left back to the heads. */
    private void refresh() {
        for (Map.Entry<UUID, Session> entry : new ArrayList<>(sessions.entrySet())) {
            Player sovereign = Bukkit.getPlayer(entry.getKey());
            Session s = entry.getValue();
            if (sovereign == null || !valid(sovereign, s.menu())) { sessions.remove(entry.getKey()); continue; }
            if (s.kind().equals("heads")) openHeads(sovereign, s.page());
            else if (s.target() != null && Bukkit.getPlayer(s.target()) == null) {
                Msg.bar(sovereign, Msg.Kind.ERROR, "PLAYER LEFT", "That player is no longer online.");
                openHeads(sovereign, 0);
            }
        }
    }
}
