# The Levitite Age — design draft

Status: draft, 2026-11-25. Nothing built. All of the user's answers are folded in, including the calibre mapping; no design questions are open.

The air combat of this age is modelled on HighFleet. Sources: the official manual (*The Young Tarkhan's Guide*), the HighFleet wiki pages Guns, Armament, Aircraft and Craft, and the Steam store screenshots.

## What we want (user, fixed)

1. The HUD aesthetic, affected by weather and combat.
2. Weapon variety, and ship roles that arise naturally from the gameplay design.
3. Fighter jets with a real purpose.
4. A distinct sound for each gun calibre.
5. The shoot-and-move rhythm. Most players fire a volley, then dodge during the reload; others pace themselves to do both at once.
6. Missiles, and the tense business of intercepting them with flak.
7. Ships moving fast in 3D.

**Control:** RC's rise through the ranks stays. A player starts as a gunner or pilot, then captains small ships, then big ones, then small squads, then a fleet, then several fleets.

---

## 0. The age itself

- **Decided:** `Age.LEVITITE` comes after `STEAM` as a **side-grade, not a straight upgrade**. Its focus is combining Frostpunk 2 (the city builder on branch city-management) with HighFleet (air combat).
- **Decided:** levitite is Create: Aeronautics' levitite, and it is a **commodity already in the Steam age**.
- **What Aeronautics 1.3.3 actually does (read from the installed jar):**
  - Levitite is **not mined**: the jar has no worldgen for it.
  - It is made by heated mixing of 4 end stone powder, 2 zinc nuggets and 500 mB of water into *levitite blend* (a fluid). Heat then crystallises the blend into levitite blocks; pearlescent levitite is a rarer variant.
  - Once crystallised it can't be collected again, and blocks used to cast it are destroyed.
  - In the game, enough levitite **keeps a contraption afloat but can't make it climb**, so thrusters or propellers do that. It **resists motion strongly at low speed, and less at high speed**.

  So "levitite cores plus thrusters" is the mod's own model.
- **Decided (2026-11-25):** we add **our own levitite ore** to world generation, so levitite comes from the ground and is a real resource. The user's answers:
  - **Where:** near bedrock level, with **one mega vein per province**.
  - **Yield:** mining gives **raw levitite**, which Create refines into Aeronautics' levitite blend. Their heat-crystallising step stays.
  - **Strategy:** a **strategic resource**. Provinces produce levitite as a good in the economy, and nations want those provinces.
  - **Veins differ (decided):** each province's vein has its own **size** (how many ore blocks) and **purity** (how much raw levitite each block gives), seeded per province. Rich provinces are worth fighting over, and the economy's levitite output follows the vein. Exact ranges get set when it's built.
- Levitite cores replace balloons, so ships become fast, agile gunships (want 7). Steam-age balloon airships stay as they are.

## 1. How HighFleet makes it work (the research)

### Core loop (manual p.64–69)
- You fly **one ship against up to 3 enemies at once**, and the rest of the enemy squadron waits to come in.
- A **planning screen** comes before the fight: you set the order your ships go in and the special ammo each one carries.
- **The ammo cassette:** holding fire empties it in one volley, then a slow reload starts, and a green light shows when it's full again. The manual's own advice: "Shoot with full volleys. While the cassette is being reloaded pay more attention to dodging."
- **You can read the enemy:** the marker above it shows its loaded state and ammo type, and **red beams show its aim just before it fires**.
- **Armour subtracts damage rather than dividing it** (wiki), so small calibres do nothing against armour. Some ships are weak on top and others underneath, which makes height a weapon.
- **Orange ammo racks** kill a small ship outright and badly hurt a big one.
- **Flight:** thrust up, down, left and right; ships carry inertia; don't fly too close to the ground. The afterburner overheats and **shuts the engines off for a while**. The fire-suppression charge also cools the engines.

### Gun design rules (wiki, Guns)
- Turret traverse speed is the inverse of calibre.
- Accuracy is the inverse of fire rate, and twin barrels are less accurate.
- **Shells destroy each other when they meet**, so fast weak guns can cancel slow heavy shells. This is the root of the whole interception game.
- Shells of 100 mm and up deal splash damage and set off the enemy's active protection system (APS).

| Gun | Character | Role it creates |
|---|---|---|
| 37 mm CIWS | Empties 50 rounds in about 1.5 s, then a 20 s reload; solid tracer rounds | Point defence against missiles, big shells and aircraft |
| 57 mm twin | Slow fire, fastest reload: just hold the trigger. One shell kills a cruise missile | Cheap secondary gun, anti-missile |
| 100 mm | Fast and inaccurate. Smallest gun for special ammo; largest that still intercepts reliably without proximity fuzes | Brawler main gun |
| 130 mm | Same mounts as the 100 mm, more accurate, faster shells; smallest with guided rounds | Precision main gun |
| 180 mm single | Single slow shot; slow shells | Heavy hitter (needs guided ammo) |
| 180 mm twin | Two shots back to back | Main battery of medium and large ships |
| 180 mm six-shot | Six shots back to back, fast reload, needs a hull piece of over 500 t | Capital-ship barrage |
| 220 mm rockets | Six unguided rockets that start slow and accelerate; can be shot down | Burst damage; also sets off proximity shells |

- **Ammo:** HE is free and unlimited. The special types are AP (giant killers, faster shells), incendiary (fuel tanks burn until destroyed), proximity (a shrapnel cone; the ship defaults to it when defending) and laser-guided (follows the cursor).

### Missiles (wiki, Armament)
- **Heat-seeking anti-ship missile:** can be shot down in flight *and while still on the ship*, so fire it early and between volleys. Flares beat it.
- **Anti-air missile:** locks automatically onto missiles and planes. Its shrapnel can kill a whole formation of 3. It needs a fire-control radar. **Even when it misses, it shows which way the attack is coming from.**
- **Strategic missiles** (from the map): 75% chance to intercept missiles and 66% to intercept strike aircraft.

### Fighters (wiki, Aircraft)
- They fly in formations of up to 3, and sending more just gives the enemy time to reload.
- Bombs for slow cruisers and ground targets; **rockets for nimble corvettes**, because those dodge bombs.
- The first rocket pass makes the target **overheat its engines dodging**, which leaves it a sitting duck for the second pass.
- **Planes as bait:** send one plane ahead to draw out the enemy's anti-air missiles, or launch fighters so they draw fire while the carrier escapes.
- They extend tracking range for your own missiles.
- They intercept missiles and other planes.
- Enemy planes go after missile ships first.

### Roles (wiki, Craft, and Cultured Vultures)
Roles aren't chosen up front. A ship's **rating comes from what it can carry**: power, crew, ammo and weight against lift. That gives Air Superiority, Strike, Interceptor, AA Defence, Tanker, Early Warning, Carrier, Missile Carrier and Nuke Carrier.

The wiki points out that some "green" ships rate as Air Superiority simply because they carry many 37 mm guns, and that a ship with no weapons rates as an Interceptor purely for its speed.

### HUD look (Steam screenshots)
- **Translucent CRT monitors in the corners.**
  - Top-left: the ammo cassette and lamps.
  - Bottom-left: your own ship as a cut-away drawing, coloured by damage (yellow, then red).
  - Bottom-right: the targeted enemy's cut-away, with its ammo racks in orange.
- **Thin amber vector overlay:**
  - Heading circle.
  - Power, engine temperature and thrust-to-weight readouts (POW, ETL, ETR, T/W).
  - Vertical speed and altitude tapes (M/S, ALT).
  - Landing-pad brackets.
- **Centre-top warnings in yellow**, such as "ENGAGE BEFORE RETREAT".
- **Effects:** dithering and grain, glitches, screen shake, and blackout under hard manoeuvres.
- **Battles are seen through dust and smoke**: sepia sandstorm haze, orange sunsets, black smoke columns, long white missile trails.

---

## 2. What the Levitite Age takes, want by want

### Want 1 — HUD, affected by weather and combat
- **Layout:** borrow HighFleet's layout as described above.
- **Cut-aways:** drawn from the real Sable body's blocks, seen from the side. Damaged blocks go yellow then red, magazines are orange, and only the target's cut-away shows its magazines. We already draw a hull outline for a selected ship.
- **Weather:**
  - Rain, sandstorm or snow add haze and lower the monitors' contrast.
  - Night cuts visual range: HighFleet drops tracking from 100 to 75 km at night.
  - Storms add static.
- **Combat:**
  - Near hits shake the screen.
  - Bridge damage brings glitches and loss of signal.
  - Hard manoeuvres bring a blackout vignette.
  - Fire turns the alarm lamp red.
  - A missile lock lights the lock lamp and starts a tone.
- **What each rank sees:**
  - Gunner: only their own gun's monitor.
  - Captain: the full ship HUD.
  - Squadron leader: adds their ships' small monitors.
  - Admiral: the battle-table view.

### Want 2 — weapon variety, roles that arise on their own
- Copy HighFleet's **rules**, not its gun list:
  - Armour subtracts damage.
  - Shells collide with each other.
  - Traverse is the inverse of calibre.
  - Big shells splash.
  - Each gun needs **power, crew and magazine space**, and hulls have to carry their weight against levitite lift.
- **Calibre classes:** point defence, light, medium, heavy, super-heavy, rockets, heat-seeking missile, anti-air missile, bombs.
- **Roles come out of hull fit**, and the AI rates ships by what they carry. We already keep hulls and cards as files in `units/`.
- **Calibres (user's direction, 2026-11-25):** use CBC's own barrel sizes as the calibre classes, combined with new shell types. No fork and no new barrel models. **Mapping approved by the user (2026-11-25):**

  | Class | CBC barrel | Drawn width |
  |---|---|---|
  | Point defence / light | Autocannon barrels (cast iron, bronze, steel) | 1 block |
  | Medium | Plain big-cannon barrels (cast iron, bronze, steel, nethersteel) | 1 block |
  | Heavy | Built-up steel/nethersteel, large layer | 18 px |
  | Super-heavy | Built-up steel/nethersteel, very large layer / thick chamber | 20 px |

  - CBC also has small and medium built-up layers, which could split the medium class.
  - New shells per class get their own CBC data files (damage, explosion, penetration, gravity, drag, recoil).
  - CBC has **no check of shell against barrel size**, so we add one when loading.
  - CBC already has HE, AP, shrapnel, grapeshot, smoke and fluid shells, flak autocannon rounds, and a proximity fuze. Incendiary and guided rounds would be new.

### Want 3 — fighters with a purpose
Give them HighFleet's jobs:
- intercepting missiles,
- killing other fighters,
- rocket runs that force the target to overheat its engines,
- bombs on slow cruisers and ground targets,
- baiting out anti-air missiles,
- screening a carrier's escape,
- scouting and extending missile tracking.

Formations are up to 3, launched from carriers. Counters: point defence and the anti-air missile's shrapnel. Our Sky simulation already has fighters, so these become its behaviours.

### Want 4 — a sound per calibre
- **One sound set per class:**
  - Point defence: a buzz-saw.
  - Light: a sharp crack.
  - Medium: a thump.
  - Heavy: a boom with a rolling echo.
  - Rockets: a whoosh.
  - Missile: launch, then a motor roar.
- **Sound travels:** distant guns reach you late (distance ÷ speed of sound) and as low rumble only.
- **Cockpit sounds:**
  - reload clank,
  - "cassette full" chime,
  - lock warning tone,
  - fire alarm,
  - incoming-missile beep that speeds up as it closes.
- These hook into the existing `BattleSounds`.
- **Decided:** the user will supply a sound file to work from.

### Want 5 — shoot and move
- **The cassette system on every gun:** hold fire for a volley, then reload, with a ready lamp.
- **Enemy readiness is visible:** a "loaded" marker over enemy ships, and red aim beams about 0.5 s before a volley.
- **AI captains get a temperament** from their character's personality:
  - *Volley-dancer*: fires a full volley, then dodges until reloaded.
  - *Pacer*: fires part volleys while moving.

  This reuses `Personality` and the character stats.
- **Afterburner:** overheats and cuts the engines for some seconds, and fire suppression cools them.

### Want 6 — missiles and flak interception
- **Missiles are visible and slow enough to answer.** They bring a lock lamp, a rising beep, and a heat-seeker that can be shot on its rail.
- **Interception layers:**
  - Anti-air missile with a shrapnel cone (needs a fire-control radar block).
  - Proximity-fused flak from medium guns and up.
  - Point defence.
  - Flares, which have to be timed.
- **Shells hit shells and missiles.** A projectile-vs-projectile check limited to missiles, rockets and shells of 100 mm and up is affordable; a check on every round is not.

### Want 7 — fast 3D movement
- Levitite hulls hover on their cores and steer by thrusters, at many times our airship card speed (8 b/s today).
- Inertia, a thrust-to-weight ratio from the hull, and engine heat.
- **Height is a weapon:** armour on top or belly varies by hull, and AI captains seek the target's weak side.
- **Decided:** for now every ship is kept level: thrust up/down/left/right/forward/back, plus yaw. Pitch and roll come in a later stage.

### Rank ladder (want: control)
A suggested mapping onto the existing `Rank`:

| Rank | Air role | Control |
|---|---|---|
| Soldier | Gunner (one gun) or fighter pilot | Aims and fires one gun or flies one jet by hand |
| Corporal | Captain of a corvette | Flies it by hand, fires its guns |
| Serjeant | Captain of a frigate | Same, with crewed secondary guns |
| Captain | Captain of a cruiser or carrier | Same, plus launching fighters |
| Major | Squadron: own ship + 2 | Flies own ship, gives orders to the other 2 (the 1-vs-3 fight) |
| Colonel | Several squadrons | Orders from own ship or the battle table |
| Marshal | A fleet | Battle table |
| Grand Marshal | Several fleets | Grand Strategy map |

**Decided:** this mapping is right.

### Battle size
**Decided:** there is no cap and no queue. Whole fleets are live and fight visibly at once.
- The Sky simulation fights every craft.
- Every craft is drawn through our GPU instancing (SkyFigures, the same path as the far battle figures).
- Real Sable ships appear only near players, as now.

---

## 3. Suggested build order
Each stage gets checked in game before the next one starts.

1. Add `Age.LEVITITE`, a levitite hull that hovers and flies by thrust, and the player captain's flight controls with heat and afterburner.
2. The cassette volley system, the enemy "loaded" marker and red aim beams, and the AI temperaments.
3. The HUD: corner monitors, the amber overlay, cut-aways, then weather and combat effects.
4. Calibre classes with their armour and collision rules, plus the per-calibre sounds.
5. Missiles, flares, proximity flak, the anti-air missile, and projectile interception.
6. Fighters' jobs and carriers.
7. Rank control: gunner, captain, squadron, fleet.

## Sources
- HighFleet manual: https://cdn.akamai.steamstatic.com/steam/apps/1434950/manuals/HighFleetManual.pdf
- https://highfleet.fandom.com/wiki/Guns
- https://highfleet.fandom.com/wiki/Armament
- https://highfleet.fandom.com/wiki/Aircraft
- https://highfleet.fandom.com/wiki/Craft
- https://culturedvultures.com/highfleet-ships-roles-guide/
- https://store.steampowered.com/app/1434950/HighFleet/ (screenshots)
