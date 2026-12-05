package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import rafasconquest.core.DayClock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The newspaper: one broadsheet page at a time. The front page is the latest edition (yesterday's news, as the heralds
 * tell it); turning forward goes back through older editions. An edition too long for a page runs on to the next.
 */
public final class NewspaperScreen extends Screen {
    private static final int W = 220, H = 250, PAD = 14, TEXT_W = W - 2 * PAD, LINE_H = 9, BODY_TOP = 62, LINES = (H - BODY_TOP - 26) / LINE_H;
    private static final int PAPER = 0xFFEFE9D8, EDGE = 0xFFC9BE9F, INK = 0xFF1A1A1A, FADED = 0xFF6A6050;
    private static final float SCALE = 1.5f;
    private static final int ARROW_Y = H - 20, BACK_X = PAD, FORWARD_X = W - PAD - 23;
    private static final ResourceLocation FORWARD_SPRITE = ResourceLocation.withDefaultNamespace("widget/page_forward"),
            FORWARD_LIT = ResourceLocation.withDefaultNamespace("widget/page_forward_highlighted"),
            BACK_SPRITE = ResourceLocation.withDefaultNamespace("widget/page_backward"),
            BACK_LIT = ResourceLocation.withDefaultNamespace("widget/page_backward_highlighted");

    /** One printed page: the news of {@code day}, part {@code part} of {@code parts}. */
    private record Page(long day, int part, int parts, List<FormattedCharSequence> lines) {
    }

    private final List<Page> pages = new ArrayList<>();
    private int page, left, top;
    private float scale = 1;

    public NewspaperScreen() {
        super(Component.translatable("item.rafasconquest.newspaper"));
    }

    @Override
    protected void init() {
        scale = Math.max(1, Math.min(SCALE, Math.min((width - 8f) / W, (height - 8f) / H)));
        left = (int) ((width - W * scale) / 2);
        top = (int) ((height - H * scale) / 2);
        print();
        page = Mth.clamp(page, 0, pages.size() - 1);
    }

    /** Lays out the editions, newest first, from the chronicle the server sent ("Day N: text" lines, oldest first). */
    private void print() {
        pages.clear();
        long today = minecraft != null && minecraft.level != null ? DayClock.dayIndex(minecraft.level.getDayTime()) : Long.MAX_VALUE;
        Map<Long, List<String>> editions = new LinkedHashMap<>();
        for (String line : ClientPolitics.news()) {
            int colon = line.indexOf(": ");
            long day;
            try {
                day = Long.parseLong(line.substring(4, colon)); // shortcut: parses PoliticsSync's "Day N: " prefix; send days apart if that format changes
            } catch (RuntimeException e) {
                continue;
            }
            if (day < today) { // today's news isn't printed until tomorrow
                editions.computeIfAbsent(day, d -> new ArrayList<>()).add(line.substring(colon + 2));
            }
        }
        List<Long> days = new ArrayList<>(editions.keySet());
        for (int d = days.size() - 1; d >= 0; d--) {
            List<List<FormattedCharSequence>> parts = new ArrayList<>();
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (String item : editions.get(days.get(d))) {
                List<FormattedCharSequence> wrapped = font.split(Component.literal("■ " + item), TEXT_W);
                if (!lines.isEmpty() && lines.size() + 1 + wrapped.size() > LINES) { // the item runs on to the next page
                    parts.add(lines);
                    lines = new ArrayList<>();
                }
                if (!lines.isEmpty()) {
                    lines.add(FormattedCharSequence.EMPTY);
                }
                for (FormattedCharSequence l : wrapped) {
                    if (lines.size() == LINES) {
                        parts.add(lines);
                        lines = new ArrayList<>();
                    }
                    lines.add(l);
                }
            }
            parts.add(lines);
            for (int p = 0; p < parts.size(); p++) {
                pages.add(new Page(days.get(d), p + 1, parts.size(), parts.get(p)));
            }
        }
        if (pages.isEmpty()) {
            pages.add(new Page(-1, 1, 1, font.split(Component.literal("No news yet. The presses wait on the realm's first deeds."), TEXT_W)));
        }
    }

    private void turn(int to) {
        int was = page;
        page = Mth.clamp(to, 0, pages.size() - 1);
        if (page != was && minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
        }
    }

    /** The arrow under a point in paper pixels: 0 newer, 1 older, -1 none. */
    private int arrowAt(double bx, double by) {
        if (by < ARROW_Y || by >= ARROW_Y + 13) {
            return -1;
        }
        if (page > 0 && bx >= BACK_X && bx < BACK_X + 23) {
            return 0;
        }
        return page < pages.size() - 1 && bx >= FORWARD_X && bx < FORWARD_X + 23 ? 1 : -1;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale(scale, scale, 1);
        g.fill(4, 4, W + 4, H + 4, 0x60000000); // shadow
        g.fill(0, 0, W, H, EDGE);
        g.fill(1, 1, W - 1, H - 1, PAPER);

        // The masthead, twice the size, between rules.
        String name = Component.translatable("newspaper.rafasconquest.masthead").getString();
        g.pose().pushPose();
        g.pose().scale(2, 2, 1);
        g.drawString(font, name, (W / 2 - font.width(name)) / 2, PAD / 2 + 1, INK, false);
        g.pose().popPose();
        g.fill(PAD, 36, W - PAD, 37, INK);
        Page p = pages.get(page);
        String date = p.day() < 0 ? "" : "Day " + (p.day() + 1) + "  —  the news of Day " + p.day();
        String part = p.parts() > 1 ? "Page " + p.part() + " of " + p.parts() : "";
        g.drawString(font, date, PAD, 41, FADED, false);
        g.drawString(font, part, W - PAD - font.width(part), 41, FADED, false);
        g.fill(PAD, 52, W - PAD, 53, INK);
        g.fill(PAD, 54, W - PAD, 55, INK);

        for (int l = 0; l < p.lines().size(); l++) {
            g.drawString(font, p.lines().get(l), PAD, BODY_TOP + l * LINE_H, INK, false);
        }
        int hover = arrowAt((mouseX - left) / scale, (mouseY - top) / scale);
        if (page > 0) {
            g.blitSprite(hover == 0 ? BACK_LIT : BACK_SPRITE, BACK_X, ARROW_Y, 23, 13);
        }
        if (page < pages.size() - 1) {
            g.blitSprite(hover == 1 ? FORWARD_LIT : FORWARD_SPRITE, FORWARD_X, ARROW_Y, 23, 13);
        }
        String count = (page + 1) + " / " + pages.size();
        g.drawString(font, count, (W - font.width(count)) / 2, ARROW_Y + 3, FADED, false);
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int arrow = arrowAt((mouseX - left) / scale, (mouseY - top) / scale);
        if (arrow >= 0) {
            turn(page + (arrow == 0 ? -1 : 1));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_LEFT -> turn(page - 1);
            case GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_RIGHT -> turn(page + 1);
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }
}
