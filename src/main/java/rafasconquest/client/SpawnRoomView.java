package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;
import rafasconquest.RafasConquest;
import rafasconquest.peerage.SpawnRoom;

/**
 * The character creator's view of the spawn room, like the Court View: the camera before the player, a narrow lens as
 * the faction posters' (pulled further back, to leave room for the creator's panels), the player standing frozen
 * facing it, lit by the room's red fires. The figure shown is a copy of the player, so the creator can dress it in
 * the picks before they are made; the player themselves is hidden while it stands in for them.
 */
@EventBusSubscriber(modid = RafasConquest.MOD_ID, value = Dist.CLIENT)
public final class SpawnRoomView {
    /** The lens, as narrow as the posters'. */
    private static final double FOV = 30;
    @Nullable
    private static Marker camera;
    @Nullable
    private static RemotePlayer figure;
    @Nullable
    private static RoomLights lights;
    private static boolean hidGui;
    private static net.minecraft.client.CameraType cameraType = net.minecraft.client.CameraType.FIRST_PERSON;

    private SpawnRoomView() {
    }

    public static boolean active() {
        return camera != null;
    }

    /** The player's stand-in, to dress; null when the room isn't shown. */
    @Nullable
    static RemotePlayer figure() {
        return figure;
    }

    /** Shows the room whose floor corner is {@code room}, once this client is in the spawn rooms with it loaded. */
    static void start(BlockPos room) {
        Minecraft mc = Minecraft.getInstance();
        if (camera != null || mc.player == null || mc.level == null || mc.level.dimension() != SpawnRoom.DIMENSION
                || !mc.level.getChunkSource().hasChunk(room.getX() >> 4, room.getZ() >> 4)) {
            return;
        }
        Vec3 stand = SpawnRoom.player(room);
        Vec3 eye = SpawnRoom.camera(room);
        Vec3 look = stand.add(0, 0.95, 0); // their middle
        camera = new Marker(EntityType.MARKER, mc.level);
        camera.setPos(eye);
        Vec3 d = look.subtract(eye);
        camera.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        camera.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))));
        camera.setOldPosAndRot();
        mc.setCameraEntity(camera);
        hidGui = mc.options.hideGui;
        cameraType = mc.options.getCameraType();
        mc.options.hideGui = true;

        figure = new RemotePlayer(mc.level, mc.player.getGameProfile());
        figure.setId(-0x5ba7); // a client-only entity, clear of the server's numbers
        figure.setPos(stand);
        figure.setYRot(0);
        figure.setYBodyRot(0);
        figure.setYHeadRot(0);
        figure.setXRot(0);
        Portraits.ownAnimation(figure); // on the ground, still, its own id: or Fresh Animations makes it bob
        mc.level.addEntity(figure);
        if (PosterFigure.available()) {
            lights = new RoomLights(SpawnRoom.fires(room));
        }
    }

    static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (camera == null) {
            return;
        }
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
        }
        mc.options.hideGui = hidGui;
        mc.options.setCameraType(cameraType);
        if (figure != null) {
            CharacterSkins.LOOKS.remove(figure.getUUID());
            if (mc.level != null) {
                mc.level.removeEntity(figure.getId(), Entity.RemovalReason.DISCARDED);
            }
        }
        if (lights != null) {
            lights.free();
        }
        camera = null;
        figure = null;
        lights = null;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (CharacterCreatorScreen.paused != null && (mc.level == null || mc.screen == null)) {
            // back to the game from the pause menu: the same creator, picks and tab (none after Save and Quit)
            if (mc.level != null) {
                mc.setScreen(CharacterCreatorScreen.paused);
            }
            CharacterCreatorScreen.paused = null;
        }
        if (camera == null) {
            return;
        }
        if (mc.level == null || camera.level() != mc.level || !(mc.screen instanceof CharacterCreatorScreen)) {
            stop();
            return;
        }
        if (mc.getCameraEntity() != camera) {
            mc.setCameraEntity(camera); // the game hands the view back to the player at times: it'd be inside the figure
        }
        if (lights != null) {
            lights.flicker(mc.level.getGameTime() / 20F);
        }
        if (figure != null) {
            figure.setYHeadRot(Mth.sin(mc.level.getGameTime() / 60F) * 8); // looking about a little
        }
    }

    /** Claims the view before each frame, in first person: third person would swing the camera 4 blocks out, into the figure. */
    @SubscribeEvent
    public static void onFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (camera == null) {
            return;
        }
        if (mc.getCameraEntity() != camera) {
            mc.setCameraEntity(camera);
        }
        if (!mc.options.getCameraType().isFirstPerson()) {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (camera != null) {
            event.setFOV(FOV);
        }
    }

    /** The player is hidden while their copy stands in for them. */
    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        if (camera != null && event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }
}
