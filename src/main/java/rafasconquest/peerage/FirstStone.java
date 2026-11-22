package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import rafasconquest.content.ConquestContent;
import rafasconquest.core.Barracks;
import rafasconquest.core.CityPlates;
import rafasconquest.core.Countryside;
import rafasconquest.core.SeatCities;
import rafasconquest.core.TitleMap;
import rafasconquest.data.SaveGuard;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.worldgen.BarracksPiece;
import rafasconquest.worldgen.ConquestRuntime;
import rafasconquest.worldgen.GoldChurchPiece;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Cities founded at The First Stone, in a county with no city: a one-plate (32 × 32) plot round the stone, walled in
 * stone bricks, a gold church and a barracks in its middle; the founder holds the county. Kept here, off the world map,
 * so worldgen never builds a seat city for them. A nation's claim on the land, or cities within two counties, are
 * written down for events later.
 */
public final class FirstStone extends SavedData {
    private static final String NAME = "rafasconquest_founded_cities";
    /** Other cities this many counties away or nearer are too close. */
    static final int CLOSE_COUNTIES = 2;

    /**
     * A founded city: its middle, its plot's floor, the county seat province it holds, its stone, who founded it, the
     * nation owning the land then (or null), and the seat provinces of the cities too close then.
     */
    record Founded(int x, int z, int plateY, int province, BlockPos stone, UUID founder, @Nullable UUID nation, int[] tooClose) {
        SeatCities.City city() {
            return FirstStone.city(x, z, province);
        }

        /** Its walled plot {minX, minZ, maxX, maxZ}. */
        int[] plot() {
            return new int[]{x - CityPlates.PLATE / 2, z - CityPlates.PLATE / 2, x + CityPlates.PLATE / 2 - 1, z + CityPlates.PLATE / 2 - 1};
        }

        CityPlates plates() {
            int[] p = plot();
            return new CityPlates(p[0], p[1], CityPlates.PLATE, plateY, p, null, null);
        }
    }

    private final List<Founded> founded = new ArrayList<>();

    /** A founded city as the rest of the game sees one: a county Town of one district. */
    public static SeatCities.City city(int x, int z, int province) {
        return new SeatCities.City(x, z, 1, TitleMap.Tier.COUNTY, province);
    }

    static FirstStone get(MinecraftServer server) {
        return SaveGuard.get(server, NAME, FirstStone::new, FirstStone::load);
    }

    @Nullable
    static Founded founded(MinecraftServer server, int province) {
        return get(server).founded.stream().filter(f -> f.province() == province).findFirst().orElse(null);
    }

    /** What founding at a spot means: its county's seat, why it can't be done (or null), the nation owning it, the cities too close. */
    private record Survey(int seat, String title, @Nullable String problem, @Nullable BaseMap.Nation nation, List<Integer> close) {
    }

    private static Survey survey(MinecraftServer server, BlockPos pos) {
        BaseMap map = ConquestRuntime.map();
        int province = map == null ? -1 : map.provinceIndexAt(pos.getX(), pos.getZ());
        if (province < 0 || map.titles().county()[province] < 0) {
            return new Survey(-1, "No county", "This stone stands in no county.", null, List.of());
        }
        TitleMap t = map.titles();
        int county = t.county()[province];
        int seat = t.countySeat()[county];
        String title = map.titleName(TitleMap.Tier.COUNTY, seat);
        List<SeatCities.City> cities = new ArrayList<>(map.cities());
        get(server).founded.forEach(f -> cities.add(f.city()));
        if (cities.stream().anyMatch(c -> t.county()[c.province()] == county)) {
            return new Survey(seat, title, "The " + title + " already has a city.", null, List.of());
        }
        if (server.overworld() != null && pos.getY() - 1 <= server.overworld().getMinBuildHeight()) {
            return new Survey(seat, title, "The stone is too low.", null, List.of());
        }
        Set<Integer> near = near(map, county);
        List<Integer> close = cities.stream().filter(c -> near.contains(t.county()[c.province()])).map(SeatCities.City::province).toList();
        return new Survey(seat, title, null, map.holderOf(province), close);
    }

    private static BaseMap neighboursOf;
    private static List<Set<Integer>> countyNeighbours;

    /** The counties within {@link #CLOSE_COUNTIES} of {@code county}, itself included. */
    private static synchronized Set<Integer> near(BaseMap map, int county) {
        if (neighboursOf != map) {
            TitleMap t = map.titles();
            List<TreeSet<Integer>> adjacent = Countryside.adjacency(map.grid(), map.centres().size());
            countyNeighbours = new ArrayList<>();
            for (int c = 0; c < t.counties(); c++) {
                countyNeighbours.add(new HashSet<>());
            }
            for (int p = 0; p < adjacent.size(); p++) {
                for (int q : adjacent.get(p)) {
                    int a = t.county()[p];
                    int b = t.county()[q];
                    if (a >= 0 && b >= 0 && a != b) {
                        countyNeighbours.get(a).add(b);
                    }
                }
            }
            neighboursOf = map;
        }
        Map<Integer, Integer> steps = new HashMap<>(Map.of(county, 0));
        ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(county));
        while (!queue.isEmpty()) {
            int c = queue.poll();
            if (steps.get(c) < CLOSE_COUNTIES) {
                for (int n : countyNeighbours.get(c)) {
                    if (steps.putIfAbsent(n, steps.get(c) + 1) == null) {
                        queue.add(n);
                    }
                }
            }
        }
        return steps.keySet();
    }

    /** A player right-clicks a first stone: The First Stone UI, or, once its city is founded, that city's manager for its lord. */
    public static void use(ServerPlayer player, BlockPos pos) {
        FirstStone data = get(player.server);
        Founded f = data.founded.stream().filter(c -> c.stone().equals(pos)).findFirst().orElse(null);
        BaseMap map = ConquestRuntime.map();
        if (f != null) {
            String name = map == null ? "the city" : map.names().get(f.province());
            if (Peerage.get(player.server).of(player.getUUID()).hold == f.province()) {
                ConquestNetwork.cityOpen(player, new ConquestNetwork.CityOpen(f.x(), f.z(), f.province(), name));
            } else {
                player.sendSystemMessage(Component.literal("The first stone of " + name + ". Only its lord may manage it."));
            }
            return;
        }
        Survey s = survey(player.server, pos);
        ConquestNetwork.firstStone(player, new ConquestNetwork.FirstStoneView(pos, s.title(), s.problem() == null ? "" : s.problem(),
                s.nation() == null ? "" : s.nation().name(), s.close().stream().map(p -> map.names().get(p)).toList()));
    }

    /** A player founds a city at the first stone at {@code pos}, if one may stand there. */
    public static void found(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.server.overworld();
        if (player.level() != level || player.distanceToSqr(pos.getCenter()) > 64 || !level.getBlockState(pos).is(ConquestContent.FIRST_STONE.get())) {
            return;
        }
        FirstStone data = get(player.server);
        if (data.founded.stream().anyMatch(c -> c.stone().equals(pos))) {
            return;
        }
        Survey s = survey(player.server, pos);
        if (s.problem() != null) {
            player.sendSystemMessage(Component.literal(s.problem()));
            return;
        }
        Founded f = new Founded(pos.getX(), pos.getZ(), pos.getY() - 1, s.seat(), pos.immutable(), player.getUUID(),
                s.nation() == null ? null : s.nation().id(), s.close().stream().mapToInt(Integer::intValue).toArray());
        build(level, f);
        data.founded.add(f);
        data.setDirty();
        Peerage peerage = Peerage.get(player.server);
        peerage.release(player.getUUID());
        peerage.grant(player.getUUID(), f.province(), -1, null);
        player.sendSystemMessage(Component.literal("You founded a city in the " + s.title() + ". Right-click the stone to manage it."));
    }

    /** Levels the plot, walls it (a gateway west), and puts the gold church and the barracks in its middle. */
    private static void build(ServerLevel level, Founded f) {
        int[] p = f.plot();
        int y = f.plateY();
        BlockState stone = level.getBlockState(f.stone());
        BlockState bricks = Blocks.STONE_BRICKS.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = p[0]; x <= p[2]; x++) {
            for (int z = p[1]; z <= p[3]; z++) {
                CityStock.level(level, x, z, y);
                boolean edge = x == p[0] || x == p[2] || z == p[1] || z == p[3];
                boolean gate = x == p[0] && Math.abs(z - f.z()) <= 1;
                if (edge && !gate) {
                    for (int up = 1; up <= 3; up++) {
                        level.setBlock(pos.set(x, y + up, z), bricks, 2);
                    }
                }
            }
        }
        // Two 14-block plots side by side across the middle, the stone in the gap between them.
        int plotZ = f.z() - rafasconquest.core.CityLayout.PLOT_SIZE / 2;
        build(level, new GoldChurchPiece(f.x() - 1 - rafasconquest.core.CityLayout.PLOT_SIZE, plotZ, y));
        build(level, new BarracksPiece(new Barracks(f.x() + 1, plotZ), y));
        level.setBlock(f.stone(), stone, 3);
    }

    private static void build(ServerLevel level, StructurePiece piece) {
        var box = piece.getBoundingBox();
        piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(), box,
                new ChunkPos(box.minX() >> 4, box.minZ() >> 4), box.getCenter());
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Founded f : founded) {
            CompoundTag one = new CompoundTag();
            one.putInt("x", f.x());
            one.putInt("z", f.z());
            one.putInt("plateY", f.plateY());
            one.putInt("province", f.province());
            one.put("stone", NbtUtils.writeBlockPos(f.stone()));
            one.putUUID("founder", f.founder());
            if (f.nation() != null) {
                one.putUUID("nation", f.nation());
            }
            one.putIntArray("tooClose", f.tooClose());
            list.add(one);
        }
        tag.put("founded", list);
        return tag;
    }

    private static FirstStone load(CompoundTag tag) {
        FirstStone data = new FirstStone();
        for (Tag t : tag.getList("founded", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            data.founded.add(new Founded(one.getInt("x"), one.getInt("z"), one.getInt("plateY"), one.getInt("province"),
                    NbtUtils.readBlockPos(one, "stone").orElse(BlockPos.ZERO), one.getUUID("founder"),
                    one.hasUUID("nation") ? one.getUUID("nation") : null, one.getIntArray("tooClose")));
        }
        return data;
    }
}
