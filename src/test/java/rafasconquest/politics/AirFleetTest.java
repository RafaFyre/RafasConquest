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
