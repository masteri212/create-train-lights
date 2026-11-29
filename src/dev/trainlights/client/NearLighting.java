package dev.trainlights.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Lights normal (loaded) terrain and entities with the lamps, with block occlusion.
 * Runs after translucent terrain, before the beams/glows and before the first-person hand is drawn.
 */
public final class NearLighting {
    private static Method irisInstance, irisInUse;
    private static boolean irisChecked;

    private NearLighting() {
    }

    public static void render(Camera camera, Matrix4f modelView, Matrix4f projection) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || LightPass.failed() || shaderPackActive()) {
            return;
        }
        Vec3 cam = camera.getPosition();
        double viewDist = mc.options.getEffectiveRenderDistance() * 16.0;

        List<LampManager.Lamp> lamps = new ArrayList<>();
        for (LampManager.Lamp lamp : LampManager.lamps()) {
            if (!lamp.lit || lamp.settings == null) {
                continue;
            }
            double reach = viewDist + lamp.settings.range;
            if (lamp.distanceSq <= reach * reach) {
                lamps.add(lamp);
            }
        }
        if (lamps.isEmpty()) {
            return;
        }
        lamps.sort((a, b) -> Double.compare(a.distanceSq, b.distanceSq));

        VoxelGrid.update(mc.level, cam.x, cam.y, cam.z);

        Matrix4f inv = new Matrix4f(projection).mul(modelView).invert();
        RenderTarget main = mc.getMainRenderTarget();
        LightPass.draw(main.getColorTextureId(), main.getDepthTextureId(), inv, false, false,
                0.0F, (float) viewDist, true, lamps, cam);
    }

    /** With an Iris shaderpack on, the main framebuffer isn't the final image; leave lighting to the pack. */
    private static boolean shaderPackActive() {
        try {
            if (!irisChecked) {
                irisChecked = true;
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisInstance = api.getMethod("getInstance");
                irisInUse = api.getMethod("isShaderPackInUse");
            }
            if (irisInstance == null) {
                return false;
            }
            return (Boolean) irisInUse.invoke(irisInstance.invoke(null));
        } catch (Throwable t) {
            irisInstance = null;
            return false;
        }
    }
}
