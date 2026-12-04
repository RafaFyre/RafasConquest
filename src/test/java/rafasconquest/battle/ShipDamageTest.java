package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipDamageTest {
    @Test
    void aPlaceUnpacksAsPacked() {
        long p = ShipDamage.pack(-3, 12, -40);
        assertEquals(-3, ShipDamage.x(p));
        assertEquals(12, ShipDamage.y(p));
        assertEquals(-40, ShipDamage.z(p));
    }

    @Test
    void aHullClimbsItsStagesAndIsWreckedAtHalfItsToughness() {
        ShipDamage.Hull hull = new ShipDamage.Hull(1000);
        assertEquals(0, hull.stage());
        hull.hit(124);
        assertEquals(0, hull.stage());
        hull.hit(1); // 125 of the 500 that wreck it: a quarter of the way
        assertEquals(1, hull.stage());
        hull.hit(250);
        assertEquals(3, hull.stage());
        assertFalse(hull.wrecked());
        hull.hit(125);
        assertTrue(hull.wrecked());
        assertEquals(3, hull.stage());
        hull.hit(1e9);
        assertEquals(1000, hull.lost());
    }

    @Test
    void toughnessIsBlastResistanceKeptBetweenOneAndTwelve() {
        assertEquals(1, ShipDamage.toughness(0));
        assertEquals(6, ShipDamage.toughness(6));
        assertEquals(12, ShipDamage.toughness(1200));
    }
}
