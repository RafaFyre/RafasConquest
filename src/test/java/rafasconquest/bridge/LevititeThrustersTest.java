package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import rafasconquest.battle.AirCard;
import rafasconquest.content.ThrusterBlock;
import rafasconquest.style.ShipHulls;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevititeThrustersTest {
    /** Each Levitite hull carries its size's thrusters, each on the hull with open air where it fires; others carry none. */
    @Test
    void levititeHullsCarryTheirThrusters() {
        // The Lightning and the Karvel V1 are hand-built hulls: their builder's thrusters (the Karvel's in grids).
        Map<String, Integer> expected = Map.of("levitite_corvette", 30, "levitite_missile_boat", 12, "levitite_frigate", 243,
                "levitite_cruiser", 32, "levitite_carrier", 32, "medium_turreted", 0, "fighter", 0);
        expected.forEach((id, count) -> {
            List<ShipHulls.Part> parts = SableLink.skyCraft(AirCard.byId(id), DyeColor.WHITE, DyeColor.RED);
            Set<Long> at = new HashSet<>();
            parts.forEach(p -> assertTrue(at.add(BlockPos.asLong(p.x(), p.y(), p.z())), id + " has two blocks at " + p));
            List<ShipHulls.Part> thrusters = parts.stream().filter(p -> p.state().getBlock() instanceof ThrusterBlock).toList();
            assertEquals(count, thrusters.size(), id);
            for (ShipHulls.Part t : thrusters) {
                Direction d = t.state().getValue(ThrusterBlock.FACING);
                assertFalse(at.contains(BlockPos.asLong(t.x() + d.getStepX(), t.y() + d.getStepY(), t.z() + d.getStepZ())),
                        id + ": something in front of the thruster at " + t);
                boolean held = false; // a wall thruster's back is the hull's hollow inside: any side but its front will do
                for (Direction s : Direction.values()) {
                    held |= s != d && at.contains(BlockPos.asLong(t.x() + s.getStepX(), t.y() + s.getStepY(), t.z() + s.getStepZ()));
                }
                assertTrue(held, id + ": the thruster at " + t + " isn't on the hull");
            }
        });
    }
}
