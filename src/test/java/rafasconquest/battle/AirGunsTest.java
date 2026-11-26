package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirGunsTest {
    @Test
    void aBroadsideHasAGunEveryFourBlocksDownBothSides() {
        List<AirGuns.Gun> large = AirGuns.broadside(31, 9).stream().filter(AirGuns.Gun::big).toList();
        assertEquals(12, large.size(), "6 a side over the large hull's full beam");
        List<AirGuns.Gun> medium = AirGuns.broadside(23, 7).stream().filter(AirGuns.Gun::big).toList();
        assertEquals(10, medium.size(), "5 a side over the medium hull's");
        for (AirGuns.Gun g : large) {
            assertTrue(g.big() && g.facing() == AirGuns.Facing.OUT && Math.abs(g.x()) == 4, "on the rail, firing out: " + g);
            assertEquals(0, Math.floorMod(g.z() - large.get(0).z(), AirGuns.BROADSIDE_GAP), "four apart: " + g);
        }
    }

    @Test
    void theBroadsideCardsTakeTheirGunsFromTheirHulls() {
        assertEquals(36, AirGuns.of(AirCard.LARGE_BROADSIDE).stream().filter(AirGuns.Gun::big).count());
        assertEquals(26, AirGuns.of(AirCard.MEDIUM_BROADSIDE).stream().filter(AirGuns.Gun::big).count());
    }

    @Test
    void aBroadsideRaisedDeckHasAnAutocannonBetweenEachPairOfBigCannons() {
        List<AirGuns.Gun> guns = AirGuns.broadside(93, 27);
        List<AirGuns.Gun> big = guns.stream().filter(AirGuns.Gun::big).toList();
        List<AirGuns.Gun> auto = guns.stream().filter(g -> !g.big()).toList();
        assertEquals(big.size() - 2, auto.size(), "one fewer a side than the Big Cannons, between them");
        for (AirGuns.Gun a : auto) {
            assertTrue(a.up() == AirGuns.RAISED && Math.abs(a.x()) == 13 - AirGuns.INBOARD && a.facing() == AirGuns.Facing.OUT, "on the raised deck, inboard: " + a);
            assertTrue(big.stream().anyMatch(b -> b.z() == a.z() - 2) && big.stream().anyMatch(b -> b.z() == a.z() + 2), "not between two Big Cannons: " + a);
        }
    }

    @Test
    void aNationsStyleNamesEachSizesCard() {
        assertEquals("large_turreted", AirGuns.styled("large_airship", "turreted"));
        assertEquals("medium_broadside", AirGuns.styled("medium_turreted", "broadside"));
        assertEquals("light_broadside", AirGuns.styled("light_airship", "broadside"));
        List<AirGuns.Gun> light = AirGuns.broadside(51, 15, true);
        assertTrue(light.size() >= 8 && light.stream().noneMatch(AirGuns.Gun::big)
                && light.stream().allMatch(g -> Math.abs(g.x()) == 7 && g.up() == 0), "light: autocannons down both rails, on the deck");
        assertEquals("large_airship", AirGuns.styled("large_broadside", "classic"));
        for (String id : List.of("large_turreted", "medium_turreted", "light_turreted", "large_broadside", "medium_broadside", "light_broadside")) {
            assertTrue(AirCard.byId(id) != null && rafasconquest.core.SeaLanes.Size.byId(id) != null, "card and hull for " + id);
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < 64; i++) {
            seen.add(AirGuns.styleOf(java.util.UUID.nameUUIDFromBytes(new byte[]{(byte) i})));
        }
        assertEquals(java.util.Set.of("broadside", "turreted"), seen, "nations fly both styles");
    }

    @Test
    void turretedShipsCarryTheirTurretsDownTheCentreline() {
        AirGuns.Turreted large = AirGuns.turreted(93, 27, 5), medium = AirGuns.turreted(69, 21, 3), light = AirGuns.turreted(51, 15, 2);
        assertEquals(5, large.turrets().size());
        assertEquals(3, medium.turrets().size());
        assertEquals(2, light.turrets().size());
        assertTrue(light.turrets().stream().allMatch(AirGuns.Turret::auto) && light.guns().isEmpty(), "a gunboat: two autocannon turrets, nothing else");
        for (AirGuns.Turreted t : List.of(large, medium)) {
            assertTrue(t.turrets().stream().noneMatch(AirGuns.Turret::auto), "Big Cannon turrets");
            assertTrue(!t.guns().isEmpty() && t.guns().stream().allMatch(g -> !g.big() && g.up() == AirGuns.RAISED), "raised autocannon sections");
            // No two turrets, nor a turret and a raised section, overlap.
            List<AirGuns.Turret> ts = t.turrets();
            for (int i = 0; i < ts.size(); i++) {
                for (int j = i + 1; j < ts.size(); j++) {
                    assertTrue(Math.abs(ts.get(i).z() - ts.get(j).z()) > 2 * AirGuns.Turret.DEPTH, "turrets overlap: " + ts.get(i) + " " + ts.get(j));
                }
                for (AirGuns.Gun g : t.guns()) {
                    assertTrue(Math.abs(ts.get(i).z() - g.z()) > AirGuns.Turret.DEPTH + AirGuns.BROADSIDE_GAP / 2, "a section on a turret: " + g);
                }
            }
            assertTrue(ts.stream().anyMatch(x -> x.facing() == AirGuns.Facing.AFT) && ts.stream().anyMatch(x -> x.raise() > 0), "aft and superfiring turrets");
        }
    }

    /** Every airship sails crew enough for every gun post of whichever style it is flown in; the mix counts whole ships. */
    @Test
    void anAirshipIsCrewedForEveryGunOfItsStyle() {
        for (BattlePlan.Arm arm : new BattlePlan.Arm[]{BattlePlan.Arm.LARGE_AIRSHIP, BattlePlan.Arm.MEDIUM_AIRSHIP, BattlePlan.Arm.LIGHT_AIRSHIP}) {
            int crew = BattlePlan.platoonBlocks(arm) * BattlePlan.SOLDIERS_PER_FORMATION;
            for (String style : List.of("classic", "broadside", "turreted")) {
                rafasconquest.core.SeaLanes.Size s = rafasconquest.core.SeaLanes.Size.byId(AirGuns.styled(arm.ship().id, style));
                assertTrue(s.posts.size() > 0 && crew >= s.posts.size(), arm + " " + style + ": " + crew + " for " + s.posts.size() + " posts");
            }
        }
        int[] mix = BattlePlan.airMix(6);
        assertEquals(BattlePlan.platoonBlocks(BattlePlan.Arm.LARGE_AIRSHIP), mix[BattlePlan.Arm.LARGE_AIRSHIP.ordinal()], "one large airship");
    }
}
