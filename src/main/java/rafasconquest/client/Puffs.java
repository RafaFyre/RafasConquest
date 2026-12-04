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
 * Every Levitite-age puff on the GPU (the user's, 2026-12-02): thrusters' smoke trails, far blasts, shell trails, muzzle
 * smoke, ship fires, missile and jet exhaust, flares, sparks. Each puff is written once, into a ring on the GPU, as where
 * and when it was born and how it was blown; the shader moves, grows, turns, colours and fades it from its age, so the
 * CPU never touches a puff again, and the oldest is written over when the ring is full. Smoke is drawn over what is
 * behind it and darkens at night; a {@link #GLOW} puff (flame, flash, spark) is added on, full bright. Positions are
 * kept from an origin near the camera, so floats stay exact far from the world's middle. Render thread only.
 */
final class Puffs {
    static final int MAX = 1 << 17;
    /**
     * A puff: x y z (from the origin), born (s); blown x y z (blocks/s), life (s); size at birth, at death, seed, rise
     * (blocks/s); drag (/s), frame set, flags, spare; colour at birth, at death.
     */
    private static final int BYTES = 72;
    /** Puffs written in a frame at most; more are dropped. */
    private static final int PENDING = 16384;
    /** The camera this far from the origin (blocks): every puff is forgotten and the origin moved to it. */
    private static final double REBASE = 4096;

    /** Frame sets, each up to {@link #FRAMES_A_SET} particle sprites: smoke, Big Cannons' blast, flak and muzzle smoke, flame, spark. */
    static final int SMOKE = 0, EXPLOSION = 1, FLAK = 2, CANNON = 3, FLAME = 4, SPARK = 5;
    private static final int FRAMES_A_SET = 12;
    private static final ResourceLocation[][] SETS = {
            frames("minecraft:big_smoke_", 12),
            frames("createbigcannons:explosion_smoke", 11),
            frames("createbigcannons:flak_smoke", 8),
            frames("createbigcannons:cannon_smoke_", 11),
            {ResourceLocation.parse("minecraft:flame")},
            frames("minecraft:spark_", 8)};
    /** Flags: added on and full bright; the thrusters' fade-in, eased growth and late fade-out; drifts on the wind; turns as it goes. */
    static final int GLOW = 1, FADE = 2, WINDY = 4, SPIN = 8;
    /** A puff never drawn smaller than this share of its distance, so it stays seen far off. */
    private static final float MIN_SHARE = 0.006F;

    private static ResourceLocation[] frames(String prefix, int n) {
        ResourceLocation[] out = new ResourceLocation[n];
        for (int i = 0; i < n; i++) {
            out[i] = ResourceLocation.parse(prefix + i);
        }
        return out;
    }

    private static ByteBuffer pending;
    private static int pendingCount, head;
    private static boolean full, based;
    private static double ox, oy, oz;
    /** The puffs' own clock in ticks, stopped while the game is paused. */
    private static long ticks;
    private static float windX, windZ;
    private static int program = -1, vao, buffer, mvp, right, up, eye, time, wind, light, frames, counts, pass, minShare, atlasUniform;
    private static boolean usable = true;

    private Puffs() {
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

    /** The wind {@link #WINDY} puffs drift on, blocks/s, flat. */
    static void wind(double x, double z) {
        windX = (float) x;
        windZ = (float) z;
    }

    /**
     * A thruster's smoke puff born now at (x, y, z), blown at (vx, vy, vz) blocks/s (the air slows it), living
     * {@code life} s, growing from {@code from} to {@code to} blocks, rising {@code rise} blocks/s, coloured {@code argb}.
     */
    static void puff(double x, double y, double z, double vx, double vy, double vz, float life, float from, float to, float rise, int argb) {
        puff(x, y, z, vx, vy, vz, life, from, to, rise, 1.2F, SMOKE, FADE | WINDY | SPIN, argb, argb);
    }

    /**
     * A puff born now at (x, y, z), blown at (vx, vy, vz) blocks/s and slowed by {@code drag} (/s), living {@code life} s,
     * growing from {@code from} to {@code to} blocks, rising {@code rise} blocks/s, in frame {@code set}'s sprites, its
     * {@code flags}, coloured {@code argb0} at birth to {@code argb1} at death.
     */
    static void puff(double x, double y, double z, double vx, double vy, double vz, float life, float from, float to, float rise,
                     float drag, int set, int flags, int argb0, int argb1) {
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
        pending.putFloat(at + 48, drag).putFloat(at + 52, set).putFloat(at + 56, flags).putFloat(at + 60, 0);
        pending.putInt(at + 64, rgba(argb0)).putInt(at + 68, rgba(argb1));
    }

    private static int rgba(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255, a = argb >>> 24;
        return r << 24 | g << 16 | b << 8 | a;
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
            RenderSystem.depthMask(false);
            GlStateManager._glUseProgram(program);
            Vec3 cam = camera.getPosition();
            Matrix4f m = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                FloatBuffer values = stack.mallocFloat(16);
                m.get(values);
                GL20.glUniformMatrix4fv(mvp, false, values);
                FloatBuffer uv = stack.mallocFloat(SETS.length * FRAMES_A_SET * 4);
                var sizes = stack.mallocInt(SETS.length);
                TextureAtlasSprite[] smoke = new TextureAtlasSprite[0];
                for (int s = 0; s < SETS.length; s++) { // looked up each frame: a resource reload moves them
                    java.util.List<TextureAtlasSprite> found = new java.util.ArrayList<>();
                    for (ResourceLocation frame : SETS[s]) {
                        TextureAtlasSprite sprite = atlas.getSprite(frame);
                        if (!sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                            found.add(sprite);
                        }
                    }
                    TextureAtlasSprite[] set = found.isEmpty() ? smoke : found.toArray(new TextureAtlasSprite[0]); // missing (no Big Cannons): plain smoke
                    if (s == SMOKE) {
                        smoke = set;
                    }
                    for (int f = 0; f < FRAMES_A_SET; f++) {
                        TextureAtlasSprite sprite = set.length == 0 ? null : set[Math.min(f, set.length - 1)];
                        uv.put(sprite == null ? 0 : sprite.getU0()).put(sprite == null ? 0 : sprite.getV0())
                                .put(sprite == null ? 0 : sprite.getU1()).put(sprite == null ? 0 : sprite.getV1());
                    }
                    sizes.put(s, set.length);
                }
                uv.flip();
                GL20.glUniform4fv(frames, uv);
                GL20.glUniform1iv(counts, sizes);
            }
            Vector3f left = camera.getLeftVector(), upward = camera.getUpVector();
            GL20.glUniform3f(right, -left.x, -left.y, -left.z);
            GL20.glUniform3f(up, upward.x, upward.y, upward.z);
            GL20.glUniform3f(eye, (float) (cam.x - ox), (float) (cam.y - oy), (float) (cam.z - oz));
            GL20.glUniform1f(time, (ticks + partialTick) / 20F);
            GL20.glUniform3f(wind, windX, 0, windZ);
            // Smoke dark at night, as the sky: it isn't a light.
            GL20.glUniform1f(light, Math.max(0.18F, mc.level.getSkyDarken(partialTick)));
            GL20.glUniform1f(minShare, MIN_SHARE);
            GL20.glUniform1i(atlasUniform, 0);
            // shortcut: two passes over the whole ring (smoke, then glow), each culling the other's first thing; split the ring if this shows in Spark.
            RenderSystem.defaultBlendFunc();
            GL20.glUniform1i(pass, 0);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, n);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE); // light, added
            GL20.glUniform1i(pass, 1);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, n);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTexture);
            GL33.glBindSampler(0, oldSampler);
            RenderSystem.defaultBlendFunc();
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
        String[] names = {"Corner", "PosBorn", "VelLife", "Sizes", "Look", "Colour", "Colour2"};
        for (int a = 0; a < names.length; a++) {
            GL20.glBindAttribLocation(p, a, names[a]);
        }
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            RafasConquest.LOGGER.error("[puffs] shader didn't link: {}", GL20.glGetProgramInfoLog(p));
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
        counts = GL20.glGetUniformLocation(p, "Counts");
        pass = GL20.glGetUniformLocation(p, "Pass");
        minShare = GL20.glGetUniformLocation(p, "MinShare");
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
        FigureBatches.floats(4, 4, BYTES, 48, true);
        FigureBatches.ints(5, 1, BYTES, 64, true);
        FigureBatches.ints(6, 1, BYTES, 68, true);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        program = p;
        RafasConquest.LOGGER.info("[puffs] drawing every puff on the GPU ({} at most)", MAX);
        return true;
    }

    // Its drift: blown v slowed by drag k is v (1 - e^-kt)/k from where it was born; plus its rise and, if windy, the wind.
    // shortcut: unfogged and unsorted; sort or fog if smoke looks wrong through itself or far off.
    private static final String VERTEX = """
            #version 150
            in vec2 Corner;
            in vec4 PosBorn;
            in vec4 VelLife;
            in vec4 Sizes;
            in vec4 Look;
            in uint Colour;
            in uint Colour2;
            uniform mat4 Mvp;
            uniform vec3 Right;
            uniform vec3 Up;
            uniform vec3 Eye;
            uniform float Time;
            uniform vec3 Wind;
            uniform float Light;
            uniform float MinShare;
            uniform int Pass;
            uniform vec4 Frames[72];
            uniform int Counts[6];
            out vec2 uv;
            out vec4 tint;
            vec4 unpack(uint c) {
                return vec4(float((c >> 24) & 255u), float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u)) / 255.0;
            }
            void main() {
                float age = Time - PosBorn.w;
                float life = VelLife.w;
                int flags = int(Look.z + 0.5);
                bool glow = (flags & 1) != 0;
                int set = clamp(int(Look.y + 0.5), 0, 5);
                if (age < 0.0 || age > life || glow != (Pass == 1) || Counts[set] == 0) { // dead, unwritten, the other pass's
                    gl_Position = vec4(0.0);
                    uv = vec2(0.0);
                    tint = vec4(0.0);
                    return;
                }
                float t = age / life;
                bool fade = (flags & 2) != 0;
                float drag = Look.x;
                vec3 p = PosBorn.xyz + (drag > 1e-4 ? VelLife.xyz * (1.0 - exp(-drag * age)) / drag : VelLife.xyz * age)
                        + vec3(0.0, Sizes.w * age, 0.0) + ((flags & 4) != 0 ? Wind * age : vec3(0.0)) - Eye;
                float size = mix(Sizes.x, Sizes.y, fade ? 1.0 - (1.0 - t) * (1.0 - t) : t);
                size = max(size, length(p) * MinShare);
                float turn = (flags & 8) != 0 ? Sizes.z * 6.2832 + age * 0.3 * (fract(Sizes.z * 7.0) - 0.5) : 0.0;
                vec2 c = vec2(cos(turn) * Corner.x - sin(turn) * Corner.y, sin(turn) * Corner.x + cos(turn) * Corner.y);
                p += (Right * c.x + Up * c.y) * size;
                gl_Position = Mvp * vec4(p, 1.0);
                int n = Counts[set];
                vec4 f = Frames[set * 12 + min(n - 1, int(t * float(n)))];
                uv = vec2(mix(f.x, f.z, Corner.x + 0.5), mix(f.w, f.y, Corner.y + 0.5));
                vec4 col = mix(unpack(Colour), unpack(Colour2), t);
                float a = col.a * (fade ? smoothstep(0.0, 0.03, t) * (1.0 - t) * (1.0 - t) : 1.0);
                tint = vec4(glow ? col.rgb : col.rgb * Light, a);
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
