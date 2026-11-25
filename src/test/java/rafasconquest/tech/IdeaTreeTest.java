package rafasconquest.tech;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shipped idea tree parses as inline tables, ids are unique, and every need names a real idea. */
class IdeaTreeTest {
    @Test
    void shippedTabsParse() throws Exception {
        Set<String> ids = new HashSet<>();
        Set<String> needs = new HashSet<>();
        int n = 0;
        for (IdeaTree.Section s : IdeaTree.Section.values()) {
            String path = "/rafasconquest_data/idea_tree/" + s.name().toLowerCase() + ".toml";
            try (var in = IdeaTreeTest.class.getResourceAsStream(path)) {
                assertTrue(in != null, path);
                Config c = new TomlParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (Object o : (List<?>) c.get("idea")) {
                    Config t = (Config) o;
                    assertTrue(ids.add(t.get("id")), "duplicate " + t.get("id"));
                    assertTrue(!((List<?>) t.get("ways")).isEmpty(), t.get("id") + " has no ways");
                    if (t.get("needs") instanceof List<?> l) {
                        l.forEach(x -> needs.add((String) x));
                    }
                    n++;
                }
            }
        }
        assertTrue(ids.containsAll(needs), "unknown needs: " + needs.stream().filter(x -> !ids.contains(x)).toList());
        assertEquals(124, n);
    }

    @Test
    void everyRosterCardHasAUnitIdea() throws Exception {
        Set<String> ideas = new HashSet<>();
        try (var in = IdeaTreeTest.class.getResourceAsStream("/rafasconquest_data/idea_tree/units.toml")) {
            Config c = new TomlParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (Object o : (List<?>) c.get("idea")) {
                ideas.add(((Config) o).get("id"));
            }
        }
        java.nio.file.Path arms = java.nio.file.Path.of(IdeaTreeTest.class.getResource("/rafasconquest_units/arms").toURI());
        try (var files = java.nio.file.Files.list(arms)) {
            for (java.nio.file.Path f : files.toList()) {
                String json = java.nio.file.Files.readString(f);
                String id = f.getFileName().toString().replace(".json", "");
                if (json.matches("(?s).*\"roster\":\s*true.*")) {
                    assertTrue(ideas.contains(rafasconquest.peerage.CityIdeas.unitIdea(id)), id + " has no Units idea");
                }
            }
        }
    }

    @Test
    void wayLeansMoveGroups() {
        IdeaTree.Idea wages = new IdeaTree.Idea("wages", IdeaTree.Section.CITY, "Wages", 0, 0, 1, List.of(), List.of("Equal Pay", "Efficiency Bonuses"),
                true, false, 25, List.of("+commonweal -fortune", "+fortune  -commonweal"), "");
        assertEquals(List.of("commonweal"), wages.leaning(0, 1));
        assertEquals(List.of("commonweal"), wages.leaning(1, -1));
        int peasantry = 0;
        int guilds = 1;
        assertEquals(1, rafasconquest.peerage.CourtIssues.leaning(peasantry, wages.leaning(0, 1), wages.leaning(0, -1)));
        assertEquals(-1, rafasconquest.peerage.CourtIssues.leaning(guilds, wages.leaning(0, 1), wages.leaning(0, -1)));
        assertEquals(List.of(), wages.leaning(2, 1)); // no such way: no lean
    }
}
