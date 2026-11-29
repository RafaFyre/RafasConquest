package rafasconquest.peerage;

import rafasconquest.peerage.CityStock.Good;

import java.util.Arrays;
import java.util.Comparator;

/**
 * A city's people by community (the first six city groups: Peasantry, Merchant Guilds, Great Houses, Artificers,
 * Learned, Hedgefolk), as Victoria 3's pops: each morning they are paid, then buy their basket of goods from the
 * city's stores at fixed prices; how much of it they got is their standard of living, 0–10 (kept in tenths).
 * shortcut: the city is the only seller and pays all wages from its treasury until markets (stage 4).
 */
public final class Pops {
    public static final int COMMUNITIES = 6;
    public static final int PEASANTRY = 0;
    public static final int GREAT_HOUSES = 2;
    public static final int ARTIFICERS = 3;
    public static final int LEARNED = 4;
    public static final int HEDGEFOLK = 5;
    /** Food each 100 people eat a day: grain, fish or meat, the cheapest first. */
    static final int FOOD = 10;
    /** Each community's other wants, per 100 people a day, by {@link Good} ordinal. shortcut: placeholder baskets. */
    static final int[][] WANTS = new int[COMMUNITIES][Good.values().length];
    /** Standard of living (tenths) of the idle, who live off the land: fed, nothing more. */
    static final int SUBSISTENCE = 40;
    /** What the workers of a district get of what it adds by its work; the rest goes to the Great Houses who own it. */
    static final double WAGE_SHARE = 0.8;
    /** Copper a day the treasury pays each worker of a district or building that makes nothing to sell. */
    static final int CITY_WAGE = 1;

    static {
        want(PEASANTRY, Good.CLOTHES, 1, Good.LIQUOR, 1);
        want(1, Good.CLOTHES, 3, Good.FURNITURE, 2, Good.LIQUOR, 2, Good.JEWELLERY, 1);
        want(GREAT_HOUSES, Good.CLOTHES, 5, Good.FURNITURE, 5, Good.LIQUOR, 5, Good.JEWELLERY, 5);
        want(ARTIFICERS, Good.CLOTHES, 2, Good.FURNITURE, 1, Good.LIQUOR, 1, Good.TOOLS, 1);
        want(LEARNED, Good.CLOTHES, 2, Good.FURNITURE, 2, Good.LIQUOR, 1);
        want(HEDGEFOLK, Good.CLOTHES, 1, Good.TOOLS, 1, Good.LIQUOR, 1);
    }

    private static void want(int community, Object... wants) {
        for (int i = 0; i < wants.length; i += 2) {
            WANTS[community][((Good) wants[i]).ordinal()] = (Integer) wants[i + 1];
        }
    }

    private Pops() {
    }

    /** What one community got in a morning's shopping: copper paid, standard of living (tenths), share of its food. */
    record Shop(long paid, int sol, double fed) {
    }

    /**
     * {@code n} people of {@code community} with {@code wealth} copper buy their basket from {@code goods} (taken in
     * place): food first, then their other wants as far as their money and the stores go.
     */
    static Shop shop(int community, int n, long wealth, int[] goods) {
        if (n <= 0) {
            return new Shop(0, SUBSISTENCE, 1);
        }
        long left = wealth;
        int needFood = (int) Math.ceil(FOOD * n / 100.0);
        int ate = 0;
        Good[] foods = Arrays.stream(Good.values()).filter(Good::food).sorted(Comparator.comparingInt(g -> g.price)).toArray(Good[]::new);
        for (Good g : foods) {
            int buy = (int) Math.min(Math.min(goods[g.ordinal()], needFood - ate), left / g.price);
            goods[g.ordinal()] -= buy;
            left -= (long) buy * g.price;
            ate += buy;
        }
        long wanted = 0;
        long got = 0;
        for (Good g : Good.values()) {
            int need = (int) Math.ceil(WANTS[community][g.ordinal()] * n / 100.0);
            if (need == 0) {
                continue;
            }
            int buy = (int) Math.min(Math.min(goods[g.ordinal()], need), left / g.price);
            goods[g.ordinal()] -= buy;
            left -= (long) buy * g.price;
            wanted += (long) need * g.price;
            got += (long) buy * g.price;
        }
        double fed = ate / (double) needFood;
        double rest = wanted == 0 ? 1 : got / (double) wanted;
        return new Shop(wealth - left, (int) Math.round(50 * fed + 50 * Math.min(rest, fed)), fed);
    }

    /** How a community's standard of living (tenths) moves its approval each morning. */
    static int nudge(int sol) {
        return sol >= 70 ? 1 : sol < 20 ? -3 : sol < 40 ? -1 : 0;
    }

    /**
     * Each city group's approval change from the communities' standards of living (by community; -1 where a community
     * has no one): a community its own, a faction the average of the communities holding one of its zeitgeists.
     */
    static int[] nudges(int[] sol, int groups) {
        int[] out = new int[groups];
        for (int g = 0; g < groups; g++) {
            int sum = 0;
            int n = 0;
            for (int k = 0; k < COMMUNITIES; k++) {
                if (sol[k] >= 0 && (k == g || g >= COMMUNITIES && CourtIssues.zeitgeists(g).containsAll(CourtIssues.zeitgeists(k)))) {
                    sum += nudge(sol[k]);
                    n++;
                }
            }
            out[g] = n == 0 ? 0 : Math.round(sum / (float) n);
        }
        return out;
    }

    /** A community's or faction's standard of living (tenths): its own, or its communities' average; -1 if none has people. */
    public static int sol(int group, int[] sol) {
        int sum = 0;
        int n = 0;
        for (int k = 0; k < Math.min(COMMUNITIES, sol.length); k++) {
            if (sol[k] >= 0 && (k == group || group >= COMMUNITIES && CourtIssues.zeitgeists(group).containsAll(CourtIssues.zeitgeists(k)))) {
                sum += sol[k];
                n++;
            }
        }
        return n == 0 ? -1 : sum / n;
    }
}
