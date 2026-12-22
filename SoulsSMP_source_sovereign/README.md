# Souls SMP 4.0 (Paper 1.21.11, Java 21)

**Status: source only. NOT compiled against Paper and NOT tested on a server.**
A syntax check passes; Paper calls are unverified until you build it.

## Build
`gradle build` (JDK 21, Gradle 8.14), or GitHub: push this folder (with the hidden `.github` folder),
run Actions > Build plugin, download the `SoulsSMP-jar` artifact. If it fails, send the `error:` lines.

## Upgrading from 3.0
Delete `plugins/SoulsSMP/config.yml` so the new one is created, and install the new resource pack.
Energy is gone: `/soulenergy` and Soul Energy items no longer exist (`/withdraw` now withdraws Soul Fragments), and old Soul Energy items do nothing.

## Soul Fragments (cooldown reduction)
(Formerly "Soul Shards". Internal names, config keys such as `shards.*`, the `soul_shard` item model and `recipes.yml` keep the old word so nothing breaks.)
* Every player holds 0-5 Soul Fragments, saved with their data. Maximum stays 5/5.
* **Abilities never spend Soul Fragments** and do not need any.
* Fragments ONLY shorten cooldowns (they no longer add ability strength). The cut is taken from the base cooldown when it starts:

| Fragments held | 0 | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|---|
| Cooldown cut | 0% | 4% | 8% | 12% | 16% | 20% |

  Edit `shards.cooldown-reduction-percent` to rebalance (capped at 90%). It applies to every active and secondary ability and to Unbroken Will.
* Right-click a Soul Fragment item to add 1 charge. At 5/5 the item is not used up. On a shattered Soul it restores one stage.
* New players receive 3 Soul Fragment items; `shards.starting-charges` sets how many charges they begin with (default 0).
* Item lore: "A fragment of a forgotten soul." plus the cooldown description.

## Complete Soul Ability & Lore Update (config-version 2)
Item lore, `/souls` and the Soul card are generated from the live config (`SoulInfo.java`), so displayed values always equal enforced values.
On first start an old config is updated to the new values (`config-version: 2`); replaced settings are removed.

| Soul | Passives | Active (cooldown) | Secondary |
|---|---|---|---|
| Frost | Frozen Guard: -2% damage taken, +1% attack speed in snowy/icy biomes | Frost Nova, 75 s: freezes enemies within 6 blocks for 3 s (no move/camera, no Ender Pearl/Chorus Fruit, Golden Apples allowed) | - |
| Tuft | Featherfall (no fall damage), Double Jump | Dash, 30 s: launch where you look, Lunge IV on your spears for 30 s | - |
| Determination | Unbroken Will (Resistance I below 5 hearts, -5% damage below 30% health) | Determination, 75 s: next melee hit +10% damage | - |
| Speed | Quick Hands (Haste III), Swift Movement (Speed II) | Velocity Burst, 80 s: Slowness II for 5 s on enemies within 8 blocks | - |
| Life | Nature's Blessing (+2 hearts, regeneration below 6 hearts, +5% food) | Nature's Embrace: green ring, Regeneration I for 8 s on you and friends within 8 blocks. Cooldown 60 s after it runs out, 80 s if you are hit (then everyone's regeneration drops to 3 s) | Nature's Restoration, 60 s: crouch + right-click a friend, 7 hearts |
| Tide | Crushing Pressure (+10% attack speed near water, Dolphin's Grace, Water Breathing) | Tidal Chains, 85 s: water chain (range 15) drags one enemy to you, 2 s at 10 blocks, stops within 1 block, Mining Fatigue III for 3 s | - |
| Flame | Ember Touch: 10% chance to ignite for 10 s (Fire Resistance protects) | Fireball, 120 s: 8-9 hearts (9 direct/centre, 8 at the blast edge) | - |
| Ward | Soul Awareness, plus 5% projectile/explosion damage and knockback reduction | Dark Territory, 145 min: Darkness 5-8 s on enemies within 20-25 blocks (closer = longer), you get Strength I + Resistance II for 1m 30s | Focus, 60 min: crouch + right-click detects players within 16 blocks (anchor sound) |

Notes
* Dash grants Lunge by enchanting spears temporarily; the original enchantment is restored on expiry, drop, storage, quit and death. Needs a server that has spears (1.21.11).
* Focus and Nature's Restoration start their cooldown only when they actually detect/heal someone.
* Old Wind Burst II enchants already on maces are not removed; Tuft no longer creates them.
* Fire Resistance for Flame is off by default (`souls.flame.fire-resistance`).
* Removed: Frozen Touch, Absolute Zero, Windrunner, Tuft mace changes, Speed Aquatic Momentum and the timed Speed buff, Flame burn-bypass and damage bonuses, Protective Ward, Dread Presence.

## Hotbar text
The Soul Fragment bar and every action bar message above the hotbar use the `soulssmp:small` font from the resource pack
(about 25-30% smaller, narrower spaces). It needs the **new resource pack**. Set `bar.small-text: false` for normal-size text.
Anything the small font lacks falls back to the normal font.

## Soul Reforger
A one-use teal recipe book with rounded corners (`KNOWLEDGE_BOOK`, flat 2D item model `soulssmp:soul_reforger`).
* Right-click to use. There is no confirmation menu. The book is removed in the same tick as the click and cannot be reused.
* The new Soul is chosen completely at random from all 8 Souls (the current one is possible). Nothing biases the roll.
* It does not touch Soul Fragments, cooldowns or abilities. Abilities are paused during the animation (about 9 s) so nothing fires mid-swap.
* It cannot be used before awakening, or while the Soul is shattered (restore it with fragments first), or twice at once.
* The result is saved before the animation starts. If the player disconnects, dies, or the server stops or crashes mid-animation,
  the new Soul is applied anyway (data first, Soul item on next join), so the book can never be lost.
* Animation, with the player staying on the ground the whole time:
  1. The current Soul emerges from the torso and splits in two. The left half moves to the player's left, the right half to the right,
     tilting outward. Both vanish in a small explosion in the Soul's own gem colours, with subtle theme particles around it.
  2. The Souls appear one by one around the player (`reforger.animation.souls`, default 8) and keep spinning, fast at first,
     then easing down to a slow crawl.
  3. One randomly selected Soul swells, spirals toward the player and enters them. That Soul is assigned at that moment.
  4. The remaining Souls disappear one by one.
  `BLOCK_RESPAWN_ANCHOR_CHARGE` plays every time a Soul appears or disappears. All reforge particles use each Soul gem's own colours (no plain white).
* Recipe (default): amethyst shards in the corners, ender eye on top, diamonds left and right, book in the centre, nether star at the bottom.
  Change it in `config.yml` under `reforger.recipe` (`shape` and `ingredients`).
* Operators open `/soulsrecipe` (aliases `/soulrecipes`, `/soulrecipe`, `/soulsrecipes`), click the book to see the recipe,
  and Shift-click the result to take one. The command needs `soulssmp.admin` (OP by default).
* Resource pack: new `soul_reforger` texture/model plus `<soul>_half_a` / `<soul>_half_b` models for the split. `make_textures.py` builds them.

## Tidal Chains and Nature's Embrace (config-version 3)
* Tidal Chains: the target must be an enemy in your line of sight. Friends, Soul Friends and scoreboard team mates cannot be chained. A miss costs nothing and starts no cooldown.
  The pull is applied by the server every tick, so walking against it does not help. Pull time = `pull-seconds-at-10` x (distance / 10)^`pull-exponent`
  (2 s at 10 blocks; with the default exponent 1.25 closer targets arrive sooner AND are pulled faster). Only one chain holds a target at a time.
* Nature's Embrace: friends are identified with the existing Soul Friend list. The 60 s / 80 s cooldown only starts once the outcome is known
  (when the 8 s run out, or at the first hit by another entity or projectile). Quitting, dying or a server stop ends it as a normal completion (60 s).
  While it runs the ability is locked, so it cannot be stacked. Life Surge and its moss/bone meal bloom were replaced by it.

## Admin additions
* `/reroll` (OP): starts the same Soul Reforger reforge as the book (same checks, random roll, animation, sounds) without needing or spending the book.
* `/withdraw [amount]` (everyone): turns Soul Fragment charges into items. Whole numbers 1+ only (`-1`, `0`, decimals, text are refused), always leaves 1 charge, charges are removed and saved before the items are created, 1 s spam guard.
* `/soulfragment` (OP): gives yourself 1 normal Soul Fragment (registered in the fragment ledger like any other). If your inventory is full it is handed over later.
* Frost Nova also frosts the ground (client-side ice that spreads outwards and melts; `souls.frost.ground-freeze`, `ground-radius`, `ground-seconds`). No real blocks change.
* Frost: only players actually frozen are restricted; nothing makes them immune. The ability target check no longer leaves invulnerability frames on the target.

## Commands
`/soul`, `/souls`, `/friend ...` for everyone; `/soulstart`, `/soulsadmin`, `/soulrecipes` (`/soulsrecipe`) for admins.

## Messages
Every message is a bold gradient title with an icon and a grey line: ✓ success, ✕ error, ◆ info/fragments,
● cooldown. Player names are escaped, so they cannot inject formatting.

## Sounds (config: `sounds.events`)
| Event | Default Sound |
|---|---|
| Restore Soul Fragment | `ENTITY_EXPERIENCE_ORB_PICKUP` |
| Right-click fragment | `BLOCK_AMETHYST_BLOCK_CHIME` |
| Consume fragment (no longer used; kept for config compatibility) | `BLOCK_AMETHYST_BLOCK_HIT` |
| Maximum capacity | `BLOCK_NOTE_BLOCK_BASS` |
| Ability activation (fallback) | `BLOCK_BEACON_ACTIVATE` |
| Life / Frost / Flame / Ward / Speed | `BLOCK_BEACON_ACTIVATE` / `BLOCK_GLASS_BREAK` / `ITEM_FIRECHARGE_USE` / `BLOCK_BEACON_POWER_SELECT` / `ENTITY_BREEZE_WIND_BURST` |
| Tuft Featherfall | `ENTITY_PHANTOM_FLAP` |
Tuft, Determination and Tide keep their earlier activation sounds. Volume and pitch are in the config, an
invalid name falls back to the default with a warning, and `sounds.min-gap-ticks` stops identical sounds stacking.

## Shattered Souls
With Energy gone nothing shatters a Soul automatically. Admins can shatter one stage (`/soulsadmin`, Shift+right-click
the amethyst icon) or reset it (Shift+left-click). A shattered player's Soul Fragment repairs one stage instead of adding a charge.

## Not yet verified
Nothing has been run in game. Test: an ability at 0 and at 5/5 fragments (charges unchanged, cooldown 20% shorter), fragment at 5/5, relog and restart,
the action bar size with the new pack, every message, and the sounds.

## Ward update and the Manipulation Soul (config-version 4)

**Ward**
- *Focus: Echo Location* (crouch + right-click, 60 s cooldown): for 16 s a Sculk-Sensor-style sweep runs every 1.5 s. Each sweep plays `ENTITY_WARDEN_HEARTBEAT`, sends a sculk-coloured vibration ring out to 16 blocks, gives detected enemies a short Glowing (40 ticks, only removed again if Focus applied it) and sends the action-bar text *You feel something sensing you...* once when a player becomes detected. Friends and team mates are skipped. `BLOCK_SCULK_SENSOR_CLICKING` plays on detection, `..._CLICKING_STOP` when it ends. One session per player; it ends on time, on quit, death or when the Ward Soul is lost. Keys: `souls.ward.focus.*`.
- *Dark Territory*: cooldown is now 100 s (`souls.ward.cooldown`). Darkness is applied at level 255 (amplifier 254). Everything else is unchanged.

**Manipulation** (new Soul, black and dark purple)
- Passives: *Unnatural Immunity* (Poison and Nausea can never be applied; checked on `EntityPotionEffectEvent` plus a safety sweep) and *False Reality* (20% on hitting an enemy player; 8 s; per-victim delay; friends/team excluded). The health display uses `Player#sendHealthUpdate`, so real health, max health, attributes and regeneration are never touched. Fake names and the Steve skin are sent only to the victim (needs ProtocolLib).
- Abilities, selected with **crouch + right-click** (cycles) and used with **right-click**: Shapeshift (60 s), Marionette (60 s), False Identity (90 s), Mind Exchange (120 s). Keys: `souls.manipulation.*`.
- Shapeshift: `/shapeshift <name>` picks the player (online, cached or looked up by UUID/skin profile, offline is fine). Right-click with Shapeshift selected to transform. You then use the **active** ability of that player's Soul (only the active, no passives, fragments or inventory). All damage you deal is cut by 45% (one multiplier per damage event in `SoulPassiveManager.damage`). It lasts until you crouch + right-click the Soul or lose Manipulation; it is saved in the player file and re-applied on join. Chat name, UUID and username are never changed; the TAB name uses `Player#playerListName`.
- ProtocolLib (soft dependency): the visible skin/nametag disguise and False Reality's skin/name scramble rewrite the outgoing player-info packet per receiving player. Without ProtocolLib those parts are disabled (the plugin says so) and the rest still works.
- Resource pack: `manipulation_soul`, `_1.._5`, `_half_a/_half_b` were added (`make_manipulation.py` adds only these files).

## Custom Soul particles

Every Soul has its own pixel-art particle set (5 sprites, 8x8) in `assets/soulssmp/textures/particle/<soul>/`.
A resource pack cannot create new particle *types*, only re-texture existing ones, so each Soul owns one vanilla type and
the pack's `assets/minecraft/particles/<type>.json` points that type at the Soul's sprites:

| Soul | Vanilla type re-textured | Look |
| --- | --- | --- |
| Frost | `snowflake` | crystalline snowflakes, ice shards |
| Flame | `small_flame` | embers, fire fragments, cinders |
| Tide | `bubble_pop` | droplets, swirls, bubbles |
| Tuft | `white_ash` | feathers, wind spirals, puffs |
| Life | `happy_villager` | leaves, pollen, sprouts |
| Ward | `sculk_soul` | dark purple wisps and shadow shards |
| Determination | `crimson_spore` | bright red crystal fragments |
| Speed | `electric_spark` | bolts, slashes, streaks |
| Manipulation | `soul` | twisting, glitching magical fragments |

Side effect: a client using the pack sees these sprites for those vanilla types everywhere (for example `electric_spark`
near lightning rods). Without the pack the normal vanilla particles are shown, so nothing breaks.
Add a new Soul by adding it to `make_particles.py` and to `SoulParticleManager.spriteOf` (use a type no other Soul uses).
`particles.custom` and `particles.custom-density` in `config.yml` switch them off or thin them out.
Rebuild the pack with `python3 make_textures.py`, or add only the particles to an existing unzipped pack with
`python3 make_particles.py <pack folder>`.

## Soul Sovereign

`/soverign on|off`, `/soverign form normal|anger`, and (operators) `/soverign form <player> <normal|anger>` / `/soverign off <player>`.
The command is spelled `soverign` on purpose. Personal use needs `soulssmp.sovereign` (default: op) or `soulssmp.admin`.

- **Form:** the player entity is hidden from every other player (`Player#hideEntity`), who see a floating energy star
  (a flat sprite on an ItemDisplay with a CENTER billboard, so every player sees it facing their own camera; white core and
  lavender glow, made from `art/sovereign_reference.png`; Anger: crimson with a dark-red circle behind it).
  The Sovereign sees the star too, and with `sovereign.hide-own-model` their own character is invisible in third person.
- **Item:** "Sovereign's Will" (persistent data tag `sovereign_item`) opens the menu on right-click; it cannot be dropped, moved
  out of the inventory, crafted with or kept on death, and disappears when the form ends. It is never given if no slot is free.
- **Menu:** Announce Whisper (next chat message is captured and cancelled, then shown only to players within 10 blocks as a
  typewriter title) and Blessings (heads of every online player -> Effects, Souls: cooldown multiplier 1x-10x, Reroll, Soul blessing).
- **Pack:** `make_sovereign.py` adds the flat star sprite (single quad) and textures, announcement fonts (`soulssmp:sovereign`, `_glow`, `_bg`, `_space`),
  the typing sounds (`sovereign.type_normal`, `sovereign.type_anger`) and an animated `<soul>_soul_blessed` item model per Soul.
  It only ever adds files and refuses to overwrite an existing one. `make_textures.py` calls it.
