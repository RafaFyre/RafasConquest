package rafasconquest.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import rafasconquest.RafasConquest;

import java.util.ArrayList;
import java.util.List;

/**
 * The spawn room's red firelight as Veil point lights, one on each fire, flickering. Veil's deferred layers are on only
 * while a room is shown (they cost every frame), and the lights are freed with it. Needs Veil (it comes inside Sable).
 */
final class RoomLights {
    private static final ResourceLocation LAYERS = ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "spawn_room");
    private final List<LightRenderHandle<PointLightData>> lights = new ArrayList<>();

    RoomLights(List<BlockPos> fires) {
        VeilRenderSystem.renderer().enableBuffers(LAYERS, DynamicBufferType.ALBEDO, DynamicBufferType.NORMAL,
                DynamicBufferType.LIGHT_UV, DynamicBufferType.LIGHT_COLOR);
        for (BlockPos f : fires) {
            lights.add(VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData()
                    .setPosition(f.getX() + 0.5, f.getY() + 0.6, f.getZ() + 0.5)
                    .setColor(1.0F, 0.22F, 0.07F)
                    .setRadius(11)
                    .setBrightness(1.4F)));
        }
    }

    /** Each fire flickers on its own beat. */
    void flicker(float time) {
        for (int i = 0; i < lights.size(); i++) {
            float k = (float) (Math.sin(time * 7.3 + i * 1.7) * 0.5 + Math.sin(time * 13.1 + i * 3.1) * 0.3);
            lights.get(i).getLightData().setBrightness(1.4F + 0.25F * k);
            lights.get(i).markDirty();
        }
    }

    void free() {
        lights.forEach(LightRenderHandle::free);
        lights.clear();
        VeilRenderSystem.renderer().disableBuffers(LAYERS);
    }
}
