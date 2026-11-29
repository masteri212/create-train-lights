package dev.trainlights.compat;

import dev.ryanhcode.sable.companion.ClientSubLevelAccess;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Sable (Create Aeronautics ships) stores ship blocks in a far-away "plot grid" and draws them at the ship's pose.
 * Sable Companion is bundled in this jar; without Sable installed it reports that nothing is on a sub-level.
 */
public final class SableCompat {
    private static boolean broken;
    private static final Vector3d TMP = new Vector3d();

    private SableCompat() {
    }

    /** Moves a plot-space position/direction to where the ship is rendered this frame. No-op for normal blocks. */
    public static void toWorld(BlockPos blockPos, Vector3d pos, Vector3f dir, float partialTick) {
        if (broken) {
            return;
        }
        try {
            ClientSubLevelAccess sub = SableCompanion.INSTANCE.getContainingClient(blockPos);
            if (sub == null) {
                return;
            }
            Pose3dc pose = sub.renderPose(partialTick);
            pose.transformPosition(pos, pos);
            TMP.set(dir.x, dir.y, dir.z);
            pose.transformNormal(TMP, TMP);
            TMP.normalize();
            dir.set((float) TMP.x, (float) TMP.y, (float) TMP.z);
        } catch (Throwable t) {
            broken = true;
        }
    }

    /** Distance that accounts for either point being on a Sable ship. Safe on both sides. */
    public static double distanceSq(net.minecraft.world.level.Level level, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b) {
        if (!broken) {
            try {
                return SableCompanion.INSTANCE.distanceSquaredWithSubLevels(level, a, b);
            } catch (Throwable t) {
                broken = true;
            }
        }
        return a.distanceToSqr(b);
    }

    public static boolean isOnSubLevel(BlockPos blockPos) {
        if (broken || Minecraft.getInstance().level == null) {
            return false;
        }
        try {
            return SableCompanion.INSTANCE.isInPlotGrid(Minecraft.getInstance().level, blockPos);
        } catch (Throwable t) {
            broken = true;
            return false;
        }
    }
}
