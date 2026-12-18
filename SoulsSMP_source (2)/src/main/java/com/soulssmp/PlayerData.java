package com.soulssmp;

import org.bukkit.inventory.ItemStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;

final class PlayerData {
    final UUID id;
    Soul soul;
    int shards;               // Soul Shard charges, 0-5
    int stage;                // current shattered stage, 0 = whole
    int depletions;           // deepest shattered stage reached
    boolean awakened;
    boolean rewarded;
    boolean floating;         // gravity/flight must be restored after a crash or disconnect
    boolean flightBefore;
    int soulSlot = -1;        // slot the Soul occupied when the player died
    boolean strikeArmed;
    long wardUntil;
    double surgeLeft;
    long unbrokenReady;
    long dreadReady;
    boolean dreadInside;      // health is currently inside the Dread Presence band
    double hungerCarry;
    long frozenUntil;         // server-side freeze, kept across relogs
    Soul pendingSoul;         // chosen for an unfinished awakening, not yet owned
    Soul reforgeTo;           // result of a Soul Reforger in progress; applied when the animation ends (or on rejoin)
    final Set<UUID> friends = new HashSet<>();
    final List<ItemStack> pendingReturns = new ArrayList<>();   // items waiting for inventory space
    long lastWithdraw;        // runtime only
    final Map<Soul, Long> cooldowns = new HashMap<>();

    PlayerData(UUID id) { this.id = id; }
}
