package dev.soulssmp.restoration;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Custom particles: short-lived item displays showing resource-pack textures. Never saved. */
final class Fx {
    private static final class Particle {
        final Display display;
        final Vector velocity;
        int life;

        Particle(Display display, Vector velocity, int life) {
            this.display = display;
            this.velocity = velocity;
            this.life = life;
        }
    }

    private final List<Particle> particles = new ArrayList<>();

    static ItemStack model(String name) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("soulssmp", name));
        item.setItemMeta(meta);
        return item;
    }

    static Transformation size(float x, float y, float z) {
        return new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(x, y, z), new Quaternionf());
    }

    /** A lasting display. The caller removes it. */
    static ItemDisplay display(Location at, ItemStack item, float scale, Display.Billboard billboard) {
        return at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(item);
            d.setBillboard(billboard);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(size(scale, scale, scale));
            d.setTeleportDuration(2);
        });
    }

    void emit(Location at, String model, float scale, int life, Vector velocity) {
        if (particles.size() >= 400 || !at.isChunkLoaded()) return;
        particles.add(new Particle(display(at, model(model), scale, Display.Billboard.CENTER), velocity, life));
    }

    /** A short run of small gold scrambled text. The client animates the scrambling itself. */
    void rune(Location at, int life, Vector velocity) {
        if (particles.size() >= 400 || !at.isChunkLoaded()) return;
        String glyphs = "SOUL".substring(0, 2 + ThreadLocalRandom.current().nextInt(3));
        TextDisplay text = at.getWorld().spawn(at, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.text(Component.text(glyphs, NamedTextColor.GOLD).decorate(TextDecoration.OBFUSCATED));
            d.setBillboard(Display.Billboard.CENTER);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setDefaultBackground(false);
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setTransformation(size(0.5f, 0.5f, 0.5f));
            d.setTeleportDuration(2);
        });
        particles.add(new Particle(text, velocity, life));
    }

    void tick() {
        for (Iterator<Particle> it = particles.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            if (--p.life <= 0 || !p.display.isValid()) {
                p.display.remove();
                it.remove();
            } else if (p.velocity.lengthSquared() > 0) {
                p.display.teleport(p.display.getLocation().add(p.velocity));
            }
        }
    }

    void clear() {
        particles.forEach(p -> p.display.remove());
        particles.clear();
    }
}
