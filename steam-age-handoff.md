# Steam age handoff: airships, carriers, dogfights, mechs

Written 2026-11-24 to carry this work into a new session. The full plan is `steam-air-mechs-plan.md`, in the worktree root. The design memory is `steam-air-mechs.md` in Claude's project memory.

## Where the work is

- **Branch `steam-age`**, in the worktree `.claude/worktrees/steam-age`. It was cut from `city-generation` at `3a910cc`.
- **All of it is uncommitted** in that worktree. Commit only with the user's OK.
- **Jar:** `rafasconquestPREALPHA-0.1.0.3a910cc-steam.jar` is built from it. It's swapped into the **Prism** instance (`%APPDATA%\PrismLauncher\instances\RafasConquest1.21Reterra\minecraft\mods`), and a copy is in the main `build/libs`. The previous `...dd2fc47.jar` moved to `mods-old-rafasconquest`.
- **Instance:** Prism is the instance the user plays now. The CurseForge copy is stale.
- **Mods installed in Prism:**
  - Create Aeronautics 1.3.3 (bundled)
  - Create Big Cannons 5.11.7
  - Ritchie's Projectile Library 2.1.2
  - Create: Warnautics 1.1
  - Let it Walk! 0.1.5
  - plus Create 6.0.10 and Sable 2.0.6, already there
- **Nothing tried in game yet.** Stages 1–6b are stacked untested, which goes against the user's one-stage-at-a-time rule. The next step is the user's in-game test, not more building.

## Decisions the user made

- **Mods:** Aeronautics for flight, Big Cannons (+ Warnautics) for guns and bombs, Let it Walk! for mechs. Sable Life is **not** used: its code is built for about a dozen creatures, and we field hundreds to thousands.
- **Our own AI:** one brain per unit at 1 Hz, every craft a row of plain numbers, and only a capped set near players as real Sable craft.
- **Air forces are a third force**, beside armies and fleets.
- **Big Cannons** go on airships and on steam-age sea ships. Earlier ages keep the Medium Cannons.
- **Mech classes:** Assault, Frontliner, Artillery, Support (supporting fire, transport, anti-air, radar) and Siege.
- **Airfields:** only cities with an airfield raise air fleets. Players place an Airfield block in a city they hold. AI nations' cities get one by themselves in the Steam age, largest first.
- **Unlock and cost:** the Steam age being on unlocks air fleets, with no cost yet.
- **Air fleet make-up:** fixed counts, no crew drawn. 1–3 large, 3–5 medium and 3–7 light airships (6–15 airships), plus 4–24 fighters, which don't count as airships.
- **Height:** an air battle starts at the site's surface block y + 200.
- **Colours:** craft use their nation's banner colours as naval ships do: the base dye, with the first layer as a band or stripe.

## What was built, stage by stage

| Stage | What | Main files |
|---|---|---|
| 1 | Bridges, compile-only against Create (+ its nested Ponder), Big Cannons and Let it Walk! | `bridge/CannonLink`+`CannonMounts`, `bridge/WalkerLink`+`Walkers`; `build.gradle`, `gradle.properties` |
| 2 | Gunnery that steps Big Cannons' exact per-tick flight: low shot, lob, lead from a moving ship, aim correct on a tilted hull | `battle/Ballistics` (+ test) |
| 3 | Turrets: a Sable body holding a Big Cannons mount, turned by spin about its own up; the mount lays only its pitch | `bridge/TurretLink`+`Turrets` |
| 4 | Air cards; taking over a hand-built airship and flying it (velocity + capped levelling spin) | `battle/AirCard`, `battle/AirHelm` (+ test), `bridge/AirshipLink`+`Airships`, `rafasconquest_units/air/*.json` |
| 5 | Air fleets as a third force: airfields, AI airfield building, air wings in wars, shown on the world map and nation screen | `politics/AirFleet` (+ test), `politics/Airfields`, `content/AirfieldBlock`, `Politics`, `War`, `Lands`, `MapLands`, `PoliticsSync`, `client/map/TitleLayer`, `client/NationScreen` |
| 6a | Air battles as numbers: squadrons, guns, fleeing, pursuit limit; 2,000 craft at 0.27 ms a step; AI air battles fought in it | `battle/Sky` (+ test), cards `large_airship`, `medium_airship`, `light_airship`, `fighter` |
| 6b | Live air battles near players: positions sent twice a second (message id 120), drawn as instanced banner-coloured sprites | `politics/SkyBattles`, `client/SkyFigures`, `net/ConquestNetwork.SkyView`, `Wars` (Front hooks) |
| 6c | Nearest craft with a hull (up to 30 within 400 blocks of a player) fly as real Sable bodies, built and held like naval battle ships: air card `hull` names a ship card, `SableShips.assemble` builds in the air, bodies pulled onto their Sky rows; their figures hidden (kind bit 8). Placeholder hulls: large→xlarge, medium→large, light→medium, built without mast or sail (`SkyShips.unmasted`; sea ships keep theirs) | `bridge/SkyShips`, `SableLink.flySky`, `SkyBattles.flyReal` |
| 7 | Air over battles: new bomber kind (2–8 per fleet, card `bomber`); air cards gain `ground_damage`, `ground_reload`, `ground_shells`, `drops`. A wing over its war's battle with no foe wing there adds its strikes as soldiers out of sight (`Politics.airSupport`, 120 s reckoned); live, it circles the field (`Sky.orbit`) and strikes enemy `FieldBlock`s (`FieldBattle.airStrike`: damage + fright on the first strike), with real Big Cannons HE shells (impact fuze) dropped or fired near players. Anti-air: steam-age ships at sea let 60% through and down 10% of strikers; fighters only in the air battle | `politics/SkyBattles.support`+`strike`, `bridge/CannonLink.strike`, `CannonMounts.shell`, `AirFleet`, `bomber.json` |
| Arming A | Gun layout from the user's sketch (`battle/AirGuns`: large 9 Big Cannons + 6 autocannons, medium 6 + 4, light 3 + 4). Test `/pve debug airship spawn [card]`: the hull, unmasted, with its first Big Cannon (steel: mount, QF breech, chamber over the mount, two barrels, cannon 2 above the mount), loaded (big cartridge Power 4 + solid shot) and assembled by reflection after the hull is a Sable body; flown by the airship helm (goto/hover) | `bridge/CannonMounts.bigCannon`+`fit`, `SkyShips.spawn`, `AirshipLink.spawn`. Crews: each assembled gun gets a Recruits siege engineer (as gunships' gunners) at a post 2 blocks behind its breech, held there as the ship moves; it lays the gun 3°/tick on its mark (test order `/pve debug airship shoot <xyz>|stop`, else its own target), within ±70° of rest and the card's elevation, fires when laid, reloads (cartridge + solid shot into the assembled cannon) after 8 s | `bridge/BigGuns`, `CannonMounts.reload` |

**Test commands** (all under `/pve debug`):
- `cannon info|fire|aim <xyz>|lob <xyz>`
- `walker <forward|back|left|right|jump|stop> [gear]`
- `turret add|aim|lob|follow|fire|hold|clear`
- `airship take [card]|goto <xyz>|hover|release`
- `sky <airships> <fighters>|stop`

**Tests:** these pass: Ballistics 7, AirHelm 3, Sky 5, AirFleet 2, Politics 25, UnitCards 4. The full suite has 3 failures that also fail on the base `3a910cc`: SiegeTest trebuchets, SwellTest water shader, and DialogueTest (CourtSession "faction").

## Biggest unknowns (only the game can answer)

1. Whether Big Cannons' yaw convention (copied from Create: Radars: `atan2(dz, dx) + 270`) points guns the right way.
2. Whether a Big Cannons mount stays attached inside a turret that is its own Sable body, and which bearing gives such a body. This is stage 0's test 1–2; Big Cannons notes say attachment on split ships isn't fully fixed.
3. Whether our velocity push fights Aeronautics' own lift, and whether our sea swell grabs airships over water.
4. How the sky sprites look and sort against Distant Horizons.

## Shortcuts left in the code (each marked `shortcut:`)

- **Gunnery:**
  - shots are solved from the mount's middle, not the muzzle
  - the ship's spin isn't added to the shell
  - other dimensions' gravity and drag multipliers are ignored
  - autocannons read as speed 0
- **Turrets:** one set of limits for all of them, taken from the last airship taken over.
- **Airships:** they don't avoid other craft. Unloaded ground counts as no ground.
- **Guesses to tune:**
  - an AI airfield every 6 days per nation
  - rebuilding 1 of each airship kind and 2 fighters a day
  - air wings fly at twice an army's march
  - every card's numbers
  - fleeing below 0.25 of the foe's strength, pursuit to 600 blocks, clear at 1,500
- **Real sky craft (6c):** REAL 400 blocks and REAL_MOST 30 are guesses; hulls are borrowed sea hulls; craft don't avoid each other; flags carry no nation; real hits don't count, the numbers still decide.
- **Airfield block:** creative tab only, no recipe.
- **Grand Strategy:** players can't yet command their own air fleet on the map. Their airfields' fleets only fly in their nation's wars.

## Next, in order

1. **The user tests stages 1–6b in game** (suggested order: start-up, cannon aim, walker, `sky 30 60`, airship + turret), and fixes come from that.
2. **6c built** (untested): the user should make real airship hull .nbt files as ship cards and point each air card's `hull` at them; real damage is not yet written back into the rows.
3. **Stage 7 built** (untested). Real damage near players is counted twice: live blocks take the strike's numbers and the real shells hit them too. Battle side 0 is assumed to be the attacker. Anti-air buildings for cities and watchtowers come later (user, 2026-11-24).
4. **Stage 8:** carriers. **Stage 9:** mechs in armies. **Stage 10:** steam-age sea ships switch to Big Cannons.
5. **Still the user's call:** how mechs are raised and how many per army; which techs unlock what once research exists.

## House rules to keep

- Run `graphify query` before reading code (see `CLAUDE.md`), and `graphify update .` after changing code.
- "Build" or "swap" means: check no `javaw` runs, build, move the old jar to `mods-old-rafasconquest`, and copy the new one into Prism's `mods`. Never delete jars from `build/libs`.
- Design gaps about who, where and how many go to the user, not decided for code convenience.
- Keep Java processes few: the PC has crashed under load.

## Airship test control (2026-11-24, untested)

- **Crew of two per Big Cannon** (`bridge/BigGuns`): a Recruits siege engineer gunner 2 blocks behind the breech lays and fires; a loader beside him reloads (cartridge + solid shot) 8 s after each shot. No gunner: never laid or fired. No loader: never reloaded.
- **Strategy Board control:** `/pve debug airship spawn [card]` ties the airship to the nearest Strategy Board (32 across, 16 up/down). Opening that board's battle screen lists it as a gunship card, its crew as soldiers, in or out of battle. Right-click the ground: it flies there at its height. Right-click within 20 blocks of another airship: its crews fire on that ship. Card menu Hold: it hovers. (`AirshipLink.unitInfo`/`hornOrders`, unit numbers from 1,000,000; `StrategyBoardBlock` records the board a player opened.)
- **Target practice:** `/pve debug airship dummy [card]` (default medium) spawns an unarmed, uncrewed grey airship hovering 30 ahead and 15 up.
- **Fixes after the first in-game test (2026-11-24):** the gun never assembled ("NOT assembled: null") because cannon blocks set in code aren't joined; `CannonMounts.join` now joins them (`BigCannonBlock.onPlace` + `setConnectedFace`) and assembly failures report Big Cannons' own reason. Units in the battle screen carry a height and a card name (`UnitInfo.y`, `name`): airships show "PROTO AIRSHIP" and are picked by clicking about their middle where they fly. Jar: `...3a910cc-crewfix.jar`.
- **Board fix (2026-11-24):** the ship fell and left the board once its cannon assembled, most likely Sable splitting its body under a new id (assembly lifts the cannon blocks out). Airships now keep a fixed id; the helm re-finds a lost body by our tag, else the body nearest where it was last seen, and logs `[airship]` either way. The board lists airships tied to any Strategy Board within 32 of the player. `/pve debug airship list` shows each airship's body, board and state. Not confirmed: guns' mount positions go stale if the hull really moved to a new plot. Jar: `...3a910cc-boardfix.jar`.
- **Ship selection (2026-11-24):** the battle screen outlines a selected airship's hull in gold at its deck (as sea ships are) and no longer lights its crew; units carry `hull` {length, width, bow x, bow z}; airship positions are their deck middle. Jar `...3a910cc-shipselect.jar` built, not yet swapped (game was running).
- **Targeting (2026-11-24):** the server sends enemy airships within 600 blocks with the unit list (`UnitsState.foes`); right-clicking near one on screen with airships selected orders them to fire on it. While it has a target and is not under way, an airship turns bow on to it (its test gun bears over the bow). Crews already lay, fire when laid and loaded, and reload after each shot. Jar `...3a910cc-targeting.jar` swapped in (includes ship selection).
- **Reloading (2026-11-24):** firing leaves the burnt cartridge case in the chamber, so reloads were refused. `CannonMounts.reload` now takes the case out, loads a full cartridge and a solid shot, and shuts the quick-firing breech (Big Cannons will not fire it open); a failed reload is retried after 1 s. Loaders carry big cartridges and solid shot, topped up to 16 below 4 (bottomless), one of each used per reload. The unit card shows RELOADING (mode 5) while any gun aboard is reloading. Jar `...3a910cc-reload.jar` built; not swapped while the game ran.
- **Approved in game 2026-11-25:** spawn, board control, targeting the dummy, crew aiming, firing and reloading all work with `...3a910cc-reload.jar`.

## Broadside and turreted airships (2026-11-25)

- **User's design:** six cards, Large/Medium/Light each Broadside and Turreted. Broadside: a Big Cannon every 4 blocks down both sides (as gunships), plus a raised second gun deck 2 blocks inboard with autocannons every 4 (between the Big Cannons). Light ships: autocannons only. Turreted: L 3 / M 2 turrets of 3 Big Cannons each, autocannons down the sides; Light turreted one turret of 3 autocannons. Build order: (1) broadside Big Cannons + circling AI, (2) autocannons, (3) turrets on Sable joints. Open: Light turreted side autocannons or turret only; turreted ships' autocannons on the side rail?
- **Step 1 built (untested):** cards `large_broadside` (12 Big Cannons) and `medium_broadside` (10), `AirCard.style`, `AirGuns.broadside` from the hull; spawn assembles and crews every gun (2 engineers each). Broadside AI: with a target and no course, `AirHelm.circle` flies round it at 0.75 of gun range keeping the side it started on (`Craft.side`) turned in.
- **Balloons and no oars (user, 2026-11-25):** `style/AirBalloons`: hollow wool envelope (2 shorter than hull, 1 wider each side, 7 tall: guesses), red band. Hanging: 9 empty blocks between deck and envelope, chains from the side rails every 6 from the full-beam corners, nudged off any gun's swing. Riding: envelope straight under the keel. Card field `balloon` (large_broadside hanging, medium_broadside riding). Oars become spruce planks on airships. `Craft.deckAbove` keeps positions on the deck of a riding ship.
- Tests: AirHelm 4, AirGuns 2, AirBalloons 2, UnitCards 4, ShipHulls 9 pass. Jar `...3a910cc-broadside.jar` built; not swapped while the game ran.
- **Approved in game 2026-11-25:** broadside airships, circling, balloons (`...3a910cc-broadside.jar`).
- **Big Cannons in our instancing, stage 1 of 3 (2026-11-25, untested):** user wants them drawn by our GPU instancing near and far, on our airships, on far sky-battle craft and for any Big Cannon. Stage 1 built: `client/BigCannonFigures` draws every loaded `createbigcannons:pitch_contraption` as one shared model of its blocks (`OarFigures.figure`, via the hull model builder), posed by the entity's `applyLocalTransforms` and its Sable ship; Flywheel's visualizer for that entity type is cleared by reflection and `mixin/ContraptionRendererMixin` stops Create's plain renderer. If our drawing throws, Create draws them again. Stage 2 (far: server sends airship guns past entity range) and stage 3 (far sky craft as instanced hulls with cannons) to come.
- **Sky battle command types (2026-11-25, untested):** `/pve debug battle type airbattle <airships> <fighters> [classic|broadside]`; broadside flies `large_broadside`/`medium_broadside` for the large and medium (light stays plain). Real sky craft (`SkyShips.build`) now get their card's balloon in their side's dyes and, if broadside, side Big Cannon blocks (decorative, uncrewed). `SkyShips.outfit` builds hull + guns + balloon for both the test spawn and sky craft. Jar `...3a910cc-skytypes.jar` (includes cannon instancing) built; not swapped while the game ran.
- **Sky battle fixes (2026-11-25, untested):** crash near a sky battle fixed: real craft were built above the build limit (y 320), where no blocks are set, so Sable made massless bodies and Rapier panicked ("No center of mass"). `SableShips.assemble` now builds sky craft low enough to fit and `place` lifts them. Far airships (out to 2,000 blocks) are now their real blocks (hull, Big Cannons, balloon) in our hull instancing (`SkyFigures` → `OarFigures.skyHull`), built from `SableLink.skyCraft`, the same list the server builds the real craft from; fighters and past 2,000 stay flat figures. Classic battle craft now carry their Big Cannons as blocks too (before, only broadsides did). Command is `/pve debug battle type airbattle`. Jar `...3a910cc-skyfix.jar`, swapped.
- **Gun aim throttled (2026-11-25, untested):** `BigGuns.work` solved the full ballistics aim for every crewed gun every tick (the heaviest airship cost). Now each gun solves it every `AIM_EVERY` = 10 ticks, staggered by mount, laying toward the last solution between; the still-there check runs on those ticks too, and `CannonLink.lay` (a mount update to every player near) only when the gun moves. If shots miss moving targets, try 5. Jar `...3a910cc-aimthrottle.jar`, swapped.
- **Air battle start sped up (2026-11-25, untested):** the last air battle took ~100 s to start: 45 s surveying shores with the world generator (9,928 readings) and 47 s generating camp ground. Air battles now take shores from the world map (`Terrain.mapShores`) and pitch no camps (as fleets; `buildCamps`, `campGround`). Jar `...3a910cc-airsurvey.jar` (includes aimthrottle) built; not swapped while the game ran.
- **Post-broadside-test fixes (2026-11-25, untested):** (1) the raised gun deck floated (nothing joined it to the hull, so Sable split it off): `SableLink.galleryWalls` puts a 2-high plank wall from the deck under its inboard edge and oak stairs inboard at each run's aft end up to it. (2) Autocannon loaders catch the spent casing Big Cannons throws out each shot (`BigGuns.catchCasing`, discards it). (3) Ships were crewed for their plain card's guns, then restyled with more: `BattlePlan.platoonBlocks` now sizes an airship for its biggest style's posts and `airMix` counts whole ships of blocks. (4) New card `light_broadside` (air + ships json): autocannons every 4 down both rails (`AirGuns.broadside(.., autosOnly)`); styled light broadside is no longer the plain light ship with 3 middle Big Cannons. (5) Far airship fire: `ArrowVolleys.Kind.SHELL` drawn as Big Cannons' solid shot block in our instancing (`ArrowVolleys.shells` from `OarFigures.render`), with Big Cannons' plume particle at the muzzle (`client/CbcEffects`); was drawn as arrows. Jar `...3a910cc-airfixes.jar` (includes aimthrottle, airsurvey), swapped.
- **No camp ground for air battles (2026-11-25):** after the survey fix the wait was still ~32 s: `campGround` loaded one camp spot per side, generating fresh chunks. It now returns nothing for AIR. Jar `...3a910cc-nocampground.jar` built; not swapped while the game ran.
- **Air battle range, spacing, speed, far plume (2026-11-25, untested):** far airship broadsides arrive tagged with their Medium Cannon (as the numbers count them), so the airship check never matched: `ArrowVolleys.receive` now tells an airship by the firing ship's hull and draws SHELL + Big Cannons' plume. `FieldBattle.reach(b, m)` doubles an airship's gun reach (so its standoff, 0.8 of it, doubles too) and `airSpread` doubles an air fleet's formation beam and length; `AirHelm.CIRCLE_AT` 0.75 → 1.5. Battle speed: every airship ship card (ships/*_airship|broadside|turreted.json) speed 1 → 2, in the source AND the instance's mods/RafasConquest/units/ships copies (a jar doesn't overwrite those). Air cards (sky numbers, test helm) left as they were: doubling them made light airships (40) outrun fighters (22) and broke SkyTest. Jar `...3a910cc-airrange.jar` swapped (includes nocampground).
- **Gun deck pushed in 2 (2026-11-25, untested):** `AirGuns.INBOARD` 2 → 4 for every ship with a raised deck (large/medium broadside, turreted raised sections); its wall and stairs follow. Jar `...3a910cc-deckin.jar` built; not swapped while the game ran.
- **Fleets staggered (2026-11-25, untested):** both fleets deployed their lines straight opposite each other, so lines ran bow to bow. The second fleet now stands half a line's gap aside (`battleLines` + beam; Steel `rows` + beam/2), every fleet at sea or in the air, so each line heads for a gap. A player's ordered ship now claims its target's side before the captains' ships (`captains` order), which the stagger had exposed. Test `theTwoFleetsLinesStartOppositeGapsNotEachOther`. Jar `...3a910cc-stagger.jar` swapped (includes deckin).
- **Crews, far shells, sounds, tracers (2026-11-25, untested):** crews were pinned 2 blocks low on airships (`RecruitsBattle.pin` read airship posts by the sea rule; airship posts are mount height − 2): now +1 for AIR. Far airship shots at a real ship with a player within 256 (`FieldRules.SHELL_SEEN`) become real HE shells (`CannonLink.strike`) fired from 96 blocks out (`SHELL_HANDOFF`) at a random spot on its hull (`RecruitsBattle.realShells`); the client stops drawing that sprite shell there. Far airship guns sound Big Cannons' `fire_big_cannon` at volume 64 (1,024 blocks; `BattleSounds.BIG_CANNON`). Every autocannon round is a tracer (`CannonMounts.autoRound`). Jar `...3a910cc-tracers.jar` (includes realshells, stagger), swapped.
- **Tracers unseen; crews 2 higher (2026-11-25):** user: autocannons aim and sound but no tracer rounds show. Checked in Big Cannons: our cartridges carry the tracer (setTracer writes it to the round inside), fireShot reads it and sets it on the round, synced in entity data. Cause unknown: diagnostic `BigGuns.traceRound` logs the first 20 autocannon shots ([guns] lines: round found or not, plot or world, tracer flag, and whether it still flies 10 ticks on). Suspect: rounds spawned in the ship's Sable plot, or hitting our own ship (balloon chains are not nudged off autocannons: gunsAt holds the mount x, not the rail's). Air crews spawn +2 (`deckY`). Jar `...3a910cc-roundlog.jar`, swapped.

## 2026-11-25: autocannon barrels drawn
- BigCannonFigures.parts draws any block with an `assembled` property as assembled=false: Big Cannons' assembled autocannon barrel model is empty (its own renderer draws it to recoil), so our instanced autocannons showed no barrel.
- The "offset" report may just be the barrel-less gun (breech sits a block behind the mount); unverified.
- The previous test ran the tracers jar, not roundlog, so no [guns] lines yet. Jar: -autobarrels (keeps the roundlog diagnostic).

## 2026-11-25: flak cause + far smoke
- Round log: every autocannon shot "NO round found" near the gun. Sable kicks every fresh entity out of a plot unless tagged sable:retain_in_sub_level; Create's contraptions are tagged, Big Cannons' pitch_contraption isn't, so the assembled gun entity is likely kicked into the world and fires from there. Fix: data/sable/tags/entity_type/retain_in_sub_level.json adds it. Unverified.
- Diagnostic now also logs, before each traced shot, the gun entity's position and breech state (CannonMounts.state), and FarBlasts logs the first 30 Big Cannons entities joining (with position). Take both out once flak shows.
- Far smoke: Big Cannons' smoke/trail particles aren't forced, so the game drops them past 32 blocks. bridge/FarBlasts sends each CBC explosion (ExplosionEvent.Start) and each big shell launch (to players beyond its tracking range) within 2048 blocks; client/FarSmoke draws puffs past 32 blocks as instanced camera-facing squares using CBC's explosion_smoke/flak_smoke frames and vanilla big_smoke for trails, on the particle atlas. Tracked CBC shells and sprite shells (ArrowVolleys) also trail; sprite shells burst where they land when the camera is beyond SHELL_SEEN. Jar: -farsmoke.

## Flak rounds and mount tops (2026-11-25, flakmount jar, untested)
- Autocannons were loaded with AP rounds (CannonMounts.autoRound), which never burst: now flak_autocannon_round with a proximity fuze (CBCDataComponents.FUZE).
- The farsmoke jar's Sable retain tag for pitch_contraption stays; the [guns] diagnostics stay until flak is seen.
- BigCannonFigures now draws each mount's turning top (rotating_mount + carriage_axle partials) in OarFigures instancing; Flywheel's cannon_mount visualizer is cleared so it isn't drawn twice. Yaw/pitch shafts not drawn.

## Tracers, whole mounts, crew after ship (2026-11-25, tracers2 jar, built, NOT swapped: game was running)
- Root cause of no autocannon rounds at all: AutocannonCartridgeItem.writeProjectile takes (round, cartridge); we passed them swapped, so every cartridge was a blank. Fixed; fire() also re-sets the breech fire rate (log showed rate 0).
- flakmount log confirmed the Sable retain tag works: gun entities stay in the plot.
- Mount: shaft (create:shaft on the mount's axis) drawn near and in far hulls; far hull (OarFigures.hullModel) adds rotating mount + axle at rest over every cannon_mount part. Near mount lookup no longer caches a miss.
- Crew: RecruitsBattle only makes afloat soldiers real once BattleShips.settled(): body live and 40 ticks since built.

## Far tracers (2026-11-25, fartracers jar, swapped, untested)
- tracers2 log: autocannons now fire flak_autocannon rounds, tracer true. The "before firing" state still shows rate 0 / canFire false yet the round fires (fire() sets the rate).
- FarShell gains a tracer flag; FarBlasts sends autocannon tracer rounds to players past tracking range. FarSmoke flies them (gravity -0.025, 80 ticks) and draws each as 8 glowing dots (minecraft:glow sprite) back along its last tick; tracked tracer rounds past 48 blocks are drawn the same way.

## Far guns aim and fire (2026-11-25, farguns jar, swapped, untested)
- DistantShips.airship now gives an Outfit: the hull without deck-gun cannon blocks, plus Gun records. OarFigures.farGuns draws each cannon + cradle + axle turned and laid at ArrowVolleys.aim(formation) (within 70 degrees of rest, -15..35 up), straight line, no shell drop. Turrets stay at rest.
- hullModel draws a mount's top only when its cannon is still in the hull.
- FarSmoke.muzzle: CBC cannon_smoke frames, white-hot to orange flash then grey smoke blown along the bore; fired for sprite shells (ArrowVolleys plumes), FarShell arrivals and tracked CBC rounds first seen; only past 32 blocks.
- Full test run: 3 unrelated failures (SiegeTest trebuchets, SwellTest water shader, DialogueTest CourtSession "faction") from other uncommitted work in this tree.

## Far turrets aim (2026-11-25, farturrets jar, swapped, untested)
- DistantShips.Outfit now carries Turret records: body (floor, walls, mounts, minus cannon cells) about the turret middle, plus its guns. OarFigures.farGuns turns each turret body about its middle (150 degree arc from rest) and draws each gun via the shared gun() helper; deck guns unchanged (70 degrees).
- Turret shots' muzzle plumes come from the same ArrowVolleys/FarSmoke path as deck guns (start = gun posts).

## Far muzzles (2026-11-25, farmuzzles jar)
- OarFigures.farGuns records each laid gun's muzzle (world, pivot + 2.5 along the bore) per formation; ArrowVolleys.receive fires a far airship's shots (shell + plume) from those muzzles, else from the crew posts.

## Far deck figures (2026-11-25, deckfigures jar, untested)
- Sprites on a real airship stood 2 low (heads in deck). Client took the ship's lowest plot block as its keel (plus a riding balloon's fixed height); now it measures the outfit's lowest part (Outfit.keelOverFloor) and lifts by that. Server crews got an empirical +2 for the same reason (RecruitsBattle.deckY).
- [ships] log line prints keelOverFloor per airship kind: if it says 0 for hanging airships, this was not the cause; look again.
