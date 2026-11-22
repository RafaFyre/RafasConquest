# Graph Report - RafasConquest  (2026-11-22)

## Corpus Check
- 719 files · ~598,541 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 136 file(s) not represented in the graph (top: .nbt 84, .toml 34, .fsh 4)

## Summary
- 9073 nodes · 29598 edges · 450 communities (170 shown, 280 thin omitted)
- Extraction: 88% EXTRACTED · 12% INFERRED · 0% AMBIGUOUS · INFERRED: 3625 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `1c30259a`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- ConquestNetwork
- SimpleChannel.java
- net.minecraft.nbt.CompoundTag
- org.junit.jupiter.api.Test
- org.joml.Vector3d
- net.minecraft.world.phys.Vec3
- .accept
- GateBlockEntity
- net.minecraft.client.Minecraft
- UnitOrder
- ConquestEvents
- Server-side performance techniques for a large NeoForge 1.21.1 content mod (RafasConquest)
- RafasConquest client-side performance audit (rendering, screens, client tick, sound)
- net.minecraft.server.level.ServerLevel
- PveCommands.java
- BattleMap.java
- Morale
- RafasConquest Project Site
- net.minecraft.client.gui.GuiGraphics
- net.minecraft.world.level.block.entity.BlockEntity
- .render
- Profiling, measuring and benchmarking a NeoForge 1.21.1 mod (RafasConquest)
- BattleSnapshot
- DistantArmyRenderer
- CityHud.java
- Tier
- rafasconquest.battle.FieldBlock
- com.mojang.blaze3d.vertex.PoseStack
- City
- .plan
- .saveReloadRoundTripIsIdentical
- Lands
- .onLevelLoad
- PveCommands
- FieldArmy
- CityPlan
- CityTerrainPiece
- .choose
- .measure
- MediumCannonEntity
- BattleBannerBlock
- .world
- .siege
- SiegeWorks
- SablePhysics
- .of
- Personality
- SeaLanes
- BackBannerLayer.java
- rafasconquest.battle.BattlePlan.Point
- Kit
- WeaponSkills
- Arm
- CityStyles
- CourtViewScreen
- .findGenerationPoint
- CityTerrain
- Faction
- Lands
- Site
- net.minecraft.server.MinecraftServer
- Bodies
- StyleLibrary
- CityGridBuilder
- RafasConquest.java
- net.minecraft.client.model.geom.ModelPart
- Row
- School
- DistantShips
- com.talhanation.recruits.entities.AbstractRecruitEntity
- MapLands
- WarCouncil
- .step
- net.minecraft.world.item.ItemStack
- RecruitFigures
- DistantHorizonsLink
- CourtSession
- dev.ryanhcode.sable.sublevel.ServerSubLevel
- net.minecraft.world.phys.Vec3
- DistantOcclusion
- Court
- .bark
- Land
- Roads
- CountryStructure
- DialogueScreen
- DistantHorizonsArmies
- CityPlates
- .wallSegments
- Size
- ShipHulls
- WaterSwell
- FactionInfoScreen
- Person
- .findGenerationPoint
- rafasconquest.battle.BattlePlan.Arm
- RoadNetwork
- net.minecraft.client.gui.GuiGraphics
- How Total War calculates battles between units
- TechTreeScreen
- Garrison
- CityPanel
- StrategyRelief
- WarCamp
- Succession
- HorizontalStretch
- net.minecraft.world.level.block.state.BlockState
- BattleBannerBlockEntity
- .all
- GameSpeed
- GrandStrategyScreen
- .readPlacements
- Cloth
- .of
- .board
- net.minecraft.world.entity.LivingEntity
- map
- rafasconquest.faction.Faction
- TitleLayer
- CityManagerScreen
- ClientScreens
- Candidate
- .shift
- SiegeSurvey
- BattleShips
- TitleOwnersScreen
- .fire
- SeaCalm
- Client rendering and frame-time techniques for a NeoForge 1.21.1 mod (RafasConquest)
- StatsScreen
- ConquestWorldScreen
- CameraView
- Race
- .postChunk
- net.minecraft.core.BlockPos
- Barracks
- CLAUDE.md
- RafasConquest (PvE addon for Villager Recruits)
- Terrain
- Placed
- FactionPoster
- Hull
- Call
- DayClockTest
- CityLayout
- RoadLayer
- .onRegisterShaders
- Age
- Task
- IdeaTreeScreen
- /pve debug commands
- .overlay
- Recruiter
- Clash
- Trait
- com.mojang.blaze3d.vertex.PoseStack
- Duty
- .noble
- Determinism rules
- net.minecraft.sounds.SoundEvent
- Piece
- ArmySpawnScreen
- RafasConquest server/common code audit: CPU, memory, disk and bandwidth hotspots
- Build
- 4. Depth buffers and post effects (DH depth, occlusion, GPU sync)
- ClientModEvents
- Distribution
- Override
- net.minecraft.world.level.block.Rotation
- FigureBatches
- FleetRole
- Doctrine
- OrganizationScreen
- Countryside
- uuid
- PoliticalStyle
- Cities (grid, plots, vanilla village buildings)
- Body
- Section
- .build
- ClientPolitics
- Wind
- CourtFade
- Rank.java
- .draw
- Doctrines (Spear and Shield, Charge and Decapitate, Bait and Pincer)
- .checkEnd
- PoliticsData
- org.jetbrains.annotations.Nullable
- ProvinceMap
- City
- uuid
- BlockGrid
- Profiling run sheet (baseline)
- rafasconquest.battle.FormationSnapshot
- FaceOffScreen
- .at
- Deflects
- .walks
- .view
- War
- DistantGeneration
- Rank
- .view
- WallTemplates
- PoliticsTest
- TitleMap
- 1. Custom world rendering in 1.21.1 (RenderLevelStageEvent, VertexBuffer vs immediate mode, batching, Flywheel)
- Kind
- 5. Water/ocean waves (sea swell, foam, boats on waves)
- .hash
- NationScreen
- ShipKind
- Resource
- Realm
- .generate
- rafasconquest.core.WorldSettings
- BoardScreen
- RecruitsBattle
- .roadStart
- Role
- Shape
- CannonControl
- Machine
- BattleKeepInventory
- SwingModes
- .build
- Override
- Role
- ConquestWorldgen
- CityManagerScreen.java
- ShipEngineBlock
- Point
- CombatMode
- FormationSnapshot
- FieldBlock
- Phase
- GrappleHook
- ClientEvents
- ClothRenderer
- Phase
- ClientBarks
- ConquestGameRules
- UnitMode
- Siege
- Far
- net.minecraft.core.Direction

## God Nodes (most connected - your core abstractions)
1. `RecruitsBattle` - 319 edges
2. `FieldBlock` - 250 edges
3. `FieldBattle` - 246 edges
4. `Point` - 164 edges
5. `ConquestNetwork` - 157 edges
6. `FieldArmy` - 142 edges
7. `BaseMap` - 119 edges
8. `Lands` - 94 edges
9. `GrandStrategyScreen` - 90 edges
10. `BattleScreen` - 89 edges

## Surprising Connections (you probably didn't know these)
- `Takeaway` --references--> `RoadLayer`  [INFERRED]
  research_notes/RafasConquest performance gameplan/code_audit_client.md → src/main/java/rafasconquest/client/map/RoadLayer.java
- `Inferences` --references--> `BaseMap`  [INFERRED]
  research_notes/RafasConquest performance gameplan/code_audit_server.md → src/main/java/rafasconquest/map/BaseMap.java
- `Stage 3: client frame time (2–3 jars, only where stage 0 showed a cost)` --references--> `BaseMapLayer`  [INFERRED]
  reports/RafasConquest optimization plan 2026-11-18.md → src/main/java/rafasconquest/client/map/BaseMapLayer.java
- `Cited Findings` --references--> `MapView`  [INFERRED]
  research_notes/RafasConquest performance gameplan/code_audit_client.md → src/main/java/rafasconquest/client/map/MapView.java
- `Battle code costs 0.2 ms; the multi-second freezes come from blocking` --references--> `RecruitsArrowCleanerMixin`  [INFERRED]
  reports/RafasConquest performance gameplan.md → src/main/java/rafasconquest/mixin/RecruitsArrowCleanerMixin.java

## Import Cycles
- None detected.

## Hyperedges (group relationships)
- **Daily economy tick flow** — recruits_pve_addon___design_doc_economy_loop, recruits_pve_addon___design_doc_daily_tick, recruits_pve_addon___design_doc_day_clock, recruits_pve_addon___design_doc_offline_catchup, recruits_pve_addon___design_doc_poi, recruits_pve_addon___design_doc_strength_pool [EXTRACTED 1.00]
- **Milestone 1 SavedData model** — recruits_pve_addon___design_doc_saved_data, recruits_pve_addon___design_doc_world_settings, recruits_pve_addon___design_doc_faction_model, recruits_pve_addon___design_doc_poi_model, recruits_pve_addon___design_doc_enums, recruits_pve_addon___design_doc_day_clock [EXTRACTED 1.00]
- **Battle map poll-render-draw loop** — src_main_resources_assets_rafasconquest_web_battle_map_poll, src_main_resources_assets_rafasconquest_web_battle_map_render, src_main_resources_assets_rafasconquest_web_battle_map_showselection, src_main_resources_assets_rafasconquest_web_battle_map_draw, src_main_resources_assets_rafasconquest_web_battle_map_http_api [EXTRACTED 1.00]
- **World map planning: provinces to titles to cities, nations and roads** — readme_provinces, readme_land_titles, readme_seat_cities, readme_countryside, readme_nations, readme_roads [EXTRACTED 1.00]
- **Styled Palace and Barracks staffed by Character Markers** — src_main_resources_rafasconquest_structures_readme_palace, src_main_resources_rafasconquest_structures_readme_small_barracks, src_main_resources_rafasconquest_structures_readme_character_marker, src_main_resources_rafasconquest_structures_readme_building_style [EXTRACTED 1.00]
- **Battle frame coordinate transforms** — src_main_resources_assets_rafasconquest_web_battle_map_frame, src_main_resources_assets_rafasconquest_web_battle_map_world, src_main_resources_assets_rafasconquest_web_battle_map_toscreen, src_main_resources_assets_rafasconquest_web_battle_map_dirframe, src_main_resources_assets_rafasconquest_web_battle_map_corners [INFERRED 0.85]
- **Muster to battle flow** — rafasconquest_commands_pve_politics_war, rafasconquest_commands_pve_muster, rafasconquest_commands_pve_politics_muster_finish, rafasconquest_commands_pve_politics_muster_field, rafasconquest_commands_muster_bar, rafasconquest_commands_war_camp_option [INFERRED 0.85]
- **Hybrid live/numeric battle with distant rendering** — readme_battles_as_numbers, readme_live_area, readme_calibration, readme_distant_figures, readme_arrow_volleys, readme_battle_sounds [INFERRED 0.85]
- **Player military career: recruitment, ranks, peerage, battle roles** — readme_recruitment_posts, readme_ranks, readme_peerage, readme_enlisted_players, readme_jobs, readme_roles, readme_land_grants [INFERRED 0.85]

## Communities (450 total, 280 thin omitted)

### Community 0 - "ConquestNetwork"
Cohesion: 0.02
Nodes (55): Bark, BaseMapPart, BattleSpot, BoardAction, BoardView, CameraAt, CannonFire, CannonLay (+47 more)

### Community 1 - "SimpleChannel.java"
Cohesion: 0.08
Nodes (10): BackBanner, Msg, NetworkDirection, PLAY_TO_CLIENT, PLAY_TO_SERVER, SimpleChannel, Type, CLEAR (+2 more)

### Community 2 - "net.minecraft.nbt.CompoundTag"
Cohesion: 0.06
Nodes (9): BarracksPiece, CityRoadPiece, CountryPiece, FarmPiece, GoldChurchPiece, HarbourCutPiece, HarbourPiece, NoblePathPiece (+1 more)

### Community 3 - "org.junit.jupiter.api.Test"
Cohesion: 0.05
Nodes (11): DoctrineTest, FieldBattleBodiesTest, FieldBattleTest, WindTest, SwingModesTest, GrandStrategyDateTest, OarRowingTest, ArmouryTest (+3 more)

### Community 5 - "net.minecraft.world.phys.Vec3"
Cohesion: 0.07
Nodes (5): BattleScreen, Entry, Menu, HornOrders, UnitInfo

### Community 6 - ".accept"
Cohesion: 0.18
Nodes (3): Offer, Recruitment, PeerageTest

### Community 7 - "GateBlockEntity"
Cohesion: 0.08
Nodes (9): GateDoors, Door, GateBlockEntity, Swing, CLOSED, CLOSING, OPEN, OPENING (+1 more)

### Community 8 - "net.minecraft.client.Minecraft"
Cohesion: 0.16
Nodes (3): Model, OarFigures, Rowing

### Community 9 - "UnitOrder"
Cohesion: 0.11
Nodes (18): UnitOrder, BRACE, CHARGE, FOLLOW, GO, HOLD, LEAD_CHARGE, LINE (+10 more)

### Community 11 - "Server-side performance techniques for a large NeoForge 1.21.1 content mod (RafasConquest)"
Cohesion: 0.04
Nodes (45): Bulk block placement in worldgen and at runtime (setBlock flags, section writes, lighting, heightmaps, chunk loads, tickets, WorldEdit/FAWE, Chunky), Cited Findings, Cited Findings, Cited Findings, Cited Findings, Cited Findings, Cited Findings, Cited Findings (+37 more)

### Community 12 - "RafasConquest client-side performance audit (rendering, screens, client tick, sound)"
Cohesion: 0.07
Nodes (28): 10. Overall ranking, and areas checked that look fine, 3. Depth texture / DH occlusion: per-frame framebuffer copies, blits, GPU→CPU syncs, reallocations, program switches? Skipped when not needed?, 5. Mixins: what client methods do they inject into, how hot, added per-call cost, and conflicts with Sodium/Iris/DH fast paths?, 7. Per-frame allocations in hot paths, 8. Sounds: how many instances are created and updated, and how often?, 9. Memory: client caches, textures and NativeImages that are never freed or grow without bound, Cited Findings, Cited Findings (+20 more)

### Community 14 - "PveCommands.java"
Cohesion: 0.08
Nodes (31): RafasConquest Commands (guide v0.0.2), /council <topic>, Muster bar (countdown at top of screen), /pve debug advance <days>, /pve debug battle [first [n] second [n]], /pve debug battle clear, /pve debug battle end general|surrender <0|1>, /pve debug battle livecap [soldiers] (+23 more)

### Community 16 - "Morale"
Cohesion: 0.28
Nodes (6): Morale, State, RALLIED, ROUTED, SHATTERED, STEADY

### Community 17 - "RafasConquest Project Site"
Cohesion: 0.06
Nodes (50): Battles (centre and two wings), Bigger world (horizontal stretch), Characters and faiths (sword sanctums), Land titles (counties, duchies, kingdoms, empires), Latest pre-release jar link script, Living nations, Optional mods (Epic Knights, Distant Horizons, Embeddium), Peerage (military and noble ladders) (+42 more)

### Community 18 - "net.minecraft.client.gui.GuiGraphics"
Cohesion: 0.05
Nodes (7): Character page, Court 3D scene (CourtView), Nation page, DecreeBookScreen, GateScreen, InventoryStatsButton, BaseMap

### Community 19 - "net.minecraft.world.level.block.entity.BlockEntity"
Cohesion: 0.07
Nodes (5): ConquestContent, Oar, Sail, MarkerBlockEntity, MarkerSpec

### Community 20 - ".render"
Cohesion: 0.10
Nodes (4): CharacterScreen, Retainer, Spot, Portraits

### Community 21 - "Profiling, measuring and benchmarking a NeoForge 1.21.1 mod (RafasConquest)"
Cohesion: 0.05
Nodes (36): 1. spark on NeoForge 1.21.1: modes, flags, health, memory, viewer, client vs server, 2. Vanilla and NeoForge built-ins (debug charts, F3+L, /debug, /perf, /jfr, /tick, /neoforge), 3. JFR + JMC, async-profiler, VisualVM, Eclipse MAT: when each beats spark, 4. GPU and render profiling (RenderDoc, Nsight, apitrace, GL debug, sync stalls), 5. Reproducible benchmarks (seed worlds, pregeneration, scripted scenarios, GameTest, chunk/s, percentiles, warm-up, JMH), 6. JVM settings for Java 21 / 1.21.1 on a low-RAM PC, and keeping JVM count down, 7. Attributing lag to a specific mod in a modpack, and credible before/after comparisons, Cited Findings (+28 more)

### Community 23 - "DistantArmyRenderer"
Cohesion: 0.05
Nodes (13): 1. Which render events and stages does the mod hook, and what does each do per frame? Is geometry rebuilt and re-uploaded every frame?, Cited Findings, Gaps, Inferences, Takeaway, DistantArmyRenderer, Rects, ShipSprite (+5 more)

### Community 24 - "CityHud.java"
Cohesion: 0.05
Nodes (6): CityHud, Spot, FactionEmblem, Drop, MarkerScreen, CityHudPreviewTest

### Community 25 - "Tier"
Cohesion: 0.15
Nodes (6): Nation, Nations, Plan, Seats, NationsTest, World

### Community 27 - "com.mojang.blaze3d.vertex.PoseStack"
Cohesion: 0.05
Nodes (4): Arrows in flight (figure volleys), Battle sounds, Seeing the whole field (distant flat figures), Figure

### Community 28 - "City"
Cohesion: 0.10
Nodes (6): City, Grid, SeatCities, CityIndex, SeatCitiesTest, World

### Community 29 - ".plan"
Cohesion: 0.13
Nodes (7): Centre, Demographics, Share, Faith, Bond, RealmPlanner, Seat

### Community 30 - ".saveReloadRoundTripIsIdentical"
Cohesion: 0.11
Nodes (4): Cited Findings, ResourceType, FOOD, ConquestSavedDataTest

### Community 31 - "Lands"
Cohesion: 0.10
Nodes (5): Cited Findings, Goal, Lands, Stronghold, Claim

### Community 34 - "FieldArmy"
Cohesion: 0.09
Nodes (3): FieldArmy, Event, Order

### Community 37 - ".choose"
Cohesion: 0.17
Nodes (10): Grant, LandGrants, Way, DEAD_VASSAL_FREE, DEAD_VASSAL_SWORN, DISLIKED_VASSAL, EMPTY_COUNTY, OWN_COUNTY (+2 more)

### Community 39 - "MediumCannonEntity"
Cohesion: 0.11
Nodes (4): MediumCannonEntity, Order, Shot, ROUNDSHOT

### Community 40 - "BattleBannerBlock"
Cohesion: 0.06
Nodes (8): BattleBannerBlock, BattleWallBannerBlock, FlagBlock, Mount, BARS, BLOCK, FENCE, WALL

### Community 41 - ".world"
Cohesion: 0.16
Nodes (4): Honour, Honours, RealmPlannerTest, World

### Community 43 - "SiegeWorks"
Cohesion: 0.11
Nodes (6): State, CARRIED, RAISING, UP, Work, SiegeWorks

### Community 45 - ".of"
Cohesion: 0.16
Nodes (4): Banner, FactionBanner, Layer, FactionBannerTest

### Community 46 - "Personality"
Cohesion: 0.05
Nodes (36): Personality, AMBITIOUS, ARBITRARY, ARROGANT, BRAVE, CALLOUS, CALM, COMPASSIONATE (+28 more)

### Community 47 - "SeaLanes"
Cohesion: 0.21
Nodes (7): Road, Lane, Leg, Port, SeaLanes, Ship, Voyage

### Community 48 - "BackBannerLayer.java"
Cohesion: 0.16
Nodes (3): BackBannerLayer, BackBanners, MouthLayer

### Community 51 - "rafasconquest.battle.BattlePlan.Point"
Cohesion: 0.05
Nodes (6): BattleMap, GroundPlanTest, Land, Land, Land, Land

### Community 52 - "Kit"
Cohesion: 0.10
Nodes (20): Kit, ARCHER, ARCHER_GUARD, CAPTAIN, CAVALRY, GENERAL, GREAT_NOBLE, GUARD (+12 more)

### Community 55 - "Arm"
Cohesion: 0.03
Nodes (18): Arm, BattlePlan, Kind, ENGINE, FOOT, MOUNTED, RANGED, Missile (+10 more)

### Community 56 - "CityStyles"
Cohesion: 0.21
Nodes (3): Building, CityStyles, Houses

### Community 59 - "CityTerrain"
Cohesion: 0.05
Nodes (19): CityTerrain, Column, Edge, CARVE, FILL, Heights, Kind, NONE (+11 more)

### Community 60 - "Faction"
Cohesion: 0.10
Nodes (3): RecruitsFactions, Faction, FactionInfoTest

### Community 61 - "Lands"
Cohesion: 0.10
Nodes (8): Gaps, How do the simulation and daily-decision systems schedule work? Do they spike?, Inferences, Takeaway, Feud, Lord, Feuds, Politics

### Community 62 - "Site"
Cohesion: 0.18
Nodes (5): CapitalLayout, Land, Site, CapitalRelocationTest, LayoutTest

### Community 63 - "net.minecraft.server.MinecraftServer"
Cohesion: 0.09
Nodes (6): Cited Findings, Cited Findings, FeudDuel, MusterBars, PoliticsSync, Wars

### Community 64 - "Bodies"
Cohesion: 0.08
Nodes (5): Bodies, Kind, FOOT, HORSE, BodiesTest

### Community 65 - "StyleLibrary"
Cohesion: 0.09
Nodes (10): Homeland, DESERT, JUNGLE, PLAINS, SAVANNA, SNOW, SWAMP, TAIGA (+2 more)

### Community 66 - "CityGridBuilder"
Cohesion: 0.07
Nodes (10): CityGridBuilder, Ground, PlacedWall, Platform, CityVariant, DESERT, PLAINS, SAVANNA (+2 more)

### Community 67 - "RafasConquest.java"
Cohesion: 0.04
Nodes (3): GrappleHooks, ConquestEntities, RafasConquest

### Community 71 - "School"
Cohesion: 0.09
Nodes (15): Dojo, Dojos, Ground, School, BLOOD, FIRE, ICE, IRON (+7 more)

### Community 72 - "DistantShips"
Cohesion: 0.18
Nodes (3): DistantShips, HullKey, Riding

### Community 73 - "com.talhanation.recruits.entities.AbstractRecruitEntity"
Cohesion: 0.05
Nodes (20): BattleType, AMPHIBIOUS, LAND, OCEAN, SIEGE, Figure, HornCall, ATTACKING (+12 more)

### Community 74 - "MapLands"
Cohesion: 0.09
Nodes (5): Gaps, Inferences, Takeaway, Where are full scans, nested loops, repeated lookups and per-tick allocations?, MapLands

### Community 75 - "WarCouncil"
Cohesion: 0.10
Nodes (7): Facts, Officer, Said, Talk, WarCouncil, Ranks, WarCouncilPagesTest

### Community 76 - ".step"
Cohesion: 0.11
Nodes (6): FigureMotion, Ground, Match, Placed, State, FigureMotionTest

### Community 77 - "net.minecraft.world.item.ItemStack"
Cohesion: 0.09
Nodes (7): WarHorn, BattleStandardItem, AddonPieces, Armoury, Outfit, Style, ItemFlags

### Community 78 - "RecruitFigures"
Cohesion: 0.07
Nodes (15): FigureGear, Weapon, BOW, GREAT, LONG, NONE, SWORD, Capture (+7 more)

### Community 81 - "dev.ryanhcode.sable.sublevel.ServerSubLevel"
Cohesion: 0.14
Nodes (6): Gaps, Inferences, Takeaway, What runs every server tick or level tick, and how much does each do?, SableShips, Ride

### Community 82 - "net.minecraft.world.phys.Vec3"
Cohesion: 0.06
Nodes (20): DistantDepth, Arrow, ArrowVolleys, Kind, ARROW, BALL, BIG_BALL, BIG_ROCK (+12 more)

### Community 83 - "DistantOcclusion"
Cohesion: 0.14
Nodes (6): DistantOcclusion, Mode, OFF, ON, VIEW, DistantOcclusionTest

### Community 87 - "Land"
Cohesion: 0.26
Nodes (3): Heap, Search, ShippingRoutes

### Community 88 - "Roads"
Cohesion: 0.07
Nodes (16): HarbourCut, Grade, CITY, DOJO, HIGH, SEA, TOWN, Junction (+8 more)

### Community 94 - ".wallSegments"
Cohesion: 0.18
Nodes (7): Side, EAST, NORTH, SOUTH, WEST, WallSegment, CityWallTest

### Community 95 - "Size"
Cohesion: 0.11
Nodes (6): Post, Propulsion, OARS, SAIL, STEAM, Size

### Community 96 - "ShipHulls"
Cohesion: 0.07
Nodes (13): BuiltInFiles, TypeToken<Map<String, String>>, Outcome, EDITED_KEPT, OLD_REPLACED, SAME, UPDATED, WRITTEN (+5 more)

### Community 98 - "WaterSwell"
Cohesion: 0.08
Nodes (10): 4. Sea swell: CPU or shader? How many columns? Interaction with Sodium chunk meshing? Foam noise cost?, Cited Findings, Gaps, Inferences, Takeaway, Made, WaterSwell, Swell (+2 more)

### Community 99 - "FactionInfoScreen"
Cohesion: 0.15
Nodes (3): FactionInfoScreen, Line, StructureLink

### Community 100 - "Person"
Cohesion: 0.15
Nodes (9): Culture, Marriages, Setter, Wedding, Organizations, Sanctum, Hold, Person (+1 more)

### Community 103 - "rafasconquest.battle.BattlePlan.Arm"
Cohesion: 0.07
Nodes (15): Calibration, Fit, Striker, ARCHER_MELEE, ARROWS, CAVALRY, INFANTRY, FieldRules (+7 more)

### Community 105 - "RoadNetwork"
Cohesion: 0.09
Nodes (6): Cited Findings, RoadFeature, Profile, RoadNetwork, Stretch, RoadNetworkTest

### Community 106 - "net.minecraft.client.gui.GuiGraphics"
Cohesion: 0.07
Nodes (16): Cited Findings, BaseMapLayer, Hit, LabelLayer, MapContext, LegendEntry, MapLayer, Symbol (+8 more)

### Community 107 - "How Total War calculates battles between units"
Cohesion: 0.11
Nodes (17): 1. Combat is per soldier, not per unit, 1. Flank and rear shock, 2. Does the swing land?, 2. Nearby rout (fright), 3. Army-wide losses, 3. How much damage the hit does, 4. Charges, 4. Shattering (+9 more)

### Community 109 - "Garrison"
Cohesion: 0.08
Nodes (10): Cited Findings, Gaps, Inferences, Takeaway, Which areas were checked and look fine?, Garrison, Army, GrandStrategy (+2 more)

### Community 110 - "CityPanel"
Cohesion: 0.15
Nodes (6): CityPanel, Mode, DISMISS, MARCH, MUSTER, NONE

### Community 112 - "WarCamp"
Cohesion: 0.09
Nodes (6): PlannedTent, Saved, WarCamp, NationHall, Seat, Style

### Community 113 - "Succession"
Cohesion: 0.14
Nodes (6): Hook, Kind, FAVOUR, SECRET, Succession, SuccessionFormatTest

### Community 115 - "net.minecraft.world.level.block.state.BlockState"
Cohesion: 0.06
Nodes (8): GateBlock, GrandStrategyBlock, MediumCannonBlock, OarBlock, QuestBoardBlock, StrategyBoardBlock, Builder, MarkerBlock

### Community 116 - "BattleBannerBlockEntity"
Cohesion: 0.13
Nodes (4): BattleBannerBlockEntity, Banner, PlacedBanners, SaveGuard

### Community 119 - "GrandStrategyScreen"
Cohesion: 0.07
Nodes (5): GrandStrategyScreen, Marcher, Spot, GameSpeedRequest, GarrisonOrder

### Community 120 - ".readPlacements"
Cohesion: 0.27
Nodes (3): Offsets, Placement, PlacementOffsetsTest

### Community 121 - "Cloth"
Cohesion: 0.10
Nodes (5): Cloth, Solid, ClothTest, StretchTest, WoolTest

### Community 123 - ".of"
Cohesion: 0.28
Nodes (3): CityStock, Special, Stock

### Community 124 - ".board"
Cohesion: 0.09
Nodes (13): DataFiles, Dialogue, CourtIssues, Issue, Judgement, Petitioner, Ladder, MILITARY (+5 more)

### Community 125 - "net.minecraft.world.entity.LivingEntity"
Cohesion: 0.07
Nodes (18): Cited Findings, ArrowSaveMixin, BetterCombatOneHandMixin, CityVegetationMixin, ClientChunkWindowMixin, DhShaderLoaderMixin, DhTerrainShaderMixin, EpicKnightsCloakMixin (+10 more)

### Community 127 - "rafasconquest.faction.Faction"
Cohesion: 0.27
Nodes (3): Package layout (core, data, worldgen, sim, bridge), Recruits faction registration (bridge package), RecruitsBridge

### Community 129 - "CityManagerScreen"
Cohesion: 0.10
Nodes (3): CityManagerScreen, CitySpecial, SpecialOrder

### Community 131 - "Candidate"
Cohesion: 0.18
Nodes (6): Candidate, OwnershipResolver, Claim, TerritoryMap, OwnershipResolverTest, TerritoryMapTest

### Community 132 - ".shift"
Cohesion: 0.30
Nodes (4): BattleSite, Part, Water, BattleSiteTest

### Community 133 - "SiegeSurvey"
Cohesion: 0.12
Nodes (6): ChunkWait, Wait, Land, Result, SiegeSurvey, Wall

### Community 134 - "BattleShips"
Cohesion: 0.10
Nodes (4): BattleShips, Helm, Ram, SableLink

### Community 136 - "TitleOwnersScreen"
Cohesion: 0.19
Nodes (3): ClientPeerage, Owner, TitleOwnersScreen

### Community 138 - "SeaCalm"
Cohesion: 0.16
Nodes (5): Sea, Depths, SeaCalm, Strengths, SeaCalmTest

### Community 139 - "Client rendering and frame-time techniques for a NeoForge 1.21.1 mod (RafasConquest)"
Cohesion: 0.08
Nodes (25): 2. Rendering hundreds of mobs (Recruits soldiers, ships): culling, LOD, impostors, animation throttling, 3. GUI and map screens (strategy map, faction map, battle overlays), 6. Sodium (and Iris) compatibility, 7. Client tick, stutter and sound, 8. Lessons from performance mods that a content mod can apply, Cited Findings, Cited Findings, Cited Findings (+17 more)

### Community 141 - "ConquestWorldScreen"
Cohesion: 0.17
Nodes (5): ConquestWorldScreen, AbstractSliderButton, AbstractSliderButton, Range, WorldFeatures

### Community 142 - "CameraView"
Cohesion: 0.10
Nodes (7): Inferences, Cited Findings, Camera, CameraView, Chunks, ChunkMapAccess, ChunkMapCameraMixin

### Community 143 - "Race"
Cohesion: 0.18
Nodes (8): Race, BOGFOLK, FROSTBORN, GRASSWALKERS, MEADOWFOLK, PINEKIN, SUNBORN, VINEKIN

### Community 145 - ".postChunk"
Cohesion: 0.07
Nodes (8): Cited Findings, ConquestSavedData, BarracksPeople, CityBanners, CityGuards, ConquestServer, EconomyTick, PoiPrecomputer

### Community 146 - "net.minecraft.core.BlockPos"
Cohesion: 0.06
Nodes (4): CommandTableBlock, SailBlock, ThroneBlock, WorldMapItem

### Community 151 - "RafasConquest (PvE addon for Villager Recruits)"
Cohesion: 0.22
Nodes (5): Recruits PvE Addon Design Doc (PDF), Distant Horizons (recommended mod), Embeddium (recommended mod), RafasConquest (PvE addon for Villager Recruits), Villager Recruits

### Community 155 - "FactionPoster"
Cohesion: 0.09
Nodes (7): FactionPoster, Placed, PosterFigure, PosterTestScreen, CityFactions, Group, Outfit

### Community 156 - "Hull"
Cohesion: 0.25
Nodes (3): Hull, Ramming, RammingTest

### Community 157 - "Call"
Cohesion: 0.22
Nodes (9): Call, ADVANCE, BAIT, CAVALRY_CHARGE, CAVALRY_RECALL, FINAL_CHARGE, GENERAL_CHARGES, PINCER (+1 more)

### Community 158 - "DayClockTest"
Cohesion: 0.20
Nodes (3): DayClock, Step, DayClockTest

### Community 159 - "CityLayout"
Cohesion: 0.08
Nodes (8): CityLayout, District, Site, SlopeTile, ChunkCoord, FarmLayout, WorldSettings, CityLayoutTest

### Community 160 - "RoadLayer"
Cohesion: 0.12
Nodes (15): 4. The stages, Stage 0: measure (one jar, no behaviour change), Stage 1: small, same-behaviour fixes (2 jars: server, then client), Stage 2: flatten server spikes (2–3 jars), Stage 3: client frame time (2–3 jars, only where stage 0 showed a cost), Stage 4: changes that need your design call, A tick budget and staggered schedules make the fixes stick, Battle code costs 0.2 ms; the multi-second freezes come from blocking (+7 more)

### Community 163 - "Age"
Cohesion: 0.11
Nodes (9): Age, BRONZE, GUNPOWDER, STEAM, STEEL, Tech, TechTree, AgeTest (+1 more)

### Community 164 - "Task"
Cohesion: 0.25
Nodes (7): Task, AMBUSH, BAIT, FLANK, KILL, NONE, SUPPORT

### Community 175 - ".overlay"
Cohesion: 0.10
Nodes (3): FactionMapScreen, PetitionScreen, AbstractSliderButton

### Community 178 - "Clash"
Cohesion: 0.32
Nodes (4): Clash, Kind, DUEL, SKIRMISH

### Community 186 - "Trait"
Cohesion: 0.13
Nodes (7): Officers, GameCharacter, Trait, BOLD, CAUTIOUS, CUNNING, PROUD

### Community 203 - "com.mojang.blaze3d.vertex.PoseStack"
Cohesion: 0.06
Nodes (8): BannerArt, BattleBannerRenderer, CapeCurio, Carried, Layer, Held, GateRenderer, MarkerRenderer

### Community 205 - "Duty"
Cohesion: 0.14
Nodes (13): Duty, BEARER, FLEEING, FRONT, GENERAL, GUARD, LINE, RALLYING (+5 more)

### Community 206 - ".noble"
Cohesion: 0.26
Nodes (5): BlockPacker, Placed, Rect, Size, BlockPackerTest

### Community 216 - "net.minecraft.sounds.SoundEvent"
Cohesion: 0.20
Nodes (3): PlaceMusicClient, Track, PlaceMusicClientTest

### Community 217 - "Piece"
Cohesion: 0.12
Nodes (9): Kind, BARRACKS, CHURCH, NOBLE, PALACE, SQUARE, WALL, Piece (+1 more)

### Community 219 - "RafasConquest server/common code audit: CPU, memory, disk and bandwidth hotspots"
Cohesion: 0.07
Nodes (29): Battles: per-tick cost of FieldBattle, armies, BlockGrid, sieges, ramming and naval AI, Cited Findings, Cited Findings, Cited Findings, Cited Findings, Gaps, Gaps, Gaps (+21 more)

### Community 223 - "Build"
Cohesion: 0.25
Nodes (6): Build, CASTLE, HAMLET, RUIN, TOWER, WELL

### Community 224 - "4. Depth buffers and post effects (DH depth, occlusion, GPU sync)"
Cohesion: 0.29
Nodes (6): 4. Depth buffers and post effects (DH depth, occlusion, GPU sync), Cited Findings, Gaps, Inferences, Takeaway, DhApiBeforeApplyShaderRenderEvent

### Community 225 - "ClientModEvents"
Cohesion: 0.09
Nodes (4): ClientModEvents, net.neoforged.neoforge.client.extensions.common.IClientItemExtensions, ClothItemRenderer, Registration

### Community 226 - "Distribution"
Cohesion: 0.29
Nodes (5): Distribution, EVEN, STACKED_CENTRE, STACKED_LEFT, STACKED_RIGHT

### Community 228 - "net.minecraft.world.level.block.Rotation"
Cohesion: 0.17
Nodes (3): StylePiece, GoldChurch, Layout

### Community 229 - "FigureBatches"
Cohesion: 0.10
Nodes (9): Batch, Debug, NO_LIGHTMAP, NO_SHADER_COLOUR, NORMAL, RED, WHITE, FigureBatches (+1 more)

### Community 231 - "FleetRole"
Cohesion: 0.29
Nodes (6): FleetRole, FRONT, LINE, RESERVE, SCREEN, SUPPORT

### Community 232 - "Doctrine"
Cohesion: 0.10
Nodes (16): Doctrine, BAIT_AND_PINCER, CHARGE_AND_DECAPITATE, SPEAR_AND_SHIELD, Formation, GREAT_SHIELD, GREAT_SPEAR, Strategy (+8 more)

### Community 234 - "Countryside"
Cohesion: 0.12
Nodes (12): Countryside, Kind, CASTLE, HAMLET, RUIN, VILLAGE, WATCHTOWER, Plan (+4 more)

### Community 235 - "uuid"
Cohesion: 0.09
Nodes (11): SeedHash, FactionType, BANDIT, CITY_STATE, EMPIRE, FactionInfo, Poi, PoiType (+3 more)

### Community 236 - "PoliticalStyle"
Cohesion: 0.15
Nodes (7): 2. Map screens (FactionMapScreen, GrandStrategyScreen, layers): cached textures or per-frame redraw? Text volume? Work on mouse move and zoom?, Gaps, Inferences, Takeaway, MapPreview, PoliticalMap, PoliticalStyle

### Community 237 - "Cities (grid, plots, vanilla village buildings)"
Cohesion: 0.08
Nodes (21): Ambushes from woods, Base map generated from seed, Cities (grid, plots, vanilla village buildings), City wall, banners and wall guards, Command Table block, Countryside (hamlets, villages, watchtowers, castles), Demographics (population by culture and race), Faction Info screen (+13 more)

### Community 238 - "Body"
Cohesion: 0.06
Nodes (27): Corners, Body, BALLISTA, BEARER, BOMBARD, CANNON, FOOT, GENERAL (+19 more)

### Community 240 - "Section"
Cohesion: 0.19
Nodes (7): IdeaTree, Section, CITY, COUNTRYSIDE, HUBS, RESOURCES, SOCIETY

### Community 241 - ".build"
Cohesion: 0.18
Nodes (3): Frame, Harbour, HarbourCutTest

### Community 248 - "Rank.java"
Cohesion: 0.09
Nodes (22): Battle phases and days, Battles (prototype), Blocks of 20 soldiers, Characters (holders, skills, prowess, traits), Cultures (seven homelands), Envelopment, Epic Knights optional armour (Armoury), Faiths and cults (+14 more)

### Community 251 - "Doctrines (Spear and Shield, Charge and Decapitate, Bait and Pincer)"
Cohesion: 0.17
Nodes (8): Braced walls against cavalry, Doctrines (Spear and Shield, Charge and Decapitate, Bait and Pincer), Enlisted players, The general and guard, Jobs (cavalry, footman, archer, shieldman, heavy infantry), Battle roles (frontline, bait, support, flanker, kill squad), Victory, pursuit and surrender, The war horn

### Community 255 - "ProvinceMap"
Cohesion: 0.18
Nodes (3): ProvinceMap, Terrain, ProvinceMapTest

### Community 259 - "Profiling run sheet (baseline)"
Cohesion: 0.33
Nodes (5): Before you start, Each scenario, JFR (allocations; spark can't record them on Windows), Profiling run sheet (baseline), Results

### Community 263 - "rafasconquest.battle.FormationSnapshot"
Cohesion: 0.08
Nodes (10): 6. Client tick handlers and packet handlers: per-tick allocations, entity scans, heavy render-thread work on packet arrival, Cited Findings, Cited Findings, Gaps, Inferences, Takeaway, DistantArmies, ClientMapCache (+2 more)

### Community 268 - ".walks"
Cohesion: 0.10
Nodes (11): 1. How we avoid breaking anything, 2. Where the 10 November gameplan stands, 3. New costs since 10 November, 5. Order and size, Core-function check after every stage (about 10 minutes in game), RafasConquest optimization plan (18 November 2026), ClientTownsfolk, Folk (+3 more)

### Community 271 - ".view"
Cohesion: 0.11
Nodes (4): CityManager, PlayerStats, View, Retinues

### Community 274 - "War"
Cohesion: 0.06
Nodes (6): Army, Front, Muster, CEREMONIAL, OFFENSIVE, War

### Community 281 - "DistantGeneration"
Cohesion: 0.20
Nodes (6): Gaps, How do world generation and structure placement work, and what do they cost?, Inferences, Takeaway, Api, DistantGeneration

### Community 282 - "Rank"
Cohesion: 0.09
Nodes (15): Job, ARCHER, CAVALRY, FOOTMAN, HEAVY_INFANTRY, SHIELDMAN, Rank, CAPTAIN (+7 more)

### Community 283 - ".view"
Cohesion: 0.06
Nodes (22): Advancement, Boards, Entry, View, Names, NobleTitle, COUNT, DUKE (+14 more)

### Community 286 - "TitleMap"
Cohesion: 0.09
Nodes (10): Tier, COUNTY, DUCHY, EMPIRE, KINGDOM, TitleMap, TitleStyle, SiegeSurveyTest (+2 more)

### Community 288 - "1. Custom world rendering in 1.21.1 (RenderLevelStageEvent, VertexBuffer vs immediate mode, batching, Flywheel)"
Cohesion: 0.40
Nodes (5): 1. Custom world rendering in 1.21.1 (RenderLevelStageEvent, VertexBuffer vs immediate mode, batching, Flywheel), Cited Findings, Gaps, Inferences, Takeaway

### Community 289 - "Kind"
Cohesion: 0.15
Nodes (12): Kind, CAPITAL, CASTLE, CHILD, CITY, DEAD, EXILE, LORD (+4 more)

### Community 290 - "5. Water/ocean waves (sea swell, foam, boats on waves)"
Cohesion: 0.40
Nodes (5): 5. Water/ocean waves (sea swell, foam, boats on waves), Cited Findings, Gaps, Inferences, Takeaway

### Community 291 - ".hash"
Cohesion: 0.08
Nodes (7): Bounds, DistanceScaling, NobleAnnex, OriginRoller, Roll, ProvinceNames, DistanceScalingTest

### Community 292 - "NationScreen"
Cohesion: 0.08
Nodes (4): Camera, Figure, NationInformationView, NationScreen

### Community 293 - "ShipKind"
Cohesion: 0.40
Nodes (5): ShipKind, ARCHERS, GUNSHIP, SHOCK, SWORDSMEN

### Community 294 - "Resource"
Cohesion: 0.20
Nodes (9): Resource, FOOD, GOLD, HIGH_GRADE, HOUSING, LUXURY, POPULATION, RAW (+1 more)

### Community 295 - "Realm"
Cohesion: 0.15
Nodes (6): Kind, FRIEND, RIVAL, Realm, Taking, CharacterMarkers

### Community 297 - ".generate"
Cohesion: 0.07
Nodes (7): Nation, BaseMapGenerator, Heights, BiomePalette, Entry, MapColors, SettlementBiomes

### Community 300 - "rafasconquest.core.WorldSettings"
Cohesion: 0.15
Nodes (3): ConquestConfig, BaseMapStore, Ready

### Community 304 - "RecruitsBattle"
Cohesion: 0.03
Nodes (13): Card, Enlisted, GeneralTask, Live, RecruitsBattle, TickTimes, Unit, BattleRole (+5 more)

### Community 305 - ".roadStart"
Cohesion: 0.08
Nodes (6): DistrictKey, Townsfolk, PlaceMusic, CitySizesTest, StreetWalksTest, PlaceMusicTest

### Community 306 - "Role"
Cohesion: 0.40
Nodes (5): Role, MANTLET, RAM, SHOOTER, TOWER

### Community 309 - "Shape"
Cohesion: 0.40
Nodes (5): Shape, LINE, SQUARE, V, WEDGE

### Community 313 - "Machine"
Cohesion: 0.07
Nodes (3): Machine, UnitCards, UnitCardsTest

### Community 321 - ".build"
Cohesion: 0.15
Nodes (6): District, EXTRACTION, FOOD, HOUSING, INDUSTRIAL, LOGISTICS

### Community 331 - "Role"
Cohesion: 0.25
Nodes (8): Role, ADVISOR, GENERAL, KING, MERCHANT, POLITICIAN, TACTICIAN, WARRIOR

### Community 332 - "ConquestWorldgen"
Cohesion: 0.08
Nodes (5): CityPlacement, ConquestWorldgen, CountryPlacement, DojoPlacement, FarmPlacement

### Community 337 - "Point"
Cohesion: 0.05
Nodes (9): Point, Rates, Ground, GroundPlan, Face, Front, Post, Rows (+1 more)

### Community 350 - "FormationSnapshot"
Cohesion: 0.07
Nodes (19): Engine, FormationSnapshot, Kind, ARCHERS, BEARER, CAVALRY, ENGINES, GENERAL (+11 more)

### Community 357 - "FieldBlock"
Cohesion: 0.04
Nodes (5): The core change: morale becomes a sum, FieldBattle, Target, Volley, FieldBlock

### Community 371 - "Phase"
Cohesion: 0.22
Nodes (8): Phase, AFTERMATH, BATTLE, DEPLOYMENT, DONE, NIGHT, PULLBACK, PURSUIT

### Community 379 - "ClothRenderer"
Cohesion: 0.12
Nodes (6): ClothRenderer, Fabric, Far, Kind, Live, OffTheBackTest

### Community 380 - "Phase"
Cohesion: 0.25
Nodes (8): Phase, ARRIVE, BOW, EMOTE, LEAVE, OVER, PLEA, WAIT

### Community 414 - "UnitMode"
Cohesion: 0.33
Nodes (6): UnitMode, CHARGE, FOLLOW, HOLD, MOVE, RECRUITS

### Community 458 - "Siege"
Cohesion: 0.05
Nodes (18): Engine, LADDERS, RAMS, TOWERS, Gate, GateAction, GateState, Kind (+10 more)

### Community 470 - "net.minecraft.core.Direction"
Cohesion: 0.11
Nodes (3): HelmBlock, ThroneSeat, GateGeometryTest

## Ambiguous Edges - Review These
- `/pve debug battle simulate` → `Open questions (R1/R2, thresholds, capture rules, resources, off-player battles)`  [AMBIGUOUS]
  Recruits PvE Addon — Design Doc.pdf · relation: conceptually_related_to
- `Roads (high, city, town roads; bridges; signposts)` → `Mustering (offensive and ceremonial)`  [AMBIGUOUS]
  README.md · relation: conceptually_related_to

## Knowledge Gaps
- **460 isolated node(s):** `CLEAR`, `DELIVER`, `SCOUT`, `FLANK`, `FRONT` (+455 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 1613 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **280 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `RecruitsBattle` connect `RecruitsBattle` to `net.minecraft.nbt.CompoundTag`, `org.junit.jupiter.api.Test`, `SiegeSurvey`, `BattleShips`, `UnitOrder`, `ConquestEvents`, `net.minecraft.server.level.ServerLevel`, `.view`, `net.minecraft.client.gui.GuiGraphics`, `rafasconquest.battle.FieldBlock`, `com.mojang.blaze3d.vertex.PoseStack`, `UnitMode`, `PveCommands`, `.siege`, `SiegeWorks`, `.roadStart`, `rafasconquest.battle.BattlePlan.Point`, `Shape`, `Arm`, `Machine`, `Trait`, `net.minecraft.server.MinecraftServer`, `Row`, `com.talhanation.recruits.entities.AbstractRecruitEntity`, `WarCouncil`, `net.minecraft.world.item.ItemStack`, `net.minecraft.world.phys.Vec3`, `rafasconquest.battle.BattlePlan.Arm`, `Garrison`, `WarCamp`, `Phase`, `GrappleHook`, `ClientEvents`, `net.minecraft.world.entity.LivingEntity`, `org.jetbrains.annotations.Nullable`?**
  _High betweenness centrality (0.065) - this node is a cross-community bridge._
- **What connects `CLEAR`, `DELIVER`, `SCOUT` to the rest of the system?**
  _460 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `ConquestNetwork` be split into smaller, more focused modules?**
  _Cohesion score 0.023022274451151115 - nodes in this community are weakly interconnected._
- **Why does `FieldBattle` connect `FieldBlock` to `Bodies`, `FieldArmy`, `org.junit.jupiter.api.Test`, `com.talhanation.recruits.entities.AbstractRecruitEntity`, `.siege`, `Siege`, `BattleMap.java`, `Morale`, `Point`, `rafasconquest.battle.BattlePlan.Point`, `Arm`, `Machine`, `rafasconquest.battle.FieldBlock`, `.checkEnd`, `Call`, `map`, `list`?**
  _High betweenness centrality (0.037) - this node is a cross-community bridge._
- **Should `SimpleChannel.java` be split into smaller, more focused modules?**
  _Cohesion score 0.0846774193548387 - nodes in this community are weakly interconnected._

### Low-confidence Hints
_AMBIGUOUS edges — the extractor was unsure. Verify before acting on these._

- **What is the exact relationship between `/pve debug battle simulate` and `Open questions (R1/R2, thresholds, capture rules, resources, off-player battles)`?**
  _Edge tagged AMBIGUOUS (relation: conceptually_related_to) - confidence is low._
- **What is the exact relationship between `Roads (high, city, town roads; bridges; signposts)` and `Mustering (offensive and ceremonial)`?**
  _Edge tagged AMBIGUOUS (relation: conceptually_related_to) - confidence is low._