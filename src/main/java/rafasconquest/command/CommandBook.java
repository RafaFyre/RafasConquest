package rafasconquest.command;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Great Book of Conquest: the welcome, the table of contents, the chapters and the command glossary, laid out from
 * command_book.txt for GuideScreen and its search. {@code /commands} gives the book (GuideBookItem).
 */
public final class CommandBook {
    /** A book page holds 14 lines of about 114 pixels; most letters are 6, so 19 to a line (bold: 16). */
    static final int LINES = 14, WIDTH = 19, BOLD_WIDTH = 16;
    /** Characters of the page kept either side of a search match. */
    private static final int AROUND = 35;

    /**
     * HEADING ("# "): a chapter, on a new page. SUBHEADING ("## "): bold, no new page. ITEM ("* "): indented.
     * IMAGE ("![name](lines)"): a picture lines tall. TABLE_HEAD, TABLE_ROW, TABLE: a table's header, the first line of
     * a row, and a row's further lines ("| a | b |" rows; a "|---|---|" line after the first makes it the header).
     */
    public enum Kind { HEADING, SUBHEADING, ITEM, COMMAND, TEXT, IMAGE, TABLE_HEAD, TABLE_ROW, TABLE }

    /** How far an item is indented. */
    static final String INDENT = "  ";
    /** The chapter whose headings and items link to the rest of the book. */
    static final String CONTENTS = "Table of Contents";

    /**
     * One line of a page. {@code source}: the whole heading or item it was wrapped from (null for other lines);
     * {@code link}: the page (from 0) it turns to when clicked, or -1. {@code cells}, {@code widths}: a table line's
     * cell texts and column widths (in characters); an image's first line: its name and height in lines. Else null.
     */
    public record Line(String text, Kind kind, String source, int link, List<String> cells, List<Integer> widths) {
        Line(String text, Kind kind) {
            this(text, kind, null, -1);
        }

        Line(String text, Kind kind, String source, int link) {
            this(text, kind, source, link, null, null);
        }

        Line linked(int page) {
            return new Line(text, kind, source, page, cells, widths);
        }
    }

    /** The default height of a picture, in lines. */
    static final int IMAGE_LINES = 6;

    /** A mention of a searched word: the text about it, its page (from 1) and the chapter it is in. */
    public record Hit(String excerpt, int page, String chapter) {
    }

    private CommandBook() {
    }

    public static void give(ServerPlayer player) {
        ItemStack book = new ItemStack(rafasconquest.content.ConquestContent.GUIDE_BOOK.get());
        if (!player.getInventory().add(book)) {
            player.drop(book, false);
        }
    }

    /** Every page of the book, styled. */
    public static List<Component> components() {
        List<Component> pages = new ArrayList<>();
        for (List<Line> page : pages(read())) {
            MutableComponent text = Component.empty();
            for (Line line : page) {
                if (line.kind().compareTo(Kind.IMAGE) >= 0) { // pictures and tables: GuideScreen draws them over a blank line
                    text.append("\n");
                    continue;
                }
                String words = line.text();
                if (line.kind() == Kind.ITEM) { // the indent is never underlined
                    text.append(INDENT);
                    words = words.substring(INDENT.length());
                }
                MutableComponent part = Component.literal(words).withStyle(switch (line.kind()) {
                    case HEADING, SUBHEADING -> ChatFormatting.BOLD;
                    case COMMAND -> ChatFormatting.DARK_BLUE;
                    default -> ChatFormatting.RESET;
                });
                if (line.link() >= 0) { // looks plain; GuideScreen highlights it under the cursor and turns there on a click
                    part.withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, String.valueOf(line.link() + 1)))
                            .withInsertion(line.source())); // tells apart links to one page (a section and its first entry)
                }
                text.append(part).append("\n");
            }
            pages.add(text);
        }
        return pages;
    }

    static String read() {
        try (InputStream in = CommandBook.class.getResourceAsStream("/rafasconquest/command_book.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every page of the book as its lines, for GuideScreen to draw the pictures and tables. */
    public static List<List<Line>> layout() {
        return pages(read());
    }

    /** Every mention of {@code query} in the book, in page order. */
    public static List<Hit> search(String query) {
        if (searched == null) {
            searched = pages(read());
        }
        return search(searched, query);
    }

    /** The laid-out book, kept for searching as each letter is typed. */
    private static List<List<Line>> searched;

    static List<Hit> search(List<List<Line>> pages, String query) {
        List<Hit> hits = new ArrayList<>();
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return hits;
        }
        String chapter = "Welcome";
        for (int p = 0; p < pages.size(); p++) {
            StringBuilder heading = new StringBuilder();
            StringBuilder text = new StringBuilder();
            for (Line line : pages.get(p)) {
                if (line.kind() == Kind.HEADING) {
                    heading.append(heading.isEmpty() ? "" : " ").append(line.text());
                }
                if (!line.text().isEmpty()) {
                    text.append(text.isEmpty() ? "" : " ").append(line.text());
                }
            }
            if (!heading.isEmpty()) {
                chapter = heading.toString();
            }
            String page = text.toString();
            String lower = page.toLowerCase(Locale.ROOT);
            for (int at = lower.indexOf(q); at >= 0; at = lower.indexOf(q, at + q.length())) {
                hits.add(new Hit(excerpt(page, at, q.length()), p + 1, chapter));
            }
        }
        return hits;
    }

    /** The words about a match, cut at spaces, with "..." where the page goes on. */
    static String excerpt(String page, int at, int length) {
        int start = Math.max(0, at - AROUND);
        if (start > 0) {
            int space = page.indexOf(' ', start);
            start = space < 0 || space >= at ? start : space + 1;
        }
        int end = Math.min(page.length(), at + length + AROUND);
        if (end < page.length()) {
            int space = page.lastIndexOf(' ', end);
            end = space < at + length ? end : space;
        }
        return (start > 0 ? "..." : "") + page.substring(start, end) + (end < page.length() ? "..." : "");
    }

    /**
     * Lays the text out in pages: "# " lines are chapters (each starts a page), "## " bold headings, "* " bullets,
     * "/" lines commands, blank lines end an entry, "---" ends the page (blank pages too, for chapters to be written),
     * "| a | b |" lines a table, "![name](lines)" a picture from textures/gui/book/name.png.
     * An entry that fits on one page is never split across two.
     */
    static List<List<Line>> pages(String text) {
        List<List<Line>> pages = new ArrayList<>();
        List<List<Line>> page = new ArrayList<>(List.of(new ArrayList<>())); // the page being filled, boxed for the helper
        List<Line> entry = new ArrayList<>();
        List<String[]> table = new ArrayList<>();
        boolean[] header = {false};
        for (String raw : (text + "\n\n").split("\r?\n", -1)) { // -1 keeps the closing blank lines that flush the last entry
            if (raw.startsWith("|")) {
                if (raw.matches("\\|[-:| ]*-[-:| ]*")) { // |---|---|: the row above is the header
                    header[0] = table.size() == 1;
                } else {
                    table.add(raw.replaceAll("^\\||\\|\\s*$", "").split("\\|", -1));
                }
                continue;
            }
            if (!table.isEmpty()) {
                table(table, header[0], entry);
                table.clear();
                header[0] = false;
            }
            if (raw.startsWith("![") && raw.contains("]")) { // ![name](lines)
                String name = raw.substring(2, raw.indexOf(']')).trim();
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\]\\((\\d+)\\)").matcher(raw);
                int tall = Math.max(1, Math.min(LINES, m.find() ? Integer.parseInt(m.group(1)) : IMAGE_LINES));
                entry.add(new Line("", Kind.IMAGE, null, -1, List.of(name), List.of(tall)));
                for (int i = 1; i < tall; i++) {
                    entry.add(new Line("", Kind.IMAGE));
                }
                continue;
            }
            if (raw.isBlank() || raw.equals("---")) {
                place(entry, page, pages);
                if (raw.equals("---")) {
                    pages.add(page.get(0));
                    page.set(0, new ArrayList<>());
                }
                continue;
            }
            Kind kind = raw.startsWith("# ") ? Kind.HEADING : raw.startsWith("## ") ? Kind.SUBHEADING
                    : raw.startsWith("* ") ? Kind.ITEM : raw.startsWith("/") ? Kind.COMMAND : Kind.TEXT;
            String body = (switch (kind) {
                case HEADING, ITEM -> raw.substring(2);
                case SUBHEADING -> raw.substring(3);
                default -> raw;
            }).trim();
            boolean bold = kind == Kind.HEADING || kind == Kind.SUBHEADING;
            String indent = kind == Kind.ITEM ? INDENT : "";
            String source = kind == Kind.HEADING || kind == Kind.SUBHEADING || kind == Kind.ITEM ? body : null;
            for (String wrapped : wrap(body, (bold ? BOLD_WIDTH : WIDTH) - indent.length())) {
                entry.add(new Line(indent + wrapped, kind, source, -1));
            }
            if (kind == Kind.HEADING) { // a chapter title travels with the entry after it
                entry.add(new Line("", Kind.TEXT));
            }
        }
        if (!page.get(0).isEmpty()) {
            pages.add(page.get(0));
        }
        link(pages);
        return pages;
    }

    /**
     * Links the table of contents: a section heading turns to the chapter of that name, an item under it to the first
     * heading of that name inside that chapter. Names match without regard to case; one not found stays unlinked.
     */
    static void link(List<List<Line>> pages) {
        record Anchor(Kind kind, String name, int page) {
        }
        List<Anchor> anchors = new ArrayList<>();
        String last = null;
        boolean inContents = false;
        for (int p = 0; p < pages.size(); p++) {
            for (Line line : pages.get(p)) {
                if (line.source() == null || line.source() == last) {
                    continue; // a wrapped heading counts once: its lines share one source string
                }
                last = line.source();
                if (line.kind() == Kind.HEADING) {
                    inContents = line.source().equalsIgnoreCase(CONTENTS);
                }
                if (!inContents && line.kind() != Kind.ITEM) {
                    anchors.add(new Anchor(line.kind(), line.source(), p));
                }
            }
        }
        inContents = false;
        int chapter = -1; // the anchor of the section being listed in the contents
        for (List<Line> page : pages) {
            for (int i = 0; i < page.size(); i++) {
                Line line = page.get(i);
                if (line.kind() == Kind.HEADING) {
                    inContents = line.source().equalsIgnoreCase(CONTENTS);
                }
                if (!inContents || line.source() == null) {
                    continue;
                }
                int target = -1;
                if (line.kind() == Kind.SUBHEADING) {
                    chapter = -1;
                    for (int a = 0; a < anchors.size() && chapter < 0; a++) {
                        if (anchors.get(a).kind() == Kind.HEADING && anchors.get(a).name().equalsIgnoreCase(line.source())) {
                            chapter = a;
                        }
                    }
                    target = chapter < 0 ? -1 : anchors.get(chapter).page();
                } else if (line.kind() == Kind.ITEM && chapter >= 0) {
                    for (int a = chapter + 1; a < anchors.size() && anchors.get(a).kind() != Kind.HEADING; a++) {
                        if (anchors.get(a).name().equalsIgnoreCase(line.source())) {
                            target = anchors.get(a).page();
                            break;
                        }
                    }
                }
                if (target >= 0) {
                    page.set(i, line.linked(target));
                }
            }
        }
    }

    /** Puts a finished entry on the page, turning the page first if it is a chapter or will not fit. */
    private static void place(List<Line> entry, List<List<Line>> current, List<List<Line>> pages) {
        if (entry.isEmpty()) {
            return;
        }
        List<Line> page = current.get(0);
        boolean heading = entry.get(0).kind() == Kind.HEADING;
        if (!page.isEmpty() && (heading || page.size() + 1 + entry.size() > LINES)) {
            pages.add(page);
            page = new ArrayList<>();
        }
        if (!page.isEmpty()) {
            page.add(new Line("", Kind.TEXT));
        }
        for (Line line : entry) {
            if (page.size() == LINES) { // an entry longer than a page runs on
                pages.add(page);
                page = new ArrayList<>();
            }
            page.add(line);
        }
        current.set(0, page);
        entry.clear();
    }

    /**
     * A table's lines: each column as wide as its longest word, the room left shared by how much more its cells hold,
     * a character's gap between columns for the rule; each cell wrapped to its column, a row as tall as its tallest.
     */
    static void table(List<String[]> rows, boolean header, List<Line> entry) {
        int n = rows.stream().mapToInt(r -> r.length).max().orElse(1);
        int room = WIDTH - (n - 1);
        int[] w = new int[n];
        int[] longest = new int[n];
        for (String[] row : rows) {
            for (int c = 0; c < row.length; c++) {
                String cell = row[c].trim();
                longest[c] = Math.max(longest[c], cell.length());
                for (String word : cell.split(" +")) {
                    w[c] = Math.max(w[c], word.length());
                }
            }
        }
        int sum = 0;
        for (int c = 0; c < n; c++) {
            w[c] = Math.max(1, w[c]);
            sum += w[c];
        }
        if (sum > room) { // long words: shrink every column (wrap cuts the words)
            for (int c = 0; c < n; c++) {
                w[c] = Math.max(1, w[c] * room / sum);
            }
        }
        int left = room - java.util.Arrays.stream(w).sum(), want = 0;
        for (int c = 0; c < n; c++) {
            want += Math.max(0, longest[c] - w[c]);
        }
        for (int c = 0; c < n && want > 0; c++) {
            w[c] += left * Math.max(0, longest[c] - w[c]) / want;
        }
        List<Integer> widths = java.util.Arrays.stream(w).boxed().toList();
        for (int r = 0; r < rows.size(); r++) {
            List<List<String>> cells = new ArrayList<>();
            int tall = 1;
            for (int c = 0; c < n; c++) {
                List<String> wrapped = c < rows.get(r).length && !rows.get(r)[c].isBlank() ? wrap(rows.get(r)[c].trim(), w[c]) : List.of();
                cells.add(wrapped);
                tall = Math.max(tall, wrapped.size());
            }
            for (int i = 0; i < tall; i++) {
                List<String> line = new ArrayList<>();
                for (List<String> cell : cells) {
                    line.add(i < cell.size() ? cell.get(i) : "");
                }
                Kind kind = r == 0 && header ? Kind.TABLE_HEAD : i == 0 ? Kind.TABLE_ROW : Kind.TABLE;
                entry.add(new Line(String.join(" ", line).trim(), kind, null, -1, line, widths));
            }
        }
    }

    static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" +")) {
            while (word.length() > width) { // a word too long for any line is cut
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                lines.add(word.substring(0, width));
                word = word.substring(width);
            }
            if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
