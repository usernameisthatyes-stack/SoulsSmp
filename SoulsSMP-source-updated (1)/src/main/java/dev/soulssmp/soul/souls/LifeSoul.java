package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Life soul. Add its passives and abilities to the two lists. */
public final class LifeSoul extends Soul {
    public LifeSoul() {
        super(SoulType.LIFE,
                List.of(),   // passives
                List.of());  // abilities
    }
}
