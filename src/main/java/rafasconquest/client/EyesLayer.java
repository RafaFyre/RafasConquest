package rafasconquest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

/**
 * Players' and character NPCs' eyes and brows moving the way Fresh Friends moves its recruits': on the flat skin eyes (face row 12, white
 * outside, iris inside) a white whose upper lid squints and widens, a pupil in the picked eye colour that looks about
 * (side to side and up and down), lids that blink, and brows (lifted off the painted skin, row 11) that rise, drop and
 * tilt each on its own. The rules are Fresh Friends' timings, written in our own code; FA+Player's player model has no
 * eyes of its own.
 */
public class EyesLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final int WHITE = 0xFFF2F2EE;
    private static final float DEG = Mth.DEG_TO_RAD;

    public EyesLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T player, float limbSwing,
                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        CharacterSkins.Face face = CharacterSkins.FACES.get(getTextureLocation(player));
        if (face == null || player.isInvisible() || player.isSleeping()) {
            return;
        }
        Integer brow = face.brow() == 0 ? null : face.brow();
        // Fresh Friends' variables: each one's own phase (random(id) and r), time in ticks, how fast the legs go.
        float rnd = (player.getUUID().hashCode() & 0xFFFF) / 65536F, r = Mth.PI * 4 * rnd, age = ageInTicks;
        float b = age / (11 - rnd * 2), speed = limbSwingAmount, pitch = headPitch;
        float yaw = Mth.clamp(netHeadYaw, -90, 90);
        // "nov1": now and then, standing still, a few seconds of glancing side to side, lids a little lower.
        float nov1 = ease(Mth.clamp(-5.6F + Mth.cos(-Mth.PI / 6 + r + age / 80) * 6, 0, Mth.clamp(2 - speed * 4, 0, 1)));
        // "nov2": now and then, standing still, a long look up or down, brows moving with it.
        float nov2 = ease(Mth.clamp(-39 + Mth.cos(-Mth.PI / 4 + r + b / 20) * 40, 0, Mth.clamp(1 - speed * 2, 0, 1)));
        // "ylook": sometimes the eyes lead the head less.
        float ylook = ease(Mth.clamp(Mth.sin(r + age / 60) * 6, 0, 1)) * 1.2F;
        float hurt = player.hurtTime > 0 ? -Mth.sin(player.hurtTime * Mth.PI / 5) / 6 * player.hurtTime : 0;
        float swing = player.getAttackAnim(partialTick);

        // The upper lid (pixels down, + squints): follows the gaze down, lifts looking up, drops glancing, flinches hit.
        float top = Mth.clamp(pitch / 60, -0.8F, 0.5F) + Mth.clamp(2 * nov1, 0, 0.3F) + (-1.5F - Mth.cos(limbSwing / 3) / 2) / 4 * hurt;
        float open = Mth.clamp(1 - top, 0.5F, 3); // the white's height, from the eye row's bottom up
        // The pupil: sideways leading the head's turn plus the glances; down/up with the gaze and the long looks.
        float dx = -yaw / (80 + 160 * ylook) + Mth.sin(Mth.PI / 4 + r + age / 10) * 3 * Mth.clamp(nov1 * 4, 0, 1);
        float py = 0.5F + Mth.clamp(pitch / 80, -0.5F, 0.5F) - Mth.cos(r + b + Mth.sin(r + b)) / 4 * nov2
                + Mth.clamp(2 * nov1, 0, 0.3F) + (-1 - Mth.cos(limbSwing / 3) / 2) * hurt;
        py = Mth.clamp(py, top, 1) - 0.5F; // pixels down from rest
        // Blinks come in clusters, the lid sliding down partly.
        float t = r + age / 9;
        float gate = Mth.clamp(-32 + Mth.cos(t / 1.5F) * 40 + Mth.cos(t / 4) * 40, 0, 1);
        float blink = Mth.clamp((1.5F - Math.abs(Mth.sin(t) * 6)) * gate, 0, 1);
        int iris = 0xFF000000 | face.iris();
        int lidColour = 0xFF000000 | face.tone();

        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        Matrix4f m = pose.last().pose();
        VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
        // Head pixels (y down): the face at z -4, the eye row y -4..-3, the brow row -5..-4; each eye spans 1..3 out
        // from the middle, the pupil resting on its inner pixel. Side -1 is the model's right.
        float whiteTop = -3 - open;
        for (int side = -1; side <= 1; side += 2) {
            float out = Mth.clamp(1.5F + side * dx, 1.5F, 2.5F); // the pupil's middle, pixels out from the face's middle
            rect(v, m, side, side * 3, whiteTop, -3, -4.01F, WHITE, light);
            float pTop = Math.max(-4 + py, whiteTop), pBottom = Math.min(-3 + py, -3);
            if (pBottom > pTop) {
                rect(v, m, side * (out - 0.5F), side * (out + 0.5F), pTop, pBottom, -4.02F, iris, light);
            }
            // the lid: over what the white leaves of the eye row (squinting), plus the blink's share of the white
            float lidTop = Math.min(-4, whiteTop), lidBottom = whiteTop + open * blink;
            if (lidBottom > lidTop + 0.001F) {
                rect(v, m, side, side * 3, lidTop, lidBottom, -4.03F, lidColour, light);
            }
            if (brow != null) {
                brow(v, m, side, r, b, age, rnd, pitch, yaw, ylook, nov1, nov2, swing, speed, limbSwing, player.hurtTime, brow, light);
            }
        }
        pose.popPose();
    }

    /** One brow, 2×1 pixels over its eye: up and down, in and out, and tilting, by Fresh Friends' brow rules. */
    private static void brow(VertexConsumer v, Matrix4f m, int side, float r, float b, float age, float rnd, float pitch, float yaw,
                             float ylook, float nov1, float nov2, float swing, float speed, float limbSwing, int hurtTime, int colour, int light) {
        float wander = Mth.cos(-Mth.PI / 3 + r + b);
        float turn = Mth.clamp(-side * yaw * DEG / 2, -0.5F, 0.2F) * Mth.clamp(-Mth.sin(r + age / 90) * 6, 0, 1) * (0.6F + 0.4F * ylook * rnd);
        float ls = limbSwing / (speed > 0.5F ? 1.6F : 1.1F);
        float run = speed > 0.5F ? Mth.sin((side < 0 ? Mth.PI / 4 : 0) + ls * 2) / 4 * speed * 1.5F : 0;
        // pixels down from rest (- raises)
        float dy = Mth.clamp(-Mth.sin(r + age / 110) * 4, -0.3F, 0) + Mth.clamp(pitch / 60, -0.8F, 0.5F) * 1.2F + turn
                - Mth.sin(hurtTime * Mth.PI / 10) * (1.5F - side * Mth.sin(limbSwing / 3)) + run - Mth.sin(Mth.PI * swing) * 0.3F
                + (wander / 1.5F - 0.1F) * nov2 - 0.2F * nov1;
        float x = side * (2 - (wander / 6 + 0.05F) * nov2);
        float tilt = side < 0 ? Mth.clamp(Mth.sin(r + age / 110), 0, 5 * DEG) + (wander / 10 + 2 * DEG) * nov2
                : Mth.clamp(-Mth.sin(r + age / 110), -5 * DEG, 0) - (wander / 10 + 2 * DEG) * nov2;
        float y = -4.5F + dy, cos = Mth.cos(tilt), sin = Mth.sin(tilt);
        float[][] corners = {{-1, -0.5F}, {-1, 0.5F}, {1, 0.5F}, {1, -0.5F}};
        float[] p = new float[8];
        for (int i = 0; i < 4; i++) {
            p[i * 2] = (x + corners[i][0] * cos - corners[i][1] * sin) / 16;
            p[i * 2 + 1] = (y + corners[i][0] * sin + corners[i][1] * cos) / 16;
        }
        quad(v, m, p, -4.04F / 16, colour, light);
    }

    /** Fresh Friends' ease: 0..1 to 0..1 along half a cosine. */
    private static float ease(float x) {
        return 0.5F - 0.5F * Mth.cos(x * Mth.PI);
    }

    /** A rectangle on the face, x {@code a}..{@code b} and y {@code top}..{@code bottom} in head pixels. */
    private static void rect(VertexConsumer v, Matrix4f m, float a, float b, float top, float bottom, float z, int colour, int light) {
        quad(v, m, new float[]{a / 16, top / 16, a / 16, bottom / 16, b / 16, bottom / 16, b / 16, top / 16}, z / 16, colour, light);
    }

    /** Four corners in order, both windings, so it shows whichever way the type culls. */
    private static void quad(VertexConsumer v, Matrix4f m, float[] p, float z, int colour, int light) {
        for (int i = 0; i < 4; i++) {
            v.addVertex(m, p[i * 2], p[i * 2 + 1], z).setColor(colour).setLight(light);
        }
        for (int i = 3; i >= 0; i--) {
            v.addVertex(m, p[i * 2], p[i * 2 + 1], z).setColor(colour).setLight(light);
        }
    }
}
