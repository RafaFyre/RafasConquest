package rafasconquest.content;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import rafasconquest.style.ShipHulls;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipPartItemTest {
    /** The marker sits in the floor's middle, facing where the guns point, and the open back is behind it. */
    @Test
    void theTurretTurnsToFaceThePlayersWay() {
        for (Direction facing : new Direction[]{Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST}) {
            List<ShipHulls.Part> parts = ShipPartItem.turret(false, facing);
            ShipHulls.Part marker = parts.stream().filter(p -> p.state().getBlock() instanceof TurretMarkerBlock).findFirst().orElseThrow();
            assertEquals(0, marker.x() + marker.y() + marker.z(), facing.toString());
            assertEquals(facing, marker.state().getValue(TurretMarkerBlock.FACING));
            // The front wall stands DEPTH out the way it faces; nothing stands as far out behind (its open back).
            int d = rafasconquest.battle.AirGuns.Turret.DEPTH;
            assertTrue(parts.stream().anyMatch(p -> p.y() == 1 && p.x() == facing.getStepX() * d && p.z() == facing.getStepZ() * d), facing + " front");
            assertTrue(parts.stream().noneMatch(p -> p.y() == 1 && p.x() == -facing.getStepX() * d && p.z() == -facing.getStepZ() * d), facing + " back");
        }
    }
}
