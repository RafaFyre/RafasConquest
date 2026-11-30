package rafasconquest.style;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import rafasconquest.content.ConquestContent;
import rafasconquest.content.TurretMarkerBlock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HullTurretsTest {
    private static final BlockState PLANKS = Blocks.OAK_PLANKS.defaultBlockState();

    /** A deck at y 4 from x -10..10, z -10..10, and a turret of any shape on it: its marker at (0, 5, 0). */
    private static List<ShipHulls.Part> hull(int turretHalf, boolean touching) {
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (int x = -10; x <= 10; x++) {
            for (int z = -10; z <= 10; z++) {
                parts.add(new ShipHulls.Part(x, 4, z, PLANKS));
            }
        }
        // A wide, tall, lopsided turret: a floor, a block of wall 3 high, a long barrel out front.
        for (int x = -turretHalf; x <= turretHalf; x++) {
            for (int z = -2; z <= 2; z++) {
                parts.add(new ShipHulls.Part(x, 5, z, x == 0 && z == 0
                        ? ConquestContent.TURRET_MARKER.get().defaultBlockState().setValue(TurretMarkerBlock.FACING, Direction.WEST) : PLANKS));
            }
        }
        for (int y = 6; y <= 8; y++) {
            parts.add(new ShipHulls.Part(turretHalf, y, 0, PLANKS));
        }
        parts.add(new ShipHulls.Part(-turretHalf, 6, 0, PLANKS));
        parts.add(new ShipHulls.Part(-turretHalf, 7, 0, PLANKS));
        for (int x = -1; x >= -6; x--) {
            parts.add(new ShipHulls.Part(-turretHalf + x, 7, 0, PLANKS));
        }
        // The superstructure behind it, its helm on top, a gap of air between, unless touching.
        int gap = touching ? 1 : 2;
        for (int y = 5; y <= 9; y++) {
            parts.add(new ShipHulls.Part(turretHalf + gap, y, 0, PLANKS));
        }
        parts.add(new ShipHulls.Part(turretHalf + gap, 10, 0, ConquestContent.LEVITITE_HELM.get().defaultBlockState()));
        return parts;
    }

    @Test
    void aTurretIsEverythingOnItsMarkerNotTheDeckOrTheSuperstructure() {
        List<ShipHulls.Part> parts = hull(5, false);
        List<ShipHulls.Turret> turrets = ShipHulls.turretsOf(parts, "test");
        assertEquals(1, turrets.size());
        ShipHulls.Turret t = turrets.get(0);
        assertEquals(Direction.WEST, t.facing());
        assertTrue(t.cells().contains(BlockPos.asLong(-11, 7, 0)), "the barrel's tip");
        assertTrue(t.cells().contains(BlockPos.asLong(5, 8, 0)), "the wall's top");
        assertFalse(t.cells().contains(BlockPos.asLong(0, 4, 0)), "the deck under it");
        assertFalse(t.cells().contains(BlockPos.asLong(7, 6, 0)), "the superstructure behind it");
        List<ShipHulls.Part> left = new ArrayList<>(parts);
        List<List<ShipHulls.Part>> cut = ShipHulls.cut(left, turrets.stream().map(ShipHulls.Turret::cells).toList());
        assertEquals(t.cells().size(), cut.get(0).size());
        assertEquals(parts.size() - t.cells().size(), left.size());
    }

    /**
     * The same hull hung upside down, or turned onto either side, about its turret's marker: the turret is found standing
     * out that way (a Dorsal or Sponson turret), none of the hull with it, and stood upright again it is the deck turret it
     * was, block for block; raised for building, it shares no block with the hull.
     */
    @Test
    void dorsalAndSponsonTurretsAreFoundAndStoodUpright() {
        List<ShipHulls.Part> deck = hull(5, false);
        ShipHulls.Turret upright = ShipHulls.turretsOf(deck, "test").get(0);
        List<ShipHulls.Part> asBuilt = ShipHulls.cut(new ArrayList<>(deck), List.of(upright.cells())).get(0);
        for (Direction up : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH}) {
            List<ShipHulls.Part> hung = ShipHulls.turned(deck, ShipHulls.mounting(up, Direction.WEST), 0, 5, 0);
            List<ShipHulls.Turret> found = ShipHulls.turretsOf(hung, "test");
            assertEquals(1, found.size(), up.toString());
            ShipHulls.Turret t = found.get(0);
            assertEquals(up, t.up());
            assertEquals(Direction.WEST, t.facing());
            assertEquals(upright.cells().size(), t.cells().size(), up + ": the turret's blocks, none of the hull");
            List<ShipHulls.Part> rest = new ArrayList<>(hung);
            List<List<ShipHulls.Part>> groups = new ArrayList<>(ShipHulls.cut(rest, List.of(t.cells())));
            assertEquals(new java.util.HashSet<>(asBuilt), new java.util.HashSet<>(ShipHulls.upright(t, groups.get(0), 0)), up + ": the deck turret it was");
            int[] lifts = ShipHulls.uprightAll(List.of(t), groups, rest);
            int hullTop = rest.stream().mapToInt(ShipHulls.Part::y).max().orElseThrow();
            assertTrue(groups.get(0).stream().allMatch(p -> p.y() > hullTop), up + ": raised clear, by " + lifts[0]);
        }
    }

    @Test
    void aTurretTouchingTheHullStaysFixed() {
        assertTrue(ShipHulls.turretsOf(hull(5, true), "test").isEmpty());
    }

    /**
     * A placed missile and jet are found by their markers: the missile's placeholder for the real one, the jet whole as its
     * builder built it (its tailplanes, touching it only at corners, too), plus a block its builder added.
     */
    @Test
    void missilesAndJetsAreFoundTheJetAsBuilt() {
        List<ShipHulls.Part> parts = new ArrayList<>(hull(5, false));
        for (ShipHulls.Part p : rafasconquest.content.ShipPartItemTestAccess.missile(Direction.NORTH)) {
            parts.add(new ShipHulls.Part(p.x() + 8, p.y() + 5, p.z() + 8, p.state()));
        }
        List<ShipHulls.Part> jetBuilt = new ArrayList<>();
        for (ShipHulls.Part p : rafasconquest.content.ShipPartItemTestAccess.jet(Direction.EAST)) {
            jetBuilt.add(new ShipHulls.Part(p.x() - 2, p.y() + 5, p.z() - 9, p.state()));
        }
        int top = jetBuilt.stream().mapToInt(ShipHulls.Part::y).max().orElseThrow();
        ShipHulls.Part added = jetBuilt.stream().filter(p -> p.y() == top).findFirst().orElseThrow();
        jetBuilt.add(new ShipHulls.Part(added.x(), top + 1, added.z(), PLANKS)); // its builder's own touch
        parts.addAll(jetBuilt);
        List<ShipHulls.Rack> racks = ShipHulls.racksOf(parts, "test");
        assertEquals(2, racks.size());
        ShipHulls.Rack missile = racks.stream().filter(r -> !r.jet()).findFirst().orElseThrow();
        ShipHulls.Rack jet = racks.stream().filter(ShipHulls.Rack::jet).findFirst().orElseThrow();
        assertEquals(ShipHulls.MISSILE_HEIGHT, missile.cells().size());
        assertEquals(Direction.EAST, jet.facing());
        assertEquals(Math.PI / 2, jet.nose(), 1e-9);
        assertEquals(jetBuilt.size(), jet.cells().size(), "the whole jet as built, nothing of the deck");
        List<List<ShipHulls.Part>> cut = ShipHulls.cut(new ArrayList<>(parts), racks.stream().map(ShipHulls.Rack::cells).toList());
        assertEquals(jetBuilt.size(), ShipHulls.body(jet, racks, cut).size(), "its body its own blocks");
        assertTrue(ShipHulls.body(jet, racks, cut).stream().anyMatch(p -> p.y() == top + 1), "with its builder's block");
        for (ShipHulls.Part p : ShipHulls.missileParts(missile)) {
            assertTrue(missile.cells().contains(BlockPos.asLong(p.x(), p.y(), p.z())));
        }
        assertEquals(1, ShipHulls.turretsOf(parts, "test").size(), "the turret still found beside them");
        // Re-centred for a body built on its own (a jet rebuilt in flight).
        List<ShipHulls.Part> centred = ShipHulls.centred(ShipHulls.body(jet, racks, cut));
        assertEquals(0, centred.stream().mapToInt(ShipHulls.Part::y).min().orElseThrow());
    }

    /** Rest bearings as AirTurrets takes them: 0 over the bow (+z), pi aft, +x (its left) a quarter turn. */
    @Test
    void restYaws() {
        assertEquals(0, new ShipHulls.Turret(0, 0, 0, Direction.SOUTH, false, java.util.Set.of(), Direction.UP).restYaw(), 1e-9);
        assertEquals(Math.PI, new ShipHulls.Turret(0, 0, 0, Direction.NORTH, false, java.util.Set.of(), Direction.UP).restYaw(), 1e-9);
        assertEquals(Math.PI / 2, new ShipHulls.Turret(0, 0, 0, Direction.EAST, false, java.util.Set.of(), Direction.UP).restYaw(), 1e-9);
    }
}
