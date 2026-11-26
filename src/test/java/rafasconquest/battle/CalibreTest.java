package rafasconquest.battle;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalibreTest {
    @Test
    void theBarrelSetsTheClass() {
        assertEquals(Calibre.LIGHT, Calibre.of(List.of("createbigcannons:steel_autocannon_breech", "createbigcannons:steel_autocannon_barrel")));
        assertEquals(Calibre.MEDIUM, Calibre.of(List.of("createbigcannons:steel_cannon_chamber", "createbigcannons:steel_cannon_barrel")));
        assertEquals(Calibre.HEAVY, Calibre.of(List.of("createbigcannons:built_up_steel_cannon_chamber", "createbigcannons:built_up_steel_cannon_barrel")));
        assertEquals(Calibre.SUPER_HEAVY, Calibre.of(List.of("createbigcannons:built_up_steel_cannon_barrel", "createbigcannons:thick_steel_cannon_chamber")));
    }

    @Test
    void biggerGunsTurnSlowerAndReloadLonger() {
        Calibre[] all = Calibre.values();
        for (int i = 1; i < all.length; i++) {
            assertTrue(all[i].slew < all[i - 1].slew);
            assertTrue(all[i].reload > all[i - 1].reload);
        }
        assertFalse(Calibre.LIGHT.splashes);
        assertTrue(Calibre.MEDIUM.splashes);
    }

    @Test
    void armourSubtractsSoSmallGunsBarelyScratchIt() {
        assertEquals(1, Calibre.through(10, 9), 1e-9);
        assertEquals(0.3, Calibre.through(3, 9), 1e-9, "a tenth at least");
        assertEquals(30, Calibre.through(40, 10), 1e-9);
    }

    @Test
    void aLevititeHullsArmourDependsOnWhichSideIsHit() {
        AirCard cruiser = AirCard.LEVITITE_CRUISER; // thick top, thin belly
        assertTrue(Sky.armour(cruiser, -10) > Sky.armour(cruiser, 10), "fired on from above meets its top");
        assertEquals(0, Sky.armour(AirCard.LARGE_TURRETED, 10), 1e-9, "balloon ships as before");
        assertEquals(Calibre.HEAVY, cruiser.bigCalibre);
    }

    @Test
    void aShellFitsOnlyItsOwnClass() {
        assertTrue(Calibre.HEAVY.fits(Calibre.HEAVY));
        assertFalse(Calibre.LIGHT.fits(Calibre.HEAVY));
    }
}
