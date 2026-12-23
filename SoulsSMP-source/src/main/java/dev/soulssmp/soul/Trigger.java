package dev.soulssmp.soul;

/** The input that activates an ability while the soul item is in the main hand or offhand. */
public enum Trigger {
    RIGHT_CLICK("Right-click"),
    SNEAK_RIGHT_CLICK("Sneak + right-click");

    private final String label;
    Trigger(String label) { this.label = label; }
    public String label() { return label; }
}
