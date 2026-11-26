package rafasconquest.bridge;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;
import rafasconquest.style.ShipHulls;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GalleryWallsTest {
    /** A raised gallery stands on a wall down to the deck (one body with the hull), with stairs up to it from inboard. */
    @Test
    void theGalleryStandsOnAWallWithStairsUp() {
        int y = ShipHulls.DECK + 3; // as a broadside's raised deck: 3 wide (x 6..8), z 0..10, on the +x side
        Set<Long> gallery = new HashSet<>();
        for (int x = 6; x <= 8; x++) {
            for (int z = 0; z <= 10; z++) {
                gallery.add(BlockPos.asLong(x, y, z));
            }
        }
        List<ShipHulls.Part> parts = SableLink.galleryWalls(gallery);
        for (int z = 0; z <= 10; z++) {
            for (int wy = ShipHulls.DECK + 1; wy < y; wy++) {
                int fz = z, fy = wy;
                assertTrue(parts.stream().anyMatch(p -> p.x() == 6 && p.y() == fy && p.z() == fz), "wall under the inboard edge at " + z + ", " + wy);
            }
        }
        List<ShipHulls.Part> stairs = parts.stream().filter(p -> p.state().is(Blocks.OAK_STAIRS)).toList();
        assertEquals(3, stairs.size(), "one flight, a step a block of rise");
        assertTrue(stairs.stream().allMatch(p -> p.x() == 5), "inboard of the wall");
        assertTrue(stairs.stream().anyMatch(p -> p.y() == y), "its top step level with the gallery");
    }
}
