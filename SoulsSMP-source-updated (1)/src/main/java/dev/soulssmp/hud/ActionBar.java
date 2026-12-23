package dev.soulssmp.hud;

import dev.soulssmp.ability.AbilityManager;
import dev.soulssmp.core.AbilityStatus;
import dev.soulssmp.core.PlayerStore;
import dev.soulssmp.core.SoulType;
import dev.soulssmp.soul.Ability;
import dev.soulssmp.soul.SoulRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public final class ActionBar {
    private static final Key FONT = Key.key("soulssmp", "icons");
    private static final long PREVIEW_MILLIS = 20_000;

    private final PlayerStore store;
    private final SoulRegistry registry;
    private final AbilityManager abilities;
    private final Map<UUID, Long> previews = new HashMap<>();

    public ActionBar(PlayerStore store, SoulRegistry registry, AbilityManager abilities) {
        this.store = store;
        this.registry = registry;
        this.abilities = abilities;
    }

    /** Shows sample states for 20 seconds so the icons and colours can be checked before abilities exist. */
    public void preview(Player player) {
        previews.put(player.getUniqueId(), System.currentTimeMillis() + PREVIEW_MILLIS);
    }

    public void tick() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            SoulType soul = abilities.soulOf(player);
            Long previewEnd = previews.get(player.getUniqueId());
            if (previewEnd != null && previewEnd > now) {
                SoulType shown = soul == null ? SoulType.FLAME : soul;
                boolean disabled = abilities.disabled(player, shown);
                long left = (previewEnd - now) % 13_000;
                player.sendActionBar(render(shown, List.of(
                        new Slot(shown.icon(), AbilityStatus.of(disabled, 0)),
                        new Slot(shown.icon(), AbilityStatus.of(disabled, left)))));
                continue;
            }
            if (soul == null) continue;
            List<Slot> slots = new ArrayList<>();
            boolean disabled = abilities.disabled(player, soul);
            for (Ability a : registry.get(soul).abilities()) {
                slots.add(new Slot(a.icon() == null ? soul.icon() : a.icon(), AbilityStatus.of(disabled,
                        store.remainingCooldown(player.getUniqueId(), a.id(), now))));
            }
            if (!slots.isEmpty()) player.sendActionBar(render(soul, slots));
        }
    }

    private record Slot(String icon, AbilityStatus status) {}

    private static Component icon(String glyph) {
        return Component.text(glyph, NamedTextColor.WHITE).font(FONT).decoration(TextDecoration.BOLD, false);
    }

    /** Icon and status per ability, with the soul emblem between neighbours. */
    private static Component render(SoulType soul, List<Slot> slots) {
        TextComponent.Builder bar = Component.text();
        for (int i = 0; i < slots.size(); i++) {
            if (i > 0) {
                bar.append(Component.text("  (", NamedTextColor.AQUA), icon(soul.icon()),
                        Component.text(")  ", NamedTextColor.AQUA));
            }
            AbilityStatus status = slots.get(i).status();
            NamedTextColor color = switch (status.kind()) {
                case READY -> NamedTextColor.GREEN;
                case COOLDOWN -> NamedTextColor.GOLD;
                case DISABLED -> NamedTextColor.RED;
            };
            bar.append(icon(slots.get(i).icon()),
                    Component.text(" " + status.text(), color).decoration(TextDecoration.BOLD,
                            status.kind() != AbilityStatus.Kind.COOLDOWN));
        }
        return bar.build();
    }
}
