package rafasconquest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import rafasconquest.content.DockBlockEntity;

/** A Dock Block's docking box, outlined while near it: cyan for a Sea Dock, white for a Sky Dock; the box being edited if open. */
public class DockRenderer implements BlockEntityRenderer<DockBlockEntity> {
    private static final double SEEN_WITHIN = 64;

    public DockRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(DockBlockEntity dock, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceToSqr(dock.getBlockPos().getCenter()) > SEEN_WITHIN * SEEN_WITHIN) {
            return;
        }
        int[] b = dock.getBlockPos().equals(DockScreen.previewPos) && DockScreen.preview != null ? DockScreen.preview : dock.box();
        float g = dock.sky() ? 1f : 0.9f;
        // Pose is at the block's corner, so the box is drawn by its offset.
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()),
                b[0], b[1], b[2], b[0] + Math.max(1, b[3]), b[1] + Math.max(1, b[4]), b[2] + Math.max(1, b[5]),
                dock.sky() ? 1f : 0.2f, g, 1f, 1f);
    }

    @Override
    public AABB getRenderBoundingBox(DockBlockEntity dock) {
        return AABB.INFINITE;
    }
}
