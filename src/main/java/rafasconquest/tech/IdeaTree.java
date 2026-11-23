package rafasconquest.tech;

import com.electronwill.nightconfig.core.Config;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.data.DataFiles;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A city's Idea Tree, as Frostpunk 2's: the ideas a city develops, sorted into sections (FP2's tabs). A technology is
 * then researched one way (FP2's variants) at a time, and each way put in force by decree; a law skips research.
 * Read from {@code mods/RafasConquest/idea_tree}, one file per section; a file of the player's own replaces the mod's.
 */
public final class IdeaTree {
    public static final String FOLDER = "idea_tree";
    /** A building's side when its idea gives none. */
    public static final int SIZE = 25;

    /** FP2's tabs; Frostland becomes the countryside. Each names its axis' two zeitgeists, or none. */
    public enum Section {
        HEATING("Heating", "Invention", "The Land"),
        RESOURCES("Resources", "Invention", "The Land"),
        COUNTRYSIDE("Countryside", "Invention", "The Land"),
        CITY("City", "Commonweal", "Fortune"),
        SOCIETY("Society", "Reason", "Custom"),
        HUBS("Hubs", null, null),
        UNITS("Units", null, null);

        public final String title;
        public final String first;
        public final String second;

        Section(String title, String first, String second) {
            this.title = title;
            this.first = first;
            this.second = second;
        }

        static Section parse(String file) {
            for (Section s : values()) {
                if (s.name().equalsIgnoreCase(file)) {
                    return s;
                }
            }
            return null;
        }
    }

    /**
     * An idea: where it is drawn ({@code x} across and {@code y} down its section, 0 to 100), how deep it sits (1 with
     * no needs), the ideas developed first, its ways, whether it is a law, and whether its ways are buildings of
     * {@code size} blocks a side, and each way's lean: the zeitgeists it pleases and angers, as "+land -invention", and the band of
     * its tab it sits in ("" for none; "land/infantry" is the Infantry band under Land).
     */
    public record Idea(String id, Section section, String name, int x, int y, int tier, List<String> needs, List<String> ways,
                       boolean law, boolean builds, int size, List<String> lean, String group) {
        /** A way's key, as saved and sent: {@code id:index}. */
        public String way(int k) {
            return id + ":" + k;
        }

        /** The zeitgeists way {@code k} pleases ({@code sign} 1, written "+land") or angers (-1, "-land"). */
        public List<String> leaning(int k, int sign) {
            List<String> out = new ArrayList<>();
            if (k < lean.size()) {
                for (String w : lean.get(k).trim().split(" +")) {
                    if (w.length() > 1 && w.charAt(0) == (sign > 0 ? '+' : '-')) {
                        out.add(w.substring(1));
                    }
                }
            }
            return out;
        }
    }

    private static List<Idea> cached;

    private IdeaTree() {
    }

    /** Every idea, read once (again after {@link #reset}). */
    public static synchronized List<Idea> all() {
        if (cached == null) {
            cached = load();
        }
        return cached;
    }

    public static synchronized void reset() {
        cached = null;
    }

    @Nullable
    public static Idea get(String id) {
        return all().stream().filter(i -> i.id().equals(id)).findFirst().orElse(null);
    }

    /** The idea a way key ({@code id:index}) belongs to, or null. */
    @Nullable
    public static Idea ofWay(String key) {
        int c = key.lastIndexOf(':');
        Idea i = c < 0 ? null : get(key.substring(0, c));
        int k = c < 0 ? -1 : index(key.substring(c + 1));
        return i != null && k >= 0 && k < i.ways().size() ? i : null;
    }

    /** A way key's name, or the key if it is unknown. */
    public static String wayName(String key) {
        Idea i = ofWay(key);
        return i == null ? key : i.ways().get(index(key.substring(key.lastIndexOf(':') + 1)));
    }

    private static int index(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Every idea, section by section in order, read from the files now. */
    public static List<Idea> load() {
        Map<Section, List<Config>> bySection = new EnumMap<>(Section.class);
        DataFiles.each(FOLDER, (file, c) -> {
            Section section = Section.parse(file);
            if (section == null) {
                RafasConquest.LOGGER.warn("[ideas] {}.toml isn't named after a section (heating, resources, countryside, city, society, hubs, units); skipped", file);
                return;
            }
            List<Config> ideas = new ArrayList<>();
            if (c.get("idea") instanceof List<?> entries) {
                for (Object entry : entries) {
                    if (entry instanceof Config t && t.get("id") instanceof String) {
                        ideas.add(t);
                    }
                }
            }
            bySection.put(section, ideas); // the player's file comes after the mod's, so it wins
        });
        List<Idea> out = new ArrayList<>();
        bySection.forEach((section, list) -> out.addAll(layout(section, list)));
        return List.copyOf(out);
    }

    /** A section's ideas, each placed by its depth in the section's needs (a column a depth), unless the file places it. */
    private static List<Idea> layout(Section section, List<Config> list) {
        Map<String, Config> byId = new HashMap<>();
        list.forEach(t -> byId.put(t.get("id"), t));
        Map<String, Integer> depth = new HashMap<>();
        for (Config t : list) {
            depth(t.get("id"), byId, depth, 0);
        }
        int deepest = depth.values().stream().mapToInt(Integer::intValue).max().orElse(1);
        List<String> bands = bands(list);
        Map<String, Integer> inColumn = new HashMap<>(); // by band and depth
        list.forEach(t -> inColumn.merge(group(t) + "#" + depth.get((String) t.get("id")), 1, Integer::sum));
        Map<String, Integer> seen = new HashMap<>();
        List<Idea> out = new ArrayList<>();
        for (Config t : list) {
            String id = t.get("id");
            int d = depth.get(id);
            String cell = group(t) + "#" + d;
            int row = seen.merge(cell, 1, Integer::sum) - 1;
            int b = bands.indexOf(group(t));
            int lo = b * 100 / bands.size();
            int hi = (b + 1) * 100 / bands.size();
            int x = t.get("x") instanceof Number n ? percent(n) : deepest <= 1 ? 50 : (d - 1) * 100 / (deepest - 1);
            int y = t.get("y") instanceof Number n ? percent(n) : lo + (2 * row + 1) * (hi - lo) / (2 * inColumn.get(cell));
            out.add(new Idea(id, section, t.get("name") instanceof String s ? s : id, x, y, d, strings(t.get("needs")), strings(t.get("ways")),
                    Boolean.TRUE.equals(t.get("law")), Boolean.TRUE.equals(t.get("builds")), t.get("size") instanceof Number n ? Math.max(9, n.intValue()) : SIZE, strings(t.get("lean")), group(t)));
        }
        return out;
    }

    private static String group(Config t) {
        return t.get("group") instanceof String g ? g : "";
    }

    /** A section's bands, in the order its ideas first name them; one ("") if it has none. */
    private static List<String> bands(List<Config> list) {
        List<String> out = new ArrayList<>();
        list.forEach(t -> {
            if (!out.contains(group(t))) {
                out.add(group(t));
            }
        });
        return out.isEmpty() ? List.of("") : out;
    }

    /** 1 with no needs in the section, else one more than the deepest need; a loop counts as no need. */
    private static int depth(String id, Map<String, Config> byId, Map<String, Integer> memo, int guard) {
        Integer known = memo.get(id);
        if (known != null) {
            return known;
        }
        int d = 1;
        Config t = byId.get(id);
        if (t != null && guard < 64) {
            for (String need : strings(t.get("needs"))) {
                if (byId.containsKey(need)) {
                    d = Math.max(d, depth(need, byId, memo, guard + 1) + 1);
                }
            }
        }
        memo.put(id, d);
        return d;
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> list) {
            list.forEach(o -> out.add(String.valueOf(o)));
        }
        return List.copyOf(out);
    }

    private static int percent(Number n) {
        return Math.max(0, Math.min(100, n.intValue()));
    }
}
