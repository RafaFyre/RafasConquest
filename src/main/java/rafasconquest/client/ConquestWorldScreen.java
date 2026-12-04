package rafasconquest.client;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rafasconquest.core.Age;
import rafasconquest.worldgen.HorizontalStretch;
import rafasconquest.worldgen.HorizontalStretch.Choice;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * RafasConquest's options for a world being created, opened from the world creation screen: the horizontal stretch,
 * on or off, and how far (1 to 4 times wider each way; off by default if a mod it doesn't suit is installed), the
 * province size (1: provinces 768 blocks apart, the map out to 16,000 blocks; 2: twice both), and the ages, a bar of
 * steps always adjacent. On the right, the mods the ticked ages need, with Download all. Save settings keeps the choices
 * for the world when it is made (refused, with a flash, while a needed mod is missing); Esc leaves without saving.
 */
public final class ConquestWorldScreen extends Screen {
    private static final int PANEL_W = 160;
    private static final int ROW = 12;
    private static final long FLASH_MS = 3000;

    private final Screen parent;
    private boolean on;
    private int factor;
    private int provinceSize;
    private boolean martialTitles;
    private boolean mantraSchools;
    private Age.Range ages;
    private boolean polygonWalls;
    private boolean curvedWalls;
    private final List<Checkbox> wallBoxes = new ArrayList<>();
    private AbstractSliderButton slider;
    private Button save;
    private Button downloadAll;
    /** The left column's centre, moved left to leave room for the mods panel. */
    private int cx;
    private int barY;
    /** How far the mods list has unrolled, in pixels, and when it was last drawn. */
    private float reveal;
    private long lastFrame;
    private long flashUntil;
    private boolean downloading;
    private String status = "";

    public ConquestWorldScreen(Screen parent) {
        super(Component.literal("RafasConquest"));
        this.parent = parent;
        Choice choice = HorizontalStretch.pending() != null ? HorizontalStretch.pending() : HorizontalStretch.defaultChoice();
        this.on = choice.on();
        this.factor = choice.factor();
        this.provinceSize = choice.provinceSize();
        this.martialTitles = choice.martialTitles();
        this.mantraSchools = choice.mantraSchools();
        this.ages = choice.ages();
        this.polygonWalls = choice.polygonWalls();
        this.curvedWalls = choice.curvedWalls();
    }

    @Override
    protected void init() {
        cx = (width - PANEL_W - 12) / 2;
        int x = cx - 100;
        int y = height / 2 - 36;
        addRenderableWidget(Button.builder(toggleLabel(), b -> {
            on = !on;
            b.setMessage(toggleLabel());
            slider.active = on;
        }).bounds(x, y, 200, 20).build());
        int span = HorizontalStretch.MAX - HorizontalStretch.MIN;
        slider = new AbstractSliderButton(x, y + 24, 200, 20, Component.empty(), (double) (factor - HorizontalStretch.MIN) / span) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal("Horizontal stretch: " + factor + "×"));
            }

            @Override
            protected void applyValue() {
                factor = HorizontalStretch.MIN + (int) Math.round(value * span);
                value = (double) (factor - HorizontalStretch.MIN) / span; // whole steps only
            }
        };
        slider.active = on;
        addRenderableWidget(slider);
        int sizes = HorizontalStretch.MAX_PROVINCE_SIZE - HorizontalStretch.MIN_PROVINCE_SIZE;
        addRenderableWidget(new AbstractSliderButton(x, y + 48, 200, 20, Component.empty(),
                (double) (provinceSize - HorizontalStretch.MIN_PROVINCE_SIZE) / sizes) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Component.literal("Province size: " + provinceSize));
            }

            @Override
            protected void applyValue() {
                provinceSize = HorizontalStretch.MIN_PROVINCE_SIZE + (int) Math.round(value * sizes);
                value = (double) (provinceSize - HorizontalStretch.MIN_PROVINCE_SIZE) / sizes; // whole steps only
            }
        });
        addRenderableWidget(Button.builder(yesNo("Enable Martial Titles", martialTitles), b -> {
            martialTitles = !martialTitles;
            b.setMessage(yesNo("Enable Martial Titles", martialTitles));
        }).bounds(x, y + 72, 200, 20).tooltip(Tooltip.create(Component.literal("Sword Gods, Sword Kings, Sword Saints, and the sword sanctums")))
                .build());
        addRenderableWidget(Button.builder(yesNo("Enable Magic System", mantraSchools), b -> {
            mantraSchools = !mantraSchools;
            b.setMessage(yesNo("Enable Magic System", mantraSchools));
        }).bounds(x, y + 96, 200, 20).tooltip(Tooltip.create(Component.literal(
                "Offensive magic system; 10 schools, each with a dojo. Off: no Attunement in the character creator")))
                .build());
        barY = y + 124; // the age bar is drawn and clicked by hand: see render and mouseClicked
        // The city wall types: with both ticked, each city has one or the other.
        int gap = 8;
        wallBoxes.clear();
        wallBoxes.add(Checkbox.builder(Component.literal("Polygon walls"), font).selected(polygonWalls)
                .onValueChange((b, ticked) -> {
                    polygonWalls = ticked;
                    refreshWalls();
                }).build());
        wallBoxes.add(Checkbox.builder(Component.literal("Curved walls"), font).selected(curvedWalls)
                .onValueChange((b, ticked) -> {
                    curvedWalls = ticked;
                    refreshWalls();
                }).build());
        int wallsWidth = wallBoxes.get(0).getWidth() + gap + wallBoxes.get(1).getWidth();
        wallBoxes.get(0).setPosition(cx - wallsWidth / 2, y + 152);
        wallBoxes.get(1).setPosition(cx - wallsWidth / 2 + wallBoxes.get(0).getWidth() + gap, y + 152);
        wallBoxes.forEach(this::addRenderableWidget);
        refreshWalls();
        save = addRenderableWidget(Button.builder(Component.literal("Save settings"), b -> save()).bounds(x, y + 176, 200, 20).build());
        downloadAll = addRenderableWidget(Button.builder(Component.literal("Download all"), b -> download())
                .bounds(panelX() + 6, panelBottom() - 26, PANEL_W - 12, 20).build());
    }

    // --- Age bar: one step per age, the ticked run joined by a gold line ---

    private int stepW() {
        return Math.min(64, (cx - 4) * 2 / Age.values().length);
    }

    private int stepX(int i) {
        int n = Age.values().length;
        return cx - n * stepW() / 2 + i * stepW() + stepW() / 2;
    }

    /** The age under the mouse on the bar, or -1. */
    private int stepAt(double mx, double my) {
        if (my < barY - 6 || my > barY + 18) {
            return -1;
        }
        for (int i = 0; i < Age.values().length; i++) {
            if (Math.abs(mx - stepX(i)) <= stepW() / 2) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = stepAt(mx, my);
        if (button == 0 && i >= 0 && ages.canToggle(Age.values()[i])) {
            ages = ages.toggle(Age.values()[i]);
            reveal = 0; // the list unrolls again for the new ages
            playClick();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private void playClick() {
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    private void renderBar(GuiGraphics g, int mx, int my) {
        Age[] all = Age.values();
        int first = ages.first().ordinal();
        int last = ages.last().ordinal();
        g.fill(stepX(0), barY - 1, stepX(all.length - 1), barY + 1, 0xFF505050);
        g.fill(stepX(first), barY - 1, stepX(last), barY + 1, 0xFFE0B040);
        int hovered = stepAt(mx, my);
        for (int i = 0; i < all.length; i++) {
            boolean ticked = ages.has(all[i]);
            boolean can = ages.canToggle(all[i]);
            int sx = stepX(i);
            int edge = i == hovered && can ? 0xFFFFFFFF : can ? 0xFFA0A0A0 : 0xFF505050;
            g.fill(sx - 5, barY - 5, sx + 5, barY + 5, edge);
            g.fill(sx - 4, barY - 4, sx + 4, barY + 4, ticked ? 0xFFE0B040 : 0xFF202020);
            g.drawCenteredString(font, all[i].shortName, sx, barY + 8, ticked ? 0xFFFFFF : 0x808080);
        }
        if (hovered >= 0) {
            Age age = all[hovered];
            String tip = ages.canToggle(age) ? age.title
                    : age.title + "\nAges must be adjacent: only the first or last can be turned off, only a neighbour turned on";
            g.renderTooltip(font, font.split(Component.literal(tip), 200), mx, my);
        }
    }

    // --- Required mods panel ---

    private int panelX() {
        return width - PANEL_W - 8;
    }

    private int panelTop() {
        return height / 2 - 62;
    }

    private int panelBottom() {
        return height / 2 + 160;
    }

    private void renderPanel(GuiGraphics g) {
        int px = panelX();
        int top = panelTop();
        int bottom = panelBottom();
        g.fill(px - 1, top - 1, px + PANEL_W + 1, bottom + 1, 0xFF505050);
        g.fill(px, top, px + PANEL_W, bottom, 0xFF000000);
        g.drawString(font, "Required mods", px + 6, top + 6, 0xE0B040);
        List<AgeMods.Mod> mods = AgeMods.forAges(ages);
        // Unrolls from the top down, a row at a time.
        long now = Util.getMillis();
        reveal = Math.min(mods.size() * ROW, reveal + (lastFrame == 0 ? 0 : (now - lastFrame) * 0.12f));
        lastFrame = now;
        int listTop = top + 20;
        g.enableScissor(px, listTop, px + PANEL_W, listTop + (int) reveal);
        for (int i = 0; i < mods.size(); i++) {
            AgeMods.Mod m = mods.get(i);
            String mark;
            int colour;
            String name = m.name();
            if (AgeMods.loaded(m)) {
                mark = "✔";
                colour = 0x55FF55;
            } else if (AgeMods.downloaded(m)) {
                mark = "↻";
                colour = 0xFFFF55;
                name += " (restart)";
            } else if (m.url() == null) {
                mark = "–";
                colour = 0x808080;
                name += " (no 1.21.1 build)";
            } else {
                mark = "✖";
                colour = 0xFF5555;
            }
            int ry = listTop + i * ROW;
            g.drawString(font, mark, px + 6, ry, colour);
            g.drawString(font, font.plainSubstrByWidth(name, PANEL_W - 24), px + 18, ry, colour == 0x55FF55 ? 0xE0E0E0 : colour);
        }
        g.disableScissor();
        if (!status.isEmpty()) {
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(status), PANEL_W - 12);
            int sy = bottom - 30 - lines.size() * 10;
            for (net.minecraft.util.FormattedCharSequence line : lines) {
                g.drawString(font, line, px + 6, sy, 0xFFFF55);
                sy += 10;
            }
        }
    }

    private boolean anyMissing() {
        return AgeMods.forAges(ages).stream().anyMatch(AgeMods::missing);
    }

    private void download() {
        if (downloading || !anyMissing()) {
            return;
        }
        downloading = true;
        status = "Downloading…";
        Age.Range wanted = ages;
        CompletableFuture.supplyAsync(() -> AgeMods.downloadAll(wanted), Util.backgroundExecutor()).whenComplete((got, error) ->
                minecraft.execute(() -> {
                    downloading = false;
                    boolean left = anyMissing();
                    status = (got != null && got > 0 ? "Downloaded " + got + " mod" + (got == 1 ? "" : "s") + ". Restart Minecraft to load them." : "")
                            + (left ? " Some failed: see the log." : "");
                }));
    }

    private void save() {
        if (anyMissing()) {
            flashUntil = Util.getMillis() + FLASH_MS;
            return;
        }
        HorizontalStretch.setPending(new Choice(on, factor, provinceSize, martialTitles, mantraSchools, ages, true, polygonWalls, curvedWalls));
        minecraft.setScreen(parent);
    }

    /** The one wall type left ticked can't be unticked: a world always has one. */
    private void refreshWalls() {
        boolean[] ticked = {polygonWalls, curvedWalls};
        String[] tips = {"Straight wall runs from the style's wall files, a tower at every bend",
                "One smooth wall round the city, built in code"};
        for (int i = 0; i < 2; i++) {
            boolean can = !ticked[i] || ticked[1 - i];
            Checkbox box = wallBoxes.get(i);
            box.active = can;
            box.setAlpha(can ? 1f : 0.5f);
            box.setTooltip(Tooltip.create(Component.literal(tips[i] + (polygonWalls && curvedWalls ? "\nBoth ticked: each city has one or the other"
                    : can ? "" : "\nA world needs one wall type"))));
        }
    }

    private Component toggleLabel() {
        return Component.literal("Horizontal stretch: " + (on ? "On" : "Off"));
    }

    private static Component yesNo(String label, boolean on) {
        return Component.literal(label + ": " + (on ? "Y" : "N"));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, cx, height / 2 - 80, 0xFFFFFF);
        g.drawCenteredString(font, "Stretches biomes and the land (continents, mountains, coasts) wider each way.",
                cx, height / 2 - 62, 0xA0A0A0);
        List<String> clashing = HorizontalStretch.incompatibleInstalled();
        if (!clashing.isEmpty()) {
            g.drawCenteredString(font, Component.literal("Off by default: " + String.join(", ", clashing) + " installed")
                    .withStyle(ChatFormatting.GOLD), cx, height / 2 - 48, 0xFFFFFF);
        }
        // Save refused: Save settings flashes red and Download all green for three seconds.
        boolean flash = Util.getMillis() < flashUntil && (Util.getMillis() / 250) % 2 == 0;
        save.setMessage(Component.literal("Save settings").withStyle(flash ? ChatFormatting.RED : ChatFormatting.WHITE));
        downloadAll.setMessage(Component.literal(downloading ? "Downloading…" : "Download all")
                .withStyle(flash ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        downloadAll.active = !downloading && anyMissing();
        renderPanel(g);
        for (net.minecraft.client.gui.components.Renderable widget : renderables) { // the widgets only: 1.21 Screen.render would paint the background over what is drawn above
            widget.render(g, mouseX, mouseY, partialTick);
        }
        renderBar(g, mouseX, mouseY);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent); // Esc leaves without saving
    }
}
