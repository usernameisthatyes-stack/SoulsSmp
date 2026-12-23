package dev.soulssmp.soul.souls;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Soul;
import java.util.List;

/** Tuft soul. Add its passives and abilities to the two lists. */
public final class TuftSoul extends Soul {
    public TuftSoul() {
        super(SoulType.TUFT,
                List.of(),   // passives
                List.of());  // abilities
    }
}
