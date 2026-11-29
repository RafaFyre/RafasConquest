# The Levitite Age — staged build plan

Written 2026-11-25 from `levitite-age-design.md`, where all the design decisions live.

**Rules for the build:**
- Each stage is small and gets checked in game before the next one starts.
- Every stage ends with a jar swapped into the Prism Reterra instance, with javaw closed first.

## Where it's built
- A new branch, **`levitite-age`**, in its own worktree, cut from **`steam-age`** (08a221f). That branch already holds everything air:
  - the CBC bridge (`CannonLink`, `CannonMounts`, `BigGuns`),
  - `Ballistics`,
  - `Airships` / `AirHelm` / `AirCard`,
  - `Turrets`,
  - the `Sky` simulation, `SkyShips` and `SkyFigures`,
  - `AirFleet` and air battles.
- **Unmerged branches this depends on:**
  - `steam-age`: the base, not yet merged into `city-generation` or `main`.
  - `economy`: needed for stage 2 only.
  - `city-management`: the FP2 side, which gets its own plan later.

---

## Stage 1 — the age exists
- `Age.LEVITITE` comes after `STEAM` as a side-grade.
- It gets a world-option tick box like the other ages, and a fifth column in the view-only tech tree screen.
- Air content checks `steamAge() || levititeAge()` where it now checks only Steam.

**Check in game:** the world options show the age; the tech tree shows the column; a Levitite-age nation still raises air fleets.

## Stage 2 — levitite ore
- **Blocks and items:**
  - A `levitite_ore` block with a `purity` state from 1 to 4.
  - A `raw_levitite` item; mining gives `purity` × raw levitite (loot table).
  - Deepslate texture with pale crystal flecks; our own art.
- **World generation:**
  - Exactly **one mega vein per province**, placed near bedrock (y −60 to −50).
  - Its **size** (ore block count) and **purity** are seeded per province (`SeedHash` with the province id), and the province's numbers are saved so the economy can read them.
  - Veins are generated as their chunks generate, from `ProvinceMap`.
- **Refining:**
  - A Create **crushing** recipe turns raw levitite into levitite dust.
  - A heated **mixing** recipe turns dust, zinc nuggets and water into Aeronautics' `levitite_blend` fluid.
  - From there Aeronautics' own heat crystallisation makes the blocks.
- **Command:** `/pve debug levitite <here|province>` prints the province's vein (centre, size, purity) and can teleport there.

**Check in game:**
1. Find a vein with the command.
2. Mine it and check the drop counts.
3. Crush, mix and crystallise it.
4. Float a small contraption on the result.

## Stage 3 — levitite as a strategic resource *(waits for `economy` to merge)*
- Each province produces a `levitite` good, its output = vein size × purity × workers (economy production).
- Nations value provinces by their levitite: AI war goals weigh it in the Steam and Levitite ages.
- `NationScreen` shows the levitite output.

**Check in game:** province outputs differ; an AI nation targets a rich vein.

## Stage 4 — levitite hulls fly level (AI)
- **New air cards**, levitite corvette / frigate / cruiser, plus `.nbt` hulls with levitite cores instead of balloons.
- They are fast compared to today's 8 b/s airship card; exact numbers get tuned in game.
- **Flight:** our forces drive the Sable body, kept level, with yaw only. Inertia and a thrust-to-weight ratio come from the card, and the speed-dependent drag mimics Aeronautics' levitite feel.
- **Height is a weapon:** each card has `armour_top` / `armour_belly`, and captains choose a height that faces the target's weak side.
- Reuses `AirHelm`, `Airships` and `SkyShips`.

**Check in game:** `/pve debug airship spawn levitite_corvette`, `goto`, `hover`, then two corvettes circling each other at different heights.

## Stage 5 — the player flies a ship (captain)
- **Controls:** at a levitite ship's helm, WASD plus up/down thrust and yaw, kept level.
- **Engine heat:**
  - The afterburner overheats and cuts the engines for some seconds.
  - A fire-suppression charge cools the engines and puts out fires.
- **Minimal readout:** altitude, vertical speed and engine heat (the full HUD is stage 8).

**Check in game:** take off, climb, strafe, overheat and recover, land.

## Stage 6 — calibre classes and shells
- **Barrel → class** (approved): autocannon = light, plain barrel = medium, built-up large = heavy, built-up very large / thick chamber = super-heavy. The class is read from the assembled cannon's blocks.
- **New shells per class:** our own items with their own CBC `munition_properties` files (damage, explosion, penetration, gravity, drag, recoil).
- **Shell-fits-barrel check** when loading, for crews and for players.
- **HighFleet's gun rules on top:**
  - Armour subtracts damage.
  - Traverse is the inverse of class.
  - Medium and up splash.

**Check in game:** one gun of each class fires its own shell; a heavy shell won't load into a light gun; a light gun barely scratches armour.

## Stage 7 — the volley rhythm
- **The cassette:** holding fire fires the full volley, then the whole gun group reloads together, with a ready state.
- **Enemy readiness shown:**
  - a "loaded" marker over enemy ships, coloured by ammo type;
  - **red aim beams** about 0.5 s before a volley.
- **AI temperaments from `Personality`:**
  - *volley-dancer*: fires a full volley, then dodges until reloaded;
  - *pacer*: fires part volleys while moving.

**Check in game:** watch both temperaments fight; dodge a telegraphed volley.

## Stage 8 — the HUD
- **8a, layout:**
  - corner CRT monitors (ammo cassette and lamps; own cut-away; target cut-away with orange magazines);
  - amber vector overlay (heading, POW/ETL/ETR/T/W, M/S and ALT tapes);
  - yellow centre-top warnings.
  - The cut-aways are drawn from the Sable body's blocks.
- **8b, effects:**
  - weather (haze and low contrast in rain, snow and sandstorms; shorter visual range at night; static in storms);
  - combat (shake on near hits, glitches when the bridge is damaged, blackout in hard manoeuvres, fire and lock lamps).
  - Veil is used where it helps.

**Check in game:** read a fight from the HUD alone, in clear weather and in a storm.

## Stage 9 — sound per calibre *(waits for the user's sound file)*
- Each class gets its own firing sound.
- Distant guns arrive late (distance ÷ speed of sound) and as low rumble only.
- Cockpit sounds: reload, ready chime, lock tone, fire alarm, and a missile beep that speeds up as it closes.
- Hooks into `BattleSounds`.

**Check in game:** tell the classes apart with eyes closed.

## Stage 10 — missiles and interception
- **Heat-seeking anti-ship missile:** can be shot down in flight and while still on the launching ship.
- **Flares**, which must be timed.
- **Proximity flak** on medium guns and up, using CBC's proximity fuze.
- **AA missile:** a shrapnel cone that needs a fire-control radar block, and shows which way an attack is coming from even when it misses.
- **Interception:** shells against missiles, rockets and shells of medium class and up only, as a capped check.

**Check in game:** survive an incoming missile three ways (flak, AA missile, flares plus a dodge).

## Stage 11 — fighters with jobs
- Carriers launch fighters in formations of up to 3.
- **Jobs:** intercepting missiles and fighters, rocket runs on agile ships (forcing an overheat), bombs on slow ships, baiting AA missiles, screening a carrier's escape, scouting.
- Built as `Sky` simulation behaviours first, then as live fighters near players.

**Check in game:** each job seen at least once in a test battle.

## Stage 12 — whole fleets live
- **No cap:** every levitite craft is in the `Sky` simulation and drawn through GPU instancing (`SkyFigures`, levitite hull shapes).
- Real Sable ships appear near players, as now.
- Levitite kinds are added to `AirFleet` and air battles.

**Check in game:** a full fleet battle with a frame-rate and Spark check.

## Stage 13 — rising through the ranks
Controls follow `Rank` (approved mapping):

| Rank | Role |
|---|---|
| Soldier | Gunner (lays and fires one gun) or fighter pilot |
| Corporal / Serjeant / Captain | Captain of a corvette / frigate / cruiser or carrier (stage 5 controls) |
| Major | Squadron: flies own ship and orders 2 others |
| Colonel | Several squadrons, from own ship or the battle table |
| Marshal | A fleet, from the battle table |
| Grand Marshal | Several fleets, from the Grand Strategy map |

The HUD shows what each rank needs.

**Check in game:** play one battle at each rank band.

---

## Later, not staged yet
- Pitch and roll (ships kept level until then).
- The FP2 side of the age (levitite refineries and city ideas), planned once `city-management` merges.
- Guided rounds and the full special-ammo shop.
