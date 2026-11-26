package rafasconquest.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevititeVeinsTest {
    @Test
    void sameProvinceSameVein() {
        assertEquals(LevititeVeins.of(42, 768, -1536), LevititeVeins.of(42, 768, -1536));
    }

    @Test
    void veinsStayNearBedrockAndNearTheirCentre() {
        for (int i = 0; i < 200; i++) {
            LevititeVeins.Vein v = LevititeVeins.of(7, i * 768, i * -511);
            assertTrue(v.y() >= LevititeVeins.MIN_Y && v.y() <= LevititeVeins.MAX_Y);
            assertTrue(v.y() - v.ry() > -64, "never into the bedrock floor");
            assertTrue(Math.abs(v.x() - i * 768) <= LevititeVeins.OFFSET && Math.abs(v.z() + i * 511) <= LevititeVeins.OFFSET);
            assertTrue(v.purity() >= 1 && v.purity() <= 4);
        }
    }

    @Test
    void provincesDifferInSizeAndPurity() {
        Set<Integer> purities = new HashSet<>();
        Set<Integer> sizes = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            LevititeVeins.Vein v = LevititeVeins.of(99, i * 768, 0);
            purities.add(v.purity());
            sizes.add(v.blocks());
        }
        assertEquals(4, purities.size());
        assertTrue(sizes.size() > 20);
    }

    @Test
    void theMiddleIsOreAndOutsideIsNot() {
        LevititeVeins.Vein v = LevititeVeins.of(5, 0, 0);
        int inside = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                inside += v.ore(5, v.x() + dx, v.y(), v.z() + dz) ? 1 : 0;
            }
        }
        assertTrue(inside >= 5, "the core is mostly ore");
        assertTrue(!v.ore(5, v.x() + v.rx() + 1, v.y(), v.z()));
        assertTrue(!v.ore(5, v.x(), v.y() + v.ry() + 1, v.z()));
    }
}
