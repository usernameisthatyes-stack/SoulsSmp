# Souls SMP 4.0 (Paper 1.21.11, Java 21)

**Status: source only. NOT compiled against Paper and NOT tested on a server.**
A syntax check passes; Paper calls are unverified until you build it.

## Build
`gradle build` (JDK 21, Gradle 8.14), or GitHub: push this folder (with the hidden `.github` folder),
run Actions > Build plugin, download the `SoulsSMP-jar` artifact. If it fails, send the `error:` lines.

## Upgrading from 3.0
Delete `plugins/SoulsSMP/config.yml` so the new one is created, and install the new resource pack.
Energy is gone: `/withdraw`, `/soulenergy` and Soul Energy items no longer exist, and old Soul Energy items do nothing.

## Soul Shards (charges)
* Every player holds 0-5 Soul Shard charges, saved with their data.
* Each ability costs `souls.<soul>.shard-cost` charges (default 1). Without enough, nothing happens:
  no cooldown, no charge spent, and an "INSUFFICIENT SOUL SHARDS" message with a bass sound.
* Right-click a Soul Shard item to restore 1 charge. At 5/5 the item is not used up.
* The action bar shows `SOUL SHARDS » ■■■□□ (3/5)` and updates the moment charges change; it is also shown again every `bar.refresh-ticks`.
* New players receive 3 Soul Shard items; `shards.starting-charges` sets how many charges they begin with (default 0).
* The old bonuses are kept: each charge held adds +1% ability strength, and the cooldown table (0.9 / 1 / 2 / 5 / 6%) applies.

## Commands
`/soul`, `/souls`, `/friend ...` for everyone; `/soulstart`, `/soulsadmin`, `/soulrecipes` for admins.

## Messages
Every message is a bold gradient title with an icon and a grey line: ✓ success, ✕ error, ◆ info/shards,
● cooldown. Player names are escaped, so they cannot inject formatting.

## Sounds (config: `sounds.events`)
| Event | Default Sound |
|---|---|
| Restore Soul Shard | `ENTITY_EXPERIENCE_ORB_PICKUP` |
| Right-click shard | `BLOCK_AMETHYST_BLOCK_CHIME` |
| Consume shard (ability use) | `BLOCK_AMETHYST_BLOCK_HIT` |
| Maximum capacity / insufficient | `BLOCK_NOTE_BLOCK_BASS` |
| Ability activation (fallback) | `BLOCK_BEACON_ACTIVATE` |
| Life / Frost / Flame / Ward / Speed | `BLOCK_BEACON_ACTIVATE` / `BLOCK_GLASS_BREAK` / `ITEM_FIRECHARGE_USE` / `BLOCK_BEACON_POWER_SELECT` / `ENTITY_BREEZE_WIND_BURST` |
| Tuft Featherfall | `ENTITY_PHANTOM_FLAP` |
Tuft, Determination and Tide keep their earlier activation sounds. Volume and pitch are in the config, an
invalid name falls back to the default with a warning, and `sounds.min-gap-ticks` stops identical sounds stacking.

## Shattered Souls
With Energy gone nothing shatters a Soul automatically. Admins can shatter one stage (`/soulsadmin`, Shift+right-click
the amethyst icon) or reset it (Shift+left-click). A shattered player's Soul Shard repairs one stage instead of adding a charge.

## Not yet verified
Nothing has been run in game. Test: ability with 0 charges, with enough charges, shard at 5/5, relog and restart,
the action bar, every message, and the sounds.
