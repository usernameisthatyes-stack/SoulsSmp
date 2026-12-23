package dev.soulssmp.restoration;

import dev.soulssmp.core.Restoration.Phase;
import dev.soulssmp.item.CustomItems;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/** Shrine protection, the book, and /soulshrine. */
public final class RestorationListener implements Listener, CommandExecutor {
    private final RestorationManager manager;
    private final Map<UUID, Integer> lastBook = new HashMap<>();
    private final Map<UUID, Integer> lastHit = new HashMap<>();

    public RestorationListener(RestorationManager manager) { this.manager = manager; }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBook(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick() || e.getHand() == null) return;
        Player player = e.getPlayer();
        ItemStack item = player.getInventory().getItem(e.getHand());
        if (!CustomItems.BOOK.equals(CustomItems.id(item))) return;
        e.setCancelled(true);
        Integer now = Bukkit.getCurrentTick();
        if (now.equals(lastBook.put(player.getUniqueId(), now))) return;
        Block below = player.getLocation().subtract(0, 0.1, 0).getBlock();
        if (manager.start(player, below)) item.setAmount(item.getAmount() - 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!CustomItems.SHRINE.equals(CustomItems.id(e.getItemInHand()))) return;
        if (!manager.register(e.getBlockPlaced())) e.setCancelled(true);
    }

    /** HIGH, so a protection plugin that cancels the break first means it does not count. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block block = e.getBlock();
        if (!manager.isShrine(block)) return;
        Shrine shrine = manager.at(block);
        boolean creative = e.getPlayer().getGameMode() == GameMode.CREATIVE;
        if (shrine != null && shrine.phase == Phase.FINAL) {
            e.setCancelled(true);
            Integer now = Bukkit.getCurrentTick();
            if (!now.equals(lastHit.put(e.getPlayer().getUniqueId(), now))) manager.hit(shrine);
        } else if (!creative || (shrine != null && shrine.phase != Phase.IDLE)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Component.text(creative
                    ? "A ritual is running. Use /soulshrine cancel first."
                    : "The Soul Shrine cannot be broken.", NamedTextColor.RED));
        } else {
            e.setDropItems(false);
            manager.unregister(block);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { e.blockList().removeIf(manager::isShrine); }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) { e.blockList().removeIf(manager::isShrine); }

    @EventHandler(ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent e) {
        if (manager.isShrine(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { manager.join(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { manager.quit(e.getPlayer()); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || !player.hasPermission("soulssmp.admin")) {
            sender.sendMessage(Component.text("Admins only, in game.", NamedTextColor.RED));
            return true;
        }
        String sub = args.length == 1 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "give" -> player.getInventory().addItem(CustomItems.create(CustomItems.SHRINE));
            case "book" -> player.getInventory().addItem(CustomItems.create(CustomItems.BOOK));
            case "cancel" -> player.sendMessage(manager.cancelNear(player)
                    ? Component.text("Ritual canceled.", NamedTextColor.GREEN)
                    : Component.text("No ritual within 8 blocks.", NamedTextColor.RED));
            default -> player.sendMessage(Component.text("/soulshrine give | book | cancel", NamedTextColor.YELLOW));
        }
        return true;
    }
}
