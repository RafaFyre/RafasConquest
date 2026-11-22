package rafasconquest.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.dynamicbuffer.DynamicBufferType;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * A figure for a poster: drawn into a picture of its own at the poster's real pixel size through a 30° lens, with Veil's
 * albedo and normal layers on, then lit from them by {@link PosterLight}. Making one turns Veil's layers on, and its vanilla
 * shaders take a few frames to recompile, so a screen keeps one while it is open and {@link #free()}s it when it closes.
 * Needs Veil (it comes inside Sable): make one only when {@link #available()}.
 */
final class PosterFigure {
    private static int made;
    /** Veil keeps layers on by name: each figure its own, so freeing one leaves another's on. */
    private final ResourceLocation layers = ResourceLocation.fromNamespaceAndPath("rafasconquest", "posters_" + made++);
    private AdvancedFbo picture;
    private AdvancedFbo lit;
    /** Veil's active buffers when the picture was built: its layers sit in this order after the colour. */
    private int builtFor = -1;
    private int w;
    private int h;

    PosterFigure() {
        VeilRenderSystem.renderer().enableBuffers(layers, DynamicBufferType.ALBEDO, DynamicBufferType.NORMAL);
    }

    /** A fill light in colour {@code rgb}'s hue, at a fill's strength. */
    static Vector3f fill(int rgb) {
        Vector3f fill = new Vector3f(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF);
        return fill.mul(0.55F / Math.max(1, Math.max(fill.x, Math.max(fill.y, fill.z))));
    }

    static boolean available() {
        return net.neoforged.fml.ModList.get().isLoaded("veil");
    }

    void free() {
        VeilRenderSystem.renderer().disableBuffers(layers);
        freePictures();
    }

    private void freePictures() {
        if (picture != null) {
            picture.free();
            picture = null;
        }
        if (lit != null) {
            lit.free();
            lit = null;
        }
    }

    /** The slot of one of Veil's layers in the picture (0 is the colour), or -1 when it is off. */
    private int slot(DynamicBufferType type) {
        return (builtFor & type.getMask()) == 0 ? -1 : 1 + Integer.bitCount(builtFor & (type.getMask() - 1));
    }

    /** The unlit picture, as the game alone would light it; -1 before the first {@link #draw}. */
    int colour() {
        return picture == null ? -1 : picture.getColorTextureAttachment(0).getId();
    }

    /** Veil's normal layer, or -1 while it is off. */
    int normal() {
        return picture == null || slot(DynamicBufferType.NORMAL) < 0 ? -1 : picture.getColorTextureAttachment(slot(DynamicBufferType.NORMAL)).getId();
    }

    /**
     * Draws {@code e}, turned as it stands, into a {@code w}×{@code h}-pixel picture: the lens {@code distance} blocks in front,
     * aimed {@code lookY} above its feet and tilted up a little. Then lights it, {@code key} pointing to the key light (x right,
     * y up, z to the lens). Returns the texture to show: lit, or unlit while Veil's layers are not on yet.
     */
    int draw(GuiGraphics g, LivingEntity e, int w, int h, float lookY, float distance, Vector3f key, Vector3f fill) {
        return draw(g, java.util.List.of(new Placed(e, 0, 0, 0)), w, h, lookY, distance, key, fill);
    }

    /** A figure standing at ({@code x}, {@code y}, {@code z}) blocks from the first's feet, as the lens sees it (z toward the lens). */
    record Placed(LivingEntity e, float x, float y, float z) {
    }

    /** As above, for several figures in one picture. */
    int draw(GuiGraphics g, java.util.List<Placed> figures, int w, int h, float lookY, float distance, Vector3f key, Vector3f fill) {
        return draw(g, w, h, () -> {
            RenderSystem.backupProjectionMatrix();
            RenderSystem.setProjectionMatrix(new Matrix4f().perspective((float) Math.toRadians(30), w / (float) h, 0.05F, 50F),
                    VertexSorting.DISTANCE_TO_ORIGIN);
            Matrix4fStack view = RenderSystem.getModelViewStack();
            view.pushMatrix();
            view.identity();
            RenderSystem.applyModelViewMatrix();

            PoseStack pose = new PoseStack();
            pose.mulPose(Axis.XP.rotationDegrees(-8)); // the lens tilted up
            pose.translate(0, -lookY, -distance);
            FogRenderer.setupNoFog();
            Lighting.setupForEntityInInventory();
            RenderSystem.enableDepthTest();
            Minecraft mc = Minecraft.getInstance();
            EntityRenderDispatcher entities = mc.getEntityRenderDispatcher();
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            entities.setRenderShadow(false);
            for (Placed p : figures) {
                float tick = Portraits.animate(p.e());
                RenderSystem.runAsFancy(() -> entities.render(p.e(), p.x(), p.y(), p.z(), 0, tick, pose, buffers, LightTexture.FULL_BRIGHT));
            }
            buffers.endBatch();
            entities.setRenderShadow(true);

            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            Lighting.setupFor3DItems();
        }, key, fill);
    }

    /** Draws {@code scene} (in whatever projection it sets, else the one in place) into a {@code w}×{@code h}-pixel picture and lights it, as above. */
    int draw(GuiGraphics g, int w, int h, Runnable scene, Vector3f key, Vector3f fill) {
        Minecraft mc = Minecraft.getInstance();
        int active = VeilRenderSystem.renderer().getActiveBuffers();
        if (picture == null || builtFor != active || w != this.w || h != this.h) {
            freePictures();
            AdvancedFbo.Builder b = AdvancedFbo.withSize(w, h).addColorTextureBuffer();
            for (DynamicBufferType type : DynamicBufferType.values()) {
                if ((active & type.getMask()) != 0) {
                    b.setFormat(type.getTexelFormat(), type.getInternalFormat()).addColorTextureBuffer();
                }
            }
            picture = b.setDepthTextureBuffer().setDebugLabel("rafasconquest poster figure").build(true);
            builtFor = active;
            this.w = w;
            this.h = h;
        }
        g.flush(); // the page so far stays on the screen, not in the picture
        picture.bind(true);
        picture.clear(0, 0, 0, 0, GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        scene.run();

        int albedo = slot(DynamicBufferType.ALBEDO);
        int normal = slot(DynamicBufferType.NORMAL);
        if (albedo < 0 || normal < 0) {
            mc.getMainRenderTarget().bindWrite(true);
            return colour();
        }
        if (lit == null) {
            lit = AdvancedFbo.withSize(w, h).addColorTextureBuffer().setDebugLabel("rafasconquest poster figure lit").build(true);
            // smooth when shown smaller than drawn (the Nation Information View is drawn at twice the screen's size, to smooth its edges)
            RenderSystem.bindTexture(lit.getColorTextureAttachment(0).getId());
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        }
        lit.bind(true);
        lit.clear(0, 0, 0, 0, GL11.GL_COLOR_BUFFER_BIT);
        PosterLight.draw(picture.getColorTextureAttachment(albedo).getId(), picture.getColorTextureAttachment(normal).getId(), key, fill);
        mc.getMainRenderTarget().bindWrite(true);
        return lit.getColorTextureAttachment(0).getId();
    }

    /** A picture on the page at {@code x}, {@code y}, {@code w}×{@code h} GUI units (pictures are stored bottom up). */
    static void show(GuiGraphics g, int texture, float x, float y, float w, float h) {
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m, x, y, 0).setUv(0, 1);
        b.addVertex(m, x, y + h, 0).setUv(0, 0);
        b.addVertex(m, x + w, y + h, 0).setUv(1, 0);
        b.addVertex(m, x + w, y, 0).setUv(1, 1);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.disableBlend();
    }
}
