package rafasconquest.bridge;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarBodiesTest {
    private static final FarBodies.Box BOX = new FarBodies.Box(0, 0, 0, 9, 4, 19);

    @Test
    void readsANewBodyFirstThenAChangedBoxThenAnOldShapeAndNeverAHugeOne() {
        FarBodies.Shape s = new FarBodies.Shape(1, new short[0], new int[0], BOX, 1000);
        assertEquals(3, FarBodies.due(null, BOX, 1000), "never read");
        assertEquals(2, FarBodies.due(s, new FarBodies.Box(0, 0, 0, 10, 4, 19), 1001), "built on: its box grew");
        assertEquals(0, FarBodies.due(s, BOX, 1000 + FarBodies.RECAPTURE - 1));
        assertEquals(1, FarBodies.due(s, BOX, 1000 + FarBodies.RECAPTURE), "its time come round");
        assertEquals(0, FarBodies.due(null, new FarBodies.Box(0, 0, 0, 1999, 9, 999), 0), "20M blocks: too big to read");
    }

    /** A solid w × h × d box of one block, each opaque. */
    private static int[] box(int w, int h, int d, int id) {
        int[] ids = new int[w * h * d];
        Arrays.fill(ids, id);
        return ids;
    }

    private static boolean[] opaque(int[] ids) {
        boolean[] o = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) {
            o[i] = ids[i] >= 0;
        }
        return o;
    }

    @Test
    void keepsOnlyTheBlocksThatCanBeSeenLaidAboutItsMiddleColumn() {
        int[] ids = box(3, 3, 4, 7);
        FarBodies.Shape s = FarBodies.shape(3, 3, 4, ids, opaque(ids), FarBodies.middle(0, 2), FarBodies.middle(0, 3), BOX, 0);
        assertEquals(3 * 3 * 4 - 2, s.states().length, "the two blocks walled in on every side are left out");
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, minY = Integer.MAX_VALUE;
        for (int i = 0; i < s.states().length; i++) {
            minX = Math.min(minX, s.xyz()[i * 3]);
            maxX = Math.max(maxX, s.xyz()[i * 3]);
            minY = Math.min(minY, s.xyz()[i * 3 + 1]);
            minZ = Math.min(minZ, s.xyz()[i * 3 + 2]);
            maxZ = Math.max(maxZ, s.xyz()[i * 3 + 2]);
        }
        assertEquals(-1, minX);
        assertEquals(1, maxX, "odd width: centred");
        assertEquals(-2, minZ);
        assertEquals(1, maxZ, "even length: its middle column the one past halfway");
        assertEquals(0, minY, "y off its foot");
    }

    @Test
    void aChangedBlockChangesItsHashAndEmptyHasNoShape() {
        int[] ids = box(2, 2, 2, 5);
        long before = FarBodies.shape(2, 2, 2, ids, opaque(ids), 1, 1, BOX, 0).hash();
        ids[3] = 6;
        assertNotEquals(before, FarBodies.shape(2, 2, 2, ids, opaque(ids), 1, 1, BOX, 0).hash());
        int[] none = box(2, 2, 2, -1);
        assertNull(FarBodies.shape(2, 2, 2, none, opaque(none), 1, 1, BOX, 0));
    }

    @Test
    void ourBodiesAreToldByTheirTag() {
        CompoundTag battle = new CompoundTag();
        battle.putString("rafasconquest:battle_ship", "a");
        CompoundTag horn = new CompoundTag();
        horn.putString("RafasConquestWarHorn", "b");
        CompoundTag players = new CompoundTag();
        players.putString("someothermod:thing", "c");
        assertTrue(FarBodies.ours(battle));
        assertTrue(FarBodies.ours(horn));
        assertFalse(FarBodies.ours(players));
        assertFalse(FarBodies.ours(null));
    }
}
