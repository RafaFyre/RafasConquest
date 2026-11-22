# Graph Report - RafasConquest  (2026-11-21)

## Corpus Check
- 702 files · ~585,775 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 120 file(s) not represented in the graph (top: .nbt 84, .toml 18, .fsh 4)

## Summary
- 8866 nodes · 28881 edges · 446 communities (166 shown, 280 thin omitted)
- Extraction: 88% EXTRACTED · 12% INFERRED · 0% AMBIGUOUS · INFERRED: 3607 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `1812e656`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- CityHud
- .view
- net.minecraft.nbt.CompoundTag
- org.junit.jupiter.api.Test
- MediumCannonEntity
- BattleScreen
- Politics
- GateBlockEntity
- net.minecraft.client.Minecraft
- Feud
- ConquestEvents
- Server-side performance techniques for a large NeoForge 1.21.1 content mod (RafasConquest)
- ClientScreens
- Point
- PveCommands.java
- BattleMap.java
- Morale
- RafasConquest Project Site
- map
- net.minecraft.server.level.ServerPlayer
- .render
- Profiling, measuring and benchmarking a NeoForge 1.21.1 mod (RafasConquest)
- list
- RankKits
- CityHud.java
- Tier
- rafasconquest.battle.FieldBlock
- org.joml.Matrix4f
- SeatCities
- Realm
- net.minecraft.server.level.ServerLevel
- BattleBannerBlockEntity
- BattleShips
- PveCommands
- Quest
- CityPlan
- Characters (holders, skills, prowess, traits)
- net.minecraft.world.level.block.Block
- BaseMap
- net.minecraft.core.Direction
- RecruitsBattle
- TitleLayer
- net.minecraft.sounds.SoundEvent
- SiegeWorks
- ConquestSavedData
- SableLink
- Personality
- SeaLanes
- .send
- Task
- .state
- Kit
- .onRenderLevel
- ClientPolitics
- CityStyles
- net.minecraft.client.gui.screens.Screen
- CityLayout
- .plan
- Faction
- Lands
- CapitalLayout
- net.minecraft.server.MinecraftServer
- Bodies
- StyleLibrary
- CityGridBuilder
- FigureGear
- PosterFigure
- Row
- School
- DistantShips
- Age
- MapLands
- WarCouncil
- .step
- net.minecraft.world.item.ItemStack
- RecruitFigures
- Calibration
- net.minecraft.world.phys.Vec3
- dev.ryanhcode.sable.sublevel.ServerSubLevel
- rafasconquest.battle.FormationSnapshot
- Land
- net.minecraft.world.level.block.entity.BlockEntity
- Design: adding the four morale shocks (built 2026-11-11, untested in game)
- .of
- .plan
- Roads
- NationInformationView
- DialogueScreen
- PoliticalStyle
- CityPlates
- TechTreeScreen
- .view
- ShipHulls
- WaterSwell
- FactionInfoScreen
- Person
- Barracks
- net.minecraft.world.entity.Entity
- BackBanners
- FaceOffScreen
- How Total War calculates battles between units
- CityTerrain
- .map
- CityPanel
- CourtView
- net.minecraft.core.BlockPos
- PoliticsData
- UnitOrder
- BattleSounds
- net.minecraft.world.level.Level
- RoadNetwork
- GameSpeed
- GrandStrategyScreen
- Heights
- Cloth
- GateRenderer.java
- .board
- HorizontalStretch
- GrappleHook
- MapContext
- Realm
- CityManagerScreen
- ClientScreens
- Candidate
- .shift
- .touches
- Hull
- uuid
- Arm
- SeaCalm
- Client rendering and frame-time techniques for a NeoForge 1.21.1 mod (RafasConquest)
- StatsScreen
- Way
- Override
- net.minecraft.world.level.levelgen.structure.Structure
- MarkerScreen
- .get
- RoadLayer
- CLAUDE.md
- Retinues
- RafasConquest.java
- CityCourtScreen
- ConquestWorldScreen
- BattleBannerBlock
- Call
- DayClockTest
- .wallSegments
- org.spongepowered.asm.mixin.Mixin
- Succession
- CityVariant
- BattleSnapshot
- ClientModEvents
- /pve debug commands
- net.minecraft.core.BlockPos
- .findGenerationPoint
- ClothRenderer
- PetitionScreen
- com.mojang.blaze3d.vertex.PoseStack
- Settlement
- .noble
- Determinism rules
- Countryside
- net.minecraft.core.Vec3i
- ArmySpawnScreen
- RafasConquest server/common code audit: CPU, memory, disk and bandwidth hotspots
- .collect
- RafasConquest.java
- Lineup
- Kind
- Terrain
- .build
- DistantArmyRenderer
- Plan
- Doctrine
- 1. How we avoid breaking anything
- BattleType
- .build
- DistantHorizonsArmies
- Body
- .roadStart
- ClothItemRenderer
- Deflects
- Wind
- CombatMode
- FigureBatches
- ShipHullsTest
- .roadStart
- DeckLiftTest
- BoardScreen
- WeaponSkills
- ProvinceMap
- org.jetbrains.annotations.Nullable
- com.talhanation.recruits.entities.AbstractRecruitEntity
- Profiling run sheet (baseline)
- ChunkMapCameraMixin.java
- .readPlacements
- BattleWallBannerBlock
- TitleOwnersScreen
- StrategyRelief
- Resource
- .embody
- Clash
- .draw
- DistantHorizonsLink
- .measure
- PoliticsTest
- TitleMap
- ShipEngineBlock
- Kind
- NobleAnnex
- .boundsAt
- District
- FleetRole
- Building
- OrganizationScreen
- .generate
- .mapLand
- Duty
- Kind
- CityManager
- Machine
- .load
- SwingModes
- 1. Custom world rendering in 1.21.1 (RenderLevelStageEvent, VertexBuffer vs immediate mode, batching, Flywheel)
- Plan
- ClientTownsfolk
- 2. Rendering hundreds of mobs (Recruits soldiers, ships): culling, LOD, impostors, animation throttling
- CityTerrainPiece
- Cited Findings
- Army
- .onLevelLoad
- .onLogout
- Role
- net.minecraft.client.model.geom.ModelPart
- FormationSnapshot
- FieldBlock
- .offTheBack
- BlockGrid
- ClientEvents
- BattleStandardItem
- Kind
- ShipKind
- ShareLiveTest
- ConquestGameRules
- NobleDistrictTest
- WarHorn
- ItemFlags

## God Nodes (most connected - your core abstractions)
1. `RecruitsBattle` - 319 edges
2. `FieldBlock` - 250 edges
3. `FieldBattle` - 246 edges
4. `Point` - 164 edges
5. `ConquestNetwork` - 149 edges
6. `FieldArmy` - 142 edges
7. `BaseMap` - 121 edges
8. `Lands` - 94 edges
9. `BattleScreen` - 89 edges
10. `GrandStrategyScreen` - 87 edges

## Surprising Connections (you probably didn't know these)
- `Inferences` --references--> `BaseMap`  [INFERRED]
  research_notes/RafasConquest performance gameplan/code_audit_server.md → src/main/java/rafasconquest/map/BaseMap.java
- `Stage 3: client frame time (2–3 jars, only where stage 0 showed a cost)` --references--> `BaseMapLayer`  [INFERRED]
  reports/RafasConquest optimization plan 2026-11-18.md → src/main/java/rafasconquest/client/map/BaseMapLayer.java
- `Cited Findings` --references--> `MapView`  [INFERRED]
  research_notes/RafasConquest performance gameplan/code_audit_client.md → src/main/java/rafasconquest/client/map/MapView.java
- `Stage 3: client frame time (2–3 jars, only where stage 0 showed a cost)` --references--> `RoadLayer`  [INFERRED]
  reports/RafasConquest optimization plan 2026-11-18.md → src/main/java/rafasconquest/client/map/RoadLayer.java
- `Conclusion` --references--> `RoadLayer`  [INFERRED]
  reports/RafasConquest performance gameplan.md → src/main/java/rafasconquest/client/map/RoadLayer.java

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

## Communities (446 total, 280 thin omitted)

### Community 1 - ".view"
Cohesion: 0.05
Nodes (19): RecruiterRenderer, Recruiter, Names, NobleTitle, COUNT, DUKE, EMPEROR, KING (+11 more)

### Community 2 - "net.minecraft.nbt.CompoundTag"
Cohesion: 0.05
Nodes (15): BarracksPiece, CityRoadPiece, Build, CASTLE, HAMLET, RUIN, TOWER, WELL (+7 more)

### Community 3 - "org.junit.jupiter.api.Test"
Cohesion: 0.05
Nodes (9): DoctrineTest, FieldBattleTest, SiegeTest, WindTest, SwingModesTest, GrandStrategyDateTest, OarRowingTest, WeaponSkillsTest (+1 more)

### Community 4 - "MediumCannonEntity"
Cohesion: 0.06
Nodes (8): CannonAim, Ball, CannonShots, MediumCannonEntity, Order, Shot, ROUNDSHOT, CannonAimTest

### Community 5 - "BattleScreen"
Cohesion: 0.07
Nodes (5): BattleScreen, Entry, Menu, HornOrders, UnitInfo

### Community 6 - "Politics"
Cohesion: 0.06
Nodes (8): Army, Event, Front, Muster, CEREMONIAL, OFFENSIVE, Politics, War

### Community 7 - "GateBlockEntity"
Cohesion: 0.13
Nodes (3): Door, GateBlockEntity, Hinge

### Community 8 - "net.minecraft.client.Minecraft"
Cohesion: 0.10
Nodes (6): FarGun, Model, OarFigures, Rowing, Columns, SableSeen

### Community 9 - "Feud"
Cohesion: 0.12
Nodes (8): Cited Findings, Gaps, How do the simulation and daily-decision systems schedule work? Do they spike?, Inferences, Takeaway, Feud, Lord, Feuds

### Community 11 - "Server-side performance techniques for a large NeoForge 1.21.1 content mod (RafasConquest)"
Cohesion: 0.04
Nodes (45): Bulk block placement in worldgen and at runtime (setBlock flags, section writes, lighting, heightmaps, chunk loads, tickets, WorldEdit/FAWE, Chunky), Cited Findings, Cited Findings, Cited Findings, Cited Findings, Cited Findings, Cited Findings, Cited Findings (+37 more)

### Community 12 - "ClientScreens"
Cohesion: 0.07
Nodes (28): 10. Overall ranking, and areas checked that look fine, 3. Depth texture / DH occlusion: per-frame framebuffer copies, blits, GPU→CPU syncs, reallocations, program switches? Skipped when not needed?, 5. Mixins: what client methods do they inject into, how hot, added per-call cost, and conflicts with Sodium/Iris/DH fast paths?, 7. Per-frame allocations in hot paths, 8. Sounds: how many instances are created and updated, and how often?, 9. Memory: client caches, textures and NativeImages that are never freed or grow without bound, Cited Findings, Cited Findings (+20 more)

### Community 13 - "Point"
Cohesion: 0.03
Nodes (30): Point, Ground, GroundPlan, Engine, LADDERS, RAMS, TOWERS, Face (+22 more)

### Community 14 - "PveCommands.java"
Cohesion: 0.06
Nodes (40): RafasConquest Commands (guide v0.0.2), Muster bar (countdown at top of screen), /pve debug advance <days>, /pve debug battle [first [n] second [n]], /pve debug battle clear, /pve debug battle end general|surrender <0|1>, /pve debug battle livecap [soldiers], /pve debug battle simulate (+32 more)

### Community 15 - "BattleMap.java"
Cohesion: 0.05
Nodes (3): Battle map developer web page, Morale, rout and rally, SaveGuard

### Community 16 - "Morale"
Cohesion: 0.28
Nodes (6): Morale, State, RALLIED, ROUTED, SHATTERED, STEADY

### Community 17 - "RafasConquest Project Site"
Cohesion: 0.06
Nodes (50): Battles (centre and two wings), Bigger world (horizontal stretch), Characters and faiths (sword sanctums), Land titles (counties, duchies, kingdoms, empires), Latest pre-release jar link script, Living nations, Optional mods (Epic Knights, Distant Horizons, Embeddium), Peerage (military and noble ladders) (+42 more)

### Community 19 - "net.minecraft.server.level.ServerPlayer"
Cohesion: 0.02
Nodes (52): Bark, BaseMapPart, BattleSpot, BoardAction, BoardView, CameraAt, CannonFire, CannonLay (+44 more)

### Community 20 - ".render"
Cohesion: 0.07
Nodes (13): CharacterScreen, Spot, Portraits, Honour, Honours, Race, BOGFOLK, FROSTBORN (+5 more)

### Community 21 - "Profiling, measuring and benchmarking a NeoForge 1.21.1 mod (RafasConquest)"
Cohesion: 0.05
Nodes (36): 1. spark on NeoForge 1.21.1: modes, flags, health, memory, viewer, client vs server, 2. Vanilla and NeoForge built-ins (debug charts, F3+L, /debug, /perf, /jfr, /tick, /neoforge), 3. JFR + JMC, async-profiler, VisualVM, Eclipse MAT: when each beats spark, 4. GPU and render profiling (RenderDoc, Nsight, apitrace, GL debug, sync stalls), 5. Reproducible benchmarks (seed worlds, pregeneration, scripted scenarios, GameTest, chunk/s, percentiles, warm-up, JMH), 6. JVM settings for Java 21 / 1.21.1 on a low-RAM PC, and keeping JVM count down, 7. Attributing lag to a specific mod in a modpack, and credible before/after comparisons, Cited Findings (+28 more)

### Community 25 - "Tier"
Cohesion: 0.14
Nodes (11): Nation, Nations, Plan, Seats, Tier, COUNTY, DUCHY, EMPIRE (+3 more)

### Community 26 - "rafasconquest.battle.FieldBlock"
Cohesion: 0.05
Nodes (10): Afloat, GunMark, HornCall, ATTACKING, MOVING, RALLYING, RETREATING, Landing (+2 more)

### Community 27 - "org.joml.Matrix4f"
Cohesion: 0.08
Nodes (16): Missile, ARROWS, NONE, SHOT, Arrow, ArrowVolleys, Kind, ARROW (+8 more)

### Community 28 - "SeatCities"
Cohesion: 0.11
Nodes (3): SeatCities, SeatCitiesTest, World

### Community 29 - "Realm"
Cohesion: 0.22
Nodes (4): Kind, FRIEND, RIVAL, Realm

### Community 30 - "net.minecraft.server.level.ServerLevel"
Cohesion: 0.04
Nodes (4): ChunkWait, Wait, BiomePalette, Entry

### Community 31 - "BattleBannerBlockEntity"
Cohesion: 0.10
Nodes (4): BattleBannerRenderer, BattleBannerBlockEntity, Banner, PlacedBanners

### Community 32 - "BattleShips"
Cohesion: 0.18
Nodes (3): BattleShips, Helm, Ram

### Community 34 - "Quest"
Cohesion: 0.08
Nodes (14): Advancement, Boards, Entry, View, Ladder, MILITARY, NOBLE, NONE (+6 more)

### Community 35 - "CityPlan"
Cohesion: 0.15
Nodes (3): CityPlan, Piece, Plan

### Community 36 - "Characters (holders, skills, prowess, traits)"
Cohesion: 0.04
Nodes (41): Ambushes from woods, Base map generated from seed, Battles (prototype), Blocks of 20 soldiers, Character page, Characters (holders, skills, prowess, traits), Cities (grid, plots, vanilla village buildings), City wall, banners and wall guards (+33 more)

### Community 37 - "net.minecraft.world.level.block.Block"
Cohesion: 0.13
Nodes (7): GrandStrategyBlock, QuestBoardBlock, StrategyBoardBlock, Builder, NetworkDirection, PLAY_TO_CLIENT, PLAY_TO_SERVER

### Community 38 - "BaseMap"
Cohesion: 0.12
Nodes (3): BaseMap, BaseMapStore, Ready

### Community 39 - "net.minecraft.core.Direction"
Cohesion: 0.11
Nodes (6): Land, SiegeSurvey, Wall, CityGates, Done, SiegeSurveyTest

### Community 40 - "RecruitsBattle"
Cohesion: 0.04
Nodes (20): Inferences, Api, DistantGeneration, GeneralTask, Phase, AFTERMATH, BATTLE, DEPLOYMENT (+12 more)

### Community 41 - "TitleLayer"
Cohesion: 0.11
Nodes (6): LegendEntry, MapLayer, Symbol, TerritoryLayer, TitleLayer, UnitLayer

### Community 42 - "net.minecraft.sounds.SoundEvent"
Cohesion: 0.18
Nodes (3): PlaceMusicClient, Track, PlaceMusicClientTest

### Community 43 - "SiegeWorks"
Cohesion: 0.08
Nodes (11): State, CARRIED, RAISING, UP, Work, SiegeWorks, Swing, CLOSED (+3 more)

### Community 44 - "ConquestSavedData"
Cohesion: 0.05
Nodes (9): Cited Findings, RecruitsBridge, ConquestSavedData, BarracksPeople, CityBanners, CityGuards, ConquestServer, StructureLink (+1 more)

### Community 46 - "Personality"
Cohesion: 0.05
Nodes (36): Personality, AMBITIOUS, ARBITRARY, ARROGANT, BRAVE, CALLOUS, CALM, COMPASSIONATE (+28 more)

### Community 47 - "SeaLanes"
Cohesion: 0.07
Nodes (13): Lane, Leg, Port, Post, Propulsion, OARS, SAIL, STEAM (+5 more)

### Community 48 - ".send"
Cohesion: 0.13
Nodes (4): BackBanner, Entry, Msg, SimpleChannel

### Community 50 - "Task"
Cohesion: 0.25
Nodes (7): Task, AMBUSH, BAIT, FLANK, KILL, NONE, SUPPORT

### Community 51 - ".state"
Cohesion: 0.07
Nodes (8): Officers, GameCharacter, Trait, BOLD, CAUTIOUS, CUNNING, PROUD, BattleMap

### Community 52 - "Kit"
Cohesion: 0.10
Nodes (20): Kit, ARCHER, ARCHER_GUARD, CAPTAIN, CAVALRY, GENERAL, GREAT_NOBLE, GUARD (+12 more)

### Community 53 - ".onRenderLevel"
Cohesion: 0.09
Nodes (11): 1. Which render events and stages does the mod hook, and what does each do per frame? Is geometry rebuilt and re-uploaded every frame?, Cited Findings, Gaps, Inferences, BattleSpotRing, DistantOcclusion, Mode, OFF (+3 more)

### Community 58 - "CityLayout"
Cohesion: 0.11
Nodes (5): CityLayout, District, Site, SlopeTile, CityLayoutTest

### Community 59 - ".plan"
Cohesion: 0.21
Nodes (3): Pin, CityTerrainTest, NobleAnnexTest

### Community 60 - "Faction"
Cohesion: 0.07
Nodes (5): Cited Findings, RecruitsFactions, Faction, EconomyTick, ConquestSavedDataTest

### Community 61 - "Lands"
Cohesion: 0.08
Nodes (8): Cited Findings, Gaps, Inferences, Takeaway, Where are full scans, nested loops, repeated lookups and per-tick allocations?, Lands, Stronghold, Claim

### Community 62 - "CapitalLayout"
Cohesion: 0.10
Nodes (10): CapitalLayout, Land, Site, ChunkCoord, FarmLayout, OriginRoller, Roll, WorldSettings (+2 more)

### Community 63 - "net.minecraft.server.MinecraftServer"
Cohesion: 0.10
Nodes (5): FeudDuel, Goal, MusterBars, PoliticsSync, Wars

### Community 65 - "StyleLibrary"
Cohesion: 0.11
Nodes (10): Homeland, DESERT, JUNGLE, PLAINS, SAVANNA, SNOW, SWAMP, TAIGA (+2 more)

### Community 66 - "CityGridBuilder"
Cohesion: 0.10
Nodes (4): Houses, CityGridBuilder, Ground, Platform

### Community 67 - "FigureGear"
Cohesion: 0.16
Nodes (7): FigureGear, Weapon, BOW, GREAT, LONG, NONE, SWORD

### Community 69 - "PosterFigure"
Cohesion: 0.13
Nodes (4): FactionPoster, Placed, PosterFigure, PosterTestScreen

### Community 71 - "School"
Cohesion: 0.09
Nodes (15): Dojo, Dojos, Ground, School, BLOOD, FIRE, ICE, IRON (+7 more)

### Community 72 - "DistantShips"
Cohesion: 0.11
Nodes (7): Takeaway, DistantShips, Far, HullKey, Riding, Want, DistantShipsTest

### Community 73 - "Age"
Cohesion: 0.13
Nodes (8): Age, BRONZE, GUNPOWDER, STEAM, STEEL, Range, WorldFeatures, AgeTest

### Community 75 - "WarCouncil"
Cohesion: 0.15
Nodes (5): Facts, Officer, Talk, WarCouncil, WarCouncilPagesTest

### Community 76 - ".step"
Cohesion: 0.11
Nodes (7): Stage 3: client frame time (2–3 jars, only where stage 0 showed a cost), FigureMotion, Ground, Match, Placed, State, FigureMotionTest

### Community 77 - "net.minecraft.world.item.ItemStack"
Cohesion: 0.14
Nodes (4): AddonPieces, Armoury, Outfit, Style

### Community 78 - "RecruitFigures"
Cohesion: 0.09
Nodes (8): Capture, Film, Horse, Layer, Look, Mesh, RecruitFigures, RecruitFiguresTest

### Community 79 - "Calibration"
Cohesion: 0.17
Nodes (8): Calibration, Fit, Striker, ARCHER_MELEE, ARROWS, CAVALRY, INFANTRY, CalibrationTest

### Community 80 - "net.minecraft.world.phys.Vec3"
Cohesion: 0.08
Nodes (16): Camera, CameraView, Card, Enlisted, Shape, LINE, SQUARE, V (+8 more)

### Community 81 - "dev.ryanhcode.sable.sublevel.ServerSubLevel"
Cohesion: 0.12
Nodes (6): Gaps, Inferences, Takeaway, What runs every server tick or level tick, and how much does each do?, SableShips, Ride

### Community 82 - "rafasconquest.battle.FormationSnapshot"
Cohesion: 0.11
Nodes (8): 6. Client tick handlers and packet handlers: per-tick allocations, entity scans, heavy render-thread work on packet arrival, Cited Findings, Cited Findings, Gaps, Inferences, Takeaway, DistantArmies, ClientMapCache

### Community 83 - "Land"
Cohesion: 0.15
Nodes (5): Heap, Land, Router, Search, ShippingRoutes

### Community 84 - "net.minecraft.world.level.block.entity.BlockEntity"
Cohesion: 0.08
Nodes (4): ConquestContent, Sail, MarkerBlockEntity, MarkerSpec

### Community 85 - "Design: adding the four morale shocks (built 2026-11-11, untested in game)"
Cohesion: 0.25
Nodes (7): 1. Flank and rear shock, 2. Nearby rout (fright), 3. Army-wide losses, 4. Shattering, Design: adding the four morale shocks (built 2026-11-11, untested in game), Tests (FieldBattleTest), The core change: morale becomes a sum

### Community 86 - ".of"
Cohesion: 0.24
Nodes (3): CityStock, Special, Stock

### Community 87 - ".plan"
Cohesion: 0.13
Nodes (7): Faith, Kind, FAVOUR, SECRET, Bond, RealmPlanner, Seat

### Community 88 - "Roads"
Cohesion: 0.08
Nodes (16): Grade, CITY, DOJO, HIGH, SEA, TOWN, Junction, Link (+8 more)

### Community 89 - "NationInformationView"
Cohesion: 0.19
Nodes (3): Camera, Figure, NationInformationView

### Community 95 - ".view"
Cohesion: 0.05
Nodes (18): Job, ARCHER, CAVALRY, FOOTMAN, HEAVY_INFANTRY, SHIELDMAN, Rank, CAPTAIN (+10 more)

### Community 96 - "ShipHulls"
Cohesion: 0.07
Nodes (14): BuiltInFiles, TypeToken<Map<String, String>>, Outcome, EDITED_KEPT, OLD_REPLACED, SAME, UPDATED, WRITTEN (+6 more)

### Community 98 - "WaterSwell"
Cohesion: 0.09
Nodes (9): 4. Sea swell: CPU or shader? How many columns? Interaction with Sodium chunk meshing? Foam noise cost?, Cited Findings, Gaps, Inferences, Takeaway, Made, WaterSwell, Swell (+1 more)

### Community 99 - "FactionInfoScreen"
Cohesion: 0.08
Nodes (7): ClientBarks, Line, FactionInfoScreen, Line, FactionBanner, Layer, FactionBannerTest

### Community 100 - "Person"
Cohesion: 0.13
Nodes (9): Culture, Marriages, Setter, Wedding, Organizations, Sanctum, Hold, Person (+1 more)

### Community 103 - "net.minecraft.world.entity.Entity"
Cohesion: 0.07
Nodes (6): Cited Findings, FieldRules, Side, FLANK, FRONT, REAR

### Community 106 - "FaceOffScreen"
Cohesion: 0.21
Nodes (3): FaceOffScreen, OverMap, GarrisonOrder

### Community 107 - "How Total War calculates battles between units"
Cohesion: 0.17
Nodes (11): 1. Combat is per soldier, not per unit, 2. Does the swing land?, 3. How much damage the hit does, 4. Charges, 5. Missiles, 6. Leadership (morale): what actually wins battles, 7. Autoresolve, 8. Older games (Shogun 1, Medieval 1, Rome 1) (+3 more)

### Community 109 - ".map"
Cohesion: 0.10
Nodes (3): Garrison, GrandStrategy, GarrisonTest

### Community 110 - "CityPanel"
Cohesion: 0.15
Nodes (6): CityPanel, Mode, DISMISS, MARCH, MUSTER, NONE

### Community 111 - "CourtView"
Cohesion: 0.12
Nodes (3): NationScreen, Demographics, Share

### Community 112 - "net.minecraft.core.BlockPos"
Cohesion: 0.10
Nodes (6): PlannedTent, Saved, WarCamp, NationHall, Seat, Style

### Community 114 - "UnitOrder"
Cohesion: 0.11
Nodes (18): UnitOrder, BRACE, CHARGE, FOLLOW, GO, HOLD, LEAD_CHARGE, LINE (+10 more)

### Community 115 - "BattleSounds"
Cohesion: 0.20
Nodes (6): BattleSounds, ChargeSound, DinSound, Queued, Shot, Source

### Community 116 - "net.minecraft.world.level.Level"
Cohesion: 0.05
Nodes (8): CommandTableBlock, GateBlock, HelmBlock, MediumCannonBlock, OarBlock, SailBlock, WorldMapItem, MarkerBlock

### Community 117 - "RoadNetwork"
Cohesion: 0.09
Nodes (6): Cited Findings, RoadFeature, Profile, RoadNetwork, Stretch, RoadNetworkTest

### Community 119 - "GrandStrategyScreen"
Cohesion: 0.08
Nodes (3): GrandStrategyScreen, Marcher, Spot

### Community 120 - "Heights"
Cohesion: 0.17
Nodes (9): Edge, CARVE, FILL, Heights, Side, EAST, NORTH, SOUTH (+1 more)

### Community 121 - "Cloth"
Cohesion: 0.10
Nodes (5): Cloth, Solid, ClothTest, StretchTest, WoolTest

### Community 124 - ".board"
Cohesion: 0.15
Nodes (5): DataFiles, Dialogue, Kind, Quests, Target

### Community 127 - "MapContext"
Cohesion: 0.09
Nodes (11): Cited Findings, BaseMapLayer, Hit, LabelLayer, MapContext, MapView, Place, PlaceMenuLayer (+3 more)

### Community 128 - "Realm"
Cohesion: 0.15
Nodes (3): Taking, RealmPlannerTest, World

### Community 131 - "Candidate"
Cohesion: 0.20
Nodes (5): Candidate, OwnershipResolver, Claim, OwnershipResolverTest, TerritoryMapTest

### Community 132 - ".shift"
Cohesion: 0.30
Nodes (4): BattleSite, Part, Water, BattleSiteTest

### Community 134 - "Hull"
Cohesion: 0.25
Nodes (3): Hull, Ramming, RammingTest

### Community 136 - "uuid"
Cohesion: 0.06
Nodes (15): SeedHash, TerritoryMap, FactionBannerNbt, FactionType, BANDIT, CITY_STATE, EMPIRE, ResourceType (+7 more)

### Community 137 - "Arm"
Cohesion: 0.03
Nodes (17): Arm, BattlePlan, Kind, ENGINE, FOOT, MOUNTED, RANGED, Order (+9 more)

### Community 138 - "SeaCalm"
Cohesion: 0.16
Nodes (6): Sea, Depths, SeaCalm, Strengths, SeaCalmTest, SwellTest

### Community 139 - "Client rendering and frame-time techniques for a NeoForge 1.21.1 mod (RafasConquest)"
Cohesion: 0.09
Nodes (21): 3. GUI and map screens (strategy map, faction map, battle overlays), 5. Water/ocean waves (sea swell, foam, boats on waves), 7. Client tick, stutter and sound, 8. Lessons from performance mods that a content mod can apply, Cited Findings, Cited Findings, Cited Findings, Cited Findings (+13 more)

### Community 141 - "Way"
Cohesion: 0.11
Nodes (11): Grant, LandGrants, Way, DEAD_VASSAL_FREE, DEAD_VASSAL_SWORN, DISLIKED_VASSAL, EMPTY_COUNTY, OWN_COUNTY (+3 more)

### Community 143 - "net.minecraft.world.level.levelgen.structure.Structure"
Cohesion: 0.09
Nodes (4): CityDistrictStructure, CityStructure, ConquestWorldgen, FarmStructure

### Community 146 - ".get"
Cohesion: 0.16
Nodes (4): Barks, Ear, Offer, Recruitment

### Community 149 - "RoadLayer"
Cohesion: 0.15
Nodes (13): A tick budget and staggered schedules make the fixes stick, Battle code costs 0.2 ms; the multi-second freezes come from blocking, C2ME, Moonrise and Iris set the rules for every optimization, Conclusion, Every frame pays for disk listings, per-rectangle flushes and unculled soldiers, One JVM, six scenarios and JFR beat guesswork on Windows, Profile once, then flatten RafasConquest's spikes, 2. Map screens (FactionMapScreen, GrandStrategyScreen, layers): cached textures or per-frame redraw? Text volume? Work on mouse move and zoom? (+5 more)

### Community 151 - "Retinues"
Cohesion: 0.16
Nodes (3): Retainer, Retinues, RetinuesTest

### Community 152 - "RafasConquest.java"
Cohesion: 0.03
Nodes (7): BackBannerLayer, CapeCurio, Wind, MouthLayer, GrappleHooks, ConquestEntities, RafasConquest

### Community 155 - "ConquestWorldScreen"
Cohesion: 0.28
Nodes (3): ConquestWorldScreen, AbstractSliderButton, AbstractSliderButton

### Community 156 - "BattleBannerBlock"
Cohesion: 0.09
Nodes (7): BattleBannerBlock, FlagBlock, Mount, BARS, BLOCK, FENCE, WALL

### Community 157 - "Call"
Cohesion: 0.22
Nodes (9): Call, ADVANCE, BAIT, CAVALRY_CHARGE, CAVALRY_RECALL, FINAL_CHARGE, GENERAL_CHARGES, PINCER (+1 more)

### Community 158 - "DayClockTest"
Cohesion: 0.25
Nodes (3): DayClock, Step, DayClockTest

### Community 159 - ".wallSegments"
Cohesion: 0.18
Nodes (7): Side, EAST, NORTH, SOUTH, WEST, WallSegment, CityWallTest

### Community 160 - "org.spongepowered.asm.mixin.Mixin"
Cohesion: 0.08
Nodes (17): Cited Findings, ArrowSaveMixin, BetterCombatOneHandMixin, CityVegetationMixin, ClientChunkWindowMixin, DhShaderLoaderMixin, DhTerrainShaderMixin, EpicKnightsCloakMixin (+9 more)

### Community 162 - "Succession"
Cohesion: 0.16
Nodes (3): Hook, Succession, SuccessionFormatTest

### Community 163 - "CityVariant"
Cohesion: 0.15
Nodes (7): PlacedWall, CityVariant, DESERT, PLAINS, SAVANNA, SNOWY, TAIGA

### Community 165 - "ClientModEvents"
Cohesion: 0.10
Nodes (3): ClientModEvents, Registration, PosterLight

### Community 175 - "net.minecraft.core.BlockPos"
Cohesion: 0.07
Nodes (6): CannonControl, GateGeometry, Oar, CharacterMarkers, Placed, GateGeometryTest

### Community 178 - "ClothRenderer"
Cohesion: 0.18
Nodes (5): ClothRenderer, Fabric, Far, Kind, Live

### Community 186 - "PetitionScreen"
Cohesion: 0.10
Nodes (3): FactionMapScreen, PetitionScreen, AbstractSliderButton

### Community 203 - "com.mojang.blaze3d.vertex.PoseStack"
Cohesion: 0.10
Nodes (6): BannerArt, Carried, Layer, FarFlags, Held, Banner

### Community 205 - "Settlement"
Cohesion: 0.11
Nodes (9): Kind, CASTLE, HAMLET, RUIN, VILLAGE, WATCHTOWER, Settlement, CountryIndex (+1 more)

### Community 206 - ".noble"
Cohesion: 0.29
Nodes (5): BlockPacker, Placed, Rect, Size, BlockPackerTest

### Community 216 - "Countryside"
Cohesion: 0.19
Nodes (5): Countryside, Plan, Grid, CountrysideTest, World

### Community 217 - "net.minecraft.core.Vec3i"
Cohesion: 0.08
Nodes (5): StylePiece, CityPlacement, CountryPlacement, DojoPlacement, FarmPlacement

### Community 219 - "RafasConquest server/common code audit: CPU, memory, disk and bandwidth hotspots"
Cohesion: 0.06
Nodes (32): Battles: per-tick cost of FieldBattle, armies, BlockGrid, sieges, ramming and naval AI, Cited Findings, Cited Findings, Cited Findings, Cited Findings, Gaps, Gaps, Gaps (+24 more)

### Community 224 - "RafasConquest.java"
Cohesion: 0.05
Nodes (3): Arrows in flight (figure volleys), Battle sounds, Seeing the whole field (distant flat figures)

### Community 225 - "Lineup"
Cohesion: 0.26
Nodes (4): CityFactions, Group, Lineup, Outfit

### Community 226 - "Kind"
Cohesion: 0.13
Nodes (13): Kind, ARCHERS, BEARER, CAVALRY, ENGINES, GENERAL, HALBERDIERS, HEAVY_CAVALRY (+5 more)

### Community 229 - "DistantArmyRenderer"
Cohesion: 0.06
Nodes (8): Cited Findings, DistantDepth, DistantArmyRenderer, Figure, Rects, ShipSprite, Corners, FigureBatchesTest

### Community 232 - "Doctrine"
Cohesion: 0.06
Nodes (25): Braced walls against cavalry, Doctrines (Spear and Shield, Charge and Decapitate, Bait and Pincer), The general and guard, Victory, pursuit and surrender, Distribution, EVEN, STACKED_CENTRE, STACKED_LEFT (+17 more)

### Community 233 - "1. How we avoid breaking anything"
Cohesion: 0.13
Nodes (12): 1. How we avoid breaking anything, 2. Where the 10 November gameplan stands, 3. New costs since 10 November, 4. The stages, 5. Order and size, Core-function check after every stage (about 10 minutes in game), RafasConquest optimization plan (18 November 2026), Stage 0: measure (one jar, no behaviour change) (+4 more)

### Community 234 - "BattleType"
Cohesion: 0.14
Nodes (6): BattleType, AMPHIBIOUS, LAND, OCEAN, SIEGE, Outcome

### Community 238 - "Body"
Cohesion: 0.09
Nodes (26): Body, BALLISTA, BEARER, BOMBARD, CANNON, FOOT, GENERAL, HWACHA (+18 more)

### Community 240 - ".roadStart"
Cohesion: 0.11
Nodes (4): DistrictKey, Townsfolk, CitySizesTest, StreetWalksTest

### Community 248 - "FigureBatches"
Cohesion: 0.09
Nodes (9): Batch, Debug, NO_LIGHTMAP, NO_SHADER_COLOUR, NORMAL, RED, WHITE, FigureBatches (+1 more)

### Community 255 - "ProvinceMap"
Cohesion: 0.16
Nodes (4): Centre, ProvinceMap, Terrain, ProvinceMapTest

### Community 257 - "org.jetbrains.annotations.Nullable"
Cohesion: 0.03
Nodes (5): /council <topic>, Battle phases and days, Envelopment, War camps, War council

### Community 258 - "com.talhanation.recruits.entities.AbstractRecruitEntity"
Cohesion: 0.05
Nodes (10): Figure, Role, BEARER, GENERAL, GUARD, LEADER, SOLDIER, Side (+2 more)

### Community 259 - "Profiling run sheet (baseline)"
Cohesion: 0.33
Nodes (5): Before you start, Each scenario, JFR (allocations; spark can't record them on Windows), Profiling run sheet (baseline), Results

### Community 263 - "ChunkMapCameraMixin.java"
Cohesion: 0.12
Nodes (9): 6. Sodium (and Iris) compatibility, Cited Findings, Gaps, Inferences, Takeaway, Cited Findings, Chunks, ChunkMapAccess (+1 more)

### Community 265 - ".readPlacements"
Cohesion: 0.24
Nodes (3): Offsets, Placement, PlacementOffsetsTest

### Community 266 - "BattleWallBannerBlock"
Cohesion: 0.13
Nodes (3): BattleWallBannerBlock, GoldChurch, Layout

### Community 267 - "TitleOwnersScreen"
Cohesion: 0.19
Nodes (3): ClientPeerage, Owner, TitleOwnersScreen

### Community 271 - "Resource"
Cohesion: 0.20
Nodes (9): Resource, FOOD, GOLD, HIGH_GRADE, HOUSING, LUXURY, POPULATION, RAW (+1 more)

### Community 281 - "Clash"
Cohesion: 0.28
Nodes (4): Clash, Kind, DUEL, SKIRMISH

### Community 283 - "DistantHorizonsLink"
Cohesion: 0.10
Nodes (8): 4. Depth buffers and post effects (DH depth, occlusion, GPU sync), Cited Findings, Gaps, Inferences, Takeaway, DhApiBeforeApplyShaderRenderEvent, DistantHorizonsLink, DistantHorizonsQuality

### Community 286 - "TitleMap"
Cohesion: 0.12
Nodes (4): TitleMap, TitleStyle, Land, TitleMapTest

### Community 289 - "Kind"
Cohesion: 0.15
Nodes (12): Kind, CAPITAL, CASTLE, CHILD, CITY, DEAD, EXILE, LORD (+4 more)

### Community 291 - ".boundsAt"
Cohesion: 0.30
Nodes (3): Bounds, DistanceScaling, DistanceScalingTest

### Community 292 - "District"
Cohesion: 0.25
Nodes (6): District, EXTRACTION, FOOD, HOUSING, INDUSTRIAL, LOGISTICS

### Community 293 - "FleetRole"
Cohesion: 0.29
Nodes (6): FleetRole, FRONT, LINE, RESERVE, SCREEN, SUPPORT

### Community 297 - ".generate"
Cohesion: 0.14
Nodes (4): ProvinceNames, Nation, BaseMapGenerator, Heights

### Community 303 - "Duty"
Cohesion: 0.14
Nodes (13): Duty, BEARER, FLEEING, FRONT, GENERAL, GUARD, LINE, RALLYING (+5 more)

### Community 304 - "Kind"
Cohesion: 0.40
Nodes (5): Column, Kind, NONE, PLATE, SLOPE

### Community 313 - "Machine"
Cohesion: 0.07
Nodes (7): Machine, Role, MANTLET, RAM, SHOOTER, TOWER, UnitCards

### Community 319 - "1. Custom world rendering in 1.21.1 (RenderLevelStageEvent, VertexBuffer vs immediate mode, batching, Flywheel)"
Cohesion: 0.40
Nodes (5): 1. Custom world rendering in 1.21.1 (RenderLevelStageEvent, VertexBuffer vs immediate mode, batching, Flywheel), Cited Findings, Gaps, Inferences, Takeaway

### Community 321 - "Plan"
Cohesion: 0.22
Nodes (7): Kind, BARRACKS, CHURCH, NOBLE, PALACE, SQUARE, WALL

### Community 322 - "ClientTownsfolk"
Cohesion: 0.21
Nodes (4): ClientTownsfolk, Folk, StreetWalks, Walk

### Community 325 - "2. Rendering hundreds of mobs (Recruits soldiers, ships): culling, LOD, impostors, animation throttling"
Cohesion: 0.40
Nodes (5): 2. Rendering hundreds of mobs (Recruits soldiers, ships): culling, LOD, impostors, animation throttling, Cited Findings, Gaps, Inferences, Takeaway

### Community 331 - "Cited Findings"
Cohesion: 0.40
Nodes (5): Cited Findings, Gaps, Inferences, Takeaway, Which areas were checked and look fine?

### Community 337 - "Role"
Cohesion: 0.25
Nodes (8): Role, ADVISOR, GENERAL, KING, MERCHANT, POLITICIAN, TACTICIAN, WARRIOR

### Community 350 - "FormationSnapshot"
Cohesion: 0.11
Nodes (6): Engine, FormationSnapshot, Positions, Ship, Sprite, FormationSnapshotTest

### Community 357 - "FieldBlock"
Cohesion: 0.04
Nodes (7): FieldArmy, Event, FieldBattle, Order, Target, Volley, FieldBlock

### Community 379 - "Kind"
Cohesion: 0.50
Nodes (3): Kind, FOOT, HORSE

### Community 380 - "ShipKind"
Cohesion: 0.40
Nodes (5): ShipKind, ARCHERS, GUNSHIP, SHOCK, SWORDSMEN

## Ambiguous Edges - Review These
- `/pve debug battle simulate` → `Open questions (R1/R2, thresholds, capture rules, resources, off-player battles)`  [AMBIGUOUS]
  Recruits PvE Addon — Design Doc.pdf · relation: conceptually_related_to
- `Roads (high, city, town roads; bridges; signposts)` → `Mustering (offensive and ceremonial)`  [AMBIGUOUS]
  README.md · relation: conceptually_related_to

## Knowledge Gaps
- **448 isolated node(s):** `LEVY`, `HEAVY_INFANTRY`, `SKIRMISHER`, `ZWEIHANDLER`, `ARCHER` (+443 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 1593 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **280 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `RecruitsBattle` connect `rafasconquest.battle.FieldBlock` to `org.jetbrains.annotations.Nullable`, `com.talhanation.recruits.entities.AbstractRecruitEntity`, `net.minecraft.nbt.CompoundTag`, `org.junit.jupiter.api.Test`, `ConquestEvents`, `Point`, `net.minecraft.server.level.ServerPlayer`, `PoliticsTest`, `net.minecraft.server.level.ServerLevel`, `org.spongepowered.asm.mixin.Mixin`, `PveCommands`, `RecruitsBattle`, `SiegeWorks`, `.mapLand`, `SableLink`, `.state`, `net.minecraft.client.gui.screens.Screen`, `WarCouncil`, `net.minecraft.world.item.ItemStack`, `Calibration`, `net.minecraft.world.phys.Vec3`, `net.minecraft.world.entity.Entity`, `.map`, `net.minecraft.core.BlockPos`, `UnitOrder`, `ClientEvents`, `GrappleHook`?**
  _High betweenness centrality (0.056) - this node is a cross-community bridge._
- **What connects `LEVY`, `HEAVY_INFANTRY`, `SKIRMISHER` to the rest of the system?**
  _448 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `.view` be split into smaller, more focused modules?**
  _Cohesion score 0.05209274314965372 - nodes in this community are weakly interconnected._
- **Why does `Point` connect `Point` to `Bodies`, `org.jetbrains.annotations.Nullable`, `PveCommands`, `org.junit.jupiter.api.Test`, `FieldBlock`, `BattleScreen`, `Arm`, `SiegeWorks`, `.map`, `.damageFallsInWholeHitsOnLivingSoldiers`, `.embody`, `.state`, `list`, `.away`, `RafasConquest.java`, `net.minecraft.server.MinecraftServer`?**
  _High betweenness centrality (0.042) - this node is a cross-community bridge._
- **Should `net.minecraft.nbt.CompoundTag` be split into smaller, more focused modules?**
  _Cohesion score 0.05352323838080959 - nodes in this community are weakly interconnected._

### Low-confidence Hints
_AMBIGUOUS edges — the extractor was unsure. Verify before acting on these._

- **What is the exact relationship between `/pve debug battle simulate` and `Open questions (R1/R2, thresholds, capture rules, resources, off-player battles)`?**
  _Edge tagged AMBIGUOUS (relation: conceptually_related_to) - confidence is low._
- **What is the exact relationship between `Roads (high, city, town roads; bridges; signposts)` and `Mustering (offensive and ceremonial)`?**
  _Edge tagged AMBIGUOUS (relation: conceptually_related_to) - confidence is low._