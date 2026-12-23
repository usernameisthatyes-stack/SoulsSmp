package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Withered soul. Add its passives and abilities to the two lists. */
public final class WitheredSoul extends Soul {
    public WitheredSoul() {
        super(SoulType.WITHERED,
                List.of(),   // passives
                List.of());  // abilities
    }
}
