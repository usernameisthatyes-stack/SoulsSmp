package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Strength soul. Add its passives and abilities to the two lists. */
public final class StrengthSoul extends Soul {
    public StrengthSoul() {
        super(SoulType.STRENGTH,
                List.of(),   // passives
                List.of());  // abilities
    }
}
