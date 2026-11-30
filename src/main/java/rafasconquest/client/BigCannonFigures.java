package rafasconquest.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import rafasconquest.RafasConquest;
import rafasconquest.style.ShipHulls;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Every Big Cannon the client has (a Create Big Cannons cannon, assembled on its mount: a {@code pitch_contraption}
 * entity), drawn in our GPU instancing ({@link OarFigures#figure}) instead of by Create: one model from its blocks'
 * own game models, shared by all cannons of one build, placed by the cannon's own turn and pitch and its ship's pose.
 * Create's drawing of them is turned off ({@link #hidden}, and {@code ContraptionRendererMixin} for its plain renderer).
 * <p>
 * Render thread only. Touches Big Cannons and Create only by name and through their entity's own methods.
 */
public final class BigCannonFigures {
    private static final ResourceLocation CANNON = ResourceLocation.fromNamespaceAndPath("createbigcannons", "pitch_contraption");
    /** Each cannon's blocks as a hull's parts, by its contraption (made once; the same list each frame, so its model is found). */
    private static final Map<Object, List<ShipHulls.Part>> PARTS = new WeakHashMap<>();
    private static EntityType<?> type;
    private static boolean broken, flywheelCleared;

    private BigCannonFigures() {
    }

    /** Whether {@code entity} is a Big Cannon we draw ourselves, so Create must not ({@code ContraptionRendererMixin}). */
    public static boolean ours(Entity entity) {
        return !broken && cannonType() != null && entity.getType() == type;
    }

    private static EntityType<?> cannonType() {
        if (type == null && BuiltInRegistries.ENTITY_TYPE.containsKey(CANNON)) {
            type = BuiltInRegistries.ENTITY_TYPE.get(CANNON);
        }
        return type;
    }

    /** Each frame, from {@link OarFigures#render}: every loaded Big Cannon put in to be drawn. */
    static void collect(Minecraft mc, Vec3 eye, float partialTick) {
        if (broken || mc.level == null || cannonType() == null) {
            return;
        }
        try {
            clearFlywheel();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.getType() == type && e instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity cannon
                        && cannon.getContraption() != null) {
                    put(mc, cannon, eye, partialTick);
                }
            }
        } catch (LinkageError | RuntimeException e) {
            broken = true; // Create draws them again
            RafasConquest.LOGGER.warn("[figures] Big Cannons can't be drawn instanced; Create draws them", e);
        }
    }

    private static void put(Minecraft mc, com.simibubi.create.content.contraptions.AbstractContraptionEntity cannon, Vec3 eye, float partialTick) {
        List<ShipHulls.Part> parts = PARTS.computeIfAbsent(cannon.getContraption(), BigCannonFigures::parts);
        if (parts.isEmpty()) {
            return;
        }
        // The cannon's own frame, as Create draws it: its place, then its turn and pitch about its anchor.
        Vec3 at = cannon.getPosition(partialTick);
        BlockPos mount = mountOf(mc, cannon);
        if (mount != null) {
            // Its place is over its mount's middle: barrels showed off their mounts (the user, 2026-11-29), so drawn there.
            Vec3 on = new Vec3(mount.getX() + 0.5, Math.round(at.y), mount.getZ() + 0.5);
            if (TOLD.add(cannon.getId())) { // shortcut: diagnostic, take out once barrels sit right in game
                RafasConquest.LOGGER.info("[figures] cannon {} entity at {}, its mount's middle {}: {} off", cannon.getId(), at, on,
                        String.format("%.3f", at.distanceTo(on)));
            }
            at = on;
        }
        com.mojang.blaze3d.vertex.PoseStack pose = new com.mojang.blaze3d.vertex.PoseStack();
        pose.translate(at.x, at.y, at.z);
        cannon.applyLocalTransforms(pose, partialTick);
        pose.translate(0.5, 0, 0.5); // our models centre each block on its x and z; Create's start at the corner
        Matrix4f m = pose.last().pose();
        Vector3d origin = new Vector3d(m.m30(), m.m31(), m.m32());
        Matrix3f turn = new Matrix3f(m);
        // On a Sable ship: carried by the ship as it lies now.
        Quaterniond ship = OarFigures.shipTurn(mc, BlockPos.containing(at), partialTick, origin);
        if (ship != null) {
            turn = new Matrix3f().set(new Quaternionf(ship)).mul(turn);
        }
        int light = FigureBatches.lightColour(LevelRenderer.getLightColor(mc.level, BlockPos.containing(at)));
        OarFigures.figure(parts, (float) (origin.x - eye.x), (float) (origin.y - eye.y), (float) (origin.z - eye.z), turn, light);
        mount(mc, cannon, partialTick, eye, light);
    }

    static final net.minecraft.client.resources.model.ModelResourceLocation ROTATING_MOUNT = net.minecraft.client.resources.model.ModelResourceLocation
            .standalone(ResourceLocation.fromNamespaceAndPath("createbigcannons", "block/cannon_mount/rotating_mount"));
    static final net.minecraft.client.resources.model.ModelResourceLocation AXLE = net.minecraft.client.resources.model.ModelResourceLocation
            .standalone(ResourceLocation.fromNamespaceAndPath("createbigcannons", "block/cannon_carriage/carriage_axle"));
    /** Each cannon's mount block, once found (two blocks below it, or above for a hanging mount). */
    private static final Map<Entity, BlockPos> MOUNTS = new WeakHashMap<>();
    /** Cannons whose place against their mount has been logged once. */
    private static final java.util.Set<Integer> TOLD = new java.util.HashSet<>();

    /** {@code cannon}'s mount block (two below it, or above for a hanging mount); null while there is none. */
    @org.jetbrains.annotations.Nullable
    private static BlockPos mountOf(Minecraft mc, Entity cannon) {
        BlockPos at = MOUNTS.get(cannon);
        if (at == null) {
            // Looked for again each frame until found: the ship's blocks can reach the client after its cannon does.
            BlockPos anchor = cannon.blockPosition();
            for (int dy : new int[]{-2, 2, -1, 1, -3, 3}) {
                if (mc.level.getBlockEntity(anchor.offset(0, dy, 0)) instanceof rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity) {
                    at = anchor.offset(0, dy, 0);
                    MOUNTS.put(cannon, at);
                    break;
                }
            }
        }
        return at;
    }

    /**
     * The mount's turning top under {@code cannon}, as Big Cannons' own mount renderer draws it: its rotating mount turned
     * to the yaw a block over the mount, the axle turned to yaw and pitch at the cannon; carried by its ship.
     * shortcut: the mount's yaw and pitch shafts aren't drawn, and a mount with no cannon on it shows no top; draw them if missed.
     */
    private static void mount(Minecraft mc, Entity cannon, float partialTick, Vec3 eye, int light) {
        BlockPos at = mountOf(mc, cannon);
        if (at == null || !(mc.level.getBlockEntity(at) instanceof rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity m)) {
            return; // none: a cannon off its ship, or on a carriage
        }
        boolean hanging = m.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.VERTICAL_DIRECTION)
                == net.minecraft.core.Direction.UP;
        float yaw = m.getYawOffset(partialTick - 1), pitch = m.getPitchOffset(partialTick - 1); // as Big Cannons' renderer reads them
        Quaternionf top = hanging ? com.mojang.math.Axis.ZP.rotationDegrees(180).mul(com.mojang.math.Axis.YP.rotationDegrees(yaw))
                : com.mojang.math.Axis.YP.rotationDegrees(-yaw);
        Quaternionf axle = new Quaternionf(top).mul(com.mojang.math.Axis.XP.rotationDegrees(hanging ? pitch : -pitch));
        int up = hanging ? -1 : 1;
        piece(mc, at, up, top, partialTick, eye, light, ROTATING_MOUNT);
        piece(mc, at, 2 * up, axle, partialTick, eye, light, AXLE);
        BlockState shaft = shaft(m.getBlockState());
        if (shaft != null) { // through the mount block itself, still (shortcut: not spun with the crank)
            Vector3d foot = new Vector3d(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            Quaterniond ship = OarFigures.shipTurn(mc, at, partialTick, foot);
            OarFigures.figure(List.of(new ShipHulls.Part(0, 0, 0, shaft)), (float) (foot.x - eye.x), (float) (foot.y - eye.y), (float) (foot.z - eye.z),
                    ship == null ? new Matrix3f() : new Matrix3f().set(new Quaternionf(ship)), light);
        }
    }

    private static final Map<BlockState, java.util.Optional<BlockState>> SHAFTS = new java.util.HashMap<>();

    /** The Create shaft through a Big Cannons mount (its pitch drive, along the mount's turning axis); null for any other block. */
    static BlockState shaft(BlockState mount) {
        return SHAFTS.computeIfAbsent(mount, s -> {
            if (!BuiltInRegistries.BLOCK.getKey(s.getBlock()).equals(ResourceLocation.fromNamespaceAndPath("createbigcannons", "cannon_mount"))) {
                return java.util.Optional.empty(); // checked first, so Create's classes are touched only for a mount
            }
            try {
                BlockState shaft = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "shaft")).defaultBlockState();
                var axis = net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
                return s.getBlock() instanceof com.simibubi.create.content.kinetics.base.IRotate turns && shaft.hasProperty(axis)
                        ? java.util.Optional.of(shaft.setValue(axis, turns.getRotationAxis(s))) : java.util.Optional.empty();
            } catch (LinkageError e) {
                return java.util.Optional.empty();
            }
        }).orElse(null);
    }

    /** One piece of a mount: the block {@code above} the mount's, turned by {@code q} about its middle, on its ship as it lies. */
    private static void piece(Minecraft mc, BlockPos mount, int above, Quaternionf q, float partialTick, Vec3 eye, int light,
                              net.minecraft.client.resources.model.ModelResourceLocation model) {
        Vector3d middle = new Vector3d(mount.getX() + 0.5, mount.getY() + above + 0.5, mount.getZ() + 0.5);
        Quaterniond ship = OarFigures.shipTurn(mc, mount, partialTick, middle);
        Quaternionf turn = ship == null ? q : new Quaternionf(ship).mul(q);
        OarFigures.part(model, (float) (middle.x - eye.x), (float) (middle.y - eye.y), (float) (middle.z - eye.z), new Matrix3f().set(turn), light);
    }

    /** A cannon's blocks (its contraption's, by their place about its anchor) as a hull's parts. */
    private static List<ShipHulls.Part> parts(Object contraption) {
        List<ShipHulls.Part> parts = new ArrayList<>();
        for (var e : ((com.simibubi.create.content.contraptions.Contraption) contraption).getBlocks().entrySet()) {
            BlockPos p = e.getKey();
            net.minecraft.world.level.block.state.BlockState state = e.getValue().state();
            // An assembled autocannon barrel's block model is empty (Big Cannons draws it apart, to recoil): use its loose one.
            for (var prop : state.getProperties()) {
                if (prop.getName().equals("assembled") && prop instanceof net.minecraft.world.level.block.state.properties.BooleanProperty b) {
                    state = state.setValue(b, false);
                }
            }
            parts.add(new ShipHulls.Part(p.getX(), p.getY(), p.getZ(), state));
        }
        parts.sort(java.util.Comparator.comparingLong(p -> BlockPos.asLong(p.x(), p.y(), p.z()))); // one order, so like cannons share a model
        return List.copyOf(parts);
    }

    /**
     * Flywheel (Create's own instancing) draws a cannon as its "visual"; with its visualizer cleared, the game falls back
     * to Create's plain renderer, which {@code ContraptionRendererMixin} turns off for cannons. Once.
     */
    private static void clearFlywheel() {
        if (flywheelCleared) {
            return;
        }
        flywheelCleared = true;
        try {
            Class<?> registry = Class.forName("dev.engine_room.flywheel.api.visualization.VisualizerRegistry");
            Class<?> visualizer = Class.forName("dev.engine_room.flywheel.api.visualization.EntityVisualizer");
            registry.getMethod("setVisualizer", EntityType.class, visualizer).invoke(null, type, null);
            // The mount's turning top too ({@link #mount}); Big Cannons' own mount renderer stands down while Flywheel runs.
            var mountType = BuiltInRegistries.BLOCK_ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("createbigcannons", "cannon_mount"));
            if (mountType != null) {
                registry.getMethod("setVisualizer", net.minecraft.world.level.block.entity.BlockEntityType.class,
                        Class.forName("dev.engine_room.flywheel.api.visualization.BlockEntityVisualizer")).invoke(null, mountType, null);
            }
            RafasConquest.LOGGER.info("[figures] Big Cannons drawn in our instancing; Flywheel's cannon visual cleared");
        } catch (ReflectiveOperationException | LinkageError e) {
            RafasConquest.LOGGER.warn("[figures] couldn't clear Flywheel's cannon visual; cannons may show twice", e);
        }
    }
}
