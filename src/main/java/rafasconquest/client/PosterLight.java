package rafasconquest.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Vector3f;
import rafasconquest.RafasConquest;

import java.io.IOException;

/**
 * The posters' light (shaders/core/poster_light): a figure's flat colour and normals, from Veil's layers, lit by a warm
 * key, a fill in the faction's colour and a cold rim. Knows nothing of Veil, so it loads without it.
 */
final class PosterLight {
    private static ShaderInstance shader;

    private PosterLight() {
    }

    static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(RafasConquest.MOD_ID, "poster_light"), DefaultVertexFormat.POSITION), s -> shader = s);
    }

    /** Lights the figure over the whole of the bound picture. {@code key} points to the key light: x right, y up, z to the lens. */
    static void draw(int albedo, int normal, Vector3f key, Vector3f fill) {
        shader.setSampler("Albedo", albedo);
        shader.setSampler("Normal", normal);
        shader.safeGetUniform("KeyDir").set(key);
        shader.safeGetUniform("FillColour").set(fill);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        BufferBuilder quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        quad.addVertex(-1, -1, 0);
        quad.addVertex(1, -1, 0);
        quad.addVertex(1, 1, 0);
        quad.addVertex(-1, 1, 0);
        RenderSystem.setShader(() -> shader);
        BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.enableDepthTest();
    }
}
