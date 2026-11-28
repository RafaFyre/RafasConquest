package rafasconquest.style;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import rafasconquest.content.ConquestContent;
import rafasconquest.content.HelmBlock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HullTurnTest {
    private static CompoundTag hullWith(int helmState) {
        CompoundTag tag = new CompoundTag();
        ListTag blocks = new ListTag();
        CompoundTag b = new CompoundTag();
        b.putInt("state", helmState);
        blocks.add(b);
        tag.put("blocks", blocks);
        return tag;
    }

    /** A hull file is turned so its helm's front (red or green) is the bow; with none, by its longer side. */
    @Test
    void theHelmSetsTheBow() {
        for (Direction front : new Direction[]{Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST}) {
            BlockState helm = ConquestContent.LEVITITE_HELM.get().defaultBlockState().setValue(HelmBlock.FACING, front);
            Rotation turn = ShipHulls.turn(hullWith(0), List.of(helm), 10, 40);
            assertEquals(Direction.SOUTH, turn.rotate(front), front.toString());
        }
        List<BlockState> planks = List.of(Blocks.OAK_PLANKS.defaultBlockState());
        assertEquals(Rotation.CLOCKWISE_90, ShipHulls.turn(hullWith(0), planks, 40, 10));
        assertEquals(Rotation.NONE, ShipHulls.turn(hullWith(0), planks, 10, 40));
    }
}
