package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import rafasconquest.core.SeatCities;
import rafasconquest.peerage.CityStock.District;
import rafasconquest.peerage.CityStock.Good;

import java.util.HashMap;
import java.util.Map;

/**
 * What districts make, Victoria 3's production methods: each food, extraction or industrial district picks one. A
 * fully staffed plate makes {@link Method#out} a day, fewer workers less in step; an industrial method uses its
 * inputs and makes less in step with what it lacks. Food and extraction output follows the land round the city.
 */
public final class Production {
    /** What a method's output follows in the land round the city. */
    public enum Land {
        NONE("—"), FARM("Fertile land"), FISH("Water"), FOREST("Forest"), QUARRY("Stony hills"), MINE("Mountains");

        public final String label;

        Land(String label) {
            this.label = label;
        }
    }

    /** shortcut: placeholder amounts (user's go-ahead 2026-11-24): 20 a raw plate, 10 from 10 (+5) an industrial one. */
    public enum Method {
        FARMS("Farms", District.FOOD, Good.GRAIN, 20, Land.FARM),
        FISHERY("Fishery", District.FOOD, Good.FISH, 20, Land.FISH),
        PASTURES("Pastures", District.FOOD, Good.MEAT, 20, Land.FARM),
        LOGGING("Logging", District.EXTRACTION, Good.WOOD, 20, Land.FOREST),
        QUARRY("Quarry", District.EXTRACTION, Good.STONE, 20, Land.QUARRY),
        IRON_MINE("Iron mine", District.EXTRACTION, Good.IRON, 20, Land.MINE),
        COAL_MINE("Coal mine", District.EXTRACTION, Good.COAL, 20, Land.MINE),
        WEAVERS("Weavers", District.INDUSTRIAL, Good.CLOTH, 10, Land.NONE, Good.GRAIN, 10),
        SMITHY("Smithy", District.INDUSTRIAL, Good.TOOLS, 10, Land.NONE, Good.IRON, 10, Good.COAL, 5),
        ARMOURY("Armoury", District.INDUSTRIAL, Good.WEAPONS, 10, Land.NONE, Good.IRON, 10, Good.WOOD, 5),
        POWDER("Powder works", District.INDUSTRIAL, Good.AMMUNITION, 10, Land.NONE, Good.COAL, 10, Good.IRON, 5),
        CARPENTERS("Carpenters", District.INDUSTRIAL, Good.FURNITURE, 10, Land.NONE, Good.WOOD, 10),
        TAILORS("Tailors", District.INDUSTRIAL, Good.CLOTHES, 10, Land.NONE, Good.CLOTH, 10),
        BREWERY("Brewery", District.INDUSTRIAL, Good.LIQUOR, 10, Land.NONE, Good.GRAIN, 10),
        JEWELLERS("Jewellers", District.INDUSTRIAL, Good.JEWELLERY, 10, Land.NONE, Good.IRON, 10, Good.STONE, 5);

        public final String label;
        public final District district;
        public final Good good;
        /** Made a day by a fully staffed plate on average land. */
        public final int out;
        public final Land land;
        /** Used a day by a fully staffed plate: goods and amounts. */
        public final Good[] inputs;
        public final int[] amounts;

        Method(String label, District district, Good good, int out, Land land, Object... in) {
            this.label = label;
            this.district = district;
            this.good = good;
            this.out = out;
            this.land = land;
            inputs = new Good[in.length / 2];
            amounts = new int[in.length / 2];
            for (int i = 0; i < inputs.length; i++) {
                inputs[i] = (Good) in[2 * i];
                amounts[i] = (Integer) in[2 * i + 1];
            }
        }

        /** The methods a district kind may pick (none for housing and logistics). */
        public static java.util.List<Method> of(District d) {
            return java.util.Arrays.stream(values()).filter(m -> m.district == d).toList();
        }
    }

    private Production() {
    }

    /**
     * One district's day: {@code built} plates staffed by {@code staff} workers, on land worth {@code landPct}%, with
     * {@code goods} in store. Takes its inputs from {@code goods} and returns what it made.
     */
    static int day(Method m, int built, int staff, int landPct, int[] goods) {
        if (built <= 0 || staff <= 0) {
            return 0;
        }
        double work = Math.min(1.0, staff / (double) (built * CityStock.STAFF_PER_TILE)) * built;
        double share = 1.0; // the part of the work its inputs allow
        for (int i = 0; i < m.inputs.length; i++) {
            double need = m.amounts[i] * work;
            share = Math.min(share, goods[m.inputs[i].ordinal()] / need);
        }
        for (int i = 0; i < m.inputs.length; i++) {
            goods[m.inputs[i].ordinal()] -= (int) Math.ceil(m.amounts[i] * work * share);
        }
        return (int) Math.round(m.out * work * share * landPct / 100.0);
    }

    /** Each city's land, as % by {@link Land} ordinal; read once from its biomes. */
    private static final Map<Integer, int[]> LAND = new HashMap<>();

    /**
     * The land round a city: its biomes on an 11 × 11 grid 32 blocks apart, each method's output 50–150% of average.
     * Biomes come from the generator where chunks are not loaded, so this loads none.
     */
    static int[] land(ServerLevel level, SeatCities.City c) {
        return LAND.computeIfAbsent(c.province(), p -> {
            int n = 0;
            int forest = 0;
            int hills = 0;
            int water = 0;
            int plains = 0;
            int harsh = 0;
            for (int i = -5; i <= 5; i++) {
                for (int j = -5; j <= 5; j++) {
                    Holder<Biome> b = level.getBiome(new BlockPos(c.x() + i * 32, level.getSeaLevel(), c.z() + j * 32));
                    n++;
                    forest += b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_JUNGLE) ? 1 : 0;
                    hills += b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL) || b.is(BiomeTags.IS_BADLANDS) ? 1 : 0;
                    water += b.is(BiomeTags.IS_RIVER) || b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH) ? 1 : 0;
                    plains += b.is(net.neoforged.neoforge.common.Tags.Biomes.IS_PLAINS) || b.is(BiomeTags.IS_SAVANNA) ? 1 : 0;
                    harsh += b.is(net.neoforged.neoforge.common.Tags.Biomes.IS_DESERT) || b.is(net.neoforged.neoforge.common.Tags.Biomes.IS_SNOWY) ? 1 : 0;
                }
            }
            return land(forest / (double) n, hills / (double) n, water / (double) n, plains / (double) n, harsh / (double) n, c.harbour() >= 0);
        });
    }

    /** The land's worth from the shares of forest, hills, water, open plains and desert or snow round a city. */
    static int[] land(double forest, double hills, double water, double plains, double harsh, boolean port) {
        int[] pct = new int[Land.values().length];
        pct[Land.NONE.ordinal()] = 100;
        pct[Land.FARM.ordinal()] = pct(1 + 0.5 * plains - 0.5 * harsh);
        pct[Land.FISH.ordinal()] = pct(port ? 1 + 0.5 * water : water > 0.05 ? 1 : 0.5);
        pct[Land.FOREST.ordinal()] = pct(0.5 + forest);
        pct[Land.QUARRY.ordinal()] = pct(0.75 + hills);
        pct[Land.MINE.ordinal()] = pct(0.5 + hills);
        return pct;
    }

    private static int pct(double f) {
        return (int) Math.round(Mth.clamp(f, 0.5, 1.5) * 100);
    }

    /** Per world. */
    static void clear() {
        LAND.clear();
    }
}
