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
    int shards;               // Soul Fragment charges, 0-5
    int stage;                // current shattered stage, 0 = whole
    int depletions;           // deepest shattered stage reached
    boolean awakened;
    boolean rewarded;
    boolean floating;         // gravity/flight must be restored after a crash or disconnect
    boolean flightBefore;
    int soulSlot = -1;        // slot the Soul occupied when the player died
    boolean strikeArmed;
    /** Set from the Soul Sovereign's Souls menu: every Soul cooldown of this player lasts this many times as long (1-10). */
    int cooldownMultiplier = 1;
    /** The Sovereign blessed this player's Soul: the Soul item gets a shine in the Soul's colour. */
    boolean blessed;
    long wardUntil;
    double surgeLeft;
    long unbrokenReady;
    long dreadReady;
    boolean dreadInside;      // unused (Dread Presence was replaced by Dark Territory)
    double hungerCarry;
    long frozenUntil;         // server-side freeze, kept across relogs
    Soul pendingSoul;         // chosen for an unfinished awakening, not yet owned
    Soul reforgeTo;           // result of a Soul Reforger in progress; applied when the animation ends (or on rejoin)
    final Set<UUID> friends = new HashSet<>();
    final List<ItemStack> pendingReturns = new ArrayList<>();   // items waiting for inventory space
    long lastWithdraw;        // runtime only
    final Map<Soul, Long> cooldowns = new HashMap<>();
    /** Cooldowns of secondary abilities (Life: Nature's Restoration, Ward: Focus), keyed by Soul. */
    final Map<Soul, Long> secondaryCooldowns = new HashMap<>();

    // ---- Manipulation (see ManipulationManager)
    /** Soul copied by Shapeshift; null when not shapeshifted. Only its ACTIVE ability is usable. */
    Soul copiedSoul;
    UUID shapeTarget;
    String shapeName, shapeTexture, shapeSignature;
    /** Cooldowns of Manipulation's own abilities (shapeshift, marionette, identity, exchange), absolute millis. */
    final Map<String, Long> manipCooldowns = new HashMap<>();
    int manipSelected;        // index of the selected Manipulation ability
    String pendingShapeName;  // runtime/persisted: name chosen with /shapeshift, used on activation
    UUID pendingShapeId;
    String pendingShapeTexture, pendingShapeSignature;
    long lastFalseReality;    // runtime only

    /** The Soul whose active ability the player can currently use (the copied one while shapeshifted). */
    Soul acting() { return copiedSoul != null ? copiedSoul : soul; }

    PlayerData(UUID id) { this.id = id; }
}
