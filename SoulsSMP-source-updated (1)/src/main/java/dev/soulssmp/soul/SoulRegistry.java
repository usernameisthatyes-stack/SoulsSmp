package dev.soulssmp.soul;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.souls.*;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class SoulRegistry {
    private final Map<SoulType, Soul> souls = new EnumMap<>(SoulType.class);

    public SoulRegistry() {
        for (Soul s : List.of(new FlameSoul(), new TideSoul(), new TuftSoul(), new WitheredSoul(),
                new SpeedSoul(), new StrengthSoul(), new FrostSoul(), new LifeSoul(), new SculkSoul())) {
            souls.put(s.type(), s);
        }
    }

    public Soul get(SoulType type) { return souls.get(type); }
}
