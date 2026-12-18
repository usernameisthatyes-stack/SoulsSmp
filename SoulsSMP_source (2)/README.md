# Souls SMP 4.0 (Paper 1.21.11, Java 21)

**Status: source only. NOT compiled against Paper and NOT tested on a server.**
A syntax check passes; Paper calls are unverified until you build it.

## Build
`gradle build` (JDK 21, Gradle 8.14), or GitHub: push this folder (with the hidden `.github` folder),
run Actions > Build plugin, download the `SoulsSMP-jar` artifact. If it fails, send the `error:` lines.

## Upgrading from 3.0
Delete `plugins/SoulsSMP/config.yml` so the new one is created, and install the new resource pack.
Energy is gone: `/withdraw`, `/soulenergy` and Soul Energy items no longer exist, and old Soul Energy items do nothing.

## Soul Shards (cooldown reduction)
* Every player holds 0-5 Soul Shard charges, saved with their data. Maximum stays 5/5.
* **Abilities never spend Soul Shards** and do not need any. `shard-cost` no longer exists.
* Instead, the shards you hold shorten cooldowns. The cut is taken from the base cooldown at the moment it starts:

| Shards held | 0 | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|---|
| Cooldown cut | 0% | 4% | 8% | 12% | 16% | 20% |

  Example: Frost (75 s) is 75 s with 0 shards and 60 s with 5/5. Edit `shards.cooldown-reduction-percent` to rebalance (capped at 90%).
* It applies to every active ability (all 7 Souls) and to the timed passives Dread Presence (Ward) and Unbroken (Determination).
  Frost Touch's 8 s per-target limiter is a proc limiter, not an ability cooldown, and is unchanged.
* Right-click a Soul Shard item to add 1 charge. At 5/5 the item is not used up.
* New players receive 3 Soul Shard items; `shards.starting-charges` sets how many charges they begin with (default 0).
* Kept as before: each charge held adds +1% ability strength.
* Upgrading: if `config.yml` still has the old reduction table (0.9 / 1 / 2 / 5 / 6%), it is replaced with the new one on startup.
  Old `souls.<soul>.shard-cost` lines are ignored and can be deleted.

## Hotbar text
The Soul Shard bar and every action bar message above the hotbar use the `soulssmp:small` font from the resource pack
(about 25-30% smaller, narrower spaces). It needs the **new resource pack**. Set `bar.small-text: false` for normal-size text.
Anything the small font lacks falls back to the normal font.

## Soul Reforger
A one-use teal recipe book with rounded corners (`KNOWLEDGE_BOOK`, flat 2D item model `soulssmp:soul_reforger`).
* Right-click to use. There is no confirmation menu. The book is removed in the same tick as the click and cannot be reused.
* The new Soul is chosen completely at random from all 8 Souls (the current one is possible). Nothing biases the roll.
* It does not touch Soul Shards, cooldowns or abilities. Abilities are paused during the animation (about 9 s) so nothing fires mid-swap.
* It cannot be used before awakening, or while the Soul is shattered (restore it with shards first), or twice at once.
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

## Commands
`/soul`, `/souls`, `/friend ...` for everyone; `/soulstart`, `/soulsadmin`, `/soulrecipes` (`/soulsrecipe`) for admins.

## Messages
Every message is a bold gradient title with an icon and a grey line: ✓ success, ✕ error, ◆ info/shards,
● cooldown. Player names are escaped, so they cannot inject formatting.

## Sounds (config: `sounds.events`)
| Event | Default Sound |
|---|---|
| Restore Soul Shard | `ENTITY_EXPERIENCE_ORB_PICKUP` |
| Right-click shard | `BLOCK_AMETHYST_BLOCK_CHIME` |
| Consume shard (no longer used; kept for config compatibility) | `BLOCK_AMETHYST_BLOCK_HIT` |
| Maximum capacity | `BLOCK_NOTE_BLOCK_BASS` |
| Ability activation (fallback) | `BLOCK_BEACON_ACTIVATE` |
| Life / Frost / Flame / Ward / Speed | `BLOCK_BEACON_ACTIVATE` / `BLOCK_GLASS_BREAK` / `ITEM_FIRECHARGE_USE` / `BLOCK_BEACON_POWER_SELECT` / `ENTITY_BREEZE_WIND_BURST` |
| Tuft Featherfall | `ENTITY_PHANTOM_FLAP` |
Tuft, Determination and Tide keep their earlier activation sounds. Volume and pitch are in the config, an
invalid name falls back to the default with a warning, and `sounds.min-gap-ticks` stops identical sounds stacking.

## Shattered Souls
With Energy gone nothing shatters a Soul automatically. Admins can shatter one stage (`/soulsadmin`, Shift+right-click
the amethyst icon) or reset it (Shift+left-click). A shattered player's Soul Shard repairs one stage instead of adding a charge.

## Not yet verified
Nothing has been run in game. Test: an ability at 0 and at 5/5 shards (charges unchanged, cooldown 20% shorter), shard at 5/5, relog and restart,
the action bar size with the new pack, every message, and the sounds.
