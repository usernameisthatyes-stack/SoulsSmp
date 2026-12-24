package dev.soulssmp.soul;

import dev.soulssmp.core.SoulType;
import dev.soulssmp.power.Powers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

/** One soul's gameplay. Each soul has its own subclass in the souls package. */
public abstract class Soul implements Listener {
    private final SoulType type;
    private final List<Passive> passives = new ArrayList<>();
    private final List<Ability> abilities = new ArrayList<>();
    protected final Powers powers;

    protected Soul(SoulType type, Powers powers) {
        this.type = type;
        this.powers = powers;
    }

    public final SoulType type() { return type; }
    public final List<Passive> passives() { return List.copyOf(passives); }
    public final List<Ability> abilities() { return List.copyOf(abilities); }

    /** The soul itself, plus anything else it needs listening. */
    public List<Listener> listeners() { return List.of(this); }

    /** Every server tick. */
    public void tick() {}
    /** The player is leaving: undo anything temporary on them. */
    public void cleanup(Player player) {}
    /** Plugin disable. */
    public void shutdown() {}

    /** True while this soul's passives are live for the player. */
    protected final boolean has(Player player) { return powers.has(player, type); }

    protected final void passive(String name, String description, String... details) {
        passive(name, description, p -> {}, p -> {}, details);
    }

    protected final void passive(String name, String description, Consumer<Player> tick, Consumer<Player> off,
            String... details) {
        List<String> list = List.of(details);
        passives.add(new Passive() {
            @Override public String name() { return name; }
            @Override public String description() { return description; }
            @Override public List<String> details() { return list; }
            @Override public void tick(Player player) { tick.accept(player); }
            @Override public void disable(Player player) { off.accept(player); }
        });
    }

    /** All abilities are cast with right-click while the soul is in either hand. */
    protected final void ability(String id, String name, long seconds, String description, Predicate<Player> cast,
            String... details) {
        List<String> list = new ArrayList<>(List.of("Right-click with the Soul in hand"));
        list.addAll(List.of(details));
        abilities.add(new Ability() {
            @Override public String id() { return id; }
            @Override public String name() { return name; }
            @Override public String description() { return description; }
            @Override public List<String> details() { return list; }
            @Override public Trigger trigger() { return Trigger.RIGHT_CLICK; }
            @Override public Duration cooldown() { return Duration.ofSeconds(seconds); }
            @Override public boolean activate(Player player) { return cast.test(player); }
        });
    }
}
