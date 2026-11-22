package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rafasconquest.RafasConquest;
import rafasconquest.content.ConquestContent;
import rafasconquest.content.ThroneBlock;
import rafasconquest.content.ThroneSeat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Court: called into session from the city manager, it takes the player to their city's throne room in the court
 * dimension, sat on the throne, carrying their inventory. Walking out through the great doors ends it: they come back
 * where they were before the city manager, their inventory with them, through a fade (client {@code CourtFade}).
 * Where they were and what they carried are kept on the player, so a logout or a crash mid-court still gives both back.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID)
public final class Court {
    public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "court"));
    private static final String IN = "rafasconquestCourt";
    /**
     * The room: {@link #SIZE} square inside and {@link #HIGH} high for a seat of three districts a side, {@link #GROW}
     * wider and longer and {@link #RISE} higher for each district more, up to nine ({@link #size}); its floor at
     * {@link #FLOOR}; one per city, {@link #SPACING} apart.
     */
    static final int SIZE = 35;
    private static final int HIGH = 12;
    private static final int GROW = 12;
    private static final int RISE = 4;
    private static final int FLOOR = 64;
    private static final int SPACING = 128;
    /** The doors' gap in the far wall (x from MID - 3 to MID + 3), its height, and how far past the wall leaving ends court. */
    private static final int DOOR_HALF = 3;
    private static final int DOOR_HIGH = 7;
    private static final int OUT = 2;
    /** Ticks for the fade to black before a teleport (the client's fade takes as long). */
    private static final int FADE = 10;
    /** Ticks between the followers' moves about the hall. */
    private static final int MINGLE = 100;
    private static final java.util.Random MINGLING = new java.util.Random();

    /** Teleports waiting for the fade, by player: when (server tick), and what then. */
    private record Pending(long at, Runnable then) {
    }

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static long now;

    private Court() {
    }

    /** The city manager's Court button: calls the court of the city seating {@code province} into session. */
    public static void call(ServerPlayer player, int province) {
        if (Peerage.get(player.server).of(player.getUUID()).hold != province || player.getPersistentData().contains(IN)
                || PENDING.containsKey(player.getUUID())) {
            return;
        }
        CityManager.close(player); // back where they were first: that is where court ends
        rafasconquest.net.ConquestNetwork.closeCityView(player);
        CompoundTag in = new CompoundTag();
        in.putInt("province", province);
        in.putString("dim", player.level().dimension().location().toString());
        in.putDouble("x", player.getX());
        in.putDouble("y", player.getY());
        in.putDouble("z", player.getZ());
        in.putFloat("yaw", player.getYRot());
        in.putFloat("pitch", player.getXRot());
        in.putInt("mode", player.gameMode.getGameModeForPlayer().getId());
        rafasconquest.net.ConquestNetwork.courtFade(player);
        PENDING.put(player.getUUID(), new Pending(now + FADE, () -> enter(player, in)));
    }

    private static void enter(ServerPlayer player, CompoundTag in) {
        ServerLevel court = player.server.getLevel(DIMENSION);
        if (court == null || player.isRemoved()) {
            return;
        }
        int province = in.getInt("province");
        BlockPos throne = throne(province);
        int scale = scale(province);
        int size = size(scale);
        if (!court.getBlockState(throne).is(ConquestContent.THRONE.get())) {
            build(court, origin(province), scale);
        }
        BlockPos o = origin(province);
        rafasconquest.bridge.CourtEnvoys.seat(court, o, size, scale, 1, pillars(size), province);
        rafasconquest.bridge.CourtEnvoys.loosen(court, o, size); // out of session, the envoys mill about with their own
        rafasconquest.bridge.CourtEnvoys.retinue(player, court, o, size);
        player.getPersistentData().put(IN, in); // the player carries their inventory into court and back out
        player.stopRiding();
        // The Court View: unseen, high over the doors' end, looking down the hall to the throne.
        player.setGameMode(GameType.SPECTATOR);
        net.minecraft.world.phys.Vec3 view = viewPoint(o, scale, size);
        float pitch = (float) Math.toDegrees(Math.atan2(view.y - throne.getY(), view.z - throne.getZ()));
        player.teleportTo(court, view.x, view.y, view.z, Direction.NORTH.toYRot(), pitch);
        // Once the new level has loaded, or its loading screen would close the view.
        PENDING.put(player.getUUID(), new Pending(now + 20, () -> rafasconquest.net.ConquestNetwork.courtView(player, false)));
    }

    /** The Court View's Hold Court: the envoys take their places, the player the throne, and the day's court begins. */
    public static void hold(ServerPlayer player) {
        ServerLevel court = player.server.getLevel(DIMENSION);
        CompoundTag in = player.getPersistentData().getCompound(IN);
        if (court == null || player.level() != court || !player.getPersistentData().contains(IN) || in.getBoolean("held")
                || PENDING.containsKey(player.getUUID())) {
            return;
        }
        rafasconquest.net.ConquestNetwork.courtFade(player);
        PENDING.put(player.getUUID(), new Pending(now + FADE, () -> {
            int province = in.getInt("province");
            BlockPos o = origin(province);
            int scale = scale(province);
            int size = size(scale);
            BlockPos throne = throne(province);
            rafasconquest.bridge.CourtEnvoys.clear(court, o, size);
            rafasconquest.bridge.CourtEnvoys.seat(court, o, size, scale, 1, pillars(size), province);
            rafasconquest.bridge.CourtEnvoys.clearWalk(court, o, size);
            rafasconquest.bridge.CourtEnvoys.homage(court, o, size, player, true); // stilled at once, before anyone drifts back on
            in.putBoolean("held", true);
            player.getPersistentData().put(IN, in);
            player.setGameMode(GameType.ADVENTURE); // the room stays as built
            // In at the doors: the client walks them up the rug, the Court View's camera swooping after them.
            player.teleportTo(court, o.getX() + size / 2 + 0.5, o.getY() + 1, o.getZ() + size - 1.5, Direction.NORTH.toYRot(), 0);
            ENTERING.add(player.getUUID());
            rafasconquest.net.ConquestNetwork.courtEntrance(player, throne, viewPoint(o, scale, size));
            // Seated anyway should the client never say it got there (stuck, or gone).
            PENDING.put(player.getUUID(), new Pending(now + size * 8L + 200, () -> seat(player)));
        }));
    }

    /** Players walking in to hold court, the hall bowing to them. */
    private static final java.util.Set<UUID> ENTERING = new java.util.HashSet<>();

    /** The client's walk-in reached the throne: the holder sits, the hall looks up, and the day's court begins. */
    public static void seat(ServerPlayer player) {
        if (!ENTERING.remove(player.getUUID())) {
            return;
        }
        PENDING.remove(player.getUUID());
        ServerLevel court = player.server.getLevel(DIMENSION);
        if (court == null || player.level() != court || !player.getPersistentData().contains(IN)) {
            return;
        }
        int province = player.getPersistentData().getCompound(IN).getInt("province");
        BlockPos o = origin(province);
        int size = size(scale(province));
        rafasconquest.bridge.CourtEnvoys.homage(court, o, size, player, false);
        ThroneSeat.sit(player, throne(province), Direction.SOUTH);
        CourtSession.start(player, province, o, size);
    }

    /** The Court View's camera: high over the doors' end of the hall. */
    private static net.minecraft.world.phys.Vec3 viewPoint(BlockPos o, int scale, int size) {
        return new net.minecraft.world.phys.Vec3(o.getX() + size / 2 + 0.5, o.getY() + 1 + (HIGH + (scale - 3) * RISE) * 0.6, o.getZ() + size - 3);
    }

    /** Esc in the Court View: out of the hall, back to the city manager of the city whose court it was. */
    public static void leaveView(ServerPlayer player) {
        CompoundTag in = player.getPersistentData().getCompound(IN);
        if (!player.getPersistentData().contains(IN) || in.getBoolean("held")) {
            return;
        }
        int province = in.getInt("province");
        rafasconquest.net.ConquestNetwork.courtFade(player);
        PENDING.put(player.getUUID(), new Pending(now + FADE, () -> {
            end(player);
            CityManager.open(player, province);
            PENDING.put(player.getUUID(), new Pending(now + 20, () -> rafasconquest.net.ConquestNetwork.courtView(player, true)));
        }));
    }

    /** Ends the player's court, if they are in one: back where they were, as they were, carrying what they carried. */
    public static void end(ServerPlayer player) {
        PENDING.remove(player.getUUID());
        ENTERING.remove(player.getUUID());
        if (!player.getPersistentData().contains(IN)) {
            return;
        }
        CompoundTag in = player.getPersistentData().getCompound(IN);
        player.getPersistentData().remove(IN);
        CourtSession.stop(player);
        ServerLevel court = player.server.getLevel(DIMENSION);
        if (court != null) {
            rafasconquest.bridge.CourtEnvoys.clear(court, origin(in.getInt("province")), size(scale(in.getInt("province"))));
        }
        player.stopRiding();
        if (in.contains("inventory")) { // set aside by an older build, which cleared it: give it back
            player.getInventory().load(in.getList("inventory", Tag.TAG_COMPOUND));
        }
        ResourceLocation dim = ResourceLocation.tryParse(in.getString("dim"));
        ServerLevel level = dim == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        player.teleportTo(level == null ? player.server.overworld() : level, in.getDouble("x"), in.getDouble("y"), in.getDouble("z"),
                in.getFloat("yaw"), in.getFloat("pitch"));
        player.setGameMode(GameType.byId(in.getInt("mode")));
    }

    /** A death mid court: the new body keeps what was set aside, and the respawn ends court, giving it all back. */
    @SubscribeEvent
    public static void onClone(net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getOriginal().getPersistentData().contains(IN)) {
            event.getEntity().getPersistentData().put(IN, event.getOriginal().getPersistentData().getCompound(IN).copy());
        }
    }

    @SubscribeEvent
    public static void onRespawn(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player);
        }
    }

    /** Sat back on the throne: an issue left part way is taken up again. */
    public static void resume(ServerPlayer player) {
        CourtSession.resume(player);
    }

    /** No Recruits menus at court; a petitioner right-clicked takes up an issue left part way. */
    @SubscribeEvent
    public static void onInteract(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!rafasconquest.bridge.CourtEnvoys.atCourt(event.getTarget())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        if (event.getEntity() instanceof ServerPlayer player && rafasconquest.bridge.CourtEnvoys.isPetitioner(event.getTarget())) {
            CourtSession.resume(player);
        } else if (event.getEntity() instanceof ServerPlayer player) {
            CourtSession.chatter(player, event.getTarget()); // a word with someone in the hall
        }
    }

    @SubscribeEvent
    public static void onInteractAt(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteractSpecific event) {
        if (rafasconquest.bridge.CourtEnvoys.atCourt(event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        }
    }

    /** Walking out through the doors ends court, after the fade. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        now++;
        MinecraftServer server = event.getServer();
        List<UUID> due = new ArrayList<>();
        PENDING.forEach((id, p) -> {
            if (p.at() <= now) {
                due.add(id);
            }
        });
        for (UUID id : due) {
            PENDING.remove(id).then().run();
        }
        ServerLevel court = server.getLevel(DIMENSION);
        if (court == null) {
            return;
        }
        for (ServerPlayer player : court.players()) {
            if (ENTERING.contains(player.getUUID()) && player.getPersistentData().contains(IN)) {
                int province = player.getPersistentData().getCompound(IN).getInt("province");
                rafasconquest.bridge.CourtEnvoys.homage(court, origin(province), size(scale(province)), player, true);
            }
            if (!player.getPersistentData().contains(IN) || PENDING.containsKey(player.getUUID())) {
                continue;
            }
            int province = player.getPersistentData().getCompound(IN).getInt("province");
            BlockPos o = origin(province);
            int size = size(scale(province));
            CourtSession.tick(player, court);
            if (now % MINGLE == 0) {
                rafasconquest.bridge.CourtEnvoys.mingle(court, o, size, 1, MINGLING);
            }
            if (player.getZ() > o.getZ() + size + OUT) {
                rafasconquest.net.ConquestNetwork.courtFade(player);
                PENDING.put(player.getUUID(), new Pending(now + FADE, () -> end(player)));
            }
        }
    }

    /** The room's inside corner (lowest x and z) and floor, for the city seating {@code province}. */
    static BlockPos origin(int province) {
        return new BlockPos((province % 64) * SPACING, FLOOR, (province / 64) * SPACING);
    }

    static BlockPos throne(int province) {
        return origin(province).offset(size(scale(province)) / 2, 2, 1); // on the dais, at its back
    }

    /** How big the seat of {@code province} is: its city's districts a side, 3 (a county's two as well) to 9. */
    static int scale(int province) {
        rafasconquest.map.BaseMap map = rafasconquest.worldgen.ConquestRuntime.map();
        int districts = map == null ? 3 : map.cities().stream().filter(c -> c.province() == province)
                .mapToInt(rafasconquest.core.SeatCities.City::districts).findFirst().orElse(3);
        return Math.max(3, Math.min(9, districts));
    }

    /** The hall's inside width and length for a seat of {@code scale} districts a side: 35 at 3, 107 at 9. */
    static int size(int scale) {
        return SIZE + (scale - 3) * GROW;
    }

    // --- The throne room ---

    /**
     * A stone castle hall {@link #SIZE} square inside: the throne on a 3×3 dais ringed by slabs at the north end, a red
     * rug from it to the great doors in the south wall, pillars five blocks either side of the rug, torches all round.
     */
    private static void build(ServerLevel level, BlockPos o, int scale) {
        RandomSource random = RandomSource.create(o.asLong());
        int SIZE = size(scale); // shadows the 3-district size: the drawing below is for this hall
        int MID = SIZE / 2;
        int top = HIGH + (scale - 3) * RISE + 1; // the ceiling's y above the floor
        // Floor, walls and ceiling, with a vestibule past the doors.
        for (int x = -1; x <= SIZE; x++) {
            for (int z = -1; z <= SIZE; z++) {
                set(level, o, x, 0, z, Blocks.POLISHED_ANDESITE.defaultBlockState());
                set(level, o, x, top, z, Blocks.STONE_BRICKS.defaultBlockState());
                boolean wall = x == -1 || x == SIZE || z == -1 || z == SIZE;
                for (int y = 1; y < top; y++) {
                    set(level, o, x, y, z, wall ? wallStone(random) : Blocks.AIR.defaultBlockState());
                }
            }
        }
        // The floor's border and a stone brick band under the rug's length.
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                if (x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1) {
                    set(level, o, x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
        }
        // The great doors: a gap in the south wall, the two leaves swung open into the hall.
        for (int x = MID - DOOR_HALF; x <= MID + DOOR_HALF; x++) {
            for (int y = 1; y <= DOOR_HIGH; y++) {
                set(level, o, x, y, SIZE, Blocks.AIR.defaultBlockState());
            }
            set(level, o, x, DOOR_HIGH + 1, SIZE, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        }
        for (int side : new int[]{MID - DOOR_HALF - 1, MID + DOOR_HALF + 1}) {
            for (int z = SIZE - 4; z < SIZE; z++) {
                for (int y = 1; y <= DOOR_HIGH; y++) {
                    set(level, o, side, y, z, y == 3 || y == DOOR_HIGH - 2 ? Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState()
                            : Blocks.DARK_OAK_PLANKS.defaultBlockState());
                }
            }
        }
        // The vestibule beyond: walking down it ends court.
        for (int x = MID - DOOR_HALF - 1; x <= MID + DOOR_HALF + 1; x++) {
            for (int z = SIZE + 1; z <= SIZE + OUT + 4; z++) {
                boolean wall = x == MID - DOOR_HALF - 1 || x == MID + DOOR_HALF + 1 || z == SIZE + OUT + 4;
                set(level, o, x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
                set(level, o, x, DOOR_HIGH + 1, z, Blocks.STONE_BRICKS.defaultBlockState());
                for (int y = 1; y <= DOOR_HIGH; y++) {
                    set(level, o, x, y, z, wall ? wallStone(random) : Blocks.AIR.defaultBlockState());
                }
            }
        }
        // The dais: a 5×5 ring of slabs round a 3×3 platform, the throne at its back.
        for (int x = MID - 2; x <= MID + 2; x++) {
            for (int z = 0; z <= 4; z++) {
                boolean ring = x == MID - 2 || x == MID + 2 || z == 0 || z == 4;
                set(level, o, x, 1, z, ring ? Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                        : Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
        set(level, o, MID, 2, 1, ConquestContent.THRONE.get().defaultBlockState().setValue(ThroneBlock.FACING, Direction.SOUTH));
        // The red rug, three wide, from the dais's foot to the doors.
        for (int x = MID - 1; x <= MID + 1; x++) {
            for (int z = 5; z < SIZE; z++) {
                set(level, o, x, 1, z, Blocks.RED_CARPET.defaultBlockState());
            }
        }
        // Pillars five blocks either side of the rug, with oak beams across the ceiling between each pair.
        for (int z = 7; z < SIZE - 4; z += 6) {
            for (int x : pillarX(SIZE)) {
                for (int y = 1; y < top; y++) {
                    set(level, o, x, y, z, y == 1 || y == top - 1 ? Blocks.CHISELED_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
                }
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    set(level, o, x + d.getStepX(), 4, z + d.getStepZ(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, d));
                }
            }
            for (int x = 0; x < SIZE; x++) {
                set(level, o, x, top - 1, z, Blocks.DARK_OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
                        Direction.Axis.X));
            }
        }
        // Torches along every wall, and lanterns hung from the beams over the floor.
        for (int i = 1; i < SIZE; i += 4) {
            torch(level, o, i, 0, Direction.SOUTH, top);
            torch(level, o, 0, i, Direction.EAST, top);
            torch(level, o, SIZE - 1, i, Direction.WEST, top);
            if (Math.abs(i - MID) > DOOR_HALF + 1) {
                torch(level, o, i, SIZE - 1, Direction.NORTH, top);
            }
        }
        for (int z = 7; z < SIZE - 4; z += 6) {
            for (int x = 2; x < SIZE; x += 5) {
                set(level, o, x, top - 2, z, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
            }
        }
        for (int z = SIZE + 1; z <= SIZE + OUT + 3; z += 2) {
            set(level, o, MID - DOOR_HALF, 4, z, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
            set(level, o, MID + DOOR_HALF, 4, z, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        }
    }

    /** The pillars' x: five blocks either side of the three-wide rug, and a row more every 12 out where a hall has room. */
    private static List<Integer> pillarX(int size) {
        int mid = size / 2;
        List<Integer> xs = new ArrayList<>();
        for (int d = 6; mid - d >= 3; d += GROW) {
            xs.add(mid - d);
            xs.add(mid + d);
        }
        return xs;
    }

    /** The pillars' floor squares, as {@code BlockPos.asLong(x, 0, z)} in the room's own coordinates. */
    private static java.util.Set<Long> pillars(int size) {
        java.util.Set<Long> at = new java.util.HashSet<>();
        for (int z = 7; z < size - 4; z += 6) {
            for (int x : pillarX(size)) {
                at.add(BlockPos.asLong(x, 0, z));
            }
        }
        return at;
    }

    /** A wall torch at floor spot (x, z) against the wall behind it, facing {@code out} into the room; a row every 5 high. */
    private static void torch(ServerLevel level, BlockPos o, int x, int z, Direction out, int top) {
        if (level.getBlockState(o.offset(x, 1, z)).isAir()) {
            for (int y = 4; y < top - 2; y += 5) {
                set(level, o, x, y, z, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, out));
            }
        }
    }

    private static BlockState wallStone(RandomSource random) {
        float r = random.nextFloat();
        return (r < 0.12F ? Blocks.CRACKED_STONE_BRICKS : r < 0.2F ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
    }

    private static void set(ServerLevel level, BlockPos o, int x, int y, int z, BlockState state) {
        level.setBlock(o.offset(x, y, z), state, 2);
    }
}
