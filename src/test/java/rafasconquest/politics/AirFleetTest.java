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
        rafasconquest.core.WorldFeatures.setStage(rafasconquest.core.Age.LEVITITE); // the whole world in the Levitite Age
        try {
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
        } finally {
            rafasconquest.core.WorldFeatures.setStage(null);
        }
    }

    /** Two Levitite fleets, carriers and missile boats among them, fight it out: everything stays a number, and the boats fire. */
    @Test
    void aLevititeSkyBattleFightsWithCarriersAndBoats() {
        AirFleet a = AirFleet.raise(new Random(11), true), d = AirFleet.raise(new Random(12), true);
        rafasconquest.battle.Sky sky = Politics.sky(a, d, rafasconquest.battle.Sky.altitude(64, true), 3, 0, 0, Politics.LEVITITE_AIR_CARDS);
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

    /** Setting the world's stage changes its fleets: into the Levitite Age carriers and boats join at once; out, they go. */
    @Test
    void aFleetFitsTheWorldsStage() {
        AirFleet f = AirFleet.raise(new Random(9), false);
        f.fitAge(true);
        assertEquals(1, f.carriers());
        assertEquals(2, f.missileBoats());
        assertEquals(AirFleet.FIGHTERS_A_CARRIER, f.fighters());
        f.fitAge(false);
        assertEquals(0, f.carriers() + f.missileBoats());
        f.rebuild();
        assertTrue(f.fighters() > AirFleet.FIGHTERS_A_CARRIER, "its own fighters built back up");
    }

    /** A Levitite fleet deploys in three dimensions: its kinds at different heights, carriers furthest back and highest. */
    @Test
    void aLevititeFleetDeploysInThreeDimensions() {
        AirFleet a = AirFleet.raise(new Random(21), true), d = AirFleet.raise(new Random(22), true);
        double base = rafasconquest.battle.Sky.altitude(64, true);
        rafasconquest.battle.Sky sky = Politics.sky(a, d, base, 1, 0, 0, Politics.LEVITITE_AIR_CARDS);
        java.util.Set<Long> heights = new java.util.HashSet<>();
        double carrierX = 0, cruiserX = 0, carrierY = 0, cruiserY = 0;
        for (int i = 0; i < sky.size(); i++) {
            if (sky.side(i) != 0) {
                continue;
            }
            heights.add(Math.round(sky.y(i)));
            if (sky.card(i) == rafasconquest.battle.AirCard.LEVITITE_CARRIER) {
                carrierX = sky.x(i);
                carrierY = sky.y(i);
            } else if (sky.card(i) == rafasconquest.battle.AirCard.LEVITITE_CRUISER) {
                cruiserX = sky.x(i);
                cruiserY = sky.y(i);
            }
        }
        assertTrue(heights.size() >= 8, "many heights, not one wall: " + heights.size());
        assertTrue(carrierX < cruiserX - 200, "the carrier well behind the line");
        assertTrue(carrierY > cruiserY + 60, "and above it");
    }

    /** A Levitite fleet's fighters start on its carriers' decks, just over them, six to a carrier. */
    @Test
    void fightersStartOnTheirCarriers() {
        AirFleet a = AirFleet.raise(new Random(31), true), d = AirFleet.raise(new Random(32), true);
        rafasconquest.battle.Sky sky = Politics.sky(a, d, rafasconquest.battle.Sky.altitude(64, true), 1, 0, 0, Politics.LEVITITE_AIR_CARDS);
        java.util.List<double[]> carriers = new java.util.ArrayList<>();
        for (int i = 0; i < sky.size(); i++) {
            if (sky.side(i) == 0 && sky.card(i) == rafasconquest.battle.AirCard.LEVITITE_CARRIER) {
                carriers.add(new double[]{sky.x(i), sky.y(i), sky.z(i)});
            }
        }
        int fighters = 0;
        for (int i = 0; i < sky.size(); i++) {
            if (sky.side(i) == 0 && sky.card(i) == rafasconquest.battle.AirCard.FIGHTER) {
                fighters++;
                int at = i;
                assertTrue(carriers.stream().anyMatch(c -> Math.abs(sky.x(at) - c[0]) <= 35 && Math.abs(sky.z(at) - c[2]) <= 15
                        && sky.y(at) > c[1] && sky.y(at) - c[1] < 12), "fighter " + i + " on a carrier's deck");
            }
        }
        assertEquals(AirFleet.FIGHTERS_A_CARRIER * carriers.size(), fighters);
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
