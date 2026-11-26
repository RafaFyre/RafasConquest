package rafasconquest.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rafasconquest.RafasConquest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The light tracers and shells cast as they fly (HighFleet's, the user's 2026-11-26): a Veil point light on each of the
 * nearest {@link #MAX}, orange, a shell's bigger and brighter, lighting the hulls they pass. Veil's deferred layers cost
 * every frame, so they are on only while rounds fly and for {@link #IDLE_NANOS} after the last. Needs Veil (inside Sable).
 */
final class RoundLights {
    private static final ResourceLocation LAYERS = ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "round_glow");
    /** shortcut: the nearest 24 only (a guess at what Veil's lights cost); raise it if far fire looks unlit. */
    private static final int MAX = 24;
    private static final long IDLE_NANOS = 10_000_000_000L;
    private static final List<LightRenderHandle<PointLightData>> lights = new ArrayList<>();
    private static boolean on, broken;
    private static long lastSeen;
    /** {@code /pveroundlights}: off by default, until a Spark run says what they cost (the user's, 2026-11-26). */
    static boolean enabled;

    private RoundLights() {
    }

    /** Each frame: the glowing heads about us, {x y z scale} (a tracer's scale 1, a shell's bigger), in the world. */
    static void update(Vec3 eye, List<double[]> heads) {
        if (broken || !PosterFigure.available()) {
            return;
        }
        try {
            long now = System.nanoTime();
            if (!enabled) {
                heads = List.of();
                lastSeen = 0; // switched off: freed at once
            }
            if (!heads.isEmpty()) {
                lastSeen = now;
                if (!on) {
                    VeilRenderSystem.renderer().enableBuffers(LAYERS, DynamicBufferType.ALBEDO, DynamicBufferType.NORMAL,
                            DynamicBufferType.LIGHT_UV, DynamicBufferType.LIGHT_COLOR);
                    on = true;
                }
            } else if (on && now - lastSeen > IDLE_NANOS) {
                lights.forEach(LightRenderHandle::free);
                lights.clear();
                VeilRenderSystem.renderer().disableBuffers(LAYERS);
                on = false;
                return;
            }
            if (!on) {
                return;
            }
            heads.sort(Comparator.comparingDouble(h -> eye.distanceToSqr(h[0], h[1], h[2])));
            int n = Math.min(MAX, heads.size());
            while (lights.size() < n) {
                lights.add(VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData().setColor(1.0F, 0.55F, 0.2F)));
            }
            for (int i = 0; i < lights.size(); i++) {
                PointLightData light = lights.get(i).getLightData();
                if (i < n) {
                    double[] h = heads.get(i);
                    light.setPosition(h[0], h[1], h[2]).setRadius((float) (5 * h[3])).setBrightness((float) (0.9 * Math.sqrt(h[3])));
                } else {
                    light.setBrightness(0); // kept for the next rounds, dark
                }
                lights.get(i).markDirty();
            }
        } catch (LinkageError e) {
            broken = true; // Veil missing or changed: rounds still glow, they only light nothing
            RafasConquest.LOGGER.warn("[glow] Veil lights unavailable: {}", e.toString());
        }
    }
}
