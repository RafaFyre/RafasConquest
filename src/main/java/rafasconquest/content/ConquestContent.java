package rafasconquest.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import rafasconquest.RafasConquest;

/** The mod's blocks, items and creative tab. */
public final class ConquestContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, RafasConquest.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, RafasConquest.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, RafasConquest.MOD_ID);
    private static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, RafasConquest.MOD_ID);

    public static final DeferredHolder<Block, Block> COMMAND_TABLE = BLOCKS.register("command_table",
            () -> new CommandTableBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.LECTERN)));
    public static final DeferredHolder<Item, Item> COMMAND_TABLE_ITEM = ITEMS.register("command_table",
            () -> new BlockItem(COMMAND_TABLE.get(), new Item.Properties()));
    /** Slabs for easing the roads up and down: gravel and dirt path, which vanilla has none of. */
    public static final DeferredHolder<Block, Block> GRAVEL_SLAB = BLOCKS.register("gravel_slab",
            () -> new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GRAVEL)));
    public static final DeferredHolder<Item, Item> GRAVEL_SLAB_ITEM = ITEMS.register("gravel_slab",
            () -> new BlockItem(GRAVEL_SLAB.get(), new Item.Properties()));
    public static final DeferredHolder<Block, Block> DIRT_PATH_SLAB = BLOCKS.register("dirt_path_slab",
            () -> new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DIRT_PATH)));
    public static final DeferredHolder<Item, Item> DIRT_PATH_SLAB_ITEM = ITEMS.register("dirt_path_slab",
            () -> new BlockItem(DIRT_PATH_SLAB.get(), new Item.Properties()));
    /** A quest board, in every barracks: the city's quests. */
    public static final DeferredHolder<Block, Block> QUEST_BOARD = BLOCKS.register("quest_board",
            () -> new QuestBoardBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CARTOGRAPHY_TABLE)));
    public static final DeferredHolder<Item, Item> QUEST_BOARD_ITEM = ITEMS.register("quest_board",
            () -> new BlockItem(QUEST_BOARD.get(), new Item.Properties()));
    /** The First Stone: founds a city in a county with none. */
    public static final DeferredHolder<Block, Block> FIRST_STONE = BLOCKS.register("first_stone",
            () -> new FirstStoneBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CHISELED_STONE_BRICKS)));
    public static final DeferredHolder<Item, Item> FIRST_STONE_ITEM = ITEMS.register("first_stone",
            () -> new BlockItem(FIRST_STONE.get(), new Item.Properties()));
    /** The Airfield: lets a city you hold raise an air fleet in the Steam age. */
    public static final DeferredHolder<Block, Block> AIRFIELD = BLOCKS.register("airfield",
            () -> new AirfieldBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    public static final DeferredHolder<Item, Item> AIRFIELD_ITEM = ITEMS.register("airfield",
            () -> new BlockItem(AIRFIELD.get(), new Item.Properties()));
    /** Levitite ore: one mega vein per province near bedrock; purity 1–4 is the raw levitite a block gives. */
    public static final DeferredHolder<Block, Block> LEVITITE_ORE = BLOCKS.register("levitite_ore",
            () -> new LevititeOreBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DEEPSLATE_DIAMOND_ORE).lightLevel(s -> 3)));
    public static final DeferredHolder<Item, Item> LEVITITE_ORE_ITEM = ITEMS.register("levitite_ore",
            () -> new BlockItem(LEVITITE_ORE.get(), new Item.Properties()));
    /** A HighFleet thruster: a mount whose nozzle, fire pillar and smoke the client draws (ThrusterBlock). */
    public static final DeferredHolder<Block, Block> THRUSTER = BLOCKS.register("thruster",
            () -> new ThrusterBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK).lightLevel(s -> 7)));
    public static final DeferredHolder<Item, Item> THRUSTER_ITEM = ITEMS.register("thruster",
            () -> new BlockItem(THRUSTER.get(), new Item.Properties()));
    /**
     * Ship Armor Blocks, one a dye (the user's, 2026-11-26): obsidian's hardness and blast resistance, an iron plate's
     * look, and an iron block's weight in Sable (tag sable:super_heavy). Levitite hulls are cased in their nation's colour.
     */
    public static final java.util.Map<net.minecraft.world.item.DyeColor, DeferredHolder<Block, Block>> SHIP_ARMOR =
            new java.util.EnumMap<>(net.minecraft.world.item.DyeColor.class);
    public static final java.util.List<DeferredHolder<Item, Item>> SHIP_ARMOR_ITEMS = new java.util.ArrayList<>();
    /** A turret's place in a hand-built hull file, set by the turret items below (TurretMarkerBlock). */
    public static final DeferredHolder<Block, Block> TURRET_MARKER = BLOCKS.register("turret_marker",
            () -> new TurretMarkerBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DARK_OAK_PLANKS).noLootTable()));
    /** A hand-placed Light Missile's or parked jet's place in a hull file (RackMarkerBlock). */
    public static final DeferredHolder<Block, Block> MISSILE_MARKER = BLOCKS.register("missile_marker",
            () -> new RackMarkerBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.NETHERITE_BLOCK).noLootTable(), false));
    public static final DeferredHolder<Block, Block> JET_MARKER = BLOCKS.register("jet_marker",
            () -> new RackMarkerBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.WHITE_CONCRETE).noLootTable(), true));
    /**
     * Place a ship part on a hull being built (ShipPartItem): a Main Turret (three Big Cannons), an Autocannon Turret (two
     * autocannons), a Light Missile, or a parked Jet.
     */
    public static final DeferredHolder<Item, Item> MAIN_TURRET = ITEMS.register("main_turret",
            () -> new ShipPartItem(new Item.Properties(), f -> ShipPartItem.turret(false, f)));
    public static final DeferredHolder<Item, Item> AUTOCANNON_TURRET = ITEMS.register("autocannon_turret",
            () -> new ShipPartItem(new Item.Properties(), f -> ShipPartItem.turret(true, f)));
    /**
     * Big Cannons mounts hung under a hull (Dorsal) or on its side (Sponson), and turrets on them (the user's, 2026-11-29):
     * each turret hung under the block clicked, or out of the side clicked, turning about that way.
     */
    public static final DeferredHolder<Block, Block> DORSAL_MOUNT = BLOCKS.register("dorsal_cannon_mount",
            () -> new DorsalMountBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    public static final DeferredHolder<Item, Item> DORSAL_MOUNT_ITEM = ITEMS.register("dorsal_cannon_mount",
            () -> new BlockItem(DORSAL_MOUNT.get(), new Item.Properties()));
    public static final DeferredHolder<Block, Block> SPONSON_MOUNT = BLOCKS.register("sponson_cannon_mount",
            () -> new SponsonMountBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    public static final DeferredHolder<Item, Item> SPONSON_MOUNT_ITEM = ITEMS.register("sponson_cannon_mount",
            () -> new BlockItem(SPONSON_MOUNT.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> DORSAL_MAIN_TURRET = ITEMS.register("dorsal_main_turret",
            () -> new ShipPartItem(new Item.Properties(), ShipPartItem.Mounting.DORSAL, (f, up) -> ShipPartItem.turret(false, f, up)));
    public static final DeferredHolder<Item, Item> DORSAL_AUTOCANNON_TURRET = ITEMS.register("dorsal_autocannon_turret",
            () -> new ShipPartItem(new Item.Properties(), ShipPartItem.Mounting.DORSAL, (f, up) -> ShipPartItem.turret(true, f, up)));
    public static final DeferredHolder<Item, Item> SPONSON_MAIN_TURRET = ITEMS.register("sponson_main_turret",
            () -> new ShipPartItem(new Item.Properties(), ShipPartItem.Mounting.SPONSON, (f, up) -> ShipPartItem.turret(false, f, up)));
    public static final DeferredHolder<Item, Item> SPONSON_AUTOCANNON_TURRET = ITEMS.register("sponson_autocannon_turret",
            () -> new ShipPartItem(new Item.Properties(), ShipPartItem.Mounting.SPONSON, (f, up) -> ShipPartItem.turret(true, f, up)));
    public static final DeferredHolder<Item, Item> MISSILE = ITEMS.register("light_missile",
            () -> new ShipPartItem(new Item.Properties(), ShipPartItem::missile));
    public static final DeferredHolder<Item, Item> JET = ITEMS.register("jet",
            () -> new ShipPartItem(new Item.Properties(), ShipPartItem::jet));

    /**
     * Ship Armor trapdoors and buttons work by hand (crews go through them), with iron's sounds; the trapdoor has the
     * spruce trapdoor's look (the user's, 2026-11-27).
     */
    private static final net.minecraft.world.level.block.state.properties.BlockSetType SHIP_ARMOR_SET =
            net.minecraft.world.level.block.state.properties.BlockSetType.register(new net.minecraft.world.level.block.state.properties.BlockSetType(
                    RafasConquest.MOD_ID + ":ship_armor", true, true, false,
                    net.minecraft.world.level.block.state.properties.BlockSetType.PressurePlateSensitivity.MOBS,
                    net.minecraft.world.level.block.SoundType.METAL,
                    net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE, net.minecraft.sounds.SoundEvents.IRON_DOOR_OPEN,
                    net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN,
                    net.minecraft.sounds.SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, net.minecraft.sounds.SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
                    net.minecraft.sounds.SoundEvents.STONE_BUTTON_CLICK_OFF, net.minecraft.sounds.SoundEvents.STONE_BUTTON_CLICK_ON));

    static {
        // Each dye's block, wall, fence, trapdoor, bars, button, stairs and slab, all but the button with an iron block's stats (the user's, 2026-11-29; were obsidian's).
        for (net.minecraft.world.item.DyeColor dye : net.minecraft.world.item.DyeColor.values()) {
            String id = dye.getName() + "_ship_armor";
            java.util.function.Supplier<BlockBehaviour.Properties> armour = () -> BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)
                    .sound(net.minecraft.world.level.block.SoundType.METAL).mapColor(dye);
            DeferredHolder<Block, Block> block = BLOCKS.register(id + "_block", () -> new Block(armour.get()));
            SHIP_ARMOR.put(dye, block);
            shipArmorItem(block);
            shipArmorItem(BLOCKS.register(id + "_wall", () -> new net.minecraft.world.level.block.WallBlock(armour.get().forceSolidOn())));
            shipArmorItem(BLOCKS.register(id + "_fence", () -> new net.minecraft.world.level.block.FenceBlock(armour.get())));
            shipArmorItem(BLOCKS.register(id + "_trapdoor", () -> new net.minecraft.world.level.block.TrapDoorBlock(SHIP_ARMOR_SET,
                    armour.get().noOcclusion().isValidSpawn(Blocks::never))));
            shipArmorItem(BLOCKS.register(id + "_bars", () -> new net.minecraft.world.level.block.IronBarsBlock(armour.get().noOcclusion())));
            // A button's own reach and feel: obsidian's hardness would make it a chore to break.
            shipArmorItem(BLOCKS.register(id + "_button", () -> new net.minecraft.world.level.block.ButtonBlock(SHIP_ARMOR_SET, 20,
                    BlockBehaviour.Properties.ofFullCopy(Blocks.STONE_BUTTON).sound(net.minecraft.world.level.block.SoundType.METAL).mapColor(dye))));
            shipArmorItem(BLOCKS.register(id + "_stairs", () -> new net.minecraft.world.level.block.StairBlock(block.get().defaultBlockState(), armour.get())));
            shipArmorItem(BLOCKS.register(id + "_slab", () -> new net.minecraft.world.level.block.SlabBlock(armour.get())));
        }
    }

    private static void shipArmorItem(DeferredHolder<Block, Block> block) {
        SHIP_ARMOR_ITEMS.add(ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties())));
    }
    /** Raw levitite, mined from the ore; Create crushes it to dust, which mixes into Aeronautics' levitite blend. */
    public static final DeferredHolder<Item, Item> RAW_LEVITITE = ITEMS.register("raw_levitite", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Item, Item> LEVITITE_DUST = ITEMS.register("levitite_dust", () -> new Item(new Item.Properties()));
    /** A treasury: right-click for your own bank account and to pay the city it stands in ({@link rafasconquest.peerage.Treasury}). */
    public static final DeferredHolder<Block, Block> TREASURY = BLOCKS.register("treasury",
            () -> new TreasuryBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    public static final DeferredHolder<Item, Item> TREASURY_ITEM = ITEMS.register("treasury",
            () -> new BlockItem(TREASURY.get(), new Item.Properties()));
    /** The coins, cheapest first: copper, silver, gold, platinum ({@link rafasconquest.peerage.Coins}). */
    public static final java.util.List<DeferredHolder<Item, Item>> COINS = java.util.stream.Stream.of("copper_coin", "silver_coin", "gold_coin", "platinum_coin")
            .map(name -> ITEMS.register(name, () -> new Item(new Item.Properties()))).toList();
    /** The Grand Strategy table: the player's fief over the world map. */
    public static final DeferredHolder<Block, Block> GRAND_STRATEGY = BLOCKS.register("grand_strategy",
            () -> new GrandStrategyBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CARTOGRAPHY_TABLE)));
    public static final DeferredHolder<Item, Item> GRAND_STRATEGY_ITEM = ITEMS.register("grand_strategy",
            () -> new BlockItem(GRAND_STRATEGY.get(), new Item.Properties()));
    /** The Strategy Board: a red cartography table that opens the battle screen. */
    public static final DeferredHolder<Block, Block> STRATEGY_BOARD = BLOCKS.register("strategy_board",
            () -> new StrategyBoardBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CARTOGRAPHY_TABLE)));
    public static final DeferredHolder<Item, Item> STRATEGY_BOARD_ITEM = ITEMS.register("strategy_board",
            () -> new BlockItem(STRATEGY_BOARD.get(), new Item.Properties()));
    /** Oar blocks: spruce planks with an oar sticking out of the left or right side. */
    public static final DeferredHolder<Block, Block> OAR_LEFT = BLOCKS.register("oar_left",
            () -> new OarBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS), false));
    public static final DeferredHolder<Item, Item> OAR_LEFT_ITEM = ITEMS.register("oar_left",
            () -> new BlockItem(OAR_LEFT.get(), new Item.Properties()));
    public static final DeferredHolder<Block, Block> OAR_RIGHT = BLOCKS.register("oar_right",
            () -> new OarBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS), true));
    public static final DeferredHolder<Item, Item> OAR_RIGHT_ITEM = ITEMS.register("oar_right",
            () -> new BlockItem(OAR_RIGHT.get(), new Item.Properties()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<Oar>> OAR_ENTITY =
            BLOCK_ENTITIES.register("oar", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(Oar::new, OAR_LEFT.get(), OAR_RIGHT.get()).build(null));
    /** The Character Marker: blue bedrock, set in a style's structures where people are to stand. */
    public static final DeferredHolder<Block, Block> MARKER = BLOCKS.register("character_marker",
            () -> new rafasconquest.style.MarkerBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.BEDROCK).noLootTable()));
    public static final DeferredHolder<Item, Item> MARKER_ITEM = ITEMS.register("character_marker",
            () -> new BlockItem(MARKER.get(), new Item.Properties()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<rafasconquest.style.MarkerBlockEntity>> MARKER_ENTITY =
            BLOCK_ENTITIES.register("character_marker", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(rafasconquest.style.MarkerBlockEntity::new, MARKER.get()).build(null));
    /** The Gate Block: a black lectern that works a gate's two doors, Sable ships on hinges. */
    public static final DeferredHolder<Block, Block> GATE_BLOCK = BLOCKS.register("gate_block",
            () -> new GateBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.LECTERN).mapColor(net.minecraft.world.level.material.MapColor.COLOR_BLACK)));
    /** Gate doors' planks: with Sable, a door made of them swings through the wall and the other door (null without Sable). */
    public static final DeferredHolder<Block, Block> GATE_PLANKS = net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded("sable")
            ? BLOCKS.register("gate_planks", () -> new rafasconquest.bridge.GatePlanksBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS)))
            : null;
    public static final DeferredHolder<Item, Item> GATE_PLANKS_ITEM = GATE_PLANKS == null ? null
            : ITEMS.register("gate_planks", () -> new BlockItem(GATE_PLANKS.get(), new Item.Properties()));
    public static final DeferredHolder<Item, Item> GATE_BLOCK_ITEM = ITEMS.register("gate_block",
            () -> new BlockItem(GATE_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<GateBlockEntity>> GATE_ENTITY =
            BLOCK_ENTITIES.register("gate_block", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(GateBlockEntity::new, GATE_BLOCK.get()).build(null));
    /** The Helm: a red lectern marking a Sable ship's front, back, left and right ({@link HelmBlock}). */
    public static final DeferredHolder<Block, Block> HELM = BLOCKS.register("helm",
            () -> new HelmBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.LECTERN).mapColor(net.minecraft.world.level.material.MapColor.COLOR_RED)));
    public static final DeferredHolder<Item, Item> HELM_ITEM = ITEMS.register("helm",
            () -> new BlockItem(HELM.get(), new Item.Properties()));
    /**
     * The Levitite Age Ship Helm: a green Helm (the user's, 2026-11-27). In a hand-built hull file its front is the bow,
     * so the hull is turned to match however it was built (ShipHulls.read).
     */
    public static final DeferredHolder<Block, Block> LEVITITE_HELM = BLOCKS.register("levitite_helm",
            () -> new HelmBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.LECTERN).mapColor(net.minecraft.world.level.material.MapColor.COLOR_GREEN)));
    public static final DeferredHolder<Item, Item> LEVITITE_HELM_ITEM = ITEMS.register("levitite_helm",
            () -> new BlockItem(LEVITITE_HELM.get(), new Item.Properties()));
    /** The Weapons Console: a blue lectern from which one turret is worked ({@link WeaponsConsoleBlock}). */
    public static final DeferredHolder<Block, Block> WEAPONS_CONSOLE = BLOCKS.register("weapons_console",
            () -> new WeaponsConsoleBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.LECTERN).mapColor(net.minecraft.world.level.material.MapColor.COLOR_BLUE)));
    public static final DeferredHolder<Item, Item> WEAPONS_CONSOLE_ITEM = ITEMS.register("weapons_console",
            () -> new BlockItem(WEAPONS_CONSOLE.get(), new Item.Properties()));
    /** The Throne Seat: where court is held ({@link ThroneBlock}). */
    public static final DeferredHolder<Block, Block> THRONE = BLOCKS.register("throne",
            () -> new ThroneBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE_BRICKS).noOcclusion()));
    public static final DeferredHolder<Item, Item> THRONE_ITEM = ITEMS.register("throne",
            () -> new BlockItem(THRONE.get(), new Item.Properties()));
    /** The Medium Cannon: our own gun on a carriage, not a Siegeworks one ({@link MediumCannonBlock}). */
    public static final DeferredHolder<Block, Block> MEDIUM_CANNON = BLOCKS.register("medium_cannon",
            () -> new MediumCannonBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).noOcclusion()));
    public static final DeferredHolder<Item, Item> MEDIUM_CANNON_ITEM = ITEMS.register("medium_cannon",
            () -> new BlockItem(MEDIUM_CANNON.get(), new Item.Properties()));
    /** Ship engines on their own blocks, worked as the cannon is, drawn with Siegeworks' models ({@link ShipEngineBlock}): by engine card id. */
    public static final java.util.List<String> SHIP_ENGINE_IDS = java.util.List.of("onager", "trebuchet", "arcballista", "catapult");
    public static final java.util.Map<String, DeferredHolder<Block, Block>> SHIP_ENGINES = new java.util.LinkedHashMap<>();
    public static final java.util.Map<String, DeferredHolder<Item, Item>> SHIP_ENGINE_ITEMS = new java.util.LinkedHashMap<>();

    static {
        for (String id : SHIP_ENGINE_IDS) {
            DeferredHolder<Block, Block> block = BLOCKS.register("ship_" + id,
                    () -> new ShipEngineBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).noOcclusion(), id));
            SHIP_ENGINES.put(id, block);
            SHIP_ENGINE_ITEMS.put(id, ITEMS.register("ship_" + id, () -> new BlockItem(block.get(), new Item.Properties())));
        }
    }

    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<MediumCannonEntity>> MEDIUM_CANNON_ENTITY =
            BLOCK_ENTITIES.register("medium_cannon", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(MediumCannonEntity::new, java.util.stream.Stream.concat(java.util.stream.Stream.of(MEDIUM_CANNON.get()),
                            SHIP_ENGINES.values().stream().map(DeferredHolder::get)).toArray(Block[]::new)).build(null));
    /** The sail stitcher: an iron stick (does nothing yet). */
    public static final DeferredHolder<Item, Item> SAIL_STITCHER = ITEMS.register("sail_stitcher",
            () -> new Item(new Item.Properties().stacksTo(1)));
    /** Sail: a square of a ship's sail, drawn as billowing cloth in its dye ({@link SailBlock}). */
    public static final DeferredHolder<Block, Block> SAIL = BLOCKS.register("sail",
            () -> new SailBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.WHITE_WOOL).noOcclusion()
                    .mapColor(state -> state.getValue(SailBlock.COLOR).getMapColor())));
    public static final DeferredHolder<Item, Item> SAIL_ITEM = ITEMS.register("sail",
            () -> new BlockItem(SAIL.get(), new Item.Properties()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<Sail>> SAIL_ENTITY =
            BLOCK_ENTITIES.register("sail", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(Sail::new, SAIL.get()).build(null));
    public static final DeferredHolder<Item, Item> WORLD_MAP = ITEMS.register("world_map",
            () -> new WorldMapItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, Item> GUIDE_BOOK = ITEMS.register("guide_book",
            () -> new GuideBookItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, Item> NEWSPAPER = ITEMS.register("newspaper",
            () -> new NewspaperItem(new Item.Properties().stacksTo(16)));

    /** The Sea Dock Block, green obsidian (id kept as "dock_block" for worlds that have it): a docking box ships moor in. */
    public static final DeferredHolder<Block, Block> DOCK_BLOCK = BLOCKS.register("dock_block",
            () -> new DockBlock(false, BlockBehaviour.Properties.ofFullCopy(Blocks.OBSIDIAN).mapColor(net.minecraft.world.level.material.MapColor.EMERALD)));
    public static final DeferredHolder<Item, Item> DOCK_BLOCK_ITEM = ITEMS.register("dock_block",
            () -> new BlockItem(DOCK_BLOCK.get(), new Item.Properties()));
    /** The Sky Dock Block, pale obsidian: a docking box for airships. */
    public static final DeferredHolder<Block, Block> SKY_DOCK_BLOCK = BLOCKS.register("sky_dock_block",
            () -> new DockBlock(true, BlockBehaviour.Properties.ofFullCopy(Blocks.OBSIDIAN).mapColor(net.minecraft.world.level.material.MapColor.SNOW)));
    public static final DeferredHolder<Item, Item> SKY_DOCK_BLOCK_ITEM = ITEMS.register("sky_dock_block",
            () -> new BlockItem(SKY_DOCK_BLOCK.get(), new Item.Properties()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<DockBlockEntity>> DOCK_ENTITY =
            BLOCK_ENTITIES.register("dock", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(DockBlockEntity::new, DOCK_BLOCK.get(), SKY_DOCK_BLOCK.get()).build(null));

    /** Golden cobblestone: placed in a special structure to mark its entrance, and so its front. */
    public static final DeferredHolder<Block, Block> PATHFINDING_BLOCK = BLOCKS.register("pathfinding_block",
            () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.COBBLESTONE).mapColor(net.minecraft.world.level.material.MapColor.GOLD)));
    public static final DeferredHolder<Item, Item> PATHFINDING_BLOCK_ITEM = ITEMS.register("pathfinding_block",
            () -> new BlockItem(PATHFINDING_BLOCK.get(), new Item.Properties()));
    /** Battle banners: banners flying their nation's arms in cloth that moves; the big ones twice as tall and wide. */
    public static final DeferredHolder<Block, Block> BATTLE_BANNER = BLOCKS.register("battle_banner",
            () -> new BattleBannerBlock(bannerProperties(), false));
    public static final DeferredHolder<Block, Block> BATTLE_WALL_BANNER = BLOCKS.register("battle_wall_banner",
            () -> new BattleWallBannerBlock(bannerProperties().lootFrom(BATTLE_BANNER), false));
    public static final DeferredHolder<Block, Block> BIG_BATTLE_BANNER = BLOCKS.register("big_battle_banner",
            () -> new BattleBannerBlock(bannerProperties(), true));
    public static final DeferredHolder<Block, Block> BIG_BATTLE_WALL_BANNER = BLOCKS.register("big_battle_wall_banner",
            () -> new BattleWallBannerBlock(bannerProperties().lootFrom(BIG_BATTLE_BANNER), true));
    public static final DeferredHolder<Item, Item> BATTLE_BANNER_ITEM = ITEMS.register("battle_banner",
            () -> new net.minecraft.world.item.StandingAndWallBlockItem(BATTLE_BANNER.get(), BATTLE_WALL_BANNER.get(),
                    new Item.Properties().stacksTo(16), net.minecraft.core.Direction.DOWN));
    public static final DeferredHolder<Item, Item> BIG_BATTLE_BANNER_ITEM = ITEMS.register("big_battle_banner",
            () -> new net.minecraft.world.item.StandingAndWallBlockItem(BIG_BATTLE_BANNER.get(), BIG_BATTLE_WALL_BANNER.get(),
                    new Item.Properties().stacksTo(16), net.minecraft.core.Direction.DOWN));
    /** Flags, small to huge: a banner's cloth flown sideways from a pole, size × 2·size blocks. */
    public static final java.util.List<DeferredHolder<Block, Block>> FLAGS = new java.util.ArrayList<>();
    public static final java.util.List<DeferredHolder<Item, Item>> FLAG_ITEMS = new java.util.ArrayList<>();

    static {
        String[] names = {"small_flag", "medium_flag", "large_flag", "huge_flag"};
        for (int i = 0; i < names.length; i++) {
            int size = i + 1;
            DeferredHolder<Block, Block> flag = BLOCKS.register(names[i], () -> new FlagBlock(bannerProperties(), size));
            FLAGS.add(flag);
            FLAG_ITEMS.add(ITEMS.register(names[i], () -> new BlockItem(flag.get(), new Item.Properties().stacksTo(16))));
        }
    }

    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.world.level.block.entity.BlockEntityType<BattleBannerBlockEntity>> BATTLE_BANNER_ENTITY =
            BLOCK_ENTITIES.register("battle_banner", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(BattleBannerBlockEntity::new, java.util.stream.Stream.concat(
                            java.util.stream.Stream.of(BATTLE_BANNER, BATTLE_WALL_BANNER, BIG_BATTLE_BANNER, BIG_BATTLE_WALL_BANNER),
                            FLAGS.stream()).map(DeferredHolder::get).toArray(Block[]::new))
                    .build(null));
    /** The battle standard: a battle banner twice the size, held or worn on a mob's head. */
    public static final DeferredHolder<Item, Item> BATTLE_STANDARD = ITEMS.register("battle_standard",
            () -> new BattleStandardItem(new Item.Properties().stacksTo(16)));
    /** The cape: battle-banner cloth on the wearer's back (a Curios slot), one dyed colour (tag minecraft:dyeable). */
    public static final DeferredHolder<Item, Item> CAPE = ITEMS.register("cape",
            () -> new Item(new Item.Properties().stacksTo(1)));
    /** The cape a fifth longer. */
    public static final DeferredHolder<Item, Item> LONG_CAPE = ITEMS.register("long_cape",
            () -> new Item(new Item.Properties().stacksTo(1)));
    /** The cape a fifth wider. */
    public static final DeferredHolder<Item, Item> WIDE_CAPE = ITEMS.register("wide_cape",
            () -> new Item(new Item.Properties().stacksTo(1)));
    /** The cape a fifth longer and a fifth wider. */
    public static final DeferredHolder<Item, Item> BIG_CAPE = ITEMS.register("big_cape",
            () -> new Item(new Item.Properties().stacksTo(1)));

    /** Every cape, plain first. */
    public static java.util.List<Item> capes() {
        return java.util.List.of(CAPE.get(), LONG_CAPE.get(), WIDE_CAPE.get(), BIG_CAPE.get());
    }

    public static boolean isCape(net.minecraft.world.item.ItemStack stack) {
        return capes().contains(stack.getItem());
    }

    private static BlockBehaviour.Properties bannerProperties() {
        return BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.WOOD).forceSolidOn()
                .instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASS).noCollission()
                .strength(1.0F).sound(net.minecraft.world.level.block.SoundType.WOOD).ignitedByLava();
    }

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB =TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.rafasconquest"))
            .icon(() -> COMMAND_TABLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(COMMAND_TABLE_ITEM.get());
                output.accept(WORLD_MAP.get());
                output.accept(GUIDE_BOOK.get());
                output.accept(NEWSPAPER.get());
                output.accept(QUEST_BOARD_ITEM.get());
                output.accept(FIRST_STONE_ITEM.get());
                output.accept(AIRFIELD_ITEM.get());
                output.accept(LEVITITE_ORE_ITEM.get());
                output.accept(RAW_LEVITITE.get());
                output.accept(LEVITITE_DUST.get());
                output.accept(THRUSTER_ITEM.get());
                SHIP_ARMOR_ITEMS.forEach(armor -> output.accept(armor.get()));
                output.accept(MAIN_TURRET.get());
                output.accept(AUTOCANNON_TURRET.get());
                output.accept(DORSAL_MAIN_TURRET.get());
                output.accept(DORSAL_AUTOCANNON_TURRET.get());
                output.accept(SPONSON_MAIN_TURRET.get());
                output.accept(SPONSON_AUTOCANNON_TURRET.get());
                output.accept(DORSAL_MOUNT_ITEM.get());
                output.accept(SPONSON_MOUNT_ITEM.get());
                output.accept(MISSILE.get());
                output.accept(JET.get());
                output.accept(TREASURY_ITEM.get());
                COINS.forEach(c -> output.accept(c.get()));
                output.accept(GRAND_STRATEGY_ITEM.get());
                output.accept(STRATEGY_BOARD_ITEM.get());
                output.accept(GRAVEL_SLAB_ITEM.get());
                output.accept(DIRT_PATH_SLAB_ITEM.get());
                output.accept(MARKER_ITEM.get());
                output.accept(DOCK_BLOCK_ITEM.get());
                output.accept(SKY_DOCK_BLOCK_ITEM.get());
                output.accept(OAR_LEFT_ITEM.get());
                output.accept(OAR_RIGHT_ITEM.get());
                output.accept(HELM_ITEM.get());
                output.accept(LEVITITE_HELM_ITEM.get());
                output.accept(WEAPONS_CONSOLE_ITEM.get());
                output.accept(THRONE_ITEM.get());
                output.accept(MEDIUM_CANNON_ITEM.get());
                SHIP_ENGINE_ITEMS.values().forEach(i -> output.accept(i.get()));
                output.accept(SAIL_STITCHER.get());
                output.accept(SAIL_ITEM.get());
                output.accept(PATHFINDING_BLOCK_ITEM.get());
                output.accept(GATE_BLOCK_ITEM.get());
                output.accept(BATTLE_BANNER_ITEM.get());
                output.accept(BIG_BATTLE_BANNER_ITEM.get());
                output.accept(BATTLE_STANDARD.get());
                FLAG_ITEMS.forEach(flag -> output.accept(flag.get()));
                capes().forEach(output::accept);
                if (GATE_PLANKS_ITEM != null) {
                    output.accept(GATE_PLANKS_ITEM.get());
                }
            })
            .build());

    private ConquestContent() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
    }
}
