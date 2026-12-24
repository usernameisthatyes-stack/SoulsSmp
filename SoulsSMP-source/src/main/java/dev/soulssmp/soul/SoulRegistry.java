package dev.soulssmp.soul;

import dev.soulssmp.core.SoulLore;
import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Powers;
import dev.soulssmp.soul.souls.*;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class SoulRegistry {
    private final Map<SoulType, Soul> souls = new EnumMap<>(SoulType.class);

    public SoulRegistry(Powers powers) {
        for (Soul s : List.of(new FlameSoul(powers), new TideSoul(powers), new TuftSoul(powers),
                new WitheredSoul(powers), new SpeedSoul(powers), new StrengthSoul(powers), new FrostSoul(powers),
                new LifeSoul(powers), new SculkSoul(powers))) {
            souls.put(s.type(), s);
        }
    }

    public Soul get(SoulType type) { return souls.get(type); }

    public Collection<Soul> all() { return souls.values(); }

    public List<String> lore(SoulType type) {
        Soul soul = get(type);
        return SoulLore.lines(type,
                soul.abilities().stream().map(a -> new SoulLore.Entry(a.name(), a.description(), a.details(),
                        a.cooldown().toSeconds())).toList(),
                soul.passives().stream().map(p -> new SoulLore.Entry(p.name(), p.description(), p.details(), 0))
                        .toList());
    }
}
