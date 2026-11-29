package dev.trainlights.client;

import com.mojang.logging.LogUtils;
import dev.trainlights.LampSettings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;

import static org.lwjgl.opengl.GL33.*;

/**
 * Screen-space spotlight pass. Reads a depth texture, rebuilds each pixel's camera-relative position and adds lamp
 * light to a colour texture through blending, so the existing (lit) colour acts as albedo:
 * pass 1  result = dst * (1 + light * GAIN)   (blend DST_COLOR, ONE)
 * pass 2  result = dst + light * AMBIENT        (blend ONE, ONE) so pitch-black surfaces still pick up some light.
 * Optional occlusion marches a ray through {@link VoxelGrid} towards each lamp.
 */
public final class LightPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int MAX_LIGHTS = 64;
    private static final float GAIN = 1.6F;
    private static final float AMBIENT = 0.06F;

    private static boolean failed;
    private static int program, vao, fbo;
    private static int uDepth, uGrid, uInvMvp, uZeroToOne, uReverse, uCount, uPos, uDir, uCol, uMode, uScale,
            uMinDist, uMaxDist, uOcclusion, uGridOrigin, uGridSize;

    private static final FloatBuffer MAT = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer POS = BufferUtils.createFloatBuffer(MAX_LIGHTS * 4);
    private static final FloatBuffer DIR = BufferUtils.createFloatBuffer(MAX_LIGHTS * 4);
    private static final FloatBuffer COL = BufferUtils.createFloatBuffer(MAX_LIGHTS * 4);
    private static final IntBuffer VIEWPORT = BufferUtils.createIntBuffer(16);

    private LightPass() {
    }

    public static boolean failed() {
        return failed;
    }

    /**
     * @param lamps  lamps to apply, nearest first (at most MAX_LIGHTS are used)
     * @param occlusion use the voxel grid (must have been updated this frame)
     */
    public static void draw(int colorTex, int depthTex, Matrix4f invViewProj, boolean zeroToOne, boolean reverseZ,
                            float minDist, float maxDist, boolean occlusion, List<LampManager.Lamp> lamps, Vec3 cam) {
        if (failed || lamps.isEmpty()) {
            return;
        }
        if (program == 0 && !setup()) {
            return;
        }

        int count = 0;
        POS.clear();
        DIR.clear();
        COL.clear();
        for (LampManager.Lamp lamp : lamps) {
            if (count >= MAX_LIGHTS) {
                break;
            }
            LampSettings s = lamp.settings;
            POS.put((float) (lamp.pos.x - cam.x)).put((float) (lamp.pos.y - cam.y)).put((float) (lamp.pos.z - cam.z)).put(s.range);
            float outer = (float) Math.cos(Math.toRadians(s.cone));
            float inner = (float) Math.cos(Math.toRadians(Math.max(0.0F, s.cone - Math.max(0.5F, s.softness))));
            DIR.put(lamp.dir.x).put(lamp.dir.y).put(lamp.dir.z).put(outer);
            COL.put(s.r() * s.brightness).put(s.g() * s.brightness).put(s.b() * s.brightness).put(inner);
            count++;
        }
        POS.flip();
        DIR.flip();
        COL.flip();

        // ---- save GL state; everything is restored exactly so Minecraft's cached GL state stays valid
        int prevDrawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int prevReadFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        VIEWPORT.clear();
        glGetIntegerv(GL_VIEWPORT, VIEWPORT);
        int vx = VIEWPORT.get(0), vy = VIEWPORT.get(1), vw = VIEWPORT.get(2), vh = VIEWPORT.get(3);
        int prevProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int prevVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int prevActive = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int prevTex0 = glGetInteger(GL_TEXTURE_BINDING_2D);
        glActiveTexture(GL_TEXTURE1);
        int prevTex1_3d = glGetInteger(GL_TEXTURE_BINDING_3D);
        glActiveTexture(GL_TEXTURE0);
        boolean blend = glIsEnabled(GL_BLEND);
        int srcRgb = glGetInteger(GL_BLEND_SRC_RGB), dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        int eqRgb = glGetInteger(GL_BLEND_EQUATION_RGB), eqA = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
        boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean cull = glIsEnabled(GL_CULL_FACE);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);

        try {
            glBindTexture(GL_TEXTURE_2D, colorTex);
            int w = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH);
            int h = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
            if (w <= 0 || h <= 0) {
                return;
            }
            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTex, 0);
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                return;
            }
            glViewport(0, 0, w, h);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glDisable(GL_CULL_FACE);
            glDisable(GL_SCISSOR_TEST);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);

            glUseProgram(program);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_3D, occlusion ? VoxelGrid.texture() : 0);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, depthTex);
            glUniform1i(uDepth, 0);
            glUniform1i(uGrid, 1);
            MAT.clear();
            invViewProj.get(MAT);
            glUniformMatrix4fv(uInvMvp, false, MAT);
            glUniform1i(uZeroToOne, zeroToOne ? 1 : 0);
            glUniform1i(uReverse, reverseZ ? 1 : 0);
            glUniform1i(uCount, count);
            glUniform4fv(uPos, POS);
            glUniform4fv(uDir, DIR);
            glUniform4fv(uCol, COL);
            glUniform1f(uMinDist, minDist);
            glUniform1f(uMaxDist, maxDist);
            glUniform1i(uOcclusion, occlusion && VoxelGrid.texture() != 0 ? 1 : 0);
            glUniform3f(uGridOrigin, (float) (VoxelGrid.originX() - cam.x), (float) (VoxelGrid.originY() - cam.y), (float) (VoxelGrid.originZ() - cam.z));
            glUniform1i(uGridSize, VoxelGrid.SIZE);
            glBindVertexArray(vao);

            // Pass 1: multiply existing colour (acts as albedo)
            glBlendFuncSeparate(GL_DST_COLOR, GL_ONE, GL_ZERO, GL_ONE);
            glUniform1i(uMode, 0);
            glUniform1f(uScale, GAIN);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            // Pass 2: small additive term
            glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
            glUniform1i(uMode, 1);
            glUniform1f(uScale, AMBIENT);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } catch (Throwable t) {
            failed = true;
            LOGGER.error("[Train Lights] Light pass disabled after an error", t);
        } finally {
            glBindVertexArray(prevVao);
            glUseProgram(prevProgram);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_3D, prevTex1_3d);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, prevTex0);
            glActiveTexture(prevActive);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, prevReadFbo);
            glViewport(vx, vy, vw, vh);
            glBlendEquationSeparate(eqRgb, eqA);
            glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
            if (blend) glEnable(GL_BLEND); else glDisable(GL_BLEND);
            if (depthTest) glEnable(GL_DEPTH_TEST); else glDisable(GL_DEPTH_TEST);
            glDepthMask(depthMask);
            if (cull) glEnable(GL_CULL_FACE); else glDisable(GL_CULL_FACE);
            if (scissor) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
        }
    }

    private static boolean setup() {
        int vs = compile(GL_VERTEX_SHADER, """
                #version 330 core
                out vec2 uv;
                void main() {
                    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                    uv = p;
                    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
                }
                """);
        int fs = compile(GL_FRAGMENT_SHADER, """
                #version 330 core
                #define MAX_LIGHTS %d
                #define MAX_STEPS 240
                in vec2 uv;
                out vec4 fragColor;
                uniform sampler2D Depth;
                uniform sampler3D Grid;
                uniform mat4 InvMvp;
                uniform int ZeroToOne;
                uniform int Reverse;
                uniform int Count;
                uniform int Mode;
                uniform float Scale;
                uniform float MinDist;
                uniform float MaxDist;
                uniform int Occlusion;
                uniform vec3 GridOrigin;  // camera-relative position of the grid's min corner
                uniform int GridSize;
                uniform vec4 LPos[MAX_LIGHTS]; // xyz camera-relative, w range
                uniform vec4 LDir[MAX_LIGHTS]; // xyz direction, w cos(outer)
                uniform vec4 LCol[MAX_LIGHTS]; // rgb * brightness, w cos(inner)

                vec3 viewPos(vec2 st, float d) {
                    float z = ZeroToOne == 1 ? d : d * 2.0 - 1.0;
                    vec4 p = InvMvp * vec4(st * 2.0 - 1.0, z, 1.0);
                    return p.xyz / p.w;
                }

                // 3D DDA through the solid-block grid. 0 = blocked, 1 = clear (or ray left the grid).
                float visibility(vec3 from, vec3 to) {
                    vec3 s = from - GridOrigin;
                    vec3 e = to - GridOrigin;
                    vec3 delta = e - s;
                    float len = length(delta);
                    if (len < 0.001) return 1.0;
                    vec3 dir = delta / len;
                    ivec3 cell = ivec3(floor(s));
                    ivec3 stepDir = ivec3(sign(dir));
                    vec3 invAbs = 1.0 / max(abs(dir), vec3(1e-5));
                    vec3 cellF = vec3(cell);
                    vec3 tMax;
                    tMax.x = dir.x >= 0.0 ? (cellF.x + 1.0 - s.x) * invAbs.x : (s.x - cellF.x) * invAbs.x;
                    tMax.y = dir.y >= 0.0 ? (cellF.y + 1.0 - s.y) * invAbs.y : (s.y - cellF.y) * invAbs.y;
                    tMax.z = dir.z >= 0.0 ? (cellF.z + 1.0 - s.z) * invAbs.z : (s.z - cellF.z) * invAbs.z;
                    ivec3 size = ivec3(GridSize);
                    for (int i = 0; i < MAX_STEPS; i++) {
                        if (any(lessThan(cell, ivec3(0))) || any(greaterThanEqual(cell, size))) break;
                        if (i > 0 && texelFetch(Grid, cell, 0).r > 0.5) return 0.0;
                        if (tMax.x < tMax.y && tMax.x < tMax.z) {
                            if (tMax.x >= len) break;
                            tMax.x += invAbs.x; cell.x += stepDir.x;
                        } else if (tMax.y < tMax.z) {
                            if (tMax.y >= len) break;
                            tMax.y += invAbs.y; cell.y += stepDir.y;
                        } else {
                            if (tMax.z >= len) break;
                            tMax.z += invAbs.z; cell.z += stepDir.z;
                        }
                    }
                    return 1.0;
                }

                void main() {
                    float d = texture(Depth, uv).r;
                    bool sky = Reverse == 1 ? d <= 0.0 : d >= 1.0;
                    vec3 pos = viewPos(uv, d);
                    vec3 n = normalize(cross(dFdx(pos), dFdy(pos)));
                    if (sky) discard;
                    float camDist = length(pos);
                    if (camDist < MinDist || camDist > MaxDist) discard;
                    if (dot(n, -pos) < 0.0) n = -n;

                    vec3 light = vec3(0.0);
                    for (int i = 0; i < Count; i++) {
                        vec3 off = LPos[i].xyz - pos;
                        float dist = length(off);
                        float range = LPos[i].w;
                        if (dist > range || dist < 1e-3) continue;
                        vec3 L = off / dist;
                        float spot = smoothstep(LDir[i].w, LCol[i].w, dot(-L, LDir[i].xyz));
                        if (spot <= 0.0) continue;
                        float att = 1.0 - dist / range;
                        att *= att;
                        float ndl = dot(n, L);
                        if (ndl <= 0.0) continue; // surface faces away from the lamp
                        float diffuse = ndl * 0.8 + 0.2;
                        float k = spot * att * diffuse;
                        if (k < 0.002) continue;
                        if (Occlusion == 1) {
                            k *= visibility(pos + n * 0.05, LPos[i].xyz);
                            if (k <= 0.0) continue;
                        }
                        light += LCol[i].rgb * k;
                    }
                    if (Mode == 0) {
                        fragColor = vec4(light * Scale, 0.0);
                    } else {
                        fragColor = vec4(light * Scale, 0.0);
                    }
                }
                """.formatted(MAX_LIGHTS));
        if (vs == 0 || fs == 0) {
            failed = true;
            return false;
        }
        program = glCreateProgram();
        glAttachShader(program, vs);
        glAttachShader(program, fs);
        glLinkProgram(program);
        glDeleteShader(vs);
        glDeleteShader(fs);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
            LOGGER.error("[Train Lights] Light pass shader link failed: {}", glGetProgramInfoLog(program));
            glDeleteProgram(program);
            program = 0;
            failed = true;
            return false;
        }
        uDepth = glGetUniformLocation(program, "Depth");
        uGrid = glGetUniformLocation(program, "Grid");
        uInvMvp = glGetUniformLocation(program, "InvMvp");
        uZeroToOne = glGetUniformLocation(program, "ZeroToOne");
        uReverse = glGetUniformLocation(program, "Reverse");
        uCount = glGetUniformLocation(program, "Count");
        uMode = glGetUniformLocation(program, "Mode");
        uScale = glGetUniformLocation(program, "Scale");
        uMinDist = glGetUniformLocation(program, "MinDist");
        uMaxDist = glGetUniformLocation(program, "MaxDist");
        uOcclusion = glGetUniformLocation(program, "Occlusion");
        uGridOrigin = glGetUniformLocation(program, "GridOrigin");
        uGridSize = glGetUniformLocation(program, "GridSize");
        uPos = glGetUniformLocation(program, "LPos");
        uDir = glGetUniformLocation(program, "LDir");
        uCol = glGetUniformLocation(program, "LCol");
        vao = glGenVertexArrays();
        fbo = glGenFramebuffers();
        LOGGER.info("[Train Lights] Light pass ready");
        return true;
    }

    private static int compile(int type, String src) {
        int s = glCreateShader(type);
        glShaderSource(s, src);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) == GL_FALSE) {
            LOGGER.error("[Train Lights] Light pass shader compile failed: {}", glGetShaderInfoLog(s));
            glDeleteShader(s);
            return 0;
        }
        return s;
    }
}
