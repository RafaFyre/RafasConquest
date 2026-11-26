# Steam age: airships, carriers, dogfights, mechs — implementation plan

Drafted 2026-11-24. Nothing here is built. Each stage is a small step you check in game before the next one starts.

## Decided so far

- **Mods:** Create Aeronautics (flight), Create Big Cannons + Warnautics (guns, bombs), Let it Walk! (mechs). Sable Life is **not** used.
- **Air forces** are a third force type, beside armies and fleets.
- **Big Cannons** go on airships and on steam-age sea ships. Earlier ages keep the Medium Cannons.
- **All AI is our own:** one brain per unit, once a second. Every craft is a row of plain numbers. Only a capped number near players become real Sable craft.
- **Mechs come in five classes:** Assault, Frontliner, Artillery, Support (supporting fire, transport, anti-air, radar) and Siege.

## How it fits the code we have

| Need | Reuse | New |
|---|---|---|
| Steering a Sable body | `BattleShips.steer` / `SableShips.spinToward`: set velocity and spin with `addLinearAndAngularVelocity`, teleport only when far off | Altitude hold instead of the swell |
| Unit definitions | `mods/RafasConquest/units/…` JSON + `.nbt` hulls ([unit cards as data]) | `units/air/`, `units/mechs/` folders |
| Lots of units cheaply | `battle/Bodies` (plain arrays, 10k soldiers under 1 ms a step) | `battle/Sky`, the same idea in 3D |
| Unit brains | `FieldBattle` / general AI at 1 Hz | Squadron and lance brains |
| Far craft on screen | `DistantShips`, `RecruitFigures` instancing | Aircraft and mech figures |
| Third force | Fleets split from armies (`Garrison.fleet`, `FleetFigure`, `War` fleets) | Air fleets the same way |
| Aiming a gun from a moving hull | `CannonAim`: ship quaternion → carriage → barrel | Turret frame + Big Cannons ballistics |
| Optional mods | `SableLink.available()`, Sable compiled as `compileOnly` | `AeroLink`, `CannonLink`, `WalkerLink` |

---

## Stage 0 — install and test by hand (you, no code)

Add these to the Reterra instance:
- Create 6.0.10+
- Create Aeronautics 1.3.0+
- Create Big Cannons 5.11.6+
- Create: Warnautics
- Let it Walk! 0.1.5

Optionally add Create: Radars (Sable port), only to see its aiming working. Keep Sable at the version Aeronautics asks for; we are on 2.0.6.

Each test answers a question the code depends on:

1. **Turret inside a turret.** Build an Aeronautics airship with a turret on a bearing, with a Big Cannons mount inside the turret. Does the gun stay attached when the turret turns? Does it fire, and does the recoil push the hull? *(Big Cannons notes say attachment on split ships isn't fully fixed. This is the biggest risk.)*
2. **Which bearing:** Create's mechanical bearing or an Aeronautics physics bearing. Which one leaves the turret as its own Sable body that we can turn by pushing?
3. **Walker with a gun.** A Let it Walk! mech carrying a Big Cannons mount: does it walk, fire and survive recoil?
4. **Bombs.** Do Warnautics bombs dropped from an airship hit blocks and other Sable ships?
5. **Compatibility.** Check with Distant Horizons, Sodium, Veil, our sea swell (does the swell grab airships flying over the sea?) and Siegeworks. Aeronautics lists problems with Iris shaders.
6. **Performance.** With Spark running, place 10, 30, then 60 idle airships and note the tick time. This sets the cap on how many real craft we materialise.

Whatever fails here changes the stages below, so nothing gets built until you report back.

## Stage 1 — bridges

- Compile against Aeronautics, Big Cannons and Let it Walk! the way we compile against Sable: `compileOnly`, touched only from `bridge/`. If one is missing, its feature turns off.
- `CannonLink` reads a mount's muzzle speed, drag, gravity and maximum range for the loaded shell. It also sets pitch and yaw and fires.
- `WalkerLink` drives a walker: walk/steer, gear, jump, crab walk, flight, and reads position and speed. We find which calls to make by reading the CC: Let it Walk add-on's jar, since it already does this.
- `AeroLink` reads and sets propeller throttle and lift on a craft.
- **Check in game:** `/pve debug` commands that make a hand-built mount aim and fire, and make a hand-built walker walk forward.

## Stage 2 — gunnery maths (pure code, unit-tested)

- `battle/Ballistics`, based on Create: Radars' maths (MIT, credited in the file):
  - **Elevation with drag:** closed form for where the shell is at distance x, root-solved for both the low shot and the high lob.
  - **Lead:** where the target will be, allowing for both the shooter's and the target's velocity.
- **Fixes over Radars:**
  - Solve in the world frame, with real up, and only then turn the result into the turret's frame using the hull's full rotation. Radars solves in the ship's own frame and misses whenever the ship rolls or pitches.
  - Find the root from a coarse 10° scan plus bisection, and cache it per gun per target for one second. Radars scans 180 angles per gun per tick.
  - No reflection.
- **Tests:** a known shot hits its target at 0°, 15° and 30° of roll; the lead hits a target crossing at a steady speed.

## Stage 3 — turrets

- A turret is its own Sable body on the bearing that stage 0 chose. We turn it by setting its spin (the `spinToward` pattern), never by teleporting. The Big Cannons mount inside sets only the elevation.
- `Turrets` holds each turret's limits: arc, turn speed and minimum/maximum elevation, read from the craft's JSON.
- **Check in game:** a test ship with one turret tracks a marker you carry, while the ship turns.

## Stage 4 — one airship you can fly with

- **Air cards** live in `units/air/*.json` + `.nbt`. Each gives: kind (`airship`, `fighter`, `bomber`, `carrier`), size, speed, climb, ceiling, hit points, turret slots and bomb bay.
- **Steering** follows `BattleShips.steer` without the swell: hold altitude, turn to heading, keep pace, avoid terrain and other craft.
- **Check in game:** `/pve spawn airship` flies to a point and holds height, and its turrets engage a target.
- **As built (2026-11-24):** instead of spawning from a file, `/pve debug airship take` takes over a hand-built Aeronautics airship (any Sable body) as an air card. Spawning AI airships from files moves to stage 6. Sable already patches Create's Schematic and Quill to save and place builds together with their moving parts, so that's the likely route.

## Stage 5 — air fleets as a third force

- Each hold may raise an air fleet, with its own map figure and its own place in `War`, mirroring how fleets are done. Air fleets only fight air fleets at first, settled by the numbers (autoresolve).
- **Your answers (2026-11-24):**
  - Only cities with an airfield raise air fleets. Players place an Airfield block in a city they hold, and AI nations' cities get one by themselves in the Steam age, largest first.
  - Air fleets unlock with the Steam age and cost nothing yet.
  - Each air fleet has fixed numbers: 1–3 large, 3–5 medium and 3–7 light airships, plus 4–24 fighters, which don't count as airships.
- **As built:** `AirFleet` and the Airfield block, plus air wings in AI wars. A wing flies from its leader's airfield nearest the battle, two wings over the site fight by the numbers, and the beaten one flies home. Wings appear on the world map and the nation screen. Not yet done: players commanding their own air fleet on the Grand Strategy map, and a recipe for the Airfield block.
- **Questions for you before this stage (asked and answered above):** where air fleets are raised (foundries? any city? only capitals?), what they cost, their crew per craft, and which steam-age techs unlock them.

## Stage 6 — air battles (dogfights and airship lines)

- **Height (your rule, 2026-11-24):** an air battle starts 200 blocks up, at the battle site's surface block y + 200.
- **Split into three parts:**
  - **6a, built 2026-11-24:** `battle/Sky` runs the battle as numbers. Squadrons think once a second: fighters fly in sixes and chase, break away and come round; airships fly in threes, climb above their foe and lie broadside at three quarters of gun range. Hits are by chance. An outmatched side flees, and winners give up the chase 600 blocks out. 2,000 craft take 0.27 ms a step. Each kind has its own card (`large_airship`, `medium_airship`, `light_airship`, `fighter`), with ceilings raised to 400 for the height rule. AI air battles are now fought in it.
  - **6b, built 2026-11-24:** an air battle within 1,500 blocks of a player is fought live, at the real ground + 200. Craft go to players within 2,500 blocks twice a second and are drawn as flat instanced figures, smoothed between updates: each side in its nation's banner dyes, as naval ships' sails are. Test it with `/pve debug battle type airbattle <airships> <fighters>`.
  - **6c, after stage 0:** turn the nearest craft into real Sable airships, spawned from hand-built airships saved with Create's Schematic and Quill.

- **`battle/Sky`** keeps one row per craft (position, velocity, heading, health, ammunition, target) in plain arrays, with a spatial grid rebuilt each step.
- **Squadron brains at 1 Hz:**
  - Fighters pursue, break off when hit, extend and come back.
  - Airships hold height and form a broadside line. Being higher counts the way the wind gauge does at sea.
  - Hits are resolved as numbers.
- **Materialising craft:** the nearest N craft to each player (N from the stage-0 Spark test, probably 30–60) become real Sable craft. They materialise at range R and dissolve at R + margin, spread over a few ticks. Their real damage is written back into the numbers.
- **Distant craft** are drawn as instanced figures, like distant ships.
- **Target:** 2,000 craft in under 2 ms a step, with a benchmark test like `BodiesTest`.

## Stage 7 — air over land and sea

- Air fleets can join a land battle, siege or sea battle they fly over.
- **Bombers:** far from players their bombs are numbers against `FieldBlock`s. Near players they drop real Warnautics bombs.
- **Morale:** the first bombing of a block is a fright shock.
- **Anti-air:** Support mechs and anti-air guns on ships and walls shoot at sky rows.

## Stage 8 — carriers

- Fighters launch from the carrier's deck card slot. A fighter within about 20 blocks of its carrier is taken back aboard; no physics landing.
- Planes lost or recovered refill over time.
- When the carrier dies, its aircraft aboard die with it, and those in the air fight on until their fuel runs out.

## Stage 9 — mechs

- **Mech cards** live in `units/mechs/*.json` + `.nbt` walker hull, with a class (assault, frontliner, artillery, support, siege). They belong to **armies** (land force), as a new `FieldBlock` kind.
- **Behaviour by class**, using the general AI:
  - Assault charges a weak point (flank/rear shocks count double).
  - Frontliners hold and rotate out when worn down.
  - Artillery lobs shells at a chosen area.
  - Support covers, carries troops, shoots at aircraft and gives radar (its side sees farther).
  - Siege targets walls and gates.
- **Near players** they are real Let it Walk! walkers driven through `WalkerLink`, with turrets from stage 3. Far away they are rows and figures.
- **Questions for you before this stage:** where mechs come from, how many a typical army fields, crew per mech, and costs and unlocks.

## Stage 10 — steam-age sea ships switch to Big Cannons

- Steam-age ship cards name Big Cannons turrets instead of Medium Cannons. Broadside AI keeps its logic and aims through `Ballistics`. Earlier ages are unchanged.

---

## Performance rules for every stage

- Brains run at 1 Hz; rows step at 20 Hz in plain arrays and must be safe to move onto a worker thread later.
- There is a hard cap on real Sable craft per player area. Materialising is budgeted per tick.
- Aiming is cached per gun per second. Real Sable craft only solve shots against targets near players.
- Clients get positions at a low rate and interpolate. Nothing is sent every physics tick to every player.
- Keep Java processes few while testing (PC memory).

## Still open (your call)

1. Where air fleets and mechs are raised, how many, crew per craft, and costs.
2. Which steam-age techs unlock which craft and mech classes.
3. Whether Create: Radars should also be installed for players to use by hand. It isn't needed by our AI.
