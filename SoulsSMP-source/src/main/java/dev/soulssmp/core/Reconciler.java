package dev.soulssmp.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Keeps a player at exactly one copy of their own soul item. */
public final class Reconciler {
    private Reconciler() {}

    /**
     * One soul item found on a player.
     * @param legalSlot hotbar, main inventory, offhand or cursor
     */
    public record Found(int slot, String soul, String owner, int amount, boolean legalSlot) {}

    /**
     * @param remove  slots to empty
     * @param trim    slot whose stack must be cut to one item, or -1
     * @param missing true if a fresh item must be given
     */
    public record Plan(List<Integer> remove, int trim, boolean missing) {}

    /** @param expectedSoul null if the player should hold no soul item (yet). */
    public static Plan plan(List<Found> found, String expectedSoul, String owner) {
        List<Integer> remove = new ArrayList<>();
        int trim = -1;
        boolean kept = false;
        for (Found f : found) {
            boolean valid = !kept && f.legalSlot() && expectedSoul != null
                    && expectedSoul.equals(f.soul()) && Objects.equals(owner, f.owner());
            if (valid) {
                kept = true;
                if (f.amount() > 1) trim = f.slot();
            } else {
                remove.add(f.slot());
            }
        }
        return new Plan(remove, trim, expectedSoul != null && !kept);
    }
}
