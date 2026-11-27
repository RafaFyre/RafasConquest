package rafasconquest.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import rafasconquest.RafasConquest;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * Thrusters' lasting smoke trails (HighFleet's long white streaks), in vanilla's big smoke frames. Each puff is written
 * once, into a ring on the GPU, as where and when it was born and how it was blown; the shader moves, grows, turns and
 * fades it from its age, so the CPU never touches a puff again, and the oldest is written over when the ring is full.
 * Positions are kept from an {@link #origin} near the camera, so floats stay exact far from the world's middle.
 */
final class ThrusterSmoke {
    static final int MAX = 32768;
    /** A puff: x y z (from the origin), born (s); blown x y z (blocks/s), life (s); size at birth, at death, seed, rise (blocks/s); colour. */
    private static final int BYTES = 52;
    /** Puffs written in a frame at most; more are dropped. */
    private static final int PENDING = 4096;
    /** The camera this far from the origin (blocks): every puff is forgotten and the origin moved to it. */
    private static final double REBASE = 4096;
    private static final ResourceLocation[] FRAMES = new ResourceLocation[12];

    static {
        for (int i = 0; i < FRAMES.length; i++) {
            FRAMES[i] = ResourceLocation.withDefaultNamespace("big_smoke_" + i);
        }
    }

    private static ByteBuffer pending;
    private static int pendingCount, head;
    private static boolean full, based;
    private static double ox, oy, oz;
    /** The smoke's own clock in ticks, stopped while the game is paused. */
    private static long ticks;
    private static float windX, windZ;
    private static int program = -1, vao, buffer, mvp, right, up, eye, time, wind, light, frames, atlasUniform;
    private static boolean usable = true;

    private ThrusterSmoke() {
    }

    static void tick() {
        ticks++;
    }

    static void forget() {
        pendingCount = 0;
        head = 0;
        full = false;
        based = false;
    }

    /** The wind the smoke drifts on, blocks/s, flat. */
    static void wind(double x, double z) {
        windX = (float) x;
        windZ = (float) z;
    }

    /**
     * A puff born now at (x, y, z), blown at (vx, vy, vz) blocks/s (the air slows it), living {@code life} s, growing
     * from {@code from} to {@code to} blocks, rising {@code rise} blocks/s, coloured {@code argb}.
     */
    static void puff(double x, double y, double z, double vx, double vy, double vz, float life, float from, float to, float rise, int argb) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (!based || Math.abs(cam.x - ox) > REBASE || Math.abs(cam.y - oy) > REBASE || Math.abs(cam.z - oz) > REBASE) {
            forget();
            ox = Math.floor(cam.x);
            oy = Math.floor(cam.y);
            oz = Math.floor(cam.z);
            based = true;
        }
        if (pendingCount >= PENDING) {
            return;
        }
        if (pending == null) {
            pending = MemoryUtil.memAlloc(PENDING * BYTES);
        }
        int at = pendingCount++ * BYTES;
        pending.putFloat(at, (float) (x - ox)).putFloat(at + 4, (float) (y - oy)).putFloat(at + 8, (float) (z - oz)).putFloat(at + 12, ticks / 20F);
        pending.putFloat(at + 16, (float) vx).putFloat(at + 20, (float) vy).putFloat(at + 24, (float) vz).putFloat(at + 28, life);
        pending.putFloat(at + 32, from).putFloat(at + 36, to).putFloat(at + 40, (float) Math.random()).putFloat(at + 44, rise);
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255, a = argb >>> 24;
        pending.putInt(at + 48, r << 24 | g << 16 | b << 8 | a);
    }

    static void render(Matrix4f pose, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !based || !ready()) {
            pendingCount = 0;
            return;
        }
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        if (pendingCount > 0) { // into the ring at its head, wrapping round
            int first = Math.min(pendingCount, MAX - head);
            GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) head * BYTES, pending.limit(first * BYTES));
            if (first < pendingCount) {
                GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, 0, pending.limit(pendingCount * BYTES).position(first * BYTES).slice());
                full = true;
            }
            pending.clear();
            int next = head + pendingCount;
            full |= next >= MAX;
            head = next % MAX;
            pendingCount = 0;
        }
        int n = full ? MAX : head;
        TextureAtlas atlas = (TextureAtlas) mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
        if (n > 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            int oldTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int oldSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
            GL33.glBindSampler(0, 0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, atlas.getId());
            RenderSystem.enableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            GlStateManager._glUseProgram(program);
            Vec3 cam = camera.getPosition();
            Matrix4f m = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                FloatBuffer values = stack.mallocFloat(16);
                m.get(values);
                GL20.glUniformMatrix4fv(mvp, false, values);
                FloatBuffer uv = stack.mallocFloat(FRAMES.length * 4);
                TextureAtlasSprite fallback = null;
                for (ResourceLocation frame : FRAMES) { // looked up each frame: a resource reload moves them
                    TextureAtlasSprite s = atlas.getSprite(frame);
                    if (s.contents().name().equals(MissingTextureAtlasSprite.getLocation()) && fallback != null) {
                        s = fallback;
                    }
                    fallback = s;
                    uv.put(s.getU0()).put(s.getV0()).put(s.getU1()).put(s.getV1());
                }
                uv.flip();
                GL20.glUniform4fv(frames, uv);
            }
            Vector3f left = camera.getLeftVector(), upward = camera.getUpVector();
            GL20.glUniform3f(right, -left.x, -left.y, -left.z);
            GL20.glUniform3f(up, upward.x, upward.y, upward.z);
            GL20.glUniform3f(eye, (float) (cam.x - ox), (float) (cam.y - oy), (float) (cam.z - oz));
            GL20.glUniform1f(time, (ticks + partialTick) / 20F);
            GL20.glUniform3f(wind, windX, 0, windZ);
            // Dark at night, as the sky: smoke isn't a light.
            GL20.glUniform1f(light, Math.max(0.18F, mc.level.getSkyDarken(partialTick)));
            GL20.glUniform1i(atlasUniform, 0);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, n);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTexture);
            GL33.glBindSampler(0, oldSampler);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
        }
        GlStateManager._glUseProgram(oldProgram);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
    }

    private static boolean ready() {
        if (program >= 0) {
            return true;
        }
        if (!usable || !FigureBatches.ready()) {
            usable = false;
            return false;
        }
        int vs = FigureBatches.shader(GL20.GL_VERTEX_SHADER, VERTEX);
        int fs = FigureBatches.shader(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
        if (vs < 0 || fs < 0) {
            usable = false;
            return false;
        }
        int p = GL20.glCreateProgram();
        GL20.glAttachShader(p, vs);
        GL20.glAttachShader(p, fs);
        String[] names = {"Corner", "PosBorn", "VelLife", "Sizes", "Colour"};
        for (int a = 0; a < names.length; a++) {
            GL20.glBindAttribLocation(p, a, names[a]);
        }
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            RafasConquest.LOGGER.error("[thrusters] smoke shader didn't link: {}", GL20.glGetProgramInfoLog(p));
            GL20.glDeleteProgram(p);
            usable = false;
            return false;
        }
        mvp = GL20.glGetUniformLocation(p, "Mvp");
        right = GL20.glGetUniformLocation(p, "Right");
        up = GL20.glGetUniformLocation(p, "Up");
        eye = GL20.glGetUniformLocation(p, "Eye");
        time = GL20.glGetUniformLocation(p, "Time");
        wind = GL20.glGetUniformLocation(p, "Wind");
        light = GL20.glGetUniformLocation(p, "Light");
        frames = GL20.glGetUniformLocation(p, "Frames");
        atlasUniform = GL20.glGetUniformLocation(p, "Atlas");
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        vao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, GlStateManager._glGenBuffers());
        float[] corners = {-0.5F, -0.5F, 0.5F, -0.5F, 0.5F, 0.5F, -0.5F, -0.5F, 0.5F, 0.5F, -0.5F, 0.5F};
        ByteBuffer data = MemoryUtil.memAlloc(corners.length * 4);
        data.asFloatBuffer().put(corners);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(data);
        FigureBatches.floats(0, 2, 8, 0, false);
        buffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) MAX * BYTES, GL15.GL_DYNAMIC_DRAW);
        FigureBatches.floats(1, 4, BYTES, 0, true);
        FigureBatches.floats(2, 4, BYTES, 16, true);
        FigureBatches.floats(3, 4, BYTES, 32, true);
        FigureBatches.ints(4, 1, BYTES, 48, true);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        program = p;
        RafasConquest.LOGGER.info("[thrusters] drawing smoke trails on the GPU");
        return true;
    }

    // shortcut: unfogged and unsorted, as FarSmoke; sort or fog if trails look wrong through each other or far off.
    private static final String VERTEX = """
            #version 150
            in vec2 Corner;
            in vec4 PosBorn;
            in vec4 VelLife;
            in vec4 Sizes;
            in uint Colour;
            uniform mat4 Mvp;
            uniform vec3 Right;
            uniform vec3 Up;
            uniform vec3 Eye;
            uniform float Time;
            uniform vec3 Wind;
            uniform float Light;
            uniform vec4 Frames[12];
            out vec2 uv;
            out vec4 tint;
            void main() {
                float age = Time - PosBorn.w;
                float life = VelLife.w;
                if (age < 0.0 || age > life) { // dead or not yet written: no area, nothing drawn
                    gl_Position = vec4(0.0);
                    uv = vec2(0.0);
                    tint = vec4(0.0);
                    return;
                }
                float t = age / life;
                const float DRAG = 1.2;
                vec3 p = PosBorn.xyz + VelLife.xyz * (1.0 - exp(-DRAG * age)) / DRAG + Wind * age + vec3(0.0, Sizes.w * age, 0.0) - Eye;
                float size = mix(Sizes.x, Sizes.y, 1.0 - (1.0 - t) * (1.0 - t));
                size = max(size, length(p) * 0.006); // never too small to see far off
                float turn = Sizes.z * 6.2832 + age * 0.3 * (fract(Sizes.z * 7.0) - 0.5);
                vec2 c = vec2(cos(turn) * Corner.x - sin(turn) * Corner.y, sin(turn) * Corner.x + cos(turn) * Corner.y);
                p += (Right * c.x + Up * c.y) * size;
                gl_Position = Mvp * vec4(p, 1.0);
                vec4 f = Frames[min(11, int(t * 12.0))];
                uv = vec2(mix(f.x, f.z, Corner.x + 0.5), mix(f.w, f.y, Corner.y + 0.5));
                vec4 col = vec4(float((Colour >> 24) & 255u), float((Colour >> 16) & 255u), float((Colour >> 8) & 255u), float(Colour & 255u)) / 255.0;
                tint = vec4(col.rgb * Light, col.a * smoothstep(0.0, 0.03, t) * (1.0 - t) * (1.0 - t));
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform sampler2D Atlas;
            in vec2 uv;
            in vec4 tint;
            out vec4 fragColor;
            void main() {
                vec4 c = texture(Atlas, uv) * tint;
                if (c.a < 0.01) {
                    discard;
                }
                fragColor = c;
            }
            """;
}
