package dev.soulssmp.recipe;

import dev.soulssmp.item.CustomItems;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Crafter;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.Plugin;

/**
 * Custom recipes in recipes.yml. Each is 9 entries, row by row: "" for empty,
 * "custom:id" for a Souls SMP item, or a Material name.
 */
public final class RecipeManager implements Listener {
    private static final String CUSTOM = "custom:";
    private final Plugin plugin;
    private final File file;
    private final YamlConfiguration yaml = new YamlConfiguration();
    private boolean readable = true;

    public RecipeManager(Plugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "recipes.yml");
    }

    public void load() {
        try {
            if (file.exists()) yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            readable = false;
            plugin.getLogger().log(Level.SEVERE, "recipes.yml is unreadable; recipes are off until it is fixed.", e);
            return;
        }
        for (String id : CustomItems.ids()) {
            try {
                if (get(id) != null) register(id, get(id));
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Skipped the bad recipe for " + id, e);
            }
        }
    }

    /** The saved 3x3 grid, or null. */
    public List<String> get(String id) {
        List<String> grid = yaml.getStringList("recipes." + id);
        return grid.size() == 9 ? grid : null;
    }

    /** The grid entry for an ingredient, or null if it may not be used. */
    public static String entry(ItemStack item) {
        if (item == null || item.getType().isAir()) return "";
        String custom = CustomItems.id(item);
        return custom != null ? CUSTOM + custom : item.getType().name();
    }

    public static ItemStack display(String entry) {
        if (entry.isEmpty()) return null;
        if (entry.startsWith(CUSTOM)) return CustomItems.create(entry.substring(CUSTOM.length()));
        return new ItemStack(Material.valueOf(entry));
    }

    private NamespacedKey key(String id) { return new NamespacedKey(plugin, "recipe_" + id); }

    /** Returns null on success, or the reason the recipe was refused. */
    public String save(String id, List<String> grid, World world) {
        if (!readable) return "recipes.yml is damaged. Fix it and restart first.";
        if (grid.stream().allMatch(String::isEmpty)) return "An empty recipe cannot be saved.";
        List<String> old = get(id);
        Bukkit.removeRecipe(key(id), true);
        ItemStack[] matrix = grid.stream().map(RecipeManager::display).toArray(ItemStack[]::new);
        Recipe clash = Bukkit.getCraftingRecipe(matrix, world);
        if (clash != null) {
            if (old != null) register(id, old);
            String name = clash instanceof Keyed k ? k.getKey().toString() : "another recipe";
            return "Those ingredients already craft " + name + ".";
        }
        if (!register(id, grid)) {
            if (old != null) register(id, old);
            return "The server refused that recipe.";
        }
        yaml.set("recipes." + id, grid);
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save recipes.yml", e);
            return "Recipe works now but could not be written to disk. Check the console.";
        }
        return null;
    }

    private boolean register(String id, List<String> grid) {
        // Trim empty edge rows and columns so the shape keeps its relative positions.
        int top = 3, bottom = -1, left = 3, right = -1;
        for (int i = 0; i < 9; i++) {
            if (grid.get(i).isEmpty()) continue;
            top = Math.min(top, i / 3);
            bottom = Math.max(bottom, i / 3);
            left = Math.min(left, i % 3);
            right = Math.max(right, i % 3);
        }
        if (bottom < 0) return false;
        String[] shape = new String[bottom - top + 1];
        for (int r = top; r <= bottom; r++) {
            StringBuilder row = new StringBuilder();
            for (int c = left; c <= right; c++) {
                row.append(grid.get(r * 3 + c).isEmpty() ? ' ' : (char) ('a' + r * 3 + c));
            }
            shape[r - top] = row.toString();
        }
        ShapedRecipe recipe = new ShapedRecipe(key(id), CustomItems.create(id));
        recipe.shape(shape);
        for (int i = 0; i < 9; i++) {
            String e = grid.get(i);
            if (e.isEmpty()) continue;
            recipe.setIngredient((char) ('a' + i), e.startsWith(CUSTOM)
                    ? new RecipeChoice.ExactChoice(display(e))
                    : new RecipeChoice.MaterialChoice(Material.valueOf(e)));
        }
        Bukkit.removeRecipe(key(id), true);
        return Bukkit.addRecipe(recipe, true);
    }

    /** Custom items only count where a saved recipe asks for them, never as their base material. */
    private boolean allowed(Recipe recipe, ItemStack[] matrix) {
        List<String> used = customs(Arrays.stream(matrix).map(RecipeManager::entry).toList());
        if (recipe instanceof Keyed k && k.getKey().getNamespace().equals(key("x").getNamespace())) {
            List<String> grid = get(k.getKey().getKey().substring("recipe_".length()));
            return grid != null && used.equals(customs(grid));
        }
        return used.isEmpty();
    }

    private static List<String> customs(List<String> entries) {
        return new ArrayList<>(entries.stream().filter(e -> e.startsWith(CUSTOM)).sorted().toList());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent e) {
        if (e.getRecipe() != null && !allowed(e.getRecipe(), e.getInventory().getMatrix())) {
            e.getInventory().setResult(null);
        }
    }

    /** Amethyst shards are an armour trim material; our fragments must not be spent that way. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmithing(PrepareSmithingEvent e) {
        if (Arrays.stream(e.getInventory().getContents()).anyMatch(i -> CustomItems.id(i) != null)) {
            e.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (e.getBlock().getState(false) instanceof Crafter crafter
                && !allowed(e.getRecipe(), crafter.getInventory().getContents())) {
            e.setCancelled(true);
        }
    }
}
