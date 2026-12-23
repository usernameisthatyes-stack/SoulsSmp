package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Speed soul. Add its passives and abilities to the two lists. */
public final class SpeedSoul extends Soul {
    public SpeedSoul() {
        super(SoulType.SPEED,
                List.of(),   // passives
                List.of());  // abilities
    }
}
