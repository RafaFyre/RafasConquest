package rafasconquest.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.talhanation.recruits.init.ModEntityTypes;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rafasconquest.battle.DistantDepth;
import rafasconquest.battle.FormationSnapshot;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws a battle's soldiers where the game no longer shows them, in the Sprite System's order going away from the
 * camera: the real soldier, then its 3D level of detail ({@link SoldierFigure}), then, past
 * {@link SoldierFigure#SPRITE_PAST}, a sprite: a flat, upright figure turned to face the camera, in the army's uniform
 * colour. Leaders carry a flag in the banner's colour, the general a gold helmet and a flag on the back, the
 * standard-bearer a flag on a pole; cavalry ride a horse in the army's colour.
 * <p>
 * The real soldiers hand over to the 3D figures at {@link #handover}: where the game stops drawing them, or sooner
 * where Distant Horizons starts fading the world into its own terrain (it would fade them too). Past that, the real
 * soldiers and their horses are hidden ({@link #hides}). A soldier the client still has is drawn exactly where it
 * stands, so nothing jumps at the handover. A soldier the client hasn't been sent (the server sends only those near
 * enough), or one of a block that is only numbers, gets a figure in its formation's ranks however near it is, since
 * nothing else would show it. Beyond what the camera can see, figures are pulled in ({@link DistantDepth}) so they look
 * the same on screen. Everything here is drawn after Distant Horizons' terrain, laid over it rather than in it, so each
 * figure moves and turns freely every frame; the cost is that Distant Horizons' far hills don't hide them.
 */
public final class DistantArmyRenderer {
    private static final int SKIN = SoldierFigure.SKIN;
    private static final int GOLD = SoldierFigure.GOLD;
    private static final int POLE = SoldierFigure.POLE;
    private static final int HOOVES = SoldierFigure.HOOVES;
    private static final int HULL = 0x5A3A22;
    private static final int SAIL = 0xEDE6D6;
    private static final int PENNANT = 0xB02E26;
    /**
     * Figures face the camera like the side of a block, so they are shaded like one (as Distant Horizons shades its
     * box figures' sides), on top of the light where they stand.
     */
    private static final float SIDE_SHADE = 0.8F;


    /** This frame's handover distance, worked out before anything is drawn. Render thread only. */
    private static double handover = Double.MAX_VALUE;

    private DistantArmyRenderer() {
    }

    /** Before the frame's world is drawn: where the real soldiers hand over to figures this frame. */
    public static void prepare(float partialTick) {
        double drawn = drawnWithin(ModEntityTypes.RECRUIT.get());
        double fade = DistantHorizonsLink.fadeStart(partialTick);
        handover = fade > 0 ? Math.min(drawn, fade) : drawn;
    }

    /** This frame's handover distance (see {@link #prepare}). */
    static double handover() {
        return handover;
    }

    /** Whether to hide this real soldier (or its horse) because a figure stands in for it. */
    public static boolean hides(Entity entity, Vec3 eye, float partialTick) {
        if (!DistantArmies.isOurs(entity)) {
            return false;
        }
        Entity rider = entity.getPassengers().isEmpty() ? entity : entity.getPassengers().get(0);
        Vec3 feet = DistantArmies.feet(rider, partialTick);
        return feet != null && feet.distanceTo(eye) > handover;
    }

    public static void render(PoseStack pose, Camera camera, net.minecraft.client.renderer.culling.Frustum frustum, float partialTick) {
        shipsThisFrame = DistantShips.all(partialTick);
        Minecraft mc = Minecraft.getInstance();
        double renderBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        Vec3 eye = camera.getPosition();
        Vector3f left = camera.getLeftVector();
        double length = Math.hypot(left.x(), left.z());
        if (length < 1e-6) {
            return; // looking straight up or down: no sideways to face
        }
        float rightX = (float) (-left.x() / length);
        float rightZ = (float) (-left.z() / length);
        player(mc, pose, eye, rightX, rightZ, renderBlocks, partialTick);
        shipEngines(mc, pose, eye, renderBlocks, partialTick);
        List<FormationSnapshot> formations = DistantArmies.now();
        if (formations.isEmpty()) {
            return;
        }

        List<List<FigureMotion.Placed>> figures = FigureMotion.step(formations, DistantArmies::target, DistantArmies.positions(partialTick), net.minecraft.Util.getMillis());
        DistantShips.rideDecks(formations, figures, shipsThisFrame);
        FarFlags.figures(formations, figures);
        boolean[] seen = new boolean[formations.size()];
        int[] light = new int[formations.size()];
        boolean[] flat = new boolean[formations.size()];
        for (int f = 0; f < seen.length; f++) {
            FormationSnapshot formation = formations.get(f);
            seen[f] = inView(frustum, eye, renderBlocks, figures.get(f), formation.engine() == null ? FIGURE_REACH : ENGINE_REACH);
            // The light where the block stands, for all its figures: each figure's own costs a lookup apiece.
            light[f] = seen[f] ? lightAt(mc, formation.x(), formation.y(), formation.z()) : 0;
            flat[f] = flat(formation, eye);
        }
        if (FigureBatches.dump) {
            FigureBatches.dump = false;
            dump(formations, seen, light, flat);
            heightsUntil = net.minecraft.Util.getMillis() + 120_000; // the strategy view takes no commands: keep logging a while
        }
        long now = net.minecraft.Util.getMillis();
        if (now < heightsUntil && now >= heightsNext) {
            heightsNext = now + 2000;
            // Heights: what the server sent, the client's own ground there (NaN: no chunk), and where its figures stand.
            rafasconquest.RafasConquest.LOGGER.info("[heights] eye {}", eye);
            for (int f = 0, logged = 0; f < formations.size() && logged < 40; f++) {
                if (!seen[f] || figures.get(f).isEmpty()) {
                    continue;
                }
                logged++;
                FormationSnapshot s = formations.get(f);
                double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
                int real = 0;
                for (FigureMotion.Placed p : figures.get(f)) {
                    lo = Math.min(lo, p.y());
                    hi = Math.max(hi, p.y());
                    real += p.real() ? 1 : 0;
                }
                rafasconquest.RafasConquest.LOGGER.info("[heights] block {} at {}, {}: sent {}, client ground {}, figures {}..{} ({} real of {}), seen {}",
                        s.id(), Math.round(s.x()), Math.round(s.z()), s.y(), ground(s.x(), s.z(), s.y()), lo, hi, real, figures.get(f).size(), seen[f]);
            }
        }
        pass(mc, pose, eye, rightX, rightZ, renderBlocks, formations, figures, seen, light, flat, null);
        Set<Integer> selected = BattleScreen.selectedFormations();
        if (!selected.isEmpty()) {
            pass(mc, pose, eye, rightX, rightZ, renderBlocks, formations, figures, seen, light, flat, selected);
        }
    }

    /** Debug: after {@code /pvefigures}, heights are logged every 2 s until this time. Render thread only. */
    private static long heightsUntil;
    private static long heightsNext;

    /** For {@code /pvefigures}: what each block on screen is coloured from this frame, to the log. */
    private static void dump(List<FormationSnapshot> formations, boolean[] seen, int[] light, boolean[] flat) {
        float[] c = RenderSystem.getShaderColor();
        rafasconquest.RafasConquest.LOGGER.info("[figures] test {}: shader colour {} {} {} {}", FigureBatches.debug, c[0], c[1], c[2], c[3]);
        for (int f = 0; f < formations.size(); f++) {
            FormationSnapshot s = formations.get(f);
            if (seen[f]) {
                rafasconquest.RafasConquest.LOGGER.info("[figures] block {} {} colour {} light block {} sky {} (lightmap ABGR {}), {}{}", s.id(), s.kind(),
                        String.format("%06X", s.rgb()), light[f] >> 4 & 15, light[f] >> 20 & 15,
                        String.format("%08X", FigureBatches.lightColour(light[f])), flat[f] ? "flat" : "3D",
                        RecruitFigures.draws(s, flat[f]) ? ", " + RecruitFigures.describe(s) : "");
            }
        }
    }

    /** Blocks drawn as flat sprites, by formation id. Render thread only. */
    private static final Set<Integer> FLAT = new HashSet<>();
    /** How far either side of {@link SoldierFigure#SPRITE_PAST} a block keeps how it was drawn, so it doesn't flicker. */
    private static final double FLAT_BAND = 15;

    /**
     * Whether a block is drawn as flat sprites rather than 3D figures: all of it at once, by where it stands, so no
     * block is half one and half the other.
     */
    private static boolean flat(FormationSnapshot formation, Vec3 eye) {
        double distance = Math.hypot(formation.x() - eye.x, formation.z() - eye.z);
        if (distance > SoldierFigure.SPRITE_PAST + FLAT_BAND) {
            FLAT.add(formation.id());
        } else if (distance < SoldierFigure.SPRITE_PAST - FLAT_BAND) {
            FLAT.remove(formation.id());
        }
        return FLAT.contains(formation.id());
    }

    /** Room about a block's figures' feet for their height, flags and glow, in blocks. */
    private static final double FIGURE_REACH = 4;
    /** The same about a block with a siege engine: a tower stands well ahead of its crew, and tall. */
    private static final double ENGINE_REACH = 18;

    /**
     * Whether any of a block's figures can be on screen: the box about them, pulled in as they are drawn
     * ({@link DistantDepth}), touches the camera's view.
     */
    private static boolean inView(net.minecraft.client.renderer.culling.Frustum frustum, Vec3 eye, double renderBlocks,
                                  List<FigureMotion.Placed> figures, double reach) {
        if (figures.isEmpty()) {
            return false;
        }
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        for (FigureMotion.Placed p : figures) {
            x0 = Math.min(x0, p.x());
            y0 = Math.min(y0, p.y());
            z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x());
            y1 = Math.max(y1, p.y());
            z1 = Math.max(z1, p.z());
        }
        double cx = (x0 + x1) / 2 - eye.x;
        double cy = (y0 + y1) / 2 - eye.y;
        double cz = (z0 + z1) / 2 - eye.z;
        double distance = Math.max(1, Math.sqrt(cx * cx + cy * cy + cz * cz));
        // Pulled in along the line of sight, shrunk by the same factor: the same on screen, and always short of the
        // view's far end (figures drawn at their real distance, with the merged depth, may lie past it).
        double s = DistantDepth.drawDistance(distance, renderBlocks) / distance;
        double hx = ((x1 - x0) / 2 + reach) * s;
        double hy = ((y1 - y0) / 2 + reach) * s;
        double hz = ((z1 - z0) / 2 + reach) * s;
        double px = eye.x + cx * s;
        double py = eye.y + cy * s;
        double pz = eye.z + cz * s;
        return frustum.isVisible(new net.minecraft.world.phys.AABB(px - hx, py - hy, pz - hz, px + hx, py + hy, pz + hz));
    }

    /**
     * The player seen from a camera away from their body (the battle screen's): a sprite where the game stops drawing
     * them, in their army's colour with a gold cap, on a horse when riding; glowing when selected.
     */
    private static void player(Minecraft mc, PoseStack pose, Vec3 eye, float rightX, float rightZ, double renderBlocks, float partialTick) {
        net.minecraft.world.entity.player.Player p = mc.player;
        if (p == null || mc.getCameraEntity() == p) {
            return;
        }
        Vec3 feet = p.getPosition(partialTick);
        double dx = feet.x - eye.x;
        double dy = feet.y - eye.y;
        double dz = feet.z - eye.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= Math.min(handover, drawnWithin(EntityType.PLAYER))) {
            return; // the game draws the player itself
        }
        double scale = DistantOcclusion.scale(distance, renderBlocks);
        int colour = BattleScreen.playerColour();
        int uniform = colour < 0 ? 0x3C44AA : colour; // no units known yet: a plain blue
        for (boolean glow : BattleScreen.playerSelected() ? new boolean[]{false, true} : new boolean[]{false}) {
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
            Figure f = new Figure(buffer, pose.last().pose(), rightX, rightZ);
            f.tint = glow ? 0xFFFFFF : -1;
            if (glow) {
                double back = 1 + HALO_BEHIND / Math.max(distance, 1);
                f.at((float) (dx * scale * back), (float) ((dy - 0.1) * scale * back), (float) (dz * scale * back),
                        (float) scale * HALO_GROWTH, LightTexture.FULL_BRIGHT);
            } else {
                f.at((float) (dx * scale), (float) (dy * scale), (float) (dz * scale), (float) scale, lightAt(mc, feet.x, feet.y, feet.z));
            }
            if (p.isPassenger()) { // as a cavalry sprite
                f.rect(0, 0, 1.2F, 0.7F, HOOVES);
                f.rect(0, 0.7F, 1.5F, 0.6F, uniform);
                f.rect(0, 1.3F, 0.5F, 0.4F, darker(uniform));
                f.rect(0, 1.7F, 0.6F, 0.6F, uniform);
                head(f, 2.3F, GOLD, 0, false);
            } else {
                body(f, uniform, darker(uniform));
                head(f, 1.45F, GOLD, 0, false);
            }
            finish(mc, buffer, 1);
        }
    }

    /** How much bigger a selected figure's glow is than the figure, and how far behind it (in blocks, at full size). */
    private static final float HALO_GROWTH = 1.18F;
    private static final double HALO_BEHIND = 0.35;

    /**
     * Draws the figures, or ({@code halo} not null) the glow of those in the formations named there: each figure again,
     * a little bigger and a little further from the camera, in full-bright white, so it shows as an outline about the
     * figure as the game's glowing outline does about a real soldier.
     */
    private static void pass(Minecraft mc, PoseStack pose, Vec3 eye, float rightX, float rightZ, double renderBlocks,
                             List<FormationSnapshot> formations, List<List<FigureMotion.Placed>> figures, boolean[] seen, int[] light,
                             boolean[] flat, @javax.annotation.Nullable Set<Integer> halo) {
        FigureBatches.begin();
        RecruitFigures.begin();
        boolean glow = halo != null;
        for (int f = 0; f < formations.size(); f++) {
            FormationSnapshot formation = formations.get(f);
            if (!seen[f] || glow && !halo.contains(formation.id())) {
                continue;
            }
            FigureGear gear = DistantArmies.gear(formation.id());
            int[] palette = SoldierFigure.Palette.of(formation, gear).slots();
            SoldierFigure.Shape rank = SoldierFigure.Shape.of(formation, gear, false, flat[f]);
            SoldierFigure.Shape leader = SoldierFigure.Shape.of(formation, gear, true, flat[f]);
            // Foot soldiers near enough for 3D look as the real recruits do; their leader keeps its banner figure.
            boolean recruits = RecruitFigures.draws(formation, flat[f]) && RecruitFigures.block(formation, gear);
            int flags = recruits ? RecruitFigures.flags(formation) | (glow ? RecruitFigures.GLOW : 0) : 0;
            int lit = FigureBatches.lightColour(glow ? LightTexture.FULL_BRIGHT : light[f]);
            List<FigureMotion.Placed> placed = figures.get(f);
            for (int i = 0; i < placed.size(); i++) {
                FigureMotion.Placed sprite = placed.get(i);
                double dx = sprite.x() - eye.x;
                double dy = sprite.y() - eye.y;
                double dz = sprite.z() - eye.z;
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (sprite.real() && distance <= handover) {
                    continue; // the client has this soldier, close enough to draw it itself (and glow it)
                }
                double scale = DistantOcclusion.scale(distance, renderBlocks);
                double back = glow ? 1 + HALO_BEHIND / Math.max(distance, 1) : 1;
                // A flat figure faces the camera: its right is the camera's right.
                float fx = flat[f] ? rightZ : (float) sprite.fx();
                float fz = flat[f] ? -rightX : (float) sprite.fz();
                if (recruits && !sprite.leader()) {
                    RecruitFigures.add((float) (dx * scale * back), (float) ((glow ? dy - 0.1 : dy) * scale * back),
                            (float) (dz * scale * back), (float) scale * (glow ? HALO_GROWTH : 1), fx, fz, sprite.swing(),
                            sprite.amount(), lit, flags,
                            Math.floorMod(formation.id() * 31 + i * 17, 100) / 100F);
                    continue;
                }
                FigureBatches.add(sprite.leader() ? leader : rank, palette, (float) (dx * scale * back),
                        (float) ((glow ? dy - 0.1 : dy) * scale * back), (float) (dz * scale * back),
                        (float) scale * (glow ? HALO_GROWTH : 1), fx, fz, lit, glow);
            }
            if (formation.engine() != null) {
                engines(mc, formation, formation.engine(), placed, palette, eye, renderBlocks, lit, glow);
            }
        }
        FigureBatches.draw(pose.last().pose());
        RecruitFigures.draw(pose.last().pose(), glow);
    }

    /**
     * A formation's siege engine, drawn in the same instanced batches as the figures: a tower, ram or ladder where it
     * stands; a train's engines under every crew-th of its soldiers, as the real ones are set up. Not where the game
     * draws the real one.
     */
    private static void engines(Minecraft mc, FormationSnapshot formation, FormationSnapshot.Engine engine, List<FigureMotion.Placed> placed,
                                int[] palette, Vec3 eye, double renderBlocks, int lit, boolean glow) {
        // The real Siegeworks model where it could be captured (ladders aren't one), else the box one.
        SoldierFigure.Shape shape = engine.kind() != FormationSnapshot.LADDER && RecruitFigures.engine(engine.kind(), engine.up())
                ? null : SoldierFigure.Shape.engine(engine.kind(), engine.up());
        float size = SoldierFigure.engineSize(engine.kind());
        if (!engine.withCrew()) {
            float[] motion = shape == null && rafasconquest.battle.Machine.get(engine.kind()) != null
                    && rafasconquest.battle.Machine.get(engine.kind()).role() == rafasconquest.battle.Machine.Role.TOWER
                    ? RecruitFigures.tower(formation.id(), engine.x(), engine.z(), engine.facingX(), engine.facingZ(), engine.up()) : STILL;
            engine(mc, shape, palette, engine.x(), engine.y(), engine.z(), engine.facingX(), engine.facingZ(), size, motion, eye, renderBlocks, lit, glow);
            return;
        }
        rafasconquest.battle.Machine machine = rafasconquest.battle.Machine.get(engine.kind());
        int engines = machine == null ? 1 : machine.inBlock(formation.id());
        FormationSnapshot target = ArrowVolleys.aim(formation.id()); // shooting engines each turn to face what they shoot at
        for (int i = 0; i < placed.size(); i++) {
            if (!rafasconquest.battle.Machine.works(i, engines, placed.size())) {
                continue;
            }
            FigureMotion.Placed p = placed.get(i);
            boolean trebuchet = machine != null && machine.throwing();
            float phase = Math.floorMod(formation.id() * 31 + i * 17, 100) / 100F;
            float[] motion = shape == null && trebuchet ? RecruitFigures.trebuchet(formation.fighting(), phase) : STILL;
            // its shot heard where the far one is drawn; nearer, the real one is the game's
            if (trebuchet && !glow && formation.fighting() && RecruitFigures.trebuchetSoundDue(formation.id() * 1024L + i, phase)
                    && eye.distanceToSqr(p.x(), p.y(), p.z()) > handover * handover) {
                BattleSounds.trebuchet(p.x(), p.y(), p.z());
            }
            double fx = formation.facingX();
            double fz = formation.facingZ();
            double tx = target == null ? 0 : target.x() - p.x();
            double tz = target == null ? 0 : target.z() - p.z();
            double t = Math.hypot(tx, tz);
            if (t > 1) {
                fx = tx / t;
                fz = tz / t;
            }
            boolean heavy = machine != null && machine.heavy();
            double angle = swing(((long) formation.id() << 16) | i, Math.atan2(fz, fx), heavy ? SWING_PER_SECOND / 2 : SWING_PER_SECOND);
            engine(mc, shape, palette, p.x(), p.y(), p.z(), Math.cos(angle), Math.sin(angle), size, motion, eye, renderBlocks, lit, glow);
        }
    }

    /** Each crewed engine's facing (radians) and when it was last drawn, by formation id and engine index. */
    private static final java.util.Map<Long, double[]> SWINGS = new java.util.HashMap<>();
    /** How fast an engine's crew swing it round, in radians a second; the Mons Meg and trebuchet at half that. */
    private static final double SWING_PER_SECOND = Math.toRadians(45);
    /** An engine not drawn for this long is set straight at its aim when next seen. */
    private static final long SWING_FORGET_MILLIS = 2000;

    /** Engine {@code key}'s facing this frame, swung from its last toward {@code want} (radians) by at most {@code perSecond}. */
    private static double swing(long key, double want, double perSecond) {
        long now = net.minecraft.Util.getMillis();
        double[] s = SWINGS.get(key);
        if (s == null || now - s[1] > SWING_FORGET_MILLIS) {
            if (SWINGS.size() > 4096) {
                SWINGS.values().removeIf(old -> now - old[1] > SWING_FORGET_MILLIS); // formations long gone
            }
            SWINGS.put(key, new double[]{want, now});
            return want;
        }
        double step = perSecond * (now - s[1]) / 1000.0;
        double turn = Math.IEEEremainder(want - s[0], Math.PI * 2); // the short way round
        s[0] += Math.max(-step, Math.min(step, turn));
        s[1] = now;
        return s[0];
    }

    /** An engine standing still: no walk swing, amount or flags. */
    private static final float[] STILL = new float[3];

    /** One engine where it stands: {@code shape} in boxes, or (null) the real model {@link RecruitFigures#engine} last named, moving as {@code motion} ({@link RecruitFigures#tower}). */
    private static void engine(Minecraft mc, @javax.annotation.Nullable SoldierFigure.Shape shape, int[] palette, double x, double y, double z, double fx, double fz,
                               float size, float[] motion, Vec3 eye, double renderBlocks, int lit, boolean glow) {
        double dx = x - eye.x;
        double dy = y - eye.y;
        double dz = z - eye.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= handover && realEngineNear(mc, x, y, z)) {
            return; // the game draws the real one
        }
        double scale = DistantOcclusion.scale(distance, renderBlocks);
        double back = glow ? 1 + HALO_BEHIND / Math.max(distance, 1) : 1;
        if (shape == null) { // its own model is its own size
            RecruitFigures.add((float) (dx * scale * back), (float) ((glow ? dy - 0.1 : dy) * scale * back), (float) (dz * scale * back),
                    (float) scale * (glow ? HALO_GROWTH : 1), (float) fx, (float) fz, motion[0], motion[1], lit,
                    (int) motion[2] | (glow ? RecruitFigures.GLOW : 0), 0);
            return;
        }
        FigureBatches.add(shape, palette, (float) (dx * scale * back), (float) ((glow ? dy - 0.1 : dy) * scale * back), (float) (dz * scale * back),
                (float) scale * size * (glow ? HALO_GROWTH : 1), (float) fx, (float) fz, lit, glow);
    }

    /** How much of the way to its swing a drawn ship engine goes each frame, as the cannons ease (OarFigures). */
    private static final float ENGINE_EASE = 0.2F;

    /**
     * Each loaded ship engine block ({@link rafasconquest.content.ShipEngineBlock}) as its engine's own Siegeworks
     * model, in the same instanced batch as the far engines ({@link RecruitFigures#engine}), swung to its crew's lay
     * on its ship as it lies. Past {@link DistantShips#REAL_WITHIN} the far ship's copy has it, as the oars and cannons.
     * shortcut: turned about the upright only, so it stays level as its ship rolls; tilt it with the ship if that shows.
     */
    private static void shipEngines(Minecraft mc, PoseStack pose, Vec3 eye, double renderBlocks, float partialTick) {
        java.util.Map<Integer, List<rafasconquest.content.MediumCannonEntity>> byKind = new java.util.TreeMap<>();
        for (rafasconquest.content.MediumCannonEntity e : rafasconquest.content.MediumCannonEntity.CLIENT_LOADED) {
            if (!e.isRemoved() && e.getBlockState().getBlock() instanceof rafasconquest.content.ShipEngineBlock block) {
                byKind.computeIfAbsent(block.machine().ordinal(), k -> new ArrayList<>()).add(e);
            }
        }
        if (byKind.isEmpty()) {
            return;
        }
        RecruitFigures.begin();
        for (Map.Entry<Integer, List<rafasconquest.content.MediumCannonEntity>> kind : byKind.entrySet()) {
            if (!RecruitFigures.engine(kind.getKey(), false)) {
                continue; // no Siegeworks model to draw it with
            }
            for (rafasconquest.content.MediumCannonEntity e : kind.getValue()) {
                net.minecraft.core.BlockPos pos = e.getBlockPos();
                org.joml.Vector3d at = new org.joml.Vector3d(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                org.joml.Quaterniond ship = OarFigures.shipTurn(mc, pos, partialTick, at);
                double dx = at.x - eye.x;
                double dy = at.y - eye.y;
                double dz = at.z - eye.z;
                if (dx * dx + dz * dz > DistantShips.REAL_WITHIN * DistantShips.REAL_WITHIN) {
                    continue;
                }
                e.shownYaw += (e.yaw - e.shownYaw) * ENGINE_EASE;
                org.joml.Quaterniond turn = rafasconquest.content.CannonAim.carriage(ship, rafasconquest.content.CannonAim.facing(
                        e.getBlockState().getValue(rafasconquest.content.MediumCannonBlock.FACING)), e.shownYaw);
                org.joml.Vector3d ahead = turn.transform(new org.joml.Vector3d(0, 0, 1));
                double flat = Math.max(1e-6, Math.hypot(ahead.x, ahead.z));
                double scale = DistantOcclusion.scale(Math.sqrt(dx * dx + dy * dy + dz * dz), renderBlocks);
                int lit = FigureBatches.lightColour(net.minecraft.client.renderer.LevelRenderer.getLightColor(e.getLevel(), pos.above()));
                RecruitFigures.add((float) (dx * scale), (float) (dy * scale), (float) (dz * scale), (float) scale,
                        (float) (ahead.x / flat), (float) (ahead.z / flat), 0, 0, lit, 0, 0);
            }
        }
        RecruitFigures.draw(pose.last().pose(), false);
    }

    /** Whether the client has a real Siegeworks engine about this spot (a tower stands up to its height over it). */
    private static boolean realEngineNear(Minecraft mc, double x, double y, double z) {
        return mc.level != null && !mc.level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(x - 4, y - 4, z - 4, x + 4, y + 16, z + 4),
                e -> rafasconquest.battle.Machine.MOD.equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace())).isEmpty();
    }

    /**
     * Ships beyond the real ones ({@link DistantShips}): out to {@link DistantShips#SPRITE_PAST} the hull's own block
     * models, textured, turned to its heading ({@link OarFigures#hull}); past that a flat ship turned to face the camera,
     * a hull under a mast and sail ({@link FigureBatches}). Both are drawn instanced, as the soldiers are.
     */
    public static void renderShips(PoseStack pose, Camera camera, float partialTick) {
        List<DistantShips.Far> ships = shipsThisFrame;
        Vector3f left = camera.getLeftVector();
        double length = Math.hypot(left.x(), left.z());
        if (ships.isEmpty() || length < 1e-6) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        double renderBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        Vec3 eye = camera.getPosition();
        float rightX = (float) (-left.x() / length);
        float rightZ = (float) (-left.z() / length);
        int lit = FigureBatches.lightColour(LightTexture.FULL_SKY);
        FigureBatches.begin();
        for (DistantShips.Far ship : ships) {
            double dx = ship.x() - eye.x;
            double dz = ship.z() - eye.z;
            double flat = Math.hypot(dx, dz);
            double dy = ship.keelY() - eye.y; // the sea's, or an airship's height
            double distance = Math.hypot(flat, dy);
            if (ship.shownReal(flat, distance)) {
                continue; // Sable draws it
            }
            if (flat > DistantShips.MEDIUM_BAND && ship.want() != null && ship.want().battle() != null) {
                continue; // past the Medium Band a battle's ship is only numbers
            }
            float scale = (float) DistantOcclusion.scale(distance, renderBlocks);
            if (ship.real()) {
                // The real one is still drawn here, but Distant Horizons fades it to holes, and its depth hid this copy:
                // drawn 4 blocks nearer and as much smaller, it looks the same and covers it.
                scale *= (float) Math.max(0.5, (distance - REAL_SHIP_PULL) / distance);
            }
            float x = (float) dx * scale;
            float y = (float) dy * scale;
            float z = (float) dz * scale;
            boolean blocks = flat <= DistantShips.SPRITE_PAST;
            // its destroyed blocks left out (ShipDamageSeen): the same ship as the real one, holes and all
            int damaged = ship.want() != null && ship.want().battle() != null && ship.want().key() instanceof Integer k ? k : -1;
            List<ShipHulls.Part> parts = blocks ? ShipDamageSeen.standing(damaged, ship.parts()) : null; // keyed by its parts: a lane's list is rebuilt every few seconds
            org.joml.Quaterniond turn = blocks ? ship.turn() : null; // once a frame: hull, oars, guns and thrusters share it
            if (blocks) {
                OarFigures.hull(DistantShips.hullKey(parts), parts, ship, turn, x, y, z, scale, lit);
                OarFigures.far(ship, turn, parts, x, y, z, scale, lit, partialTick);
                if (ship.want() != null && ship.want().key() instanceof Integer id) {
                    FormationSnapshot shot = ArrowVolleys.aim(id);
                    // its deck guns laid at what it shoots; an airship's turrets, between shots, at its nearest foe (as the real ones are)
                    OarFigures.farGuns(ship, turn, x, y, z, scale, lit, shot != null || !ship.want().airship() ? shot : DistantShips.nearestFoe(id));
                }
            } else if (ship.body() != null || levitite(ship)) { // a Levitite airship or a fed body: its own hull side on (HullSprite)
                HullSprite sprite = HullSprite.of(ShipDamageSeen.standing(damaged, ship.sprite()), 0);
                FigureBatches.add(sprite, sprite::model, NO_PALETTE, x, y, z, scale, rightZ, -rightX, lit, 0);
            } else { // too far for its tilt or bob to show
                ShipSprite sprite = new ShipSprite(ship.size().length, ship.warship());
                FigureBatches.add(sprite, sprite::model, NO_PALETTE, x, y, z, scale, rightZ, -rightX, lit, 0);
            }
            // A Levitite airship's thrusters burn however far it is: on its blocks, or broadside to us as its sprite is
            // (Thrusters.far; only a hull with Thruster blocks has any). The client's real one has its own (Thrusters).
            if (!ship.real() && (ship.body() != null || ship.want() != null && ship.want().airship())) {
                Thrusters.far(ship.body() != null ? ship.body().id() : ship.want().key(), blocks ? parts : ship.parts(), 0, ship.x(), ship.keelY() + (blocks ? ship.lift() : 0), ship.z(),
                        blocks ? turn : new org.joml.Quaterniond().rotationY(Math.atan2(rightX, rightZ)), ship.yaw(), 1, scale);
            }
        }
        FigureBatches.draw(pose.last().pose());
    }

    /**
     * This frame's ships, worked out before its figures (drawn before the ships) so those on a deck ride the hull as it
     * is drawn now: last frame's left them a frame astern. Render thread only.
     */
    /** This frame's ships to draw ({@link DistantShips#all}), worked out once a frame: the Captain Mode cursor picks from them too. */
    static List<DistantShips.Far> shipsThisFrame = List.of();

    /** Whether a far ship is an air battle's Levitite airship (its hull iron cased, its keel levitite). */
    private static boolean levitite(DistantShips.Far ship) {
        if (ship.want() == null || !ship.want().airship()) {
            return false;
        }
        rafasconquest.battle.AirCard card = rafasconquest.battle.AirCard.byId(ship.size().id);
        return card != null && card.levitite();
    }

    /** How many blocks nearer the camera a real ship's copy is drawn, so it covers the real one's depth. */
    private static final double REAL_SHIP_PULL = 4;

    /** Ships take their colours from their blocks, not a palette. */
    private static final int[] NO_PALETTE = new int[8];

    /** A far ship's flat model, one per hull length and kind. */
    private record ShipSprite(int hull, boolean warship) {
        int[] model() {
            FigureBatches.Corners f = new FigureBatches.Corners();
            f.rect(0, 0, hull, 3, HULL);
            f.rect(0, 3, 0.6F, hull / 2F + 1, POLE);
            f.rect(0, 4.5F, hull * 0.55F, hull / 2F - 2, SAIL);
            if (warship) {
                f.rect(1.2F, hull / 2F + 2.5F, 2.4F, 1, PENNANT);
            }
            return f.model();
        }
    }

    private static void finish(Minecraft mc, BufferBuilder buffer, int drawn) {
        if (drawn == 0) {
            try (com.mojang.blaze3d.vertex.MeshData unused = buffer.build()) { // nothing to draw: let the buffer go
            }
            return;
        }
        RenderSystem.setShader(GameRenderer::getPositionColorLightmapShader);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        mc.gameRenderer.lightTexture().turnOffLightLayer();
        RenderSystem.enableCull();
    }

    static {
        FigureMotion.ground = DistantArmyRenderer::ground;
    }

    /**
     * The ground a figure stands on at ({@code x}, {@code z}): the top that blocks motion, under any leaves. Where the
     * client lacks the chunk, or only Distant Horizons' terrain is on screen, it is that terrain's ground (else a whole
     * block stood at its middle's height, sunk into any slope); NaN where neither is known.
     */
    static double ground(double x, double z, double near) {
        Minecraft mc = Minecraft.getInstance();
        int bx = net.minecraft.util.Mth.floor(x);
        int bz = net.minecraft.util.Mth.floor(z);
        if (mc == null || mc.level == null) { // no game: tests
            return Double.NaN;
        }
        if (DistantHorizonsLink.lodOnly() || !mc.level.hasChunk(bx >> 4, bz >> 4)) {
            double lod = DistantHorizonsLink.ground(bx, bz);
            if (!Double.isNaN(lod) || !mc.level.hasChunk(bx >> 4, bz >> 4)) {
                return lod;
            }
        }
        // MOTION_BLOCKING: the no-leaves map is server-only, so step down through any canopy ourselves.
        int y = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz);
        if (y <= mc.level.getMinBuildHeight()) {
            return Double.NaN; // a chunk the client holds empty (no heightmap yet): unknown, so the server's height stands
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(bx, y - 1, bz);
        for (int i = 0; i < 32 && y > mc.level.getMinBuildHeight(); i++, y--, at.setY(y - 1)) {
            net.minecraft.world.level.block.state.BlockState below = mc.level.getBlockState(at);
            if (below.blocksMotion() && !below.is(net.minecraft.tags.BlockTags.LEAVES)) {
                break;
            }
        }
        return y;
    }

    /**
     * The light a figure stands in, as the game lights a mob there: the sky and block light at its head height. Out
     * past the chunks the client has, it is open sky.
     */
    static int lightAt(Minecraft mc, double x, double y, double z) {
        BlockPos head = BlockPos.containing(x, y + 1, z);
        if (mc.level == null || !mc.level.hasChunkAt(head)) {
            return LightTexture.FULL_SKY;
        }
        // Not under the ground: a block's middle on a slope can sit below it, and solid ground has no light (black figures).
        // MOTION_BLOCKING: the no-leaves map is server-only, empty on the client, so it never lifted anything.
        int surface = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, head.getX(), head.getZ());
        int packed = LevelRenderer.getLightColor(mc.level, head.getY() < surface ? head.atY(surface) : head);
        // At or above the surface is open sky: chunks at the edge of those loaded can have no sky light yet (sky 0).
        return mc.level.dimensionType().hasSkyLight() ? packed | LightTexture.FULL_SKY : packed;
    }

    /**
     * Whether a soldier ({@code dx}, {@code dz}) from the camera stands within the game's own terrain (the render
     * distance) rather than Distant Horizons'.
     */
    static boolean onGameTerrain(double dx, double dz, double renderBlocks) {
        return dx * dx + dz * dz <= renderBlocks * renderBlocks;
    }

    /**
     * How far away the game still draws a soldier (vanilla's {@code Entity.shouldRenderAtSqrDistance}); a horse is
     * drawn further, but hands over with its rider.
     */
    private static double drawnWithin(EntityType<?> type) {
        EntityDimensions size = type.getDimensions();
        return (size.width() * 2 + size.height()) / 3 * 64 * Entity.getViewScale();
    }

    /** Takes a flat figure's rectangles: centred {@code right} blocks to its right, from {@code bottom} up {@code height}. */
    interface Rects {
        void rect(float right, float bottom, float width, float height, int rgb);
    }

    /**
     * A flat figure of {@code shape}, built of rectangles side by side so none overlaps another (a shield and a weapon in
     * front). Sizes in blocks, from the feet up. Coloured from {@code p}: its soldiers' gear ({@link FigureGear}), else
     * the army's colour.
     */
    static void flatFigure(Rects f, SoldierFigure.Shape shape, SoldierFigure.Palette p) {
        switch (shape.body()) {
            case RIDER -> {
                f.rect(0, 0, 1.2F, 0.7F, HOOVES);
                f.rect(0, 0.7F, 1.5F, 0.6F, p.horse()); // the horse, in its barding
                f.rect(0, 1.3F, 0.5F, 0.4F, p.legs());
                f.rect(0, 1.7F, 0.6F, 0.6F, p.chest());
                head(f, 2.3F, p.cap(), p.mark(), shape.leader());
                arms(f, shape, p, 0.9F);
            }
            case GENERAL -> {
                body(f, p.chest(), p.legs());
                f.rect(0, 1.45F, 0.45F, 0.25F, SKIN);
                f.rect(0, 1.7F, 0.55F, 0.3F, p.helm());
                f.rect(-0.05F, 2.0F, 0.08F, 1.3F, POLE); // the banner on the back, its pole above the helmet
                f.rect(0.33F, 2.4F, 0.5F, 0.85F, p.mark());
            }
            case BEARER -> {
                body(f, p.chest(), p.legs());
                head(f, 1.45F, p.cap(), p.mark(), false);
                f.rect(0.45F, 0.3F, 0.08F, 3.0F, POLE);
                f.rect(0.78F, 2.3F, 0.55F, 0.95F, p.mark());
            }
            case FOOT -> {
                body(f, p.chest(), p.legs());
                head(f, 1.45F, p.cap(), p.mark(), shape.leader());
                arms(f, shape, p, 0);
            }
        }
    }

    /**
     * A flat figure's shield, left, and weapon, right, {@code lift} up for a rider: beside the body, above the horse,
     * not over them, as a figure's rectangles never overlap.
     */
    private static void arms(Rects f, SoldierFigure.Shape shape, SoldierFigure.Palette p, float lift) {
        if (!shape.armed()) {
            return;
        }
        if (shape.shield()) {
            f.rect(-0.55F, lift + 0.55F, 0.45F, 0.8F, p.off());
        }
        switch (shape.weapon()) {
            case SWORD -> f.rect(0.42F, lift + 0.85F, 0.08F, 1.0F, p.main());
            case GREAT -> f.rect(0.42F, lift + 0.7F, 0.1F, 1.9F, p.main());
            case LONG -> f.rect(0.42F, lift + 0.45F, 0.06F, 2.8F, p.main());
            case BOW -> f.rect(0.42F, lift + 0.55F, 0.08F, 1.3F, p.main());
            case NONE -> {
            }
        }
    }

    private static void body(Rects f, int chest, int legs) {
        f.rect(0, 0, 0.5F, 0.75F, legs);
        f.rect(0, 0.75F, 0.6F, 0.7F, chest);
    }

    /** A face and a leather cap; a leader wears the faction banner instead, standing tall on the head. */
    private static void head(Rects f, float bottom, int cap, int mark, boolean leader) {
        f.rect(0, bottom, 0.45F, 0.3F, SKIN);
        if (leader) {
            f.rect(0, bottom + 0.3F, 0.08F, 0.25F, POLE);
            f.rect(0, bottom + 0.55F, 0.55F, 0.9F, mark);
        } else {
            f.rect(0, bottom + 0.3F, 0.5F, 0.18F, cap);
        }
    }

    private static int darker(int rgb) {
        return SoldierFigure.darker(rgb);
    }

    /**
     * Writes a figure drawn the old way, a vertex at a time: the player's sprite and the ships. Soldiers go through
     * {@link FigureBatches}. A sprite is rectangles upright and square to the camera.
     */
    private static final class Figure implements Rects {
        private final BufferBuilder buffer;
        private final Matrix4f matrix;
        private final float rightX;
        private final float rightZ;
        private float x;
        private float y;
        private float z;
        private float scale;
        private int light;
        /** One colour for everything drawn, unshaded (a glow), or -1 for the figure's own colours. */
        int tint = -1;

        Figure(BufferBuilder buffer, Matrix4f matrix, float rightX, float rightZ) {
            this.buffer = buffer;
            this.matrix = matrix;
            this.rightX = rightX;
            this.rightZ = rightZ;
        }

        /** The next figure stands at ({@code x}, {@code y}, {@code z}) from the camera, drawn {@code scale} times its size. */
        void at(float x, float y, float z, float scale, int light) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.scale = scale;
            this.light = light;
        }

        /** A rectangle centred {@code right} blocks to the figure's right, from {@code bottom} up {@code height}. */
        @Override
        public void rect(float right, float bottom, float width, float height, int rgb) {
            float shade = tint < 0 ? SIDE_SHADE : 1F;
            rgb = tint < 0 ? rgb : tint;
            float r = (rgb >> 16 & 255) / 255F * shade;
            float g = (rgb >> 8 & 255) / 255F * shade;
            float b = (rgb & 255) / 255F * shade;
            float l = (right - width / 2) * scale;
            float h = (right + width / 2) * scale;
            float lo = y + bottom * scale;
            float hi = y + (bottom + height) * scale;
            buffer.addVertex(matrix, x + rightX * l, lo, z + rightZ * l).setColor(r, g, b, 1F).setLight(light);
            buffer.addVertex(matrix, x + rightX * h, lo, z + rightZ * h).setColor(r, g, b, 1F).setLight(light);
            buffer.addVertex(matrix, x + rightX * h, hi, z + rightZ * h).setColor(r, g, b, 1F).setLight(light);
            buffer.addVertex(matrix, x + rightX * l, hi, z + rightZ * l).setColor(r, g, b, 1F).setLight(light);
        }
    }
}
