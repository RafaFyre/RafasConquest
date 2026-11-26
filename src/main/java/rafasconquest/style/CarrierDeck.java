package rafasconquest.style;

import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * A carrier's flight deck (the user's, 2026-11-25: the large hull with a flat flight deck, fighters launched off it), in
 * a hull's frame: one flat layer just over the main deck across {@link #HALF_WIDTH} each side, the length of its full
 * beam, everything of the hull standing above the main deck there cleared away. Its fighters park in two columns,
 * three deep from amidships aft, leaving the bow clear as the run they take off along.
 */
public final class CarrierDeck {
    /** The deck's half width across, and its reach fore and aft of amidships (the large hull's full beam). */
    public static final int HALF_WIDTH = 12, REACH = 34;
    /** The deck's height in the hull's frame. */
    public static final int Y = ShipHulls.DECK + 1;
    /** Where each parked fighter's middle stands (x, z): front pair first, so they launch in that order. */
    public static final int[][] SLOTS = {{-6, 0}, {6, 0}, {-6, -14}, {6, -14}, {-6, -28}, {6, -28}};

    private CarrierDeck() {
    }

    /** {@code hull} with its flight deck laid: what stood above the main deck within it gone, the deck over it. */
    public static List<ShipHulls.Part> lay(List<ShipHulls.Part> hull) {
        List<ShipHulls.Part> out = new ArrayList<>();
        for (ShipHulls.Part p : hull) {
            if (p.y() <= ShipHulls.DECK || Math.abs(p.x()) > HALF_WIDTH || Math.abs(p.z()) > REACH) {
                out.add(p);
            }
        }
        var deck = Blocks.SMOOTH_STONE.defaultBlockState();
        var line = Blocks.YELLOW_CONCRETE.defaultBlockState();
        for (int x = -HALF_WIDTH; x <= HALF_WIDTH; x++) {
            for (int z = -REACH; z <= REACH; z++) {
                out.add(new ShipHulls.Part(x, Y, z, x == 0 && z > 7 && z % 4 < 2 ? line : deck)); // the bow run's centre line
            }
        }
        return out;
    }

    /** Each parked fighter's blocks, standing on the deck at its slot, in its side's dyes; as many as {@code count}. */
    public static List<List<ShipHulls.Part>> fighters(int count, DyeColor sail, DyeColor stripe) {
        List<ShipHulls.Part> one = FighterHull.of(sail, stripe);
        int lift = Y + 1 - one.stream().mapToInt(ShipHulls.Part::y).min().orElse(0); // its cores on the deck
        List<List<ShipHulls.Part>> out = new ArrayList<>();
        for (int i = 0; i < Math.min(count, SLOTS.length); i++) {
            List<ShipHulls.Part> f = new ArrayList<>();
            for (ShipHulls.Part p : one) {
                f.add(new ShipHulls.Part(p.x() + SLOTS[i][0], p.y() + lift, p.z() + SLOTS[i][1], p.state()));
            }
            out.add(f);
        }
        return out;
    }
}
