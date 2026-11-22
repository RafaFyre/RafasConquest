package rafasconquest.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.tech.IdeaTree;
import rafasconquest.tech.IdeaTree.Idea;
import rafasconquest.tech.IdeaTree.Section;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A city's Idea Tree, opened from the city manager (button or R), laid out as Frostpunk 2's: a tab per section along the
 * top, the section's ideas as little dark boxes on a grey sheet, a black curved line from each idea to every one that
 * needs it. Hovering shows the idea's two ways, one per zeitgeist of the section's axis. For looking only so far.
 */
public class IdeaTreeScreen extends Screen {
    private static final int FRAME = 0xFF0E0F11;
    private static final int PANEL = 0xFFD8D8D8;
    private static final int LINE = 0xFF7A7A7A;
    private static final int INK = 0xFF2A2A2A;
    private static final int IDEA = 0xFF1C1C1C;
    private static final int WAVE = 0xFF000000;
    private static final int HOVER = 0xFFE0C060;
    private static final int MARGIN = 6;
    private static final int TABS = 20;
    private static final int TOP = 42;
    private static final int HEADER = 22;
    private static final int PAD = 16;
    private static final int SIZE = 10;

    private final Screen parent;
    private Section section = Section.RESOURCES;
    private List<Idea> ideas = List.of();
    private final Map<String, Idea> byId = new HashMap<>();

    public IdeaTreeScreen(Screen parent) {
        super(Component.literal("Idea Tree"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ideas = IdeaTree.load(); // shortcut: read on this machine, right in single player; a dedicated server's client sees its own files until research is sent
        byId.clear();
        ideas.forEach(i -> byId.put(i.id(), i));
        Section[] all = Section.values();
        int w = (width - 2 * MARGIN - 20) / all.length;
        for (int i = 0; i < all.length; i++) {
            Section s = all[i];
            Button tab = Button.builder(Component.literal(s.title), b -> {
                section = s;
                rebuildWidgets();
            }).bounds(MARGIN + i * w, TABS, w - 2, 18).build();
            tab.active = s != section; // the open tab shows pressed
            addRenderableWidget(tab);
        }
        addRenderableWidget(Button.builder(Component.literal("✕"), b -> onClose()).bounds(width - MARGIN - 14, 4, 14, 14).build());
    }

    private int bodyTop() {
        return TOP + HEADER;
    }

    private int bottom() {
        return height - MARGIN;
    }

    private int boxX(Idea i) {
        return MARGIN + PAD + i.x() * (width - 2 * MARGIN - 2 * PAD - SIZE) / 100;
    }

    private int boxY(Idea i) {
        return bodyTop() + PAD + i.y() * (bottom() - bodyTop() - 2 * PAD - SIZE) / 100;
    }

    private List<Idea> shown() {
        return ideas.stream().filter(i -> i.section() == section).toList();
    }

    @Nullable
    private Idea ideaAt(double mouseX, double mouseY) {
        for (Idea i : shown()) {
            int x = boxX(i);
            int y = boxY(i);
            if (mouseX >= x - 1 && mouseX < x + SIZE + 1 && mouseY >= y - 1 && mouseY < y + SIZE + 1) {
                return i;
            }
        }
        return null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, FRAME);
        g.drawString(font, title, MARGIN + 2, 6, 0xF4EEDC, false);
        int left = MARGIN;
        int right = width - MARGIN;
        g.fill(left, TOP, right, bottom(), PANEL);
        g.renderOutline(left, TOP, right - left, bottom() - TOP, LINE);
        g.hLine(left, right - 1, bodyTop(), LINE);
        String head = section.first == null ? section.title : section.first + "   ⟷   " + section.second;
        g.drawString(font, head, (width - font.width(head)) / 2, TOP + (HEADER - 8) / 2, INK, false);
        List<Idea> shown = shown();
        g.drawManaged(() -> {
            for (Idea i : shown) {
                for (String need : i.needs()) {
                    Idea from = byId.get(need);
                    if (from != null && from.section() == section) {
                        TechTreeScreen.arrow(g, boxX(from), boxY(from), boxX(i), boxY(i), SIZE, WAVE);
                    }
                }
            }
        });
        Idea hovered = ideaAt(mouseX, mouseY);
        for (Idea i : shown) {
            int x = boxX(i);
            int y = boxY(i);
            g.fill(x, y, x + SIZE, y + SIZE, IDEA);
            if (i == hovered) {
                g.renderOutline(x - 1, y - 1, SIZE + 2, SIZE + 2, HOVER);
            }
        }
        for (net.minecraft.client.gui.components.Renderable widget : renderables) { // the widgets only: 1.21 Screen.render would paint the background over what is drawn above
            widget.render(g, mouseX, mouseY, partialTick);
        }
        if (hovered != null) {
            g.renderComponentTooltip(font, tooltip(hovered), mouseX, mouseY);
        }
    }

    private List<Component> tooltip(Idea i) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(i.name()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(i.section().title).withStyle(ChatFormatting.GRAY));
        String[] sides = {i.section().first, i.section().second};
        for (int k = 0; k < Math.min(2, i.ways().size()); k++) {
            if (sides[k] != null) {
                lines.add(Component.literal(sides[k] + ": " + i.ways().get(k)));
            }
        }
        List<String> needs = i.needs().stream().map(id -> byId.containsKey(id) ? byId.get(id).name() : id).toList();
        if (!needs.isEmpty()) {
            lines.add(Component.literal("Needs: " + String.join(", ", needs)));
        }
        lines.add(Component.literal("Research: not built yet").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R) {
            onClose(); // R toggles it, as in FP2
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
