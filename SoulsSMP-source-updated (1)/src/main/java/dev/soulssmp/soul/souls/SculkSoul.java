package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Sculk soul. Add its passives and abilities to the two lists. */
public final class SculkSoul extends Soul {
    public SculkSoul() {
        super(SoulType.SCULK,
                List.of(),   // passives
                List.of());  // abilities
    }
}
