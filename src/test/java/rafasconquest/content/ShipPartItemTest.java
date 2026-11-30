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

    /**
     * A Dorsal turret hangs under its marker, a Sponson one stands out of the side: the deck turret turned onto its mount,
     * its marker saying which way, Dorsal or Sponson Cannon Mounts for Big Cannons' own; stood upright it is the deck one.
     */
    @Test
    void dorsalAndSponsonTurretsAreTheDeckOneTurnedOntoTheirMount() {
        for (boolean auto : new boolean[]{false, true}) {
            for (Direction up : new Direction[]{Direction.DOWN, Direction.EAST, Direction.NORTH}) {
                Direction facing = up == Direction.NORTH ? Direction.WEST : Direction.SOUTH;
                List<ShipHulls.Part> parts = ShipPartItem.turret(auto, facing, up);
                ShipHulls.Part marker = parts.stream().filter(p -> p.state().getBlock() instanceof TurretMarkerBlock).findFirst().orElseThrow();
                assertEquals(0, marker.x() + marker.y() + marker.z(), up.toString());
                assertEquals(up, marker.state().getValue(TurretMarkerBlock.UP));
                assertEquals(facing, marker.state().getValue(TurretMarkerBlock.FACING));
                assertTrue(parts.stream().allMatch(p -> p.x() * up.getStepX() + p.y() * up.getStepY() + p.z() * up.getStepZ() >= 0), up + ": all out its way");
                assertTrue(parts.stream().noneMatch(p -> ShipHulls.mount(p.state())), up + ": no Big Cannons mount on its side");
                ShipHulls.Turret t = new ShipHulls.Turret(0, 0, 0, facing, auto, java.util.Set.of(), up);
                assertEquals(new java.util.HashSet<>(ShipPartItem.turret(auto, facing)), new java.util.HashSet<>(ShipHulls.upright(t, parts, 0)), up + " upright");
            }
        }
    }
}
