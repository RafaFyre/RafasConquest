package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import rafasconquest.command.CommandBook;

import java.util.List;

/**
 * The Great Book of Conquest, open flat: two pages side by side, turned a spread at a time, with a search bar above the
 * top right. Typing lists every mention of the words in a dropdown (excerpt, page, chapter); clicking one turns there.
 */
public final class GuideScreen extends Screen {
    /** One page's text: the vanilla book's 114 pixels by 14 lines, which CommandBook lays the pages out for. */
    private static final int TEXT_W = 114, LINES = 14, LINE_H = 9, CHAR_W = 6;
    private static final int PAD = 14, PAGE_W = TEXT_W + 2 * PAD, PAGE_H = PAD + LINES * LINE_H + 40, COVER = 7;
    private static final int BOOK_W = 2 * PAGE_W + 2 * COVER, BOOK_H = PAGE_H + 2 * COVER;
    private static final int ROW = 31, EXCERPT_LINES = 2, BAR = 4, SEARCH_W = 200;
    private static final int LEATHER_DARK = 0xFF4A0612, LEATHER = 0xFF7A0A1E, PAPER = 0xFFEDE0BC, PAPER_EDGE = 0xFFC9B48A,
            PAPER_LINE = 0xFFD8C69C, GOLD = 0xFFE8A82C, GOLD_DARK = 0xFF9C6A12, LINK_LIGHT = 0x40C02030, LINK_LINE = 0xFF8A1020;

    /** The book is drawn this many times the GUI's size, if the window has room. */
    private static final float SCALE = 2;
    private static final int ARROW_Y = COVER + PAGE_H - 13 - 8, BACK_X = COVER + 10, FORWARD_X = BOOK_W - COVER - 10 - 23;
    private static final ResourceLocation FORWARD_SPRITE = ResourceLocation.withDefaultNamespace("widget/page_forward"),
            FORWARD_LIT = ResourceLocation.withDefaultNamespace("widget/page_forward_highlighted"),
            BACK_SPRITE = ResourceLocation.withDefaultNamespace("widget/page_backward"),
            BACK_LIT = ResourceLocation.withDefaultNamespace("widget/page_backward_highlighted");

    private final List<Component> pages = CommandBook.components();
    /** The same pages as lines, for the pictures and tables drawn over their blank lines. */
    private final List<List<CommandBook.Line>> layout = CommandBook.layout();
    /** Each picture's size in pixels, read once; {0, 0} if it is missing. */
    private final java.util.Map<String, int[]> imageSizes = new java.util.HashMap<>();
    /** The left page of the open spread, counted in spreads: pages 2s and 2s+1. */
    private int spread;
    /** The book's top left on screen, and its size against the GUI. */
    private int left, top;
    private float scale = 1;

    private EditBox search;
    private List<CommandBook.Hit> hits = List.of();
    private int scroll;
    private boolean dragging;

    public GuideScreen() {
        super(Component.literal("The Great Book of Conquest"));
    }

    @Override
    protected void init() {
        // Twice the GUI's size, or as big as the window allows under the search bar.
        scale = Math.max(1, Math.min(SCALE, Math.min((width - 8f) / BOOK_W, (height - 24f) / BOOK_H)));
        left = (int) ((width - BOOK_W * scale) / 2);
        top = Math.max(20, (int) ((height - BOOK_H * scale) / 2) + 8);

        String query = search == null ? "" : search.getValue(); // kept through a resize
        int w = Math.min(SEARCH_W, (int) (BOOK_W * scale));
        search = new EditBox(font, left + (int) (BOOK_W * scale) - w, top - 17, w, 14, Component.literal("Search"));
        search.setHint(Component.literal("Search the book..."));
        search.setValue(query);
        search.setResponder(q -> {
            hits = CommandBook.search(q);
            scroll = 0;
        });
        addRenderableWidget(search);
        turn(spread);
    }

    private int spreads() {
        return (pages.size() + 1) / 2;
    }

    private void turn(int to) {
        int was = spread;
        spread = Mth.clamp(to, 0, spreads() - 1);
        if (spread != was && minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
        }
    }

    /** A point on screen in the book's own unscaled pixels. */
    private double bookX(double x) {
        return (x - left) / scale;
    }

    private double bookY(double y) {
        return (y - top) / scale;
    }

    /** The page-turn arrows, in book pixels: back on the left page, forward on the right. -1: none there. */
    private int arrowAt(double bx, double by) {
        int y = ARROW_Y;
        if (by < y || by >= y + 13) {
            return -1;
        }
        if (spread > 0 && bx >= BACK_X && bx < BACK_X + 23) {
            return 0;
        }
        return spread < spreads() - 1 && bx >= FORWARD_X && bx < FORWARD_X + 23 ? 1 : -1;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick); // the blurred world and the search box
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        drawBook(g);
        drawPages(g, bookX(mouseX), bookY(mouseY));
        int hover = arrowAt(bookX(mouseX), bookY(mouseY));
        if (spread > 0) {
            g.blitSprite(hover == 0 ? BACK_LIT : BACK_SPRITE, BACK_X, ARROW_Y, 23, 13);
        }
        if (spread < spreads() - 1) {
            g.blitSprite(hover == 1 ? FORWARD_LIT : FORWARD_SPRITE, FORWARD_X, ARROW_Y, 23, 13);
        }
        g.pose().popPose();
        renderHits(g, mouseX, mouseY);
    }

    /** The open book in its own pixels, its top left at 0, 0. */
    private void drawBook(GuiGraphics g) {
        int left = 0, top = 0;
        g.fill(left + 4, top + 4, left + BOOK_W + 4, top + BOOK_H + 4, 0x60000000); // shadow
        g.fill(left, top, left + BOOK_W, top + BOOK_H, LEATHER_DARK);
        g.fill(left + 1, top + 1, left + BOOK_W - 1, top + BOOK_H - 1, LEATHER);
        g.renderOutline(left + 3, top + 3, BOOK_W - 6, BOOK_H - 6, GOLD_DARK); // gold trim round the cover
        int pageTop = top + COVER, centre = left + BOOK_W / 2;
        for (int side = 0; side < 2; side++) {
            int x = left + COVER + side * PAGE_W;
            g.fill(x + (side == 0 ? -2 : 0), pageTop + 2, x + PAGE_W + (side == 1 ? 2 : 0), pageTop + PAGE_H + 2, PAPER_EDGE); // the stack beneath
            g.fill(x, pageTop, x + PAGE_W, pageTop + PAGE_H, PAPER);
            g.renderOutline(x + 4, pageTop + 4, PAGE_W - 8, PAGE_H - 8, PAPER_LINE); // a ruled border on each page
        }
        // Gold corner pieces and clasps at the spine, top and bottom.
        for (int cx : new int[]{left, left + BOOK_W - 9}) {
            for (int cy : new int[]{top, top + BOOK_H - 9}) {
                g.fill(cx, cy, cx + 9, cy + 9, GOLD_DARK);
                g.fill(cx + 1, cy + 1, cx + 8, cy + 8, GOLD);
                g.fill(cx + 3, cy + 3, cx + 6, cy + 6, GOLD_DARK);
            }
        }
        for (int cy : new int[]{top - 2, top + BOOK_H - 5}) {
            g.fill(centre - 5, cy, centre + 5, cy + 7, GOLD_DARK);
            g.fill(centre - 4, cy + 1, centre + 4, cy + 6, GOLD);
        }
        // The fold: the pages darken toward the spine.
        for (int i = 0; i < 8; i++) {
            int shade = (0x38 - i * 7) << 24;
            g.fill(centre - 1 - i, pageTop, centre - i, pageTop + PAGE_H, shade);
            g.fill(centre + i, pageTop, centre + 1 + i, pageTop + PAGE_H, shade);
        }
    }

    /** The style of the page text under a point in book pixels (links carry a click event), or null. */
    private Style styleAt(double bx, double by) {
        for (int side = 0; side < 2; side++) {
            int page = spread * 2 + side, x = COVER + side * PAGE_W + PAD, y = COVER + PAD;
            if (page >= pages.size() || bx < x || bx >= x + TEXT_W || by < y || by >= y + LINES * LINE_H) {
                continue;
            }
            List<FormattedCharSequence> lines = font.split(pages.get(page), TEXT_W);
            int l = (int) ((by - y) / LINE_H);
            return l < lines.size() ? font.getSplitter().componentStyleAtWidth(lines.get(l), (int) (bx - x)) : null;
        }
        return null;
    }

    /** The link under the cursor, named by its insertion (each link's own name), or null when there is none. */
    private String linkAt(double bx, double by) {
        Style style = styleAt(bx, by);
        ClickEvent click = style == null ? null : style.getClickEvent();
        return click != null && click.getAction() == ClickEvent.Action.CHANGE_PAGE ? style.getInsertion() : null;
    }

    /** Pages, with the link under the cursor (every line of it) lit and underlined; links are plain otherwise. */
    private void drawPages(GuiGraphics g, double mouseBX, double mouseBY) {
        String hovered = linkAt(mouseBX, mouseBY);
        for (int side = 0; side < 2; side++) {
            int page = spread * 2 + side;
            if (page >= pages.size()) {
                continue;
            }
            int x = COVER + side * PAGE_W + PAD, y = COVER + PAD;
            List<FormattedCharSequence> lines = font.split(pages.get(page), TEXT_W);
            for (int l = 0; l < Math.min(LINES, lines.size()); l++) {
                int ly = y + l * LINE_H;
                if (hovered != null) {
                    int[] span = {Integer.MAX_VALUE, -1, 0}; // start, end, pen
                    lines.get(l).accept((index, style, codePoint) -> {
                        int w = font.width(FormattedCharSequence.forward(Character.toString(codePoint), style));
                        if (style.getClickEvent() != null && hovered.equals(style.getInsertion())) {
                            span[0] = Math.min(span[0], span[2]);
                            span[1] = span[2] + w;
                        }
                        span[2] += w;
                        return true;
                    });
                    if (span[1] > 0) {
                        g.fill(x + span[0] - 1, ly - 1, x + span[1] + 1, ly + LINE_H - 1, LINK_LIGHT);
                        g.fill(x + span[0], ly + LINE_H - 1, x + span[1], ly + LINE_H, LINK_LINE);
                    }
                }
                g.drawString(font, lines.get(l), x, ly, 0xFF000000, false);
            }
            for (int l = 0; l < layout.get(page).size(); l++) {
                drawSpecial(g, layout.get(page).get(l), x, y + l * LINE_H);
            }
            String number = String.valueOf(page + 1);
            g.drawString(font, number, x + (TEXT_W - font.width(number)) / 2, y + LINES * LINE_H + 6, 0xFF7A6A50, false);
        }
    }

    /** A picture (on its first line) or a table line, drawn at the line's place; other lines are plain text. */
    private void drawSpecial(GuiGraphics g, CommandBook.Line line, int x, int y) {
        if (line.cells() == null) {
            return;
        }
        if (line.kind() == CommandBook.Kind.IMAGE) {
            drawImage(g, line.cells().get(0), line.widths().get(0) * LINE_H, x, y);
            return;
        }
        if (line.kind() == CommandBook.Kind.TABLE_ROW) {
            g.fill(x, y - 1, x + TEXT_W, y, PAPER_EDGE); // a rule above each row
        }
        int cx = x;
        for (int c = 0; c < line.cells().size(); c++) {
            int w = line.widths().get(c) * CHAR_W;
            g.drawString(font, line.cells().get(c), cx, y, line.kind() == CommandBook.Kind.TABLE_HEAD ? LINK_LINE : 0xFF000000, false);
            cx += w;
            if (c < line.cells().size() - 1) {
                g.fill(cx + CHAR_W / 2 - 1, y - 1, cx + CHAR_W / 2, y + LINE_H - 1, PAPER_EDGE); // the rule between columns
                cx += CHAR_W;
            }
        }
        if (line.kind() == CommandBook.Kind.TABLE_HEAD) {
            g.fill(x, y + LINE_H - 1, x + TEXT_W, y + LINE_H, LINK_LINE);
        }
    }

    /** A picture from textures/gui/book/{name}.png, fitted into the page's width and {@code tall} pixels, centred. */
    private void drawImage(GuiGraphics g, String name, int tall, int x, int y) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rafasconquest", "textures/gui/book/" + name + ".png");
        int[] size = imageSizes.computeIfAbsent(name, n -> {
            try (java.io.InputStream in = minecraft.getResourceManager().open(id);
                 com.mojang.blaze3d.platform.NativeImage image = com.mojang.blaze3d.platform.NativeImage.read(in)) {
                return new int[]{image.getWidth(), image.getHeight()};
            } catch (java.io.IOException e) {
                return new int[]{0, 0};
            }
        });
        if (size[0] == 0) { // missing: a box with its name, so the gap is plain
            g.renderOutline(x, y, TEXT_W, tall - 1, PAPER_EDGE);
            g.drawString(font, name, x + 3, y + 3, 0xFF7A6A50, false);
            return;
        }
        float fit = Math.min((float) TEXT_W / size[0], (float) (tall - 1) / size[1]);
        int w = Math.round(size[0] * fit), h = Math.round(size[1] * fit);
        g.blit(id, x + (TEXT_W - w) / 2, y + (tall - 1 - h) / 2, w, h, 0, 0, size[0], size[1], size[0], size[1]);
    }

    // ---- The search dropdown ----

    private int listTop() {
        return search.getY() + search.getHeight() + 2;
    }

    private int visibleRows() {
        return Math.min(hits.size(), Math.max(1, (height - listTop() - 6) / ROW));
    }

    private boolean listShown() {
        return !search.getValue().isBlank();
    }

    private boolean overList(double x, double y) {
        int rows = Math.max(1, visibleRows());
        return listShown() && x >= search.getX() && x < search.getX() + search.getWidth() && y >= listTop() && y < listTop() + rows * ROW;
    }

    private void renderHits(GuiGraphics g, int mouseX, int mouseY) {
        if (!listShown()) {
            return;
        }
        int x = search.getX(), top = listTop(), w = search.getWidth(), rows = visibleRows();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300); // over the pages
        if (hits.isEmpty()) {
            g.fill(x, top, x + w, top + 14, 0xF0100010);
            g.drawString(font, "No mentions", x + 4, top + 3, 0xAAAAAA);
            g.pose().popPose();
            return;
        }
        g.fill(x, top, x + w, top + rows * ROW, 0xF0100010);
        int textWidth = w - BAR - 8;
        for (int r = 0; r < rows; r++) {
            CommandBook.Hit hit = hits.get(scroll + r);
            int y = top + r * ROW;
            if (mouseX >= x && mouseX < x + w - BAR && mouseY >= y && mouseY < y + ROW) {
                g.fill(x, y, x + w - BAR, y + ROW, 0x40FFFFFF);
            }
            List<FormattedCharSequence> lines = font.split(Component.literal("'" + hit.excerpt() + "'"), textWidth);
            for (int l = 0; l < Math.min(EXCERPT_LINES, lines.size()); l++) {
                g.drawString(font, lines.get(l), x + 4, y + 2 + l * 9, 0xFFFFFF);
            }
            g.drawString(font, "P" + hit.page() + ", " + hit.chapter(), x + 4, y + 2 + EXCERPT_LINES * 9, 0xE0C060);
            g.fill(x + 2, y + ROW - 1, x + w - BAR - 2, y + ROW, 0x30FFFFFF);
        }
        // The scrollbar: a thumb as long as the share of mentions in view.
        int barX = x + w - BAR, height = rows * ROW;
        g.fill(barX, top, x + w, top + height, 0xFF303030);
        int thumb = Math.max(8, height * rows / hits.size());
        int thumbY = top + (hits.size() == rows ? 0 : (height - thumb) * scroll / (hits.size() - rows));
        g.fill(barX, thumbY, x + w, thumbY + thumb, 0xFFA0A0A0);
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (overList(mouseX, mouseY) && !hits.isEmpty()) {
            if (mouseX >= search.getX() + search.getWidth() - BAR) {
                dragging = true;
                dragTo(mouseY);
            } else {
                turn((hits.get(scroll + (int) ((mouseY - listTop()) / ROW)).page() - 1) / 2);
            }
            return true;
        }
        int arrow = arrowAt(bookX(mouseX), bookY(mouseY));
        if (arrow >= 0) {
            turn(spread + (arrow == 0 ? -1 : 1));
            return true;
        }
        Style style = styleAt(bookX(mouseX), bookY(mouseY));
        if (style != null && style.getClickEvent() != null && style.getClickEvent().getAction() == ClickEvent.Action.CHANGE_PAGE) {
            turn((Integer.parseInt(style.getClickEvent().getValue()) - 1) / 2);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            dragTo(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void dragTo(double mouseY) {
        int rows = visibleRows();
        double share = (mouseY - listTop()) / (rows * ROW);
        scroll = Mth.clamp((int) Math.round(share * (hits.size() - rows)), 0, hits.size() - rows);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (overList(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, hits.size() - visibleRows()));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (super.keyPressed(keyCode, scanCode, modifiers)) { // the search box takes its keys first
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_LEFT -> turn(spread - 1);
            case GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_RIGHT -> turn(spread + 1);
            default -> {
                return false;
            }
        }
        return true;
    }
}
