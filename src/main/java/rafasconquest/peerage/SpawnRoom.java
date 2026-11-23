package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rafasconquest.RafasConquest;

import java.util.List;

/**
 * A spawn room: the dark dungeon room, lit by red fires, where a player stands in the character creator, the camera
 * before them. Each player in the creator has their own, side by side a dozen blocks apart in the spawn rooms
 * dimension; when nobody is left in the creator they are all taken down. Its layout is shared with the client, which
 * puts the camera and the fires' lights by it.
 */
public final class SpawnRoom {
    public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "spawn_rooms"));
    /** Inside: wide (x), long (z), high; the floor at {@link #FLOOR}; rooms this far apart wall to wall. */
    static final int WIDE = 13, LONG = 15, HIGH = 7, FLOOR = 64, GAP = 12;
    /** How far the camera stands before the player, and how high above the floor. */
    public static final double CAMERA_BACK = 8, CAMERA_UP = 2.3;

    private SpawnRoom() {
    }

    /** The {@code slot}th room's inside floor corner. */
    public static BlockPos origin(int slot) {
        return new BlockPos(slot * (WIDE + 2 + GAP), FLOOR, 0);
    }

    /** Where the player stands (feet), facing south (+z), toward the camera. */
    public static Vec3 player(BlockPos o) {
        return new Vec3(o.getX() + WIDE / 2 + 0.5, o.getY() + 1, o.getZ() + 4.5);
    }

    public static Vec3 camera(BlockPos o) {
        return player(o).add(0, CAMERA_UP - 1, CAMERA_BACK);
    }

    /** The fires: two braziers behind the player, two by the camera lighting them from the front. */
    public static List<BlockPos> fires(BlockPos o) {
        return List.of(o.offset(2, 2, 1), o.offset(WIDE - 3, 2, 1), o.offset(1, 1, LONG - 4), o.offset(WIDE - 2, 1, LONG - 4));
    }

    static boolean built(ServerLevel level, BlockPos o) {
        return level.getBlockState(o).is(Blocks.CHISELED_DEEPSLATE);
    }

    static void build(ServerLevel level, BlockPos o) {
        if (built(level, o)) {
            return;
        }
        for (int x = -1; x <= WIDE; x++) {
            for (int z = -1; z <= LONG; z++) {
                for (int y = 0; y <= HIGH + 1; y++) {
                    boolean wall = x == -1 || x == WIDE || z == -1 || z == LONG;
                    int r = Math.floorMod((x * 73856093) ^ (y * 19349663) ^ (z * 83492791), 7);
                    BlockState state = y == 0 ? (r == 0 ? Blocks.CRACKED_DEEPSLATE_TILES : Blocks.DEEPSLATE_TILES).defaultBlockState()
                            : y == HIGH + 1 ? Blocks.POLISHED_BLACKSTONE.defaultBlockState()
                            : wall ? (r == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState()
                            : Blocks.AIR.defaultBlockState();
                    level.setBlock(o.offset(x, y, z), state, 2);
                }
            }
        }
        List<BlockPos> fires = fires(o);
        for (int i = 0; i < fires.size(); i++) {
            BlockPos f = fires.get(i);
            if (i < 2) { // braziers: fire burning on netherrack on a blackstone stand
                level.setBlock(f.below(), Blocks.NETHERRACK.defaultBlockState(), 2);
                level.setBlock(f, Blocks.FIRE.defaultBlockState(), 2);
            } else {
                level.setBlock(f, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true), 2);
            }
        }
        // chains hanging from the ceiling either side of the player
        for (int x : new int[]{3, WIDE - 4}) {
            for (int y = HIGH - 1; y <= HIGH; y++) {
                level.setBlock(o.offset(x, y, 4), Blocks.CHAIN.defaultBlockState(), 2);
            }
        }
        level.setBlock(o, Blocks.CHISELED_DEEPSLATE.defaultBlockState(), 2); // the mark it is built
    }

    /** Takes a room down to nothing. */
    static void clear(ServerLevel level, BlockPos o) {
        for (int x = -1; x <= WIDE; x++) {
            for (int z = -1; z <= LONG; z++) {
                for (int y = 0; y <= HIGH + 1; y++) {
                    level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }
}
