package com.soulssmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Sounds use the Paper Sound API. The shard and activation sounds are configurable
 * (sound, volume, pitch) under sounds.events in config.yml; the defaults below are used for
 * anything missing or misspelled. A repeat guard stops identical sounds from piling up.
 */
final class SoulSoundManager {
    private record Spec(Sound sound, float volume, float pitch) {}
    private record Tone(String key, float pitch, float volume) {}

    private static final Map<String, Spec> DEFAULTS = new HashMap<>();
    /** Personal feedback: only the player hears these. */
    private static final Set<String> PRIVATE = Set.of("shard-restore", "shard-click", "shard-consume", "shard-max", "shard-insufficient");
    private static final Map<String, Tone[]> TABLE = new HashMap<>();

    private static void def(String id, Sound sound, float volume, float pitch) { DEFAULTS.put(id, new Spec(sound, volume, pitch)); }

    private static void put(String id, Tone... tones) { TABLE.put(id, tones); }

    private static Tone t(String key, float pitch, float volume) { return new Tone(key, pitch, volume); }

    static {
        def("shard-restore", Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
        def("shard-click", Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.4f);
        def("shard-consume", Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.8f, 1.0f);
        def("shard-max", Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
        def("shard-insufficient", Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.5f);
        def("ability-activate", Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.0f);
        def("soul-activation.life", Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.0f);
        def("soul-activation.frost", Sound.BLOCK_GLASS_BREAK, 0.7f, 1.4f);
        def("soul-activation.flame", Sound.ITEM_FIRECHARGE_USE, 0.7f, 0.9f);
        def("soul-activation.ward", Sound.BLOCK_BEACON_POWER_SELECT, 0.7f, 1.0f);
        def("soul-activation.speed", Sound.ENTITY_BREEZE_WIND_BURST, 0.7f, 1.3f);
        def("soul-activation.tuft", Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f, 1.3f);
        def("soul-activation.determination", Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.6f, 0.6f);
        def("soul-activation.tide", Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 0.5f, 0.9f);
        def("featherfall", Sound.ENTITY_PHANTOM_FLAP, 0.25f, 2.0f);

        // Passives and impacts that have no configurable entry: "<SOUL>.<name>"
        put("FROST.touch", t("entity.player.hurt_freeze", 1.4f, 0.6f));
        put("FROST.zero", t("block.amethyst_block.chime", 1.9f, 0.3f));
        put("FROST.guard", t("block.glass.hit", 1.6f, 0.4f));
        put("FROST.freeze", t("block.glass.break", 0.9f, 0.5f));
        put("TUFT.doublejump", t("entity.bat.takeoff", 1.5f, 0.5f));
        put("TUFT.dashmove", t("entity.parrot.fly", 1.3f, 0.25f));
        put("TUFT.landing", t("block.wool.fall", 1.2f, 0.5f));
        put("TUFT.windrunner", t("block.wool.step", 1.6f, 0.3f));
        put("DETERMINATION.unbroken", t("entity.warden.heartbeat", 0.8f, 0.8f));
        put("DETERMINATION.laststand", t("block.beacon.deactivate", 0.6f, 0.4f));
        put("DETERMINATION.strike", t("entity.player.attack.crit", 0.7f, 0.6f));
        put("SPEED.quickstep", t("block.lever.click", 1.9f, 0.3f));
        put("SPEED.aquatic", t("block.amethyst_block.chime", 1.6f, 0.3f));
        put("SPEED.haste", t("block.beacon.ambient", 2.0f, 0.3f));
        put("LIFE.essence", t("block.amethyst_block.resonate", 1.2f, 0.5f));
        put("LIFE.vitality", t("block.azalea_leaves.place", 1.3f, 0.4f));
        put("LIFE.recovery", t("block.moss.place", 1.3f, 0.4f));
        put("TIDE.grace", t("block.bubble_column.upwards_inside", 1.3f, 0.3f));
        put("TIDE.breath", t("block.bubble_column.upwards_ambient", 1.0f, 0.3f));
        put("TIDE.rhythm", t("block.water.ambient", 1.4f, 0.3f));
        put("TIDE.hit", t("entity.generic.splash", 1.1f, 0.6f));
        put("FLAME.ember", t("block.fire.ambient", 1.6f, 0.4f));
        put("FLAME.spirit", t("block.fire.ambient", 1.2f, 0.3f));
        put("FLAME.volcanic", t("block.lava.pop", 0.8f, 0.3f));
        put("FLAME.explosion", t("entity.generic.explode", 0.9f, 0.8f));
        put("WARD.guardian", t("block.note_block.bell", 1.6f, 0.4f));
        put("WARD.reinforced", t("block.beacon.power_select", 0.6f, 0.4f));
        put("WARD.steadfast", t("item.shield.block", 1.4f, 0.5f));
        put("WARD.dread", t("entity.warden.sonic_charge", 0.8f, 0.6f));
        put("LIFE.restoration", t("block.amethyst_block.resonate", 1.0f, 0.7f), t("block.moss.place", 1.1f, 0.5f));
        put("TIDE.chains", t("entity.fishing_bobber.throw", 1.0f, 0.7f), t("item.trident.throw", 0.8f, 1.3f));
        put("TIDE.chainhit", t("item.trident.hit", 1.0f, 0.8f), t("entity.generic.splash", 1.0f, 0.8f), t("block.chain.place", 1.0f, 0.7f));
        put("TIDE.chainpull", t("block.chain.step", 0.8f, 0.7f), t("block.water.ambient", 0.8f, 1.2f));
        put("LIFE.embrace", t("block.moss.place", 1.0f, 0.6f), t("block.amethyst_block.resonate", 1.0f, 1.2f), t("block.grass.break", 1.0f, 0.7f));
    }

    private final SoulsPlugin plugin;
    private final Map<String, Spec> events = new HashMap<>();
    private final Map<String, Integer> lastPlayed = new HashMap<>();

    SoulSoundManager(SoulsPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    /** Defaults first, then anything valid from config.yml on top. */
    void reload() {
        events.clear();
        events.putAll(DEFAULTS);
        var section = plugin.getConfig().getConfigurationSection("sounds.events");
        if (section == null) return;
        for (String path : section.getKeys(true)) {
            if (!path.endsWith(".sound")) continue;
            String id = path.substring(0, path.length() - ".sound".length());
            Spec base = events.get(id);
            String name = section.getString(path, "");
            Sound sound = lookup(name);
            if (sound == null) {
                plugin.getLogger().warning("Unknown sound '" + name + "' for sounds.events." + id + "; using the default.");
                continue;
            }
            float volume = (float) section.getDouble(id + ".volume", base == null ? 0.7 : base.volume);
            float pitch = (float) section.getDouble(id + ".pitch", base == null ? 1.0 : base.pitch);
            events.put(id, new Spec(sound, Math.max(0f, Math.min(2f, volume)), Math.max(0.5f, Math.min(2f, pitch))));
        }
    }

    /** Sound constants are static fields of org.bukkit.Sound (BLOCK_BEACON_ACTIVATE and so on). */
    private static Sound lookup(String name) {
        try {
            Object value = Sound.class.getField(name.trim().toUpperCase(java.util.Locale.ROOT)).get(null);
            return value instanceof Sound s ? s : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private float master() { return (float) plugin.getConfig().getDouble("sounds.volume", 0.8); }

    /** True if the same sound was already played for this player a moment ago. */
    private boolean tooSoon(Player p, String id) {
        int now = Bukkit.getCurrentTick();
        int gap = Math.max(0, plugin.getConfig().getInt("sounds.min-gap-ticks", 4));
        String key = p.getUniqueId() + "|" + id;
        Integer last = lastPlayed.get(key);
        if (last != null && now - last < gap) return true;
        lastPlayed.put(key, now);
        return false;
    }

    void forget(Player p) { lastPlayed.keySet().removeIf(k -> k.startsWith(p.getUniqueId().toString())); }

    private void emit(Player source, Location at, Spec spec, boolean everyoneNearby) {
        if (!everyoneNearby) {
            source.playSound(at, spec.sound, SoundCategory.PLAYERS, spec.volume * master(), spec.pitch);
            return;
        }
        double radius = plugin.getConfig().getDouble("sounds.radius", 10);
        for (Player other : at.getWorld().getPlayers()) {
            if (other.equals(source) || (other.getLocation().distanceSquared(at) <= radius * radius && other.canSee(source))) {
                other.playSound(at, spec.sound, SoundCategory.PLAYERS, spec.volume * master(), spec.pitch);
            }
        }
    }

    /** A configurable sound by id, e.g. "shard-click". Shard sounds are heard only by the player. */
    void event(Player p, String id) {
        Spec spec = events.get(id);
        if (spec == null || tooSoon(p, id)) return;
        emit(p, p.getLocation(), spec, !PRIVATE.contains(id));
    }

    void eventLater(Player p, String id, long delayTicks) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) event(p, id); }, delayTicks);
    }

    /** One sound per ability: the Soul's own, or the general activation sound. */
    void activate(Player p, Soul soul) {
        String id = "soul-activation." + soul.id();
        event(p, events.containsKey(id) ? id : "ability-activate");
    }

    private void tone(Player source, Location at, Tone tone) {
        double radius = plugin.getConfig().getDouble("sounds.radius", 10);
        for (Player other : at.getWorld().getPlayers()) {
            if (other.equals(source) || (other.getLocation().distanceSquared(at) <= radius * radius && (source == null || other.canSee(source)))) {
                other.playSound(at, "minecraft:" + tone.key, SoundCategory.PLAYERS, tone.volume * master(), tone.pitch);
            }
        }
    }

    /** Generic effect sound by vanilla key (used by the awakening and a few extras). */
    void play(Player source, String key, float pitch) {
        tone(source, source.getLocation(), new Tone(key, pitch, 0.7f));
    }

    void passive(Player p, Soul soul, String name) {
        if (soul == Soul.TUFT && name.equals("featherfall")) { event(p, "featherfall"); return; }
        Tone[] tones = TABLE.get(soul.name() + "." + name);
        if (tones != null && !tooSoon(p, soul.name() + "." + name)) for (Tone t : tones) tone(p, p.getLocation(), t);
    }

    /** Impact sound at the target, heard by people near it. */
    void hit(Player source, Location at, Soul soul, String name) {
        Tone[] tones = TABLE.get(soul.name() + "." + name);
        if (tones != null) for (Tone t : tones) tone(source, at, t);
    }
}
