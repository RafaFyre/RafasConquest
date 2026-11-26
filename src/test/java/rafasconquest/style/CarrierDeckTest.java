package rafasconquest.style;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarrierDeckTest {
    /** The deck clears what stood over the main deck within it, keeps the rest, and lies flat at its height. */
    @Test
    void theDeckIsFlatAndClearsTheSuperstructure() {
        List<ShipHulls.Part> hull = new ArrayList<>();
        hull.add(new ShipHulls.Part(0, ShipHulls.DECK, 0, Blocks.OAK_PLANKS.defaultBlockState())); // main deck: kept
        hull.add(new ShipHulls.Part(0, ShipHulls.DECK + 3, 10, Blocks.SPRUCE_LOG.defaultBlockState())); // a castle: gone
        hull.add(new ShipHulls.Part(0, ShipHulls.DECK + 3, 40, Blocks.SPRUCE_LOG.defaultBlockState())); // past the deck: kept
        List<ShipHulls.Part> laid = CarrierDeck.lay(hull);
        assertTrue(laid.stream().anyMatch(p -> p.y() == ShipHulls.DECK && p.z() == 0));
        assertTrue(laid.stream().noneMatch(p -> p.y() == ShipHulls.DECK + 3 && p.z() == 10));
        assertTrue(laid.stream().anyMatch(p -> p.y() == ShipHulls.DECK + 3 && p.z() == 40));
        assertEquals((2 * CarrierDeck.HALF_WIDTH + 1) * (2 * CarrierDeck.REACH + 1), laid.stream().filter(p -> p.y() == CarrierDeck.Y).count());
    }

    /** Six fighters park on the deck: none overlapping another or the deck, all within it, the front pair first. */
    @Test
    void sixFightersParkOnTheDeck() {
        List<List<ShipHulls.Part>> fighters = CarrierDeck.fighters(6, DyeColor.WHITE, DyeColor.RED);
        assertEquals(6, fighters.size());
        Set<Long> cells = new HashSet<>();
        for (List<ShipHulls.Part> f : fighters) {
            for (ShipHulls.Part p : f) {
                assertTrue(p.y() > CarrierDeck.Y, "above the deck");
                assertTrue(Math.abs(p.x()) <= CarrierDeck.HALF_WIDTH && Math.abs(p.z()) <= CarrierDeck.REACH, "on the deck: " + p);
                assertTrue(cells.add(BlockPos.asLong(p.x(), p.y(), p.z())), "two fighters at " + p);
            }
            assertTrue(f.stream().anyMatch(p -> p.y() == CarrierDeck.Y + 1), "standing on it");
        }
        int first = fighters.get(0).stream().mapToInt(ShipHulls.Part::z).max().orElseThrow();
        int last = fighters.get(5).stream().mapToInt(ShipHulls.Part::z).max().orElseThrow();
        assertTrue(first > last, "the front pair launch first");
    }
}
