package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipDamageTest {
    /** A 3 x 2 x 10 box of a hull, its helm at the stern's middle on deck. */
    private static ShipDamage oneShip() {
        List<Long> blocks = new ArrayList<>();
        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 1; y++) {
                for (int z = -5; z < 5; z++) {
                    blocks.add(ShipDamage.pack(x, y, z));
                }
            }
        }
        ShipDamage d = new ShipDamage();
        d.know(7, blocks, List.of(ShipDamage.pack(0, 1, -5)));
        return d;
    }

    @Test
    void packingKeepsNegativePlaces() {
        long p = ShipDamage.pack(-3, 12, -40);
        assertEquals(-3, ShipDamage.x(p));
        assertEquals(12, ShipDamage.y(p));
        assertEquals(-40, ShipDamage.z(p));
    }

    @Test
    void aShotCarvesTheBlocksNearItAndOnlyOnce() {
        ShipDamage d = oneShip();
        Set<Long> first = d.carve(7, 0, 1, 3, 1.1);
        assertTrue(first.contains(ShipDamage.pack(0, 0, 3)) && first.contains(ShipDamage.pack(0, 1, 3)));
        assertFalse(first.contains(ShipDamage.pack(0, 0, -3)));
        assertEquals(2, first.size());
        assertEquals(1, d.carve(7, 0, 1, 3, 1.1).size(), "a second shot on the same spot takes only the next block in");
        assertEquals(1, d.carve(7, 0, 0.5, 0, 0.2).size(), "a tight blast takes its one block");
        assertTrue(d.carve(7, 50, 0, 0, 1).isEmpty(), "a shot well off the hull takes nothing");
        assertTrue(d.carve(99, 0, 0, 0, 5).isEmpty(), "an unknown ship has nothing to carve");
    }

    @Test
    void halfItsBlocksOrItsBridgeWrecksAShip() {
        ShipDamage d = oneShip();
        assertFalse(d.wrecked(7));
        d.carve(7, 0, 1, -5, 0.6); // the helm
        assertTrue(d.wrecked(7), "its bridge gone");
        ShipDamage e = oneShip();
        for (int z = -4; z < 1; z++) { // 5 of 10 rows: 30 of 60 blocks
            e.gone(7, List.of(ShipDamage.pack(-1, 0, z), ShipDamage.pack(0, 0, z), ShipDamage.pack(1, 0, z),
                    ShipDamage.pack(-1, 1, z), ShipDamage.pack(0, 1, z), ShipDamage.pack(1, 1, z)));
        }
        assertTrue(e.wrecked(7), "half its blocks gone");
        assertEquals(30, e.goneOf(7).size());
        assertTrue(e.gone(7, List.of(ShipDamage.pack(9, 9, 9))).isEmpty(), "a block it never had");
    }
}
