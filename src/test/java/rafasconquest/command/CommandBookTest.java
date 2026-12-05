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
        // Tables (their cells' lines interleave) and pictures are left out of the word check.
        String laidOut = pages.stream().flatMap(List::stream).filter(l -> l.kind().compareTo(CommandBook.Kind.IMAGE) < 0)
                .map(CommandBook.Line::text).collect(Collectors.joining(" "));
        String words = text.replaceAll("(?m)^(\\|.*|!\\[.*)$", "").replaceAll("(?m)^(#+ |\\* |---$)", "").replaceAll("\\s+", "");
        assertEquals(words, laidOut.replace("•", "").replaceAll("\\s+", ""));
    }

    @Test
    void chaptersBeforeTheGlossaryTake79Pages() {
        List<CommandBook.Hit> basics = CommandBook.search("The world, life, and death");
        List<CommandBook.Hit> glossary = CommandBook.search("Reading this book");
        int first = basics.get(basics.size() - 1).page(); // the chapter's page, after the contents' mention
        int last = glossary.get(0).page();
        assertEquals(79, last - first); // 63 blank chapter pages, plus the Feuds section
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
    void tablesFitTheirColumnsAndPicturesTheirLines() {
        List<CommandBook.Line> lines = CommandBook.pages("| Move | Result |\n|---|---|\n| Skirmish | 2 points, captives and more besides |\n\n![map](3)\n")
                .stream().flatMap(List::stream).toList();
        assertEquals(CommandBook.Kind.TABLE_HEAD, lines.get(0).kind());
        assertEquals(CommandBook.Kind.TABLE_ROW, lines.get(1).kind());
        assertEquals(CommandBook.Kind.TABLE, lines.get(2).kind());
        List<Integer> widths = lines.get(0).widths();
        assertTrue(widths.stream().mapToInt(Integer::intValue).sum() + widths.size() - 1 <= CommandBook.WIDTH, "widths " + widths);
        for (CommandBook.Line line : lines) {
            if (line.cells() != null && line.kind() != CommandBook.Kind.IMAGE) {
                for (int c = 0; c < line.cells().size(); c++) {
                    assertTrue(line.cells().get(c).length() <= widths.get(c), "cell too wide: " + line.cells().get(c));
                }
            }
        }
        List<CommandBook.Line> picture = lines.stream().filter(l -> l.kind() == CommandBook.Kind.IMAGE).toList();
        assertEquals(3, picture.size());
        assertEquals(List.of("map"), picture.get(0).cells());
    }

    @Test
    void searchGivesExcerptPageAndChapter() {
        CommandBook.Hit hit = CommandBook.search("muster").get(0);
        assertTrue(hit.excerpt().toLowerCase().contains("muster"), hit.excerpt());
        assertEquals("Command Glossary", hit.chapter());
        assertTrue(CommandBook.search("zzzz").isEmpty());
    }
}
