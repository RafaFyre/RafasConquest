package rafasconquest.style;

import rafasconquest.core.CityLayout;
import rafasconquest.core.SeatCities;
import rafasconquest.core.TitleMap;
import rafasconquest.map.BaseMap;
import rafasconquest.peerage.CourtIssues;
import rafasconquest.people.CityFactions;
import rafasconquest.worldgen.ConquestRuntime;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The city factions' buildings, by tier: 5 international HQ, 4 national HQ, 3 regional HQ, 2 province HQ, 1 a building.
 * A city holds a tier 3 for each group in its lineup; a nation's capital a tier 4 (regional groups stay at 3); the
 * world's biggest capital holds every international group's tier 5, the HQ of the whole faction. A building comes from
 * the style's {@code city/buildings/factions/<group>/tier<n>} folder, else the mod builds a hall
 * ({@link rafasconquest.worldgen.FactionHallPiece}).
 * shortcut: tiers 1 and 2 (castles, towns, hamlets) are not placed yet.
 */
public final class FactionHalls {
    /** A code-built hall's stand-in "file": {@code @hall/<group>/<tier>}. */
    public static final String HALL = "@hall/";
    /** A hall's side by tier (index 1 to 5). */
    private static final int[] SIDE = {0, 8, 12, 16, 24, 32};

    /** One faction building of a city: its group (an index into {@link CityFactions#ALL}) and its tier. */
    public record Hq(int group, int tier) {
    }

    private FactionHalls() {
    }

    /** Every faction building folder of a style. */
    static List<String> slots() {
        List<String> slots = new ArrayList<>();
        for (String key : CourtIssues.KEYS) {
            for (int tier = 1; tier <= 5; tier++) {
                slots.add(slot(key, tier));
            }
        }
        return slots;
    }

    static String slot(String key, int tier) {
        return "city/buildings/factions/" + key + "/tier" + tier;
    }

    /** The faction buildings a city holds, biggest first. */
    public static List<Hq> of(CityLayout.Site site) {
        BaseMap map = ConquestRuntime.map();
        SeatCities.City city = map == null ? null : city(map, site);
        if (city == null) {
            return List.of();
        }
        boolean head = city == biggestCapital(map);
        List<Hq> hqs = new ArrayList<>();
        int[] lineup = CityFactions.lineup(city, "").groups(); // its groups do not hang on the name
        for (int g : lineup) {
            hqs.add(new Hq(g, tier(g, site.capital(), head)));
        }
        if (head) {
            // shortcut: one faith chapter HQ (the city's own faith), not one per faith; split when faiths get their own groups
            for (int g = 0; g < CityFactions.ALL.size(); g++) {
                if (CityFactions.scope(g) == CityFactions.Scope.INTERNATIONAL && !contains(lineup, g)) {
                    hqs.add(new Hq(g, 5));
                }
            }
        }
        hqs.sort(Comparator.comparingInt(Hq::tier).reversed());
        return hqs;
    }

    static int tier(int group, boolean capital, boolean head) {
        CityFactions.Scope scope = CityFactions.scope(group);
        if (scope == CityFactions.Scope.INTERNATIONAL && head) {
            return 5;
        }
        return scope != CityFactions.Scope.REGIONAL && capital ? 4 : 3;
    }

    /** The building for {@code hq}: one of the style's files for its folder (by the city's seed), else a hall. */
    static CityStyles.Building building(CityLayout.Site site, Hq hq) {
        List<CityStyles.Building> files = CityStyles.buildings(site, slot(CourtIssues.KEYS.get(hq.group()), hq.tier()));
        if (!files.isEmpty()) {
            return files.get((int) Math.floorMod(CityStyles.mix(hq.group() * 31L + hq.tier(), site.x(), site.z()), (long) files.size()));
        }
        return new CityStyles.Building(HALL + hq.group() + "/" + hq.tier(), SIDE[hq.tier()], height(hq.tier()), SIDE[hq.tier()]);
    }

    /** How far back from a hall's front its briefing room's partition stands, for a hall {@code side} wide. */
    public static int partition(int side) {
        return side - 2 - Math.max(4, side / 3);
    }

    /** City-local (x, z) of hall-local (u across the front, v back from it), for a hall whose corner is (minX, minZ). */
    public static int[] local(int minX, int minZ, int side, int turns, int u, int v) {
        return turns == 0 ? new int[]{minX + u, minZ + v} : new int[]{minX + side - 1 - v, minZ + u};
    }

    /**
     * Where a new member of {@code group} first stands in its HQ in {@code city}: world {x, z, indoors, ux, uz, tier},
     * (ux, uz) the world step across the hall's front (across the briefing table), tier the HQ's. In a hall, its
     * briefing room beside the table (indoors 1: under the roof); in a building from a file, just outside its front
     * (indoors 0: on the ground). Null if the city has no HQ of the group.
     * shortcut: a file's building has no briefing room yet; give it a marker when briefers stand there.
     */
    @Nullable
    public static int[] briefing(SeatCities.City city, int group) {
        CityLayout.Site site = new CityLayout.Site(city.x(), city.z(), city.tier().ordinal() >= TitleMap.Tier.KINGDOM.ordinal(), city.districts());
        for (CityPlan.Piece p : CityPlan.of(site).pieces()) {
            if (p.kind() != CityPlan.Kind.HQ || group(p.file()) != group) {
                continue;
            }
            int[] at;
            boolean indoors = hall(p.file());
            if (indoors) {
                int side = side(parse(p.file()).tier());
                at = local(p.minX(), p.minZ(), side, p.turns(), side / 2 - 1, (partition(side) + side) / 2);
            } else {
                at = p.turns() == 0 ? new int[]{p.minX() + p.w() / 2, p.minZ() - 1} : new int[]{p.minX() + p.w(), p.minZ() + p.d() / 2};
            }
            int tier = of(site).stream().filter(h -> h.group() == group).mapToInt(Hq::tier).findFirst().orElse(3);
            return new int[]{site.originX() + at[0], site.originZ() + at[1], indoors ? 1 : 0, p.turns() == 0 ? 1 : 0, p.turns() == 0 ? 0 : 1, tier};
        }
        return null;
    }

    /** The group an HQ piece's file belongs to: a hall's, or the {@code factions/<key>/} folder a file sits in; -1 if neither. */
    static int group(@Nullable String file) {
        if (file == null) {
            return -1;
        }
        if (hall(file)) {
            return parse(file).group();
        }
        String path = file.replace('\\', '/');
        int at = path.indexOf("/factions/");
        if (at < 0) {
            return -1;
        }
        String rest = path.substring(at + "/factions/".length());
        return CourtIssues.KEYS.indexOf(rest.substring(0, Math.max(0, rest.indexOf('/'))));
    }

    /** A hall's walls' height: taller by tier. */
    public static int wallHeight(int tier) {
        return 3 + tier;
    }

    /** A hall's height over its floor, its roof included. */
    static int height(int tier) {
        return wallHeight(tier) + 2;
    }

    public static int side(int tier) {
        return SIDE[tier];
    }

    public static boolean hall(String file) {
        return file != null && file.startsWith(HALL);
    }

    /** A hall file's group and tier. */
    public static Hq parse(String file) {
        String[] parts = file.substring(HALL.length()).split("/");
        return new Hq(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
    }

    /** Group {@code group}'s name as the city at {@code site} fills it in ("Banks of Weeden"). */
    public static String name(CityLayout.Site site, int group) {
        BaseMap map = ConquestRuntime.map();
        SeatCities.City city = map == null ? null : city(map, site);
        String template = CityFactions.ALL.get(group).name();
        if (city == null) {
            return template;
        }
        String cityName = map.names().get(city.province());
        CityFactions.Lineup lineup = CityFactions.lineup(city, cityName);
        return CityFactions.fill(template, city.province(), cityName,
                net.minecraft.world.item.DyeColor.byName(lineup.colour(), net.minecraft.world.item.DyeColor.WHITE));
    }

    /** The seat city at a site, or null. */
    static SeatCities.City city(BaseMap map, CityLayout.Site site) {
        for (SeatCities.City c : map.cities()) {
            if (c.x() == site.x() && c.z() == site.z()) {
                return c;
            }
        }
        return null;
    }

    /** The world's biggest capital (a kingdom's or empire's seat): most districts, an empire's before a kingdom's, then the lowest province. */
    static SeatCities.City biggestCapital(BaseMap map) {
        return map.cities().stream().filter(c -> c.tier().ordinal() >= TitleMap.Tier.KINGDOM.ordinal())
                .min(Comparator.comparingInt((SeatCities.City c) -> -c.districts()).thenComparingInt(c -> -c.tier().ordinal())
                        .thenComparingInt(SeatCities.City::province))
                .orElse(null);
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) {
            if (x == v) {
                return true;
            }
        }
        return false;
    }
}
