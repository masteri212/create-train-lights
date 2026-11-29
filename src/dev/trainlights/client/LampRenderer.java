package dev.trainlights.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.trainlights.LampSettings;
import dev.trainlights.TrainLights;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Draws the lens glow (visible from far away, also over Distant Horizons LODs) and the soft light cone.
 */
public final class LampRenderer {
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(TrainLights.MODID, "textures/misc/lamp_glow.png");
    private static final ResourceLocation BEAM = ResourceLocation.fromNamespaceAndPath(TrainLights.MODID, "textures/misc/lamp_beam.png");
    private static final int BEAM_SIDES = 18;
    private static final int BEAM_SLICES = 8;

    private LampRenderer() {
    }

    public static void render(PoseStack poseStack, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || LampManager.lamps().isEmpty()) {
            return;
        }
        Vec3 cam = camera.getPosition();
        float skyDarken = mc.level.getSkyDarken(partialTick); // ~1 at noon, ~0.2 at night
        float night = Mth.clamp(1.0F - (skyDarken - 0.2F) / 0.8F, 0.0F, 1.0F);
        double maxDist = mc.gameRenderer.getDepthFar() * 0.95;

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack.Pose pose = poseStack.last();

        // Far lamps must not vanish into vanilla fog (Distant Horizons draws terrain far past it).
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE * 0.5F);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        try {
            RenderType beamType = RenderType.eyes(BEAM);
            VertexConsumer beam = buffers.getBuffer(beamType);
            for (LampManager.Lamp lamp : LampManager.lamps()) {
                if (!lamp.lit || lamp.settings.beamLength <= 0 || lamp.settings.beam <= 0 || lamp.remembered) {
                    continue;
                }
                double reach = lamp.settings.beamLength + 64;
                if (lamp.distanceSq > reach * reach * 16) {
                    continue;
                }
                drawBeam(beam, pose, lamp, cam, 0.35F + 0.65F * night);
            }
            buffers.endBatch(beamType);

            RenderType glowType = RenderType.eyes(GLOW);
            VertexConsumer glow = buffers.getBuffer(glowType);
            Vector3f left = camera.getLeftVector();
            Vector3f up = camera.getUpVector();
            for (LampManager.Lamp lamp : LampManager.lamps()) {
                if (!lamp.lit || lamp.settings.glow <= 0 || lamp.distanceSq > maxDist * maxDist) {
                    continue;
                }
                drawGlow(glow, pose, lamp, cam, left, up, 0.55F + 0.45F * night);
            }
            buffers.endBatch(glowType);
        } finally {
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
        }
    }

    private static void drawGlow(VertexConsumer vc, PoseStack.Pose pose, LampManager.Lamp lamp, Vec3 cam,
                                 Vector3f left, Vector3f up, float strength) {
        LampSettings t = lamp.settings;
        float dx = (float) (cam.x - lamp.pos.x);
        float dy = (float) (cam.y - lamp.pos.y);
        float dz = (float) (cam.z - lamp.pos.z);
        float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 0.01F) {
            return;
        }
        float facing = (lamp.dir.x * dx + lamp.dir.y * dy + lamp.dir.z * dz) / dist;
        if (facing < -0.15F) {
            return; // looking at the back of the housing
        }
        // Brightest when the lamp points at you, like a real headlight.
        float aim = Mth.clamp(facing, 0.0F, 1.0F);
        float intensity = strength * (0.25F + 0.75F * aim * aim);
        // Keep a minimum on-screen size so distant lamps stay visible as a point of light.
        float size = Math.max(t.glow, dist * 0.0055F) * (0.55F + 0.45F * aim);

        float cx = (float) (lamp.pos.x - cam.x) + lamp.dir.x * 0.03F;
        float cy = (float) (lamp.pos.y - cam.y) + lamp.dir.y * 0.03F;
        float cz = (float) (lamp.pos.z - cam.z) + lamp.dir.z * 0.03F;

        int r = (int) (Mth.clamp(t.r() * intensity, 0, 1) * 255);
        int g = (int) (Mth.clamp(t.g() * intensity, 0, 1) * 255);
        int b = (int) (Mth.clamp(t.b() * intensity, 0, 1) * 255);

        float lx = left.x * size, ly = left.y * size, lz = left.z * size;
        float ux = up.x * size, uy = up.y * size, uz = up.z * size;
        vertex(vc, pose, cx + lx + ux, cy + ly + uy, cz + lz + uz, r, g, b, 0, 0);
        vertex(vc, pose, cx + lx - ux, cy + ly - uy, cz + lz - uz, r, g, b, 0, 1);
        vertex(vc, pose, cx - lx - ux, cy - ly - uy, cz - lz - uz, r, g, b, 1, 1);
        vertex(vc, pose, cx - lx + ux, cy - ly + uy, cz - lz + uz, r, g, b, 1, 0);
    }

    private static void drawBeam(VertexConsumer vc, PoseStack.Pose pose, LampManager.Lamp lamp, Vec3 cam, float strength) {
        LampSettings t = lamp.settings;
        Vector3f d = new Vector3f(lamp.dir).normalize();
        Vector3f u = Math.abs(d.y) < 0.95F ? new Vector3f(0, 1, 0).cross(d).normalize() : new Vector3f(1, 0, 0).cross(d).normalize();
        Vector3f v = new Vector3f(d).cross(u).normalize();

        float ox = (float) (lamp.pos.x - cam.x);
        float oy = (float) (lamp.pos.y - cam.y);
        float oz = (float) (lamp.pos.z - cam.z);
        float r0 = 0.22F;
        float spread = (float) Math.tan(Math.toRadians(t.cone * 0.8));

        for (int s = 0; s < BEAM_SLICES; s++) {
            float t0 = (float) s / BEAM_SLICES;
            float t1 = (float) (s + 1) / BEAM_SLICES;
            float a0 = t0 * t.beamLength, a1 = t1 * t.beamLength;
            float rad0 = r0 + a0 * spread, rad1 = r0 + a1 * spread;
            float f0 = t.beam * strength * (1 - t0) * (1 - t0);
            float f1 = t.beam * strength * (1 - t1) * (1 - t1);
            for (int i = 0; i < BEAM_SIDES; i++) {
                double th0 = Math.PI * 2 * i / BEAM_SIDES;
                double th1 = Math.PI * 2 * (i + 1) / BEAM_SIDES;
                float c0 = (float) Math.cos(th0), s0 = (float) Math.sin(th0);
                float c1 = (float) Math.cos(th1), s1 = (float) Math.sin(th1);
                // Corners: (ring0,side0) (ring1,side0) (ring1,side1) (ring0,side1)
                float[] p00 = ring(ox, oy, oz, d, u, v, a0, rad0, c0, s0);
                float[] p10 = ring(ox, oy, oz, d, u, v, a1, rad1, c0, s0);
                float[] p11 = ring(ox, oy, oz, d, u, v, a1, rad1, c1, s1);
                float[] p01 = ring(ox, oy, oz, d, u, v, a0, rad0, c1, s1);
                float e00 = f0 * edgeFade(p00, u, v, c0, s0), e10 = f1 * edgeFade(p10, u, v, c0, s0);
                float e11 = f1 * edgeFade(p11, u, v, c1, s1), e01 = f0 * edgeFade(p01, u, v, c1, s1);
                // Both windings so the cone shows from inside and outside regardless of culling.
                beamVertex(vc, pose, p00, t, e00, 0, t0);
                beamVertex(vc, pose, p10, t, e10, 0, t1);
                beamVertex(vc, pose, p11, t, e11, 1, t1);
                beamVertex(vc, pose, p01, t, e01, 1, t0);

                beamVertex(vc, pose, p01, t, e01, 1, t0);
                beamVertex(vc, pose, p11, t, e11, 1, t1);
                beamVertex(vc, pose, p10, t, e10, 0, t1);
                beamVertex(vc, pose, p00, t, e00, 0, t0);
            }
        }
    }

    private static float[] ring(float ox, float oy, float oz, Vector3f d, Vector3f u, Vector3f v,
                                float along, float radius, float c, float s) {
        float rx = (u.x * c + v.x * s) * radius;
        float ry = (u.y * c + v.y * s) * radius;
        float rz = (u.z * c + v.z * s) * radius;
        return new float[]{ox + d.x * along + rx, oy + d.y * along + ry, oz + d.z * along + rz};
    }

    /** Faces seen head-on are bright, silhouette edges fade out: reads as a soft volume instead of a solid cone. */
    private static float edgeFade(float[] p, Vector3f u, Vector3f v, float c, float s) {
        float nx = u.x * c + v.x * s, ny = u.y * c + v.y * s, nz = u.z * c + v.z * s;
        float len = Mth.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        if (len < 1e-4F) {
            return 1;
        }
        float dot = Math.abs((nx * p[0] + ny * p[1] + nz * p[2]) / len);
        return dot * Mth.sqrt(dot);
    }

    private static void beamVertex(VertexConsumer vc, PoseStack.Pose pose, float[] p, LampSettings t, float k, float uu, float vv) {
        int r = (int) (Mth.clamp(t.r() * k, 0, 1) * 255);
        int g = (int) (Mth.clamp(t.g() * k, 0, 1) * 255);
        int b = (int) (Mth.clamp(t.b() * k, 0, 1) * 255);
        vertex(vc, pose, p[0], p[1], p[2], r, g, b, uu, vv);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int r, int g, int b, float u, float v) {
        vc.addVertex(pose, x, y, z)
                .setColor(r, g, b, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 1, 0);
    }
}
