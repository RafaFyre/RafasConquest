package rafasconquest.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.CityIdeas;
import rafasconquest.tech.IdeaTree;
import rafasconquest.tech.IdeaTree.Idea;
import rafasconquest.tech.IdeaTree.Section;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A city's Idea Tree, opened from the city manager (button or R), laid out as Frostpunk 2's: a tab per section along the
 * top, the section's ideas as little boxes on a grey sheet, a black curved line from each idea to every one that needs
 * it. Clicking an idea of the player's own city opens its panel: develop it, then research a technology's ways; ways
 * are put in force in the Book of Decrees.
 */
public class IdeaTreeScreen extends Screen {
    private static final int FRAME = 0xFF0E0F11;
    private static final int PANEL = 0xFFD8D8D8;
    private static final int LINE = 0xFF7A7A7A;
    private static final int INK = 0xFF2A2A2A;
    private static final int LOCKED = 0xFF8C8C8C;
    private static final int OPEN = 0xFF1C1C1C;
    private static final int WORKING = 0xFF3A6EA5;
    private static final int DEVELOPED = 0xFFB08A2E;
    private static final int IN_FORCE = 0xFF4E8A3A;
    private static final int WAVE = 0xFF000000;
    private static final int HOVER = 0xFFE0C060;
    private static final int MARGIN = 6;
    private static final int TABS = 20;
    private static final int TOP = 42;
    private static final int HEADER = 22;
    private static final int PAD = 16;
    private static final int SIZE = 12;
    private static final int INFO_W = 240;

    private final Screen parent;
    private Section section = Section.HEATING;
    private List<Idea> ideas = List.of();
    private final Map<String, Idea> byId = new HashMap<>();
    @Nullable
    private Idea picked;
    @Nullable
    private ConquestNetwork.CityState seen;

    public IdeaTreeScreen(Screen parent) {
        super(Component.literal("Idea Tree"));
        this.parent = parent;
    }

    /** The player's own city, if this tree is theirs; else the tree is for looking only. */
    @Nullable
    private ConquestNetwork.CityState own() {
        return parent instanceof CityManagerScreen m ? m.own() : null;
    }

    @Override
    protected void init() {
        ideas = IdeaTree.load(); // shortcut: read on this machine, right in single player; a dedicated server's client sees its own files
        byId.clear();
        ideas.forEach(i -> byId.put(i.id(), i));
        seen = own();
        Section[] all = Section.values();
        int w = (width - 2 * MARGIN - 20) / all.length;
        for (int i = 0; i < all.length; i++) {
            Section s = all[i];
            Button tab = Button.builder(Component.literal(s.title), b -> {
                section = s;
                picked = null;
                rebuildWidgets();
            }).bounds(MARGIN + i * w, TABS, w - 2, 18).build();
            tab.active = s != section; // the open tab shows pressed
            addRenderableWidget(tab);
        }
        addRenderableWidget(Button.builder(Component.literal("✕"), b -> onClose()).bounds(width - MARGIN - 14, 4, 14, 14).build());
        ConquestNetwork.CityState st = seen;
        if (picked == null || st == null) {
            return;
        }
        Idea i = picked;
        int x = width - MARGIN - INFO_W - 4;
        int y = infoTop() + 34;
        boolean busy = !st.task().isEmpty();
        if (!st.developed().contains(i.id())) {
            Button b = addRenderableWidget(Button.builder(Component.literal("Develop (" + seconds(CityIdeas.DEVELOP_TICKS * i.tier(), st) + ")"),
                    x0 -> ConquestNetwork.cityIdea(st.province(), CityIdeas.DEVELOP, i.id())).bounds(x + 4, y, INFO_W - 8, 18).build());
            b.active = !busy && st.developed().containsAll(i.needs().stream().filter(byId::containsKey).toList());
            return;
        }
        for (int k = 0; k < i.ways().size(); k++) {
            String way = i.way(k);
            String label;
            boolean can = false;
            if (st.decreed().contains(way)) {
                label = "✔ " + i.ways().get(k) + ": in force";
            } else if (i.law() || st.researched().contains(way)) {
                label = i.ways().get(k) + ": decree it at court";
            } else {
                label = "Research " + i.ways().get(k) + ": " + CityIdeas.RESEARCH_GOLD * i.tier() + " gold, " + seconds(CityIdeas.RESEARCH_TICKS * i.tier(), st);
                can = !busy;
            }
            Button b = addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label, INFO_W - 16)),
                    x0 -> ConquestNetwork.cityIdea(st.province(), CityIdeas.RESEARCH, way)).bounds(x + 4, y + k * 20, INFO_W - 8, 18).build());
            b.active = can;
        }
    }

    private static String seconds(int ticks, ConquestNetwork.CityState st) {
        return Math.max(1, ticks / 20 / Math.max(1, st.ideaSpeed())) + "s";
    }

    private int infoTop() {
        return bottom() - 40 - 20 * (picked == null ? 1 : Math.max(1, picked.ways().size()));
    }

    @Override
    public void tick() {
        if (own() != seen) { // the server's word changed: redraw the buttons
            rebuildWidgets();
        }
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

    /** An idea's colour: in force, developed, in hand, open to develop, or waiting on the ideas before it. */
    private int colour(Idea i, @Nullable ConquestNetwork.CityState st) {
        if (st == null) {
            return OPEN;
        }
        if (st.task().equals(i.id()) || st.task().startsWith(i.id() + ":")) {
            return WORKING;
        }
        for (int k = 0; k < i.ways().size(); k++) {
            if (st.decreed().contains(i.way(k))) {
                return IN_FORCE;
            }
        }
        if (st.developed().contains(i.id())) {
            return DEVELOPED;
        }
        return st.developed().containsAll(i.needs().stream().filter(byId::containsKey).toList()) ? OPEN : LOCKED;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ConquestNetwork.CityState st = own();
        g.fill(0, 0, width, height, FRAME);
        g.drawString(font, title, MARGIN + 2, 6, 0xF4EEDC, false);
        if (st != null && !st.task().isEmpty()) {
            String doing = (st.task().indexOf(':') >= 0 ? "Researching " : "Developing ") + name(st.task()) + ": "
                    + (100 - 100 * st.taskLeft() / Math.max(1, st.taskTotal())) + "%  (speed ×" + st.ideaSpeed() + ")";
            g.drawString(font, doing, MARGIN + 60, 6, 0x9FC4F0, false);
        } else if (st != null) {
            g.drawString(font, "Nothing in hand. Halls of learning speed ideas (×" + st.ideaSpeed() + ")", MARGIN + 60, 6, 0x8A8070, false);
        }
        int left = MARGIN;
        int right = width - MARGIN;
        g.fill(left, TOP, right, bottom(), PANEL);
        g.renderOutline(left, TOP, right - left, bottom() - TOP, LINE);
        g.hLine(left, right - 1, bodyTop(), LINE);
        String head = section.first == null ? section.title : section.first + "   ⟷   " + section.second;
        g.drawString(font, head, (width - font.width(head)) / 2, TOP + (HEADER - 8) / 2, INK, false);
        List<Idea> shown = shown();
        bands(g, shown, left, right);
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
            g.fill(x, y, x + SIZE, y + SIZE, colour(i, st));
            if (i.law()) { // a law: a light bar across its box
                g.fill(x + 2, y + SIZE / 2 - 1, x + SIZE - 2, y + SIZE / 2 + 1, 0xFFE8E0C8);
            }
            if (i == hovered || i == picked) {
                g.renderOutline(x - 1, y - 1, SIZE + 2, SIZE + 2, HOVER);
            }
        }
        if (picked != null) {
            info(g, picked, st);
        }
        for (net.minecraft.client.gui.components.Renderable widget : renderables) { // the widgets only: 1.21 Screen.render would paint the background over what is drawn above
            widget.render(g, mouseX, mouseY, partialTick);
        }
        if (hovered != null) {
            g.renderComponentTooltip(font, tooltip(hovered, st), mouseX, mouseY);
        }
    }

    /**
     * A banded tab's bands (as Units' Naval, then Land's Infantry and Engines), split as {@link IdeaTree} lays them out:
     * a line over each, heavier where the top-level band changes, and its name ("Land · Infantry" where a top level starts).
     */
    private void bands(GuiGraphics g, List<Idea> shown, int left, int right) {
        List<String> bands = new ArrayList<>();
        shown.forEach(i -> {
            if (!bands.contains(i.group())) {
                bands.add(i.group());
            }
        });
        if (bands.size() < 2) {
            return;
        }
        String before = null;
        for (int b = 0; b < bands.size(); b++) {
            String band = bands.get(b);
            String top = band.contains("/") ? band.substring(0, band.indexOf('/')) : band;
            String sub = band.contains("/") ? band.substring(band.indexOf('/') + 1) : "";
            int y = bodyTop() + PAD + b * 100 / bands.size() * (bottom() - bodyTop() - 2 * PAD - SIZE) / 100 - PAD / 2;
            boolean newTop = !top.equals(before);
            if (b > 0) {
                g.fill(left + 1, y, right - 1, y + (newTop ? 2 : 1), newTop ? INK : LINE);
            }
            String label = newTop ? cap(top) + (sub.isEmpty() ? "" : "  ·  " + cap(sub)) : cap(sub);
            g.drawString(font, label, left + 4, y + 4, INK, false);
            before = top;
        }
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The picked idea's panel, bottom right: its name, kind, and what is next (its buttons sit under). */
    private void info(GuiGraphics g, Idea i, @Nullable ConquestNetwork.CityState st) {
        int x = width - MARGIN - INFO_W - 4;
        int y = infoTop();
        g.fill(x, y, x + INFO_W, bottom() - 4, 0xE0101010);
        g.renderOutline(x, y, INFO_W, bottom() - 4 - y, HOVER);
        g.drawString(font, i.name(), x + 6, y + 6, 0xFFE0C060, false);
        String kind = i.law() ? "Law: develop, then decree one way" : "Technology: develop, research, then decree";
        g.drawString(font, st == null ? "Only the city's holder may develop it" : kind, x + 6, y + 18, 0xFFB0A890, false);
    }

    private String name(String task) {
        int c = task.lastIndexOf(':');
        Idea i = byId.get(c < 0 ? task : task.substring(0, c));
        if (i == null) {
            return task;
        }
        if (c < 0) {
            return i.name();
        }
        try {
            return i.ways().get(Integer.parseInt(task.substring(c + 1)));
        } catch (RuntimeException e) {
            return task;
        }
    }

    private List<Component> tooltip(Idea i, @Nullable ConquestNetwork.CityState st) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(i.name()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal(i.section().title + (i.law() ? " · Law" : " · Technology") + (i.builds() ? " · Buildings" : "")).withStyle(ChatFormatting.GRAY));
        for (int k = 0; k < i.ways().size(); k++) {
            String way = i.way(k);
            String mark = st == null ? "" : st.decreed().contains(way) ? "  (in force)" : st.researched().contains(way) ? "  (researched)" : "";
            String lean = k < i.lean().size() ? i.lean().get(k).trim() : "";
            lines.add(Component.literal("• " + i.ways().get(k) + mark + (lean.isEmpty() ? "" : "  [" + lean + "]")));
        }
        List<String> needs = i.needs().stream().map(id -> byId.containsKey(id) ? byId.get(id).name() : id).toList();
        if (!needs.isEmpty()) {
            lines.add(Component.literal("Needs: " + String.join(", ", needs)));
        }
        if (st != null) {
            lines.add(Component.literal(st.developed().contains(i.id()) ? "Developed" : "Click to develop").withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        Idea i = ideaAt(mouseX, mouseY);
        if (i != picked) {
            picked = i;
            rebuildWidgets();
        }
        return i != null;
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
