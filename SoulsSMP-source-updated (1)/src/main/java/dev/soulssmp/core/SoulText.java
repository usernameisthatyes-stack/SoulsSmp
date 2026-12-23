package dev.soulssmp.core;

import dev.soulssmp.core.SoulLore.AbilityInfo;
import dev.soulssmp.core.SoulLore.PassiveInfo;
import java.util.List;

/** Tooltip wording for each soul, condensed from the soul specification. Text only, no mechanics. */
public record SoulText(List<PassiveInfo> passives, AbilityInfo ability) {
    public static SoulText of(SoulType type) {
        return switch (type) {
            case FLAME -> text(ability("Fireball", 100,
                    "Fires at your crosshair: 6-8 hearts by distance, 10s burn. 8-block fiery crater, 4-5 deep, restores after 10s. Shields block it."),
                    p("Eternal Flame", "Fire Resistance I"),
                    p("Infernal Touch", "Fire Aspect II on weapons; mined ores smelt into your inventory"),
                    p("Molten Movement", "30% faster cooldowns in the Nether; swim in lava like water"));
            case TIDE -> text(ability("Tidal Chains", 20,
                    "Pulls your target (20 blocks) to about 2 blocks away. Chains restrict movement and disable their soul. Mining Fatigue 5s. No pulling through walls."),
                    p("Ocean's Blessing", "Water Breathing, Dolphin's Grace I"),
                    p("Tidal Flow", "30% faster cooldowns in water and rain"));
            case TUFT -> text(ability("Breezy Dash", 15,
                    "Dash about 8 blocks where you aim; Slow Falling 1s. 1.5 hearts true damage, once per enemy. Knocks nearby players away."),
                    p("Featherweight", "No fall damage"),
                    p("Double Jump", "Jump again mid-air, about 6 blocks up (1s cooldown, once per airtime)"),
                    p("Light-Footed", "No farmland trampling; steps don't trigger Sculk Sensors"));
            case WITHERED -> text(ability("Blighted Skull", 60,
                    "Blue Wither Skull: 3 hearts, Wither II 5s. 5-block blast can break blocks, even Obsidian."),
                    p("Withered Immunity", "Immune to Wither"),
                    p("Soul Speed", "Soul Speed III on your boots"),
                    p("Withered Touch", "20% on melee or projectile hit: Wither II 3s"),
                    p("Inverted Decay", "Instant Damage heals you (I: 1 heart, II: 2 hearts)"));
            case SPEED -> text(ability("Burst of Velocity", 75,
                    "Speed II and Haste III for 8s. Enemies within 8 blocks get Slowness III for 5s."),
                    p("Slowness Immunity", "Immune to Slowness"),
                    p("Swiftness", "Speed I and Haste I"),
                    p("Rapid Impact", "20% on melee hit: target Slowness I, you Haste II"));
            case STRENGTH -> text(ability("Shattering Blow", 115,
                    "Your next hit on a player: +2 hearts, shield disabled 20% longer, 20% more armor wear. One hit only."),
                    p("Powerful Hands", "Haste I"),
                    p("Crushing Strikes", "Every 5th hit: +1.5 hearts true damage"));
            case FROST -> text(ability("Absolute Zero", 115,
                    "3s: freeze enemies within 6 blocks. No moving, pearls, chorus or soul powers; camera limited where possible. They can eat and be hit."),
                    p("Frost Walker", "Frost Walker on your boots"),
                    p("Frozen Resilience", "30% faster cooldowns in snow biomes; no Powdered Snow damage"),
                    p("Chilling Touch", "15% on player hit: Slowness III"));
            case LIFE -> text(ability("Healing Pulse", 75,
                    "5s: you and allies within 8 blocks get Regeneration II while inside."),
                    p("Vital Aura", "+2 hearts; 25% faster natural regen above half hunger"),
                    p("Natural Immunity", "Immune to Poison and Wither"),
                    p("Lifesteal", "Mob or player kill restores 8 hearts"));
            case SCULK -> text(ability("Sonic Boom", 60,
                    "Sonic shot: 6-7 hearts by distance, ignores armor. Glowing 2s, Blindness 3s. Shields block it."),
                    p("Deep Dark Immunity", "No Darkness; your actions don't trigger sensors or Shriekers"),
                    p("Sculk Empowerment", "On Sculk Blocks: +10% move speed, +5% attack speed"),
                    p("Soul Harvest", "Kills give 2x XP and 2 hunger"));
        };
    }

    private static SoulText text(AbilityInfo ability, PassiveInfo... passives) {
        return new SoulText(List.of(passives), ability);
    }

    private static PassiveInfo p(String name, String effect) { return new PassiveInfo(name, effect); }

    private static AbilityInfo ability(String name, long seconds, String description) {
        return new AbilityInfo(name, seconds, description);
    }
}
