package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Flame soul. Add its passives and abilities to the two lists. */
public final class FlameSoul extends Soul {
    public FlameSoul() {
        super(SoulType.FLAME,
                List.of(),   // passives
                List.of());  // abilities
    }
}
