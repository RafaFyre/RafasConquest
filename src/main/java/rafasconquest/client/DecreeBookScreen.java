package rafasconquest.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.net.ConquestNetwork;
import rafasconquest.peerage.CityIdeas;
import rafasconquest.tech.IdeaTree;

import java.util.ArrayList;
import java.util.List;

/**
 * The Book of Decrees, opened from the Court View: every way of the city's ideas ready to be put in force (a developed
 * law's ways, a technology's researched ways), a page at a time, each with its Decree button; those in force say so.
 * A new decree of a law repeals that law's other way. Esc goes back to the view.
 */
public class DecreeBookScreen extends Screen {
    private static final int W = 320;
    private static final int ROWS = 9;
    private static final int ROW = 20;
    private static final int GOLD = 0xFFE0C060;

    private final Screen back;
    private final List<IdeaTree.Idea> ideas = IdeaTree.load(); // shortcut: this machine's files, as the Idea Tree screen
    private int page;
    @Nullable
    private ConquestNetwork.CityState seen;

    public DecreeBookScreen(Screen back) {
        super(Component.literal("The Book of Decrees"));
        this.back = back;
    }

    /** Every way that may be decreed or is in force, as {idea name, way name, way key}. */
    private List<String[]> entries(ConquestNetwork.CityState st) {
        List<String[]> out = new ArrayList<>();
        for (IdeaTree.Idea i : ideas) {
            if (!st.developed().contains(i.id())) {
                continue;
            }
            for (int k = 0; k < i.ways().size(); k++) {
                String way = i.way(k);
                if (i.law() || st.researched().contains(way)) {
                    out.add(new String[]{i.name(), i.ways().get(k), way});
                }
            }
        }
        return out;
    }

    private int top() {
        return height / 2 - (ROWS * ROW + 60) / 2;
    }

    @Override
    protected void init() {
        seen = CityManagerScreen.ownState();
        ConquestNetwork.CityState st = seen;
        if (st == null) {
            return;
        }
        List<String[]> all = entries(st);
        int pages = Math.max(1, (all.size() + ROWS - 1) / ROWS);
        page = Math.min(page, pages - 1);
        int x = width / 2 - W / 2;
        for (int r = 0; r < ROWS && page * ROWS + r < all.size(); r++) {
            String[] e = all.get(page * ROWS + r);
            boolean inForce = st.decreed().contains(e[2]);
            Button b = addRenderableWidget(Button.builder(Component.literal(inForce ? "In force" : "Decree"),
                    x0 -> ConquestNetwork.cityIdea(st.province(), CityIdeas.DECREE, e[2])).bounds(x + W - 76, top() + 34 + r * ROW, 70, 18).build());
            b.active = !inForce;
        }
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> {
                page = Math.max(0, page - 1);
                rebuildWidgets();
            }).bounds(x + 6, top() + 38 + ROWS * ROW, 20, 16).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), b -> {
                page++;
                rebuildWidgets();
            }).bounds(x + W - 26, top() + 38 + ROWS * ROW, 20, 16).build()).active = page < pages - 1;
        }
    }

    @Override
    public void tick() {
        if (CityManagerScreen.ownState() != seen) {
            rebuildWidgets();
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        int x = width / 2 - W / 2;
        int y = top();
        int h = ROWS * ROW + 60;
        g.fill(x, y, x + W, y + h, 0xD0000000);
        g.renderOutline(x, y, W, h, GOLD);
        g.drawCenteredString(font, title, width / 2, y + 10, GOLD);
        ConquestNetwork.CityState st = CityManagerScreen.ownState();
        List<String[]> all = st == null ? List.of() : entries(st);
        if (all.isEmpty()) {
            g.drawCenteredString(font, "No decree is ready: develop ideas in the Idea Tree.", width / 2, y + 40, 0xFFF0EAD8);
        }
        for (int r = 0; r < ROWS && page * ROWS + r < all.size(); r++) {
            String[] e = all.get(page * ROWS + r);
            int ry = y + 34 + r * ROW;
            boolean inForce = st.decreed().contains(e[2]);
            g.drawString(font, font.plainSubstrByWidth(e[1], W - 96), x + 8, ry, inForce ? 0xFF9FD08A : 0xFFF0EAD8, false);
            g.drawString(font, font.plainSubstrByWidth(e[0], W - 96), x + 8, ry + 9, 0xFF8A8070, false);
        }
        g.drawCenteredString(font, "Esc to close", width / 2, y + h - 14, 0xFF8A8070);
        for (net.minecraft.client.gui.components.Renderable widget : renderables) { // not super.render: 1.21 would paint the background over the book
            widget.render(g, mx, my, partialTick);
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(back);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
