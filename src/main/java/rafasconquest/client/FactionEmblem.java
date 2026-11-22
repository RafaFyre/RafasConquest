package rafasconquest.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * A city faction's emblem for its Info scene, painted in plain Java (no Minecraft, so {@link #main} can save them): one of
 * {@link #COUNT} white pixel symbols made at random from a seed (a ring of teeth, spikes or petals, blades or rays, a hub), and
 * the cluster around it: a ring, the relationship bar along it (how much they like the steward, filling from the bottom),
 * and three memory rhombuses on top (white good, red bad, empty unmarked).
 */
final class FactionEmblem {
    static final int COUNT = 16;

    static {
        assert rafasconquest.people.CityFactions.ALL.size() == COUNT : "one symbol per group";
    }

    private FactionEmblem() {
    }

    /** How many pixels across a symbol is drawn: few, so it shows pixelated. */
    static final int PIXELS = 32;

    /** Symbol {@code seed} (0 to {@link #COUNT} - 1), {@link #PIXELS} square, plain white on clear, unsmoothed. */
    static BufferedImage symbol(int seed) {
        BufferedImage img = new BufferedImage(PIXELS, PIXELS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics(); // no smoothing: every pixel white or clear
        paintSymbol(g, seed, PIXELS / 2F, PIXELS / 2F, PIXELS * 0.47F);
        g.dispose();
        return img;
    }

    /** Draws a symbol {@code scale} times its size, centred at ({@code cx}, {@code cy}), its pixels kept square. */
    private static void drawSymbol(Graphics2D g, int seed, float cx, float cy, int scale) {
        Object before = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int size = PIXELS * scale;
        g.drawImage(symbol(seed), Math.round(cx - size / 2F), Math.round(cy - size / 2F), size, size, null);
        if (before != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, before);
        }
    }

    /**
     * The cluster, {@code size} pixels square: symbol {@code seed} in a ring, the relationship bar at {@code liking} (0 to 1),
     * and {@code memories} (three of 1 good, -1 bad, 0 unmarked).
     */
    static BufferedImage cluster(int seed, float liking, int[] memories, int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(img);
        float c = size / 2F;
        float r = size * 0.36F;
        g.setColor(new Color(10, 12, 16, 70));
        g.fill(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
        g.setStroke(new BasicStroke(size * 0.008F));
        g.setColor(new Color(235, 238, 240, 200));
        g.draw(new Ellipse2D.Float(c - r, c - r, 2 * r, 2 * r));
        // The bar: a dim track inside the ring, gold from the bottom up both sides as far as they like the steward.
        float br = r * 0.86F;
        g.setStroke(new BasicStroke(size * 0.045F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 255, 255, 30));
        g.draw(new Arc2D.Float(c - br, c - br, 2 * br, 2 * br, 0, 360, Arc2D.OPEN));
        float extent = 360 * Math.max(0, Math.min(1, liking));
        g.setColor(new Color(0xD9B26A));
        g.draw(new Arc2D.Float(c - br, c - br, 2 * br, 2 * br, 270 - extent / 2, extent, Arc2D.OPEN));
        drawSymbol(g, seed, c, c, Math.max(1, Math.round(r * 1.32F / PIXELS))); // whole pixels: 4 to one at 256
        // The memories, on the ring's upper left, top and upper right.
        float d = size * 0.065F;
        double[] angles = {140, 112, 84};
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(angles[i]);
            float x = c + (float) Math.cos(a) * (r + d * 0.2F);
            float y = c - (float) Math.sin(a) * (r + d * 0.2F);
            Path2D.Float rh = new Path2D.Float();
            rh.moveTo(x, y - d);
            rh.lineTo(x + d, y);
            rh.lineTo(x, y + d);
            rh.lineTo(x - d, y);
            rh.closePath();
            int m = i < memories.length ? memories[i] : 0;
            g.setColor(m > 0 ? new Color(0xF2F2EE) : m < 0 ? new Color(0xC23A2C) : new Color(20, 22, 26, 150));
            g.fill(rh);
            g.setStroke(new BasicStroke(size * 0.008F));
            g.setColor(m == 0 ? new Color(235, 238, 240, 210) : new Color(20, 22, 26, 230));
            g.draw(rh);
        }
        g.dispose();
        return img;
    }

    private static Graphics2D smooth(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    /** Symbol {@code seed}, centred at ({@code cx}, {@code cy}), {@code radius} pixels out. */
    private static void paintSymbol(Graphics2D g, int seed, float cx, float cy, float radius) {
        Random rng = new Random(seed * 7919L + 13);
        int n = 4 + rng.nextInt(5); // its symmetry: 4 to 8 fold
        Area shape = new Area();
        switch (rng.nextInt(4)) { // the outer ring
            case 0 -> { // a cog
                shape.add(ring(0.72, 0.84));
                for (int i = 0; i < 2 * n; i++) {
                    shape.add(turned(rect(-0.07, 0.8, 0.14, 0.18), 360.0 * i / (2 * n)));
                }
            }
            case 1 -> { // a star of spikes
                shape.add(star(n * (1 + rng.nextInt(2)), 1.0, 0.62));
                shape.subtract(disc(0.5));
            }
            case 2 -> { // petals
                for (int i = 0; i < n; i++) {
                    shape.add(turned(new Area(new Ellipse2D.Double(-0.2, 0.46, 0.4, 0.52)), 360.0 * i / n));
                }
                shape.subtract(disc(0.42));
            }
            default -> shape.add(ring(0.8, 0.94)); // a plain double ring
        }
        if (rng.nextBoolean()) {
            shape.add(ring(0.5, 0.58));
        }
        double offset = rng.nextBoolean() ? 180.0 / n : 0;
        if (rng.nextBoolean()) { // blades
            for (int i = 0; i < n; i++) {
                Path2D.Double b = new Path2D.Double();
                b.moveTo(0, 0.18);
                b.lineTo(0.11, 0.42);
                b.lineTo(0, 0.78);
                b.lineTo(-0.11, 0.42);
                b.closePath();
                shape.add(turned(new Area(b), offset + 360.0 * i / n));
            }
        } else { // rays
            for (int i = 0; i < 2 * n; i++) {
                double len = i % 2 == 0 ? 0.74 : 0.5;
                shape.add(turned(rect(-0.035, 0.2, 0.07, len - 0.2), offset + 180.0 * i / n));
            }
        }
        double hub = 0.18 + rng.nextDouble() * 0.1; // the hub
        shape.add(disc(hub));
        if (rng.nextBoolean()) {
            shape.subtract(disc(hub * 0.45));
        }
        if (rng.nextBoolean()) {
            shape.add(star(n, hub * 0.4, hub * 0.15));
        }

        AffineTransform place = new AffineTransform();
        place.translate(cx, cy);
        place.scale(radius, radius);
        g.setColor(Color.WHITE);
        g.fill(place.createTransformedShape(shape));
    }

    private static Area disc(double r) {
        return new Area(new Ellipse2D.Double(-r, -r, 2 * r, 2 * r));
    }

    private static Area ring(double in, double out) {
        Area a = disc(out);
        a.subtract(disc(in));
        return a;
    }

    private static Area rect(double x, double y, double w, double h) {
        return new Area(new java.awt.geom.Rectangle2D.Double(x, y, w, h));
    }

    /** {@code points} spikes between {@code outer} and {@code inner}, the first pointing up. */
    private static Area star(int points, double outer, double inner) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < 2 * points; i++) {
            double r = i % 2 == 0 ? outer : inner;
            double a = Math.PI * i / points - Math.PI / 2;
            if (i == 0) {
                p.moveTo(r * Math.cos(a), r * Math.sin(a));
            } else {
                p.lineTo(r * Math.cos(a), r * Math.sin(a));
            }
        }
        p.closePath();
        return new Area(p);
    }

    private static Area turned(Area a, double degrees) {
        return a.createTransformedArea(AffineTransform.getRotateInstance(Math.toRadians(degrees)));
    }

    /** Saves the {@link #COUNT} symbols and a sample cluster as PNGs into the folder given (a preview; not used by the game). */
    public static void main(String[] args) throws java.io.IOException {
        java.io.File dir = new java.io.File(args.length > 0 ? args[0] : "faction-symbols");
        dir.mkdirs();
        BufferedImage sheet = new BufferedImage(4 * 160, 4 * 160, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x4E5157));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int i = 0; i < COUNT; i++) {
            BufferedImage s = symbol(i);
            int filled = 0;
            for (int p : s.getRGB(0, 0, PIXELS, PIXELS, null, 0, PIXELS)) {
                filled += p >>> 24 > 0 ? 1 : 0;
            }
            assert filled > PIXELS * PIXELS / 10 : "symbol " + i + " is nearly empty";
            javax.imageio.ImageIO.write(s, "png", new java.io.File(dir, "symbol-" + i + ".png"));
            g.drawImage(s, (i % 4) * 160, (i / 4) * 160, 160, 160, null); // 5 to one, pixels kept square
        }
        g.dispose();
        javax.imageio.ImageIO.write(sheet, "png", new java.io.File(dir, "all-symbols.png"));
        javax.imageio.ImageIO.write(cluster(3, 0.5F, new int[]{1, 1, 0}, 320), "png", new java.io.File(dir, "cluster-sample.png"));
    }
}
