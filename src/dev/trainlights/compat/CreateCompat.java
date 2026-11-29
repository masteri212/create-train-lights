package dev.trainlights.compat;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import dev.trainlights.LampSettings;
import dev.trainlights.TrainLampBlock;
import net.minecraft.nbt.CompoundTag;
import dev.trainlights.client.LampManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.PoseStack;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds lamps on moving Create contraptions (trains, elevators, bearings...) on the client and
 * keeps their lights attached to the moving blocks every frame.
 */
public final class CreateCompat {
    private record Entry(BlockPos localPos, BlockState state, LampSettings settings) {
    }

    /** Lamp blocks per contraption, scanned once (blocks don't change while assembled). */
    private static final Map<Contraption, List<Entry>> CACHE = new HashMap<>();

    private CreateCompat() {
    }

    public static void scanContraptions(ClientLevel level) {
        Set<Contraption> alive = new HashSet<>();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof AbstractContraptionEntity ace) || !ace.isAlive()) {
                continue;
            }
            Contraption contraption = ace.getContraption();
            if (contraption == null) {
                continue;
            }
            alive.add(contraption);
            List<Entry> entries = CACHE.computeIfAbsent(contraption, CreateCompat::scan);
            for (Entry entry : entries) {
                track(ace, entry);
            }
        }
        CACHE.keySet().retainAll(alive);
    }

    private static List<Entry> scan(Contraption contraption) {
        List<Entry> out = new ArrayList<>();
        for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> e : contraption.getBlocks().entrySet()) {
            BlockState state = e.getValue().state();
            if (state.getBlock() instanceof TrainLampBlock block) {
                CompoundTag nbt = e.getValue().nbt();
                CompoundTag settings = nbt != null && nbt.contains("Settings") ? nbt.getCompound("Settings") : null;
                out.add(new Entry(e.getKey(), state, LampSettings.load(settings, block.type)));
            }
        }
        return out;
    }

    private static void track(AbstractContraptionEntity ace, Entry entry) {
        TrainLampBlock block = (TrainLampBlock) entry.state.getBlock();
        Direction facing = entry.state.getValue(TrainLampBlock.FACING);
        // Night mode on a moving train: no ticking block entity there, so decide on the client.
        boolean lit = entry.state.getValue(TrainLampBlock.LIT)
                && (!entry.settings.nightOnly || dev.trainlights.TrainLampBlockEntity.isDark(ace.level()));
        float off = block.style.lensOffset + 0.02F;
        Vector4f localLens = new Vector4f(entry.localPos.getX() + 0.5F + facing.getStepX() * off,
                entry.localPos.getY() + 0.5F + facing.getStepY() * off,
                entry.localPos.getZ() + 0.5F + facing.getStepZ() * off, 1.0F);
        Vector3f localDir = new Vector3f(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Object key = new ContraptionKey(ace.getId(), entry.localPos.asLong());

        LampManager.trackMoving(key, block.type, block.style, entry.settings, lit, (lamp, ignoredPartialTick) -> {
            if (!ace.isAlive()) {
                return false;
            }
            // Exactly the transform Create's contraption renderer uses (ContraptionMatrices), with Create's own
            // partial tick, so the light stays glued to the drawn train instead of jittering.
            float pt = AnimationTickHolder.getPartialTicks();
            PoseStack ps = new PoseStack();
            ace.applyLocalTransforms(ps, pt);
            Vector4f p = ps.last().pose().transform(new Vector4f(localLens));
            Vector3f d = ps.last().normal().transform(new Vector3f(localDir)).normalize();
            lamp.pos.set(Mth.lerp(pt, ace.xOld, ace.getX()) + p.x,
                    Mth.lerp(pt, ace.yOld, ace.getY()) + p.y,
                    Mth.lerp(pt, ace.zOld, ace.getZ()) + p.z);
            lamp.dir.set(d);
            return true;
        });
    }

    private record ContraptionKey(int entityId, long localPos) {
    }

    public static void clear() {
        CACHE.clear();
    }
}
