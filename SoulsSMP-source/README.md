# Souls SMP (Paper 1.21.11)

## Read this first: what has and has not been tested
**Tested:** compiles against Paper's 1.21.11 API source; 11 automated tests pass (environment rules, inventory
click rules, duplicate removal, action bar states, spin maths, saving and no-reroll); resource pack files
cross-checked.

**Not tested:** nothing has run on a real Minecraft server or client. The build machine could not download Paper
or Minecraft. Treat in-game behaviour as unverified until you complete the checklist below.

## Install
1. Use a Paper **1.21.11** server on Java 21.
2. Put `SoulsSMP-0.1.0.jar` in `plugins/` and start the server.
3. Give players the resource pack, either way:
   - Host `SoulsSMP-resourcepack.zip` at a direct-download link, put the link and the SHA-1 (from the `.sha1.txt`)
     in `plugins/SoulsSMP/config.yml`, and restart; or
   - For a quick test, drop the zip into your own client's `resourcepacks` folder and enable it.
4. As an OP, run `/soulstart`.

## Commands
| Command | Who | What |
|---|---|---|
| `/souls` | everyone | Information menu (never changes a soul) |
| `/soulstart` | OP, in game | Runs selection for everyone online without a soul; later joiners get it automatically |
| `/soulpreview` | OP | 20 s sample action bar (added so you can check icons before abilities exist) |

## Behaviour to know about
- Every soul's passives and ability are coded in `soul/souls/`; each tooltip is generated from them.

## In-game test checklist (use two accounts)
- [ ] `/soulstart` by non-OP is refused; by OP: rise, nine orbs, spin, merge, descend, blindness, coloured title.
- [ ] Item is animated in inventory, hotbar, main hand and offhand, and the size looks right.
- [ ] Try to lose it: Q, drag outside, chest, ender chest, bundle, shift-click, number keys, F over a chest slot,
      item frame, armor stand, decorated pot, shelf, death with and without keepInventory.
- [ ] Disconnect mid-animation and rejoin; restart the server mid-animation.
- [ ] Join with a new account after `/soulstart`; rejoin an old one (no replay).
- [ ] `/souls`: every click type does nothing except navigate.
- [ ] `/soulpreview` as Flame: DISABLED in water and open rain, normal under a roof. Tide/Frost: DISABLED in Nether.

## Adding a passive or ability
Each soul has one file in `src/main/java/dev/soulssmp/soul/souls/`. Implement `Ability` or `Passive` and add it to
that soul's list. The plugin then handles holding rules, environment rules, charging, cooldown saving, the action
bar and the `/souls` pages. An event-based passive must check `AbilityManager.passivesActive(player)`.
Triggers available now: right-click and sneak + right-click (add more in `Trigger` and `AbilityManager`).

## Build from source
`./gradlew build` (needs internet the first time; jar appears in `build/libs/`).
Resource pack: `python3 tools/generate_pack.py build/pack` (needs Pillow).

## Energy, admin menu and recipes
Not yet tried in game.
- `/soul withdraw <amount>` (everyone), `/souladmin` (permission `soulssmp.admin`).
- Each Soul Fragment is exactly 1 Energy. A death drops one fragment and costs 1 Energy, never below 1 (not with keep inventory).
- Which 4/10 state applies is `energy.four-state` in `config.yml`; starting Energy is `energy.starting`.
- Admin multiplier 1.0x leaves the Energy tier in charge; 2.0x-10.0x replaces it.
- Recipes are saved in `plugins/SoulsSMP/recipes.yml`, created on the first save.

## Restoration Soul Ritual
Not yet tried in game. Install the new resource pack (textures, models).
1. Set the Restoration Book's recipe in `/souladmin` > Crafting Table (or `/soulshrine book`), and place a shrine (`/soulshrine give`).
2. A 1/10 player stands on it and right-clicks the book.
3. Anyone drops 5 Soul Fragments on top; the owner then holds their soul within 5 blocks and presses drop.
4. After 3 minutes the soul returns at 5/10. During those minutes 30 block breaks destroy the shrine.
- `/soulshrine cancel` (within 8 blocks) ends a ritual; fragments are refunded only before the final countdown.
- Running rituals are kept in `shrines.yml` and resume after a restart.
- Sounds are layered from the game's own, listed in `restoration/RitualSounds.java`; they play on the Jukebox/Note Blocks slider.

## Soul powers: choices made where the specification was silent
Not yet tried in game. Change the constants at the top of each soul class; the tooltip follows.
- Allies are players on the same scoreboard team (the plugin has no friend system of its own).
- Fireball: 8 to 6 hearts measured from the impact, 50 block range. Sonic Boom: 7 to 6 hearts by distance, 20 block range.
- Chilling Touch and Rapid Impact effects last 3 seconds. Frost Walker is level I.
- Fire Aspect II is applied on hit; weapons are not given the enchantment.
- Infernal Touch smelts raw iron, gold, copper and ancient debris.
- A Shattering Blow into a raised shield breaks the shield and is used up.
