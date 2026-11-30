package rafasconquest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import rafasconquest.net.ConquestNetwork;

import rafasconquest.style.ShipHulls;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Air battles near us ({@code politics.SkyBattles}): each craft drawn as a flat figure turned to the camera, instanced
 * as far soldiers are, slid between the server's sendings (twice a second). Each side flies its nation's banner as its
 * ships' sails do: an airship is an envelope of its banner's base dye banded with its first layer's, over a gondola,
 * sized by its kind; a fighter a small cross, wings of the base, body of the band.
 * Within {@link DistantShips#SPRITE_PAST} an airship or fighter is its real blocks, instanced as far sea ships are; the nearest are the real Sable craft.
 */
public final class SkyFigures {
    /** Seconds between the server's sendings (it sends every 10 ticks), and after which a battle not heard from is gone. */
    private static final double SENT_EVERY = 0.5, GONE_AFTER = 5;
    /** Palette slots: the banner's base dye, and its band (first layer). */
    private static final int BASE = SoldierFigure.SLOT, BAND = SoldierFigure.SLOT | 1;
    private static final int GONDOLA = 0x3A2A1A;
    /** Each airship kind's envelope length (blocks): large, medium, light. */
    private static final float[] LENGTH = {28, 18, 12};

    /** A sending, when it came, each side's palette from its dyes, and each craft's heading (from how it moved since the last). */
    private record Seen(ConquestNetwork.SkyView view, long at, int[][] palettes, float[] yaw, float[] pitch) {
    }

    /** An airship's blocks as the server builds the real one ({@code SableLink.skyCraft}), and its lowest block's height. */
    private record Hull(List<ShipHulls.Part> parts, int bottom) {
    }

    /** Each kind and pair of dyes' hull, made once. */
    private static final Map<Integer, Hull> HULLS = new HashMap<>();

    /** Each battle's last two sendings. */
    private static final Map<Long, Seen[]> battles = new HashMap<>();

    private SkyFigures() {
    }

    public static void receive(ConquestNetwork.SkyView view) {
        if (view.row().length == 0) {
            battles.remove(view.battle());
            return;
        }
        Seen[] two = battles.computeIfAbsent(view.battle(), k -> new Seen[2]);
        two[0] = two[1];
        float[] yaw = new float[view.row().length], pitch = new float[yaw.length];
        Map<Short, Integer> before = two[0] == null ? Map.of() : index(two[0].view().row());
        for (int i = 0; i < yaw.length; i++) {
            Integer j = before.get(view.row()[i]);
            if (j == null) {
                continue;
            }
            float[] was = two[0].view().at(), now = view.at();
            double dx = now[i * 3] - was[j * 3], dy = now[i * 3 + 1] - was[j * 3 + 1], dz = now[i * 3 + 2] - was[j * 3 + 2];
            // Bow along its course (+z turned to it, as the real craft are); hovering, as it was.
            yaw[i] = dx * dx + dz * dz > 0.01 ? (float) Math.atan2(dx, dz) : two[0].yaw()[j];
            // A fighter's nose up or down its climb or dive (the user's, 2026-11-28); airships rise and sink level.
            if ((view.kind()[i] & 3) == 3) {
                pitch[i] = dx * dx + dy * dy + dz * dz > 0.01 ? (float) Math.atan2(dy, Math.hypot(dx, dz)) : two[0].pitch()[j];
            }
        }
        two[1] = new Seen(view, System.nanoTime(), new int[][]{palette(view.dyes()[0], view.dyes()[1]), palette(view.dyes()[2], view.dyes()[3])}, yaw, pitch);
    }

    private static Map<Short, Integer> index(short[] rows) {
        Map<Short, Integer> at = new HashMap<>();
        for (int i = 0; i < rows.length; i++) {
            at.put(rows[i], i);
        }
        return at;
    }

    /** The card a craft of {@code kind} flies (0–2 airships, 16 a broadside), as the server sent it. */
    private static rafasconquest.battle.AirCard card(int kind) {
        if ((kind & 3) == 3) {
            return rafasconquest.battle.AirCard.FIGHTER;
        }
        boolean broadside = (kind & 16) != 0;
        if ((kind & 64) != 0) { // a levitite carrier (large) or missile boat (light)
            return (kind & 3) == 0 ? rafasconquest.battle.AirCard.LEVITITE_CARRIER : rafasconquest.battle.AirCard.LEVITITE_MISSILE_BOAT;
        }
        if ((kind & 32) != 0) { // a levitite gunship
            return switch (kind & 3) {
                case 0 -> rafasconquest.battle.AirCard.LEVITITE_CRUISER;
                case 1 -> (kind & 128) != 0 ? rafasconquest.battle.AirCard.LEVITITE_BOREY
                        : (kind & 16) != 0 ? rafasconquest.battle.AirCard.LEVITITE_TOLSTYAK : rafasconquest.battle.AirCard.LEVITITE_FRIGATE;
                default -> rafasconquest.battle.AirCard.LEVITITE_CORVETTE;
            };
        }
        return switch (kind & 3) {
            case 0 -> broadside ? rafasconquest.battle.AirCard.LARGE_BROADSIDE : rafasconquest.battle.AirCard.LARGE;
            case 1 -> broadside ? rafasconquest.battle.AirCard.MEDIUM_BROADSIDE : rafasconquest.battle.AirCard.MEDIUM;
            default -> rafasconquest.battle.AirCard.LIGHT;
        };
    }

    private static Hull hull(int kind, byte sail, byte stripe) {
        return HULLS.computeIfAbsent((kind & 115) | (sail & 0xFF) << 8 | (stripe & 0xFF) << 16, k -> {
            List<ShipHulls.Part> parts = rafasconquest.bridge.SableLink.skyCraft(card(kind),
                    net.minecraft.world.item.DyeColor.byId(sail), net.minecraft.world.item.DyeColor.byId(stripe));
            int low = parts.stream().mapToInt(ShipHulls.Part::y).min().orElse(0), high = parts.stream().mapToInt(ShipHulls.Part::y).max().orElse(0);
            // A fighter's row is its body's middle (CarrierWings), an airship's its lowest block (SkyShips.place).
            return new Hull(parts, (kind & 3) == 3 ? (low + high + 1) / 2 : low);
        });
    }

    /** Draws every craft about us, where it is between its last two sendings. */
    public static void render(PoseStack pose, Camera camera) {
        if (battles.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        battles.values().removeIf(two -> (now - two[1].at()) / 1e9 > GONE_AFTER);
        Vector3f left = camera.getLeftVector();
        double length = Math.hypot(left.x(), left.z());
        if (battles.isEmpty() || length < 1e-6) {
            return;
        }
        float rightX = (float) (-left.x() / length);
        float rightZ = (float) (-left.z() / length);
        Minecraft mc = Minecraft.getInstance();
        double renderBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        Vec3 eye = camera.getPosition();
        int lit = FigureBatches.lightColour(LightTexture.FULL_SKY);
        FigureBatches.begin();
        for (Seen[] two : battles.values()) {
            ConquestNetwork.SkyView next = two[1].view();
            double t = Math.min(1, (now - two[1].at()) / 1e9 / SENT_EVERY);
            Map<Short, Integer> before = two[0] == null ? Map.of() : index(two[0].view().row());
            for (int i = 0; i < next.row().length; i++) {
                if (sableDraws(next, i, eye, renderBlocks)) {
                    continue; // flown as a real Sable craft this client has: Sable draws it (past render distance it has none: ours)
                }
                double[] at = eased(two, before, i, t);
                double x = at[0], y = at[1], z = at[2];
                int shape = next.kind()[i] & 3, side = next.kind()[i] >> 2 & 1;
                double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
                float scale = (float) DistantOcclusion.scale(Math.sqrt(dx * dx + dy * dy + dz * dz), renderBlocks);
                // A Levitite airship's thrusters burn on it however far it is, on its blocks or on its sprite (Thrusters.far).
                boolean thrusters = (next.kind()[i] & 96) != 0 && shape != 3;
                long key = next.battle() << 16 ^ (next.row()[i] & 0xFFFF);
                if (Math.hypot(dx, dz) <= DistantShips.SPRITE_PAST) {
                    // Within a far ship's level of detail: its real blocks (guns and balloon too; a fighter's FighterHull), instanced as sea ships' hulls are.
                    Hull h = hull(next.kind()[i], next.dyes()[side * 2], next.dyes()[side * 2 + 1]);
                    if (!h.parts().isEmpty()) {
                        // Its frame's row h.bottom sits at its row's height (an airship's lowest block, SkyShips.place; a
                        // fighter's middle), and it turns about that: a diving jet pitches about its middle.
                        Vector3f off = turned(at[3], at[4]).transform(new Vector3f(0, h.bottom(), 0));
                        OarFigures.skyHull(DistantShips.hullKey(h.parts()), h.parts(), at[3], at[4], (float) (dx - off.x) * scale,
                                (float) (dy - off.y) * scale, (float) (dz - off.z) * scale, scale, lit);
                        if (thrusters) {
                            Thrusters.far(key, h.parts(), h.bottom(), x, y, z, at[3], at[3], 1, scale);
                        }
                        continue;
                    }
                }
                if (thrusters) {
                    // A Levitite ship's sprite is its own hull side on, at its true size (no balloon); its thrusters burn
                    // on it, broadside to us as the sprite is.
                    Hull h = hull(next.kind()[i], next.dyes()[side * 2], next.dyes()[side * 2 + 1]);
                    HullSprite sprite = HullSprite.of(h.parts(), h.bottom());
                    FigureBatches.add(sprite, sprite::model, two[1].palettes()[side], (float) dx * scale, (float) dy * scale,
                            (float) dz * scale, scale, rightZ, -rightX, lit, 0);
                    Thrusters.far(key, h.parts(), h.bottom(), x, y, z, Math.atan2(rightX, rightZ), at[3], 1, scale);
                    continue;
                }
                Craft craft = CRAFT[shape];
                FigureBatches.add(craft, craft::model, two[1].palettes()[side], (float) dx * scale, (float) dy * scale, (float) dz * scale, scale,
                        rightZ, -rightX, lit, 0);
            }
        }
        FigureBatches.draw(pose.last().pose());
    }

    /** Whether craft {@code i} is a real Sable craft this client has, so Sable draws it and not us. */
    private static boolean sableDraws(ConquestNetwork.SkyView view, int i, Vec3 eye, double renderBlocks) {
        return (view.kind()[i] & 8) != 0 && Math.hypot(view.at()[i * 3] - eye.x, view.at()[i * 3 + 2] - eye.z) < renderBlocks - 16;
    }

    /** Craft {@code i} of the last sending, eased on from where it was sent before, {@code t} of the way: {x, y, z, yaw}. */
    private static double[] eased(Seen[] two, Map<Short, Integer> before, int i, double t) {
        float[] now = two[1].view().at();
        double x = now[i * 3], y = now[i * 3 + 1], z = now[i * 3 + 2], yaw = two[1].yaw()[i], pitch = two[1].pitch()[i];
        Integer j = before.get(two[1].view().row()[i]);
        if (j != null) {
            float[] was = two[0].view().at();
            // Where it was sent last, eased on to where it was sent now: half a second behind, but smooth.
            x = was[j * 3] + (x - was[j * 3]) * t;
            y = was[j * 3 + 1] + (y - was[j * 3 + 1]) * t;
            z = was[j * 3 + 2] + (z - was[j * 3 + 2]) * t;
            float wasYaw = two[0].yaw()[j];
            yaw = wasYaw + Math.IEEEremainder(yaw - wasYaw, 2 * Math.PI) * t;
            pitch = two[0].pitch()[j] + (pitch - two[0].pitch()[j]) * t;
        }
        return new double[]{x, y, z, yaw, pitch};
    }

    /** A craft's turn: bow to {@code yaw}, nose up by {@code pitch} (as OarFigures.skyHull draws it). */
    private static Matrix3f turned(double yaw, double pitch) {
        return new Matrix3f().rotationY((float) yaw).rotateX((float) -pitch);
    }

    /**
     * Each flying fighter's jet engine (the user's, 2026-11-26): a missile's glow streaking back off its tail
     * ({@link FarSmoke#glowJet}), on the real Sable jet as Sable draws it this frame, else on our far one; and its
     * white air streak behind ({@link #jetStreak}).
     */
    static void glowJets(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (battles.isEmpty() || mc.level == null) {
            return;
        }
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double renderBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        long now = System.nanoTime();
        Map<Short, double[]> real = null;
        Map<Short, double[]> laid = new HashMap<>();
        for (Seen[] two : battles.values()) {
            ConquestNetwork.SkyView next = two[1].view();
            double t = Math.min(1, (now - two[1].at()) / 1e9 / SENT_EVERY);
            Map<Short, Integer> before = two[0] == null ? Map.of() : index(two[0].view().row());
            for (int i = 0; i < next.row().length; i++) {
                int kind = next.kind()[i];
                if ((kind & 3) != 3) {
                    continue; // not a fighter
                }
                if (sableDraws(next, i, eye, renderBlocks)) {
                    if (real == null) {
                        real = SableSeen.jetTails(mc.level, partialTick);
                    }
                    double[] r = real.get(next.row()[i]);
                    if (r != null) {
                        FarSmoke.glowJet(r[0], r[1], r[2], r[3], r[4], r[5]);
                        jetStreak(laid, next.row()[i], r[0], r[1], r[2]);
                    }
                    continue;
                }
                double[] at = eased(two, before, i, t);
                int side = kind >> 2 & 1;
                Hull h = hull(kind, next.dyes()[side * 2], next.dyes()[side * 2 + 1]);
                Matrix3f turn = turned(at[3], at[4]);
                Vector3f bow = turn.transform(new Vector3f(0, 0, 1));
                // Its tail block's back face, at its fuselage's middle (row 0 of its frame, h.bottom under the sent
                // height), turned with it about that height.
                Vector3f tail = turn.transform(new Vector3f(0, 0.5F - h.bottom(), (float) -TAIL));
                double tx = at[0] + tail.x, ty = at[1] + tail.y, tz = at[2] + tail.z;
                FarSmoke.glowJet(tx, ty, tz, bow.x, bow.y, bow.z);
                jetStreak(laid, next.row()[i], tx, ty, tz);
            }
        }
        streakEnds = laid;
    }

    /** Where each fighter's air streak was last laid to (the user's, 2026-11-28), by its row id. */
    private static Map<Short, double[]> streakEnds = new HashMap<>();
    /** Blocks between a jet's streak puffs and how long (ticks) it hangs: a missile's would spend every puff on 50 jets. */
    private static final double JET_STREAK_STEP = 5, JET_STREAK_JUMP = 80;
    private static final int JET_STREAK_TICKS = 25;

    /** Lays fighter {@code id}'s air streak from where it was last laid to its tail at (x, y, z); one jumped further is new: none. */
    private static void jetStreak(Map<Short, double[]> laid, short id, double x, double y, double z) {
        double[] last = streakEnds.get(id);
        double d = last == null ? Double.MAX_VALUE : Math.sqrt((x - last[0]) * (x - last[0]) + (y - last[1]) * (y - last[1]) + (z - last[2]) * (z - last[2]));
        if (d < JET_STREAK_STEP) {
            laid.put(id, last); // not far enough for a puff yet
            return;
        }
        if (d < JET_STREAK_JUMP) {
            FarSmoke.airStreak(last[0], last[1], last[2], x, y, z, JET_STREAK_STEP, JET_STREAK_TICKS, 1.5F);
        }
        laid.put(id, new double[]{x, y, z});
    }

    /** Blocks from a fighter's middle back to its tail's back face ({@link rafasconquest.style.FighterHull}: its tail block is at z -5). */
    private static final double TAIL = 5.5;

    private static final Craft[] CRAFT = {new Craft(0), new Craft(1), new Craft(2), new Craft(3)};

    /** A side's palette: slot 0 its banner's base dye, slot 1 its band's, as their dyes' colours (as a sail's wool). */
    private static int[] palette(byte base, byte band) {
        int[] p = new int[8];
        java.util.Arrays.fill(p, net.minecraft.world.item.DyeColor.byId(base).getTextureDiffuseColor() & 0xFFFFFF);
        p[1] = net.minecraft.world.item.DyeColor.byId(band).getTextureDiffuseColor() & 0xFFFFFF;
        return p;
    }

    /** A craft's flat model, one per shape (0–2 airships, large to light; 3 a fighter). */
    private record Craft(int shape) {
        int[] model() {
            FigureBatches.Corners f = new FigureBatches.Corners();
            if (shape == 3) {
                f.rect(0, 0, 5, 0.7F, BASE); // the wings
                f.rect(0, -0.6F, 0.8F, 2, BAND); // the body
                return f.model();
            }
            float len = LENGTH[shape], tall = len * 0.32F;
            f.rect(0, tall * 0.35F, len, tall * 0.65F, BASE);
            f.rect(0, tall * 0.15F, len * 0.85F, tall * 0.25F, BASE);
            f.rect(0, tall * 0.45F, len * 0.9F, tall * 0.18F, BAND); // the banner's band along its side
            f.rect(0, -tall * 0.25F, len * 0.35F, tall * 0.3F, GONDOLA);
            return f.model();
        }
    }
}
