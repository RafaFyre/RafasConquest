package rafasconquest.politics;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirFleetTest {
    @Test
    void raisedWithinTheLordsNumbers() {
        Random random = new Random(1);
        for (int i = 0; i < 2000; i++) {
            AirFleet f = AirFleet.raise(random);
            assertTrue(f.has[AirFleet.LARGE] >= 1 && f.has[AirFleet.LARGE] <= 3);
            assertTrue(f.has[AirFleet.MEDIUM] >= 3 && f.has[AirFleet.MEDIUM] <= 5);
            assertTrue(f.has[AirFleet.LIGHT] >= 3 && f.has[AirFleet.LIGHT] <= 7);
            assertTrue(f.airships() >= 6 && f.airships() <= 15, "airships " + f.airships());
            assertTrue(f.fighters() >= 4 && f.fighters() <= 24, "fighters, not counted as airships: " + f.fighters());
            assertTrue(f.bombers() >= 2 && f.bombers() <= 8, "bombers, not counted as airships: " + f.bombers());
        }
    }

    /** A Levitite world's fleet: 1–2 carriers with six fighters each, 1–3 missile boats; a Steam world's has neither. */
    @Test
    void aLevititeFleetHasCarriersAndMissileBoats() {
        Random random = new Random(2);
        for (int i = 0; i < 2000; i++) {
            AirFleet f = AirFleet.raise(random, true);
            assertTrue(f.carriers() >= 1 && f.carriers() <= 2, "carriers " + f.carriers());
            assertTrue(f.missileBoats() >= 1 && f.missileBoats() <= 3, "missile boats " + f.missileBoats());
            assertEquals(AirFleet.FIGHTERS_A_CARRIER * f.carriers(), f.fighters(), "the carriers' fighters");
            AirFleet steam = AirFleet.raise(random, false);
            assertEquals(0, steam.carriers() + steam.missileBoats());
        }
    }

    /** A carrier lost: its fighters come home only as there is room on the carriers left, and are rebuilt with a new one. */
    @Test
    void aLostCarriersFightersLandOnTheRest() {
        AirFleet home = AirFleet.raise(new Random(5), true);
        home.full[AirFleet.CARRIERS] = home.has[AirFleet.CARRIERS] = 2;
        home.full[AirFleet.FIGHTERS] = home.has[AirFleet.FIGHTERS] = 12;
        AirFleet wing = home.sortie();
        wing.has[AirFleet.CARRIERS] = 1; // one shot down
        wing.has[AirFleet.FIGHTERS] = 10; // two fighters lost
        home.land(wing);
        assertEquals(6, home.fighters(), "room for six on the one carrier left");
        home.rebuild();
        assertEquals(2, home.carriers());
        for (int day = 0; day < 10; day++) {
            home.rebuild();
        }
        assertEquals(12, home.fighters(), "built back up with the new carrier");
    }

    /** Two Levitite fleets, carriers and missile boats among them, fight it out: everything stays a number, and the boats fire. */
    @Test
    void aLevititeSkyBattleFightsWithCarriersAndBoats() {
        AirFleet a = AirFleet.raise(new Random(11), true), d = AirFleet.raise(new Random(12), true);
        rafasconquest.battle.Sky sky = Politics.sky(a, d, rafasconquest.battle.Sky.altitude(64), 3, 0, 0, Politics.LEVITITE_AIR_CARDS);
        int launched = 0;
        for (int t = 0; t < 240 && !sky.over(); t++) {
            sky.step(0.5);
            launched = Math.max(launched, sky.missiles().size());
            for (int i = 0; i < sky.size(); i++) {
                assertTrue(Double.isFinite(sky.x(i)) && Double.isFinite(sky.y(i)), "craft " + i + " lost its place");
            }
        }
        assertTrue(launched > 0, "missiles flew");
    }

    @Test
    void sentOutLosesCraftComesHomeAndRebuilds() {
        AirFleet home = AirFleet.raise(new Random(7));
        int[] full = home.full.clone();
        AirFleet wing = home.sortie();
        assertTrue(home.empty(), "all out");
        for (int k = 0; k < AirFleet.KINDS; k++) {
            wing.has[k] /= 2; // a battle's losses
        }
        home.land(wing);
        for (int day = 0; day < 30; day++) {
            home.rebuild();
        }
        assertArrayEquals(full, home.has, "made good, never past full");
        assertArrayEquals(full, AirFleet.load(home.save()).full);
        assertEquals(home.fighters(), AirFleet.load(home.save()).fighters());
    }

    @Test
    void aSaveFromBeforeBombersGetsThemBuiltUp() {
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        old.putIntArray("full", new int[]{2, 4, 5, 10});
        old.putIntArray("has", new int[]{2, 4, 5, 10});
        AirFleet f = AirFleet.load(old);
        assertEquals(0, f.bombers(), "none from nowhere");
        assertEquals(5, f.full[AirFleet.BOMBERS], "but a full number to build up to");
        f.rebuild();
        assertEquals(1, f.bombers());
    }
}
