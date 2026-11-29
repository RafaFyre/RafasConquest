package rafasconquest.peerage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import rafasconquest.core.CityLayout;
import rafasconquest.core.CityPlates;
import rafasconquest.core.CityTerrain;
import rafasconquest.core.SeatCities;
import rafasconquest.data.SaveGuard;
import rafasconquest.style.CityStyles;
import rafasconquest.map.BaseMap;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.worldgen.CityGridBuilder;
import rafasconquest.worldgen.ConquestRuntime;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Each city's stockpile in the city manager, and the ground flattened round it ({@link CityPlates}), saved with the
 * world. A flattening order pays its gold at once and holds its workers until its plates are flat: the server levels
 * them a few columns a tick, a plate at a time.
 */
public final class CityStock extends SavedData {
    private static final String NAME = "rafasconquest_city_stock";
    public static final int FLATTEN_GOLD = 4;
    public static final int FLATTEN_WORKERS = 25;
    /** Columns levelled each tick, across all cities. */
    private static final int COLUMNS_PER_TICK = 128;

    public enum Resource {
        POPULATION("Population", false), WORKERS("Workers", false), HOUSING("Housing", false), FOOD("Food", true),
        LUXURY("Luxury goods", true), RAW("Raw materials", true), HIGH_GRADE("High grade materials", true), GOLD("Gold", false);

        public final String label;
        /** Kept in the city's stockpile, up to its {@link #capacity}. */
        public final boolean stored;

        Resource(String label, boolean stored) {
            this.label = label;
            this.stored = stored;
        }
    }

    /**
     * The goods a city keeps, each feeding one stored {@link Resource} group: converted into it by order, or each
     * morning when set to convert by itself. Building and the like spend the groups, never the goods.
     */
    public enum Good {
        GRAIN("Grain", Resource.FOOD, 5), FISH("Fish", Resource.FOOD, 6), MEAT("Meat", Resource.FOOD, 8),
        WOOD("Wood", Resource.RAW, 5), STONE("Stone", Resource.RAW, 4), IRON("Iron", Resource.RAW, 10), COAL("Coal", Resource.RAW, 8),
        CLOTH("Cloth", Resource.HIGH_GRADE, 12), TOOLS("Tools", Resource.HIGH_GRADE, 25), WEAPONS("Weapons", Resource.HIGH_GRADE, 30),
        AMMUNITION("Ammunition", Resource.HIGH_GRADE, 20),
        FURNITURE("Furniture", Resource.LUXURY, 25), CLOTHES("Clothes", Resource.LUXURY, 20), LIQUOR("Wine and liquor", Resource.LUXURY, 15),
        JEWELLERY("Jewellery", Resource.LUXURY, 60);

        public final String label;
        public final Resource group;
        /** Its price in copper. shortcut: fixed placeholder prices until markets move them (stage 4). */
        public final int price;

        Good(String label, Resource group, int price) {
            this.label = label;
            this.group = group;
            this.price = price;
        }

        public boolean food() {
            return group == Resource.FOOD;
        }
    }

    /** shortcut: every good starts at this until districts produce them (stage 2). */
    private static final int START_GOOD = 100;
    /** Gold each built district plate and special building costs every morning. shortcut: one placeholder rate for all. */
    public static final int UPKEEP = 1;
    /** Actions on goods from the city manager: convert now, or switch converting each morning. */
    public static final char CONVERT = 'c';
    public static final char AUTO = 'a';
    /** Great House owners counted in the city's people for each built district plate. shortcut: placeholder until ownership (stage 5). */
    static final int OWNERS = 10;

    public static final int DISTRICT_GOLD = 40;
    public static final int DISTRICT_RAW = 200;

    /** What a district is for. Its buildings are vanilla plains village houses rebuilt wholly in the district's own block. */
    public enum District {
        HOUSING("Housing", 0xC08A50, Blocks.BLUE_WOOL, Blocks.BLUE_WOOL, Blocks.BLUE_WOOL,
                "small_house_1", "small_house_2", "small_house_3", "small_house_4", "small_house_5", "small_house_6",
                "small_house_7", "small_house_8", "medium_house_1", "medium_house_2", "big_house_1"),
        FOOD("Food", 0x78B040, Blocks.PRISMARINE, Blocks.PRISMARINE_STAIRS, Blocks.PRISMARINE_SLAB,
                "butcher_shop_1", "butcher_shop_2", "shepherds_house_1", "fisher_cottage_1", "animal_pen_1", "animal_pen_2",
                "small_farm_1", "large_farm_1"),
        EXTRACTION("Extraction", 0x9A9A9A, Blocks.YELLOW_GLAZED_TERRACOTTA, Blocks.YELLOW_GLAZED_TERRACOTTA, Blocks.YELLOW_GLAZED_TERRACOTTA,
                "masons_house_1", "tool_smith_1", "medium_house_1", "medium_house_2", "tannery_1"),
        INDUSTRIAL("Industrial", 0xB85A30, Blocks.BRICKS, Blocks.BRICK_STAIRS, Blocks.BRICK_SLAB,
                "armorer_house_1", "tool_smith_1", "weaponsmith_1", "masons_house_1", "tannery_1", "fletcher_house_1"),
        LOGISTICS("Logistics", 0x4A88C8, Blocks.CYAN_WOOL, Blocks.CYAN_WOOL, Blocks.CYAN_WOOL,
                "cartographer_1", "library_1", "library_2", "stable_1", "stable_2");

        public final String label;
        public final int rgb;
        final Block full;
        final Block stairs;
        final Block slab;
        /** Vanilla pieces, as {@code minecraft:village/plains/houses/plains_<name>}. */
        final String[] vanilla;

        District(String label, int rgb, Block full, Block stairs, Block slab, String... vanilla) {
            this.label = label;
            this.rgb = rgb;
            this.full = full;
            this.stairs = stairs;
            this.slab = slab;
            this.vanilla = vanilla;
        }

        /** A vanilla piece's block in this district's material: every block but air, stairs and slabs keeping their shape where the material has them. */
        BlockState material(BlockState s) {
            if (s.isAir()) {
                return s;
            }
            if (s.getBlock() instanceof StairBlock) {
                return stairs.withPropertiesOf(s);
            }
            if (s.getBlock() instanceof SlabBlock) {
                return slab.withPropertiesOf(s);
            }
            return full.defaultBlockState();
        }
    }

    /** shortcut: every city starts with this placeholder stockpile and nothing produces yet; real numbers come with districts. */
    private static final int[] START = {1000, 250, 0, 0, 0, 1000, 0, 200};

    /** One city's: its stockpile (by {@link Resource} ordinal), its flat plates, those still being levelled (first one now). */
    static final class Stock {
        final int[] res = START.clone();
        /** Each {@link Good} kept, by ordinal; the goods converting each morning, as bits by ordinal. */
        final int[] goods = new int[Good.values().length];
        int auto;
        /** The treasury's copper beyond its whole gold ({@code res[GOLD]}): 0–99. */
        int copper;

        {
            java.util.Arrays.fill(goods, START_GOOD);
        }

        /** The treasury in copper (negative in debt). */
        long treasury() {
            return (long) res[Resource.GOLD.ordinal()] * Coins.GOLD + copper;
        }

        void treasury(long c) {
            res[Resource.GOLD.ordinal()] = (int) Math.floorDiv(c, Coins.GOLD);
            copper = (int) Math.floorMod(c, Coins.GOLD);
        }

        /** Gold owed each morning: {@link #UPKEEP} for each built district plate and special building. */
        int upkeep() {
            long built = districts.keySet().stream().filter(k -> !building.containsKey(k)).count()
                    + java.util.stream.IntStream.range(0, specials.size()).filter(i -> !specialBuilding.containsKey(i)).count();
            return (int) built * UPKEEP;
        }

        /** Moves all of {@code g} it can into its group, up to the city's store; how much moved. */
        int convert(Good g) {
            int i = g.group.ordinal();
            int moved = Math.max(0, Math.min(goods[g.ordinal()], capacity(this) - res[i]));
            goods[g.ordinal()] -= moved;
            res[i] += moved;
            return moved;
        }
        final Set<Long> flat = new LinkedHashSet<>();
        final List<Long> pending = new ArrayList<>();
        /** Districts by plate, as {@link District} ordinals. */
        final Map<Long, Integer> districts = new java.util.LinkedHashMap<>();
        /** The level of each height tile ({@link CityPlates#tileAt}) of the flat and levelling plates. */
        final Map<Long, Integer> heights = new HashMap<>();

        /** The level of the ground under (x, z): the city's own over its box. */
        int heightAt(CityPlates p, double x, double z) {
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            return p.inBoxArea(bx, bz) ? p.plateY() : heights.getOrDefault(p.tileAt(bx, bz), p.plateY());
        }
        /** Main roads, {x1, z1, x2, z2} ({@link CityPlates}). */
        final List<int[]> roads = new ArrayList<>();
        /** Special buildings put down: their files, footprints {minX, minZ, maxX, maxZ} and quarter turns. */
        final List<Special> specials = new ArrayList<>();

        List<int[]> boxes() {
            return specials.stream().map(Special::box).toList();
        }
        /** Columns of the first pending plate already levelled; not saved, so a restart levels it again from the start. */
        int column;
        /** District plates and special buildings (by index) still going up: ticks left. */
        final Map<Long, Integer> building = new HashMap<>();
        final Map<Integer, Integer> specialBuilding = new HashMap<>();
        /** Workers staffing each built district plate and special building (by index). */
        final Map<Long, Integer> staff = new HashMap<>();
        final Map<Integer, Integer> specialStaff = new HashMap<>();
        /** {@link CityIdeas}: ideas developed (ids), ways researched and decreed (keys), and the idea or way in hand, if any. */
        final Set<String> developed = new LinkedHashSet<>();
        final Set<String> researched = new LinkedHashSet<>();
        final Set<String> decreed = new LinkedHashSet<>();
        @Nullable
        String task;
        int taskLeft;
        int taskTotal;
        /** {@link CityApproval}: each group's approval and fervour (by {@link rafasconquest.people.CityFactions#ALL} index), the ultimatum's ticks left (-1: none), riots. */
        final int[] approval = filled(CityApproval.START);
        final int[] fervour = filled(0);
        int ultimatum = -1;
        boolean riots;
        /** Each district plate's {@link Production.Method} (ordinal); a district works by its first plate's. */
        final Map<Long, Integer> methods = new HashMap<>();

        /** The method of the district holding {@code plate}: its first plate's, else the first its kind may pick; null for housing and logistics. */
        @Nullable
        Production.Method method(long plate) {
            List<Production.Method> may = Production.Method.of(District.values()[districts.get(plate)]);
            if (may.isEmpty()) {
                return null;
            }
            Integer m = methods.get(group(plate).get(0));
            return m != null && m >= 0 && m < Production.Method.values().length && may.contains(Production.Method.values()[m])
                    ? Production.Method.values()[m] : may.get(0);
        }

        /**
         * One day's work of every district, raw ones first so their goods feed industry the same day: the goods it
         * leaves (from {@code goods}, changed in place).
         */
        void produce(int[] land, int[] goods) {
            produce(land, goods, null);
        }

        /**
         * The same, adding to {@code income} (copper by community, if given) what each district's work adds: the
         * value of what it made less that of what it used, {@link Pops#WAGE_SHARE} to its workers and the rest to the
         * Great Houses who own it.
         */
        void produce(int[] land, int[] goods, @Nullable long[] income) {
            List<List<Long>> groups = new ArrayList<>();
            Set<Long> seen = new java.util.HashSet<>();
            for (long k : districts.keySet()) {
                if (seen.add(k)) {
                    List<Long> g = group(k);
                    seen.addAll(g);
                    if (method(k) != null) {
                        groups.add(g);
                    }
                }
            }
            groups.sort(java.util.Comparator.comparingInt(g -> method(g.get(0)).inputs.length));
            int cap = capacity(this);
            for (List<Long> g : groups) {
                Production.Method m = method(g.get(0));
                int built = (int) g.stream().filter(k -> !building.containsKey(k)).count();
                int staffed = g.stream().mapToInt(k -> staff.getOrDefault(k, 0)).sum();
                long used = 0;
                for (Good in : m.inputs) {
                    used -= (long) goods[in.ordinal()] * in.price;
                }
                int made = Production.day(m, built, staffed, land[m.land.ordinal()], goods);
                for (Good in : m.inputs) {
                    used += (long) goods[in.ordinal()] * in.price; // now minus what it used
                }
                goods[m.good.ordinal()] = Math.max(goods[m.good.ordinal()], Math.min(cap, goods[m.good.ordinal()] + made));
                long added = Math.max(0, (long) made * m.good.price + used);
                if (income != null && added > 0) {
                    long wages = Math.round(added * Pops.WAGE_SHARE);
                    income[community(District.values()[districts.get(g.get(0))])] += wages;
                    income[Pops.GREAT_HOUSES] += added - wages;
                }
            }
        }

        /** The community a district's workers belong to. */
        static int community(District d) {
            return switch (d) {
                case EXTRACTION -> Pops.HEDGEFOLK;
                case INDUSTRIAL -> Pops.ARTIFICERS;
                case LOGISTICS -> 1;
                default -> Pops.PEASANTRY;
            };
        }

        /** People living in the city: its own count, from the realm's figure the first time. */
        int pop;
        /** The homes the city had before any housing district: its first population. */
        int popBase;
        /** Each community's savings in copper, and its standard of living in tenths (-1: no one), by {@link Pops} index. */
        final long[] wealth = new long[Pops.COMMUNITIES];
        final int[] sol = {-1, -1, -1, -1, -1, -1};

        int population(SeatCities.City c) {
            if (pop <= 0 && popBase <= 0) {
                pop = popBase = rafasconquest.people.RealmPlanner.population(c);
            }
            return pop;
        }

        /** Homes: the first population, and {@link #HOMES} for each built housing plate. */
        int housing(SeatCities.City c) {
            population(c);
            return popBase + HOMES * (int) districts.entrySet().stream()
                    .filter(e -> e.getValue() == District.HOUSING.ordinal() && !building.containsKey(e.getKey())).count();
        }

        /** A city's workforce: half its people. */
        int workforce(SeatCities.City c) {
            return population(c) / 2;
        }

        /**
         * A morning's living: the treasury pays each community what its work earned (a flat wage where the work makes
         * nothing to sell), each buys its basket from the goods, paying the treasury; its standard of living moves its
         * approval and the city grows or shrinks to it; staff the city can no longer find are let go.
         */
        void live(SeatCities.City c, int[] land) {
            long[] income = new long[Pops.COMMUNITIES];
            produce(land, goods, income);
            staff.forEach((k, n) -> {
                Integer d = districts.get(k);
                if (d != null && Production.Method.of(District.values()[d]).isEmpty()) {
                    income[community(District.values()[d])] += (long) n * Pops.CITY_WAGE;
                }
            });
            income[Pops.LEARNED] += (long) specialStaff.values().stream().mapToInt(Integer::intValue).sum() * Pops.CITY_WAGE;
            long paid = 0;
            for (int k = 0; k < Pops.COMMUNITIES; k++) {
                wealth[k] += income[k];
                paid -= income[k];
            }
            int[] people = people(c);
            int idle = Math.max(0, freeWorkers(c));
            long hungry = 0;
            long eaters = 0;
            for (int k = 0; k < Pops.COMMUNITIES; k++) {
                int n = people[k] - (k == Pops.PEASANTRY ? idle : 0);
                Pops.Shop shop = Pops.shop(k, n, wealth[k], goods);
                wealth[k] -= shop.paid();
                paid += shop.paid();
                int all = people[k];
                sol[k] = all == 0 ? -1 : (int) Math.round(((long) shop.sol() * n + (long) Pops.SUBSISTENCE * (all - n)) / (double) all);
                hungry += Math.round(n * (1 - shop.fed()));
                eaters += n;
            }
            treasury(treasury() + paid);
            int[] nudges = Pops.nudges(sol, approval.length);
            for (int g = 0; g < approval.length; g++) {
                approval[g] = Mth.clamp(approval[g] + nudges[g], 0, 100);
            }
            int total = java.util.Arrays.stream(people).sum();
            long weighted = 0;
            for (int k = 0; k < Pops.COMMUNITIES; k++) {
                weighted += (long) Math.max(0, sol[k]) * people[k];
            }
            int average = total == 0 ? Pops.SUBSISTENCE : (int) (weighted / total);
            int now = population(c);
            if (eaters > 0 && hungry * 2 > eaters) { // over half go hungry
                pop = now - Math.max(1, now * 3 / 100);
            } else if (average < 30) {
                pop = now - Math.max(1, now / 100);
            } else if (average >= 60 && now < housing(c)) {
                pop = Math.min(housing(c), now + Math.max(1, now / 100));
            }
            pop = Math.max(1, pop);
            int excess = busyWorkers() - workforce(c);
            for (Map<?, Integer> m : excess > 0 ? List.of(staff, specialStaff) : List.<Map<?, Integer>>of()) { // too few people left: staff go first
                for (Map.Entry<?, Integer> e : m.entrySet()) {
                    int cut = Math.min(excess, e.getValue());
                    e.setValue(e.getValue() - cut);
                    excess -= cut;
                }
                m.values().removeIf(v -> v == 0);
            }
        }

        /**
         * The city's workers by community (the first six groups of {@link rafasconquest.people.CityFactions#ALL}):
         * food and housing staff and the idle are Peasantry, extraction Hedgefolk, industry Artificers, logistics the
         * Merchant Guilds, special buildings' staff the Learned; the Great Houses own the districts, {@link #OWNERS} a plate.
         */
        int[] people(SeatCities.City c) {
            int[] p = new int[6];
            staff.forEach((k, n) -> {
                Integer d = districts.get(k);
                p[d == null ? 0 : switch (District.values()[d]) {
                    case EXTRACTION -> 5;
                    case INDUSTRIAL -> 3;
                    case LOGISTICS -> 1;
                    default -> 0;
                }] += n;
            });
            p[4] += specialStaff.values().stream().mapToInt(Integer::intValue).sum();
            p[2] += (int) districts.keySet().stream().filter(k -> !building.containsKey(k)).count() * OWNERS;
            p[0] += Math.max(0, freeWorkers(c));
            return p;
        }

        private static int[] filled(int v) {
            int[] a = new int[rafasconquest.people.CityFactions.ALL.size()];
            java.util.Arrays.fill(a, v);
            return a;
        }

        /** Workers taken: levelling plates, builders, and those staffing districts and buildings. */
        int busyWorkers() {
            return pending.size() * FLATTEN_WORKERS + (building.size() + specialBuilding.size()) * BUILD_WORKERS
                    + staff.values().stream().mapToInt(Integer::intValue).sum() + specialStaff.values().stream().mapToInt(Integer::intValue).sum();
        }

        int freeWorkers(SeatCities.City c) {
            return workforce(c) - busyWorkers();
        }

        /** The district plates of one kind joined to {@code plate} side by side (one district), in a fixed order. */
        List<Long> group(long plate) {
            return CityPlates.group(districts, plate);
        }
    }

    /** Workers a district plate or special building takes to build (held while it goes up) and to run. */
    public static final int BUILD_WORKERS = 100;
    public static final int STAFF_PER_TILE = 100;
    /** How long a district plate or special building takes to go up: 30 seconds. shortcut: one time for all; per kind when there are build costs per kind. */
    public static final int BUILD_TICKS = 20 * 30;

    /** Homes a built housing plate adds. shortcut: placeholder. */
    public static final int HOMES = 500;

    final Map<Integer, Stock> cities = new HashMap<>();
    private static final Map<Integer, CityPlates> PLATES = new HashMap<>();
    /** The ground the terrain plan laid over each map city's box, by world (x, z); a founded city's is its plate. */
    private static final Map<Integer, CityTerrain.Heights> GROUND = new HashMap<>();

    static CityStock get(MinecraftServer server) {
        return SaveGuard.get(server, NAME, CityStock::new, CityStock::load);
    }

    Stock stock(int province) {
        return cities.computeIfAbsent(province, p -> {
            setDirty();
            return new Stock();
        });
    }

    /** The city seating {@code province}: on the world map, or founded at a first stone. */
    @Nullable
    static SeatCities.City city(int province) {
        BaseMap map = ConquestRuntime.map();
        SeatCities.City c = map == null ? null : map.cities().stream().filter(x -> x.province() == province).findFirst().orElse(null);
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        FirstStone.Founded f = c != null || server == null ? null : FirstStone.founded(server, province);
        return f != null ? f.city() : c;
    }

    /** The plate grid round a city, from the terrain plan that built it (a founded city's: its walled plot). */
    static CityPlates plates(ServerLevel level, SeatCities.City c) {
        FirstStone.Founded f = FirstStone.founded(level.getServer(), c.province());
        if (f != null) {
            return f.plates();
        }
        return PLATES.computeIfAbsent(c.province(), p -> {
            CityLayout.Site site = site(c);
            var chunks = level.getChunkSource();
            Structure.GenerationContext ctx = new Structure.GenerationContext(level.registryAccess(), chunks.getGenerator(),
                    chunks.getGenerator().getBiomeSource(), chunks.randomState(), level.getStructureManager(), level.getSeed(),
                    new ChunkPos(c.x() >> 4, c.z() >> 4), level, b -> true);
            CityTerrain.Plan plan = CityGridBuilder.terrainPlan(ctx, site);
            int ox = site.originX();
            int oz = site.originZ();
            int o = plan.outset() + 1; // one block clear of the wall's foot
            int[] walled = {ox - o, oz - o, ox + plan.size() - 1 + o, oz + plan.size() - 1 + o};
            int[] h = CityLayout.harbourCut(site);
            int[] harbour = h == null ? null : new int[]{ox + h[0], oz + h[1], ox + h[2], oz + h[3]};
            GROUND.put(p, (x, z) -> plan.level(x - ox, z - oz));
            return new CityPlates(ox + plan.boxMin(), oz + plan.boxMin(), plan.boxMax() - plan.boxMin() + 1, plan.plateY(), walled, harbour, c.annex());
        });
    }

    /** Spends {@code gold} from the treasury of the city seating {@code province}; false, spending nothing, if it has less. */
    static boolean spend(MinecraftServer server, int province, int gold) {
        CityStock data = get(server);
        Stock s = data.stock(province);
        if (s.res[Resource.GOLD.ordinal()] < gold) {
            return false;
        }
        s.res[Resource.GOLD.ordinal()] -= gold;
        data.setDirty();
        return true;
    }

    /**
     * Adds {@code amount} of {@code r} to the stockpile of the city {@code player} holds, a stored good no further than
     * the city's {@link #capacity}; what was done, or null if they hold no city.
     */
    @Nullable
    public static String give(ServerPlayer player, Resource r, int amount) {
        int province = Peerage.get(player.server).of(player.getUUID()).hold;
        if (province < 0 || city(province) == null) {
            return null;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        int had = s.res[r.ordinal()];
        long sum = (long) had + amount;
        s.res[r.ordinal()] = (int) Math.min(r.stored ? Math.max(had, capacity(s)) : Integer.MAX_VALUE, sum);
        data.setDirty();
        CityManager.viewers(player.server, province).forEach(pl -> send(pl, province));
        int now = s.res[r.ordinal()];
        return r.label + ": " + had + " → " + now + (now < sum ? " (the city's store holds " + capacity(s) + ")" : "");
    }

    /** A player orders the plates {@code wanted} round the city seating {@code province} flattened: only their own city. */
    public static void flatten(ServerPlayer player, int province, Collection<Long> wanted) {
        SeatCities.City c = city(province);
        if (c == null || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        Set<Long> reach = new LinkedHashSet<>(s.flat);
        reach.addAll(s.pending);
        CityPlates p = plates(player.server.overworld(), c);
        List<Long> ok = p.accept(wanted, reach);
        int n = ok.size();
        int gold = n * FLATTEN_GOLD;
        int workers = n * FLATTEN_WORKERS;
        if (n == 0) {
            player.sendSystemMessage(Component.literal("None of those plates can be flattened: each must touch the city or flat ground."));
        } else if (s.res[Resource.GOLD.ordinal()] < gold) {
            player.sendSystemMessage(Component.literal("Flattening " + n + " plates needs " + gold + " gold."));
        } else if (s.freeWorkers(c) < workers) {
            player.sendSystemMessage(Component.literal("Flattening " + n + " plates needs " + workers + " free workers."));
        } else {
            s.res[Resource.GOLD.ordinal()] -= gold;
            s.pending.addAll(ok);
            s.heights.putAll(field(player.server.overworld(), p, s, ok, GROUND.getOrDefault(province, (x, z) -> p.plateY())));
            data.setDirty();
        }
        send(player, province);
    }

    /**
     * The levels of the height tiles of {@code plates}, laid as the city generator lays its own ground: following the
     * land in 1-block steps a tile, carried on from the city's ground and the plates levelled before round them.
     */
    static Map<Long, Integer> field(ServerLevel level, CityPlates p, Stock s, List<Long> plates, CityTerrain.Heights city) {
        Set<Long> fresh = new java.util.HashSet<>(plates);
        int i0 = plates.stream().mapToInt(CityPlates::i).min().orElse(0) - 1; // one plate round: the ground they carry on from
        int j0 = plates.stream().mapToInt(CityPlates::j).min().orElse(0) - 1;
        int n = CityPlates.TILES * (Math.max(plates.stream().mapToInt(CityPlates::i).max().orElse(0) + 2 - i0,
                plates.stream().mapToInt(CityPlates::j).max().orElse(0) + 2 - j0));
        int[] land = new int[n * n];
        int[] fixed = new int[n * n];
        java.util.Arrays.fill(land, CityTerrain.OFF);
        java.util.Arrays.fill(fixed, CityTerrain.OFF);
        int t = CityTerrain.TILE;
        for (int b = 0; b < n; b++) {
            for (int a = 0; a < n; a++) {
                long plate = CityPlates.key(i0 + a / CityPlates.TILES, j0 + b / CityPlates.TILES);
                int x = p.minX(i0) + a * t + t / 2;
                int z = p.minZ(j0) + b * t + t / 2;
                if (fresh.contains(plate)) {
                    land[b * n + a] = Math.max(level.getSeaLevel() - 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
                } else if (p.inBoxArea(x, z)) {
                    fixed[b * n + a] = city.at(x, z);
                } else if (s.flat.contains(plate) || s.pending.contains(plate)) {
                    fixed[b * n + a] = s.heightAt(p, x, z);
                }
            }
        }
        int[] out = CityTerrain.field(land, fixed, n);
        Map<Long, Integer> levels = new HashMap<>();
        for (int b = 0; b < n; b++) {
            for (int a = 0; a < n; a++) {
                if (land[b * n + a] != CityTerrain.OFF) {
                    levels.put(p.tileAt(p.minX(i0) + a * t, p.minZ(j0) + b * t), out[b * n + a]);
                }
            }
        }
        return levels;
    }

    /**
     * A player orders districts of one kind on the plates {@code wanted} round the city seating {@code province}: flat
     * plates touching the city or a district. Each is paid for at once and goes up over {@link #BUILD_TICKS}, holding
     * {@link #BUILD_WORKERS} builders till then.
     */
    public static void placeDistricts(ServerPlayer player, int province, int kind, Collection<Long> wanted) {
        SeatCities.City c = city(province);
        if (c == null || kind < 0 || kind >= District.values().length || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        ServerLevel level = player.server.overworld();
        CityPlates p = plates(level, c);
        Set<Long> taken = new java.util.HashSet<>(s.districts.keySet());
        taken.addAll(p.platesUnder(s.boxes())); // no district over a special building
        List<Long> ok = p.acceptDistricts(wanted, s.flat, taken, p.roadPlates(s.roads));
        int n = ok.size();
        if (n == 0) {
            player.sendSystemMessage(Component.literal("A district needs flat ground touching the city, another district or a main road."));
        } else if (s.res[Resource.GOLD.ordinal()] < n * DISTRICT_GOLD || s.res[Resource.RAW.ordinal()] < n * DISTRICT_RAW) {
            player.sendSystemMessage(Component.literal(n + " districts need " + n * DISTRICT_GOLD + " gold and " + n * DISTRICT_RAW + " raw materials."));
        } else if (s.freeWorkers(c) < n * BUILD_WORKERS) {
            player.sendSystemMessage(Component.literal(n + " districts need " + n * BUILD_WORKERS + " free workers to build."));
        } else {
            s.res[Resource.GOLD.ordinal()] -= n * DISTRICT_GOLD;
            s.res[Resource.RAW.ordinal()] -= n * DISTRICT_RAW;
            for (long k : ok) {
                s.districts.put(k, kind);
                s.building.put(k, BUILD_TICKS);
            }
            data.setDirty();
        }
        send(player, province);
    }

    private static CityLayout.Site site(SeatCities.City c) {
        return new CityLayout.Site(c.x(), c.z(), c.tier().ordinal() >= rafasconquest.core.TitleMap.Tier.KINGDOM.ordinal(), c.districts());
    }

    /** Fills a district's plate with vanilla plains village houses in the district's material, packed as a city block's are; false if none load. */
    /** Each house stands on the height tile under its middle. */
    private static boolean build(ServerLevel level, CityPlates p, long plate, Stock s, District d) {
        List<StructureTemplate> templates = new ArrayList<>();
        for (String name : d.vanilla) {
            level.getStructureManager().get(ResourceLocation.withDefaultNamespace("village/plains/houses/plains_" + name))
                    .filter(t -> t.getSize().getX() <= CityPlates.PLATE && t.getSize().getZ() <= CityPlates.PLATE)
                    .ifPresent(templates::add);
        }
        if (templates.isEmpty()) {
            return false;
        }
        List<rafasconquest.style.BlockPacker.Size> sizes = templates.stream()
                .map(t -> new rafasconquest.style.BlockPacker.Size(t.getSize().getX(), t.getSize().getZ())).toList();
        java.util.Random random = new java.util.Random(level.getSeed() ^ plate * 0x9E3779B97F4A7C15L);
        int x0 = p.minX(CityPlates.i(plate));
        int z0 = p.minZ(CityPlates.j(plate));
        StructureProcessor material = new StructureProcessor() {
            @Override
            public StructureTemplate.StructureBlockInfo processBlock(LevelReader l, BlockPos offset, BlockPos pos,
                    StructureTemplate.StructureBlockInfo raw, StructureTemplate.StructureBlockInfo info, StructurePlaceSettings settings) {
                return new StructureTemplate.StructureBlockInfo(info.pos(), d.material(info.state()), info.nbt());
            }

            @Override
            protected StructureProcessorType<?> getType() {
                return StructureProcessorType.NOP; // only ever used in place, never saved
            }
        };
        for (rafasconquest.style.BlockPacker.Placed b : rafasconquest.style.BlockPacker.pack(free(x0, z0, s.roads), CityPlates.PLATE, CityPlates.PLATE, sizes, random)) {
            StructureTemplate t = templates.get(b.building());
            StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(Rotation.values()[Math.floorMod(b.turns(), 4)])
                    .addProcessor(JigsawReplacementProcessor.INSTANCE).addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK).addProcessor(material);
            var box = t.getBoundingBox(settings, BlockPos.ZERO);
            int y = s.heightAt(p, x0 + b.x() + box.getXSpan() / 2.0, z0 + b.z() + box.getZSpan() / 2.0);
            BlockPos origin = new BlockPos(x0 + b.x() - box.minX(), y, z0 + b.z() - box.minZ());
            t.placeInWorld(level, origin, origin, settings, level.getRandom(), 2);
        }
        return true;
    }

    /** Builds a style file in the live world, its footprint's corner at (minX, minZ), its floor at y. */
    private static void put(ServerLevel level, String file, int minX, int y, int minZ, int turns) {
        for (rafasconquest.style.StylePiece piece : rafasconquest.style.StylePiece.at(file, minX, y, minZ, turns)) {
            net.minecraft.world.level.levelgen.structure.BoundingBox box = piece.getBoundingBox();
            piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(), box,
                    new ChunkPos(box.minX() >> 4, box.minZ() >> 4), box.getCenter());
        }
    }

    /** Where a city's special buildings come from: its style's monuments (else the default style's). */
    public static final String SPECIALS = "city/buildings/landmarks/style/monuments";

    /** A special building put down: its file, footprint {minX, minZ, maxX, maxZ} and quarter turns. */
    record Special(String file, int[] box, int turns) {
    }

    /** The Store House: a 25 × 25 shed of chests, built in code; listed with the special buildings under this name. */
    public static final String STORE_HOUSE = "Store House";
    public static final int STORE_HOUSE_SIZE = 25;
    public static final int STORE_HOUSE_GOLD = 10;
    public static final int STORE_HOUSE_RAW = 10;
    /** Each stored resource a city holds at most: this much, and {@link #STORE_HOUSE_HOLDS} more per Store House. */
    public static final int BASE_STORE = 500;
    public static final int STORE_HOUSE_HOLDS = 1000;

    /**
     * Special buildings every city may put down, built in code as halls like the Store House (without its chests), by
     * side in blocks. shortcut: one plain hall each until they have their own looks or style files.
     */
    public static final Map<String, Integer> HALLS = new java.util.LinkedHashMap<>();
    /** The hall with a {@link rafasconquest.content.TreasuryBlock} in its middle, where anyone banks and pays the city. */
    public static final String TREASURY = "Treasury";

    static {
        HALLS.put("Schoolhouse", 21);
        HALLS.put("Library", 25);
        HALLS.put("Grand Library", 33);
        HALLS.put("University", 41);
        HALLS.put("College of Engineering", 33);
        HALLS.put("College of Navigation", 33);
        HALLS.put("College of Masonry", 33);
        HALLS.put("College of Blackpowder", 33);
        HALLS.put("College of Steam", 33);
        HALLS.put("Research Institute", 25);
        HALLS.put("Chariot Colosseum", 49);
        HALLS.put("Barracks", 33);
        HALLS.put("District Mayor Office", 21);
        HALLS.put(TREASURY, 21);
    }

    /** A building built in code (the Store House, a hall, or a decreed idea's building): its side, else 0 for a style file. */
    static int codedSize(String file) {
        if (file.equals(STORE_HOUSE)) {
            return STORE_HOUSE_SIZE;
        }
        Integer hall = HALLS.get(file);
        if (hall != null) {
            return hall;
        }
        for (rafasconquest.tech.IdeaTree.Idea i : rafasconquest.tech.IdeaTree.all()) {
            if (i.builds() && i.ways().contains(file)) {
                return i.size();
            }
        }
        return 0;
    }

    /** How much of each stored resource ({@link Resource#stored}) the city can hold. */
    static int capacity(Stock s) {
        int built = 0;
        for (int i = 0; i < s.specials.size(); i++) {
            if (s.specials.get(i).file().equals(STORE_HOUSE) && !s.specialBuilding.containsKey(i)) {
                built++;
            }
        }
        return BASE_STORE + STORE_HOUSE_HOLDS * built;
    }

    /** Puts up a special building put down before, on the ground under its middle. */
    private static void raise(ServerLevel level, CityPlates p, Stock s, Special sp) {
        int[] box = sp.box();
        int y = s.heightAt(p, (box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0);
        if (codedSize(sp.file()) > 0) {
            storeHouse(level, box, y, sp.turns(), sp.file().equals(STORE_HOUSE));
            if (sp.file().equals(TREASURY)) {
                level.setBlock(new BlockPos((box[0] + box[2]) / 2, y + 1, (box[1] + box[3]) / 2),
                        rafasconquest.content.ConquestContent.TREASURY.get().defaultBlockState(), 2);
            }
        } else {
            put(level, sp.file(), box[0], y, box[1], sp.turns());
        }
    }

    /**
     * A player sets the workers staffing a built district (the plates of one kind joined to {@code plate}) or special
     * building ({@code special} ≥ 0, by index): {@code delta} more or fewer, within free workers and what it needs;
     * {@link Integer#MAX_VALUE} fills it, {@link Integer#MIN_VALUE} empties it.
     */
    public static void staff(ServerPlayer player, int province, long plate, int special, int delta) {
        SeatCities.City c = city(province);
        if (c == null || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        int free = Math.max(0, s.freeWorkers(c));
        if (special >= 0) {
            if (special < s.specials.size() && !s.specialBuilding.containsKey(special)) {
                int now = s.specialStaff.getOrDefault(special, 0);
                int want = Mth.clamp(delta == Integer.MAX_VALUE ? STAFF_PER_TILE : delta == Integer.MIN_VALUE ? 0 : now + delta, 0, STAFF_PER_TILE);
                s.specialStaff.put(special, Math.min(want, now + free));
            }
        } else {
            List<Long> group = s.group(plate).stream().filter(k -> !s.building.containsKey(k)).toList();
            int now = group.stream().mapToInt(k -> s.staff.getOrDefault(k, 0)).sum();
            int need = group.size() * STAFF_PER_TILE;
            int want = Mth.clamp(delta == Integer.MAX_VALUE ? need : delta == Integer.MIN_VALUE ? 0 : now + delta, 0, need);
            int left = Math.min(want, now + free);
            for (long k : group) { // filled plate by plate, in order
                int put = Math.min(STAFF_PER_TILE, left);
                s.staff.put(k, put);
                left -= put;
            }
        }
        s.staff.values().removeIf(v -> v == 0);
        s.specialStaff.values().removeIf(v -> v == 0);
        data.setDirty();
        send(player, province);
    }

    /** The holder of the city seating {@code province} converts a good into its group now, or switches it converting each morning. */
    public static void goods(ServerPlayer player, int province, int good, char action) {
        if (city(province) == null || good < 0 || good >= Good.values().length || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        Good g = Good.values()[good];
        if (action == CONVERT && s.convert(g) == 0) {
            player.sendSystemMessage(Component.literal(s.goods[good] == 0 ? "There is no " + g.label.toLowerCase(java.util.Locale.ROOT) + " to convert."
                    : "The city's store of " + g.group.label.toLowerCase(java.util.Locale.ROOT) + " is full."));
        } else if (action == AUTO) {
            s.auto ^= 1 << good;
        }
        data.setDirty();
        send(player, province);
    }

    /** The holder of the city seating {@code province} sets the production method of the district holding {@code plate}. */
    public static void method(ServerPlayer player, int province, long plate, int method) {
        if (city(province) == null || method < 0 || method >= Production.Method.values().length
                || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        Integer kind = s.districts.get(plate);
        if (kind == null || Production.Method.values()[method].district != District.values()[kind]) {
            return;
        }
        s.group(plate).forEach(k -> s.methods.put(k, method));
        data.setDirty();
        send(player, province);
    }

    /** The day last seen; -1 after a start, so a restart is not taken for a new morning. */
    private static long lastDay = -1;

    /** Each morning: every city pays its upkeep (into debt if it must) and converts the goods set to convert. */
    private static void morning(MinecraftServer server, CityStock data) {
        long day = rafasconquest.core.DayClock.dayIndex(server.overworld().getDayTime());
        boolean morning = lastDay >= 0 && day != lastDay;
        lastDay = day;
        if (!morning) {
            return;
        }
        data.cities.forEach((province, s) -> {
            SeatCities.City c = city(province);
            if (c != null && !s.riots) { // rioters work no districts
                s.live(c, Production.land(server.overworld(), c));
            }
            s.treasury(s.treasury() - (long) s.upkeep() * Coins.GOLD);
            for (Good g : Good.values()) {
                if ((s.auto >> g.ordinal() & 1) != 0) {
                    s.convert(g);
                }
            }
            CityManager.viewers(server, province).forEach(pl -> send(pl, province));
        });
        data.setDirty();
    }

    /** Treasury: the city's money in copper, and paying in or out of it ({@link Treasury}). */
    static long treasury(MinecraftServer server, int province) {
        return get(server).stock(province).treasury();
    }

    static void addTreasury(MinecraftServer server, int province, long copper) {
        CityStock data = get(server);
        Stock s = data.stock(province);
        s.treasury(s.treasury() + copper);
        data.setDirty();
        CityManager.viewers(server, province).forEach(pl -> send(pl, province));
    }

    /** What the city may put down: the Store House, the halls, the buildings of its decreed ideas, then its style's monuments. */
    private static List<CityStyles.Building> specialKinds(SeatCities.City c, Stock s) {
        List<CityStyles.Building> kinds = new ArrayList<>();
        kinds.add(new CityStyles.Building(STORE_HOUSE, STORE_HOUSE_SIZE, 6, STORE_HOUSE_SIZE));
        HALLS.forEach((name, size) -> kinds.add(new CityStyles.Building(name, size, 6, size)));
        for (String way : s.decreed) {
            rafasconquest.tech.IdeaTree.Idea i = rafasconquest.tech.IdeaTree.ofWay(way);
            if (i != null && i.builds()) {
                kinds.add(new CityStyles.Building(rafasconquest.tech.IdeaTree.wayName(way), i.size(), 6, i.size()));
            }
        }
        kinds.addAll(CityStyles.buildings(site(c), SPECIALS));
        return kinds;
    }

    /**
     * A player puts down special buildings round the city seating {@code province}, each centred on its spot and
     * checked beside those before it. Those built in code cost {@link #STORE_HOUSE_GOLD} gold and
     * {@link #STORE_HOUSE_RAW} raw materials; style files are free for now.
     */
    public static void placeSpecials(ServerPlayer player, int province, List<ConquestNetwork.SpecialOrder> wanted) {
        SeatCities.City c = city(province);
        if (c == null || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        ServerLevel level = player.server.overworld();
        CityPlates p = plates(level, c);
        List<CityStyles.Building> kinds = specialKinds(c, s);
        for (ConquestNetwork.SpecialOrder o : wanted) {
            CityStyles.Building b = kinds.stream().filter(k -> k.file().equals(o.file())).findFirst().orElse(null);
            int turns = Math.floorMod(o.turns(), 4);
            int[] box = b == null ? null : CityPlates.footprint(o.x(), o.z(), b.x(), b.z(), turns);
            String problem = box == null ? "That building is not in this city's style" : p.specialProblem(box, s.flat, s.districts.keySet(), s.roads, s.boxes());
            boolean store = b != null && codedSize(b.file()) > 0;
            if (problem == null && store && (s.res[Resource.GOLD.ordinal()] < STORE_HOUSE_GOLD || s.res[Resource.RAW.ordinal()] < STORE_HOUSE_RAW)) {
                problem = "A " + b.file() + " needs " + STORE_HOUSE_GOLD + " gold and " + STORE_HOUSE_RAW + " raw materials";
            }
            if (problem == null && s.freeWorkers(c) < BUILD_WORKERS) {
                problem = "Building it needs " + BUILD_WORKERS + " free workers";
            }
            if (problem != null) {
                player.sendSystemMessage(Component.literal(problem + "."));
                break;
            }
            s.specials.add(new Special(b.file(), box, turns)); // its ground is kept from now; it goes up in tick()
            s.specialBuilding.put(s.specials.size() - 1, BUILD_TICKS);
            if (store) {
                s.res[Resource.GOLD.ordinal()] -= STORE_HOUSE_GOLD;
                s.res[Resource.RAW.ordinal()] -= STORE_HOUSE_RAW;
            }
            data.setDirty();
        }
        send(player, province);
    }

    /**
     * Builds a Store House on {@code box}: an oak-framed spruce shed, 4 high under a slab roof, its door (3 wide) in the
     * wall it is turned to (0 north, 1 east, 2 south, 3 west), filled with rows of chests about a cross of aisles.
     */
    private static void storeHouse(ServerLevel level, int[] box, int y, int turns, boolean chests) {
        int midX = (box[0] + box[2]) / 2;
        int midZ = (box[1] + box[3]) / 2;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box[0]; x <= box[2]; x++) {
            for (int z = box[1]; z <= box[3]; z++) {
                boolean edgeX = x == box[0] || x == box[2];
                boolean edgeZ = z == box[1] || z == box[3];
                boolean door = switch (turns) {
                    case 0 -> z == box[1] && Math.abs(x - midX) <= 1;
                    case 1 -> x == box[2] && Math.abs(z - midZ) <= 1;
                    case 2 -> z == box[3] && Math.abs(x - midX) <= 1;
                    default -> x == box[0] && Math.abs(z - midZ) <= 1;
                };
                level.setBlock(pos.set(x, y, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
                for (int up = 1; up <= 4; up++) {
                    BlockState state = Blocks.AIR.defaultBlockState();
                    if (edgeX && edgeZ) {
                        state = Blocks.OAK_LOG.defaultBlockState();
                    } else if ((edgeX || edgeZ) && !(door && up <= 3)) {
                        state = Blocks.SPRUCE_PLANKS.defaultBlockState();
                    }
                    level.setBlock(pos.setY(y + up), state, 2);
                }
                level.setBlock(pos.setY(y + 5), Blocks.SPRUCE_SLAB.defaultBlockState(), 2);
                // Chest rows along x, one row in three left as an aisle, with aisles across the middle both ways.
                boolean inside = !edgeX && !edgeZ && x > box[0] + 1 && x < box[2] - 1 && z > box[1] + 1 && z < box[3] - 1;
                boolean aisle = Math.abs(x - midX) <= 1 || Math.abs(z - midZ) <= 1 || (z - box[1]) % 3 == 0;
                if (chests && inside && !aisle) {
                    Direction face = (z - box[1]) % 3 == 1 ? Direction.NORTH : Direction.SOUTH;
                    level.setBlock(pos.setY(y + 1), Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, face), 2);
                }
            }
        }
        // Lanterns hung over the middle aisles.
        for (int d = -8; d <= 8; d += 4) {
            level.setBlock(pos.set(midX + d, y + 4, midZ), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), 2);
            level.setBlock(pos.set(midX, y + 4, midZ + d), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), 2);
        }
    }

    /** A plate's room for buildings: whole, less the 4-block squares a road runs through (and a gap round them). */
    private static List<rafasconquest.style.BlockPacker.Rect> free(int x0, int z0, List<int[]> roads) {
        List<rafasconquest.style.BlockPacker.Rect> free = List.of(new rafasconquest.style.BlockPacker.Rect(0, 0, CityPlates.PLATE, CityPlates.PLATE));
        Set<Long> cut = new java.util.HashSet<>();
        for (int[] r : roads) {
            for (int[] c : CityPlates.columns(r)) {
                int lx = c[0] - x0;
                int lz = c[1] - z0;
                if (lx >= 0 && lz >= 0 && lx < CityPlates.PLATE && lz < CityPlates.PLATE && cut.add(CityPlates.key(lx / 4, lz / 4))) {
                    free = rafasconquest.style.BlockPacker.cut(free, new rafasconquest.style.BlockPacker.Rect(lx / 4 * 4, lz / 4 * 4, 4, 4));
                }
            }
        }
        return free;
    }

    /** A player lays main roads round the city seating {@code province}, each checked beside those before it. Free for now. */
    public static void placeRoads(ServerPlayer player, int province, List<int[]> wanted) {
        SeatCities.City c = city(province);
        if (c == null || Peerage.get(player.server).of(player.getUUID()).hold != province) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        ServerLevel level = player.server.overworld();
        CityPlates p = plates(level, c);
        for (int[] r : wanted) {
            String problem = r.length != 4 ? "Not a road" : p.roadProblem(r, s.roads, s.districts.keySet(), s.boxes());
            if (problem != null) {
                player.sendSystemMessage(Component.literal(problem + "."));
                break;
            }
            s.roads.add(r.clone());
            lay(level, p, s, r);
            data.setDirty();
        }
        send(player, province);
    }

    /**
     * Lays a road on the land: 5 wide in cobblestone, climbing in {@link CityPlates#STEP}-block tiles along its length
     * (4 full blocks, then 4 slabs for the half step to the next tile), at the city's height over its box and flat
     * plates; cleared 4 high above, propped up to 12 deep below.
     * shortcut: over water it is a causeway, not a bridge.
     */
    private static void lay(ServerLevel level, CityPlates p, Stock s, int[] r) {
        int n = (int) Math.ceil(CityPlates.length(r));
        int[] h = new int[n + 1];
        boolean[] fixed = new boolean[n + 1];
        for (int k = 0; k <= n; k++) {
            double t = n == 0 ? 0 : (double) k / n;
            int x = (int) Math.round(r[0] + t * (r[2] - r[0]));
            int z = (int) Math.round(r[1] + t * (r[3] - r[1]));
            fixed[k] = p.inBoxArea(x, z) || s.flat.contains(p.at(x, z));
            h[k] = fixed[k] ? s.heightAt(p, x, z) : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        }
        int[] steps = CityPlates.steps(h, fixed);
        BlockState slab = Blocks.COBBLESTONE_SLAB.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int[] col : CityPlates.columns(r)) {
            int[] top = CityPlates.surface(steps, CityPlates.along(col[0], col[1], r));
            int y = top[0];
            level.setBlock(pos.set(col[0], y, col[1]), top[1] == 1 ? slab : Blocks.COBBLESTONE.defaultBlockState(), 2);
            if (top[1] == 1) {
                level.setBlock(pos.setY(y - 1), Blocks.COBBLESTONE.defaultBlockState(), 2);
                y--; // propped up from under the block beneath the slab
            }
            for (int up = top[0] - y + 1; up <= top[0] - y + 4; up++) {
                level.setBlock(pos.setY(y + up), Blocks.AIR.defaultBlockState(), 2);
            }
            for (int down = 1; down <= 12; down++) {
                BlockState below = level.getBlockState(pos.setY(y - down));
                if (!below.isAir() && !below.liquid() && !below.canBeReplaced()) {
                    break;
                }
                level.setBlock(pos, Blocks.COBBLESTONE.defaultBlockState(), 2);
            }
        }
    }

    /** Levels a few columns of each city's first pending plate in turn, and counts down what is going up; called each server tick. */
    public static void tick(MinecraftServer server) {
        CityStock data = get(server);
        buildTick(server, data);
        morning(server, data);
        CityIdeas.tick(server, data);
        CityApproval.tick(server, data);
        if (data.cities.values().stream().allMatch(s -> s.pending.isEmpty())) {
            return;
        }
        ServerLevel level = server.overworld();
        int budget = COLUMNS_PER_TICK;
        for (Map.Entry<Integer, Stock> e : data.cities.entrySet()) {
            Stock s = e.getValue();
            SeatCities.City c = s.pending.isEmpty() || s.riots ? null : city(e.getKey()); // rioters level nothing either
            if (c == null) {
                continue;
            }
            CityPlates p = plates(level, c);
            long plate = s.pending.get(0);
            int area = CityPlates.PLATE * CityPlates.PLATE;
            while (budget-- > 0 && s.column < area) {
                level(level, p.minX(CityPlates.i(plate)) + s.column % CityPlates.PLATE, p.minZ(CityPlates.j(plate)) + s.column / CityPlates.PLATE,
                        s.heightAt(p, p.minX(CityPlates.i(plate)) + s.column % CityPlates.PLATE, p.minZ(CityPlates.j(plate)) + s.column / CityPlates.PLATE));
                s.column++;
            }
            if (s.column >= area) {
                s.column = 0;
                s.pending.remove(0);
                s.flat.add(plate);
                for (int[] r : s.roads) { // a road over it is laid again at its new height
                    if (p.roadPlates(List.of(r)).contains(plate)) {
                        lay(level, p, s, r);
                    }
                }
                data.setDirty();
                CityManager.viewers(server, e.getKey()).forEach(pl -> send(pl, e.getKey()));
            }
            if (budget <= 0) {
                break;
            }
        }
    }

    /** Counts down each district plate and special building going up; puts it up, freeing its builders, when done. */
    private static void buildTick(MinecraftServer server, CityStock data) {
        for (Map.Entry<Integer, Stock> e : data.cities.entrySet()) {
            Stock s = e.getValue();
            if (s.building.isEmpty() && s.specialBuilding.isEmpty() || s.riots) { // rioters build nothing
                continue;
            }
            s.building.replaceAll((k, t) -> t - 1);
            s.specialBuilding.replaceAll((k, t) -> t - 1);
            boolean done = s.building.containsValue(0) || s.specialBuilding.containsValue(0);
            SeatCities.City c = done ? city(e.getKey()) : null;
            if (c != null) {
                ServerLevel level = server.overworld();
                CityPlates p = plates(level, c);
                s.building.forEach((k, t) -> {
                    if (t <= 0) {
                        build(level, p, k, s, District.values()[s.districts.get(k)]);
                    }
                });
                s.specialBuilding.forEach((i, t) -> {
                    if (t <= 0) {
                        raise(level, p, s, s.specials.get(i));
                    }
                });
            }
            if (done) {
                s.building.values().removeIf(t -> t <= 0);
                s.specialBuilding.values().removeIf(t -> t <= 0);
                data.setDirty();
                CityManager.viewers(server, e.getKey()).forEach(pl -> send(pl, e.getKey()));
            }
        }
    }

    /** One column to the plate's height: everything above cleared, gaps below filled with dirt, grass on top. */
    static void level(ServerLevel level, int x, int z, int plateY) {
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, 0, z);
        for (int y = top; y > plateY; y--) {
            level.setBlock(pos.setY(y), Blocks.AIR.defaultBlockState(), 2);
        }
        // shortcut: the plate is always grass over dirt; a desert or snowy city may want its own ground later.
        level.setBlock(pos.setY(plateY), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        for (int y = plateY - 1; y > level.getMinBuildHeight(); y--) {
            BlockState state = level.getBlockState(pos.setY(y));
            if (!state.isAir() && !state.liquid() && !state.canBeReplaced()) {
                break;
            }
            level.setBlock(pos, Blocks.DIRT.defaultBlockState(), 2);
        }
    }

    /** Tells a player viewing the city seating {@code province} its stockpile and plates. */
    public static void send(ServerPlayer player, int province) {
        SeatCities.City c = city(province);
        if (c == null) {
            return;
        }
        CityStock data = get(player.server);
        Stock s = data.stock(province);
        int[] res = s.res.clone();
        int[] land = Production.land(player.server.overworld(), c);
        int[] daily = s.goods.clone(); // what tomorrow morning's work will change, before converting
        s.produce(land, daily);
        for (int i = 0; i < daily.length; i++) {
            daily[i] -= s.goods[i];
        }
        res[Resource.POPULATION.ordinal()] = s.population(c);
        res[Resource.HOUSING.ordinal()] = s.housing(c);
        res[Resource.WORKERS.ordinal()] = s.workforce(c);
        List<Integer> specialStaff = new ArrayList<>();
        List<Integer> specialBuilding = new ArrayList<>();
        for (int i = 0; i < s.specials.size(); i++) {
            specialStaff.add(s.specialStaff.getOrDefault(i, 0));
            specialBuilding.add(s.specialBuilding.getOrDefault(i, 0));
        }
        ConquestNetwork.cityState(player, new ConquestNetwork.CityState(province, res, capacity(s), s.busyWorkers(),
                plates(player.server.overworld(), c), new ArrayList<>(s.flat), new ArrayList<>(s.pending), new HashMap<>(s.districts), new HashMap<>(s.heights), new ArrayList<>(s.roads),
                specialKinds(c, s).stream().map(CityStyles.Building::file).toList(),
                specialKinds(c, s).stream().map(b -> new int[]{b.x(), b.z()}).toList(), new ArrayList<>(s.boxes()),
                s.specials.stream().map(Special::file).toList(), new HashMap<>(s.building), new HashMap<>(s.staff), specialBuilding, specialStaff,
                new ArrayList<>(s.developed), new ArrayList<>(s.researched), new ArrayList<>(s.decreed),
                s.task == null ? "" : s.task, s.taskLeft, s.taskTotal, CityIdeas.speed(s),
                s.approval.clone(), s.fervour.clone(), CityApproval.trust(c, s), CityApproval.tension(c, s), s.ultimatum, s.riots,
                s.goods.clone(), s.auto, s.copper, s.upkeep(), new HashMap<>(s.methods), land, daily, s.people(c), s.sol.clone()));
    }

    private static void putLongMap(CompoundTag tag, String name, Map<Long, Integer> map) {
        tag.put(name + "Keys", new LongArrayTag(new ArrayList<>(map.keySet())));
        tag.putIntArray(name, map.values().stream().mapToInt(Integer::intValue).toArray());
    }

    private static void getLongMap(CompoundTag tag, String name, Map<Long, Integer> map) {
        long[] keys = tag.getLongArray(name + "Keys");
        int[] values = tag.getIntArray(name);
        for (int i = 0; i < Math.min(keys.length, values.length); i++) {
            map.put(keys[i], values[i]);
        }
    }

    /** An int-keyed map as {key, value, key, value, ...}. */
    private static int[] pairs(Map<Integer, Integer> map) {
        return map.entrySet().stream().flatMapToInt(e -> java.util.stream.IntStream.of(e.getKey(), e.getValue())).toArray();
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        cities.forEach((province, s) -> {
            CompoundTag one = new CompoundTag();
            one.putIntArray("res", s.res);
            one.putIntArray("goods", s.goods);
            one.putInt("auto", s.auto);
            one.putInt("copper", s.copper);
            one.putIntArray("pop", new int[]{s.pop, s.popBase});
            one.putLongArray("wealth", s.wealth);
            one.putIntArray("sol", s.sol);
            one.put("flat", new LongArrayTag(new ArrayList<>(s.flat)));
            one.put("pending", new LongArrayTag(s.pending));
            one.put("districts", new LongArrayTag(new ArrayList<>(s.districts.keySet())));
            one.put("heightTiles", new LongArrayTag(new ArrayList<>(s.heights.keySet())));
            one.putIntArray("tileHeights", s.heights.values().stream().mapToInt(Integer::intValue).toArray());
            putLongMap(one, "building", s.building);
            putLongMap(one, "staff", s.staff);
            putLongMap(one, "methods", s.methods);
            one.putIntArray("specialBuilding", pairs(s.specialBuilding));
            one.putIntArray("specialStaff", pairs(s.specialStaff));
            one.putIntArray("districtKinds", s.districts.values().stream().mapToInt(Integer::intValue).toArray());
            one.putIntArray("roads", s.roads.stream().flatMapToInt(java.util.Arrays::stream).toArray());
            net.minecraft.nbt.ListTag specials = new net.minecraft.nbt.ListTag();
            for (Special sp : s.specials) {
                CompoundTag t = new CompoundTag();
                t.putString("file", sp.file());
                t.putIntArray("box", sp.box());
                t.putInt("turns", sp.turns());
                specials.add(t);
            }
            one.put("specials", specials);
            one.putString("developed", String.join("\n", s.developed));
            one.putString("researched", String.join("\n", s.researched));
            one.putString("decreed", String.join("\n", s.decreed));
            one.putIntArray("approval", s.approval);
            one.putIntArray("fervour", s.fervour);
            one.putInt("ultimatum", s.ultimatum);
            one.putBoolean("riots", s.riots);
            if (s.task != null) {
                one.putString("task", s.task);
                one.putIntArray("taskTicks", new int[]{s.taskLeft, s.taskTotal});
            }
            all.put(Integer.toString(province), one);
        });
        tag.put("cities", all);
        return tag;
    }

    private static CityStock load(CompoundTag tag) {
        CityStock data = new CityStock();
        CompoundTag all = tag.getCompound("cities");
        for (String key : all.getAllKeys()) {
            CompoundTag one = all.getCompound(key);
            Stock s = new Stock();
            int[] res = one.getIntArray("res");
            System.arraycopy(res, 0, s.res, 0, Math.min(res.length, s.res.length));
            if (one.contains("goods")) { // older saves keep the starting goods
                int[] goods = one.getIntArray("goods");
                System.arraycopy(goods, 0, s.goods, 0, Math.min(goods.length, s.goods.length));
            }
            s.auto = one.getInt("auto");
            s.copper = one.getInt("copper");
            int[] pop = one.getIntArray("pop");
            if (pop.length == 2) {
                s.pop = pop[0];
                s.popBase = pop[1];
            }
            long[] wealth = one.getLongArray("wealth");
            System.arraycopy(wealth, 0, s.wealth, 0, Math.min(wealth.length, s.wealth.length));
            int[] sol = one.getIntArray("sol");
            System.arraycopy(sol, 0, s.sol, 0, Math.min(sol.length, s.sol.length));
            for (long k : one.getLongArray("flat")) {
                s.flat.add(k);
            }
            for (long k : one.getLongArray("pending")) {
                s.pending.add(k);
            }
            long[] plates = one.getLongArray("districts");
            int[] kinds = one.getIntArray("districtKinds");
            for (int i = 0; i < Math.min(plates.length, kinds.length); i++) {
                s.districts.put(plates[i], kinds[i]);
            }
            long[] ht = one.getLongArray("heightTiles");
            int[] th = one.getIntArray("tileHeights");
            for (int i = 0; i < Math.min(ht.length, th.length); i++) {
                s.heights.put(ht[i], th[i]);
            }
            long[] hp = one.getLongArray("heightPlates"); // saved before plates had height tiles: one level a plate
            int[] hs = one.getIntArray("heights");
            for (int i = 0; i < Math.min(hp.length, hs.length); i++) {
                for (int k = 0; k < CityPlates.TILES * CityPlates.TILES; k++) {
                    s.heights.put(CityPlates.key(CityPlates.i(hp[i]) * CityPlates.TILES + k % CityPlates.TILES,
                            CityPlates.j(hp[i]) * CityPlates.TILES + k / CityPlates.TILES), hs[i]);
                }
            }
            getLongMap(one, "building", s.building);
            getLongMap(one, "staff", s.staff);
            getLongMap(one, "methods", s.methods);
            int[] sb = one.getIntArray("specialBuilding");
            for (int i = 0; i + 1 < sb.length; i += 2) {
                s.specialBuilding.put(sb[i], sb[i + 1]);
            }
            int[] ss = one.getIntArray("specialStaff");
            for (int i = 0; i + 1 < ss.length; i += 2) {
                s.specialStaff.put(ss[i], ss[i + 1]);
            }
            int[] roads = one.getIntArray("roads");
            for (int i = 0; i + 3 < roads.length; i += 4) {
                s.roads.add(java.util.Arrays.copyOfRange(roads, i, i + 4));
            }
            for (net.minecraft.nbt.Tag t : one.getList("specials", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag sp = (CompoundTag) t;
                int[] box = sp.getIntArray("box");
                if (box.length == 4) {
                    s.specials.add(new Special(sp.getString("file"), box, sp.getInt("turns")));
                }
            }
            lines(one.getString("developed"), s.developed);
            lines(one.getString("researched"), s.researched);
            lines(one.getString("decreed"), s.decreed);
            if (one.contains("approval")) {
                int[] ap = one.getIntArray("approval");
                int[] fe = one.getIntArray("fervour");
                System.arraycopy(ap, 0, s.approval, 0, Math.min(ap.length, s.approval.length));
                System.arraycopy(fe, 0, s.fervour, 0, Math.min(fe.length, s.fervour.length));
                s.ultimatum = one.getInt("ultimatum");
                s.riots = one.getBoolean("riots");
            }
            int[] tt = one.getIntArray("taskTicks");
            if (one.contains("task") && tt.length == 2) {
                s.task = one.getString("task");
                s.taskLeft = tt[0];
                s.taskTotal = tt[1];
            }
            data.cities.put(Integer.parseInt(key), s);
        }
        return data;
    }

    private static void lines(String saved, Set<String> into) {
        for (String line : saved.split("\n")) {
            if (!line.isEmpty()) {
                into.add(line);
            }
        }
    }

    /** Cached grids are for this world only. */
    public static void clear() {
        lastDay = -1;
        Treasury.clear();
        Production.clear();
        PLATES.clear();
        GROUND.clear();
    }
}
