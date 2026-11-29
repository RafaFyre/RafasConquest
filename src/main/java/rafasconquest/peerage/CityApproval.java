package rafasconquest.peerage;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import rafasconquest.core.SeatCities;
import rafasconquest.people.CityFactions;
import rafasconquest.tech.IdeaTree;

import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * How each group of a city (by {@link CityFactions#ALL} index) approves of its holder, 0 to 100 (50 to start), after
 * Frostpunk 2: court judgements, ways researched and ways decreed move it by how they lean to the group's zeitgeists.
 * A group far from content either way grows fervent (0 to 3) day by day, and calms near the middle. Trust is approval
 * weighted by each group's share of the city; when it falls to nothing an ultimatum runs a day, and if it is not raised
 * by then the city riots (no idea work, no building) until it is Accepted again.
 */
public final class CityApproval {
    public static final int START = 50;
    /** Approval moved per point of leaning. */
    public static final int JUDGED = 4;
    public static final int RESEARCHED = 2;
    public static final int DECREED = 6;
    /** Trust below this is nothing: an ultimatum. Riots end at {@link #ACCEPTED}. */
    public static final int NOTHING = 15;
    public static final int ACCEPTED = 35;
    public static final int ULTIMATUM_TICKS = (int) rafasconquest.core.DayClock.TICKS_PER_DAY;

    /** The day last seen; -1 after a start, so a restart is not taken for a new morning. */
    private static long lastDay = -1;

    private CityApproval() {
    }

    /** "Revered" to "Nothing", for a trust of 0 to 100. */
    public static String trustWord(int trust) {
        return trust >= 75 ? "Revered" : trust >= 55 ? "Respected" : trust >= ACCEPTED ? "Accepted" : trust >= NOTHING ? "Tolerated" : "Nothing";
    }

    /** "Loyal" to "Hostile", for an approval of 0 to 100. */
    public static String relation(int approval) {
        return approval >= 80 ? "Loyal" : approval >= 60 ? "Friendly" : approval >= 40 ? "Content" : approval >= 20 ? "Restless" : "Hostile";
    }

    static CityFactions.Lineup lineup(SeatCities.City c) {
        return CityFactions.lineup(c, ""); // only its groups and shares are used, which do not hang on the name
    }

    /**
     * The lineup with its shares from the city's people by community ({@link CityStock.Stock#people}): a community
     * counts its own, a faction those of the communities holding one of its zeitgeists. The lineup's own (demo) shares
     * while the city has no one.
     */
    public static CityFactions.Lineup shares(CityFactions.Lineup l, int[] people) {
        int[] weights = new int[l.size()];
        long total = 0;
        for (int i = 0; i < l.size(); i++) {
            int g = l.groups()[i];
            for (int k = 0; k < people.length; k++) {
                if (k == g || g >= people.length && CourtIssues.zeitgeists(g).containsAll(CourtIssues.zeitgeists(k))) {
                    weights[i] += people[k];
                }
            }
            total += weights[i];
        }
        if (total == 0) {
            return l;
        }
        int[] shares = new int[l.size()];
        int left = 100;
        for (int i = 0; i < l.size(); i++) {
            shares[i] = i == l.size() - 1 ? left : (int) Math.round(100.0 * weights[i] / total);
            left -= shares[i];
        }
        return new CityFactions.Lineup(l.province(), l.city(), l.groups(), l.names(), l.dyes(), shares, l.colour());
    }

    /** Approval weighted by the city's shares, 0 to 100. */
    static int trust(SeatCities.City c, CityStock.Stock s) {
        CityFactions.Lineup l = shares(lineup(c), s.people(c));
        int sum = 0;
        int weight = 0;
        for (int i = 0; i < l.size(); i++) {
            sum += s.approval[l.groups()[i]] * l.shares()[i];
            weight += l.shares()[i];
        }
        return weight == 0 ? START : Math.round((float) sum / weight);
    }

    /** How full the city's tension is, 0 to 100: low trust, and the fervour of its displeased groups by their share. */
    static int tension(SeatCities.City c, CityStock.Stock s) {
        CityFactions.Lineup l = shares(lineup(c), s.people(c));
        float t = Math.max(0, 50 - trust(c, s)) * 2;
        for (int i = 0; i < l.size(); i++) {
            int g = l.groups()[i];
            if (s.approval[g] < START) {
                t += l.shares()[i] * s.fervour[g] / 3F;
            }
        }
        return Math.min(100, Math.round(t));
    }

    /** Moves each of the city's groups by {@code feeling} (by group index) times {@code step}. */
    static void move(CityStock.Stock s, SeatCities.City c, IntUnaryOperator feeling, int step) {
        for (int g : lineup(c).groups()) {
            s.approval[g] = Math.max(0, Math.min(100, s.approval[g] + feeling.applyAsInt(g) * step));
        }
    }

    /** A way of an idea researched or decreed: each group moved by how the way leans to its zeitgeists. */
    static void way(CityStock.Stock s, SeatCities.City c, String way, int step) {
        IdeaTree.Idea i = IdeaTree.ofWay(way);
        if (i != null) {
            int k = Integer.parseInt(way.substring(way.lastIndexOf(':') + 1));
            move(s, c, g -> CourtIssues.leaning(g, i.leaning(k, 1), i.leaning(k, -1)), step);
        }
    }

    /** A court judgement given in the city seating {@code province}. */
    public static void judged(MinecraftServer server, int province, CourtIssues.Judgement j) {
        SeatCities.City c = CityStock.city(province);
        if (c != null) {
            CityStock data = CityStock.get(server);
            move(data.stock(province), c, j::feeling, JUDGED);
            data.setDirty();
        }
    }

    /** Each second: the ultimatum and riots; each morning: fervour. */
    static void tick(MinecraftServer server, CityStock data) {
        long day = rafasconquest.core.DayClock.dayIndex(server.overworld().getDayTime());
        boolean morning = lastDay >= 0 && day != lastDay;
        lastDay = day;
        if (server.getTickCount() % 20 != 0 && !morning) {
            return;
        }
        for (Map.Entry<Integer, CityStock.Stock> e : data.cities.entrySet()) {
            CityStock.Stock s = e.getValue();
            SeatCities.City c = CityStock.city(e.getKey());
            if (c == null) {
                continue;
            }
            if (morning) {
                for (int g : lineup(c).groups()) {
                    int off = Math.abs(s.approval[g] - START);
                    s.fervour[g] = Math.max(0, Math.min(3, s.fervour[g] + (off >= 30 ? 1 : off <= 15 ? -1 : 0)));
                }
                data.setDirty();
            }
            int trust = trust(c, s);
            String news = null;
            if (s.riots) {
                if (trust >= ACCEPTED) {
                    s.riots = false;
                    news = "The riots are over: the city trusts you again.";
                }
            } else if (s.ultimatum >= 0) {
                if (trust >= NOTHING) {
                    s.ultimatum = -1;
                    news = "The ultimatum is withdrawn.";
                } else if ((s.ultimatum -= 20) <= 0) {
                    s.ultimatum = -1;
                    s.riots = true;
                    news = "The city riots: no ideas are worked on and nothing is built until it trusts you again.";
                }
            } else if (trust < NOTHING) {
                s.ultimatum = ULTIMATUM_TICKS;
                news = "Ultimatum: the city has lost all trust in you. Win it back within a day, or it riots.";
            }
            if (news != null || morning) {
                data.setDirty();
                String said = news;
                CityManager.viewers(server, e.getKey()).forEach(pl -> CityStock.send(pl, e.getKey()));
                if (said != null) { // to the holder, wherever they are
                    server.getPlayerList().getPlayers().stream().filter(pl -> Peerage.get(server).of(pl.getUUID()).hold == e.getKey())
                            .forEach(pl -> pl.sendSystemMessage(Component.literal(said)));
                }
            }
        }
    }
}
