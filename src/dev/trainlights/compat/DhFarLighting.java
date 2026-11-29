package dev.trainlights.compat;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthDirection;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthRange;
import com.seibel.distanthorizons.api.enums.config.EDhApiRenderingApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderProxy;
import com.seibel.distanthorizons.api.methods.events.DhApiEventRegister;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeApplyShaderRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import dev.trainlights.client.LampManager;
import dev.trainlights.client.LightPass;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;


/**
 * Lights Distant Horizons terrain: runs the shared {@link LightPass} on DH's LOD colour/depth textures just before
 * DH composites them onto the screen. No occlusion out there (no block data).
 */
public final class DhFarLighting extends DhApiBeforeApplyShaderRenderEvent {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean failed;
    private static long lastFrame = -1;


    public static void register() {
        DhApiEventRegister.on(DhApiBeforeApplyShaderRenderEvent.class, new DhFarLighting());
        LOGGER.info("[Train Lights] Distant Horizons far lighting enabled");
    }

    @Override
    public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
        if (failed) {
            return;
        }
        try {
            render(event.value);
        } catch (Throwable t) {
            failed = true;
            LOGGER.error("[Train Lights] Far lighting disabled after an error", t);
        }
    }

    private static void render(DhApiRenderParam param) {
        if (param == null || param.renderPass == EDhApiRenderPass.TRANSPARENT) {
            return;
        }
        long frame = LampManager.frame();
        if (frame == lastFrame) {
            return; // once per frame
        }
        IDhApiRenderProxy proxy = DhApi.Delayed.renderProxy;
        if (proxy == null || proxy.getRenderingApi() != EDhApiRenderingApi.OPEN_GL) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cam = camera.getPosition();

        // Gather lamps (camera-relative), nearest first.
        List<LampManager.Lamp> lamps = new ArrayList<>();
        for (LampManager.Lamp lamp : LampManager.lamps()) {
            if (lamp.lit && lamp.settings != null && lamp.settings.farLighting) {
                lamps.add(lamp);
            }
        }
        if (lamps.isEmpty()) {
            return;
        }
        lamps.sort((a, b) -> Double.compare(a.distanceSq, b.distanceSq));

        DhApiResult<Integer> colorRes = proxy.getDhColorTextureGlId();
        DhApiResult<Integer> depthRes = proxy.getDhDepthTextureGlId();
        if (!colorRes.success || !depthRes.success || colorRes.payload == null || depthRes.payload == null) {
            return;
        }
        int colorTex = colorRes.payload;
        int depthTex = depthRes.payload;

        Matrix4f mvp = toJoml(param.dhMvmProjMatrix, camera);
        if (mvp == null) {
            return;
        }
        lastFrame = frame;
        LightPass.draw(colorTex, depthTex, new Matrix4f(mvp).invert(),
                proxy.getDepthRange() == EDhApiDepthRange.ZERO_TO_POS_ONE,
                proxy.getDepthDirection() == EDhApiDepthDirection.REVERSE_Z,
                0.0F, Float.MAX_VALUE, false, lamps, cam);
    }

    /**
     * DhApiMat4f names its fields mRC but the storage order isn't documented. Read it both ways and keep the one that
     * puts a point straight ahead of the camera in the middle of the screen.
     */
    private static Matrix4f toJoml(DhApiMat4f m, Camera camera) {
        if (m == null) {
            return null;
        }
        // Row-major reading: field mRC is row R, column C. JOML's constructor takes columns.
        Matrix4f rowMajor = new Matrix4f(
                m.m00, m.m10, m.m20, m.m30,
                m.m01, m.m11, m.m21, m.m31,
                m.m02, m.m12, m.m22, m.m32,
                m.m03, m.m13, m.m23, m.m33);
        Matrix4f colMajor = new Matrix4f(
                m.m00, m.m01, m.m02, m.m03,
                m.m10, m.m11, m.m12, m.m13,
                m.m20, m.m21, m.m22, m.m23,
                m.m30, m.m31, m.m32, m.m33);
        Vector3f look = camera.getLookVector();
        Vector4f p = new Vector4f(look.x * 64, look.y * 64, look.z * 64, 1);
        return centred(rowMajor, p) <= centred(colMajor, p) ? rowMajor : colMajor;
    }

    private static float centred(Matrix4f m, Vector4f p) {
        Vector4f c = m.transform(new Vector4f(p));
        if (c.w <= 1e-4F) {
            return Float.MAX_VALUE;
        }
        return Math.abs(c.x / c.w) + Math.abs(c.y / c.w);
    }

}
