package rafasconquest.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import rafasconquest.battle.BattlePlan;
import rafasconquest.battle.DistantDepth;
import rafasconquest.battle.FormationSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Shots in flight from shooters the client sees only as figures: each second the server says which formation shot at
 * which, how many shots, and by what arm ({@link rafasconquest.net.ConquestNetwork.Volleys}). Each shot leaves a figure
 * of the shooters at a moment within the second, flies over and comes down somewhere in the target formation: arrows
 * and bolts as thin streaks, musket balls as faint fast streaks, rockets with a burning tail, cannonballs and stones as
 * dark round shapes. Guns, cannons and hwachas leave smoke where they fire. All are drawn never smaller on screen than a
 * set share of their distance, so they can be seen from far off; like the figures, those beyond what the camera sees
 * are pulled in ({@link DistantDepth}). Client thread only.
 */
public final class ArrowVolleys {
    /** At most this many shots of one volley are drawn; a big volley is still a cloud of them. */
    private static final int MAX_PER_VOLLEY = 24;
    /** At most this many shots in the air, and smoke puffs hanging, at once. */
    private static final int MAX_IN_FLIGHT = 3000;
    private static final int MAX_PUFFS = 2500;
    /** Of a musket volley, only this many shots make smoke: a line's smoke is one bank anyway. */
    private static final int MAX_PUFFS_PER_VOLLEY = 8;
    /** Of an engine volley, only this many shots are heard: the rest would drown in them. */
    private static final int MAX_SOUNDS_PER_VOLLEY = 4;
    private static final double MIN_FLIGHT = 0.6;
    /** The smallest a round shot is drawn (radius, blocks per block away), and a smoke puff. */
    private static final double MIN_BALL_PER_BLOCK = 0.004;
    private static final double MIN_PUFF_PER_BLOCK = 0.008;
    /** A muzzle flash shows this long, plus this much more for each block of its radius, in seconds. */
    private static final double FLASH = 0.08;
    private static final double FLASH_PER_BLOCK = 0.05;
    /** The smallest a flash is drawn: this share of its distance for each block of its radius. */
    private static final double MIN_FLASH_PER_BLOCK = 0.003;
    private static final int SHAFT = 0x8B6B4A;
    private static final int FLETCHING = 0xE8E8E8;
    private static final int HEAD = 0x9A9A9A;
    private static final int LEAD = 0xC8C8C0;
    private static final int IRON = 0x2A2A2A;
    private static final int STONE = 0x7A766E;
    private static final int FIRE = 0xFFA030;
    private static final int SMOKE = 0xD8D8D4;
    private static final int FLASH_COLOUR = 0xFFB040;
    private static final int FLASH_CORE = 0xFFF8E0;
    /** A thrown stone's dust trail: how many quads, over how many seconds of its flight, and its colour. */
    private static final int TRAIL_STEPS = 4;
    private static final double TRAIL_SECONDS = 0.6;
    private static final int TRAIL = 0xB8B0A0;

    /**
     * How a kind of shot flies and looks: its speed over the ground (blocks a second), arc (rise over its middle as a
     * share of the distance, and at most), streak length and width share (0: a round shot of {@code ball} radius), how
     * long it is drawn at the least for its distance; how many are drawn for each shot fired, and the smoke where it is
     * fired (puff radius 0: none; how many puffs, how long they hang) and the radius of its muzzle flash (0: none).
     */
    private enum Kind {
        ARROW(30, 0.18, 25, 0.8, 0.015, 0.08, 0, 1, 0, 0, 0, 0),
        SHOT(160, 0.01, 2, 0.5, 0.01, 0.06, 0, 1, 0.6, 1, 3, 0.5),
        BOLT(50, 0.08, 10, 2.0, 0.03, 0.06, 0, 1, 0, 0, 0, 0),
        /** A hwacha fires a hundred-odd fire arrows at once. */
        ROCKET(40, 0.15, 20, 1.0, 0.02, 0.1, 0, 16, 2.5, 3, 6, 0.8),
        BALL(90, 0.04, 8, 0, 0, 0, 0.3, 1, 3, 3, 7, 1.5),
        /** The Mons Meg's blast: a flash several blocks across. */
        BIG_BALL(70, 0.06, 12, 0, 0, 0, 0.7, 1, 5, 4, 9, 5),
        /** A far airship's Big Cannon shell: drawn as Big Cannons' solid shot, its smoke Big Cannons' plume ({@link CbcEffects}). */
        SHELL(108, 0.02, 4, 0, 0, 0, 0, 1, 0, 0, 0, 0), // 120 until the user's 10% slower, 2026-12-02 (FieldBattle.SHELL_SPEED follows it)
        ROCK(25, 0.3, 40, 0, 0, 0, 0.6, 1, 0, 0, 0, 0),
        BIG_ROCK(22, 0.35, 50, 0, 0, 0, 1.0, 1, 0, 0, 0, 0);

        final double speed, arc, maxRise, length, minLength, width, ball;
        final int perShot;
        final double smoke;
        final int puffs;
        final double smokeSeconds;
        final double flash;

        Kind(double speed, double arc, double maxRise, double length, double minLength, double width, double ball, int perShot,
             double smoke, int puffs, double smokeSeconds, double flash) {
            this.speed = speed;
            this.arc = arc;
            this.maxRise = maxRise;
            this.length = length;
            this.minLength = minLength;
            this.width = width;
            this.ball = ball;
            this.perShot = perShot;
            this.smoke = smoke;
            this.puffs = puffs;
            this.smokeSeconds = smokeSeconds;
            this.flash = flash;
        }

        /** What a card looses: its engine's projectile (by name), shot for a musket card, else arrows. */
        static Kind of(int arm) {
            BattlePlan.Arm a = BattlePlan.Arm.get(arm);
            if (a == null) {
                return ARROW;
            }
            if (a.ship() != null && rafasconquest.battle.AirCard.byId(a.ship().id) != null) { // an airship's guns are Big Cannons
                return CbcEffects.present() ? SHELL : BALL;
            }
            rafasconquest.battle.Machine m = a.machine();
            if (m != null) {
                try {
                    return valueOf(m.projectile().toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    return ARROW;
                }
            }
            return a.missile() == BattlePlan.Arm.Missile.SHOT ? SHOT : ARROW;
        }
    }

    /** A shot: of what kind, from where, to where, how high its arc rises, when it is loosed and how long it flies. */
    private record Arrow(Kind kind, Vec3 from, Vec3 to, double rise, long start, double seconds) {
    }

    /** Smoke where a shot was fired, or its muzzle flash: where, from when, for how long, how big at the start. */
    private record Puff(double x, double y, double z, long start, double seconds, double size, boolean flash) {
    }

    private static final List<Arrow> ARROWS = new ArrayList<>();
    private static final List<Puff> PUFFS = new ArrayList<>();
    /** Far airship guns yet to fire: Big Cannons' plume is made at each one's muzzle as its time comes. */
    private static final List<Arrow> PLUMES = new ArrayList<>();
    /** Each shooting formation's last target: its formation id and when it was last shot at. */
    private static final java.util.Map<Integer, long[]> AIMS = new java.util.HashMap<>();
    /** A formation that hasn't shot in this long has stopped aiming. */
    private static final long AIM_MILLIS = 6000;
    private static final Random RANDOM = new Random();

    private ArrowVolleys() {
    }

    public static void receive(int[] from, int[] to, int[] shots, int[] arms) {
        long now = Util.getMillis();
        for (int v = 0; v < from.length; v++) {
            FormationSnapshot archers = DistantArmies.at(from[v]);
            FormationSnapshot target = DistantArmies.at(to[v]);
            if (archers == null || target == null || archers.alive() <= 0) {
                continue;
            }
            AIMS.put(from[v], new long[]{to[v], now});
            int arm = v < arms.length ? arms[v] : -1;
            // An airship's broadside comes tagged with its gun (a Medium Cannon in the numbers): told by its hull instead.
            rafasconquest.core.SeaLanes.Size hull = archers.afloat() && archers.ship() != null ? archers.ship().gunship() : null;
            Kind kind = hull != null && rafasconquest.battle.AirCard.byId(hull.id) != null ? (CbcEffects.present() ? Kind.SHELL : Kind.BALL)
                    : Kind.of(arm);
            BattleSounds.Shot sound = kind == Kind.SHELL ? BattleSounds.BIG_CANNON
                    : BattlePlan.Arm.get(arm) == null ? null : BattleSounds.shot(BattlePlan.Arm.get(arm));
            List<Vec3> guns = archers.afloat() ? guns(archers, target) : List.of();
            List<FormationSnapshot.Sprite> figures = !guns.isEmpty() ? List.of() : archers.afloat() ? rail(archers, target) : archers.layout();
            if (guns.isEmpty() && figures.isEmpty()) {
                continue;
            }
            int fired = Math.min(shots[v], MAX_PER_VOLLEY);
            for (int i = 0; i < fired; i++) {
                Vec3 start;
                if (!guns.isEmpty()) {
                    start = guns.get(RANDOM.nextInt(guns.size())); // a gunship's broadside leaves from its guns
                } else {
                    FormationSnapshot.Sprite s = figures.get(RANDOM.nextInt(figures.size()));
                    start = new Vec3(s.x(), s.y() + 1.4, s.z());
                }
                // a recorded shot starts now; the shot leaves as its release comes
                long when = now + RANDOM.nextInt(1000) + (sound == null ? 0 : sound.releaseMillis());
                if (sound != null && i < MAX_SOUNDS_PER_VOLLEY) {
                    BattleSounds.queue(sound, start, when - sound.releaseMillis());
                }
                Vec3 aim = null;
                for (int k = 0; k < kind.perShot && ARROWS.size() < MAX_IN_FLIGHT; k++) {
                    double right = (RANDOM.nextDouble() * 2 - 1) * Math.max(1, target.halfWidth());
                    double back = (RANDOM.nextDouble() * 2 - 1) * Math.max(1, target.halfDepth());
                    Vec3 end = new Vec3(target.x() - target.facingZ() * right - target.facingX() * back, target.y() + 0.5,
                            target.z() + target.facingX() * right - target.facingZ() * back);
                    double distance = Math.hypot(end.x - start.x, end.z - start.z);
                    ARROWS.add(new Arrow(kind, start, end, Math.min(kind.maxRise, distance * kind.arc),
                            when + (kind.perShot > 1 ? RANDOM.nextInt(400) : 0), MIN_FLIGHT + distance / kind.speed));
                    aim = end;
                }
                if (kind.smoke > 0 && aim != null && i < MAX_PUFFS_PER_VOLLEY) {
                    smoke(kind, start, aim, when);
                }
                if (kind == Kind.SHELL && aim != null && i < MAX_PUFFS_PER_VOLLEY && PLUMES.size() < MAX_PUFFS) {
                    PLUMES.add(new Arrow(kind, start, aim, 0, when, 0)); // Big Cannons' plume as it fires
                }
            }
        }
    }

    /**
     * A real Medium Cannon's ball (CannonShots), fired from (x, y, z) at (vx, vy, vz) blocks a tick: its flight is
     * followed here, through this client's own blocks and ships, to where it first strikes, and drawn as a parabola
     * (it flies one: no drag), with the gun's flash, smoke and report.
     */
    public static void cannonShot(double x, double y, double z, double vx, double vy, double vz, int machine) {
        rafasconquest.battle.Machine card = rafasconquest.battle.Machine.get(machine);
        if (card == null) {
            card = rafasconquest.battle.Machine.MEDIUM_CANNON;
        }
        Kind kind;
        try {
            kind = Kind.valueOf(card.projectile().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            kind = Kind.BALL;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || ARROWS.size() >= MAX_IN_FLIGHT) {
            return;
        }
        Vec3 start = new Vec3(x, y, z);
        Vec3 at = start;
        int ticks = 0;
        while (ticks < 200) {
            Vec3 next = at.add(vx, vy - rafasconquest.content.CannonAim.GRAVITY * ticks, vz);
            ticks++;
            if (!mc.level.isLoaded(BlockPos.containing(next))) {
                break;
            }
            if (ticks > 1 && mc.level.clip(new net.minecraft.world.level.ClipContext(at, next, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty())).getType()
                    != net.minecraft.world.phys.HitResult.Type.MISS) {
                break;
            }
            at = next;
        }
        Vec3 end = new Vec3(x + vx * ticks, y + vy * ticks - rafasconquest.content.CannonAim.GRAVITY * ticks * (ticks - 1) / 2.0, z + vz * ticks);
        long now = Util.getMillis();
        double g = rafasconquest.content.CannonAim.GRAVITY;
        ARROWS.add(new Arrow(kind, start, end, g * ticks * ticks / 8, now, ticks / 20.0));
        smoke(kind, start, start.add(vx, 0, vz), now);
        BattleSounds.Shot sound = BattleSounds.shot(BattlePlan.Arm.of(card));
        if (sound != null) {
            BattleSounds.queue(sound, start, now - sound.releaseMillis());
        }
    }

    /**
     * A gunship's muzzles on its side facing {@code target}: each gun beside a post that works one, a block and a half
     * outboard of the post, at a barrel's height; none for any other ship.
     */
    private static List<Vec3> guns(FormationSnapshot ship, FormationSnapshot target) {
        rafasconquest.core.SeaLanes.Size hull = ship.ship() == null ? null : ship.ship().gunship();
        if (hull == null) {
            return List.of();
        }
        // The hull's right (seen from astern) is its -x: a gun at -x fires to the ship's right.
        int side = (target.x() - ship.x()) * -ship.facingZ() + (target.z() - ship.z()) * ship.facingX() >= 0 ? -1 : 1;
        List<Vec3> out = new ArrayList<>();
        for (rafasconquest.core.SeaLanes.Size.Post p : hull.posts) {
            if (!p.gun().isEmpty() && Integer.signum(p.x()) == side) {
                double[] at = ship.onHull(hull, p.x() + side * 1.5, p.y(), p.z());
                out.add(new Vec3(at[0], at[1] + 1, at[2]));
            }
        }
        return out;
    }

    /**
     * A ship's figures on its side facing {@code target}, who shoot over that rail; all of them if none stand there.
     */
    private static List<FormationSnapshot.Sprite> rail(FormationSnapshot ship, FormationSnapshot target) {
        List<FormationSnapshot.Sprite> figures = ship.layout();
        double toward = (target.x() - ship.x()) * -ship.facingZ() + (target.z() - ship.z()) * ship.facingX();
        List<FormationSnapshot.Sprite> rail = figures.stream()
                .filter(s -> ((s.x() - ship.x()) * -ship.facingZ() + (s.z() - ship.z()) * ship.facingX()) * toward > 0).toList();
        return rail.isEmpty() ? figures : rail;
    }

    /** The flash and smoke of one shot: a flash at the muzzle, then puffs from it a little way toward the target. */
    private static void smoke(Kind kind, Vec3 start, Vec3 aim, long when) {
        double dx = aim.x - start.x;
        double dz = aim.z - start.z;
        double d = Math.max(1e-3, Math.hypot(dx, dz));
        double flashSeconds = FLASH + FLASH_PER_BLOCK * kind.flash;
        if (kind.flash > 0 && PUFFS.size() < MAX_PUFFS) {
            PUFFS.add(new Puff(start.x + dx / d * kind.flash * 0.5, start.y, start.z + dz / d * kind.flash * 0.5,
                    when, flashSeconds, kind.flash, true));
        }
        when += (long) (flashSeconds * 500); // the smoke billows out as the flash dies
        for (int p = 0; p < kind.puffs && PUFFS.size() < MAX_PUFFS; p++) {
            double out = p * kind.smoke * 0.8;
            PUFFS.add(new Puff(start.x + dx / d * out + (RANDOM.nextDouble() - 0.5) * kind.smoke,
                    start.y - 0.4 + RANDOM.nextDouble() * kind.smoke * 0.5,
                    start.z + dz / d * out + (RANDOM.nextDouble() - 0.5) * kind.smoke,
                    when, kind.smokeSeconds * (0.8 + RANDOM.nextDouble() * 0.4), kind.smoke * (1 - 0.15 * p), false));
        }
    }

    /** The formation that {@code shooter} is shooting at, where it is drawn now; null if it hasn't shot lately. */
    @javax.annotation.Nullable
    public static FormationSnapshot aim(int shooter) {
        long[] aim = AIMS.get(shooter);
        return aim == null || Util.getMillis() - aim[1] > AIM_MILLIS ? null : DistantArmies.at((int) aim[0]);
    }

    public static void clear() {
        ARROWS.clear();
        PUFFS.clear();
        PLUMES.clear();
        AIMS.clear();
    }

    /**
     * Each frame, from {@link OarFigures#render}: every far airship shell in flight put in to be drawn, Big Cannons' solid
     * shot nose along its flight, in our instancing.
     */
    static void shells(Minecraft mc, Vec3 eye) {
        long now = Util.getMillis();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Arrow a : ARROWS) {
            double u = (now - a.start()) / 1000.0 / a.seconds();
            if (a.kind() != Kind.SHELL || u < 0 || u > 1) {
                continue;
            }
            Vec3 from = a.from(), to = a.to();
            if ((1 - u) * Math.hypot(to.x - from.x, to.z - from.z) < rafasconquest.battle.FieldRules.SHELL_HANDOFF
                    && eye.distanceTo(to) < rafasconquest.battle.FieldRules.SHELL_SEEN) {
                continue; // near us: the server fires a real shell from here on (RecruitsBattle.realShells)
            }
            double x = from.x + (to.x - from.x) * u;
            double y = from.y + (to.y - from.y) * u + 4 * a.rise() * u * (1 - u);
            double z = from.z + (to.z - from.z) * u;
            org.joml.Vector3f along = new org.joml.Vector3f((float) (to.x - from.x), (float) (to.y - from.y + 4 * a.rise() * (1 - 2 * u)),
                    (float) (to.z - from.z));
            if (along.lengthSquared() < 1e-9) {
                continue;
            }
            org.joml.Matrix3f turn = new org.joml.Matrix3f().rotation(new org.joml.Quaternionf().rotationTo(0, 1, 0, along.x, along.y, along.z));
            OarFigures.figure(CbcEffects.shell(), (float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), turn,
                    FigureBatches.lightColour(lightAt(mc, pos.set(x, y, z))));
            double perTick = 1 / (a.seconds() * 20); // along is per whole flight: a tick's share of it
            FarSmoke.glowShell(x, y, z, along.x * perTick, along.y * perTick, along.z * perTick); // burning, as real shells do
            long[] last = TRAILED.computeIfAbsent(a, k -> new long[1]);
            if (now - last[0] >= 50) { // a puff a tick's worth, however fast the frames
                last[0] = now;
                FarSmoke.trail(x, y, z);
            }
        }
    }

    /** When each far shell last left a trail puff (ms). */
    private static final java.util.Map<Arrow, long[]> TRAILED = new java.util.WeakHashMap<>();

    /**
     * Draws every shot in flight, and the smoke, that the camera can see. Worked in plain numbers, not vectors:
     * thousands of shots a frame would otherwise make tens of thousands of objects to throw away.
     */
    public static void render(PoseStack pose, Camera camera, net.minecraft.client.renderer.culling.Frustum frustum) {
        long now = Util.getMillis();
        Vec3 eye = camera.getPosition();
        ARROWS.removeIf(a -> {
            if ((now - a.start()) / 1000.0 / a.seconds() <= 1) {
                return false;
            }
            // A far shell bursts where it lands; near us the real shell fired in its place does (RecruitsBattle.realShells).
            if (a.kind() == Kind.SHELL && eye.distanceTo(a.to()) >= rafasconquest.battle.FieldRules.SHELL_SEEN) {
                FarSmoke.blast(a.to().x, a.to().y, a.to().z, 2, 0);
            }
            TRAILED.remove(a);
            return true; // landed
        });
        PUFFS.removeIf(p -> (now - p.start()) / 1000.0 > p.seconds()); // gone
        PLUMES.removeIf(p -> { // fired now: Big Cannons' plume, blowing toward its mark
            if (now < p.start()) {
                return false;
            }
            Vec3 d = p.to().subtract(p.from()).normalize();
            FarSmoke.muzzleHere(p.from().x, p.from().y, p.from().z, d.x, d.y, d.z, true); // Big Cannons' plume look, on the GPU (Puffs)
            return true;
        });
        if (ARROWS.isEmpty() && PUFFS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        double renderBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        Matrix4f matrix = pose.last().pose();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
        int drawn = 0;
        for (Arrow a : ARROWS) {
            double u = (now - a.start()) / 1000.0 / a.seconds();
            if (u < 0) {
                continue; // not loosed yet
            }
            Kind kind = a.kind();
            if (kind == Kind.SHELL) {
                continue; // a solid model, drawn instanced ({@link #shells})
            }
            Vec3 from = a.from();
            Vec3 to = a.to();
            // Where it is along its flight, from the camera, and which way it flies there.
            double x = from.x + (to.x - from.x) * u;
            double y = from.y + (to.y - from.y) * u + 4 * a.rise() * u * (1 - u);
            double z = from.z + (to.z - from.z) * u;
            double hx = x - eye.x;
            double hy = y - eye.y;
            double hz = z - eye.z;
            double distance = Math.sqrt(hx * hx + hy * hy + hz * hz);
            if (distance < 1e-3) {
                continue;
            }
            double scale = DistantDepth.drawDistance(distance, renderBlocks) / distance;
            double px = hx * scale;
            double py = hy * scale;
            double pz = hz * scale;
            if (kind.ball > 0) {
                double r = Math.max(kind.ball, distance * MIN_BALL_PER_BLOCK) * scale;
                if (visible(frustum, eye, px, py, pz, r)) {
                    disc(buffer, matrix, left, up, px, py, pz, r, kind == Kind.ROCK || kind == Kind.BIG_ROCK ? STONE : IRON, 1, 1,
                            lightAt(mc, pos.set(x, y, z)));
                    drawn++;
                }
                continue;
            }
            double ax = to.x - from.x;
            double ay = to.y - from.y + 4 * a.rise() * (1 - 2 * u);
            double az = to.z - from.z;
            double alongLength = Math.sqrt(ax * ax + ay * ay + az * az);
            if (alongLength < 1e-9) {
                continue;
            }
            ax /= alongLength;
            ay /= alongLength;
            az /= alongLength;
            double sx = ay * hz - az * hy; // square to its flight and to the line of sight
            double sy = az * hx - ax * hz;
            double sz = ax * hy - ay * hx;
            double sideLength = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sideLength < 1e-3) {
                continue; // flying straight at the camera
            }
            double length = Math.max(kind.length, distance * kind.minLength) * scale;
            if (!visible(frustum, eye, px, py, pz, length)) {
                continue;
            }
            double w = length * kind.width / 2 / sideLength;
            int light = lightAt(mc, pos.set(x, y, z));
            float[] head = {(float) px, (float) py, (float) pz};
            float[] back = {(float) (-ax * length), (float) (-ay * length), (float) (-az * length)};
            float[] side = {(float) (sx * w), (float) (sy * w), (float) (sz * w)};
            switch (kind) {
                case SHOT -> streak(buffer, matrix, head, back, 0, 1, side, 1, LEAD, light);
                case ROCKET -> {
                    streak(buffer, matrix, head, back, 0, 0.6F, side, 1, SHAFT, light);
                    streak(buffer, matrix, head, back, 0.6F, 1, side, 2.2F, FIRE, LightTexture.FULL_BRIGHT);
                }
                default -> {
                    streak(buffer, matrix, head, back, 0, 0.1F, side, 1, HEAD, light);
                    streak(buffer, matrix, head, back, 0.1F, 0.75F, side, 1, SHAFT, light);
                    streak(buffer, matrix, head, back, 0.75F, 1, side, 1.6F, FLETCHING, light);
                }
            }
            drawn++;
        }
        RenderSystem.setShader(GameRenderer::getPositionColorLightmapShader);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        draw(buffer, drawn);

        // The smoke, see-through, after the solid shots: a flash as it is fired, then soft discs that swell, rise and fade.
        BufferBuilder smoke = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_LIGHTMAP);
        int puffs = 0;
        for (Arrow a : ARROWS) { // a thrown stone's dust trail: a few fading quads along its own arc, nothing stored
            double u = (now - a.start()) / 1000.0 / a.seconds();
            if (u > 0 && (a.kind() == Kind.ROCK || a.kind() == Kind.BIG_ROCK)) {
                puffs += trail(smoke, matrix, a, u, eye, renderBlocks);
            }
        }
        for (Puff p : PUFFS) {
            double age = (now - p.start()) / 1000.0;
            if (age < 0) {
                continue;
            }
            double u = age / p.seconds();
            double y = p.flash() ? p.y() : p.y() + age * 0.4;
            double hx = p.x() - eye.x;
            double hy = y - eye.y;
            double hz = p.z() - eye.z;
            double distance = Math.sqrt(hx * hx + hy * hy + hz * hz);
            if (distance < 1e-3) {
                continue;
            }
            double scale = DistantDepth.drawDistance(distance, renderBlocks) / distance;
            double r = p.flash() ? Math.max(p.size(), distance * MIN_FLASH_PER_BLOCK * p.size()) * (0.6 + 0.4 * u) * scale
                    : Math.max(p.size() * (0.5 + 1.1 * Math.sqrt(u)), distance * MIN_PUFF_PER_BLOCK) * scale;
            double px = hx * scale;
            double py = hy * scale;
            double pz = hz * scale;
            if (!visible(frustum, eye, px, py, pz, r)) {
                continue;
            }
            if (p.flash()) { // an orange blast round a white-hot core, bright whatever the light
                float alpha = (float) (1 - u * u);
                disc(smoke, matrix, left, up, px, py, pz, r, FLASH_COLOUR, alpha, 0, LightTexture.FULL_BRIGHT);
                disc(smoke, matrix, left, up, px, py, pz, r * 0.45, FLASH_CORE, alpha, 0.3F, LightTexture.FULL_BRIGHT);
                puffs += 2;
                continue;
            }
            float alpha = (float) (0.55 * Math.pow(1 - u, 1.5));
            disc(smoke, matrix, left, up, px, py, pz, r, SMOKE, alpha, 0, lightAt(mc, pos.set(p.x(), y, p.z())));
            puffs++;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        draw(smoke, puffs);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        mc.gameRenderer.lightTexture().turnOffLightLayer();
        RenderSystem.enableCull();
    }

    /**
     * The trail behind stone {@code a}, {@code u} of the way along its flight: {@link #TRAIL_STEPS} quads back along
     * its arc over the last {@link #TRAIL_SECONDS}, narrowing and fading from the stone's own width. Returns quads drawn.
     */
    private static int trail(BufferBuilder buffer, Matrix4f matrix, Arrow a, double u, Vec3 eye, double renderBlocks) {
        double du = TRAIL_SECONDS / a.seconds();
        double lx = 0, ly = 0, lz = 0, lw = 0;
        float la = 0;
        int drawn = 0;
        for (int k = 0; k <= TRAIL_STEPS; k++) {
            double uk = Math.max(0, u - du * k / TRAIL_STEPS);
            double hx = a.from().x + (a.to().x - a.from().x) * uk - eye.x;
            double hy = a.from().y + (a.to().y - a.from().y) * uk + 4 * a.rise() * uk * (1 - uk) - eye.y;
            double hz = a.from().z + (a.to().z - a.from().z) * uk - eye.z;
            double distance = Math.sqrt(hx * hx + hy * hy + hz * hz);
            if (distance < 1e-3) {
                return drawn;
            }
            double scale = DistantDepth.drawDistance(distance, renderBlocks) / distance;
            double fade = 1 - k / (double) TRAIL_STEPS;
            double px = hx * scale, py = hy * scale, pz = hz * scale;
            double w = Math.max(a.kind().ball, distance * MIN_BALL_PER_BLOCK) * scale * fade;
            float alpha = (float) (0.45 * fade);
            if (k > 0) {
                double dx = px - lx, dy = py - ly, dz = pz - lz;
                double sx = dy * pz - dz * py, sy = dz * px - dx * pz, sz = dx * py - dy * px; // square to it and the sight line
                double s = Math.sqrt(sx * sx + sy * sy + sz * sz);
                if (s > 1e-9) {
                    sx /= s;
                    sy /= s;
                    sz /= s;
                    float r = (TRAIL >> 16 & 255) / 255F, g = (TRAIL >> 8 & 255) / 255F, b = (TRAIL & 255) / 255F;
                    int light = LightTexture.FULL_SKY;
                    buffer.addVertex(matrix, (float) (lx + sx * lw), (float) (ly + sy * lw), (float) (lz + sz * lw)).setColor(r, g, b, la).setLight(light);
                    buffer.addVertex(matrix, (float) (px + sx * w), (float) (py + sy * w), (float) (pz + sz * w)).setColor(r, g, b, alpha).setLight(light);
                    buffer.addVertex(matrix, (float) (px - sx * w), (float) (py - sy * w), (float) (pz - sz * w)).setColor(r, g, b, alpha).setLight(light);
                    buffer.addVertex(matrix, (float) (lx + sx * lw), (float) (ly + sy * lw), (float) (lz + sz * lw)).setColor(r, g, b, la).setLight(light);
                    buffer.addVertex(matrix, (float) (px - sx * w), (float) (py - sy * w), (float) (pz - sz * w)).setColor(r, g, b, alpha).setLight(light);
                    buffer.addVertex(matrix, (float) (lx - sx * lw), (float) (ly - sy * lw), (float) (lz - sz * lw)).setColor(r, g, b, la).setLight(light);
                    drawn++;
                }
            }
            lx = px;
            ly = py;
            lz = pz;
            lw = w;
            la = alpha;
        }
        return drawn;
    }

    private static void draw(BufferBuilder buffer, int drawn) {
        if (drawn == 0) {
            try (com.mojang.blaze3d.vertex.MeshData unused = buffer.build()) { // nothing to draw: let the buffer go
            }
            return;
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static boolean visible(net.minecraft.client.renderer.culling.Frustum frustum, Vec3 eye, double px, double py, double pz, double r) {
        return frustum.isVisible(new net.minecraft.world.phys.AABB(eye.x + px - r, eye.y + py - r, eye.z + pz - r,
                eye.x + px + r, eye.y + py + r, eye.z + pz + r));
    }

    /**
     * A disc facing the camera at (px, py, pz) from it, of radius {@code r}: {@code alpha} at its middle, {@code rim}
     * times that at its edge (1: a solid round shot; 0: a soft puff).
     */
    private static void disc(BufferBuilder buffer, Matrix4f matrix, Vector3f left, Vector3f up, double px, double py, double pz,
                             double r, int rgb, float alpha, float rim, int light) {
        float red = (rgb >> 16 & 255) / 255F;
        float green = (rgb >> 8 & 255) / 255F;
        float blue = (rgb & 255) / 255F;
        int sides = 8;
        for (int i = 0; i < sides; i++) {
            double a0 = Math.PI * 2 * i / sides;
            double a1 = Math.PI * 2 * (i + 1) / sides;
            buffer.addVertex(matrix, (float) px, (float) py, (float) pz).setColor(red, green, blue, alpha).setLight(light);
            rimVertex(buffer, matrix, left, up, px, py, pz, r, a0).setColor(red, green, blue, alpha * rim).setLight(light);
            rimVertex(buffer, matrix, left, up, px, py, pz, r, a1).setColor(red, green, blue, alpha * rim).setLight(light);
        }
    }

    private static com.mojang.blaze3d.vertex.VertexConsumer rimVertex(BufferBuilder buffer, Matrix4f matrix, Vector3f left, Vector3f up,
                                                                       double px, double py, double pz, double r, double angle) {
        double c = Math.cos(angle) * r;
        double s = Math.sin(angle) * r;
        return buffer.addVertex(matrix, (float) (px + left.x() * c + up.x() * s), (float) (py + left.y() * c + up.y() * s),
                (float) (pz + left.z() * c + up.z() * s));
    }

    /**
     * The part of a streak from {@code a} to {@code b} of the way along {@code back} from its head, {@code side}
     * (times {@code widen}) to each side: two triangles.
     */
    private static void streak(BufferBuilder buffer, Matrix4f matrix, float[] head, float[] back, float a, float b, float[] side,
                               float widen, int rgb, int light) {
        float r = (rgb >> 16 & 255) / 255F;
        float g = (rgb >> 8 & 255) / 255F;
        float bl = (rgb & 255) / 255F;
        float px = head[0] + back[0] * a, py = head[1] + back[1] * a, pz = head[2] + back[2] * a;
        float qx = head[0] + back[0] * b, qy = head[1] + back[1] * b, qz = head[2] + back[2] * b;
        float wx = side[0] * widen, wy = side[1] * widen, wz = side[2] * widen;
        buffer.addVertex(matrix, px + wx, py + wy, pz + wz).setColor(r, g, bl, 1F).setLight(light);
        buffer.addVertex(matrix, qx + wx, qy + wy, qz + wz).setColor(r, g, bl, 1F).setLight(light);
        buffer.addVertex(matrix, qx - wx, qy - wy, qz - wz).setColor(r, g, bl, 1F).setLight(light);
        buffer.addVertex(matrix, px + wx, py + wy, pz + wz).setColor(r, g, bl, 1F).setLight(light);
        buffer.addVertex(matrix, qx - wx, qy - wy, qz - wz).setColor(r, g, bl, 1F).setLight(light);
        buffer.addVertex(matrix, px - wx, py - wy, pz - wz).setColor(r, g, bl, 1F).setLight(light);
    }

    /** The light where the shot flies, as for the figures; out past the chunks the client has, open sky. */
    private static int lightAt(Minecraft mc, BlockPos pos) {
        if (mc.level == null || !mc.level.hasChunkAt(pos)) {
            return LightTexture.FULL_SKY;
        }
        return LevelRenderer.getLightColor(mc.level, pos);
    }
}
