package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LevititeAirBattleTest {
    /** In the Levitite Age an air battle's airships are levitite ones, by size. */
    @Test
    void airshipsRestyleAsLevititeShips() {
        assertEquals("levitite_cruiser", AirGuns.styled("large_airship", "levitite"));
        assertEquals("levitite_frigate", AirGuns.styled("medium_broadside", "levitite"));
        assertEquals("levitite_corvette", AirGuns.styled("light_turreted", "levitite"));
    }

    /** A Levitite fleet in layers by kind, three deep within one; anything else on the battle's line. */
    @Test
    void levititeShipsFlyInLayers() {
        assertEquals(0, AirGuns.layer("levitite_corvette", 3));
        assertEquals(40 + 16, AirGuns.layer("levitite_cruiser", 4));
        assertEquals(135 + 32, AirGuns.layer("levitite_carrier", -1), "a negative id still lands in one of the three");
        assertEquals(0, AirGuns.layer("large_turreted", 7));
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
