package rafasconquest.peerage;

import com.electronwill.nightconfig.core.Config;
import rafasconquest.RafasConquest;
import rafasconquest.data.DataFiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The issues brought before the throne at court, one {@code .toml} per issue in the data folder's {@code court/} (see
 * the shipped butchered_pig.toml for the fields), and how each city group feels about a judgement.
 */
public final class CourtIssues {
    /** Each group's zeitgeists ({@link #KEYS} index). */
    public static Set<String> zeitgeists(int group) {
        return ZEITGEISTS.get(group);
    }

    /** The city groups' keys, in {@link rafasconquest.people.CityFactions#ALL}'s order. */
    public static final List<String> KEYS = List.of("peasantry", "merchant_guilds", "great_houses", "artificers", "learned", "hedgefolk",
            "banks", "chartered_company", "schools_of_progress", "gun_barons", "shield_oath", "faith_chapter", "culture_roots",
            "trapping_guilds", "winding_rose", "thornwood", "brotherhood_wheel", "breechwardens");
    /** Each group's zeitgeists, in the same order. */
    private static final List<Set<String>> ZEITGEISTS = List.of(Set.of("commonweal"), Set.of("fortune"), Set.of("custom"),
            Set.of("invention"), Set.of("reason"), Set.of("land"), Set.of("invention", "fortune", "reason"),
            Set.of("invention", "fortune", "reason"), Set.of("invention", "commonweal", "reason"), Set.of("invention", "fortune", "custom"),
            Set.of("invention", "commonweal", "custom"), Set.of("invention", "commonweal", "custom"), Set.of("land", "commonweal", "custom"),
            Set.of("land", "fortune", "custom"), Set.of("land", "commonweal", "reason"), Set.of("land", "fortune", "reason"),
            Set.of("invention", "fortune", "custom"), Set.of("invention", "fortune", "reason"));
    private static final Set<String> LOOKS = Set.of("peasant", "craftsman", "merchant", "noble", "priest", "scholar", "hunter", "soldier", "player");

    public record Petitioner(String role, String look, List<String> says) {
    }

    public record Judgement(String text, int gold, double chance, String result, List<Integer> glad, String otherwise,
                            List<Integer> otherwiseGlad, List<String> pleases, List<String> angers, List<String> favours, List<String> slights) {
        /** How group {@code group} (an index into {@link #KEYS}) feels about it: above 0 pleased, below angered. */
        public int feeling(int group) {
            int f = leaning(group, pleases, angers);
            String key = KEYS.get(group);
            return f + (favours.contains(key) ? 2 : 0) - (slights.contains(key) ? 2 : 0);
        }
    }

    /** How group {@code group} leans to something that pleases and angers these zeitgeists: one a zeitgeist it holds. */
    public static int leaning(int group, java.util.Collection<String> pleases, java.util.Collection<String> angers) {
        int f = 0;
        for (String z : ZEITGEISTS.get(group)) {
            f += (pleases.contains(z) ? 1 : 0) - (angers.contains(z) ? 1 : 0);
        }
        return f;
    }

    public record Issue(String id, String title, int weight, List<String> needs, List<Petitioner> petitioners, List<Judgement> judgements) {
    }

    private static List<Issue> issues = List.of();

    private CourtIssues() {
    }

    public static List<Issue> all() {
        return issues;
    }

    /** Reads the issues; a file read later (the user's) replaces one of the same id (the mod's). */
    public static int load() {
        Map<String, Issue> read = new TreeMap<>();
        DataFiles.each("court", (id, c) -> {
            try {
                read.put(id, issue(id, c));
            } catch (RuntimeException e) {
                RafasConquest.LOGGER.warn("[data] Court issue {} skipped: {}", id, e.getMessage());
            }
        });
        issues = List.copyOf(read.values());
        return issues.size();
    }

    static Issue issue(String id, Config c) {
        List<Petitioner> petitioners = new ArrayList<>();
        for (Config p : tables(c, "petitioner")) {
            String look = text(p, "look", "peasant");
            if (!LOOKS.contains(look)) {
                throw new IllegalArgumentException("no such look: " + look + " (one of " + LOOKS + ")");
            }
            petitioners.add(new Petitioner(text(p, "role", ""), look, texts(p, "says")));
        }
        List<Judgement> judgements = new ArrayList<>();
        for (Config o : tables(c, "option")) {
            judgements.add(new Judgement(text(o, "text", ""), number(o, "gold", 0), o.get("chance") instanceof Number n ? n.doubleValue() : 1,
                    text(o, "result", ""), numbers(o, "glad"), text(o, "otherwise", ""), numbers(o, "otherwise_glad"),
                    texts(o, "pleases"), texts(o, "angers"), texts(o, "favours"), texts(o, "slights")));
        }
        List<String> needs = texts(c, "needs");
        for (String need : needs) {
            if (!KEYS.contains(need)) {
                throw new IllegalArgumentException("no such group: " + need);
            }
        }
        if (petitioners.isEmpty() || judgements.isEmpty()) {
            throw new IllegalArgumentException("it needs a petitioner and an option");
        }
        return new Issue(id, text(c, "title", id), number(c, "weight", 1), needs, petitioners, judgements);
    }

    private static List<Config> tables(Config c, String key) {
        return c.get(key) instanceof List<?> list ? list.stream().filter(Config.class::isInstance).map(Config.class::cast).toList() : List.of();
    }

    private static String text(Config c, String key, String otherwise) {
        return c.get(key) instanceof String s ? s : otherwise;
    }

    private static List<String> texts(Config c, String key) {
        Object v = c.get(key);
        return v instanceof List<?> list ? list.stream().map(String::valueOf).toList() : v == null ? List.of() : List.of(v.toString());
    }

    private static List<Integer> numbers(Config c, String key) {
        return c.get(key) instanceof List<?> list ? list.stream().filter(Number.class::isInstance).map(n -> ((Number) n).intValue()).toList() : List.of();
    }

    private static int number(Config c, String key, int otherwise) {
        return c.get(key) instanceof Number n ? n.intValue() : otherwise;
    }
}
