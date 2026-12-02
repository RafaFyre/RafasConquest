package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkyTest {
    private static Sky battle(long seed, int[] side0, int[] side1) {
        Sky sky = new Sky(seed, 0, 0);
        AirCard[] kinds = {AirCard.LARGE, AirCard.MEDIUM, AirCard.LIGHT, AirCard.FIGHTER};
        double y = Sky.altitude(64, false);
        for (int s = 0; s < 2; s++) {
            int[] counts = s == 0 ? side0 : side1;
            int row = 0;
            for (int k = 0; k < kinds.length; k++) {
                for (int c = 0; c < counts[k]; c++, row++) {
                    sky.add(s, kinds[k], s == 0 ? -400 : 400, y + (row % 5) * 4, (row / 5) * 20 - 100, s == 0 ? 1 : -1, 0);
                }
            }
        }
        sky.formUp();
        return sky;
    }

    private static Sky fought(Sky sky) {
        while (!sky.over() && sky.time() < 600) {
            sky.step(0.25);
        }
        return sky;
    }

    private static Sky levitite(long seed, int cruisers, int corvettes, int fighters, int foeCorvettes, int foeFighters) {
        Sky sky = new Sky(seed, 0, 0);
        double y = Sky.altitude(64, false);
        int row = 0;
        for (int c = 0; c < cruisers; c++, row++) {
            sky.add(0, AirCard.LEVITITE_CRUISER, -400, y, row * 30, 1, 0);
        }
        for (int c = 0; c < corvettes; c++, row++) {
            sky.add(0, AirCard.LEVITITE_LIGHTNING, -400, y, row * 30, 1, 0);
        }
        for (int c = 0; c < fighters; c++, row++) {
            sky.add(0, AirCard.FIGHTER, -420, y + 10, row * 6, 1, 0);
        }
        for (int c = 0; c < foeCorvettes; c++) {
            sky.add(1, AirCard.LEVITITE_LIGHTNING, 400, y, c * 30, -1, 0);
        }
        for (int c = 0; c < foeFighters; c++) {
            sky.add(1, AirCard.FIGHTER, 420, y + 10, c * 6, -1, 0);
        }
        sky.formUp();
        return sky;
    }

    @Test
    void fighterSquadronsTakeTurnsAtTheJobsAndAStrikeIsLedByItsBait() {
        Sky sky = levitite(1, 1, 0, 24, 1, 0); // four squadrons of six
        java.util.Set<Sky.Job> jobs = java.util.EnumSet.noneOf(Sky.Job.class);
        for (int i = 0; i < sky.size(); i++) {
            if (sky.card(i) == AirCard.FIGHTER) {
                jobs.add(sky.job(i));
            }
        }
        assertEquals(java.util.EnumSet.allOf(Sky.Job.class), jobs);
    }

    @Test
    void levititeShipsFireMissilesAndTheirAntiAirDownsFighters() {
        boolean launched = false;
        int fightersLost = 0;
        for (long seed = 1; seed <= 5; seed++) {
            Sky sky = levitite(seed, 1, 1, 0, 2, 12);
            for (double t = 0; t < 60 && !sky.over(); t += 0.25) {
                sky.step(0.25);
                launched |= !sky.missiles().isEmpty();
            }
            fightersLost += 12 - sky.alive(1, AirCard.FIGHTER);
        }
        assertTrue(fightersLost > 0, "anti-air and guns downed fighters");
        Sky duel = levitite(9, 1, 0, 0, 1, 0);
        for (double t = 0; t < 120 && !duel.over(); t += 0.25) {
            duel.step(0.25);
            launched |= !duel.missiles().isEmpty();
        }
        assertTrue(launched, "a levitite ship fired a missile");
    }

    @Test
    void airBattlesStartTwoHundredAboveTheGround() {
        assertEquals(270, Sky.altitude(70, false), 1e-9);
    }

    @Test
    void theBiggerFleetHoldsTheSky() {
        int wins = 0;
        for (long seed = 1; seed <= 10; seed++) {
            Sky sky = fought(battle(seed, new int[]{3, 5, 7, 24}, new int[]{1, 3, 3, 4}));
            assertTrue(sky.over(), "still fighting at " + sky.time() + " s");
            if (sky.fighting(0) > 0) {
                wins++;
            }
        }
        assertTrue(wins >= 9, "the big fleet won only " + wins + " of 10");
    }

    @Test
    void fightersRunDownALoneAirship() {
        Sky sky = fought(battle(3, new int[]{0, 0, 0, 12}, new int[]{0, 0, 1, 0}));
        assertEquals(0, sky.fighting(1), "the airship is down or fled");
        assertTrue(sky.alive(0, AirCard.FIGHTER) > 0, "the fighters are still up");
    }

    @Test
    void anOutmatchedSideFleesAndLives() {
        int escaped = 0;
        for (long seed = 1; seed <= 10; seed++) {
            Sky sky = fought(battle(seed, new int[]{3, 5, 7, 24}, new int[]{0, 0, 3, 0}));
            assertEquals(0, sky.fighting(1), "it fled or fell");
            escaped += sky.alive(1, AirCard.LIGHT);
        }
        assertTrue(escaped > 0, "none of 30 outmatched airships got away");
    }

    @Test
    void twoThousandCraftStepInTimeForATick() {
        Sky sky = battle(9, new int[]{40, 120, 240, 600}, new int[]{40, 120, 240, 600});
        assertEquals(2000, sky.size());
        for (int i = 0; i < 40; i++) {
            sky.step(0.05); // warm up, and the first brains
        }
        long start = System.nanoTime();
        int steps = 200;
        for (int i = 0; i < steps; i++) {
            sky.step(0.05);
        }
        double ms = (System.nanoTime() - start) / 1e6 / steps;
        System.out.println("Sky: 2,000 craft, " + ms + " ms a step");
        assertTrue(ms < 2, "2,000 craft took " + ms + " ms a step");
    }

    @Test
    void aWingOverABattleCirclesIt() {
        Sky sky = new Sky(3, 0, 0);
        for (int i = 0; i < 6; i++) {
            sky.add(0, i < 3 ? AirCard.MEDIUM : AirCard.BOMBER, -400, 290 + i * 6, i * 25, 1, 0);
        }
        for (int t = 0; t < 20 * 90; t++) {
            sky.orbit(0, 0, 300, 0.05);
        }
        for (int i = 0; i < sky.size(); i++) {
            double r = Math.hypot(sky.x(i), sky.z(i));
            assertTrue(r >= Sky.ORBIT - 1 && r <= Sky.ORBIT + Sky.ORBIT_SPREAD + 1, "on its ring: " + r);
            assertTrue(sky.y(i) >= 299 && sky.y(i) <= 300 + 4 * 8 + 1, "at its height: " + sky.y(i));
            assertTrue(Math.hypot(sky.vx(i), sky.vz(i)) > 0.5, "still flying round");
        }
        sky.down(0);
        assertTrue(!sky.inFight(0), "shot down");
    }
}
