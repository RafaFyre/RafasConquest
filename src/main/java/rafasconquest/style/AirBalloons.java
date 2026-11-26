package rafasconquest.style;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An airship's balloon, in its hull's frame (x across, y up from the keel, z to the bow), as {@link ShipHulls} builds its
 * hull: a hollow wool envelope, a band of the stripe dye round its middle, in one of two styles (the user's, 2026-11-25).
 * <ul>
 *   <li>Hanging: the ship hangs {@link #GAP} blocks under it on chains from its side rails, one every {@link #CHAIN_EVERY}
 *   blocks from the corners of its full beam;</li>
 *   <li>Riding: the ship sits on it, the envelope straight under the keel.</li>
 * </ul>
 */
public final class AirBalloons {
    /** Empty blocks between the deck and a hanging balloon, and between its chains along each side. */
    public static final int GAP = 9, CHAIN_EVERY = 6;
    /**
     * The envelope's height, how much shorter than the hull it is, and how much wider each side. shortcut: the user
     * gave no size; these are guesses to tune.
     */
    public static final int HEIGHT = 7, SHORTER = 2, WIDER = 1;

    /** LEVITITE: no balloon; levitite cores down the keel (a Levitite Age gunship). */
    public enum Style { HANGING, RIDING, LEVITITE }

    private AirBalloons() {
    }

    /** "riding" is {@link Style#RIDING}, "levitite" {@link Style#LEVITITE}; anything else hangs. */
    public static Style style(String name) {
        return "riding".equalsIgnoreCase(name) ? Style.RIDING : "levitite".equalsIgnoreCase(name) ? Style.LEVITITE : Style.HANGING;
    }

    /**
     * A levitite gunship's cores: a strip three wide under its keel, most of its length. Aeronautics' levitite where it
     * is installed (it lifts a Sable body itself), else amethyst as a stand-in.
     */
    static List<ShipHulls.Part> keel(int length) {
        BlockState core = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("aeronautics", "levitite"))
                .map(net.minecraft.world.level.block.Block::defaultBlockState).orElse(Blocks.AMETHYST_BLOCK.defaultBlockState());
        int l = Math.max(1, (length - SHORTER) / 2);
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (int z = -l; z <= l; z++) {
            for (int x = -1; x <= 1; x++) {
                parts.add(new ShipHulls.Part(x, -1, z, core));
            }
        }
        return parts;
    }

    /**
     * A nation's style, the same for all its airships so its fleet is told from its foe's (the user's, 2026-11-25):
     * Hanging or Topped (riding, the ship on top). Fixed by the nation, half of them each. Null nation: hanging.
     * shortcut: by the nation's id, not chosen; a culture's or the ruler's choice if wanted.
     */
    public static Style of(@org.jetbrains.annotations.Nullable java.util.UUID nation) {
        return nation != null && (nation.hashCode() & 1) == 1 ? Style.RIDING : Style.HANGING;
    }

    /** How far below the keel a balloon reaches (blocks): a riding one's height; a hanging one, none. */
    public static int below(Style style) {
        return style == Style.RIDING ? HEIGHT : style == Style.LEVITITE ? 1 : 0;
    }

    /**
     * The balloon for a made hull {@code length} by {@code width} in {@code style}: its envelope in {@code base} with a
     * band of {@code band}, and a hanging one's chains. {@code gunsAt}: each gun's (x, z) on its rail, as {@link
     * BlockPos#asLong} of (x, 0, z), where no chain may stand within a block of it (its barrel swings there).
     */
    public static List<ShipHulls.Part> of(Style style, int length, int width, BlockState base, BlockState band, Set<Long> gunsAt) {
        if (style == Style.LEVITITE) {
            return keel(length);
        }
        int bottom = style == Style.RIDING ? -HEIGHT : ShipHulls.DECK + 1 + GAP;
        List<ShipHulls.Part> parts = envelope(length, width, bottom, base, band);
        if (style == Style.HANGING) {
            parts.addAll(chains(length, width, parts, gunsAt));
        }
        return parts;
    }

    /** A hollow ellipsoid envelope, its bottom at {@code bottom}: only the blocks with open air beside them. */
    static List<ShipHulls.Part> envelope(int length, int width, int bottom, BlockState base, BlockState band) {
        int l = Math.max(1, (length - SHORTER) / 2), a = width / 2 + WIDER, c = HEIGHT / 2;
        Set<Long> in = new HashSet<>();
        for (int x = -a; x <= a; x++) {
            for (int y = -c; y <= c; y++) {
                for (int z = -l; z <= l; z++) {
                    if (inside(x, y, z, a, c, l)) {
                        in.add(BlockPos.asLong(x, y, z));
                    }
                }
            }
        }
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (long p : in) {
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            boolean skin = false;
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                skin |= !in.contains(BlockPos.asLong(x + d[0], y + d[1], z + d[2]));
            }
            if (skin) {
                parts.add(new ShipHulls.Part(x, bottom + c + y, z, y == 0 ? band : base));
            }
        }
        return parts;
    }

    private static boolean inside(int x, int y, int z, int a, int c, int l) {
        double ax = x / (a + 0.5), cy = y / (c + 0.5), lz = z / (l + 0.5);
        return ax * ax + cy * cy + lz * lz <= 1;
    }

    /**
     * Chains from each side rail up to the envelope: from the corners of the full beam, one every {@link #CHAIN_EVERY}
     * blocks, and one at the far corner; one that would stand by a gun moves to the gap after it.
     */
    static List<ShipHulls.Part> chains(int length, int width, List<ShipHulls.Part> envelope, Set<Long> gunsAt) {
        int half = length / 2, beam = width / 2, quarter = Math.max(1, half / 2);
        List<Integer> full = new ArrayList<>();
        for (int z = -half; z <= half; z++) {
            if (Math.min(beam, (half - Math.abs(z)) * 2 * beam / quarter) >= beam) {
                full.add(z);
            }
        }
        if (full.isEmpty()) {
            return List.of();
        }
        int first = full.get(0), last = full.get(full.size() - 1);
        Set<Integer> zs = new java.util.TreeSet<>();
        for (int z = first; z <= last; z += CHAIN_EVERY) {
            zs.add(z);
        }
        zs.add(last);
        // The envelope's lowest block over each column, where a chain ends.
        Map<Long, Integer> lowest = new HashMap<>();
        for (ShipHulls.Part p : envelope) {
            lowest.merge(BlockPos.asLong(p.x(), 0, p.z()), p.y(), Math::min);
        }
        BlockState chain = Blocks.CHAIN.defaultBlockState();
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (int x : new int[]{-beam, beam}) {
            for (int z0 : zs) {
                int z = z0;
                for (int step = 0; step < 3 && nearGun(gunsAt, x, z); step++) {
                    z = z + 2 <= last ? z + 2 : z - 2; // into the gap between two guns
                }
                Integer top = lowest.get(BlockPos.asLong(x, 0, z));
                if (top == null || nearGun(gunsAt, x, z)) {
                    continue;
                }
                for (int y = ShipHulls.DECK + 2; y < top; y++) { // from on top of the rail
                    parts.add(new ShipHulls.Part(x, y, z, chain));
                }
            }
        }
        return parts;
    }

    private static boolean nearGun(Set<Long> gunsAt, int x, int z) {
        for (int dz = -1; dz <= 1; dz++) {
            if (gunsAt.contains(BlockPos.asLong(x, 0, z + dz))) {
                return true;
            }
        }
        return false;
    }
}
