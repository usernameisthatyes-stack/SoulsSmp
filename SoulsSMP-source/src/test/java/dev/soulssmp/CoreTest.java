package dev.soulssmp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import dev.soulssmp.core.*;
import dev.soulssmp.soul.Passive;
import dev.soulssmp.soul.Soul;
import dev.soulssmp.soul.SoulRegistry;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CoreTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** Names and cooldowns from the soul specification. */
    @Test public void everySoulHasItsSpecifiedPowers() {
        String[] expected = {
            "FLAME|Fireball|100|Eternal Flame,Infernal Touch,Molten Movement",
            "TIDE|Tidal Chains|20|Ocean's Blessing,Tidal Flow",
            "FROST|Absolute Zero|115|Frost Walker,Frozen Resilience,Chilling Touch",
            "SCULK|Sonic Boom|60|Deep Dark Immunity,Sculk Empowerment,Soul Harvest",
            "LIFE|Healing Pulse|75|Vital Aura,Natural Immunity,Lifesteal",
            "WITHERED|Blighted Skull|60|Withered Immunity,Soul Speed,Withered Touch,Inverted Decay",
            "TUFT|Breezy Dash|15|Featherweight,Double Jump,Light-Footed",
            "SPEED|Burst of Velocity|75|Slowness Immunity,Swiftness,Rapid Impact",
            "STRENGTH|Shattering Blow|115|Powerful Hands,Crushing Strikes"};
        SoulRegistry registry = new SoulRegistry(null);
        assertEquals(expected.length, SoulType.values().length);
        for (String row : expected) {
            String[] want = row.split("\\|");
            Soul soul = registry.get(SoulType.valueOf(want[0]));
            assertEquals(1, soul.abilities().size());
            assertEquals(want[1], soul.abilities().get(0).name());
            assertEquals(Long.parseLong(want[2]), soul.abilities().get(0).cooldown().toSeconds());
            assertEquals(want[3], soul.passives().stream().map(Passive::name).collect(Collectors.joining(",")));
        }
    }

    @Test public void loreComesFromTheSoulItself() {
        SoulRegistry registry = new SoulRegistry(null);
        for (SoulType type : SoulType.values()) {
            List<String> lines = registry.lore(type);
            String lore = String.join("\n", lines);
            assertTrue(lore.contains("ABILITIES") && lore.contains("PASSIVES") && lore.contains("COOLDOWNS"));
            assertEquals(!type.weaknesses().isEmpty(), lore.contains("WEAKNESSES"));
            registry.get(type).passives().forEach(p -> assertTrue(lore.contains(p.name())));
            registry.get(type).abilities().forEach(a ->
                    assertTrue(lore.contains(a.cooldown().toSeconds() + " seconds")));
            for (String line : lines) {
                String visible = line.replaceAll("(?<!\\\\)<[^>]*>", "");
                assertTrue(visible, visible.length() <= 44);
            }
        }
    }

    @Test public void environmentRules() {
        var rain = new EnvironmentRules.Surroundings(false, false, true, false, false);
        var water = new EnvironmentRules.Surroundings(false, true, false, false, false);
        var fire = new EnvironmentRules.Surroundings(false, false, false, true, false);
        var lava = new EnvironmentRules.Surroundings(false, false, false, false, true);
        var nether = new EnvironmentRules.Surroundings(true, false, false, false, false);
        assertTrue(EnvironmentRules.abilitiesOff(SoulType.FLAME, water));
        assertFalse(EnvironmentRules.passivesOff(SoulType.FLAME, water));
        assertTrue(EnvironmentRules.passivesOff(SoulType.FLAME, rain));
        for (SoulType t : new SoulType[] {SoulType.TIDE, SoulType.FROST}) {
            for (var where : List.of(fire, lava, nether)) {
                assertTrue(EnvironmentRules.abilitiesOff(t, where));
                assertTrue(EnvironmentRules.passivesOff(t, where));
            }
            assertFalse(EnvironmentRules.abilitiesOff(t, water));
        }
        assertFalse(EnvironmentRules.abilitiesOff(SoulType.LIFE, nether));
    }

    /** Every combination of the eleven click flags (2048 cases). */
    @Test public void clickRulesNeverLetASoulLeaveTheOwnInventory() {
        for (int b = 0; b < 2048; b++) {
            boolean own = bit(b, 0), ownSlot = bit(b, 1), outside = bit(b, 2), shift = bit(b, 3), drop = bit(b, 4),
                    cloning = bit(b, 5), collect = bit(b, 6), current = bit(b, 7), cursor = bit(b, 8),
                    swap = bit(b, 9), bundle = bit(b, 10);
            boolean allowed = ClickRules.allowed(new ClickRules.Click(own, ownSlot, outside, shift, drop,
                    cloning, collect, current, cursor, swap, bundle));
            if (!(current || cursor || swap)) assertTrue(allowed);
            else if (outside || drop || cloning || collect || bundle || !ownSlot || (shift && !own)) assertFalse(allowed);
            else assertTrue(allowed);
        }
    }

    private static boolean bit(int v, int i) { return (v >> i & 1) != 0; }

    private static Reconciler.Found found(int slot, String soul, String owner, int amount, boolean legal) {
        return new Reconciler.Found(slot, soul, owner, amount, legal);
    }

    @Test public void reconcileRemovesDuplicatesForeignAndMisplacedItems() {
        Reconciler.Plan p = Reconciler.plan(List.of(
                found(0, "tide", "other", 1, true), found(1, "flame", "me", 1, true),
                found(3, "tide", "me", 2, true), found(9, "tide", "me", 1, true)), "tide", "me");
        assertEquals(List.of(0, 1, 9), p.remove());
        assertEquals(3, p.trim());
        assertFalse(p.missing());
    }

    @Test public void reconcileRestoresMissingAndStripsUnassigned() {
        assertTrue(Reconciler.plan(List.of(), "tide", "me").missing());
        assertTrue(Reconciler.plan(List.of(found(39, "tide", "me", 1, false)), "tide", "me").missing());
        Reconciler.Plan none = Reconciler.plan(List.of(found(0, "tide", "me", 1, true)), null, "me");
        assertEquals(List.of(0), none.remove());
        assertFalse(none.missing());
    }

    @Test public void statusPriorityAndCountdown() {
        assertEquals("DISABLED", AbilityStatus.of(true, 0).text());
        assertEquals("DISABLED", AbilityStatus.of(true, 9_000).text());
        assertEquals("READY", AbilityStatus.of(false, 0).text());
        assertEquals("12s", AbilityStatus.of(false, 11_001).text());
        assertEquals("1s", AbilityStatus.of(false, 1).text());
    }

    @Test public void spinAlwaysEndsWithTheChosenSoulInFront() {
        for (double front = -7; front < 7; front += 0.37) {
            for (int selected = 0; selected < 9; selected++) {
                double end = RitualMath.angle(RitualMath.SPIN_END, selected, selected, 9, front);
                assertEquals(1.0, Math.cos(end - front), 1e-9);
            }
        }
    }

    @Test public void spinAcceleratesThenSlows() {
        int quarter = (RitualMath.SPIN_END - RitualMath.SPIN_START) / 4;
        int s = RitualMath.SPIN_START;
        assertTrue(speed(s + quarter * 2) > speed(s + 1));
        assertTrue(speed(s + quarter * 2) > speed(RitualMath.SPIN_END - 2));
    }

    private static double speed(int t) { return RitualMath.angle(t + 1, 0, 0, 9, 0) - RitualMath.angle(t, 0, 0, 9, 0); }

    @Test public void floatsUpAndBackDown() {
        assertEquals(0, RitualMath.height(0, 5), 1e-9);
        assertEquals(5, RitualMath.height(RitualMath.RISE_END, 5), 1e-9);
        assertEquals(5, RitualMath.height(RitualMath.MERGE_END, 5), 1e-9);
        assertEquals(0, RitualMath.height(RitualMath.DESCEND_END, 5), 1e-9);
        assertEquals(40, RitualMath.END - RitualMath.DESCEND_END);
    }

    @Test public void soulsPersistAndNeverReroll() throws Exception {
        File file = new File(tmp.getRoot(), "data.yml");
        UUID id = UUID.randomUUID();
        PlayerStore a = new PlayerStore(file);
        assertNull(a.soul(id));
        a.setStarted();
        assertEquals(SoulType.LIFE, a.assign(id, SoulType.LIFE));
        assertEquals(SoulType.LIFE, a.assign(id, SoulType.SCULK));
        a.setCooldown(id, "life.test", 5_000);
        PlayerStore.Saved saved = new PlayerStore.Saved("world", 1.5, 64, -2.5, 90f, 10f, false, false, true, false);
        a.saveState(id, saved);

        PlayerStore b = new PlayerStore(file); // as after a restart
        assertTrue(b.started());
        assertEquals(SoulType.LIFE, b.soul(id));
        assertFalse(b.revealed(id));
        assertEquals(saved, b.state(id));
        assertEquals(4_000, b.remainingCooldown(id, "life.test", 1_000));
        assertEquals(0, b.remainingCooldown(id, "life.test", 6_000));
        b.clearState(id);
        b.setRevealed(id);
        PlayerStore c = new PlayerStore(file);
        assertNull(c.state(id));
        assertTrue(c.revealed(id));
    }

    @Test public void damagedDataFileIsNotSilentlyReplaced() throws Exception {
        File file = tmp.newFile("data.yml");
        Files.writeString(file.toPath(), "players: [unclosed");
        assertThrows(Exception.class, () -> new PlayerStore(file));
        assertEquals("players: [unclosed", Files.readString(file.toPath()));
    }

    @Test public void energyRules() {
        assertEquals(-1, Energy.parseAmount("+2"));
        assertEquals(-1, Energy.parseAmount("0"));
        assertEquals(10, Energy.parseAmount("10"));
        assertEquals(0.0, Energy.cooldownFactor(5, false, 10), 0);
        assertEquals(1.05, Energy.cooldownFactor(4, true, 1), 0);
        assertFalse(Energy.passivesAllowed(3));
        assertTrue(Energy.abilitiesAllowed(3));
    }

    @Test public void restorationRules() {
        assertEquals(2, Restoration.accept(3, 64));
        assertEquals(0, Restoration.accept(5, 1));
        assertEquals(1, Restoration.appeared(Restoration.FINAL_TICKS));
        assertEquals(0.0, Restoration.entering(0, 100), 0);
        assertEquals(1.0, Restoration.entering(8, 1), 0);
        assertTrue(Restoration.spin(1) > Restoration.spin(Restoration.FINAL_TICKS));
    }
}
