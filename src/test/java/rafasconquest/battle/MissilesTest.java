package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissilesTest {
    private static final Random RANDOM = new Random(3);

    private static List<Missiles.Event> run(Missiles m, Map<Object, double[]> at, List<Missiles.Defence> defence, double seconds) {
        List<Missiles.Event> all = new ArrayList<>();
        for (double t = 0; t < seconds && !m.flying().isEmpty(); t += 0.05) {
            all.addAll(m.step(0.05, at::get, defence, (a, b) -> a.equals(b), RANDOM));
        }
        return all;
    }

    @Test
    void aHeatSeekerLeavesItsRailAndHitsAnUndefendedShip() {
        Missiles m = new Missiles();
        Map<Object, double[]> at = Map.of("us", new double[]{0, 200, 0}, "them", new double[]{300, 200, 0});
        m.launch(Missiles.Kind.HEAT, "us", "them", 0, 202, 0, 0, 0, 0);
        List<Missiles.Event> e = run(m, at, List.of(), 20);
        assertEquals(1, e.size());
        assertEquals("hit", e.get(0).what());
    }

    @Test
    void flaresWorkOnlyInTheirWindow() {
        Missiles m = new Missiles();
        Missiles.Missile far = m.launch(Missiles.Kind.HEAT, "us", "them", 0, 200, 0, 0, 0, 0);
        far.rail = 0;
        assertEquals(0, m.flares("them", new double[]{200, 200, 0}), "too soon: 200 off");
        Missiles.Missile near = m.launch(Missiles.Kind.HEAT, "us", "them", 150, 200, 0, 0, 0, 0);
        near.rail = 0;
        assertEquals(1, m.flares("them", new double[]{200, 200, 0}), "50 off: lured");
        assertTrue(near.decoyed);
        Missiles.Missile late = m.launch(Missiles.Kind.HEAT, "us", "them", 190, 200, 0, 0, 0, 0);
        late.rail = 0;
        assertEquals(0, m.flares("them", new double[]{200, 200, 0}), "too late: 10 off");
    }

    @Test
    void pointDefenceUsuallyStopsAMissileComingIn() {
        int stopped = 0;
        for (int i = 0; i < 40; i++) {
            Missiles m = new Missiles();
            Map<Object, double[]> at = Map.of("us", new double[]{0, 200, 0}, "them", new double[]{400, 200, 0});
            m.launch(Missiles.Kind.HEAT, "us", "them", 0, 202, 0, 0, 0, 0);
            List<Missiles.Event> e = run(m, at, List.of(new Missiles.Defence("them", 400, 200, 0, 4, 2)), 20);
            stopped += e.stream().anyMatch(x -> x.what().equals("shot down")) ? 1 : 0;
        }
        assertTrue(stopped > 25, stopped + " of 40");
    }

    @Test
    void anAntiAirMissilesShrapnelTakesAllNearItsMark() {
        Missiles m = new Missiles();
        Map<Object, double[]> at = Map.of("them", new double[]{0, 200, 0});
        Missiles.Missile a = m.launch(Missiles.Kind.HEAT, "foe", "them", 100, 200, 0, -20, 0, 0);
        a.rail = 0;
        Missiles.Missile b = m.launch(Missiles.Kind.HEAT, "foe", "them", 103, 201, 2, -20, 0, 0);
        b.rail = 0;
        Map<Object, double[]> where = new java.util.HashMap<>(at);
        Missiles.Missile aa = m.launch(Missiles.Kind.AA, "them", a, 0, 202, 0, 0, 0, 0);
        List<Missiles.Event> all = new ArrayList<>();
        for (double t = 0; t < 5 && m.flying().contains(aa); t += 0.05) {
            where.put(a, new double[]{a.x, a.y, a.z});
            all.addAll(m.step(0.05, where::get, List.of(), (x, y) -> x.equals(y), RANDOM));
        }
        assertTrue(all.stream().anyMatch(e -> e.what().equals("burst")));
        assertTrue(all.stream().filter(e -> e.what().equals("shot down")).count() >= 2, "both seekers in the cone");
    }

    /** Shrapnel takes the enemy's missile but not one of its own side's flying through the same burst. */
    @Test
    void shrapnelSparesItsOwnSidesMissiles() {
        Missiles m = new Missiles();
        Missiles.Missile foe = m.launch(Missiles.Kind.HEAT, "foe", "them", 100, 200, 0, -20, 0, 0);
        foe.rail = 0;
        Missiles.Missile ours = m.launch(Missiles.Kind.HEAT, "friend", "elsewhere", 103, 201, 2, -20, 0, 0);
        ours.rail = 0;
        Missiles.Missile aa = m.launch(Missiles.Kind.AA, "them", foe, 0, 202, 0, 0, 0, 0);
        Map<Object, double[]> where = new java.util.HashMap<>(Map.of("them", new double[]{0, 200, 0}, "elsewhere", new double[]{-900, 200, 0}));
        java.util.function.BiPredicate<Object, Object> sides = (x, y) -> x.equals(y) || Set.of(x, y).equals(Set.of("them", "friend"));
        List<Missiles.Event> all = new ArrayList<>();
        for (double t = 0; t < 5 && m.flying().contains(aa); t += 0.05) {
            where.put(foe, new double[]{foe.x, foe.y, foe.z});
            all.addAll(m.step(0.05, where::get, List.of(), sides, RANDOM));
        }
        assertTrue(all.stream().anyMatch(e -> e.what().equals("burst")));
        assertTrue(all.stream().noneMatch(e -> e.missile() == ours), "our own missile flew on through");
        assertTrue(m.flying().contains(ours));
    }
}
