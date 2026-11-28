package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipBlastsTest {
    private static final ShipBlasts.Resistance IRON = (x, y, z) -> 6, AIR = (x, y, z) -> -1;

    private static Set<Long> blast(double x, double y, double z, float power, ShipBlasts.Resistance res) {
        return ShipBlasts.blown(x, y, z, power, 0, 0, 0, 20, 20, 20, res, () -> 0.5);
    }

    @Test
    void aBlastInsideIronBreaksAroundItButNotFar() {
        Set<Long> hit = blast(10.5, 10.5, 10.5, 16, IRON);
        assertTrue(hit.contains(BlockPos.asLong(10, 10, 10)));
        assertTrue(hit.contains(BlockPos.asLong(11, 10, 10)));
        assertFalse(hit.contains(BlockPos.asLong(16, 10, 10))); // iron soaks a power-16 blast within a few blocks
        assertFalse(hit.contains(BlockPos.asLong(0, 0, 0)));
    }

    @Test
    void aBlastInTheAirReachesAHullAcrossTheGapAsVanillasWould() {
        // a single soft block (resistance 0.5) 4.5 blocks off, the rest air: power 4 reaches it (vanilla: up to 1.73 × power through air)
        ShipBlasts.Resistance one = (x, y, z) -> x == 15 && y == 10 && z == 10 ? 0.5f : -1;
        assertTrue(blast(10.5, 10.5, 10.5, 4, one).contains(BlockPos.asLong(15, 10, 10)));
        // power 2 falls short of it
        assertFalse(blast(10.5, 10.5, 10.5, 2, one).contains(BlockPos.asLong(15, 10, 10)));
    }

    @Test
    void aBlastFarOutsideTheBoxOrInAirBreaksNothing() {
        assertTrue(blast(10.5, 10.5, 10.5, 16, AIR).isEmpty());
        assertTrue(blast(80, 10.5, 10.5, 4, IRON).isEmpty());
    }
}
