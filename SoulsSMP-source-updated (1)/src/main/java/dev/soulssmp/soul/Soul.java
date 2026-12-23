package dev.soulssmp.soul;

import dev.soulssmp.core.SoulType;
import java.util.List;

/** One soul's gameplay. Each soul has its own subclass in the souls package. */
public abstract class Soul {
    private final SoulType type;
    private final List<Passive> passives;
    private final List<Ability> abilities;

    protected Soul(SoulType type, List<Passive> passives, List<Ability> abilities) {
        this.type = type;
        this.passives = List.copyOf(passives);
        this.abilities = List.copyOf(abilities);
    }

    public final SoulType type() { return type; }
    public final List<Passive> passives() { return passives; }
    public final List<Ability> abilities() { return abilities; }
}
