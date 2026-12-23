package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Tide soul. Add its passives and abilities to the two lists. */
public final class TideSoul extends Soul {
    public TideSoul() {
        super(SoulType.TIDE,
                List.of(),   // passives
                List.of());  // abilities
    }
}
