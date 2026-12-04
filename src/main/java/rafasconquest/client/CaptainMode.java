package rafasconquest.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import rafasconquest.RafasConquest;
import rafasconquest.battle.LevititeHelm;
import rafasconquest.content.HelmBlock;
import rafasconquest.net.LevititeNet;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Levitite Captain Mode (the user's, 2026-11-28), from the green Levitite Helm: the view leaves the player for a camera
 * {@link #RADIUS} blocks behind and above the ship they fly, turning as it turns, with the helm's HUD
 * ({@link LevititeScreens}). The cursor is free of the camera: every gun and turret aboard is laid on what it points at
 * (as Create: Radars lays its mounts on a monitor's pick); left-click fires the main cannons, right-click the autocannons. W/S fly ahead and
 * astern, A/D slide left and right, Q/E turn, Space/Ctrl climb and sink, Shift is the afterburner; B, G, C, F as at any
 * helm. Middle-drag swings the camera about the ship (it then stays where it was put); a middle click locks the guns on
 * the ship under the cursor (a yellow square follows it; click again to let go); the scroll wheel zooms. Esc leaves
 * the helm. The ship still leans to its flying.
 */
public final class CaptainMode extends Screen {
    /** How far the camera stands off the ship, blocks. */
    public static final double RADIUS = 500;
    /** How far it looks down on it, degrees. */
    private static final float PITCH = 25;
    /** How long (ms) after a click on a Levitite Helm the server's word that the player flies it opens this. */
    private static final long CLICK_WAIT = 3000;

    @Nullable
    private static BlockPos clicked;
    private static long clickedAt;

    private final BlockPos helm;
    private Marker camera;
    private boolean hidGui;
    private net.minecraft.client.CameraType cameraType;
    /** Closed by the server (no longer flying): no word back that the helm is let go. */
    private boolean letGo;
    /** Held: left-click (the main cannons fire) and right-click (the autocannons). */
    private boolean fireMain, fireAuto;
    /** How far the camera stands off now (the scroll wheel brings it in and out), blocks. */
    private double radius = RADIUS;
    private static final double NEAREST = 30, FARTHEST = 1500;
    /** The camera's look (degrees), and whether the player has middle-dragged it free of the bow. */
    private float camYaw, camPitch = PITCH;
    private boolean free;
    /** Degrees the camera swings per gui pixel of middle-drag. */
    private static final float DRAG_TURN = 0.4f;
    private int sentKeys = -1, sinceKeys, sinceAim;
    @Nullable
    private Vec3 sentAim;
    private boolean sentMain, sentAuto;
    /** Where the cursor points, as last read (null: nowhere yet). */
    @Nullable
    private Vec3 aim;
    /** The locked ship's motion (blocks a tick), smoothed from where it was each tick, for the guns to lead; zero unlocked. */
    private Vec3 lockMotion = Vec3.ZERO, lockWas;
    /** The laser pointer (the user's, 2026-11-29): from the ship's middle, {@link #LASER} blocks toward the aim, or the lead. */
    @Nullable
    private Vec3 laserFrom, laserTo;
    private static final double LASER = 2000;
    /** Its colour, and how thick it is drawn (screen pixels). */
    private static final int LASER_PINK = 0xE8FF5AD2;
    private static final double LASER_THICK = 1.5;
    private Object lockWasKey;

    private CaptainMode(BlockPos helm) {
        super(Component.literal("Levitite Captain Mode"));
        this.helm = helm;
    }

    /** The player used a Levitite Helm: if the server says they now fly it, this opens. */
    public static void clicked(BlockPos pos) {
        clicked = pos.immutable();
        clickedAt = net.minecraft.Util.getMillis();
    }

    public static boolean active() {
        return Minecraft.getInstance().screen instanceof CaptainMode;
    }

    /** How far off the camera stands now, blocks (the fog stands back past it); 0 when not in this. */
    static double radius() {
        return Minecraft.getInstance().screen instanceof CaptainMode mode ? mode.radius : 0;
    }

    /** The server's helm readout: opens this on a fresh click's first flying one, closes it once not flying. */
    static void helmState(LevititeNet.HelmState state) {
        Minecraft mc = Minecraft.getInstance();
        if (state.flying() && clicked != null && net.minecraft.Util.getMillis() - clickedAt < CLICK_WAIT && !active()) {
            mc.setScreen(new CaptainMode(clicked));
            clicked = null;
        } else if (!state.flying() && mc.screen instanceof CaptainMode mode) {
            mode.letGo = true;
            mc.setScreen(null);
        }
    }

    @Override
    protected void init() {
        if (camera != null) {
            return; // init runs again on every resize
        }
        hidGui = minecraft.options.hideGui;
        cameraType = minecraft.options.getCameraType();
        minecraft.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); // Shoulder Surfing aims its own camera
        minecraft.options.hideGui = true; // the hotbar and crosshair; the helm's HUD is drawn here
        camera = new Marker(EntityType.MARKER, minecraft.level);
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        ClientSubLevel ship;
        try {
            ship = Sable.HELPER.getContaining(minecraft.level, helm) instanceof ClientSubLevel s && !s.isRemoved() ? s : null;
        } catch (LinkageError e) {
            RafasConquest.LOGGER.warn("Sable's client API doesn't match; no Levitite Captain Mode", e);
            ship = null;
        }
        // Its ship destroyed (gone, or its helm shot away): out of this at once, back to the player's own eyes.
        if (ship == null || !(minecraft.level.getBlockState(helm).getBlock() instanceof HelmBlock)) {
            onClose();
            return;
        }
        var pose = ship.logicalPose();
        var box = ship.getPlot().getBoundingBox();
        Vector3d middle = pose.transformPosition(new Vector3d((box.minX() + box.maxX() + 1) / 2.0, (box.minY() + box.maxY() + 1) / 2.0,
                (box.minZ() + box.maxZ() + 1) / 2.0));
        net.minecraft.core.Direction front = HelmBlock.front(minecraft.level.getBlockState(helm));
        Vector3d bow = new Quaterniond(pose.orientation()).transform(new Vector3d(front.getStepX(), 0, front.getStepZ()));
        float bowYaw = (float) Math.toDegrees(Math.atan2(-bow.x, bow.z)); // Minecraft's: looking along the bow
        if (!free) { // behind the bow till middle-dragged: then held where the player put it
            camYaw = bowYaw;
        }
        double y = Math.toRadians(camYaw), p = Math.toRadians(camPitch);
        double cx = middle.x + Math.sin(y) * Math.cos(p) * radius, cy = middle.y + Math.sin(p) * radius,
                cz = middle.z - Math.cos(y) * Math.cos(p) * radius; // back along its look, radius off
        if (minecraft.getCameraEntity() != camera) {
            minecraft.setCameraEntity(camera);
            camera.setPos(cx, cy, cz);
        }
        camera.setOldPosAndRot();
        camera.setPos(cx, cy, cz);
        camera.setYRot(camYaw);
        camera.setXRot(camPitch);
        minecraft.player.setYRot(bowYaw); // the HUD's heading reads the player's
        keys();
        aim = aim(ship, new Vec3(middle.x, middle.y, middle.z));
        // Only a locked ship is led (the user's, 2026-11-29); one only under the cursor is laid on where it is.
        if (locked != null && locked.key().equals(lockWasKey) && lockWas != null) {
            Vec3 step = locked.at().subtract(lockWas);
            // a jump (a far ship turned real, a sprite moved on) isn't motion: 30 blocks a tick is past any ship
            lockMotion = step.lengthSqr() > 30 * 30 ? lockMotion : lockMotion.scale(0.7).add(step.scale(0.3));
        } else {
            lockMotion = Vec3.ZERO;
        }
        lockWas = locked == null ? null : locked.at();
        lockWasKey = locked == null ? null : locked.key();
        laser(new Vec3(middle.x, middle.y, middle.z));
        java.util.UUID lockId = locked != null && locked.key() instanceof java.util.UUID u ? u : NO_LOCK; // a far planned ship has no body
        if (aim != null && (sentAim == null || aim.distanceToSqr(sentAim) > 0.25 || fireMain != sentMain || fireAuto != sentAuto
                || !lockId.equals(sentLock) || ++sinceAim >= 10)) {
            LevititeNet.helmAim(aim.x, aim.y, aim.z, lockMotion, fireMain, fireAuto, lockId);
            sentLock = lockId;
            sentAim = aim;
            sentMain = fireMain;
            sentAuto = fireAuto;
            sinceAim = 0;
        }
    }

    /**
     * The laser pointer's ends: from the ship's middle toward where the cursor points; with a ship locked, toward the
     * lead the guns are laid on, where the locked ship will be when a shot gets there (its motion times the flight of
     * the guns being fired: the autocannons' while only they are, else the main cannons'). shortcut: the flight is
     * solved from the ship's middle as if it stood still; the server solves each shot from its own muzzle and motion.
     */
    private void laser(Vec3 from) {
        Vec3 to = aim;
        if (locked != null && aim != null && lockMotion.lengthSqr() > 1e-9) {
            boolean auto = fireAuto && !fireMain;
            var flight = rafasconquest.battle.Ballistics.aim(new rafasconquest.battle.Ballistics.Shell(
                            auto ? rafasconquest.bridge.AutoRounds.CAPTAIN_ROUND_SPEED : rafasconquest.bridge.AutoRounds.CAPTAIN_SHELL_SPEED,
                            auto ? rafasconquest.bridge.AutoRounds.CAPTAIN_ROUND_GRAVITY : rafasconquest.bridge.AutoRounds.CAPTAIN_SHELL_GRAVITY, 0, false),
                    new Vector3d(from.x, from.y, from.z), new Vector3d(), new Vector3d(aim.x, aim.y, aim.z),
                    new Vector3d(lockMotion.x, lockMotion.y, lockMotion.z), false);
            if (flight != null) {
                to = aim.add(lockMotion.scale(flight.ticks()));
            }
        }
        Vec3 along = to == null ? null : to.subtract(from);
        laserFrom = along == null || along.lengthSqr() < 1e-6 ? null : from;
        laserTo = laserFrom == null ? null : from.add(along.normalize().scale(LASER));
    }

    /**
     * The laser pointer, drawn in the world (from ClientEvents' distant pass, whose far plane reaches its 2000 blocks): a
     * pink ribbon turned to face the camera, as wide on screen near as far ({@link #LASER_THICK} pixels or so), hidden
     * behind hulls and ground.
     */
    static void renderLaser(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof CaptainMode mode) || mode.laserFrom == null) {
            return;
        }
        Vec3 eye = camera.getPosition();
        Vec3 a = mode.laserFrom.subtract(eye), b = mode.laserTo.subtract(eye);
        // a block of width per this many blocks off: LASER_THICK pixels at the game's field of view and window height
        double perBlock = LASER_THICK * 2 * Math.tan(Math.toRadians(mc.options.fov().get() / 2.0)) / mc.getWindow().getHeight();
        Vec3 along = b.subtract(a).normalize();
        Vec3 sideA = along.cross(a).normalize().scale(Math.max(0.05, a.length() * perBlock)),
                sideB = along.cross(b).normalize().scale(Math.max(0.05, b.length() * perBlock));
        if (!Double.isFinite(sideA.x) || !Double.isFinite(sideB.x)) {
            return; // seen end on
        }
        int argb = LASER_PINK;
        float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, bl = (argb & 255) / 255f, al = (argb >>> 24) / 255f;
        org.joml.Matrix4f m = pose.last().pose();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
        var buf = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        buf.addVertex(m, (float) (a.x - sideA.x), (float) (a.y - sideA.y), (float) (a.z - sideA.z)).setColor(r, g, bl, al);
        buf.addVertex(m, (float) (a.x + sideA.x), (float) (a.y + sideA.y), (float) (a.z + sideA.z)).setColor(r, g, bl, al);
        buf.addVertex(m, (float) (b.x + sideB.x), (float) (b.y + sideB.y), (float) (b.z + sideB.z)).setColor(r, g, bl, al);
        buf.addVertex(m, (float) (b.x - sideB.x), (float) (b.y - sideB.y), (float) (b.z - sideB.z)).setColor(r, g, bl, al);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buf.buildOrThrow());
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** The helm's keys, read from the keyboard (a screen gets no key mappings), sent on change and every second. */
    private void keys() {
        int keys = 0;
        keys |= down(minecraft.options.keyUp) ? LevititeHelm.FORWARD : 0;
        keys |= down(minecraft.options.keyDown) ? LevititeHelm.BACK : 0;
        keys |= down(minecraft.options.keyLeft) ? LevititeHelm.SLIDE_LEFT : 0;
        keys |= down(minecraft.options.keyRight) ? LevititeHelm.SLIDE_RIGHT : 0;
        keys |= down(GLFW_KEY_Q) ? LevititeHelm.LEFT : 0;
        keys |= down(GLFW_KEY_E) ? LevititeHelm.RIGHT : 0;
        keys |= down(minecraft.options.keyJump) ? LevititeHelm.UP : 0;
        keys |= down(minecraft.options.keySprint) ? LevititeHelm.DOWN : 0; // Ctrl by default
        keys |= down(minecraft.options.keyShift) ? LevititeHelm.BURNER : 0;
        keys |= LevititeHud.press(minecraft, GLFW_KEY_B, 0, LevititeHelm.SUPPRESS);
        keys |= LevititeHud.press(minecraft, GLFW_KEY_G, 1, LevititeHelm.MISSILE);
        keys |= LevititeHud.press(minecraft, GLFW_KEY_F, 2, LevititeHelm.FLARE);
        keys |= LevititeHud.press(minecraft, GLFW_KEY_C, 3, LevititeHelm.AA);
        if (keys != sentKeys || ++sinceKeys >= 20) {
            LevititeNet.helmKeys(keys);
            sentKeys = keys & ~LevititeHelm.PRESSES;
            sinceKeys = 0;
        }
    }

    private boolean down(KeyMapping key) {
        return down(key.getKey().getValue());
    }

    private boolean down(int key) {
        return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key);
    }

    /** How far (blocks) the cursor picks ships, real or drawn far off, as far as their tracers are seen. */
    private static final double PICK_REACH = 10000;
    /** Past the own ship, how far along an empty ray the guns are laid (blocks): toward the horizon the cursor points at. */
    private static final double EMPTY_SKY = 2000;
    /** A locked ship lost from sight is looked for again this near (blocks) where it was last seen: a far one turned real. */
    private static final double LOCK_REGAIN = 40;
    /** The lock's square on the screen, gui pixels across. */
    private static final int LOCK_BOX = 20;
    /** The pointer's slack on a far ship's hull box either way, gui pixels (as wide as {@link #LOCK_BOX}). */
    private static final int PICK_SLACK_PX = LOCK_BOX;

    /** How far the guns sway about a locked ship's centre of mass: this share of its hull's half-size each way. */
    private static final double SWAY = 0.6;
    /** The sway left with the cursor on the locked ship's hull, about the point it is on: near precise. */
    private static final double CURSOR_SWAY = 0.12;

    /**
     * A ship the cursor found: where to lay on (its centre of mass), which it is (a Sable body's id, or a drawn ship's
     * key), its hull's box in its own frame and the turns into and out of that frame, and the drawn ship (null: real).
     */
    private record Pick(Vec3 at, Object key, AABB hull, java.util.function.UnaryOperator<Vec3> toLocal,
                        java.util.function.UnaryOperator<Vec3> toWorld, @Nullable DistantShips.Far far) {
    }

    /** The guns' wander over a locked hull, -1 to 1 each way of its box, and where it is heading. */
    private Vec3 sway = Vec3.ZERO, swayTo = Vec3.ZERO;
    private int swayTicks;

    /**
     * Where the guns lay on locked ship {@code p} this tick: about its centre of mass, wandering {@link #SWAY} of its hull
     * each way so they don't all strike one block; with the cursor on its hull, about the point under the cursor, wandering
     * only {@link #CURSOR_SWAY}. Kept inside the hull's box.
     */
    private Vec3 swayOn(Pick p) {
        if (--swayTicks <= 0) {
            var r = java.util.concurrent.ThreadLocalRandom.current();
            swayTo = new Vec3(r.nextDouble(-1, 1), r.nextDouble(-1, 1), r.nextDouble(-1, 1));
            swayTicks = r.nextInt(8, 24);
        }
        sway = sway.lerp(swayTo, 0.15);
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        AABB box = p.hull();
        var hit = box.clip(p.toLocal().apply(eye), p.toLocal().apply(eye.add(cursorRay().scale(PICK_REACH))));
        Vec3 base = hit.orElseGet(() -> p.toLocal().apply(p.at()));
        double spread = hit.isPresent() ? CURSOR_SWAY : SWAY;
        Vec3 local = new Vec3(
                net.minecraft.util.Mth.clamp(base.x + sway.x * box.getXsize() / 2 * spread, box.minX, box.maxX),
                net.minecraft.util.Mth.clamp(base.y + sway.y * box.getYsize() / 2 * spread, box.minY, box.maxY),
                net.minecraft.util.Mth.clamp(base.z + sway.z * box.getZsize() / 2 * spread, box.minZ, box.maxZ));
        return p.toWorld().apply(local);
    }

    /** A locked ship's side, for the TARGET monitor (as {@link rafasconquest.bridge.HelmView} sends a real one's). */
    public record Side(java.util.UUID id, int length, int height, byte[] cells) {
    }

    private Side side;
    private long sideAt;

    /**
     * The locked ship's side when it is drawn far off (the server has no body to send): from its sprite's blocks, bow to
     * the right, redone every two seconds; null with no far ship locked.
     */
    @Nullable
    public static Side lockedSide() {
        if (!(Minecraft.getInstance().screen instanceof CaptainMode c) || c.locked == null || c.locked.far() == null) {
            return null;
        }
        long now = net.minecraft.Util.getMillis();
        java.util.UUID id = java.util.UUID.nameUUIDFromBytes(c.locked.key().toString().getBytes());
        if (c.side == null || !c.side.id().equals(id) || now - c.sideAt > 2000) {
            var parts = c.locked.far().parts();
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (var part : parts) {
                minY = Math.min(minY, part.y());
                maxY = Math.max(maxY, part.y());
                minZ = Math.min(minZ, part.z());
                maxZ = Math.max(maxZ, part.z());
            }
            int length = parts.isEmpty() ? 0 : Math.min(rafasconquest.battle.Silhouette.MAX_LENGTH, maxZ - minZ + 1);
            int height = parts.isEmpty() ? 0 : Math.min(rafasconquest.battle.Silhouette.MAX_HEIGHT, maxY - minY + 1);
            byte[] cells = new byte[length * height];
            for (var part : parts) {
                int along = part.z() - minZ, up = part.y() - minY; // +z is its bow: to the right
                if (along < length && up < height && !part.state().isAir()) {
                    rafasconquest.battle.Silhouette.add(cells, (height - 1 - up) * length + along, rafasconquest.bridge.HelmView.kind(part.state()));
                }
            }
            c.side = new Side(id, length, height, cells);
            c.sideAt = now;
        }
        return c.side;
    }

    /** The ship middle-clicked to lock on (null: none): the guns stay laid on it wherever the cursor goes. */
    @Nullable
    private Pick locked;
    private static final java.util.UUID NO_LOCK = new java.util.UUID(0, 0);
    private java.util.UUID sentLock = NO_LOCK;

    /** The unit ray through the cursor, from the camera. */
    private Vec3 cursorRay() {
        double mx = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth();
        double my = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
        return BattleScreen.ray(minecraft, mx, my, width, height);
    }

    /**
     * Every ship there is but the own one, each as a {@link Pick} and its box: real Sable bodies by their bounds, ships
     * drawn far off (outside the loaded chunks) by their sprite's hull box, in the sprite's own frame (yaw: its bow's turn).
     */
    private void eachShip(ClientSubLevel own, ShipSeen seen) {
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        for (DistantShips.Far f : DistantArmyRenderer.shipsThisFrame) { // the frame's own: not worked out again
            if (f.real() || f.want() == null && f.body() == null) {
                continue; // a real one is seen by its body below
            }
            if (f.want() != null && f.want().battle() != null && Math.hypot(f.x() - eye.x, f.z() - eye.z) > DistantShips.band()) {
                continue; // past the Medium Band: not drawn, so not picked
            }
            // A far ship's sprite is a sliver on screen at any real range: the pointer gets PICK_SLACK_PX of slack either
            // way, as wide as the lock's own square, so it can be pointed at without locking on first (the user's, 2026-11-30).
            double slack = PICK_SLACK_PX * 2 * Math.tan(Math.toRadians(minecraft.options.fov().get() / 2.0)) / minecraft.getWindow().getHeight()
                    * Math.hypot(f.x() - eye.x, f.z() - eye.z);
            double halfLength = f.length() / 2.0 + 2 + slack, halfWidth = (f.size() != null ? f.size().width : f.length() / 3.0) / 2 + 2 + slack;
            double keel = f.keelY(), top = keel + (f.size() != null ? f.size().deck : 8) + 6;
            double hullLength = f.length() / 2.0, hullWidth = (f.size() != null ? f.size().width : f.length() / 3.0) / 2;
            double s = Math.sin(f.yaw()), c = Math.cos(f.yaw()), x = f.x(), z = f.z();
            seen.ship(new Pick(new Vec3(x, (keel + top) / 2, z), f.want() != null ? f.want().key() : f.body().id(),
                            new AABB(-hullWidth, keel, -hullLength, hullWidth, top, hullLength),
                            w -> new Vec3((w.x - x) * c - (w.z - z) * s, w.y, (w.x - x) * s + (w.z - z) * c),
                            l -> new Vec3(x + l.x * c + l.z * s, l.y, z - l.x * s + l.z * c), f),
                    new AABB(-halfWidth, keel - 2, -halfLength, halfWidth, top, halfLength), f.yaw());
        }
        try {
            ClientSubLevelContainer container = SubLevelContainer.getContainer(minecraft.level);
            for (ClientSubLevel sub : container == null ? java.util.List.<ClientSubLevel>of() : container.getAllSubLevels()) {
                if (sub != own && !sub.isRemoved()) {
                    BoundingBox3dc b = sub.boundingBox();
                    AABB box = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
                    var plot = sub.getPlot().getBoundingBox();
                    var mass = sub.logicalPose().position(); // the pose turns about the centre of mass
                    seen.ship(new Pick(new Vec3(mass.x(), mass.y(), mass.z()), sub.getUniqueId(),
                            new AABB(plot.minX(), plot.minY(), plot.minZ(), plot.maxX() + 1, plot.maxY() + 1, plot.maxZ() + 1),
                            w -> vec(sub.logicalPose().transformPositionInverse(new Vector3d(w.x, w.y, w.z), new Vector3d())),
                            l -> vec(sub.logicalPose().transformPosition(new Vector3d(l.x, l.y, l.z), new Vector3d())), null), box, Double.NaN);
                }
            }
        } catch (LinkageError e) {
            // Sable's bodies unreadable: only the drawn ships
        }
    }

    private static Vec3 vec(Vector3d v) {
        return new Vec3(v.x, v.y, v.z);
    }

    /** A ship {@link #eachShip} found: {@code box} in the world, or (yaw a number) about its own middle's x and z, turned by yaw. */
    private interface ShipSeen {
        void ship(Pick pick, AABB box, double yaw);
    }

    /** The nearest ship the ray from {@code eye} along {@code dir} meets, or null. */
    @Nullable
    private Pick shipOnRay(ClientSubLevel own, Vec3 eye, Vec3 dir) {
        Vec3 end = eye.add(dir.scale(PICK_REACH));
        Pick[] best = {null};
        double[] nearest = {Double.MAX_VALUE};
        eachShip(own, (pick, box, yaw) -> {
            java.util.Optional<Vec3> hit;
            if (Double.isNaN(yaw)) {
                hit = box.clip(eye, end);
            } else { // into the sprite's frame: z along its bow, x across
                double s = Math.sin(yaw), c = Math.cos(yaw), x = pick.at().x, z = pick.at().z;
                double ex = eye.x - x, ez = eye.z - z, dx = end.x - x, dz = end.z - z;
                hit = box.clip(new Vec3(ex * c - ez * s, eye.y, ex * s + ez * c), new Vec3(dx * c - dz * s, end.y, dx * s + dz * c));
            }
            double d = pick.at().distanceToSqr(eye); // its middle's distance: near enough to rank by
            if (hit.isPresent() && d < nearest[0]) {
                nearest[0] = d;
                best[0] = pick;
            }
        });
        return best[0];
    }

    /** Where locked ship {@code lock} is now: by its id, else (a far one turned real, or back) the ship nearest where it was. */
    @Nullable
    private Pick follow(ClientSubLevel own, Pick lock) {
        Pick[] same = {null}, near = {null};
        double[] nearest = {LOCK_REGAIN * LOCK_REGAIN};
        eachShip(own, (pick, box, yaw) -> {
            if (pick.key().equals(lock.key())) {
                same[0] = pick;
            } else if (pick.at().distanceToSqr(lock.at()) < nearest[0]) {
                nearest[0] = pick.at().distanceToSqr(lock.at());
                near[0] = pick;
            }
        });
        return same[0] != null ? same[0] : near[0];
    }

    /**
     * What the guns lay on: a locked ship; else what the cursor points at: the nearest ship its ray meets, real or drawn
     * far off (outside the loaded chunks), at its middle; else the ground or a block (not the own ship's), Distant
     * Horizons' terrain past the loaded land; else a point far out along the ray, so the guns lay toward where it looks.
     */
    @Nullable
    private Vec3 aim(ClientSubLevel own, Vec3 middle) {
        if (locked != null) {
            locked = follow(own, locked); // lost for good: the lock is let go
            if (locked != null) {
                return swayOn(locked);
            }
        }
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        Vec3 dir = cursorRay();
        Pick ship = shipOnRay(own, eye, dir);
        if (ship != null) {
            return ship.at();
        }
        BoundingBox3dc o = own.boundingBox();
        AABB ownBox = new AABB(o.minX(), o.minY(), o.minZ(), o.maxX(), o.maxY(), o.maxZ()).inflate(2);
        var hit = minecraft.level.clip(new ClipContext(eye, eye.add(dir.scale(4000)), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, minecraft.player));
        Vec3 ground = hit.getType() == HitResult.Type.MISS ? DistantHorizonsLink.raycast(eye, dir, (int) PICK_REACH) : hit.getLocation();
        if (ground != null && !ownBox.contains(ground)) {
            return ground;
        }
        double along = middle.subtract(eye).dot(dir);
        return eye.add(dir.scale(Math.max(16, along) + EMPTY_SKY));
    }

    /** Kills: locked ships the server said were lost, while captaining. */
    private static int kills;

    /** The captain's kills so far (since the game started). */
    public static int kills() {
        return kills;
    }

    /**
     * The server says a battle ship was lost with its middle at {@code at}: if it is the locked one (its middle within
     * {@link #LOCK_REGAIN}), that is a kill: counted, "kill confirmed" in the headset, and the lock let go.
     */
    public static void shipLost(Vec3 at) {
        Wrecks.lost(at); // its far sprite breaks apart, whoever is watching
        if (Minecraft.getInstance().screen instanceof CaptainMode c && c.locked != null && c.locked.at().distanceToSqr(at) < LOCK_REGAIN * LOCK_REGAIN) {
            kills++;
            c.locked = null;
            LevititeSounds.cockpit(LevititeSounds.KILL_CONFIRMED, 1);
        }
    }

    /** A middle click (not a drag): locks on the ship under the cursor, or lets the lock go (empty sky, or the same ship). */
    private void lockClick() {
        ClientSubLevel own;
        try {
            own = Sable.HELPER.getContaining(minecraft.level, helm) instanceof ClientSubLevel s ? s : null;
        } catch (LinkageError e) {
            own = null;
        }
        if (own == null) {
            return;
        }
        Pick ship = shipOnRay(own, minecraft.gameRenderer.getMainCamera().getPosition(), cursorRay());
        locked = ship == null || locked != null && ship.key().equals(locked.key()) ? null : ship;
        if (locked != null) {
            LevititeSounds.cockpit(LevititeSounds.LOCK, 1);
            LevititeSounds.cockpit(LevititeSounds.VISUAL_CONTACT, 1);
        }
    }

    /** Esc lets go of the helm and leaves this (removed() tells the server); never the pause menu. */
    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW_KEY_ESCAPE) {
            minecraft.setScreen(null);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** How far (gui pixels) the middle button may move and still be a click (a lock), not a drag (the camera). */
    private static final double CLICK_SLOP = 4;
    /** How far the middle button has moved since it went down. */
    private double middleMoved;

    /** Middle-drag swings the camera about the ship; once swung it stays put (no realigning to the bow). */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW_MOUSE_BUTTON_MIDDLE) {
            middleMoved += Math.abs(dragX) + Math.abs(dragY);
            if (middleMoved > CLICK_SLOP) {
                free = true;
                camYaw += (float) dragX * DRAG_TURN;
                camPitch = net.minecraft.util.Mth.clamp(camPitch + (float) dragY * DRAG_TURN, -80, 89);
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    /** The scroll wheel brings the camera in toward the ship and out, a tenth of the way a notch. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        radius = net.minecraft.util.Mth.clamp(radius * Math.pow(0.9, scrollY), NEAREST, FARTHEST);
        return true;
    }

    /** Left-click fires the main cannons, right-click the autocannons, while held; a middle click locks on a ship. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW_MOUSE_BUTTON_MIDDLE) {
            middleMoved = 0;
            return true;
        }
        return fireButton(button, true) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW_MOUSE_BUTTON_MIDDLE) {
            if (middleMoved <= CLICK_SLOP) {
                lockClick();
            }
            return true;
        }
        return fireButton(button, false) || super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean fireButton(int button, boolean down) {
        if (button == GLFW_MOUSE_BUTTON_LEFT) {
            fireMain = down;
        } else if (button == GLFW_MOUSE_BUTTON_RIGHT) {
            fireAuto = down;
        } else {
            return false;
        }
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        LevititeScreens.draw(g, minecraft, LevititeHud.helm, LevititeHud.view);
        int c = fireMain || fireAuto ? LevititeScreens.RED : LevititeScreens.AMBER;
        g.renderOutline(mouseX - 7, mouseY - 7, 15, 15, c); // the gunsight: where the guns are laid
        g.fill(mouseX - 1, mouseY - 1, mouseX + 2, mouseY + 2, c);
        if (locked != null) { // the lock: a thin yellow box round the whole locked ship, following it
            double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
            AABB b = locked.hull();
            for (int i = 0; i < 8; i++) {
                double[] on = BattleScreen.project(minecraft, locked.toWorld().apply(new Vec3((i & 1) == 0 ? b.minX : b.maxX,
                        (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ)), width, height);
                if (on == null) { // a corner behind the camera: just the square on its centre
                    on = BattleScreen.project(minecraft, locked.at(), width, height);
                    x0 = y0 = Double.MAX_VALUE;
                    if (on != null) {
                        x0 = x1 = on[0];
                        y0 = y1 = on[1];
                    }
                    break;
                }
                x0 = Math.min(x0, on[0]);
                y0 = Math.min(y0, on[1]);
                x1 = Math.max(x1, on[0]);
                y1 = Math.max(y1, on[1]);
            }
            if (x0 != Double.MAX_VALUE) {
                int cx = (int) ((x0 + x1) / 2), cy = (int) ((y0 + y1) / 2);
                int bw = Math.max(LOCK_BOX, (int) (x1 - x0)), bh = Math.max(LOCK_BOX, (int) (y1 - y0));
                g.renderOutline(cx - bw / 2, cy - bh / 2, bw, bh, LevititeScreens.YELLOW);
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // the world shows through: no blur, no dimming
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (!letGo) {
            LevititeNet.helmKeys(LevititeHelm.LEAVE);
        }
        minecraft.setCameraEntity(minecraft.player);
        minecraft.options.hideGui = hidGui;
        minecraft.options.setCameraType(cameraType);
        super.removed();
    }
}
