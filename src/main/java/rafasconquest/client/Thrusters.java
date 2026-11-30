package rafasconquest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3d;
import rafasconquest.RafasConquest;
import rafasconquest.bridge.SableLink;
import rafasconquest.content.ConquestContent;
import rafasconquest.content.ThrusterBlock;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * HighFleet's thrusters on the Sable ships this client has: each {@link ThrusterBlock} found on a ship gets a gimballed
 * nozzle, a fire pillar ({@link ThrusterFlames}), lasting smoke ({@link ThrusterSmoke}), dust where its fire reaches the
 * ground, embers near the camera and a Veil light ({@link RoundLights}, under {@code /pveroundlights}). Nothing pushes:
 * each ship's motion, read from its poses, says what push it would need ({@link ThrustAim}), and the nozzles aim and
 * burn to give it. The player's own ship also shows its afterburner, heat and engine cut-out from the helm.
 * Client only; ticks and draws on the render thread.
 */
public final class Thrusters {
    /** A pillar's length (blocks) at no throttle and what full throttle adds; the afterburner adds {@link #BURN_LENGTH} more of it. */
    private static final float FLAME_MIN = 3, FLAME_SPAN = 24, BURN_LENGTH = 0.4F;
    /** A pillar's width at its mouth (blocks). */
    private static final float FLAME_WIDTH = 1.5F;
    /** The nozzle bell: its length and its radius at the mount and at the mouth (blocks). */
    private static final double BELL = 0.9, BELL_BASE = 0.3, BELL_MOUTH = 0.55;
    private static final int BELL_SIDES = 10;
    private static final ResourceLocation BELL_TEXTURE = ResourceLocation.withDefaultNamespace("textures/block/anvil.png");
    /** Nearer than these (blocks): bells drawn, embers thrown, ground dust raised, lights lit. */
    private static final double BELL_RANGE = 160, EMBER_RANGE = 64, DUST_RANGE = 256, LIGHT_RANGE = 192;
    /**
     * Smoke is made nearer than this (past a carrier's reach: far craft trail it too); past {@link #LOD_NEAR} its puffs
     * come sparser, up to {@link #FAR_SPARSER} times, at their true size.
     */
    private static final double SMOKE_RANGE = 8000, LOD_NEAR = 96, FAR_SPARSER = 3;
    /** Blocks between puffs near the camera, and the ticks a still nozzle waits between them. */
    private static final double SMOKE_STEP = 1.6;
    private static final int SMOKE_STILL_TICKS = 3;
    /** How fast (a tick) a nozzle swings to its aim and its throttle to its want: the lag that makes it look heavy. */
    private static final double SWING = 0.2, SPOOL = 0.25;
    /** How fast (a tick) a ship's read speed and acceleration settle: Sable's poses come in steps. */
    private static final double SETTLE_SPEED = 0.35, SETTLE_ACCEL = 0.15;
    /** Ships scanned for thrusters each tick at most, and how often (ticks) each is scanned again. */
    private static final int SCANS_A_TICK = 3, RESCAN = 40;

    private static final Map<UUID, Ship> SHIPS = new HashMap<>();
    private static final List<double[]> LIGHTS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static boolean broken;
    private static long tick;

    private Thrusters() {
    }

    private static final class Ship {
        ClientSubLevel sub;
        List<Nozzle> nozzles = List.of();
        BoundingBox3ic box;
        long scannedAt = Long.MIN_VALUE;
        boolean primed;
        final Vector3d last = new Vector3d(), velocity = new Vector3d(), accel = new Vector3d();
        double yaw, yawRate, yawAccel;
        /** Afterburner (0 to 1, eased) and heat (0 to 1), the player's own ship only. */
        float burn, heat;
        /** The tick its thrusters' next clip starts; where they're heard from, how loud, the last tick heard, and in the headset. */
        long nextHum, humHeard = Long.MIN_VALUE / 2;
        final Vector3d hum = new Vector3d();
        float humLoud;
        boolean humHeadset;
    }

    /**
     * The thrusters' passive sound (the user's HighFleet heavy cannon cuts, 2026-11-29), as one unbroken jet stream (the
     * user's, 2026-11-30: not a burst each second): overlapping clips, as {@link JetHum}, each faded in over its first half
     * and out over its second, the next starting halfway, so two always play and their fades sum steady. Louder as the
     * thrusters throttle up, heard within {@link #HUM_RANGE} (sounds.json's attenuation).
     */
    private static final net.minecraft.sounds.SoundEvent HUM = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
            ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "levitite.thruster"));
    /** The clips' length in ticks, as the files are (1.02 s and 1.06 s). */
    private static final int HUM_TICKS = 20;
    private static final double HUM_RANGE = 64;

    /** One clip of a ship's thruster stream: rising then falling over its length, following the ship and its throttle. */
    private static final class HumClip extends net.minecraft.client.resources.sounds.AbstractTickableSoundInstance {
        private final Ship ship;
        private final float length;
        private float age;

        HumClip(Ship ship, float pitch, float length) {
            super(HUM, net.minecraft.sounds.SoundSource.NEUTRAL, RANDOM);
            this.ship = ship;
            this.length = length;
            this.pitch = pitch;
            this.volume = 0.001F; // a sound starting at 0 is never started
            if (ship.humHeadset) { // as SimpleSoundInstance.forUI: in the captain's ears, wherever the camera is
                relative = true;
                attenuation = Attenuation.NONE;
            }
            follow();
        }

        private void follow() {
            if (!relative) {
                x = ship.hum.x;
                y = ship.hum.y;
                z = ship.hum.z;
            }
        }

        @Override
        public void tick() {
            age++;
            if (age >= length || tick - ship.humHeard > 2) { // ended, or its ship gone or out of hearing
                stop();
                return;
            }
            float u = age / length;
            volume = Math.max(0.001F, ship.humLoud * Math.min(u, 1 - u) * 2);
            follow();
        }
    }

    /** A nozzle: one thruster, or a grid of them side by side blowing the same way (the user's, 2026-11-29), burning as one. */
    private static final class Nozzle {
        /** Its middle block (a grid's: the mean of its blocks), in plot or hull blocks. */
        final double x, y, z;
        final Direction facing;
        /** How many times a lone thruster's width it burns: a grid's side (the root of its count). */
        final double size;
        /** Its exhaust's aim in the ship's frame, this tick and last (for drawing between). */
        final Vector3d aim = new Vector3d(), aimBefore = new Vector3d();
        float throttle, throttleBefore;
        final float seed;
        /** Where its smoke was last made, and ticks since. */
        final Vector3d smokedAt = new Vector3d();
        boolean smoked;
        int sinceSmoke;

        Nozzle(double x, double y, double z, Direction facing, double size) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.facing = facing;
            this.size = size;
            aim.set(facing.getStepX(), facing.getStepY(), facing.getStepZ());
            aimBefore.set(aim);
            seed = RANDOM.nextFloat() * 100;
        }

        long key() {
            return BlockPos.asLong((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)) * 7 + facing.ordinal();
        }

        /** Its mount's middle, on the face it blows from, in plot blocks. */
        Vector3d mount(Vector3d out) {
            return out.set(x + 0.5 + facing.getStepX() * 0.5, y + 0.5 + facing.getStepY() * 0.5, z + 0.5 + facing.getStepZ() * 0.5);
        }
    }

    // ---- each tick: find thrusters, read motion, aim, make smoke ----

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            SHIPS.clear();
            FAR.clear();
            ThrusterSmoke.forget();
            return;
        }
        long now = System.nanoTime();
        FAR.values().removeIf(c -> now - c.seenAt > FAR_GONE);
        if (mc.isPaused() || broken || !SableLink.available()) {
            return;
        }
        tick++;
        ThrusterSmoke.tick();
        try {
            ClientSubLevelContainer container = SubLevelContainer.getContainer(mc.level);
            if (container == null) {
                SHIPS.clear();
                return;
            }
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            double[] wind = new double[3];
            rafasconquest.client.cloth.Wind.at(mc.level, eye.x, eye.y + 64, eye.z, 1, 1, wind);
            double flat = Math.hypot(wind[0], wind[2]);
            double drift = 1.5 + 3 * (mc.level.getRainLevel(1) + mc.level.getThunderLevel(1)); // blocks/s
            ThrusterSmoke.wind(flat < 1e-6 ? 0 : wind[0] / flat * drift, flat < 1e-6 ? 0 : wind[2] / flat * drift);
            Block thruster = ConquestContent.THRUSTER.get();
            Set<UUID> seen = new HashSet<>();
            int scans = 0;
            for (ClientSubLevel sub : container.getAllSubLevels()) {
                if (sub.isRemoved()) {
                    continue;
                }
                UUID id = sub.getUniqueId();
                seen.add(id);
                Ship ship = SHIPS.computeIfAbsent(id, k -> new Ship());
                ship.sub = sub;
                BoundingBox3ic box = sub.getPlot().getBoundingBox();
                if (scans < SCANS_A_TICK && (ship.box == null || !same(ship.box, box) || tick - ship.scannedAt >= RESCAN)) {
                    scans++;
                    ship.nozzles = scan(mc.level, box, thruster, ship.nozzles);
                    ship.box = box;
                    ship.scannedAt = tick;
                }
                if (!ship.nozzles.isEmpty()) {
                    move(ship, sub.logicalPose(), id, mc.level, eye);
                }
            }
            SHIPS.keySet().retainAll(seen);
        } catch (LinkageError e) {
            broken = true;
            RafasConquest.LOGGER.warn("[thrusters] Sable's client API doesn't match; no thruster fire is drawn", e);
        }
    }

    private static boolean same(BoundingBox3ic a, BoundingBox3ic b) {
        return a.minX() == b.minX() && a.minY() == b.minY() && a.minZ() == b.minZ()
                && a.maxX() == b.maxX() && a.maxY() == b.maxY() && a.maxZ() == b.maxZ();
    }

    /**
     * The thrusters in a ship's plot box, keeping what the nozzles found before were doing. Only chunk sections whose
     * palette may hold a thruster are looked through, so a big hull with none costs next to nothing.
     */
    private static List<Nozzle> scan(ClientLevel level, BoundingBox3ic b, Block thruster, List<Nozzle> before) {
        Map<Long, Nozzle> old = new HashMap<>();
        before.forEach(n -> old.put(n.key(), n));
        List<int[]> found = new ArrayList<>();
        for (int cx = b.minX() >> 4; cx <= b.maxX() >> 4; cx++) {
            for (int cz = b.minZ() >> 4; cz <= b.maxZ() >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = b.minY() >> 4; sy <= b.maxY() >> 4; sy++) {
                    int index = level.getSectionIndexFromSectionY(sy);
                    if (index < 0 || index >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[index];
                    if (section.hasOnlyAir() || !section.maybeHas(s -> s.is(thruster))) {
                        continue;
                    }
                    for (int y = Math.max(b.minY(), sy << 4); y <= Math.min(b.maxY(), (sy << 4) + 15); y++) {
                        for (int z = Math.max(b.minZ(), cz << 4); z <= Math.min(b.maxZ(), (cz << 4) + 15); z++) {
                            for (int x = Math.max(b.minX(), cx << 4); x <= Math.min(b.maxX(), (cx << 4) + 15); x++) {
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (state.is(thruster)) {
                                    found.add(block(x, y, z, state.getValue(ThrusterBlock.FACING)));
                                }
                            }
                        }
                    }
                }
            }
        }
        List<Nozzle> out = new ArrayList<>();
        for (Nozzle n : merged(found)) {
            out.add(old.getOrDefault(n.key(), n));
        }
        return out;
    }

    /** A thruster block for {@link ThrustAim#grids}: {x y z, facing's steps, facing}. */
    private static int[] block(int x, int y, int z, Direction facing) {
        return new int[]{x, y, z, facing.getStepX(), facing.getStepY(), facing.getStepZ(), facing.ordinal()};
    }

    /** Thruster blocks as nozzles: each grid of them ({@link ThrustAim#grids}) one, at its middle, as wide as its side. */
    private static List<Nozzle> merged(List<int[]> blocks) {
        List<Nozzle> out = new ArrayList<>();
        for (int[] grid : ThrustAim.grids(blocks)) {
            double x = 0, y = 0, z = 0;
            for (int i : grid) {
                x += blocks.get(i)[0];
                y += blocks.get(i)[1];
                z += blocks.get(i)[2];
            }
            int n = grid.length;
            out.add(new Nozzle(x / n, y / n, z / n, Direction.values()[blocks.get(grid[0])[6]], Math.sqrt(n)));
        }
        return out;
    }

    /** One tick of a ship: its motion read from its pose, each nozzle's aim and throttle eased toward the push it needs, and its smoke. */
    private static void move(Ship ship, Pose3dc pose, UUID id, ClientLevel level, Vec3 eye) {
        Vector3d at = new Vector3d(pose.position());
        Vector3d bow = pose.transformNormal(new Vector3d(0, 0, 1));
        double yaw = Math.atan2(bow.x, bow.z);
        if (!ship.primed || at.distanceSquared(ship.last) > 40 * 40) { // first seen, or moved too far to be flying
            ship.primed = true;
            ship.last.set(at);
            ship.yaw = yaw;
            ship.velocity.zero();
            ship.accel.zero();
            ship.yawRate = ship.yawAccel = 0;
        }
        Vector3d speed = new Vector3d(at).sub(ship.last).mul(20);
        Vector3d before = new Vector3d(ship.velocity);
        ship.velocity.lerp(speed, SETTLE_SPEED);
        ship.accel.lerp(new Vector3d(ship.velocity).sub(before).mul(20), SETTLE_ACCEL);
        double turn = Math.IEEEremainder(yaw - ship.yaw, 2 * Math.PI) * 20;
        double rateBefore = ship.yawRate;
        ship.yawRate += (turn - ship.yawRate) * SETTLE_SPEED;
        ship.yawAccel += ((ship.yawRate - rateBefore) * 20 - ship.yawAccel) * SETTLE_ACCEL;
        ship.last.set(at);
        ship.yaw = yaw;

        // The player's own ship: the helm says its afterburner, heat and cut-out.
        var view = LevititeHud.view;
        var helm = LevititeHud.helm;
        boolean own = helm.flying() && view != null && id.equals(view.own());
        boolean cut = own && helm.cutoff() > 0;
        ship.burn += ((own && helm.burner() && !cut ? 1 : 0) - ship.burn) * 0.2F;
        ship.heat = own ? helm.heat() : 0;

        Vector3d rest = new Vector3d(), aim = new Vector3d(), push = new Vector3d(), mount = new Vector3d(), arm = new Vector3d();
        Vector3d hum = new Vector3d();
        float loud = 0;
        for (Nozzle n : ship.nozzles) {
            pose.transformNormal(rest.set(n.facing.getStepX(), n.facing.getStepY(), n.facing.getStepZ()));
            pose.transformPosition(n.mount(mount));
            arm.set(mount).sub(at);
            ThrustAim.push(ship.accel, ship.velocity, ship.yawRate, ship.yawAccel, arm, push);
            ThrustAim.forNozzle(rest, push);
            ThrustAim.aim(rest, push, aim);
            pose.transformNormalInverse(aim);
            n.aimBefore.set(n.aim);
            n.aim.lerp(aim, SWING).normalize();
            float want = (float) ThrustAim.throttle(rest, push);
            if (cut) { // engines cut out: a sputter now and then
                want = RANDOM.nextFloat() < 0.12F ? 0.35F : 0;
            } else {
                want = Math.min(1, want * (1 + 0.3F * ship.burn) + 0.15F * ship.burn);
            }
            n.throttleBefore = n.throttle;
            n.throttle += (want - n.throttle) * SPOOL;
            pose.transformNormal(aim.set(n.aim));
            Vector3d mouth = new Vector3d(aim).mul(BELL * n.size).add(mount);
            exhaust(ship.burn, 1, n, level, eye, mouth, aim);
            hum.add(mount);
            loud = Math.max(loud, n.throttle);
        }
        hum.div(ship.nozzles.size());
        // The captain's own thrusters are in his headset: the camera is 500 blocks off.
        boolean headset = own && CaptainMode.active();
        if (headset || eye.distanceToSqr(hum.x, hum.y, hum.z) < HUM_RANGE * HUM_RANGE) {
            if (headset != ship.humHeadset) {
                ship.nextHum = 0; // the other kind of stream starts now; the old clips end within their length
            }
            ship.humHeadset = headset;
            ship.humHeard = tick;
            ship.hum.set(hum);
            loud = Math.min(1, loud);
            float target = headset ? LevititeSounds.HEADSET * (0.6F + 0.4F * loud) : 0.3F + 0.7F * loud;
            ship.humLoud += (target - ship.humLoud) * 0.2F;
            if (tick >= ship.nextHum) {
                float pitch = 0.95F + RANDOM.nextFloat() * 0.1F;
                float length = HUM_TICKS / pitch; // played higher, it runs shorter
                Minecraft.getInstance().getSoundManager().play(new HumClip(ship, pitch, length));
                ship.nextHum = tick + Math.max(1, Math.round(length / 2));
            }
        }
    }

    /**
     * A nozzle's smoke, ground dust and embers this tick, its mouth at {@code mouth} blowing along unit {@code dir}, on a
     * craft drawn {@code size} times its blocks (a far sprite's is smaller).
     */
    private static void exhaust(float burn, double size, Nozzle n, ClientLevel level, Vec3 eye, Vector3d mouth, Vector3d dir) {
        double distance = Math.sqrt(eye.distanceToSqr(mouth.x, mouth.y, mouth.z));
        float throttle = n.throttle;
        if (throttle < 0.08F || distance > SMOKE_RANGE) {
            n.smoked = false;
            return;
        }
        float length = (float) (length(burn, throttle) * size * Math.sqrt(n.size)); // a grid's pillar: wider, and longer by less
        size *= n.size;
        // Smoke from the pillar's end, by the way it travels: a moving ship lays a line, a still one a column.
        // Far off, puffs come sparser (as far as FAR_SPARSER times), never bigger: grown, a far ship's smoke swamped it
        // (the user's screenshot, 2026-11-26). The smoke shader keeps each a few pixels at least.
        double lod = Math.min(FAR_SPARSER, Math.max(1, distance / LOD_NEAR));
        Vector3d source = new Vector3d(dir).mul(length * 0.75).add(mouth);
        if (!n.smoked || source.distanceSquared(n.smokedAt) > 64 * 64) {
            n.smoked = true;
            n.smokedAt.set(source);
            n.sinceSmoke = 0;
        }
        double step = SMOKE_STEP * lod;
        double moved = source.distance(n.smokedAt);
        int puffs = moved >= step ? (int) Math.min(12, moved / step) : ++n.sinceSmoke >= SMOKE_STILL_TICKS * lod ? 1 : 0;
        for (int k = 1; k <= puffs; k++) {
            Vector3d p = new Vector3d(n.smokedAt).lerp(source, k / (double) puffs);
            double push = (6 + 10 * throttle) * Math.max(0.35, size); // blown on along the exhaust, the air slowing it
            float puff = (float) size;
            ThrusterSmoke.puff(p.x, p.y, p.z, dir.x * push + RANDOM.nextGaussian(), dir.y * push + RANDOM.nextGaussian(),
                    dir.z * push + RANDOM.nextGaussian(), 14 + RANDOM.nextFloat() * 8, puff * (1.2F + throttle * 1.5F),
                    puff * (5 + throttle * 4), 0.25F, 0xB4E4E2DC);
        }
        if (puffs > 0) {
            n.smokedAt.set(source);
            n.sinceSmoke = 0;
        }
        // Dust (or spray) where the fire reaches the ground, every few ticks.
        if (distance < DUST_RANGE && throttle > 0.2F && (tick + n.seed) % 4 < 1) {
            Vec3 from = new Vec3(mouth.x, mouth.y, mouth.z);
            double reach = length * 1.4;
            Vec3 to = from.add(dir.x * reach, dir.y * reach, dir.z * reach);
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK) {
                double strength = throttle * (1 - hit.getLocation().distanceTo(from) / reach);
                boolean water = !level.getFluidState(hit.getBlockPos()).isEmpty();
                int colour = water ? 0xC8F2F4F8 : 0xD0000000 | lighten(level.getBlockState(hit.getBlockPos()).getMapColor(level, hit.getBlockPos()).col);
                Vec3 h = hit.getLocation();
                for (int k = 0; k < 1 + (int) (strength * 5); k++) {
                    double a = RANDOM.nextDouble() * Math.PI * 2, out = 6 + 10 * strength;
                    ThrusterSmoke.puff(h.x, h.y + 0.5, h.z, Math.cos(a) * out, 1 + RANDOM.nextDouble() * 2, Math.sin(a) * out,
                            6 + RANDOM.nextFloat() * 6, 1.5F, (float) (4 + 6 * strength), 0.4F, colour);
                }
            }
        }
        // Embers near the camera: vanilla's own small flames, thrown out of the mouth.
        if (distance < EMBER_RANGE && RANDOM.nextFloat() < throttle * 0.6F) {
            double along = RANDOM.nextDouble() * length * 0.4;
            level.addParticle(ParticleTypes.SMALL_FLAME, mouth.x + dir.x * along, mouth.y + dir.y * along, mouth.z + dir.z * along,
                    dir.x * 0.6 + RANDOM.nextGaussian() * 0.08, dir.y * 0.6 + RANDOM.nextGaussian() * 0.08, dir.z * 0.6 + RANDOM.nextGaussian() * 0.08);
        }
    }

    /** A ground's map colour, lifted toward dust. */
    private static int lighten(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return (r + 255) / 2 << 16 | (g + 230) / 2 << 8 | (b + 200) / 2;
    }

    private static float length(float burn, float throttle) {
        return (FLAME_MIN + FLAME_SPAN * throttle) * (1 + BURN_LENGTH * burn);
    }

    // ---- far craft: the ones we draw ourselves, out to any distance ----

    /** A far craft's thrusters, by the key its drawer names it with; its motion read from where it is drawn frame to frame. */
    private static final class FarCraft {
        List<ShipHulls.Part> parts;
        List<Nozzle> nozzles = List.of();
        final Vector3d last = new Vector3d(), velocity = new Vector3d();
        double course, turn;
        long seenAt, smokedTick = -1;
        boolean primed;
    }

    private static final Map<Object, FarCraft> FAR = new HashMap<>();
    /** A far craft unseen this long (ns) is forgotten. */
    private static final long FAR_GONE = 3_000_000_000L;

    /**
     * Craft {@code key}, drawn by {@link SkyFigures} or {@link DistantArmyRenderer} as its hull's blocks {@code parts} or
     * as a sprite: its thrusters' fire, smoke and light, as a real ship's but its motion read from where it is drawn.
     * Its frame's origin is at (x, y, z) in the world, with part height {@code bottom} there, turned to {@code frameYaw}
     * (a sprite's: broadside to the camera) and drawn {@code size} times its blocks; {@code course} is its real heading,
     * for its turns; {@code scale} the far squeeze its drawer drew it with ({@link DistantOcclusion#scale}). Its frame's
     * blocks are centred on their x and z, their bottoms at their y (as {@link OarFigures} draws them). Render thread only.
     */
    static void far(Object key, List<ShipHulls.Part> parts, double bottom, double x, double y, double z, double frameYaw,
                    double course, double size, float scale) {
        far(key, parts, bottom, x, y, z, new org.joml.Quaterniond().rotationY(frameYaw), course, size, scale);
    }

    /** As above, its frame turned by {@code frame} (a leaning hull's whole turn, not only its yaw). */
    static void far(Object key, List<ShipHulls.Part> parts, double bottom, double x, double y, double z, org.joml.Quaterniondc frame,
                    double course, double size, float scale) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || broken) {
            return;
        }
        FarCraft craft = FAR.computeIfAbsent(key, k -> new FarCraft());
        if (craft.parts != parts) { // its thrusters, read once a hull
            craft.parts = parts;
            Block thruster = ConquestContent.THRUSTER.get();
            craft.nozzles = parts.stream().filter(p -> p.state().is(thruster))
                    .map(p -> block(p.x(), p.y(), p.z(), p.state().getValue(ThrusterBlock.FACING)))
                    .collect(java.util.stream.Collectors.collectingAndThen(java.util.stream.Collectors.toList(), Thrusters::merged));
        }
        if (craft.nozzles.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        double dt = (now - craft.seenAt) / 1e9;
        Vector3d at = new Vector3d(x, y, z);
        if (!craft.primed || dt > 1 || at.distanceSquared(craft.last) > 200 * 200) {
            craft.primed = true;
            craft.velocity.zero();
            craft.turn = 0;
            dt = 0;
        } else if (dt > 1e-4) {
            double k = 1 - Math.exp(-dt * 3); // drawers ease between the server's sendings: smooth what they give
            craft.velocity.lerp(new Vector3d(at).sub(craft.last).div(dt), k);
            craft.turn += (Math.IEEEremainder(course - craft.course, 2 * Math.PI) / dt - craft.turn) * k;
        }
        craft.last.set(at);
        craft.course = course;
        craft.seenAt = now;
        double ease = 1 - Math.exp(-dt * 5);
        boolean smoke = craft.smokedTick != tick;
        craft.smokedTick = tick;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vector3d mount = new Vector3d(), rest = new Vector3d(), push = new Vector3d(), aim = new Vector3d(), arm = new Vector3d(), mouth = new Vector3d();
        org.joml.Quaterniond back = new org.joml.Quaterniond(frame).conjugate();
        for (Nozzle n : craft.nozzles) {
            double fx = n.facing.getStepX(), fy = n.facing.getStepY(), fz = n.facing.getStepZ();
            arm.set(n.x + fx * 0.5, n.y - bottom + 0.5 + fy * 0.5, n.z + fz * 0.5).mul(size).rotate(frame);
            mount.set(at).add(arm);
            rest.set(fx, fy, fz).rotate(frame);
            ThrustAim.push(new Vector3d(), craft.velocity, craft.turn, 0, arm, push);
            ThrustAim.forNozzle(rest, push);
            ThrustAim.aim(rest, push, aim);
            n.aim.lerp(aim.rotate(back), dt == 0 ? 1 : ease).normalize(); // kept in its frame, as a real one's
            n.throttle += ((float) ThrustAim.throttle(rest, push) - n.throttle) * (float) (dt == 0 ? 1 : ease);
            Vector3d dir = new Vector3d(n.aim).rotate(frame);
            mouth.set(dir).mul(BELL * size * n.size).add(mount);
            float throttle = n.throttle;
            if (smoke) {
                exhaust(0, size, n, mc.level, eye, mouth, dir);
            }
            if (throttle < 0.02F || ThrusterFlames.farFull()) {
                continue;
            }
            draw(mouth, dir, length(0, throttle) * size * Math.sqrt(n.size), size * n.size, 0, 0, n.seed, throttle, eye, scale);
        }
    }

    /**
     * A pillar and its mouth's glow, from {@code mouth} along unit {@code dir}, {@code length} long, on a craft drawn
     * {@code size} times its blocks; drawn {@code scale} toward the camera; and its light, near the camera.
     */
    private static void draw(Vector3d mouth, Vector3d dir, double length, double size, float heat, float burn, float seed,
                             float throttle, Vec3 eye, float scale) {
        double distance = Math.sqrt(eye.distanceToSqr(mouth.x, mouth.y, mouth.z));
        // Never thinner than about three pixels, so a far pillar stays seen; no wider, or far fire swamps its ship (the
        // user's screenshot, 2026-11-26: glows six times this hid whole ships).
        float far = (float) (distance * scale) * 0.004F;
        float x = (float) ((mouth.x - eye.x) * scale), y = (float) ((mouth.y - eye.y) * scale), z = (float) ((mouth.z - eye.z) * scale);
        float axis = (float) (length * scale), width = (float) (FLAME_WIDTH * size * scale);
        ThrusterFlames.pillar(x, y, z, (float) dir.x * axis, (float) dir.y * axis, (float) dir.z * axis,
                Math.max(width, far), heat, burn, seed, throttle);
        ThrusterFlames.glow(x, y, z, Math.max(width * 2.2F, far * 2), heat, burn, throttle);
        if (distance < LIGHT_RANGE && throttle > 0.15F) {
            LIGHTS.add(new double[]{mouth.x + dir.x * 3, mouth.y + dir.y * 3, mouth.z + dir.z * 3, 3 * throttle});
        }
    }

    // ---- each frame: bells, pillars, smoke, lights ----

    /**
     * The thruster lights for this frame, {x y z scale} each, for {@link RoundLights} with the shells' (FarSmoke takes
     * them): the far craft's, put in as they were drawn, and the real ones'.
     */
    static List<double[]> takeLights() {
        List<double[]> out = new ArrayList<>(LIGHTS);
        LIGHTS.clear();
        return out;
    }

    public static void render(PoseStack poseStack, Camera camera, float partialTick) {
        if (LIGHTS.size() > 4096) {
            LIGHTS.clear(); // FarSmoke hasn't taken them for a while (its shader didn't build)
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || broken) {
            return;
        }
        Vec3 eye = camera.getPosition();
        BELLS.clear();
        try {
            Vector3d mount = new Vector3d(), dir = new Vector3d(), mouth = new Vector3d();
            for (Ship ship : SHIPS.values()) {
                if (ship.nozzles.isEmpty() || ship.sub == null || ship.sub.isRemoved()) {
                    continue;
                }
                Pose3dc pose = ship.sub.renderPose(partialTick);
                for (Nozzle n : ship.nozzles) {
                    float throttle = n.throttleBefore + (n.throttle - n.throttleBefore) * partialTick;
                    pose.transformPosition(n.mount(mount));
                    pose.transformNormal(dir.set(n.aimBefore).lerp(n.aim, partialTick).normalize());
                    mouth.set(dir).mul(BELL * n.size).add(mount);
                    double distance = Math.sqrt(eye.distanceToSqr(mouth.x, mouth.y, mouth.z));
                    if (distance < BELL_RANGE) { // drawn after the distant pass (renderBells)
                        BELLS.add(new double[]{mount.x, mount.y, mount.z, dir.x, dir.y, dir.z, throttle, n.size});
                    }
                    if (throttle < 0.02F) {
                        continue;
                    }
                    draw(mouth, dir, length(ship.burn, throttle) * Math.sqrt(n.size), n.size, ship.heat, ship.burn, n.seed, throttle, eye, 1);
                }
            }
        } catch (LinkageError e) {
            broken = true;
            RafasConquest.LOGGER.warn("[thrusters] Sable's client API doesn't match; no thruster fire is drawn", e);
            return;
        }
        ThrusterSmoke.render(poseStack.last().pose(), camera, partialTick);
        ThrusterFlames.render(poseStack.last().pose(), camera);
    }

    /** This frame's nozzle bells, {mount x y z, aim x y z, throttle} each, put in by {@link #render}. */
    private static final List<double[]> BELLS = new ArrayList<>();

    /**
     * The near real ships' nozzle bells, after the distant pass, in the game's own projection and depth. Inside it they
     * showed through blocks and sprites (the user's, 2026-11-26): the game's render types draw to its own picture and
     * depth, which the distant pass's projection doesn't match. Bells are near; the game's depth is theirs.
     */
    public static void renderBells(PoseStack poseStack, Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        if (BELLS.isEmpty() || mc.level == null) {
            return;
        }
        Vec3 eye = camera.getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType outer = RenderType.entitySolid(BELL_TEXTURE);
        Vector3d mount = new Vector3d(), dir = new Vector3d();
        for (double[] b : BELLS) {
            mount.set(b[0], b[1], b[2]);
            dir.set(b[3], b[4], b[5]);
            bell(poseStack, buffers.getBuffer(outer), mc.level, eye, mount, dir, false, (float) b[6], b[7]);
            bell(poseStack, buffers.getBuffer(outer), mc.level, eye, mount, dir, true, (float) b[6], b[7]);
        }
        buffers.endBatch(outer);
        BELLS.clear();
    }

    /**
     * A nozzle's bell from its mount along unit {@code dir}: its iron outside, lit as the air about it; or its inside,
     * glowing as hot as it burns.
     */
    private static void bell(PoseStack poseStack, VertexConsumer out, ClientLevel level, Vec3 eye, Vector3d mount, Vector3d dir,
                             boolean inside, float throttle, double size) {
        Vector3d a = Math.abs(dir.y) < 0.9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0);
        Vector3d u = new Vector3d(dir).cross(a).normalize();
        Vector3d v = new Vector3d(dir).cross(u); // u × v = dir: sides wind anticlockwise seen from outside
        int light = inside ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(level, BlockPos.containing(mount.x, mount.y, mount.z));
        int r = 255, g = inside ? (int) (90 + 120 * throttle) : 255, b = inside ? (int) (40 + 60 * throttle) : 255;
        PoseStack.Pose pose = poseStack.last();
        float bx = (float) (mount.x - eye.x), by = (float) (mount.y - eye.y), bz = (float) (mount.z - eye.z);
        float mx = bx + (float) (dir.x * BELL * size), my = by + (float) (dir.y * BELL * size), mz = bz + (float) (dir.z * BELL * size);
        for (int s = 0; s < BELL_SIDES; s++) {
            double a0 = s * 2 * Math.PI / BELL_SIDES, a1 = (s + 1) * 2 * Math.PI / BELL_SIDES;
            float c0x = (float) (u.x * Math.cos(a0) + v.x * Math.sin(a0)), c0y = (float) (u.y * Math.cos(a0) + v.y * Math.sin(a0)),
                    c0z = (float) (u.z * Math.cos(a0) + v.z * Math.sin(a0));
            float c1x = (float) (u.x * Math.cos(a1) + v.x * Math.sin(a1)), c1y = (float) (u.y * Math.cos(a1) + v.y * Math.sin(a1)),
                    c1z = (float) (u.z * Math.cos(a1) + v.z * Math.sin(a1));
            float base = (float) (BELL_BASE * size), rim = (float) (BELL_MOUTH * size), u0 = s / (float) BELL_SIDES, u1 = (s + 1) / (float) BELL_SIDES;
            float[][] quad = {
                    {bx + c0x * base, by + c0y * base, bz + c0z * base, u0, 1, c0x, c0y, c0z},
                    {bx + c1x * base, by + c1y * base, bz + c1z * base, u1, 1, c1x, c1y, c1z},
                    {mx + c1x * rim, my + c1y * rim, mz + c1z * rim, u1, 0, c1x, c1y, c1z},
                    {mx + c0x * rim, my + c0y * rim, mz + c0z * rim, u0, 0, c0x, c0y, c0z}};
            for (int k = 0; k < 4; k++) {
                float[] q = quad[inside ? 3 - k : k];
                float sign = inside ? -1 : 1;
                out.addVertex(pose, q[0], q[1], q[2]).setColor(r, g, b, 255).setUv(q[3], q[4]).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose, q[5] * sign, q[6] * sign, q[7] * sign);
            }
        }
    }
}
