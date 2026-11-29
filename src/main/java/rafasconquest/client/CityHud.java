package rafasconquest.client;

import rafasconquest.people.CityFactions;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import rafasconquest.client.map.GrandStrategyScreen;
import rafasconquest.peerage.CityStock;
import rafasconquest.peerage.CityStock.Resource;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.TextAttribute;
import java.awt.font.TransformAttribute;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntConsumer;

/**
 * Paints the city manager's HUD as Frostpunk 2's, with Java2D, at the window's own pixels: smooth shapes, a thin condensed
 * font, white glyph icons. Laid out in the reference screenshot's units (2000 wide); things at the bottom keep their
 * distance from the bottom edge. Its figures are samples, the date, week and day excepted.
 */
final class CityHud {
    static final float REF_W = 2000;
    static final float REF_H = 1125;
    static final String SAMPLE = "Sample figure: not built yet";
    static final int MUTED_RGB = 0x9AA4AC;

    /** Where slot {@code i} of a city's {@code n} groups stands on the rail: the first half left of the tension sphere, the rest right. */
    static float slotX(int n, int i) {
        int left = (n + 1) / 2;
        return i < left ? 470 + (935 - 470) * (i + 0.5F) / left : 1085 + (1430 - 1085) * (i - left + 0.5F) / (n - left);
    }
    static final float RAIL = 1058;


    /** Something on the HUD, in reference units: its box, its hover lines, what a click does (null: nothing yet). */
    record Spot(float x, float y, float w, float h, List<Component> tip, @Nullable Runnable click) {
        boolean over(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** The speed buttons' row under the bar, in reference units. */
    static final float SPEED_X = 12, SPEED_Y = 48, SPEED_W = 34, SPEED_H = 22;
    private static final Color TEXT = new Color(0xE8ECEF);
    private static final Color MUTED = new Color(0x8A949C);
    private static final Color ICON = new Color(0xD0D7DD);
    private static final Color LINE = new Color(210, 218, 224, 160);
    private static final Color LINE_DIM = new Color(210, 218, 224, 70);
    private static final Color RED = new Color(0xD8402C);
    private static final Color GOLD = new Color(0xE0B040);
    private static final Color PALE_GOLD = new Color(0xE6D7A6);
    private static final Color TRACK = new Color(40, 46, 52, 220);
    private static final String FAMILY = family();

    final List<Spot> spots = new ArrayList<>();
    /** Where shapes go: the low pixel layer, or a button's own 32×32 while it is drawn ({@link #pixelated}). */
    private Graphics2D g;
    /** Where text and the finished buttons go: full resolution, over the shapes. */
    private final Graphics2D sharp;
    private final float refH;
    /** Reference units to one pixel of the shapes (about the size of a button's pixel), and a button's pixels across. */
    private static final int UNITS_PER_PIXEL = 2;
    private static final int BUTTON_PIXELS = 32;
    /** The city's stockpile by {@link rafasconquest.peerage.CityStock.Resource} ordinal, null until the server sends it. */
    @Nullable
    private int[] res;
    /** How much of each stored resource the city can hold (its Store Houses). */
    private int capacity;
    private int busy;
    private Runnable flatten;
    private Runnable districts;
    private Runnable roads;
    private Runnable specials;
    private Runnable map;
    private Runnable court;
    private Runnable ideas;
    private Runnable treasury;
    private Runnable goods;
    private IntConsumer faction;
    private CityFactions.Lineup lineup;
    /** The server's word on the player's own city, or null (another's city: demo values). */
    @Nullable
    private rafasconquest.net.ConquestNetwork.CityState st;

    private CityHud(Graphics2D g, Graphics2D sharp, float refH) {
        this.g = g;
        this.sharp = sharp;
        this.refH = refH;
    }

    /**
     * A button drawn by {@code paint} (with {@link #g}) on its own {@link #BUTTON_PIXELS}-square grid, {@code size}
     * reference units across about ({@code cx}, {@code cy}), unsmoothed; then shown there at full size, pixels square.
     */
    private void pixelated(float cx, float cy, float size, Runnable paint) {
        BufferedImage px = new BufferedImage(BUTTON_PIXELS, BUTTON_PIXELS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D small = px.createGraphics();
        small.scale(BUTTON_PIXELS / size, BUTTON_PIXELS / size);
        small.translate(size / 2 - cx, size / 2 - cy);
        Graphics2D shapes = g;
        g = small;
        try {
            paint.run();
        } finally {
            g = shapes;
            small.dispose();
        }
        AffineTransform at = AffineTransform.getTranslateInstance(cx - size / 2, cy - size / 2);
        at.scale(size / BUTTON_PIXELS, size / BUTTON_PIXELS);
        sharp.drawImage(px, at, null);
    }

    /** Bahnschrift (Windows' DIN), else a narrow sans, else Java's own. */
    private static String family() {
        List<String> have = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String f : new String[]{"Bahnschrift", "DIN Alternate", "Roboto Condensed", "Arial Narrow", "Segoe UI"}) {
            if (have.contains(f)) {
                return f;
            }
        }
        return Font.SANS_SERIF;
    }

    private static Graphics2D smooth(BufferedImage img, float s) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.scale(s, s);
        return g;
    }

    /** The whole HUD on a window-sized image; returns its hover spots in reference units. */
    static List<Spot> paint(BufferedImage img, String name, String date, long day, Runnable back, @Nullable int[] res, int capacity, int busy, Runnable flatten, Runnable districts, Runnable roads,
                            Runnable specials, Runnable map, Runnable court, Runnable ideas, Runnable treasury, Runnable goods, CityFactions.Lineup lineup, IntConsumer faction, @Nullable rafasconquest.net.ConquestNetwork.CityState st) {
        float s = img.getWidth() / REF_W;
        float refH = img.getHeight() / s;
        // Shapes on a coarse layer, unsmoothed, so they show pixelated; text (and the buttons, each its own 32×32) sharp over them.
        BufferedImage shapes = new BufferedImage((int) Math.ceil(REF_W / UNITS_PER_PIXEL), (int) Math.ceil(refH / UNITS_PER_PIXEL),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = shapes.createGraphics();
        g.scale(1.0 / UNITS_PER_PIXEL, 1.0 / UNITS_PER_PIXEL);
        BufferedImage top = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D sharp = smooth(top, s);
        sharp.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        CityHud hud = new CityHud(g, sharp, refH);
        hud.res = res;
        hud.capacity = capacity;
        hud.busy = busy;
        hud.flatten = flatten;
        hud.districts = districts;
        hud.roads = roads;
        hud.specials = specials;
        hud.map = map;
        hud.court = court;
        hud.ideas = ideas;
        hud.treasury = treasury;
        hud.goods = goods;
        hud.faction = faction;
        hud.lineup = lineup;
        hud.st = st;
        hud.draw(name, date, day, back);
        g.dispose();
        sharp.dispose();
        Graphics2D out = img.createGraphics();
        out.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        out.drawImage(shapes, AffineTransform.getScaleInstance(s * UNITS_PER_PIXEL, s * UNITS_PER_PIXEL), null);
        out.drawImage(top, 0, 0, null);
        out.dispose();
        return hud.spots;
    }

    /** A y near the bottom, kept at its distance from the bottom edge. */
    private float b(float y) {
        return refH - (REF_H - y);
    }

    private void draw(String name, String date, long day, Runnable back) {
        // The frame round the view, then the shade along the bottom.
        g.setStroke(new BasicStroke(1.2F));
        g.setColor(new Color(210, 218, 224, 55));
        g.draw(new RoundRectangle2D.Float(10, 74, REF_W - 20, refH - 84, 34, 34));
        g.setPaint(new GradientPaint(0, refH - 230, new Color(0, 0, 0, 0), 0, refH, new Color(0, 0, 0, 165)));
        g.fill(new Rectangle2D.Float(0, refH - 230, REF_W, 230));

        topBar(name, date, day, back);
        underBar();
        bottomFrame();
        council();
        buttons();
    }

    // --- The top bar ---

    private void topBar(String name, String date, long day, Runnable back) {
        g.setPaint(new GradientPaint(0, 0, new Color(0xF8, 0xE0, 0x92, 200), 0, 46, new Color(0xC4, 0x8C, 0x32, 160))); // the medallions' gold
        g.fill(new Rectangle2D.Float(0, 0, REF_W, 46));
        g.setColor(new Color(14, 18, 22, 170));
        g.fill(new Rectangle2D.Float(0, 46, REF_W, 26));
        g.setStroke(new BasicStroke(1));
        g.setColor(LINE_DIM);
        g.draw(new Line2D.Float(0, 46, REF_W, 46));
        g.draw(new Line2D.Float(0, 72, REF_W, 72));

        // The centre panel hangs from the bar, its ears curving into it.
        Path2D p = new Path2D.Float();
        p.moveTo(788, 0);
        p.quadTo(815, 0, 815, 22);
        p.lineTo(815, 36);
        p.quadTo(815, 52, 831, 52);
        p.lineTo(1169, 52);
        p.quadTo(1185, 52, 1185, 36);
        p.lineTo(1185, 22);
        p.quadTo(1185, 0, 1212, 0);
        p.closePath();
        g.setPaint(new GradientPaint(0, 0, new Color(30, 35, 40, 240), 0, 52, new Color(12, 15, 18, 240)));
        g.fill(p);
        g.setStroke(new BasicStroke(1.4F));
        g.setColor(LINE);
        g.draw(p);

        // City and date, in the centre panel: drawn in Minecraft's font by CityManagerScreen. A click goes back to the fief menu.
        spots.add(new Spot(815, 0, 370, 52, List.of(Component.literal(name), mutedLine("The city and today's date"),
                Component.literal("Click: back to the fief menu").withColor(0xE0B040)), back));

        // People, then currencies.
        stat(12, 23, "people", amount(Resource.POPULATION), 17, TEXT, "Population", "Everyone living in the city", null);
        dots(16, 31, 70, 6);
        stat(94, 23, "workers", res == null ? "-" : (res[Resource.WORKERS.ordinal()] - busy) + "/" + res[Resource.WORKERS.ordinal()], 17, TEXT,
                "Workers", "Free of all the city's workers; flattening holds " + CityStock.FLATTEN_WORKERS + " a plate until it is flat", null);
        stat(554, 23, "stamps", amount(Resource.GOLD), 17, TEXT, "Gold", "The city's money: pays for flattening, districts and research",
                st == null ? null : "Treasury " + rafasconquest.peerage.Coins.describe((long) st.res()[Resource.GOLD.ordinal()] * rafasconquest.peerage.Coins.GOLD + st.copper())
                        + "; upkeep " + st.upkeep() + " gold each morning", treasury);
        stat(628, 23, "prefabs", amount(Resource.RAW), 17, TEXT, "Raw materials", "Needed to build districts", goodsLine(Resource.RAW), goods);

        // Needs (output minus demand, with a bar), then guards and teams.
        stat(1250, 23, "house", amount(Resource.HOUSING), 17, TEXT, "Housing", "Homes for the city's people: the city grows into them while its people live well; each housing plate adds " + CityStock.HOMES, null);
        float e = stat(1318, 23, "food", amount(Resource.FOOD), 17, TEXT, "Food", "The city's food store", goodsLine(Resource.FOOD), goods);
        e = stat(e + 14, 23, "goods", amount(Resource.LUXURY), 17, TEXT, "Luxury goods", "The city's store of luxury goods", goodsLine(Resource.LUXURY), goods);
        stat(e + 14, 23, "materials", amount(Resource.HIGH_GRADE), 17, TEXT, "High grade materials", "The city's store of worked goods", goodsLine(Resource.HIGH_GRADE), goods);
        stat(1736, 23, "guard", "52", 17, TEXT, "Guard squads", "Cut crime and put down protests; raised at watchtowers", null);
        stat(1802, 23, "teams", "15", 17, TEXT, "Frostland teams", "Scouts for expeditions and outposts; logistics districts train them", null);

        // The time row: the map's five speed buttons (drawn by CityManagerScreen in Minecraft's font), then week and day.
        for (int i = 0; i < 5; i++) {
            int sp = i;
            spots.add(new Spot(SPEED_X + i * SPEED_W, SPEED_Y, SPEED_W, SPEED_H,
                    GrandStrategyScreen.speedTip(i, "Propose it from the world map"), () -> GrandStrategyScreen.speedClickedAway(sp)));
        }
        float week = SPEED_X + 5 * SPEED_W + 18;
        float wx = text("WEEK: " + (day / 7 + 1), week, 66, 17, false, PALE_GOLD);
        text("DAY: " + (day % 7 + 1), wx + 22, 66, 17, false, PALE_GOLD);
        spots.add(new Spot(week - 3, 47, 160, 25, List.of(Component.literal("Week and day"), mutedLine("From the world's day count")), null));

        // The weather forecast, right of the time row: the weeks ahead.
        g.setColor(new Color(0x6CA8E0));
        g.fill(new Rectangle2D.Float(1656, 50, 3, 19));
        icon("thermo", 1680, 60, 15, new Color(0x6CA8E0));
        icon("thermo", 1745, 60, 15, new Color(0xE09A50));
        long firstWeek = day / 7 + 1;
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i < 9; i++) {
            float tx = 1712 + i * 34;
            g.setColor(LINE);
            g.draw(new Line2D.Float(tx, 58, tx, 70));
            text(Long.toString(firstWeek + i * 10), tx + 3, 63, 10, false, MUTED);
        }
        spots.add(new Spot(1650, 47, 345, 25, List.of(Component.literal("Weather forecast"),
                mutedLine("The weeks ahead and their temperature; a storm icon marks a coming whiteout"), mutedLine(SAMPLE)), null));
    }

    // --- Under the bar: the overlays, the warnings, the Frostland ---

    private void underBar() {
        smallCircle(800, 95, "bowl", "Overlay: food", "Shows where food is short (number keys pick overlays)", false);
        smallCircle(905, 95, "brush", "Overlay: squalor", "Shows which districts spoil their neighbours", false);
        smallCircle(1093, 95, "gear", "Generator", "Click in Frostpunk 2: the generator and its overdrive slider (about +35% heat, damages it)", true);
        smallCircle(1198, 95, "thermo", "Overlay: heat", "Shows how warm each district is", false);

        // Warnings and the Frostland, top right.
        for (int i = 0; i < 2; i++) {
            float y = 155 + i * 33;
            g.setColor(new Color(74, 82, 90, 210));
            g.fill(circle(1730, y, 12));
            g.setStroke(new BasicStroke(1));
            g.setColor(new Color(190, 200, 208, 130));
            g.draw(circle(1730, y, 12));
            icon(i == 0 ? "snow" : "sprout", 1730, y, 15, Color.WHITE);
            spots.add(new Spot(1718, y - 12, 24, 24, List.of(Component.literal(i == 0 ? "Warning: cold" : "Warning: food"),
                    mutedLine(i == 0 ? "Some housing is colder than Liveable" : "Food output is below demand"), mutedLine("Not built yet")), null));
        }
        ringButton(1948, 140, 40, "mountain", "World map", "The grand strategy map", map);
    }

    // --- The council along the bottom ---

    /** A group's fervour, 0 to 3: the server's, else the demo value. */
    private int fervour(int slot) {
        return st == null ? lineup.group(slot).fervour() : st.fervour()[lineup.groups()[slot]];
    }

    private void council() {
        float rail = b(RAIL);
        int n = lineup.size();
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i < n; i++) {
            if (fervour(i) > 0) {
                g.setColor(new Color(210, 218, 224, 45));
                g.draw(circle(slotX(n, i), rail, 72));
            }
        }
        g.setStroke(new BasicStroke(1.3F));
        g.setColor(new Color(210, 218, 224, 150));
        g.draw(new Line2D.Float(425, rail, 958, rail));
        g.draw(new Line2D.Float(1042, rail, 1460, rail));
        List<Float> marks = new ArrayList<>(List.of(425F, 935F, 1060F, 1460F));
        for (int i = 0; i + 1 < n; i++) {
            if ((slotX(n, i) < 1000) == (slotX(n, i + 1) < 1000)) { // a pair of diamonds between neighbours on one side
                float mid = (slotX(n, i) + slotX(n, i + 1)) / 2;
                marks.add(mid - 5);
                marks.add(mid + 5);
            }
        }
        for (float x : marks) {
            diamond(x, rail, 5, new Color(14, 18, 22), new Color(210, 218, 224, 220), 1.2F);
        }
        diamond(383, b(1042), 5, new Color(14, 18, 22), new Color(210, 218, 224, 220), 1.2F);

        // Fervour: three diamonds over the faction's head, red as it rises.
        for (int i = 0; i < n; i++) {
            float cx = slotX(n, i);
            int f = i;
            int fervour = fervour(i);
            if (fervour > 0) {
                for (int d = 0; d < 3; d++) {
                    float dx = cx - 32 + d * 32;
                    float dy = b(d == 1 ? 992 : 1004);
                    if (d < fervour) {
                        diamond(dx, dy, 12, RED, new Color(0x6A160C), 1.4F);
                        diamond(dx, dy, 3.5F, Color.WHITE, Color.WHITE, 0.5F);
                    } else {
                        diamond(dx, dy, 12, new Color(14, 18, 22, 200), Color.WHITE, 1.6F);
                    }
                }
            }
            spots.add(new Spot(cx - 40, b(985), 80, 120, List.of(Component.literal(lineup.names()[i]),
                    mutedLine(lineup.group(i).about()), mutedLine("Relations: " + (st == null ? lineup.group(i).relation() : rafasconquest.peerage.CityApproval.relation(st.approval()[lineup.groups()[i]])
                            + " (approval " + st.approval()[lineup.groups()[i]] + " of 100)")),
                    mutedLine("Fervour: " + fervour + " of 3 diamonds; far from content either way, they grow fervent"), mutedLine(st == null ? SAMPLE : lineup.shares()[i] + "% of the city"),
                    mutedLine(st == null ? SAMPLE : solLine(rafasconquest.peerage.Pops.sol(lineup.groups()[i], st.sol()))),
                    Component.literal("Click: their faction's poster").withColor(0xE0B040)), () -> faction.accept(f)));
        }

        // Tension: a glass sphere in a silver ring, filling with black from the bottom.
        float cy = rail;
        float r = 38;
        g.setStroke(new BasicStroke(3.5F));
        g.setPaint(new GradientPaint(0, cy - r, new Color(0xF0F4F6), 0, cy + r, new Color(0x5C666E)));
        g.draw(circle(1000, cy, r + 1.5F));
        Shape glass = circle(1000, cy, r);
        g.setPaint(new RadialGradientPaint(986, cy - 16, r * 1.5F, new float[]{0, 0.45F, 1},
                new Color[]{new Color(0xC8D0D8), new Color(0x5A646E), new Color(0x14181C)}));
        g.fill(glass);
        Shape clip = g.getClip();
        g.clip(glass);
        float level = st == null ? 0.35F : st.tension() / 100F;
        g.setColor(new Color(10, 12, 14, 225));
        g.fill(new Rectangle2D.Float(1000 - r, cy + r - 2 * r * level, 2 * r, 2 * r * level));
        g.setClip(clip);
        g.setColor(new Color(255, 255, 255, 110));
        g.fill(new Ellipse2D.Float(972, cy - 30, 26, 11));
        spots.add(new Spot(1000 - r, cy - r, 2 * r, 2 * r, List.of(Component.literal("Tension"),
                mutedLine("How angry the city is: low trust and the fervour of displeased groups fill it."),
                mutedLine(st == null ? SAMPLE : st.tension() + "% full")), null));

        // Trust: a long thin bar along the bottom.
        float ty = b(1110);
        g.setColor(TRACK);
        g.fill(new Rectangle2D.Float(650, ty, 700, 3));
        g.setColor(GOLD);
        int trust = st == null ? 50 : st.trust();
        g.fill(new Rectangle2D.Float(650 + 7 * trust - 29, ty, 58, 3));
        String ultimatum = st == null ? "" : st.riots() ? "The city riots: no ideas, no building, until it Accepts you again."
                : st.ultimatum() >= 0 ? "Ultimatum: " + (st.ultimatum() + 1199) / 1200 + " min to win back trust, or it riots." : "";
        if (!ultimatum.isEmpty()) {
            sharp.setFont(font(15, true));
            text(ultimatum, 1000 - width(ultimatum) / 2, ty - 8, 15, true, RED);
        }
        spots.add(new Spot(650, ty - 5, 700, 13, List.of(Component.literal("Trust: " + rafasconquest.peerage.CityApproval.trustWord(trust) + (st == null ? "" : " (" + trust + ")")),
                mutedLine("Your people's faith in you: each group's approval, weighted by its size."),
                mutedLine("Revered, Respected, Accepted, Tolerated; at nothing, an ultimatum, then riots.")), null));
    }

    // --- The frame along the bottom: a frosted strip on the edge, rising into a bracket round each corner's buttons ---

    private void bottomFrame() {
        float top = b(1046);
        float edge = b(1110);
        Path2D left = new Path2D.Float();
        left.moveTo(0, top);
        left.lineTo(330, top);
        left.curveTo(372, top, 372, edge, 430, edge);
        left.lineTo(0, edge);
        left.closePath();
        Path2D right = new Path2D.Float();
        right.moveTo(REF_W, top);
        right.lineTo(1670, top);
        right.curveTo(1628, top, 1628, edge, 1570, edge);
        right.lineTo(REF_W, edge);
        right.closePath();
        Rectangle2D strip = new Rectangle2D.Float(0, edge, REF_W, refH - edge);
        g.setPaint(new GradientPaint(0, top, new Color(70, 80, 90, 150), 0, refH, new Color(28, 33, 38, 200)));
        g.fill(left);
        g.fill(right);
        g.fill(strip);
        // Thin traces, spaced apart: out of the frame's side, along the panel, past the medallions, into the corner ring.
        // Drawn for the left corner, then mirrored for the right.
        Path2D traces = new Path2D.Float();
        traces.moveTo(10, b(985));
        traces.lineTo(10, b(1030));
        traces.quadTo(10, b(1050), 30, b(1050));
        traces.lineTo(375, b(1050));
        traces.moveTo(18, b(1040));
        traces.quadTo(18, b(1057), 36, b(1057));
        traces.lineTo(362, b(1057));
        traces.moveTo(70, b(1057));
        traces.quadTo(90, b(1057), 95, b(1076));
        traces.lineTo(352, b(1076));
        traces.moveTo(30, b(1112));
        traces.lineTo(345, b(1112));
        traces.quadTo(358, b(1112), 362, b(1103));
        g.setStroke(new BasicStroke(1.1F));
        g.setColor(new Color(228, 233, 238, 150));
        g.draw(traces);
        g.draw(new AffineTransform(-1, 0, 0, 1, REF_W, 0).createTransformedShape(traces));
        // The rail runs on into the corner rings.
        g.setColor(new Color(210, 218, 224, 150));
        g.draw(new Line2D.Float(414, b(RAIL), 425, b(RAIL)));
        g.draw(new Line2D.Float(1460, b(RAIL), 1586, b(RAIL)));
    }

    // --- The menu buttons ---

    private void buttons() {
        medallion(81, b(1090), "road", "Main roads", "Drag a main road out from the city's edge or another road, at any angle, over any ground: 5 wide, cobblestone; free for now", roads);
        medallion(148, b(1090), "district", "Districts", "Build a district on flat ground touching the city or another district: housing, food, extraction, industrial, logistics; "
                + CityStock.DISTRICT_GOLD + " gold and " + CityStock.DISTRICT_RAW + " raw materials each", districts);
        medallion(215, b(1090), "pick", "Flatten ground", "Level 32-block plates round the city before building districts on them: "
                + CityStock.FLATTEN_GOLD + " gold and " + CityStock.FLATTEN_WORKERS + " workers a plate", flatten);
        medallion(283, b(1090), "hub", "Special buildings", "Put down a monument of the city's style on flat ground touching the city, a road, a district or another building; free for now", specials);
        ringButton(383, b(1080), 31, "spiral", "Court", "Go to the court hall, where the factions' envoys gather: open the Book of Decrees, or hold court", court);
        ringButton(1617, b(1080), 31, "tree", "Idea Tree (R)", "The ideas this city researches, each done one of two ways its factions argue over", ideas);
    }

    /** "Standard of living: 6.5 of 10" from tenths, or why there is none yet. */
    private static String solLine(int tenths) {
        return tenths < 0 ? "Standard of living: none yet (no one, or no morning since)"
                : "Standard of living: " + tenths / 10 + "." + tenths % 10 + " of 10; 7+ pleases them each morning, under 4 angers them";
    }

    /** The goods kept toward group {@code r}, as "Grain 100, Fish 20 …", or null for another's city. */
    @Nullable
    private String goodsLine(Resource r) {
        if (st == null) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (CityStock.Good gd : CityStock.Good.values()) {
            if (gd.group == r) {
                int d = gd.ordinal() < st.daily().length ? st.daily()[gd.ordinal()] : 0;
                parts.add(gd.label + " " + st.goods()[gd.ordinal()] + (d == 0 ? "" : " (" + (d > 0 ? "+" : "") + d + " a day)"));
            }
        }
        return String.join(", ", parts);
    }

    private String amount(Resource r) {
        return res == null ? "-" : res[r.ordinal()] + (r.stored ? "/" + capacity : "");
    }

    private void medallion(float x, float y, String glyph, String name, String detail) {
        medallion(x, y, glyph, name, detail, null);
    }

    private void medallion(float x, float y, String glyph, String name, String detail, @Nullable Runnable click) {
        float r = 24;
        pixelated(x, y, 2 * r + 12, () -> {
            g.setPaint(new RadialGradientPaint(x - 8, y - 9, r * 1.5F, new float[]{0, 0.5F, 1},
                    new Color[]{new Color(0xF8E092), new Color(0xC48C32), new Color(0x6A4810)}));
            g.fill(circle(x, y, r));
            g.setStroke(new BasicStroke(1.6F));
            g.setColor(new Color(0x3A2808));
            g.draw(circle(x, y, r));
            g.setStroke(new BasicStroke(1));
            g.setColor(new Color(248, 228, 160, 140));
            g.draw(circle(x, y, r - 4));
            g.setColor(new Color(228, 233, 238, 150));
            g.draw(circle(x, y, r + 5)); // the trace ring round each medallion
            icon(glyph, x, y, 25, new Color(0x3E2A0C));
        });
        spots.add(new Spot(x - r, y - r, 2 * r, 2 * r, List.of(Component.literal(name), mutedLine(detail),
                click == null ? mutedLine("Not built yet") : Component.literal("Click: start or stop").withColor(0xE0B040)), click));
    }

    private void ringButton(float x, float y, float r, String glyph, String name, String detail, Runnable click) {
        pixelated(x, y, 2 * r + 4, () -> {
            g.setColor(new Color(16, 20, 24, 190));
            g.fill(circle(x, y, r));
            g.setStroke(new BasicStroke(2));
            g.setColor(new Color(220, 226, 230, 230));
            g.draw(circle(x, y, r));
            g.setStroke(new BasicStroke(1));
            g.setColor(LINE);
            g.draw(circle(x, y, r - 6));
            icon(glyph, x, y, r * 1.0F, Color.WHITE);
        });
        spots.add(new Spot(x - r, y - r, 2 * r, 2 * r, List.of(Component.literal(name), mutedLine(detail), Component.literal("Click: open").withColor(0xE0B040)), click));
    }

    private void smallCircle(float x, float y, String glyph, String name, String detail, boolean dark) {
        pixelated(x, y, 44, () -> {
            g.setColor(dark ? new Color(6, 7, 8, 235) : new Color(26, 30, 34, 215));
            g.fill(circle(x, y, 20));
            g.setStroke(new BasicStroke(1));
            g.setColor(new Color(90, 98, 106, 200));
            g.draw(circle(x, y, 20));
            icon(glyph, x, y, 20, dark ? Color.WHITE : new Color(0xA8B0B8));
        });
        spots.add(new Spot(x - 20, y - 20, 40, 40, List.of(Component.literal(name), mutedLine(detail), mutedLine("Not built yet")), null));
    }

    // --- Pieces ---

    /** One figure: its glyph and its value. Returns the x after it. */
    private float stat(float x, float base, String glyph, String value, float size, Color colour, String name, String detail, @Nullable String extra) {
        return stat(x, base, glyph, value, size, colour, name, detail, extra, null);
    }

    private float stat(float x, float base, String glyph, String value, float size, Color colour, String name, String detail, @Nullable String extra,
                       @Nullable Runnable click) {
        icon(glyph, x + 8, base - size * 0.34F, size * 0.95F, colour.getRed() < 120 ? colour : ICON);
        float end = text(value, x + 21, base, size, false, colour);
        List<Component> tip = new ArrayList<>(List.of(Component.literal(name), mutedLine(detail)));
        if (extra != null) {
            tip.add(mutedLine(extra));
        }
        tip.add(mutedLine(SAMPLE));
        if (click != null) {
            tip.add(Component.literal("Click: " + (glyph.equals("stamps") ? "the treasury" : "the city's goods")).withColor(0xE0B040));
        }
        spots.add(new Spot(x - 2, base - size - 2, end - x + 6, size + 12, tip, click));
        return end;
    }

    /** A dotted bar; the last {@code dim} dots darker. */
    private void dots(float x, float y, float w, int dim) {
        int n = (int) (w / 7);
        for (int i = 0; i < n; i++) {
            g.setColor(i >= n - dim ? new Color(120, 128, 136, 140) : new Color(200, 208, 214, 200));
            g.fill(new Rectangle2D.Float(x + i * 7, y, 4.5F, 2));
        }
    }

    private void diamond(float x, float y, float r, Color fill, Color edge, float stroke) {
        Shape d = poly(x, y - r, x + r, y, x, y + r, x - r, y);
        g.setColor(fill);
        g.fill(d);
        g.setStroke(new BasicStroke(stroke));
        g.setColor(edge);
        g.draw(d);
    }

    private static Font font(float size, boolean bold) {
        Map<TextAttribute, Object> a = new HashMap<>();
        a.put(TextAttribute.FAMILY, FAMILY);
        a.put(TextAttribute.SIZE, size);
        a.put(TextAttribute.WEIGHT, bold ? TextAttribute.WEIGHT_SEMIBOLD : TextAttribute.WEIGHT_REGULAR);
        a.put(TextAttribute.TRACKING, 0.07F);
        a.put(TextAttribute.TRANSFORM, new TransformAttribute(AffineTransform.getScaleInstance(0.9, 1)));
        return new Font(a);
    }

    /** Text at a baseline, with a soft shadow; returns the x after it. */
    private float text(String s, float x, float base, float size, boolean bold, Color c) {
        sharp.setFont(font(size, bold));
        sharp.setColor(new Color(0, 0, 0, 120));
        sharp.drawString(s, x + 1, base + 1);
        sharp.setColor(c);
        sharp.drawString(s, x, base);
        return x + width(s);
    }

    private float width(String s) {
        return (float) sharp.getFont().getStringBounds(s, sharp.getFontRenderContext()).getWidth();
    }

    private static Component mutedLine(String s) {
        return Component.literal(s).withColor(MUTED_RGB);
    }

    private static Ellipse2D circle(float x, float y, float r) {
        return new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r);
    }

    private static Path2D poly(float... xy) {
        Path2D p = new Path2D.Float();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) {
            p.lineTo(xy[i], xy[i + 1]);
        }
        p.closePath();
        return p;
    }

    /** A white glyph in a 20-unit box about (x, y), drawn {@code size} across. */
    private void icon(String kind, float x, float y, float size, Color c) {
        Graphics2D q = (Graphics2D) g.create();
        q.translate(x, y);
        q.scale(size / 20, size / 20);
        q.setColor(c);
        q.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case "people" -> {
                q.fill(circle(0, -5, 4));
                q.fill(new Arc2D.Float(-8, 0, 16, 18, 0, 180, Arc2D.CHORD));
            }
            case "workers", "gear" -> q.fill(gear());
            case "sick" -> {
                q.fill(new RoundRectangle2D.Float(-2.6F, -8, 5.2F, 16, 2, 2));
                q.fill(new RoundRectangle2D.Float(-8, -2.6F, 16, 5.2F, 2, 2));
            }
            case "stamps" -> {
                for (int i = 0; i < 3; i++) {
                    q.fill(new RoundRectangle2D.Float(-7, 4 - i * 5.5F, 14, 4.2F, 3, 3));
                }
            }
            case "prefabs" -> {
                q.fill(poly(-8, 3, 0, -1, 8, 3, 0, 7));
                q.setComposite(AlphaComposite.SrcOver.derive(0.7F));
                q.fill(poly(-8, -3, 0, -7, 8, -3, 0, 1));
            }
            case "house" -> q.fill(poly(-9, 0, 0, -9, 9, 0, 6.5F, 0, 6.5F, 8, -6.5F, 8, -6.5F, 0));
            case "food" -> {
                q.draw(new Line2D.Float(0, 9, 0, -8));
                for (int j = 0; j < 3; j++) {
                    for (int side = -1; side <= 1; side += 2) {
                        Graphics2D l = (Graphics2D) q.create();
                        l.translate(side * 2.6, -5 + j * 4.5);
                        l.rotate(side * 0.6);
                        l.fill(new Ellipse2D.Float(-1.6F, -3, 3.2F, 6));
                        l.dispose();
                    }
                }
            }
            case "materials" -> {
                q.fill(poly(0, -9, 8.5F, -4.5F, 0, 0, -8.5F, -4.5F));
                q.setComposite(AlphaComposite.SrcOver.derive(0.55F));
                q.fill(poly(-8.5F, -3, -0.8F, 1.4F, -0.8F, 9.5F, -8.5F, 5));
                q.setComposite(AlphaComposite.SrcOver.derive(0.8F));
                q.fill(poly(0.8F, 1.4F, 8.5F, -3, 8.5F, 5, 0.8F, 9.5F));
            }
            case "goods" -> {
                Path2D j = new Path2D.Float();
                j.moveTo(-3, -9);
                j.lineTo(3, -9);
                j.lineTo(3, -5);
                j.curveTo(9, -3, 9, 7, 4, 9);
                j.lineTo(-4, 9);
                j.curveTo(-9, 7, -9, -3, -3, -5);
                j.closePath();
                q.fill(j);
            }
            case "guard" -> {
                Path2D sh = new Path2D.Float();
                sh.moveTo(-7.5, -8.5);
                sh.lineTo(7.5, -8.5);
                sh.lineTo(7.5, 0);
                sh.curveTo(7.5, 5, 3, 8, 0, 9.5);
                sh.curveTo(-3, 8, -7.5, 5, -7.5, 0);
                sh.closePath();
                q.fill(sh);
            }
            case "teams" -> {
                q.draw(circle(0, 0, 8));
                q.fill(poly(5, -5, 1.6F, 1.6F, -5, 5, -1.6F, -1.6F));
            }
            case "pause" -> {
                q.fill(new Rectangle2D.Float(-5.5F, -7, 3.6F, 14));
                q.fill(new Rectangle2D.Float(1.9F, -7, 3.6F, 14));
            }
            case "play" -> q.fill(poly(-4.5F, -7, 6.5F, 0, -4.5F, 7));
            case "fast" -> {
                q.fill(poly(-9, -6, 0, 0, -9, 6));
                q.fill(poly(0, -6, 9, 0, 0, 6));
            }
            case "fastest" -> {
                for (int i = 0; i < 3; i++) {
                    q.fill(poly(-10 + i * 7, -6, -3 + i * 7, 0, -10 + i * 7, 6));
                }
            }
            case "thermo" -> {
                q.draw(new RoundRectangle2D.Float(-2.2F, -9, 4.4F, 12, 4.4F, 4.4F));
                q.fill(circle(0, 5.5F, 3.8F));
                q.fill(new Rectangle2D.Float(-0.9F, -3, 1.8F, 7));
            }
            case "snow" -> {
                for (int i = 0; i < 3; i++) {
                    Graphics2D l = (Graphics2D) q.create();
                    l.rotate(i * Math.PI / 3);
                    l.draw(new Line2D.Float(0, -8.5F, 0, 8.5F));
                    l.draw(new Line2D.Float(-2.5F, -7.5F, 0, -5));
                    l.draw(new Line2D.Float(2.5F, -7.5F, 0, -5));
                    l.draw(new Line2D.Float(-2.5F, 7.5F, 0, 5));
                    l.draw(new Line2D.Float(2.5F, 7.5F, 0, 5));
                    l.dispose();
                }
            }
            case "sprout" -> {
                q.draw(new Line2D.Float(0, 9, 0, -1));
                Graphics2D l = (Graphics2D) q.create();
                l.translate(-4, -3);
                l.rotate(-0.7);
                l.fill(new Ellipse2D.Float(-2.5F, -5, 5, 10));
                l.dispose();
                l = (Graphics2D) q.create();
                l.translate(4, -4);
                l.rotate(0.7);
                l.fill(new Ellipse2D.Float(-2.5F, -5, 5, 10));
                l.dispose();
            }
            case "mountain" -> {
                q.fill(poly(-10, 8, -3, -6, 4, 8));
                q.setComposite(AlphaComposite.SrcOver.derive(0.75F));
                q.fill(poly(0, 8, 5, -1, 10, 8));
            }
            case "bowl" -> {
                q.fill(new Arc2D.Float(-9, -6, 18, 16, 180, 180, Arc2D.CHORD));
                q.draw(new Line2D.Float(-3, -8, -3, -3));
                q.draw(new Line2D.Float(2, -9, 2, -3));
            }
            case "brush" -> {
                q.rotate(Math.PI / 4);
                q.fill(new RoundRectangle2D.Float(-1.5F, -10, 3, 11, 2, 2));
                q.fill(poly(-4, 1, 4, 1, 3, 10, -3, 10));
            }
            case "spiral" -> {
                Path2D sp = new Path2D.Float();
                sp.moveTo(0, 0);
                for (double t = 0; t < 4 * Math.PI; t += 0.15) {
                    sp.lineTo(Math.cos(t) * t * 0.72, Math.sin(t) * t * 0.72);
                }
                q.draw(sp);
            }
            case "tree" -> {
                q.draw(circle(0, 0, 8.5F));
                q.draw(circle(0, 0, 5));
                q.fill(circle(0, 0, 1.8F));
                q.draw(new Line2D.Float(0, -8.5F, 0, -5));
                q.draw(new Line2D.Float(6, 6, 3.5F, 3.5F));
            }
            case "district" -> {
                Path2D hex = new Path2D.Float();
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI / 6 + i * Math.PI / 3;
                    if (i == 0) {
                        hex.moveTo(Math.cos(a) * 8.5, Math.sin(a) * 8.5);
                    } else {
                        hex.lineTo(Math.cos(a) * 8.5, Math.sin(a) * 8.5);
                    }
                }
                hex.closePath();
                q.draw(hex);
                q.fill(circle(0, 0, 3.5F));
            }
            case "road" -> { // two edges closing toward the horizon, a dashed middle
                q.setStroke(new BasicStroke(2.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(new Line2D.Float(-9, 9, -3, -9));
                q.draw(new Line2D.Float(9, 9, 3, -9));
                q.draw(new Line2D.Float(0, 8, 0, 4));
                q.draw(new Line2D.Float(0, 0, 0, -3));
                q.draw(new Line2D.Float(0, -6, 0, -8));
            }
            case "pick" -> {
                q.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(new Arc2D.Float(-9, -8, 18, 12, 20, 140, Arc2D.OPEN));
                q.draw(new Line2D.Float(0, -2, 0, 9));
            }
            case "hub" -> {
                q.draw(circle(0, 0, 8));
                q.fill(circle(0, 0, 3.5F));
            }
            case "ban" -> {
                q.setStroke(new BasicStroke(2.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(circle(0, 0, 6.5F));
                q.draw(new Line2D.Float(-6, 6, 6, -6));
            }
            default -> q.fill(circle(0, 0, 4));
        }
        q.dispose();
    }

    private static Area gear() {
        Area a = new Area(circle(0, 0, 6.5F));
        for (int i = 0; i < 8; i++) {
            a.add(new Area(AffineTransform.getRotateInstance(i * Math.PI / 4).createTransformedShape(new Rectangle2D.Float(-1.8F, -9.2F, 3.6F, 4))));
        }
        a.subtract(new Area(circle(0, 0, 2.6F)));
        return a;
    }
}
