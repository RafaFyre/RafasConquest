package rafasconquest.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import rafasconquest.style.ShipHulls;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A far craft's sprite as its own hull seen side on (a Levitite ship's iron sides, its nation's band, its levitite keel,
 * its turrets and deck): each block of the side view coloured as a map colours it (the outermost block of each cell,
 * starboard side), at the hull's true size, bow to the sprite's right, so it matches the block hull it stands in for
 * and the thrusters burning on it ({@link Thrusters#far}). One per hull, by identity: hulls are kept, and drawn often.
 */
final class HullSprite {
    private static final Map<List<ShipHulls.Part>, HullSprite> MADE = new IdentityHashMap<>();
    private final List<ShipHulls.Part> parts;
    private final int bottom;

    private HullSprite(List<ShipHulls.Part> parts, int bottom) {
        this.parts = parts;
        this.bottom = bottom;
    }

    /** The sprite of hull {@code parts} (blocks centred on their x and z), its part height {@code bottom} at the sprite's foot. */
    /** Lets go of the sprite made of {@code parts}: a damaged ship's old shape. */
    static void forget(List<ShipHulls.Part> parts) {
        MADE.remove(parts);
    }

    static HullSprite of(List<ShipHulls.Part> parts, int bottom) {
        return MADE.computeIfAbsent(parts, p -> new HullSprite(p, bottom));
    }

    /**
     * Its rectangles: each row's runs of one colour, bow (+z) to the right; a build longer along x than z (a player's,
     * any way round) is seen from its +z side instead, so a sprite always shows a ship's long side.
     */
    int[] model() {
        int loX = Integer.MAX_VALUE, hiX = Integer.MIN_VALUE, loZ = Integer.MAX_VALUE, hiZ = Integer.MIN_VALUE;
        for (ShipHulls.Part p : parts) {
            loX = Math.min(loX, p.x());
            hiX = Math.max(hiX, p.x());
            loZ = Math.min(loZ, p.z());
            hiZ = Math.max(hiZ, p.z());
        }
        boolean alongX = hiX - loX > hiZ - loZ;
        Map<Long, int[]> side = new HashMap<>(); // (y, along) -> {across, colour} of the outermost coloured block there
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (ShipHulls.Part p : parts) {
            int colour = p.state().getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
            if (colour == 0) {
                continue; // see-through: glass, air, a block with no map colour
            }
            int along = alongX ? p.x() : p.z(), across = alongX ? p.z() : p.x();
            long cell = (long) p.y() << 32 | along & 0xFFFFFFFFL;
            int[] was = side.get(cell);
            if (was == null || across > was[0]) {
                side.put(cell, new int[]{across, colour});
            }
            minY = Math.min(minY, p.y());
            maxY = Math.max(maxY, p.y());
            minZ = Math.min(minZ, along); // minZ..maxZ: its run along its length
            maxZ = Math.max(maxZ, along);
        }
        FigureBatches.Corners f = new FigureBatches.Corners();
        for (int y = minY; y <= maxY; y++) {
            int runFrom = 0, runColour = -1;
            for (int z = minZ; z <= maxZ + 1; z++) {
                int[] c = z <= maxZ ? side.get((long) y << 32 | z & 0xFFFFFFFFL) : null;
                int colour = c == null ? -1 : c[1];
                if (colour != runColour) {
                    if (runColour >= 0) { // blocks runFrom..z-1, each a block wide about its z
                        f.rect((runFrom + z - 1) / 2F, y - bottom, z - runFrom, 1, runColour);
                    }
                    runFrom = z;
                    runColour = colour;
                }
            }
        }
        return f.model();
    }
}
