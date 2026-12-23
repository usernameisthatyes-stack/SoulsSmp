package dev.soulssmp.core;

/** Decides whether an inventory click that may involve a soul item is allowed. */
public final class ClickRules {
    private ClickRules() {}

    /**
     * @param ownView     the open view is the player's own inventory screen (no container)
     * @param ownSlot     the clicked slot is in the player's hotbar, main inventory or offhand
     * @param outside     the click was outside the window
     * @param currentSoul item in the clicked slot is a soul
     * @param cursorSoul  item on the cursor is a soul
     * @param swapSoul    item that a number key / offhand swap would move into the slot is a soul
     * @param anyBundle   the clicked, cursor or swap item is a bundle
     */
    public record Click(boolean ownView, boolean ownSlot, boolean outside, boolean shift, boolean drop,
                        boolean cloning, boolean collect, boolean currentSoul, boolean cursorSoul,
                        boolean swapSoul, boolean anyBundle) {}

    public static boolean allowed(Click c) {
        if (!(c.currentSoul || c.cursorSoul || c.swapSoul)) return true;
        if (c.outside || c.drop || c.cloning || c.collect || c.anyBundle) return false;
        if (!c.ownSlot) return false;
        // Shift-clicking sends the item to the other inventory when a container is open.
        return !(c.shift && !c.ownView);
    }
}
