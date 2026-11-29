package rafasconquest.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import org.joml.Vector3f;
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

/**
 * HighFleet's fire pillars, drawn instanced in one call: each a quad stretched along its nozzle's exhaust and turned
 * about it to face the camera, burning in the shader (a white-hot core in an orange body, flickering and fraying to
 * its tip), added onto what is behind it; and a soft glow at each nozzle's mouth, so a pillar seen end on still burns.
 */
final class ThrusterFlames {
    /**
     * Records a frame at most, and how many of them far craft may fill: they are drawn first, and at 4096 a few far
     * Karvels (243 thrusters, two records each) left the player's own ship none (the user's, 2026-11-29: its fire vanished).
     */
    static final int MAX = 16384, FAR_MAX = MAX - 4096;
    /** A record: start x y z (from the camera), width; axis x y z (its whole length), kind (0 pillar, 1 glow); heat, afterburner, seed, throttle. */
    private static final int BYTES = 48;
    private static ByteBuffer records;
    private static int count;
    private static int program = -1, vao, buffer, mvp, right, up, time;
    private static boolean usable = true;
    private static final long START = System.nanoTime();

    private ThrusterFlames() {
    }

    /** A pillar from (x, y, z), camera-relative, along (ax, ay, az) (its full length), {@code width} wide at its mouth. */
    static void pillar(float x, float y, float z, float ax, float ay, float az, float width, float heat, float burn, float seed, float throttle) {
        put(x, y, z, width, ax, ay, az, 0, heat, burn, seed, throttle);
    }

    /** Whether far craft have used their share of this frame's records. */
    static boolean farFull() {
        return count >= FAR_MAX;
    }

    /** A soft glow {@code size} across at (x, y, z), camera-relative. */
    static void glow(float x, float y, float z, float size, float heat, float burn, float throttle) {
        put(x, y, z, size, 0, 0, 0, 1, heat, burn, 0, throttle);
    }

    private static void put(float x, float y, float z, float w, float ax, float ay, float az, float kind, float heat, float burn, float seed, float throttle) {
        if (count >= MAX) {
            return;
        }
        if (records == null) {
            records = MemoryUtil.memAlloc(MAX * BYTES);
        }
        int at = count++ * BYTES;
        records.putFloat(at, x).putFloat(at + 4, y).putFloat(at + 8, z).putFloat(at + 12, w);
        records.putFloat(at + 16, ax).putFloat(at + 20, ay).putFloat(at + 24, az).putFloat(at + 28, kind);
        records.putFloat(at + 32, heat).putFloat(at + 36, burn).putFloat(at + 40, seed).putFloat(at + 44, throttle);
    }

    /** Draws this frame's pillars and glows, then forgets them. */
    static void render(Matrix4f pose, Camera camera) {
        int n = count;
        count = 0;
        if (n == 0 || !ready()) {
            return;
        }
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE); // fire adds light
        RenderSystem.depthMask(false);
        GlStateManager._glUseProgram(program);
        Matrix4f m = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(pose);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer values = stack.mallocFloat(16);
            m.get(values);
            GL20.glUniformMatrix4fv(mvp, false, values);
        }
        Vector3f left = camera.getLeftVector(), upward = camera.getUpVector();
        GL20.glUniform3f(right, -left.x, -left.y, -left.z);
        GL20.glUniform3f(up, upward.x, upward.y, upward.z);
        GL20.glUniform1f(time, (float) ((System.nanoTime() - START) % 3_600_000_000_000L / 1e9));
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, records.limit(n * BYTES), GL15.GL_STREAM_DRAW);
        records.clear();
        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 6, n);
        GlStateManager._glUseProgram(oldProgram);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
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
        String[] names = {"Corner", "StartWidth", "AxisKind", "Look"};
        for (int a = 0; a < names.length; a++) {
            GL20.glBindAttribLocation(p, a, names[a]);
        }
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            RafasConquest.LOGGER.error("[thrusters] flame shader didn't link: {}", GL20.glGetProgramInfoLog(p));
            GL20.glDeleteProgram(p);
            usable = false;
            return false;
        }
        mvp = GL20.glGetUniformLocation(p, "Mvp");
        right = GL20.glGetUniformLocation(p, "Right");
        up = GL20.glGetUniformLocation(p, "Up");
        time = GL20.glGetUniformLocation(p, "Time");
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        vao = GlStateManager._glGenVertexArrays();
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, GlStateManager._glGenBuffers());
        // x across (-1 to 1), y along (0 mouth, 1 tip)
        float[] corners = {-1, 0, 1, 0, 1, 1, -1, 0, 1, 1, -1, 1};
        ByteBuffer data = MemoryUtil.memAlloc(corners.length * 4);
        data.asFloatBuffer().put(corners);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(data);
        FigureBatches.floats(0, 2, 8, 0, false);
        buffer = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        FigureBatches.floats(1, 4, BYTES, 0, true);
        FigureBatches.floats(2, 4, BYTES, 16, true);
        FigureBatches.floats(3, 4, BYTES, 32, true);
        GlStateManager._glBindVertexArray(oldVao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        BufferUploader.invalidate();
        program = p;
        RafasConquest.LOGGER.info("[thrusters] drawing fire pillars instanced");
        return true;
    }

    // shortcut: unfogged, as FarSmoke; fog it if far pillars burn too bright through haze.
    private static final String VERTEX = """
            #version 150
            in vec2 Corner;
            in vec4 StartWidth;
            in vec4 AxisKind;
            in vec4 Look;
            uniform mat4 Mvp;
            uniform vec3 Right;
            uniform vec3 Up;
            out vec2 uv;
            out vec4 look;
            flat out float kind;
            void main() {
                kind = AxisKind.w;
                look = Look;
                uv = Corner;
                vec3 p;
                if (kind > 0.5) {
                    p = StartWidth.xyz + (Right * Corner.x + Up * (Corner.y * 2.0 - 1.0)) * StartWidth.w * 0.5;
                } else {
                    // A little behind the mouth, so the pillar meets its nozzle with no seam.
                    vec3 c = StartWidth.xyz + AxisKind.xyz * (Corner.y * 1.06 - 0.06);
                    vec3 side = cross(AxisKind.xyz, c); // the camera is at the origin
                    float l = length(side);
                    side = l > 1e-5 ? side / l : Right;
                    p = c + side * Corner.x * StartWidth.w * 0.5 * mix(0.8, 1.8, Corner.y);
                }
                gl_Position = Mvp * vec4(p, 1.0);
            }
            """;
    private static final String FRAGMENT = """
            #version 150
            uniform float Time;
            in vec2 uv;
            in vec4 look;
            flat in float kind;
            out vec4 fragColor;
            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }
            float noise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
            }
            void main() {
                float heat = look.x, burn = look.y, seed = look.z, throttle = look.w;
                vec3 hot = mix(vec3(1.0, 0.93, 0.75), vec3(0.85, 0.92, 1.0), burn); // the afterburner burns bluer
                vec3 body = mix(vec3(1.0, 0.48, 0.12), vec3(1.0, 0.72, 0.45), burn);
                body = mix(body, vec3(1.0, 0.2, 0.05), heat); // overheating, redder
                float strength = min(1.0, throttle * 1.5 + 0.15);
                if (kind > 0.5) {
                    vec2 q = vec2(uv.x, uv.y * 2.0 - 1.0);
                    float r2 = dot(q, q);
                    fragColor = vec4(mix(body, hot, exp(-r2 * 18.0)), exp(-r2 * 5.0) * strength);
                } else {
                    float x = abs(uv.x), v = clamp(uv.y, 0.0, 1.0);
                    float n = 0.65 * noise(vec2(uv.x * 3.0 + seed, v * 7.0 - Time * 14.0 + seed * 3.0))
                            + 0.35 * noise(vec2(uv.x * 7.0 - seed, v * 16.0 - Time * 25.0));
                    float edge = (1.0 - v * 0.55) * (0.75 + 0.5 * n);
                    float outer = 1.0 - smoothstep(edge * 0.35, edge, x);
                    float coreWidth = 0.35 * (1.0 - v) * (0.8 + 0.4 * n) + 0.001;
                    float core = (1.0 - smoothstep(0.0, coreWidth, x)) * (1.0 - smoothstep(0.0, 0.55, v));
                    float fade = 1.0 - smoothstep(0.35 + 0.3 * n, 1.0, v);
                    float a = max(outer * (0.55 + 0.45 * n), core) * fade;
                    fragColor = vec4(mix(body, hot, core), clamp(a, 0.0, 1.0) * strength);
                }
                if (fragColor.a < 0.004) {
                    discard;
                }
            }
            """;
}
