package rafasconquest.battle;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a levitite ship's Light Missiles stand on its deck (the user's, 2026-11-25): upright in vertical cells, two
 * blocks apart on a grid four across, filled outward from amidships, clear of its turrets' floors and its deck guns.
 * A missile boat's 20 fill a 4x5 block of them. In a hull's frame: x across, z along (+ toward the bow).
 */
public final class MissileCells {
    /** The cells' places across the deck, and the gap between rows. */
    static final int[] ACROSS = {-3, -1, 1, 3};
    static final int GAP = 2;

    private MissileCells() {
    }

    /**
     * Every free cell on a hull {@code length} long, nearest amidships first (row by row), each {x, z}; the caller takes
     * as many as the card carries and may skip any its hull's own blocks fill.
     */
    public static List<int[]> of(int length, List<AirGuns.Turret> turrets, List<AirGuns.Gun> guns) {
        List<int[]> cells = new ArrayList<>();
        int reach = length / 2 - length / 4; // within the full beam (as AirGuns.turreted reckons it)
        for (int row = 0; row * GAP <= reach; row++) {
            for (int z : row == 0 ? new int[]{0} : new int[]{-row * GAP, row * GAP}) {
                for (int x : ACROSS) {
                    if (free(x, z, turrets, guns)) {
                        cells.add(new int[]{x, z});
                    }
                }
            }
        }
        return cells;
    }

    private static boolean free(int x, int z, List<AirGuns.Turret> turrets, List<AirGuns.Gun> guns) {
        for (AirGuns.Turret t : turrets) {
            if (Math.abs(x) <= t.halfWidth() + 1 && Math.abs(z - t.z()) <= AirGuns.Turret.DEPTH + 1) {
                return false;
            }
        }
        for (AirGuns.Gun g : guns) {
            if (Math.abs(x - g.x()) <= 1 && Math.abs(z - g.z()) <= 1) {
                return false;
            }
        }
        return true;
    }
}
