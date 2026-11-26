package rafasconquest.politics;

import rafasconquest.map.BaseMap;
import rafasconquest.people.Person;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The world as the politics see it, from the world map: the provinces and who holds them (the map's own record, which
 * conquests change in place), which touch which, the titles, the realm's rulers, and each nation's levy: a twentieth of
 * its people, shrunk by the share of its land it has lost (or grown by what it has won).
 */
public final class MapLands implements Lands {
    /** A nation fields one soldier for this many of its people. */
    static final int LEVY = 20;

    private final BaseMap map;
    private final List<Set<Integer>> adjacent;
    /** How many provinces each nation held at the start. */
    private final int[] heldAtStart;

    private static MapLands cached;

    private MapLands(BaseMap map) {
        this.map = map;
        this.adjacent = adjacency(map);
        this.heldAtStart = new int[map.nations().size()];
        for (int p = 0; p < map.holders().length; p++) {
            int n = map.holders()[p];
            if (n >= 0) {
                heldAtStart[n]++;
            }
        }
    }

    /** The lands of a map, worked out once for it (its holders may since have changed by conquest). */
    public static synchronized MapLands of(BaseMap map) {
        if (cached == null || cached.map != map) {
            cached = new MapLands(map);
        }
        return cached;
    }

    @Override
    public int nations() {
        return map.nations().size();
    }

    @Override
    public int provinces() {
        return map.holders().length;
    }

    @Override
    public boolean canWage(int nation) {
        return !map.nations().get(nation).sanctum() && ruler(nation) >= 0 && held(nation) > 0;
    }

    @Override
    public int ruler(int nation) {
        return map.realm().ruler(nation);
    }

    @Override
    public Person person(int index) {
        return map.realm().people().get(index);
    }

    @Override
    public int opinion(int a, int b) {
        return map.realm().opinion(a, b);
    }

    @Override
    public int owner(int province) {
        return province < 0 || province >= map.holders().length ? -1 : map.holders()[province];
    }

    @Override
    public void transfer(int province, int nation) {
        map.holders()[province] = nation;
        regroup();
    }

    /** Moves land between the titles as it now lies ({@link rafasconquest.core.TitleMap#regroup}). */
    public void regroup() {
        map.titles().regroup(map.holders(), adjacent);
    }

    @Override
    public List<Integer> fief(int seat) {
        return map.titles().fief(seat);
    }

    @Override
    public int rank(int province) {
        rafasconquest.core.TitleMap.Tier r = map.titles().rank(province);
        return r == null ? -1 : r.ordinal();
    }

    @Override
    public int holdSize(int province) {
        rafasconquest.core.SeatCities.City c = city(province);
        return c == null ? 1 : c.districts();
    }

    @Override
    public Person.Kind holdKind(int province) {
        rafasconquest.core.SeatCities.City c = city(province);
        return c == null ? Person.Kind.CASTLE : c.tier() == rafasconquest.core.TitleMap.Tier.COUNTY ? Person.Kind.TOWN : Person.Kind.CITY;
    }

    @Override
    public int[] holdAt(int province) {
        rafasconquest.core.SeatCities.City c = city(province);
        if (c != null) {
            return new int[]{c.x(), c.z()};
        }
        for (rafasconquest.core.Countryside.Settlement s : map.settlements()) {
            if (s.province() == province && s.kind() == rafasconquest.core.Countryside.Kind.CASTLE) {
                return new int[]{s.x(), s.z()};
            }
        }
        return centre(province);
    }

    @Override
    public int[] owners() {
        return map.holders();
    }

    private rafasconquest.core.SeatCities.City city(int province) {
        for (rafasconquest.core.SeatCities.City c : map.cities()) {
            if (c.province() == province) {
                return c;
            }
        }
        return null;
    }

    @Override
    public int seat(int nation) {
        return map.nations().get(nation).seat();
    }

    @Override
    public int[] capital(int nation) {
        BaseMap.Nation n = map.nations().get(nation);
        return new int[]{n.x(), n.z()};
    }

    @Override
    public List<Stronghold> strongholds(int nation) {
        List<Stronghold> all = new ArrayList<>();
        BaseMap.Nation n = map.nations().get(nation);
        all.add(new Stronghold(map.names().get(n.seat()), n.x(), n.z()));
        for (rafasconquest.core.SeatCities.City c : map.cities()) {
            if (owner(c.province()) == nation && c.province() != n.seat()) {
                all.add(new Stronghold(map.names().get(c.province()), c.x(), c.z()));
            }
        }
        for (rafasconquest.core.Countryside.Settlement s : map.settlements()) {
            if (s.kind() == rafasconquest.core.Countryside.Kind.CASTLE && owner(s.province()) == nation && s.province() != n.seat()) {
                all.add(new Stronghold("the castle of " + map.names().get(s.province()), s.x(), s.z()));
            }
        }
        return all;
    }

    @Override
    public int county(int province) {
        return map.titles().county()[province];
    }

    @Override
    public int counties() {
        return map.titles().counties();
    }

    @Override
    public int duchy(int county) {
        return map.titles().duchy()[county];
    }

    @Override
    public String titleName(Goal goal) {
        rafasconquest.core.TitleMap t = map.titles();
        return goal.duchy() ? map.titleName(rafasconquest.core.TitleMap.Tier.DUCHY, t.duchySeat()[goal.index()])
                : map.titleName(rafasconquest.core.TitleMap.Tier.COUNTY, t.countySeat()[goal.index()]);
    }

    @Override
    public Set<Integer> neighbours(int province) {
        return adjacent.get(province);
    }

    @Override
    public int levy(int nation) {
        int people = map.realm().demographics(nation).population();
        int start = Math.max(1, heldAtStart[nation]);
        return Math.max(20, (int) ((long) people * held(nation) / start / LEVY));
    }

    private int held(int nation) {
        int count = 0;
        for (int n : map.holders()) {
            if (n == nation) {
                count++;
            }
        }
        return count;
    }

    @Override
    public String nationName(int nation) {
        return map.nations().get(nation).name();
    }

    @Override
    public String provinceName(int province) {
        return map.names().get(province);
    }

    @Override
    public int[] centre(int province) {
        return new int[]{map.centres().get(province).x(), map.centres().get(province).z()};
    }

    @Override
    public boolean wet(double x, double z) {
        int i = map.pixelAt(x, z);
        return i < 0 || map.wet()[i];
    }

    @Override
    public Fort fort(int county) {
        for (rafasconquest.core.SeatCities.City c : map.cities()) {
            if (county(c.province()) == county) {
                return fort(c);
            }
        }
        for (rafasconquest.core.Countryside.Settlement s : map.settlements()) {
            if (s.kind() == rafasconquest.core.Countryside.Kind.CASTLE && county(s.province()) == county) {
                // Its curtain wall is 41 blocks square (CountryPiece).
                return new Fort("the castle of " + map.names().get(s.province()), s.x(), s.z(), 20, false, 0, 0);
            }
        }
        return null;
    }

    /** A seat city's walls. */
    public Fort fort(rafasconquest.core.SeatCities.City c) {
        int[] out = c.port() ? switch (rafasconquest.core.CityLayout.Side.values()[c.harbour()]) {
            case NORTH -> new int[]{0, -1};
            case SOUTH -> new int[]{0, 1};
            case WEST -> new int[]{-1, 0};
            case EAST -> new int[]{1, 0};
        } : new int[]{0, 0};
        return new Fort(map.names().get(c.province()), c.x(), c.z(), c.size() / 2 + rafasconquest.core.CityLayout.WALL_OUTSET,
                c.port(), out[0], out[1]);
    }

    @Override
    public boolean hasPort(int nation) {
        for (rafasconquest.core.SeatCities.City c : map.cities()) {
            if (c.port() && owner(c.province()) == nation) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean steamAge() {
        // the Levitite Age is a side-grade after Steam: its air fleets fly the same way
        return rafasconquest.core.WorldFeatures.ages().has(rafasconquest.core.Age.STEAM) || levititeAge();
    }

    @Override
    public boolean levititeAge() {
        return rafasconquest.core.WorldFeatures.ages().has(rafasconquest.core.Age.LEVITITE);
    }

    @Override
    public int levitite(int province) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || province < 0 || province >= map.centres().size()) {
            return 0;
        }
        rafasconquest.core.ProvinceMap.Centre c = map.centres().get(province);
        return rafasconquest.core.LevititeVeins.of(server.overworld().getSeed(), c.x(), c.z()).richness();
    }

    @Override
    public List<Integer> cityCounties(int nation) {
        return map.cities().stream().filter(c -> owner(c.province()) == nation)
                .sorted(java.util.Comparator.comparingInt((rafasconquest.core.SeatCities.City c) -> fort(c).half()).reversed())
                .map(c -> county(c.province())).distinct().toList();
    }

    @Override
    public List<Fort> ports(int nation) {
        List<Fort> ports = new ArrayList<>();
        for (rafasconquest.core.SeatCities.City c : map.cities()) {
            if (c.port() && owner(c.province()) == nation) {
                ports.add(fort(c));
            }
        }
        return ports;
    }

    @Override
    public rafasconquest.people.Realm realm() {
        return map.realm();
    }

    @Override
    public int holder(int province) {
        return map.realm().holderOf(province);
    }

    @Override
    public int countySeat(int county) {
        return map.titles().countySeat()[county];
    }

    @Override
    public List<int[]> rivals() {
        List<int[]> pairs = new ArrayList<>();
        for (rafasconquest.people.Realm.Bond bond : map.realm().bonds()) {
            if (bond.kind() == rafasconquest.people.Realm.Bond.Kind.RIVAL && person(bond.a()).hold().kind() != rafasconquest.people.Person.Kind.DEAD
                    && person(bond.b()).hold().kind() != rafasconquest.people.Person.Kind.DEAD) {
                pairs.add(new int[]{bond.a(), bond.b()});
            }
        }
        return pairs;
    }

    @Override
    public int troops(int person) {
        return rafasconquest.peerage.Retinues.troops(map.realm(), person);
    }

    @Override
    public int champion(int person, Set<Integer> fallen) {
        int best = fallen.contains(person) ? -1 : person;
        for (int r : rafasconquest.peerage.Retinues.of(map, person)) {
            if (!fallen.contains(r) && (best < 0 || person(r).stat(rafasconquest.people.Stat.PROWESS) > person(best).stat(rafasconquest.people.Stat.PROWESS))) {
                best = r;
            }
        }
        return best;
    }

    /** Which provinces touch which, from the map's pixels. */
    private static List<Set<Integer>> adjacency(BaseMap map) {
        int n = map.centres().size();
        List<Set<Integer>> adjacent = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            adjacent.add(new TreeSet<>());
        }
        int w = map.width();
        int[] provinces = map.provinces();
        for (int z = 0; z < map.height(); z++) {
            for (int x = 0; x < w; x++) {
                int p = provinces[z * w + x];
                if (p < 0) {
                    continue;
                }
                int right = x + 1 < w ? provinces[z * w + x + 1] : -1;
                int down = z + 1 < map.height() ? provinces[(z + 1) * w + x] : -1;
                for (int q : new int[]{right, down}) {
                    if (q >= 0 && q != p) {
                        adjacent.get(p).add(q);
                        adjacent.get(q).add(p);
                    }
                }
            }
        }
        return adjacent;
    }
}
