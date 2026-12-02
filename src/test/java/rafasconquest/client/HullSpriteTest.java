package rafasconquest.client;

import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import rafasconquest.battle.AirCard;
import rafasconquest.bridge.SableLink;
import rafasconquest.style.ShipHulls;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HullSpriteTest {
    /** A corvette's sprite is its hull side on at true size: bow to stern across, keel to its top up, every corner a block's edge. */
    @Test
    void aCorvettesSpriteSpansItsHull() {
        List<ShipHulls.Part> parts = SableLink.skyCraft(AirCard.byId("levitite_lightning"), DyeColor.WHITE, DyeColor.RED);
        int bottom = parts.stream().mapToInt(ShipHulls.Part::y).min().orElseThrow();
        int top = parts.stream().mapToInt(ShipHulls.Part::y).max().orElseThrow();
        int[] model = HullSprite.of(parts, bottom).model();
        assertTrue(model.length > 0);
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int v = 0; v < model.length; v += 7) { // x, y, z, normal r, normal f, shade, colour
            float x = Float.intBitsToFloat(model[v]), y = Float.intBitsToFloat(model[v + 1]);
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            assertEquals(0, x * 2 - Math.round(x * 2), 1e-4); // on block edges (half blocks about centred z)
        }
        // bow to stern: its hull's own run along z (the Lightning's 23 since a272247; was 51), half a block past each end block
        assertEquals(parts.stream().mapToInt(ShipHulls.Part::z).min().orElseThrow() - 0.5F, minX, 1e-4);
        assertEquals(parts.stream().mapToInt(ShipHulls.Part::z).max().orElseThrow() + 0.5F, maxX, 1e-4);
        assertEquals(0, minY, 1e-4);
        assertEquals(top - bottom + 1, maxY, 1e-4);
    }
}
