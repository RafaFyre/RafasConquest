package rafasconquest.tech;

import com.electronwill.nightconfig.core.Config;
import rafasconquest.RafasConquest;
import rafasconquest.data.DataFiles;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A city's Idea Tree, as Frostpunk 2's: the ideas a city researches, sorted into sections (FP2's tabs), each idea with one
 * way of doing it per zeitgeist of its section's axis. Read from {@code mods/RafasConquest/ideas}, one file per section;
 * a file of the player's own replaces the mod's for that section.
 */
public final class IdeaTree {
    public static final String FOLDER = "ideas";

    /** FP2's tabs, Heating left out (no frost here); Frostland becomes the countryside. Each names its axis' two zeitgeists, or none. */
    public enum Section {
        RESOURCES("Resources", "Invention", "The Land"),
        COUNTRYSIDE("Countryside", "Invention", "The Land"),
        CITY("City", "Commonweal", "Fortune"),
        SOCIETY("Society", "Reason", "Custom"),
        HUBS("Hubs", null, null);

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
     * An idea: where it is drawn ({@code x} across and {@code y} down its section, 0 to 100), the ideas researched first
     * (same section), and its two ways, one per zeitgeist of the section's axis (empty for a hub).
     */
    public record Idea(String id, Section section, String name, int x, int y, List<String> needs, List<String> ways) {
    }

    private IdeaTree() {
    }

    /** Every idea, section by section in order. */
    public static List<Idea> load() {
        Map<Section, List<Idea>> bySection = new EnumMap<>(Section.class);
        DataFiles.each(FOLDER, (file, c) -> {
            Section section = Section.parse(file);
            if (section == null) {
                RafasConquest.LOGGER.warn("[ideas] {}.toml isn't named after a section (resources, countryside, city, society, hubs); skipped", file);
                return;
            }
            List<Idea> ideas = new ArrayList<>();
            if (c.get("idea") instanceof List<?> entries) {
                for (Object entry : entries) {
                    if (entry instanceof Config t && t.get("id") instanceof String id) {
                        String name = t.get("name") instanceof String n ? n : id;
                        ideas.add(new Idea(id, section, name, percent(t.get("x")), percent(t.get("y")), strings(t.get("needs")), strings(t.get("ways"))));
                    }
                }
            }
            bySection.put(section, ideas); // the player's file comes after the mod's, so it wins
        });
        return bySection.values().stream().flatMap(List::stream).toList();
    }

    private static List<String> strings(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> list) {
            list.forEach(o -> out.add(String.valueOf(o)));
        }
        return List.copyOf(out);
    }

    private static int percent(Object v) {
        return v instanceof Number n ? Math.max(0, Math.min(100, n.intValue())) : 0;
    }
}
