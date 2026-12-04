package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CratersTest {
    /** A block: x, y, z, and 1 once scorched. */
    private static final Craters.Place<int[]> AT = new Craters.Place<>() {
        public int x(int[] p) {
            return p[0];
        }

        public int y(int[] p) {
            return p[1];
        }

        public int z(int[] p) {
            return p[2];
        }
    };

    private static List<int[]> hull() {
        List<int[]> parts = new ArrayList<>();
        for (int x = -3; x <= 3; x++) {
            for (int y = 0; y < 6; y++) {
                for (int z = -20; z <= 20; z++) {
                    parts.add(new int[]{x, y, z, 0});
                }
            }
        }
        return parts;
    }

    private static List<int[]> at(List<int[]> parts, int stage) {
        return Craters.cratered(parts, stage, AT, p -> new int[]{p[0], p[1], p[2], 1}).parts();
    }

    @Test
    void aHullLeansTowardItsHolesMoreAsItGetsWorse() {
        java.util.List<double[]> portHoles = java.util.List.of(new double[]{3, 2, 5, 2}, new double[]{3, 3, -4, 2});
        assertEquals(0, Craters.lean(portHoles, 0)[0]);
        assertTrue(Craters.lean(portHoles, 1)[0] < 0, "not down on its holed side");
        assertTrue(Craters.lean(portHoles, 3)[0] < Craters.lean(portHoles, 1)[0]);
    }

    @Test
    void aLostHullBreaksNearItsMiddleTheSameEveryTime() {
        int cut = Craters.cut(hull(), AT); // z -20..20: 41 long
        assertTrue(Math.abs(cut) <= 7, "cut at " + cut);
        assertEquals(cut, Craters.cut(hull(), AT));
    }

    @Test
    void itsCratersComeBiggestFirst() {
        java.util.List<double[]> craters = Craters.cratered(hull(), 3, AT, p -> p).craters();
        assertTrue(!craters.isEmpty());
        for (int i = 1; i < craters.size(); i++) {
            assertTrue(craters.get(i - 1)[3] >= craters.get(i)[3]);
        }
    }

    private static Set<Long> cells(List<int[]> parts) {
        Set<Long> out = new HashSet<>();
        parts.forEach(p -> out.add(ShipDamage.pack(p[0], p[1], p[2])));
        return out;
    }

    @Test
    void aWholeHullIsItself() {
        List<int[]> parts = hull();
        assertSame(parts, at(parts, 0));
    }

    @Test
    void eachStageBlowsOutMoreAndKeepsTheLastOnesHoles() {
        List<int[]> parts = hull();
        Set<Long> last = cells(parts);
        for (int stage = 1; stage <= 3; stage++) {
            List<int[]> damaged = at(parts, stage);
            Set<Long> now = cells(damaged);
            assertTrue(last.containsAll(now), "stage " + stage + " closed a hole");
            assertTrue(parts.size() - damaged.size() >= Craters.GONE[stage] * parts.size(), "stage " + stage + " blew out too little");
            last = now;
        }
        assertTrue(at(parts, 3).stream().anyMatch(p -> p[3] == 1), "no rim scorched");
    }

    @Test
    void everyClientBakesTheSameCraters() {
        assertEquals(cells(at(hull(), 2)), cells(at(hull(), 2)));
    }
}
