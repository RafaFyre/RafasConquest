package rafasconquest.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.net.ConquestNetwork;

/**
 * Hold Court's entrance: the holder strides in from the doors and up the rug to the throne while the hall bows (the
 * server's side, {@link rafasconquest.peerage.Court#seat}). The Court View's camera waits over the doors until they
 * pass beneath it, then swoops slowly down behind them and follows them to the throne; it watches them sit, then fades
 * into their own eyes. Until they sit, the hall is silent but for their footsteps ({@link PlaceMusicClient}).
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class CourtEntrance {
    /** Ticks the swoop from over the doors to behind the holder takes. */
    private static final int SWOOP = 90;
    /** The follow shot: this far behind the holder and this high over their feet. */
    private static final double BEHIND = 3.5;
    private static final double ABOVE = 2.2;
    /** Close enough to the throne to sit. */
    private static final double THERE = 1.6;
    /** Ticks the seated holder is watched before the fade into their eyes, and how far into the fade (ms) it is black. */
    private static final int WATCH = 40;
    private static final long BLACK = 700;
    /** The walk gives up and sits them after this many ticks (stuck on someone). */
    private static final int GIVE_UP = 1200;

    @Nullable
    private static Marker camera;
    private static Vec3 view = Vec3.ZERO;
    private static Vec3 throne = Vec3.ZERO;
    private static boolean walking;
    private static int ticks;
    /** Tick the holder passed under the camera (-1: not yet), and when they were seen seated. */
    private static int passed = -1;
    private static int seatedAt = -1;
    private static long fadeAt = -1;
    private static boolean hidGui;

    private CourtEntrance() {
    }

    /** Whether the holder is walking in, the hall hushed. */
    public static boolean hushed() {
        return camera != null && seatedAt < 0;
    }

    /** Whether the entrance's camera is on (walking in, or watching them sit). */
    public static boolean active() {
        return camera != null;
    }

    public static void start(BlockPos throneAt, Vec3 viewAt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        throne = Vec3.atBottomCenterOf(throneAt);
        view = viewAt;
        camera = new Marker(EntityType.MARKER, mc.level);
        aim(view, throne.add(0, 1, 0), true);
        mc.setCameraEntity(camera);
        hidGui = mc.options.hideGui;
        mc.options.hideGui = true;
        walking = true;
        ticks = 0;
        passed = -1;
        seatedAt = -1;
        fadeAt = -1;
        lastFeet = null;
        walked = 0;
    }

    private static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (camera != null && mc.player != null) {
            mc.setCameraEntity(mc.player);
            mc.options.hideGui = hidGui;
        }
        camera = null;
        walking = false;
    }

    /** Puts the camera at {@code at} looking at {@code look}; {@code snap}: no easing from where it was. */
    private static void aim(Vec3 at, Vec3 look, boolean snap) {
        Vec3 d = look.subtract(at);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        if (!snap) {
            camera.setOldPosAndRot(); // the game eases the camera from last tick's place over the frames between
            yaw = camera.getYRot() + Mth.wrapDegrees(yaw - camera.getYRot()); // no spin across ±180
        }
        camera.setPos(at);
        camera.setYRot(yaw);
        camera.setXRot(pitch);
        if (snap) {
            camera.setOldPosAndRot();
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (camera == null) {
            return;
        }
        if (mc.player == null || mc.level == null || camera.level() != mc.level) {
            stop();
            return;
        }
        ticks++;
        Vec3 feet = mc.player.position();
        footstep(mc, feet);
        Vec3 head = feet.add(0, 1.5, 0);
        if (walking && (feet.subtract(throne).horizontalDistance() < THERE || ticks > GIVE_UP)) {
            walking = false;
            ConquestNetwork.courtSeated();
        }
        if (seatedAt < 0 && mc.player.isPassenger()) {
            seatedAt = ticks;
        }
        if (passed < 0 && feet.z < view.z - 1) {
            passed = ticks;
        }
        // Behind the holder as they face the throne: where the follow shot stands. Once they stop, it stops too.
        Vec3 toThrone = new Vec3(throne.x - feet.x, 0, throne.z - feet.z);
        Vec3 dir = toThrone.lengthSqr() < 1e-4 ? new Vec3(0, 0, -1) : toThrone.normalize();
        Vec3 follow = walking ? feet.subtract(dir.scale(BEHIND)).add(0, ABOVE, 0) : camera.position();
        if (passed < 0) {
            aim(view, throne.add(0, 1, 0), false);
        } else if (walking || seatedAt < 0 || ticks - seatedAt < WATCH) {
            double t = Math.min(1, (ticks - passed) / (double) SWOOP);
            double s = t * t * (3 - 2 * t); // eased in and out: slow, then sweeping, then settling
            Vec3 at = view.lerp(follow, s);
            Vec3 look = throne.add(0, 1, 0).lerp(head, s);
            aim(at, look, false);
            bob(mc, dir, s);
        }
        if (seatedAt >= 0 && ticks - seatedAt >= WATCH && fadeAt < 0) {
            CourtFade.start();
            fadeAt = Util.getMillis();
        }
        if (fadeAt >= 0 && Util.getMillis() - fadeAt >= BLACK) {
            stop(); // in the black: into their own eyes
        }
    }

    /** How much of the game's own view bobbing the follow shot takes: a slight bounce with each step. */
    private static final double BOB = 0.6;

    /**
     * The camera bounces with the holder's steps as the game bobs their own view ({@code GameRenderer.bobView}): down
     * at each footfall, swaying side to side, nodding; {@code share} of it, growing as the camera comes down behind them.
     * Gone with the view-bobbing option, as the game's is.
     */
    private static void bob(Minecraft mc, Vec3 dir, double share) {
        if (!mc.options.bobView().get()) {
            return;
        }
        double walk = mc.player.walkDist * Math.PI;
        double amount = mc.player.bob * BOB * share;
        double side = Math.sin(walk) * amount * 0.5;
        double down = Math.abs(Math.cos(walk) * amount);
        // Right of the way they walk: (-dir.z, dir.x).
        camera.setPos(camera.getX() - dir.z * side, camera.getY() - down, camera.getZ() + dir.x * side);
        camera.setXRot(camera.getXRot() + (float) (Math.abs(Math.cos(walk - 0.2) * amount) * 5));
    }

    /** The walk's pace, of a full walk: slower, stately. */
    private static final float PACE = 0.8F;
    /** Blocks walked between footfalls: a measured stride. */
    private static final double STRIDE = 1.6;
    @Nullable
    private static Vec3 lastFeet;
    private static double walked;

    /**
     * The holder's footfalls, boots on the stone under the rug, heard at full strength wherever the camera is: the
     * game's own are heard from the player's place, too far from the camera over the doors and soft on carpet.
     */
    private static void footstep(Minecraft mc, Vec3 feet) {
        if (lastFeet != null && !mc.player.isPassenger()) {
            walked += Math.hypot(feet.x - lastFeet.x, feet.z - lastFeet.z);
        }
        lastFeet = feet;
        if (walked < STRIDE) {
            return;
        }
        walked -= STRIDE;
        BlockPos under = BlockPos.containing(feet).below();
        net.minecraft.world.level.block.SoundType sound = mc.level.getBlockState(under).getSoundType(mc.level, under, mc.player);
        mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(sound.getStepSound().getLocation(),
                net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, sound.getPitch() * (0.95F + mc.level.random.nextFloat() * 0.1F),
                net.minecraft.util.RandomSource.create(), false, 0, net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,
                0, 0, 0, true));
    }

    /** The walk: straight up the rug at a stride, whatever keys are held. */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (camera == null || event.getEntity() != mc.player) {
            return;
        }
        var in = event.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.shiftKeyDown = false;
        in.jumping = false;
        mc.player.setSprinting(false);
        if (!walking) {
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-(throne.x - mc.player.getX()), throne.z - mc.player.getZ()));
        mc.player.setYRot(yaw);
        mc.player.setYHeadRot(yaw);
        mc.player.setXRot(0);
        in.forwardImpulse = PACE;
        in.up = true;
        in.jumping = mc.player.horizontalCollision; // up the dais' step should it not step itself
    }
}
