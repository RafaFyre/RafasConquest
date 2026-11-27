package rafasconquest.bridge;

import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;
import rafasconquest.style.FighterHull;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevititeHullTest {
    /** A 3x3x3 plank cube: its 26 outer blocks turn iron, the one inside stays planks; a glass block stays glass. */
    @Test
    void onlyTheOutsideWoodIsIron() {
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    parts.add(new ShipHulls.Part(x, y, z, Blocks.SPRUCE_PLANKS.defaultBlockState()));
                }
            }
        }
        parts.add(new ShipHulls.Part(5, 0, 0, Blocks.GLASS.defaultBlockState()));
        SableLink.encase(parts, net.minecraft.world.item.DyeColor.RED);
        // The nation's colour of Ship Armor (the test launcher registers the mod's blocks).
        assertEquals(26, parts.stream().filter(p -> p.state().is(rafasconquest.content.ConquestContent.SHIP_ARMOR
                .get(net.minecraft.world.item.DyeColor.RED).get())).count());
        assertTrue(parts.stream().anyMatch(p -> p.x() == 1 && p.y() == 1 && p.z() == 1 && p.state().is(Blocks.SPRUCE_PLANKS)));
        assertTrue(parts.stream().anyMatch(p -> p.state().is(Blocks.GLASS)));
    }

    /** The fighter fits its card's size, no two blocks share a cell, and it has its levitite (or stand-in) cores. */
    @Test
    void theFighterFitsItsCard() {
        List<ShipHulls.Part> parts = FighterHull.of(DyeColor.RED, DyeColor.WHITE);
        Set<Long> cells = new HashSet<>();
        parts.forEach(p -> assertTrue(cells.add(net.minecraft.core.BlockPos.asLong(p.x(), p.y(), p.z())), "two blocks at " + p));
        int minZ = parts.stream().mapToInt(ShipHulls.Part::z).min().orElseThrow(), maxZ = parts.stream().mapToInt(ShipHulls.Part::z).max().orElseThrow();
        int minX = parts.stream().mapToInt(ShipHulls.Part::x).min().orElseThrow(), maxX = parts.stream().mapToInt(ShipHulls.Part::x).max().orElseThrow();
        assertEquals(FighterHull.LENGTH, maxZ - minZ + 1);
        assertEquals(FighterHull.SPAN, maxX - minX + 1);
        assertTrue(parts.stream().anyMatch(p -> p.y() == -1), "cores under it");
    }
}
