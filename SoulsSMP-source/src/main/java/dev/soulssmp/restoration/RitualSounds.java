package dev.soulssmp.restoration;

import java.util.List;
import java.util.Map;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Ritual sound cues, layered from the game's own recordings. Each line is
 * one layer: sound, volume, pitch, delay in ticks. Edit freely to taste.
 */
final class RitualSounds {
    private RitualSounds() {}

    private record Layer(String sound, float volume, float pitch, int delay) {}

    private static Layer l(String sound, double volume, double pitch, int delay) {
        return new Layer(sound, (float) volume, (float) pitch, delay);
    }

    static final Map<String, List<Layer>> CUES = Map.ofEntries(
            // The book tears out of the hand: pages, a spell, then a crack of thunder.
            Map.entry("book", List.of(l("item.book.page_turn", 1.5, 0.6, 0), l("item.book.page_turn", 1.5, 0.9, 2),
                    l("item.book.page_turn", 1.5, 1.2, 4), l("entity.evoker.cast_spell", 1.5, 0.7, 0),
                    l("entity.firework_rocket.large_blast", 1.5, 0.6, 5), l("item.trident.thunder", 1.0, 1.4, 6))),
            Map.entry("deposit", List.of(l("block.end_portal_frame.fill", 1.5, 0.8, 0),
                    l("block.respawn_anchor.charge", 1.2, 0.8, 2), l("block.amethyst_block.resonate", 2.0, 0.7, 4))),
            // The shrine wakes.
            Map.entry("start", List.of(l("block.end_portal.spawn", 1.5, 0.8, 0),
                    l("block.beacon.activate", 3.0, 0.5, 0), l("entity.lightning_bolt.thunder", 2.0, 0.6, 4),
                    l("entity.warden.sonic_charge", 2.0, 0.6, 8), l("block.bell.resonate", 2.0, 0.5, 20))),
            Map.entry("pop", List.of(l("block.respawn_anchor.charge", 1.2, 0.9, 0),
                    l("entity.illusioner.mirror_move", 1.0, 1.1, 0), l("block.amethyst_block.chime", 2.0, 0.8, 3))),
            Map.entry("hum", List.of(l("block.beacon.ambient", 2.0, 0.6, 0), l("block.conduit.ambient", 1.5, 0.6, 0))),
            Map.entry("heartbeat", List.of(l("entity.warden.heartbeat", 2.5, 0.8, 0))),
            // Countdown riser, starting before the souls begin to enter.
            Map.entry("riser", List.of(l("block.portal.trigger", 1.0, 1.3, 0),
                    l("entity.warden.sonic_charge", 2.0, 0.8, 30), l("block.bell.resonate", 2.0, 0.8, 40))),
            Map.entry("hit", List.of(l("block.respawn_anchor.deplete", 1.5, 0.7, 0),
                    l("block.anvil.land", 0.6, 0.5, 0), l("block.deepslate.break", 2.0, 0.6, 0))),
            Map.entry("critical", List.of(l("block.bell.use", 2.5, 0.5, 0), l("block.bell.use", 2.5, 0.5, 12),
                    l("block.bell.use", 2.5, 0.5, 24), l("entity.warden.angry", 2.0, 0.8, 4),
                    l("entity.wither.ambient", 1.5, 0.6, 16))),
            // Destroyed: blast, lightning, the beacon dying, then a distant rumble.
            Map.entry("explode", List.of(l("entity.generic.explode", 4.0, 0.6, 0),
                    l("entity.lightning_bolt.impact", 3.0, 0.5, 0), l("block.beacon.deactivate", 3.0, 0.5, 4),
                    l("entity.wither.death", 1.5, 0.6, 6), l("entity.generic.explode", 3.0, 0.5, 8),
                    l("entity.lightning_bolt.thunder", 3.0, 0.5, 14))),
            Map.entry("enter", List.of(l("item.trident.return", 2.0, 0.6, 0),
                    l("entity.enderman.teleport", 1.0, 0.6, 3), l("block.end_portal_frame.fill", 1.5, 1.2, 5))),
            Map.entry("restore", List.of(l("item.totem.use", 2.0, 0.9, 0), l("block.beacon.power_select", 3.0, 0.7, 0),
                    l("entity.lightning_bolt.thunder", 1.5, 1.2, 2), l("ui.toast.challenge_complete", 2.0, 0.9, 16),
                    l("block.amethyst_block.resonate", 2.0, 1.2, 24))));

    /** Cuts the long cues. Only these sounds on the ritual's channel, so jukeboxes keep playing. */
    static void stop(Player player) {
        for (String cue : List.of("start", "hum", "riser", "critical")) {
            for (Layer layer : CUES.get(cue)) {
                player.stopSound(SoundStop.namedOnSource(Key.key("minecraft", layer.sound()), Sound.Source.RECORD));
            }
        }
    }

    /** @param lift added to every pitch, so repeated cues can climb */
    static void play(Plugin plugin, Location at, String cue, float lift) {
        for (Layer layer : CUES.get(cue)) {
            Runnable sound = () -> at.getWorld().playSound(at, "minecraft:" + layer.sound(), SoundCategory.RECORDS,
                    layer.volume(), Math.max(0.5f, Math.min(2f, layer.pitch() + lift)));
            if (layer.delay() == 0) sound.run();
            else Bukkit.getScheduler().runTaskLater(plugin, sound, layer.delay());
        }
    }
}
