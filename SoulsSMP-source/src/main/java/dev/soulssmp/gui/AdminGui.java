package dev.soulssmp.gui;

import dev.soulssmp.ability.AbilityManager;
import dev.soulssmp.core.Energy;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.SoulType;
import dev.soulssmp.energy.EnergyService;
import dev.soulssmp.item.CustomItems;
import dev.soulssmp.item.SoulItems;
import dev.soulssmp.ritual.RitualManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;

/** /souladmin: player management and the way into the recipe editor. */
public final class AdminGui implements Listener {
    public static final String PERMISSION = "soulssmp.admin";
    private static final long RECENT_MILLIS = 60 * 60 * 1000;
    private static final int PAGE_SIZE = 45;

    private record Input(UUID target, boolean remove) {}

    private final Plugin plugin;
    private final PlayerStore store;
    private final SoulItems souls;
    private final EnergyService energy;
    private final AbilityManager abilities;
    private final RitualManager rituals;
    private final RecipeGui recipeGui;
    /** One pending chat answer per admin. Read from the chat thread. */
    private final Map<UUID, Input> inputs = new ConcurrentHashMap<>();
    /** Which player head or recipe item sits in which slot of each admin's open list. */
    private final Map<UUID, Map<Integer, Object>> slots = new HashMap<>();

    public AdminGui(Plugin plugin, PlayerStore store, SoulItems souls, EnergyService energy,
            AbilityManager abilities, RitualManager rituals, RecipeGui recipeGui) {
        this.plugin = plugin;
        this.store = store;
        this.souls = souls;
        this.energy = energy;
        this.abilities = abilities;
        this.rituals = rituals;
        this.recipeGui = recipeGui;
    }

    public void open(Player admin) {
        if (!admin.hasPermission(PERMISSION)) {
            fail(admin, "You do not have permission to do that.");
            return;
        }
        Menu menu = Menu.of(Menu.Kind.MAIN, null, 27, "Souls Admin");
        menu.getInventory().setItem(11, Menu.button(Material.PLAYER_HEAD, "Players", NamedTextColor.AQUA));
        menu.getInventory().setItem(15, Menu.button(Material.CRAFTING_TABLE, "Crafting Table",
                NamedTextColor.GOLD, "Custom Recipes"));
        admin.openInventory(menu.getInventory());
    }

    private void openPlayers(Player admin, int page) {
        Set<UUID> ids = new LinkedHashSet<>();
        Bukkit.getOnlinePlayers().forEach(p -> ids.add(p.getUniqueId()));
        ids.addAll(store.seenSince(System.currentTimeMillis() - RECENT_MILLIS));
        List<UUID> list = new ArrayList<>(ids);
        int last = Math.max(0, (list.size() - 1) / PAGE_SIZE);
        Menu menu = Menu.of(Menu.Kind.PLAYERS, null, 54, "Players");
        menu.page = Math.max(0, Math.min(page, last));
        Inventory inv = menu.getInventory();
        Map<Integer, Object> map = new HashMap<>();
        for (int i = 0; i < PAGE_SIZE && menu.page * PAGE_SIZE + i < list.size(); i++) {
            UUID id = list.get(menu.page * PAGE_SIZE + i);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(id));
            head.setItemMeta(meta);
            inv.setItem(i, Menu.named(head, store.name(id), NamedTextColor.WHITE,
                    Bukkit.getPlayer(id) != null ? "Online" : "Left within the last hour"));
            map.put(i, id);
        }
        if (menu.page > 0) inv.setItem(45, Menu.button(Material.ARROW, "Previous page", NamedTextColor.YELLOW));
        if (menu.page < last) inv.setItem(53, Menu.button(Material.ARROW, "Next page", NamedTextColor.YELLOW));
        inv.setItem(49, back());
        admin.openInventory(inv);
        slots.put(admin.getUniqueId(), map);
    }

    private void openManage(Player admin, UUID target) {
        Menu menu = Menu.of(Menu.Kind.MANAGE, target, 27, "Manage " + store.name(target));
        Inventory inv = menu.getInventory();
        inv.setItem(10, Menu.button(Material.CLOCK, "Cooldowns", NamedTextColor.AQUA,
                "Current: " + store.multiplier(target) + ".0x"));
        inv.setItem(12, Menu.named(CustomItems.create(CustomItems.FRAGMENT), "Soul Fragments", NamedTextColor.GREEN,
                "Set the amount. Current: " + energy.energy(target) + "/10"));
        inv.setItem(14, Menu.button(Material.BARRIER, "Remove Fragments", NamedTextColor.RED));
        inv.setItem(16, Menu.button(Material.NETHER_STAR, "Soul", NamedTextColor.LIGHT_PURPLE));
        inv.setItem(22, back());
        admin.openInventory(inv);
    }

    private void openCooldowns(Player admin, UUID target) {
        Menu menu = Menu.of(Menu.Kind.COOLDOWNS, target, 27, "Cooldowns");
        int selected = store.multiplier(target);
        for (int m = 1; m <= 10; m++) {
            String what = m == 1 ? "Normal cooldown (Energy tier applies)"
                    : m == 10 ? "No cooldown" : "Cooldowns last 1/" + m + " as long";
            menu.getInventory().setItem(m - 1, Menu.button(
                    m == selected ? Material.LIME_DYE : Material.GRAY_DYE, m + ".0x",
                    m == selected ? NamedTextColor.GREEN : NamedTextColor.WHITE,
                    what, m == selected ? "Selected" : "Click to apply"));
        }
        menu.getInventory().setItem(22, back());
        admin.openInventory(menu.getInventory());
    }

    private ItemStack soulIcon(SoulType type, boolean current) {
        ItemStack icon = souls.create(type, null);
        return Menu.named(icon, type.displayName() + " Soul", current ? NamedTextColor.GREEN : NamedTextColor.WHITE,
                current ? "Currently assigned" : "Shift-click to assign");
    }

    private void openSoul(Player admin, UUID target) {
        Menu menu = Menu.of(Menu.Kind.SOUL, target, 27, "Soul of " + store.name(target));
        SoulType soul = store.soul(target);
        menu.getInventory().setItem(13, soul == null
                ? Menu.button(Material.GRAY_DYE, "No soul yet", NamedTextColor.GRAY, "Click to choose one")
                : Menu.named(souls.create(soul, null), soul.displayName() + " Soul", NamedTextColor.GREEN,
                        "Click to change"));
        menu.getInventory().setItem(22, back());
        admin.openInventory(menu.getInventory());
    }

    private void openPick(Player admin, UUID target) {
        Menu menu = Menu.of(Menu.Kind.PICK, target, 27, "Shift-click a soul");
        SoulType current = store.soul(target);
        for (SoulType type : SoulType.values()) {
            menu.getInventory().setItem(type.ordinal(), soulIcon(type, type == current));
        }
        menu.getInventory().setItem(22, back());
        admin.openInventory(menu.getInventory());
    }

    public void openRecipes(Player admin) {
        Menu menu = Menu.of(Menu.Kind.RECIPES, null, 54, "Custom Recipes");
        Map<Integer, Object> map = new HashMap<>();
        List<String> ids = CustomItems.ids();
        for (int i = 0; i < Math.min(PAGE_SIZE, ids.size()); i++) {
            menu.getInventory().setItem(i, CustomItems.create(ids.get(i)));
            map.put(i, ids.get(i));
        }
        menu.getInventory().setItem(49, back());
        admin.openInventory(menu.getInventory());
        slots.put(admin.getUniqueId(), map);
    }

    private static ItemStack back() { return Menu.button(Material.ARROW, "Back", NamedTextColor.YELLOW); }

    private void assign(Player admin, UUID target, SoulType type) {
        Player online = Bukkit.getPlayer(target);
        if (online != null && rituals.active(online)) {
            fail(admin, "That player is in the soul ritual. Try again when it ends.");
            return;
        }
        store.setSoul(target, type);
        if (online != null) {
            abilities.forget(online);
            // Swaps the old soul item for the new one straight away.
            energy.setEnergy(target, energy.energy(target));
        }
        admin.closeInventory();
        admin.sendMessage(Menu.text(store.name(target) + " now has the " + type.displayName() + " Soul.",
                NamedTextColor.GREEN));
    }

    private void ask(Player admin, UUID target, boolean remove) {
        admin.closeInventory();
        inputs.put(admin.getUniqueId(), new Input(target, remove));
        admin.sendMessage(Menu.text(remove
                ? "Type the amount of fragments to remove from this player (max is 10)."
                : "Type the amount of fragments this player should have (max is 10).", NamedTextColor.YELLOW));
    }

    private void answer(Player admin, Input input, String text) {
        if (!admin.hasPermission(PERMISSION)) {
            fail(admin, "You no longer have permission to do that.");
            return;
        }
        int amount = Energy.parseAmount(text);
        int current = energy.energy(input.target());
        String name = store.name(input.target());
        if (amount < 0) {
            fail(admin, "Cancelled: the amount must be a whole number from 1 to 10.");
        } else if (input.remove() && current - amount < Energy.MIN) {
            fail(admin, "Cancelled: " + name + " has " + current + " and cannot drop below 1.");
        } else {
            energy.setEnergy(input.target(), input.remove() ? current - amount : amount);
            admin.sendMessage(Menu.text(name + " now has " + energy.energy(input.target()) + "/10 Energy.",
                    NamedTextColor.GREEN));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Input input = inputs.remove(e.getPlayer().getUniqueId());
        if (input == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> answer(e.getPlayer(), input, text));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        inputs.remove(e.getPlayer().getUniqueId());
        slots.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Menu menu) || menu.kind == Menu.Kind.EDITOR) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player admin)) return;
        ClickType click = e.getClick();
        boolean shift = click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
        if (click != ClickType.LEFT && !shift) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= menu.getInventory().getSize()) return;
        // Inventories must not be switched from inside the click event.
        Bukkit.getScheduler().runTask(plugin, () -> {
            // A second click in the same tick must not act on a menu that has already changed.
            if (admin.getOpenInventory().getTopInventory().getHolder(false) != menu) return;
            if (!admin.hasPermission(PERMISSION)) {
                admin.closeInventory();
                return;
            }
            clicked(admin, menu, slot, shift);
        });
    }

    private void clicked(Player admin, Menu menu, int slot, boolean shift) {
        Object picked = slots.getOrDefault(admin.getUniqueId(), Map.of()).get(slot);
        UUID target = menu.subject instanceof UUID id ? id : null;
        switch (menu.kind) {
            case MAIN -> {
                if (slot == 11) openPlayers(admin, 0);
                if (slot == 15) openRecipes(admin);
            }
            case PLAYERS -> {
                if (slot == 49) open(admin);
                else if (slot == 45) openPlayers(admin, menu.page - 1);
                else if (slot == 53) openPlayers(admin, menu.page + 1);
                else if (picked instanceof UUID id) openManage(admin, id);
            }
            case MANAGE -> {
                if (slot == 10) openCooldowns(admin, target);
                if (slot == 12) ask(admin, target, false);
                if (slot == 14) ask(admin, target, true);
                if (slot == 16) openSoul(admin, target);
                if (slot == 22) openPlayers(admin, 0);
            }
            case COOLDOWNS -> {
                if (slot == 22) openManage(admin, target);
                else if (slot < 10) {
                    energy.setMultiplier(target, slot + 1);
                    openCooldowns(admin, target);
                }
            }
            case SOUL -> {
                if (slot == 22) openManage(admin, target);
                if (slot == 13) openPick(admin, target);
            }
            case PICK -> {
                if (slot == 22) openSoul(admin, target);
                else if (shift && slot < SoulType.values().length) assign(admin, target, SoulType.values()[slot]);
            }
            case RECIPES -> {
                if (slot == 49) open(admin);
                else if (picked instanceof String id) recipeGui.open(admin, id);
            }
            case EDITOR -> { }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Menu menu && menu.kind != Menu.Kind.EDITOR) {
            e.setCancelled(true);
        }
    }

    public void closeAll() {
        inputs.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) p.closeInventory();
        }
    }

    private static void fail(Player player, String message) {
        player.sendMessage(Menu.text(message, NamedTextColor.RED));
    }
}
