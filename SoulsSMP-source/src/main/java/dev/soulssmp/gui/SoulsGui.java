package dev.soulssmp.gui;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.item.SoulItems;
import dev.soulssmp.soul.Ability;
import dev.soulssmp.soul.Passive;
import dev.soulssmp.soul.Soul;
import dev.soulssmp.soul.SoulRegistry;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

/** The read-only /souls menu. */
public final class SoulsGui implements Listener {
    /** Three rows of three, with a gap between neighbours both ways. */
    private static final int[] SOUL_SLOTS = {11, 13, 15, 29, 31, 33, 47, 49, 51};
    private static final int LIST_CLOSE = 53;
    private static final int BACK = 45;
    private static final int PAGE_CLOSE = 53;

    /** @param soul null for the list page */
    private static final class Page implements InventoryHolder {
        final SoulType soul;
        Inventory inventory;
        Page(SoulType soul) { this.soul = soul; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private final Plugin plugin;
    private final SoulItems items;
    private final SoulRegistry registry;

    public SoulsGui(Plugin plugin, SoulItems items, SoulRegistry registry) {
        this.plugin = plugin;
        this.items = items;
        this.registry = registry;
    }

    public void openList(Player player) {
        Page page = page(null, Component.text("Souls", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
        for (int i = 0; i < SOUL_SLOTS.length; i++) {
            SoulType type = SoulType.values()[i];
            ItemStack icon = items.create(type, null);
            ItemMeta meta = icon.getItemMeta();
            meta.lore(List.of(line("Click for information", NamedTextColor.GRAY)));
            icon.setItemMeta(meta);
            page.inventory.setItem(SOUL_SLOTS[i], icon);
        }
        page.inventory.setItem(LIST_CLOSE, button(Material.BARRIER, "Close", NamedTextColor.RED, List.of()));
        player.openInventory(page.inventory);
    }

    private void openInfo(Player player, SoulType type) {
        Soul soul = registry.get(type);
        Page page = page(type, Component.text(type.displayName() + " Soul", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD));
        Inventory inv = page.inventory;
        ItemStack head = items.create(type, null);
        ItemMeta meta = head.getItemMeta();
        meta.lore(List.of(line(type.description(), NamedTextColor.GRAY)));
        head.setItemMeta(meta);
        inv.setItem(4, head);

        List<Component> passives = new ArrayList<>();
        for (Passive p : soul.passives()) {
            passives.add(line(p.name(), NamedTextColor.WHITE));
            passives.add(line(p.description(), NamedTextColor.GRAY));
        }
        inv.setItem(20, button(Material.FEATHER, "Passives", NamedTextColor.GREEN, orSoon(passives)));

        List<Component> abilities = new ArrayList<>();
        List<Component> controls = new ArrayList<>();
        for (Ability a : soul.abilities()) {
            abilities.add(line(a.name(), NamedTextColor.WHITE));
            abilities.add(line(a.description(), NamedTextColor.GRAY));
            controls.add(line(a.name() + ": " + a.trigger().label() + ", " + a.cooldown().toSeconds()
                    + "s cooldown", NamedTextColor.GRAY));
        }
        inv.setItem(22, button(Material.BLAZE_POWDER, "Abilities", NamedTextColor.GOLD, orSoon(abilities)));

        List<Component> weaknesses = new ArrayList<>();
        type.weaknesses().forEach(w -> weaknesses.add(line(w, NamedTextColor.GRAY)));
        inv.setItem(24, button(Material.FERMENTED_SPIDER_EYE, "Weaknesses", NamedTextColor.RED, orSoon(weaknesses)));
        inv.setItem(31, button(Material.CLOCK, "Cooldowns and controls", NamedTextColor.AQUA, orSoon(controls)));
        inv.setItem(BACK, button(Material.ARROW, "Back", NamedTextColor.YELLOW, List.of()));
        inv.setItem(PAGE_CLOSE, button(Material.BARRIER, "Close", NamedTextColor.RED, List.of()));
        player.openInventory(inv);
    }

    private static List<Component> orSoon(List<Component> lines) {
        return lines.isEmpty() ? List.of(line("Not revealed yet", NamedTextColor.DARK_GRAY)) : lines;
    }

    private static Page page(SoulType soul, Component title) {
        Page page = new Page(soul);
        page.inventory = Bukkit.createInventory(page, 54, title);
        ItemStack pane = button(Material.BLACK_STAINED_GLASS_PANE, " ", TextColor.color(0), List.of());
        for (int i = 0; i < 54; i++) page.inventory.setItem(i, pane);
        return page;
    }

    private static Component line(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack button(Material material, String name, TextColor color, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(line(name, color));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** Cancels every click while the menu is open, including clicks in the player's own inventory. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Page page)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player) || e.getClick() != ClickType.LEFT) return;
        int slot = e.getRawSlot();
        Runnable next = null;
        if (page.soul == null) {
            if (slot == LIST_CLOSE) next = player::closeInventory;
            for (int i = 0; i < SOUL_SLOTS.length; i++) {
                SoulType type = SoulType.values()[i];
                if (slot == SOUL_SLOTS[i]) next = () -> openInfo(player, type);
            }
        } else if (slot == BACK) {
            next = () -> openList(player);
        } else if (slot == PAGE_CLOSE) {
            next = player::closeInventory;
        }
        // Inventories must not be switched from inside the click event.
        if (next != null) Bukkit.getScheduler().runTask(plugin, next);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Page) e.setCancelled(true);
    }

    public void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Page) p.closeInventory();
        }
    }
}
