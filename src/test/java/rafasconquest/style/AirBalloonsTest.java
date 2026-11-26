package rafasconquest.style;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AirBalloonsTest {
    @Test
    void aHangingShipHangsNineUnderItsBalloonOnChainsClearOfItsGuns() {
        Set<Long> guns = new HashSet<>();
        for (rafasconquest.battle.AirGuns.Gun g : rafasconquest.battle.AirGuns.broadside(31, 9)) {
            guns.add(BlockPos.asLong(g.x(), 0, g.z()));
        }
        List<ShipHulls.Part> parts = AirBalloons.of(AirBalloons.Style.HANGING, 31, 9, Blocks.WHITE_WOOL.defaultBlockState(),
                Blocks.RED_WOOL.defaultBlockState(), guns);
        Set<Long> at = new HashSet<>();
        parts.forEach(p -> at.add(BlockPos.asLong(p.x(), p.y(), p.z())));
        int lowestWool = parts.stream().filter(p -> !p.state().is(Blocks.CHAIN)).mapToInt(ShipHulls.Part::y).min().orElseThrow();
        assertEquals(ShipHulls.DECK + 1 + AirBalloons.GAP, lowestWool, "nine empty blocks over the deck");
        List<ShipHulls.Part> chains = parts.stream().filter(p -> p.state().is(Blocks.CHAIN)).toList();
        assertFalse(chains.isEmpty());
        Set<Long> columns = new HashSet<>();
        for (ShipHulls.Part c : chains) {
            columns.add(BlockPos.asLong(c.x(), 0, c.z()));
            assertEquals(4, Math.abs(c.x()), "on the side rails");
            for (int dz = -1; dz <= 1; dz++) {
                assertFalse(guns.contains(BlockPos.asLong(c.x(), 0, c.z() + dz)), "clear of a gun's swing: " + c);
            }
        }
        assertTrue(columns.size() >= 8, "a chain every six blocks down each side: " + columns.size());
        for (long col : columns) {
            int x = BlockPos.getX(col), z = BlockPos.getZ(col);
            int top = chains.stream().filter(c -> c.x() == x && c.z() == z).mapToInt(ShipHulls.Part::y).max().orElseThrow();
            assertTrue(at.contains(BlockPos.asLong(x, top + 1, z)), "each chain reaches the envelope, so the ship is one body");
        }
    }

    @Test
    void aRidingShipSitsStraightOnItsBalloon() {
        List<ShipHulls.Part> parts = AirBalloons.of(AirBalloons.Style.RIDING, 23, 7, Blocks.WHITE_WOOL.defaultBlockState(),
                Blocks.RED_WOOL.defaultBlockState(), Set.of());
        assertEquals(-1, parts.stream().mapToInt(ShipHulls.Part::y).max().orElseThrow(), "its top just under the keel");
        assertTrue(parts.stream().noneMatch(p -> p.state().is(Blocks.CHAIN)), "no chains");
        assertTrue(parts.stream().anyMatch(p -> p.x() == 0 && p.z() == 0 && p.y() == -1), "touching the keel's middle");
    }
}
