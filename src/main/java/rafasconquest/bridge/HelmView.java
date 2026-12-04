package rafasconquest.bridge;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rafasconquest.battle.Silhouette;
import rafasconquest.net.LevititeNet;

import java.util.UUID;

/**
 * The helm's corner monitors: each pilot is sent, every {@link #EVERY} ticks, their own ship and their target's seen
 * from the side ({@link Silhouette}), read from the bodies' real blocks, and how many fires burn aboard.
 */
public final class HelmView {
    private static final int EVERY = 40;
    /** How far a pilot's monitor looks for a ship to show when theirs fires on none. */
    private static final double NEAREST = 400;

    private HelmView() {
    }

    static void tick(ServerLevel level) {
        if (level.getGameTime() % EVERY != 0) {
            return;
        }
        for (AirshipLink.Craft c : AirshipLink.crafts.values()) {
            if (c.pilot == null || !(level.getPlayerByUUID(c.pilot) instanceof ServerPlayer p)) {
                continue;
            }
            AirshipLink.Craft foe = locked(c); // the TARGET monitor shows the captain's lock, nothing else (the user's, 2026-11-29)
            int[] own = new int[3];
            byte[] ownCells = side(level, c, own);
            int[] theirs = new int[3];
            byte[] foeCells = foe == null ? new byte[0] : side(level, foe, theirs);
            c.fires = own[2];
            LevititeNet.helmView(p, new LevititeNet.HelmView(c.id, own[0], own[1], ownCells,
                    foe == null ? new UUID(0, 0) : foe.id, theirs[0], theirs[1], foeCells, own[2]));
        }
    }

    /**
     * Ship {@code c} from its side: {@code size} gets its length, height and the fires aboard. Its length runs along its
     * bow (x or z of its plot, whichever its bow lies nearer), bow to the right.
     */
    private static byte[] side(ServerLevel level, AirshipLink.Craft c, int[] size) {
        if (!(SubLevelContainer.getContainer(level).getSubLevel(c.body) instanceof ServerSubLevel sub) || sub.isRemoved()) {
            return new byte[0];
        }
        var box = sub.getPlot().getBoundingBox();
        boolean alongZ = Math.abs(Math.cos(c.bowYaw)) >= Math.abs(Math.sin(c.bowYaw));
        int forward = alongZ ? (Math.cos(c.bowYaw) >= 0 ? 1 : -1) : (Math.sin(c.bowYaw) >= 0 ? 1 : -1);
        int min = alongZ ? box.minZ() : box.minX(), max = alongZ ? box.maxZ() : box.maxX();
        int length = Math.min(Silhouette.MAX_LENGTH, max - min + 1);
        int height = Math.min(Silhouette.MAX_HEIGHT, box.maxY() - box.minY() + 1);
        byte[] cells = new byte[length * height];
        int fires = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int y = box.minY(); y <= box.maxY() + 1; y++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    BlockState s = level.getBlockState(pos.set(x, y, z));
                    if (s.isAir()) {
                        continue;
                    }
                    if (s.is(BlockTags.FIRE)) {
                        fires++;
                        continue;
                    }
                    int along = (alongZ ? z : x) - min;
                    if (forward < 0) {
                        along = max - min - along;
                    }
                    int up = y - box.minY();
                    if (along < 0 || along >= length || up < 0 || up >= height) {
                        continue;
                    }
                    Silhouette.add(cells, (height - 1 - up) * length + along, kind(s));
                }
            }
        }
        size[0] = length;
        size[1] = height;
        size[2] = fires;
        return cells;
    }

    /** What a block shows as: Big Cannons' guns and their charges and shells a magazine, levitite a core, iron armour. */
    public static int kind(BlockState s) {
        var key = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        String path = key.getPath();
        if (key.getNamespace().equals("createbigcannons") && (path.contains("cartridge") || path.contains("shell")
                || path.contains("shot") || path.contains("chamber") || path.contains("charge"))) {
            return Silhouette.MAGAZINE;
        }
        if (path.contains("levitite") || s.is(Blocks.AMETHYST_BLOCK)) {
            return Silhouette.CORE;
        }
        if (s.is(Blocks.IRON_BLOCK) || path.contains("armor") || path.contains("armour") || path.contains("plating")) {
            return Silhouette.ARMOUR;
        }
        return Silhouette.HULL;
    }

    /**
     * The ship a pilot's monitor shows as their target: theirs if it fires on one, else the nearest ship that isn't in
     * their own squadron; null with none near.
     */
    static UUID target(AirshipLink.Craft c) {
        if (c.target != null && AirshipLink.crafts.containsKey(c.target)) {
            return c.target;
        }
        if (c.last == null) {
            return null;
        }
        UUID foe = null;
        double best = NEAREST * NEAREST;
        for (AirshipLink.Craft other : AirshipLink.crafts.values()) {
            if (other != c && other.last != null && (c.pilot == null || !c.pilot.equals(other.leader))
                    && other.last.distanceToSqr(c.last) < best) {
                best = other.last.distanceToSqr(c.last);
                foe = other.id;
            }
        }
        return foe;
    }

    /** The ship captain {@code c} has locked on, by its body or id; null with no lock or none known. */
    private static AirshipLink.Craft locked(AirshipLink.Craft c) {
        if (c.lockOn == null) {
            return null;
        }
        for (AirshipLink.Craft other : AirshipLink.crafts.values()) {
            if (other != c && (c.lockOn.equals(other.body) || c.lockOn.equals(other.id))) {
                return other;
            }
        }
        return null;
    }

    /** Where a pilot's ship is now, for anyone who needs it. */
    static Vec3 at(AirshipLink.Craft c) {
        return c.last;
    }
}
