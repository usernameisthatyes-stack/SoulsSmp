package dev.soulssmp.core;

import java.util.List;
import java.util.Locale;

/** The nine souls. Order here is the order in the GUI, the ritual and the icon font. */
public enum SoulType {
    FLAME("Flame", 0xFF8C1A, "An orange soul wreathed in fire.",
            "Disabled while touching water or standing in open rain."),
    TIDE("Tide", 0x6FD3FF, "A light blue soul of flowing water.", "Disabled in the Nether."),
    TUFT("Tuft", 0xF5F7FA, "A white soul carried on the wind."),
    WITHERED("Withered", 0x5A1F27, "A black soul with dark-red shadows."),
    SPEED("Speed", 0xFFE135, "A yellow soul crackling with sparks."),
    STRENGTH("Strength", 0xE5252A, "A red soul surging with power."),
    FROST("Frost", 0xCDEFFF, "An icy, pale blue soul.", "Disabled in the Nether."),
    LIFE("Life", 0x45C94F, "A green soul of living growth."),
    SCULK("Sculk", 0x0E8C8C, "A deep teal soul with a Warden's heartbeat.");

    private final String displayName;
    private final int rgb;
    private final String description;
    private final List<String> weaknesses;

    SoulType(String displayName, int rgb, String description, String... weaknesses) {
        this.displayName = displayName;
        this.rgb = rgb;
        this.description = description;
        this.weaknesses = List.of(weaknesses);
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public String displayName() { return displayName; }
    public int rgb() { return rgb; }
    public String description() { return description; }
    public List<String> weaknesses() { return weaknesses; }
    /** Private-use character of this soul's icon in the soulssmp:icons font. */
    public String icon() { return String.valueOf((char) (0xE000 + ordinal())); }

    public static SoulType byId(String id) {
        for (SoulType t : values()) if (t.id().equals(id)) return t;
        return null;
    }
}
