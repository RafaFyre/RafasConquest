package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissileCellsTest {
    /** A missile boat's light hull (51 long, a gunboat's two turrets) has its 20 cells as a 4x5 block amidships. */
    @Test
    void aMissileBoatsTwentyFillFourByFive() {
        AirGuns.Turreted t = AirGuns.turreted(51, 15, 2);
        List<int[]> cells = MissileCells.of(51, t.turrets(), t.guns()).subList(0, 20);
        Set<Integer> xs = new HashSet<>(), zs = new HashSet<>();
        cells.forEach(c -> {
            xs.add(c[0]);
            zs.add(c[1]);
        });
        assertEquals(Set.of(-3, -1, 1, 3), xs);
        assertEquals(Set.of(-4, -2, 0, 2, 4), zs);
    }

    /** No cell stands on a turret's floor: the cruiser's amidships turret pushes them fore and aft. */
    @Test
    void cellsKeepOffTurrets() {
        AirGuns.Turreted t = AirGuns.turreted(93, 27, 5);
        for (int[] c : MissileCells.of(93, t.turrets(), t.guns())) {
            for (AirGuns.Turret turret : t.turrets()) {
                assertTrue(Math.abs(c[0]) > turret.halfWidth() + 1 || Math.abs(c[1] - turret.z()) > AirGuns.Turret.DEPTH + 1,
                        "cell " + c[0] + "," + c[1] + " on the turret at " + turret.z());
            }
        }
    }

    /** A climbing missile flies straight up, speeding, and only then turns for its target. */
    @Test
    void aClimbingMissileGoesStraightUpFirst() {
        Missiles m = new Missiles();
        Missiles.Missile a = m.launch(Missiles.Kind.HEAT, "us", "them", 0, 100, 0, 0, 12, 0);
        a.rail = 0;
        a.climb = 0.6;
        java.util.Map<Object, double[]> at = java.util.Map.of("them", new double[]{500, 100, 0});
        for (int i = 0; i < 10; i++) { // half a second
            m.step(0.05, at::get, List.of(), Object::equals, new java.util.Random(1));
        }
        assertEquals(0, a.x, 1e-9, "no drift toward the target yet");
        assertTrue(a.y > 100 && a.vy > 12, "climbing, faster");
        for (int i = 0; i < 20; i++) {
            m.step(0.05, at::get, List.of(), Object::equals, new java.util.Random(1));
        }
        assertTrue(a.vx > 0, "turned toward the target after its climb");
    }
}
