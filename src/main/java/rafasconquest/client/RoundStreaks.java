package rafasconquest.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import rafasconquest.RafasConquest;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * The server's autocannon rounds and heavy-cannon shells ({@code bridge.AutoRounds}) flown on the GPU (the user's,
 * 2026-12-02: 200,000 on screen at no cost): each round is written once into a ring of {@link #RING} slots when it is
 * fired, and once more (its end tick) when the server says it ended. The vertex shader works out where it is each frame
 * from its launch, exactly as {@code RoundFlight.step} flies it, and draws it as one streak quad, a white-hot core in an
 * orange halo. Nothing a round per frame on the CPU. Render thread only.
 */
public final class RoundStreaks {
    /** Slots: rounds in flight at once at most; a slot is reused by the round 2^18 ids later. */
    static final int RING = 1 << 18;
    private static final int MASK = RING - 1;
    /** Slots a page: what is sent to the GPU when any slot in it changed. */
    private static final int PAGE = 1024;
    /** A round's record: x y z (from the origin) fire tick, vx vy vz glow scale, gravity drag width edge. */
    private static final int RECORD = 48;
    /**
     * Its streak's thickness against a tracer's, near and far, and its edge's colour (the user's, 2026-12-02): autocannon
     * rounds thinner with a yellow edge, heavy-cannon shells thicker with a red one. shortcut: widths are guesses, tune in game.
     */
    static final float AUTO_WIDTH = 0.6F, HEAVY_WIDTH = 1.5F, YELLOW_EDGE = 0, RED_EDGE = 1, NO_EDGE = -1;
    /** Glows a frame not flown here ({@link #glow}: missiles, jets, far airships' shells, tracked Big Cannons shells). */
    private static final int GLOW_MAX = 65536;
    /** A far streak is never thinner than this share of its distance, so far fire stays seen (FarSmoke's MIN_SHARE). */
    private static final float MIN_SHARE = 0.006F;
    /** shortcut: one streak stands in for FarSmoke's ten overlapping dots; this brightens it to match, tune in game. */
    private static final float GAIN = 2.5F;

    private static ByteBuffer records;
    private static FloatBuffer ends;
    private static final int[] ids = new int[RING];
    private static final boolean[] dirtyRecords = new boolean[RING / PAGE], dirtyEnds = new boolean[RING / PAGE];
    /** Client ticks since start: the rounds' clock. */
    private static int ticks;
    /** The last tick any round burns to: past it, nothing is drawn. */
    private static float liveUntil = -1;
    /** Where positions are kept from, so floats stay fine-grained far from 0 0; set once per level. */
    private static double ox, oy, oz;
    private static Level originLevel;
    private static int fakeId = 1 << 23;

    /** This frame's {@link #glow}s, as records with their place in x y z and their last tick's motion in vx vy vz. */
    private static ByteBuffer glows;
    private static int glowCount;

    private static int program = -1, vao, glowVao, recordBuffer, endBuffer, glowBuffer, mvp, eye, now, minShare, gain, direct;
    private static boolean usable = true;

    private RoundStreaks() {
    }

    /**
     * Something burning at (x, y, z) that moved (vx, vy, vz) its last tick, drawn this frame as a round's streak is, its
     * halo and core worked out on the GPU: a glow this client flies itself, or a missile's, a jet's.
     */
    static void glow(double x, double y, double z, double vx, double vy, double vz, float scale, float width, float edge) {
        if (glowCount >= GLOW_MAX || !buffers()) {
            return;
        }
        if (glows == null) {
            glows = MemoryUtil.memAlloc(GLOW_MAX * RECORD);
        }
        int at = glowCount++ * RECORD;
        glows.putFloat(at, (float) (x - ox)).putFloat(at + 4, (float) (y - oy)).putFloat(at + 8, (float) (z - oz)).putFloat(at + 12, 0);
        glows.putFloat(at + 16, (float) vx).putFloat(at + 20, (float) vy).putFloat(at + 24, (float) vz).putFloat(at + 28, scale);
        glows.putFloat(at + 32, 0).putFloat(at + 36, 0).putFloat(at + 40, width).putFloat(at + 44, edge);
    }

    /** Each client tick: the rounds' clock. */
    static void tick() {
        ticks++;
    }

    /**
     * Round {@code id} fired at (x, y, z) moving (vx, vy, vz) blocks a tick under {@code gravity} and {@code drag}, burning
     * {@code life} ticks unless it ends sooner, glowing at {@code scale} (1 a tracer's), {@code width} times a tracer's
     * thickness, its edge {@link #YELLOW_EDGE} or {@link #RED_EDGE}.
     */
    static void fire(int id, double x, double y, double z, double vx, double vy, double vz, float gravity, float drag, int life,
                     float scale, float width, float edge) {
        if (!buffers()) {
            return;
        }
        int slot = id & MASK, at = slot * RECORD;
        ids[slot] = id;
        records.putFloat(at, (float) (x - ox)).putFloat(at + 4, (float) (y - oy)).putFloat(at + 8, (float) (z - oz)).putFloat(at + 12, ticks);
        records.putFloat(at + 16, (float) vx).putFloat(at + 20, (float) vy).putFloat(at + 24, (float) vz).putFloat(at + 28, scale);
        records.putFloat(at + 32, gravity).putFloat(at + 36, drag).putFloat(at + 40, width).putFloat(at + 44, edge);
        ends.put(slot, ticks + life);
        dirtyRecords[slot / PAGE] = dirtyEnds[slot / PAGE] = true;
        liveUntil = Math.max(liveUntil, ticks + life);
    }

    /** Round {@code id} ended: true if it was still burning here (so its end is drawn), false if unknown or done. */
    static boolean end(int id) {
        if (ends == null) {
            return false;
        }
        int slot = id & MASK;
        if (ids[slot] != id || ends.get(slot) <= ticks) {
            return false;
        }
        ends.put(slot, ticks);
        dirtyEnds[slot / PAGE] = true;
        return true;
    }

    /** {@code /pvetracers <n>}: n made-up tracers about the camera, 300 to 2000 blocks off, burning 20 s: the stress test. */
    static void stress(int n) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var random = net.minecraft.util.RandomSource.create();
        for (int i = 0; i < Math.min(n, RING); i++) {
            double yaw = random.nextDouble() * Math.PI * 2, distance = 300 + random.nextDouble() * 1700;
            double x = eye.x + Math.cos(yaw) * distance, z = eye.z + Math.sin(yaw) * distance, y = eye.y + 50 + random.nextDouble() * 300;
            double heading = random.nextDouble() * Math.PI * 2, speed = 4 + random.nextDouble() * 4;
            boolean heavy = random.nextInt(10) == 0;
            fire(fakeId++ & 0xFFFFFF | 1 << 23, x, y, z, Math.cos(heading) * speed, random.nextDouble() - 0.3, Math.sin(heading) * speed,
                    -0.025F, 0, 400, heavy ? 2.5F : 1, heavy ? HEAVY_WIDTH : AUTO_WIDTH, heavy ? RED_EDGE : YELLOW_EDGE);
        }
    }

    /** The ring's buffers, made on first use and wiped for a new level (its positions are kept from a new origin). */
    private static boolean buffers() {
        if (records == null) {
            records = MemoryUtil.memCalloc(RING * RECORD);
            ends = MemoryUtil.memCallocFloat(RING);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != originLevel) {
            originLevel = mc.level;
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            ox = Math.floor(eye.x);
            oy = 0;
            oz = Math.floor(eye.z);
            for (int i = 0; i < RING; i++) {
                ends.put(i, -1);
            }
            Arrays.fill(ids, -1);
            Arrays.fill(dirtyEnds, true);
            liveUntil = -1;
        }
        return true;
    }

    /** Draws the rounds in flight and this frame's {@link #glow}s. */
    static void render(Matrix4f pose, Camera camera, float partialTick) {
        boolean rounds = liveUntil >= ticks, any = rounds || glowCount > 0;
        if (!any || Minecraft.getInstance().level != originLevel || !ready()) {
            glowCount = 0;
            return;
        }
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        upload(recordBuffer, records, dirtyRecords, RECORD);
        upload(endBuffer, MemoryUtil.memByteBuffer(ends), dirtyEnds, 4);
        if (glowCount > 0) {
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, glowBuffer);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, glows.limit(glowCount * RECORD), GL15.GL_STREAM_DRAW);
            glows.clear();
        }
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE); // light, added: premultiplied
        RenderSystem.depthMask(false);
        GlStateManager._glUseProgram(program);
        Matrix4f m = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer values = stack.mallocFloat(16);
            m.get(values);
            GL20.glUniformMatrix4fv(mvp, false, values);
        }
        Vec3 e = camera.getPosition();
        GL20.glUniform3f(eye, (float) (e.x - ox), (float) (e.y - oy), (float) (e.z - oz));
        GL20.glUniform1f(now, ticks + partialTick);
        GL20.glUniform1f(minShare, MIN_SHARE);
        GL20.glUniform1f(gain, GAIN);
        if (rounds) {
            GL20.glUniform1i(direct, 0);
            GlStateManager._glBindVertexArray(vao);
            // shortcut: every slot drawn while any burns (a dead one is culled first thing in the vertex shader); draw only the live window if this shows in Spark.
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, RING);
        }
        if (glowCount > 0) {
            GL20.glUniform1i(direct, 1);
            GlStateManager._glBindVertexArray(glowVao);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, glowCount);
            glowCount = 0;
        }
        GlStateManager._glUseProgram(oldProgram);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
    }

    /** Sends each changed page of {@code mirror} ({@code width} bytes a slot) to {@code buffer}, runs of pages at a time. */
    private static void upload(int buffer, ByteBuffer mirror, boolean[] dirty, int width) {
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        for (int p = 0; p < dirty.length; p++) {
            if (!dirty[p]) {
                continue;
            }
            int q = p;
            while (q + 1 < dirty.length && dirty[q + 1]) {
                q++;
            }
            Arrays.fill(dirty, p, q + 1, false);
            int from = p * PAGE * width, to = (q + 1) * PAGE * width;
            GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, from, mirror.slice(from, to - from));
            p = q;
        }
    }

    private static boolean ready() {
        if (program >= 0) {
            return true;
        }
        if (!usable || !FigureBatches.ready() || !buffers()) {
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
        String[] names = {"Corner", "P0Fire", "V0Scale", "Fall", "End"};
        for (int a = 0; a < names.length; a++) {
            GL20.glBindAttribLocation(p, a, names[a]);
        }
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            RafasConquest.LOGGER.error("[rounds] shader didn't link: {}", GL20.glGetProgramInfoLog(p));
            GL20.glDeleteProgram(p);
            usable = false;
            return false;
        }
        mvp = GL20.glGetUniformLocation(p, "Mvp");
        eye = GL20.glGetUniformLocation(p, "Eye");
        now = GL20.glGetUniformLocation(p, "Now");
        minShare = GL20.glGetUniformLocation(p, "MinShare");
        gain = GL20.glGetUniformLocation(p, "Gain");
        direct = GL20.glGetUniformLocation(p, "Direct");
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int cornerBuffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, cornerBuffer);
        float[] corners = {-0.5F, -0.5F, 0.5F, -0.5F, 0.5F, 0.5F, -0.5F, -0.5F, 0.5F, 0.5F, -0.5F, 0.5F};
        ByteBuffer data = MemoryUtil.memAlloc(corners.length * 4);
        data.asFloatBuffer().put(corners);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(data);
        // The glows': the same records, streamed each frame; no end column (End is never read in Direct mode).
        glowVao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(glowVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, cornerBuffer);
        FigureBatches.floats(0, 2, 8, 0, false);
        glowBuffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, glowBuffer);
        FigureBatches.floats(1, 4, RECORD, 0, true);
        FigureBatches.floats(2, 4, RECORD, 16, true);
        FigureBatches.floats(3, 4, RECORD, 32, true);
        vao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, cornerBuffer);
        FigureBatches.floats(0, 2, 8, 0, false);
        recordBuffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, recordBuffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, records, GL15.GL_DYNAMIC_DRAW);
        FigureBatches.floats(1, 4, RECORD, 0, true);
        FigureBatches.floats(2, 4, RECORD, 16, true);
        FigureBatches.floats(3, 4, RECORD, 32, true);
        endBuffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, endBuffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, ends, GL15.GL_DYNAMIC_DRAW);
        FigureBatches.floats(4, 1, 4, 0, true);
        Arrays.fill(dirtyRecords, false);
        Arrays.fill(dirtyEnds, false);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        program = p;
        RafasConquest.LOGGER.info("[rounds] flying rounds on the GPU ({} slots)", RING);
        return true;
    }

    // Where a round is t ticks after firing, as RoundFlight.step flies it (gravity, then drag k = 1 - d, then the move):
    // the horizontal sum of its speeds is v0 S with S = k(1 - k^t)/d, the vertical adds g k/d (t - S); with no drag,
    // S = t and the fall is g t(t + 1)/2.
    private static final String VERTEX = """
            #version 150
            in vec2 Corner;
            in vec4 P0Fire;
            in vec4 V0Scale;
            in vec4 Fall;
            in float End;
            uniform mat4 Mvp;
            uniform vec3 Eye;
            uniform float Now;
            uniform float MinShare;
            uniform int Direct; // 1: a glow, where it is now (P0Fire) and its last tick's motion (V0Scale), not flown here
            out vec2 local;
            out float len;
            out float halo;
            out float core;
            out float edge;
            vec3 at(float t) {
                float g = Fall.x, d = Fall.y;
                vec3 p;
                if (d < 1e-5) {
                    p = P0Fire.xyz + V0Scale.xyz * t;
                    p.y += g * t * (t + 1.0) * 0.5;
                } else {
                    float k = 1.0 - d, s = k * (1.0 - pow(k, t)) / d;
                    p = P0Fire.xyz + V0Scale.xyz * s;
                    p.y += g * k / d * (t - s);
                }
                return p;
            }
            void main() {
                vec3 head, tail; // its last tick of flight, as FarSmoke's dots were
                if (Direct == 1) {
                    head = P0Fire.xyz - Eye;
                    tail = head - V0Scale.xyz;
                } else {
                    float t = Now - P0Fire.w;
                    if (t < 0.0 || Now >= End) {
                        gl_Position = vec4(2.0, 2.0, 2.0, 1.0); // off screen: clipped
                        return;
                    }
                    head = at(t) - Eye;
                    tail = at(t - 1.0) - Eye;
                }
                float far = length(head) * MinShare;
                halo = max(1.4 * V0Scale.w, far * 1.5) * Fall.z;
                core = max(0.3 * V0Scale.w, far * 0.5) * Fall.z;
                edge = Fall.w;
                // A camera-facing quad about the streak as seen: its length across the view, plus the halo at each end.
                vec3 mid = (head + tail) * 0.5, view = normalize(mid), axis = head - tail;
                vec3 seen = axis - view * dot(axis, view);
                len = length(seen);
                vec3 along = len > 1e-4 ? seen / len : normalize(cross(view, abs(view.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
                vec3 across = normalize(cross(view, along));
                float r = halo * 0.5;
                local = vec2(Corner.x * 2.0 * r, Corner.y * (len + 2.0 * r) + len * 0.5);
                gl_Position = Mvp * vec4(mid + across * local.x + along * (local.y - len * 0.5), 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform float Gain;
            in vec2 local;
            in float len;
            in float halo;
            in float core;
            in float edge;
            out vec4 fragColor;
            const vec4 HALO_HEAD = vec4(1.0, 0.541, 0.188, 0.502), HALO_TAIL = vec4(1.0, 0.188, 0.063, 0.0);
            const vec4 CORE_HEAD = vec4(1.0, 0.965, 0.816, 1.0), CORE_TAIL = vec4(1.0, 0.627, 0.251, 0.376);
            // The edge (the user's, 2026-12-02): no drawn line, a soft glow at the halo's rim as if that colour's light fell on it.
            const vec3 YELLOW = vec3(1.0, 0.82, 0.22), RED = vec3(1.0, 0.16, 0.08);
            const float EDGE_AT = 0.33, EDGE_SOFT = 0.12, EDGE_GLOW = 0.25;
            void main() {
                float a = clamp(local.y, 0.0, len);             // the nearest point of the streak, from its tail
                float t = len > 0.0 ? 1.0 - a / len : 0.0;      // 0 at its head, 1 at its tail
                float d = length(vec2(local.x, local.y - a));
                float hw = halo * (1.0 - t * 0.6), cw = core * (1.0 - t * 0.5);
                vec4 h = mix(HALO_HEAD, HALO_TAIL, t), c = mix(CORE_HEAD, CORE_TAIL, t);
                float ha = h.a * exp(-16.0 * d * d / (hw * hw)), ca = c.a * exp(-16.0 * d * d / (cw * cw));
                vec3 rim = edge > 0.5 ? RED : YELLOW;
                float on = edge < -0.5 ? 0.0 : 1.0;             // NO_EDGE: a missile's, a jet's
                float x = d / hw;                                // 0 at the middle, ~0.5 where the halo fades out
                h.rgb = mix(h.rgb, rim, smoothstep(0.1, EDGE_AT, x) * on); // the halo's outer part takes the edge's colour
                float ra = on * EDGE_GLOW * (1.0 - t) * exp(-(x - EDGE_AT) * (x - EDGE_AT) / (EDGE_SOFT * EDGE_SOFT));
                if (ha + ca + ra < 0.004) {
                    discard;
                }
                fragColor = vec4((h.rgb * ha + c.rgb * ca + rim * ra) * Gain, 1.0);
            }
            """;
}
