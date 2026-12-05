package rafasconquest.command;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandBookTest {
    @Test
    void everyPageFitsAndNoWordIsLost() {
        String text = CommandBook.read();
        List<List<CommandBook.Line>> pages = CommandBook.pages(text);
        for (List<CommandBook.Line> page : pages) {
            assertTrue(page.size() <= CommandBook.LINES, "page too long: " + page);
            for (CommandBook.Line line : page) {
                boolean bold = line.kind() == CommandBook.Kind.HEADING || line.kind() == CommandBook.Kind.SUBHEADING;
                assertTrue(line.text().length() <= (bold ? CommandBook.BOLD_WIDTH : CommandBook.WIDTH), "line too wide: " + line.text());
            }
        }
        String laidOut = pages.stream().flatMap(List::stream).map(CommandBook.Line::text).collect(Collectors.joining(" "));
        String words = text.replaceAll("(?m)^(#+ |\\* |---$)", "").replaceAll("\\s+", "");
        assertEquals(words, laidOut.replace("•", "").replaceAll("\\s+", ""));
    }

    @Test
    void chaptersBeforeTheGlossaryTake63Pages() {
        List<CommandBook.Hit> basics = CommandBook.search("The world, life, and death");
        List<CommandBook.Hit> glossary = CommandBook.search("Reading this book");
        int first = basics.get(basics.size() - 1).page(); // the chapter's page, after the contents' mention
        int last = glossary.get(0).page();
        assertEquals(63, last - first);
        assertEquals("Command Glossary", glossary.get(0).chapter());
    }

    @Test
    void everyContentsEntryLinksToItsOwnChapter() {
        List<CommandBook.Line> contents = CommandBook.pages(CommandBook.read()).stream().flatMap(List::stream)
                .dropWhile(l -> l.kind() != CommandBook.Kind.HEADING)          // from the Table of Contents heading
                .dropWhile(l -> l.kind() == CommandBook.Kind.HEADING)          // (two lines: it wraps)
                .takeWhile(l -> l.kind() != CommandBook.Kind.HEADING)         // to the next chapter
                .filter(l -> l.source() != null).toList();
        assertTrue(contents.size() > 50, "contents lines: " + contents.size());
        for (CommandBook.Line line : contents) {
            assertTrue(line.link() > 0, "not linked: " + line.source());
        }
        List<Integer> laws = contents.stream().filter(l -> l.source().startsWith("laws")).map(CommandBook.Line::link).distinct().toList();
        assertEquals(2, laws.size(), "CMV and GSV laws are different pages");
        assertTrue(contents.stream().noneMatch(l -> l.text().contains("•")));
    }

    @Test
    void searchGivesExcerptPageAndChapter() {
        CommandBook.Hit hit = CommandBook.search("muster").get(0);
        assertTrue(hit.excerpt().toLowerCase().contains("muster"), hit.excerpt());
        assertEquals("Command Glossary", hit.chapter());
        assertTrue(CommandBook.search("zzzz").isEmpty());
    }
}
