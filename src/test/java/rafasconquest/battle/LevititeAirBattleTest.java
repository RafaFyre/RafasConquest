package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevititeAirBattleTest {
    /** In the Levitite Age an air battle's airships are levitite ones, by size. */
    @Test
    void airshipsRestyleAsLevititeShips() {
        assertEquals("levitite_cruiser", AirGuns.styled("large_airship", "levitite"));
        assertEquals("levitite_karvel", AirGuns.styled("medium_broadside", "levitite"));
        assertEquals("levitite_lightning", AirGuns.styled("light_turreted", "levitite"));
        assertEquals("levitite_karvel", AirGuns.styled("medium_broadside", "levitite", 0));
        assertEquals("levitite_borey", AirGuns.styled("medium_broadside", "levitite", 1));
        assertEquals("levitite_tolstyak", AirGuns.styled("medium_broadside", "levitite", 2));
        assertEquals("levitite_karvel", AirGuns.styled("medium_broadside", "levitite", 3));
        assertEquals("levitite_lightning", AirGuns.styled("light_turreted", "levitite", 1));
        // gun classes (2026-11-30): hand-built ships so far are class 1, the Tolstyak's heavies class 2
        assertEquals(2, AirCard.byId("levitite_tolstyak").heavyClass);
        assertEquals(1, AirCard.byId("levitite_karvel").heavyClass);
        assertEquals(1, AirCard.byId("levitite_borey").autoClass);
    }

    /** Levitite cards are built from their own ship cards, not the airships', and keep their size class's turrets. */
    @Test
    void levititeCardsHaveTheirOwnHulls() {
        for (String id : new String[]{"levitite_cruiser", "levitite_karvel", "levitite_lightning", "levitite_missile_boat", "levitite_carrier"}) {
            assertEquals(id, AirCard.byId(id).hull, id);
        }
        // The cruiser is the hand-built Anterres (2026-12-01): its turrets are its own markers, none laid out.
        assertTrue(rafasconquest.style.ShipHulls.handBuilt("levitite_cruiser"));
        assertEquals(0, AirGuns.turrets(AirCard.byId("levitite_cruiser")).size());
        assertTrue(rafasconquest.style.ShipHulls.turrets(rafasconquest.core.SeaLanes.Size.byId("levitite_cruiser")).size() > 0);
        // The Karvel V1 is hand-built (2026-11-29): its nine turrets are its own markers too.
        assertTrue(rafasconquest.style.ShipHulls.handBuilt("levitite_karvel"));
        assertEquals(0, AirGuns.turrets(AirCard.byId("levitite_karvel")).size());
        // The corvette is the hand-built Lightning (2026-11-27): its two turrets are its builder's Turret Markers, none laid out.
        AirCard corvette = AirCard.byId("levitite_lightning");
        assertTrue(rafasconquest.style.ShipHulls.handBuilt(corvette.hull));
        assertEquals(0, AirGuns.turrets(corvette).size());
        assertEquals(2, rafasconquest.style.ShipHulls.turrets(rafasconquest.core.SeaLanes.Size.byId(corvette.hull)).size());
        // Each hand-built turret is worked from a Weapons Console near its helm (2026-12-02).
        for (String id : new String[]{"levitite_lightning", "levitite_karvel", "levitite_borey", "levitite_tolstyak", "levitite_cruiser"}) {
            rafasconquest.core.SeaLanes.Size size = rafasconquest.core.SeaLanes.Size.byId(id);
            assertEquals(rafasconquest.style.ShipHulls.turrets(size).size(), rafasconquest.style.ShipHulls.consoles(size).size(), id);
        }
    }

    /** Light ships, whose guns go for missiles first: light airships and corvettes, never a missile boat on a light hull. */
    @Test
    void lightShipsAreTheLightGunshipsOnly() {
        for (String id : new String[]{"levitite_lightning", "light_turreted", "light_broadside", "light_airship"}) {
            org.junit.jupiter.api.Assertions.assertTrue(AirCard.byId(id).light(), id);
        }
        for (String id : new String[]{"levitite_missile_boat", "levitite_karvel", "levitite_cruiser", "levitite_carrier", "medium_turreted", "fighter"}) {
            org.junit.jupiter.api.Assertions.assertFalse(AirCard.byId(id).light(), id);
        }
    }

    /** A Levitite fleet in layers by kind, three deep within one; anything else on the battle's line. */
    @Test
    void levititeShipsFlyInLayers() {
        assertEquals(0, AirGuns.layer("levitite_lightning", 3));
        assertEquals(40 + 16, AirGuns.layer("levitite_cruiser", 4));
        assertEquals(135 + 32, AirGuns.layer("levitite_carrier", -1), "a negative id still lands in one of the three");
        assertEquals(0, AirGuns.layer("large_turreted", 7));
    }

    /**
     * An air fleet deploys in bands, front to back: light ships skirmish, medium and missile ships bombard, then the
     * large ones, then the carriers with a light ship by each; a Frontal Assault puts the large ones in front among the
     * lights. In each band, columns of ships stacked like shelves, the low kinds low.
     */
    @Test
    void airshipsDeployInBandsStackedLikeShelves() {
        try {
            rafasconquest.core.WorldFeatures.setStage(rafasconquest.core.Age.LEVITITE);
            double front = FieldBattle.AIR_FLEETS_APART * (BattlePlan.DEPLOY_DISTANCE + FieldBattle.fleetBack() + FieldBattle.fleetsApart() / 2);
            shelves(WarPlan.NONE, front, java.util.List.of(java.util.List.of("levitite_lightning"),
                    java.util.List.of("levitite_karvel", "levitite_borey", "levitite_tolstyak", "levitite_missile_boat"), java.util.List.of("levitite_cruiser"),
                    java.util.List.of("levitite_carrier", "levitite_lightning")));
            shelves(WarPlan.of(java.util.List.of(Doctrine.FRONTAL_ASSAULT)), front, java.util.List.of(
                    java.util.List.of("levitite_lightning", "levitite_cruiser"), java.util.List.of("levitite_karvel", "levitite_borey", "levitite_tolstyak", "levitite_missile_boat"),
                    java.util.List.of("levitite_carrier", "levitite_lightning")));
        } finally {
            rafasconquest.core.WorldFeatures.setStage(null);
        }
    }

    /**
     * Both fleets under {@code plan}: the first of {@code bands} (the kinds in each, front to back; the last a carrier's
     * with its escort corvette) at {@code front} from the middle, then each {@link FieldBattle#SHELF} of open air behind
     * the one before, measured stern to bow.
     */
    private static void shelves(WarPlan plan, double front, java.util.List<java.util.List<String>> bands) {
        int[] mix = BattlePlan.airMix(14);
        FieldBattle battle = new FieldBattle(0, 0, new BattlePlan.Point(0, 0), 1, 0, 5, FieldRules.RATES, plan, plan, mix, mix);
        battle.setType(BattleType.AIR);
        for (int side = 0; side < 2; side++) {
            battle.restyleAirships(side, "levitite");
            battle.shelveAirships(side);
            java.util.Map<String, Double> half = new java.util.HashMap<>();
            battle.army(side).blocks().forEach(b -> half.put(b.hull.id, b.hull.length / 2.0));
            java.util.Map<String, Double> at = new java.util.HashMap<>();
            double back = front, deep = 0, escorts = 0;
            for (int r = 0; r < bands.size(); r++) {
                double d = bands.get(r).stream().mapToDouble(half::get).max().orElse(0);
                back += r == 0 ? 0 : deep + FieldBattle.SHELF + d;
                deep = d;
                for (String kind : bands.get(r)) {
                    at.putIfAbsent(kind, back);
                }
                escorts = back;
            }
            java.util.Map<String, java.util.List<FieldBlock>> columns = new java.util.HashMap<>();
            int carriers = 0, escorting = 0;
            for (FieldBlock b : battle.army(side).blocks()) {
                if (b.shipId() == b.id() && FieldBattle.airship(b)) {
                    columns.computeIfAbsent(Math.round(b.pos().x()) + "," + Math.round(b.pos().z()), k -> new java.util.ArrayList<>()).add(b);
                    double d = Math.abs(b.pos().x());
                    carriers += b.hull.id.equals("levitite_carrier") ? 1 : 0;
                    if (b.hull.id.equals("levitite_lightning") && Math.abs(d - escorts) < 1e-6) {
                        escorting++;
                    } else {
                        assertEquals(at.get(b.hull.id), d, 1e-6, "a " + b.hull.id + "'s band, " + plan);
                    }
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(carriers > 0, "no carriers to test");
            assertEquals(carriers, escorting, "a light ship by each carrier");
            java.util.Map<Long, Integer> across = new java.util.HashMap<>(), high = new java.util.HashMap<>(); // per band
            for (java.util.List<FieldBlock> column : columns.values()) {
                long band = Math.round(Math.abs(column.get(0).pos().x()));
                across.merge(band, 1, Integer::sum);
                high.merge(band, column.size(), Math::max);
            }
            across.forEach((band, wide) -> org.junit.jupiter.api.Assertions.assertTrue(wide >= high.get(band), "a band taller than wide at " + band));
            for (java.util.List<FieldBlock> column : columns.values()) {
                org.junit.jupiter.api.Assertions.assertTrue(column.size() <= FieldBattle.SHELVES, "a column over its shelves");
                column.sort(java.util.Comparator.comparingDouble(FieldBlock::shelfY));
                for (int i = 0; i < column.size(); i++) {
                    FieldBlock bottom = column.get(0);
                    assertEquals(AirGuns.layer(bottom.hull.id, bottom.shipId()) + i * FieldBattle.SHELF, column.get(i).shelfY(), 1e-9, "a shelf missing or shared");
                    if (i > 0) {
                        org.junit.jupiter.api.Assertions.assertTrue(AirGuns.layer(column.get(i - 1).hull.id, 0) <= AirGuns.layer(column.get(i).hull.id, 0),
                                "a higher kind below a lower one");
                    }
                }
            }
            for (FieldBlock b : battle.army(side).blocks()) {
                assertEquals(battle.holder(b).shelfY(), b.shelfY(), 1e-9, "a crew off its ship's shelf");
            }
        }
    }

    /**
     * Fought in 3D (the user's, 2026-11-26): engaged ships never close onto one height (hunter and prey used to chase
     * each other's height into a plane), and the carriers stay where they deployed, launching fighters, not at the front.
     */
    @Test
    void levititeShipsKeepTheirHeightsAndCarriersStayBack() {
        try {
            rafasconquest.core.WorldFeatures.setStage(rafasconquest.core.Age.LEVITITE);
            int[] mix = BattlePlan.airMix(14);
            FieldBattle battle = new FieldBattle(0, 0, new BattlePlan.Point(0, 0), 1, 0, 5, FieldRules.RATES, WarPlan.NONE, WarPlan.NONE, mix, mix);
            battle.setType(BattleType.AIR);
            for (int side = 0; side < 2; side++) {
                battle.restyleAirships(side, "levitite");
                battle.shelveAirships(side);
            }
            battle.formed();
            for (int s = 0; s < 240; s++) {
                battle.second();
            }
            java.util.Set<Long> heights = new java.util.HashSet<>();
            for (int side = 0; side < 2; side++) {
                for (FieldBlock b : battle.army(side).blocks()) {
                    if (b.alive() == 0 || !b.afloat() || b != battle.holder(b) || !FieldBattle.airship(b)) {
                        continue;
                    }
                    heights.add(Math.round(b.shelfY() / 10));
                    if (FieldBattle.band(b) == FieldBattle.CARRIERS) {
                        BattlePlan.Point middle = new BattlePlan.Point(0, 0); // where the fleets meet; a routed one flees further off
                        org.junit.jupiter.api.Assertions.assertTrue(b.pos().distanceTo(middle) >= b.deployed.distanceTo(middle) - 40
                                        && b.line.distanceTo(middle) >= b.deployed.distanceTo(middle) - 1,
                                "a carrier left the back for the front: at " + b.pos() + ", deployed " + b.deployed + ", line " + b.line
                                        + ", duty " + b.duty + ", lashed " + b.lashed.size() + ", alive " + b.alive());
                    }
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(heights.size() > 2, "the fleets closed onto one height: " + heights);
        } finally {
            rafasconquest.core.WorldFeatures.setStage(null);
        }
    }

    /** A Levitite air army: a carrier and a missile boat for every six gunships, one of each at least; none outside the age. */
    @Test
    void anAirArmyGetsCarriersAndMissileBoats() {
        try {
            rafasconquest.core.WorldFeatures.setStage(rafasconquest.core.Age.LEVITITE);
            int[] twelve = BattlePlan.airMix(12), three = BattlePlan.airMix(3);
            int boat = BattlePlan.platoonBlocks(BattlePlan.Arm.LEVITITE_MISSILE_BOAT), carrier = BattlePlan.platoonBlocks(BattlePlan.Arm.LEVITITE_CARRIER);
            assertEquals(2 * boat, twelve[BattlePlan.Arm.LEVITITE_MISSILE_BOAT.ordinal()]);
            assertEquals(2 * carrier, twelve[BattlePlan.Arm.LEVITITE_CARRIER.ordinal()]);
            assertEquals(boat, three[BattlePlan.Arm.LEVITITE_MISSILE_BOAT.ordinal()], "one at least");
            rafasconquest.core.WorldFeatures.setStage(rafasconquest.core.Age.STEAM);
            assertEquals(0, BattlePlan.airMix(12)[BattlePlan.Arm.LEVITITE_CARRIER.ordinal()]);
        } finally {
            rafasconquest.core.WorldFeatures.setStage(null);
        }
    }
}
