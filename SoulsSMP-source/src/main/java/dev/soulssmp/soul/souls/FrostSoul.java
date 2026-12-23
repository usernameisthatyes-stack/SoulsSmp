package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Frost soul. Add its passives and abilities to the two lists. */
public final class FrostSoul extends Soul {
    public FrostSoul() {
        super(SoulType.FROST,
                List.of(),   // passives
                List.of());  // abilities
    }
}
