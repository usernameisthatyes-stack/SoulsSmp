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
- **No abilities or passives are included.** So the action bar stays empty in normal play until you add them.
- **Glint:** vanilla cannot colour the enchantment glint per item, so each texture has its own soul-coloured shimmer
  animated into it, and the purple glint is turned off.
- **Camera lock** is done by re-setting the view every tick, so moving the mouse may look jittery.
- **Creative mode:** soul items cannot be moved in the creative inventory screen (this prevents copying).
- A lost, `/clear`ed or duplicated soul item is corrected within half a second. With a completely full inventory,
  a missing item returns once a slot is free.
- A player who disconnects during the animation replays it with the **same** soul.
- Data is in `plugins/SoulsSMP/data.yml`. If it is damaged the plugin refuses to start instead of rerolling.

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
