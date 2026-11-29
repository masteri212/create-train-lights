package dev.trainlights.client;

import dev.trainlights.LampSettings;
import dev.trainlights.LampStyle;
import dev.trainlights.LampType;
import dev.trainlights.TrainLampBlock;
import dev.trainlights.compat.CreateCompat;
import dev.trainlights.compat.SableCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Client-side registry of every lamp: placed blocks, blocks on Sable sub-levels, and blocks on moving Create contraptions.
 */
public final class LampManager {
    /** With Distant Horizons, lamps in unloaded chunks stay glowing up to this distance. */
    private static final double FAR_LAMP_DISTANCE = 2048.0;

    public static final boolean DISTANT_HORIZONS = ModList.get().isLoaded("distanthorizons");
    public static final boolean CREATE = ModList.get().isLoaded("create");

    public static final class Lamp {
        public final Object key;
        public LampType type;
        public LampStyle style = LampStyle.MODERN;
        /** Live reference for placed lamps (screen edits show instantly); a copy for contraption lamps. */
        public LampSettings settings;
        public boolean lit;
        /** Lamp lives in a chunk the client unloaded; kept only for Distant Horizons. */
        public boolean remembered;
        public long lastSeen;

        /** Static lamps: block position (plot-space when on a Sable sub-level). */
        public BlockPos blockPos;
        public Direction facing;

        /** Moving lamps: supplies world-space position/direction per frame. */
        public MovingSource moving;

        public final Vector3d pos = new Vector3d();
        public final Vector3f dir = new Vector3f(0, 0, -1);
        public double distanceSq;

        Lamp(Object key) {
            this.key = key;
        }
    }

    /** World-space placement for a lamp that moves (contraption or sub-level). Returns false if the source is gone. */
    public interface MovingSource {
        boolean update(Lamp lamp, float partialTick);
    }

    private static final Map<Object, Lamp> LAMPS = new HashMap<>();
    private static long tick;
    private static long frame;

    /** Increments once per rendered frame. */
    public static long frame() {
        return frame;
    }

    private LampManager() {
    }

    public static Collection<Lamp> lamps() {
        return Collections.unmodifiableCollection(LAMPS.values());
    }

    // ---------------------------------------------------------------- static (placed) lamps

    public static void trackStatic(BlockPos pos, BlockState state, LampSettings settings) {
        if (!(state.getBlock() instanceof TrainLampBlock block)) {
            return;
        }
        Long key = pos.asLong();
        Lamp lamp = LAMPS.computeIfAbsent(key, Lamp::new);
        lamp.blockPos = pos.immutable();
        lamp.type = block.type;
        lamp.style = block.style;
        lamp.settings = settings;
        lamp.facing = state.getValue(TrainLampBlock.FACING);
        lamp.lit = state.getValue(TrainLampBlock.LIT);
        lamp.remembered = false;
        lamp.lastSeen = tick;
    }

    public static void staticRemoved(BlockPos pos, boolean chunkUnloading) {
        Long key = pos.asLong();
        Lamp lamp = LAMPS.get(key);
        if (lamp == null) {
            return;
        }
        if (chunkUnloading && DISTANT_HORIZONS && lamp.lit && !SableCompat.isOnSubLevel(pos)) {
            // Chunk left render distance but DH still shows the terrain there: keep the lamp glowing.
            lamp.remembered = true;
            return;
        }
        remove(lamp);
    }

    // ---------------------------------------------------------------- moving (contraption) lamps

    public static Lamp trackMoving(Object key, LampType type, LampStyle style, LampSettings settings, boolean lit, MovingSource source) {
        Lamp lamp = LAMPS.computeIfAbsent(key, Lamp::new);
        lamp.type = type;
        lamp.style = style;
        lamp.settings = settings;
        lamp.lit = lit;
        lamp.moving = source;
        lamp.lastSeen = tick;
        return lamp;
    }

    // ---------------------------------------------------------------- lifecycle

    public static void clientTick(ClientLevel level) {
        tick++;
        if (CREATE) {
            CreateCompat.scanContraptions(level);
        }

        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Iterator<Lamp> it = LAMPS.values().iterator();
        while (it.hasNext()) {
            Lamp lamp = it.next();
            boolean drop;
            if (lamp.remembered) {
                if (level.isLoaded(lamp.blockPos)) {
                    // Chunk is back: the block entity takes over, or the lamp was broken while away.
                    drop = !(level.getBlockState(lamp.blockPos).getBlock() instanceof TrainLampBlock);
                } else {
                    drop = cam.distanceToSqr(lamp.pos.x, lamp.pos.y, lamp.pos.z) > FAR_LAMP_DISTANCE * FAR_LAMP_DISTANCE;
                }
            } else {
                drop = tick - lamp.lastSeen > (lamp.moving != null ? 5 : 40);
            }
            if (drop) {
                it.remove();
            }
        }
    }

    private static void remove(Lamp lamp) {
        LAMPS.remove(lamp.key);
    }

    public static void clearAll() {
        LAMPS.clear();
        VoxelGrid.reset();
        if (CREATE) {
            CreateCompat.clear();
        }
    }

    // ---------------------------------------------------------------- per frame

    /** Places every lamp for this frame (moving lamps follow their contraption / ship). */
    public static void updateFrame(Camera camera, float partialTick) {
        frame++;
        Vec3 cam = camera.getPosition();
        Iterator<Lamp> it = LAMPS.values().iterator();
        while (it.hasNext()) {
            Lamp lamp = it.next();
            if (lamp.moving != null) {
                if (!lamp.moving.update(lamp, partialTick)) {
                    it.remove();
                    continue;
                }
            } else {
                placeStatic(lamp, partialTick);
            }
            lamp.distanceSq = cam.distanceToSqr(lamp.pos.x, lamp.pos.y, lamp.pos.z);
        }
    }

    private static void placeStatic(Lamp lamp, float partialTick) {
        Direction f = lamp.facing;
        // Light starts just in front of the lens (its depth depends on the housing style).
        double off = lamp.style.lensOffset + 0.02;
        double x = lamp.blockPos.getX() + 0.5 + f.getStepX() * off;
        double y = lamp.blockPos.getY() + 0.5 + f.getStepY() * off;
        double z = lamp.blockPos.getZ() + 0.5 + f.getStepZ() * off;
        lamp.pos.set(x, y, z);
        lamp.dir.set(f.getStepX(), f.getStepY(), f.getStepZ());
        // Blocks on a Sable ship live in the plot grid; move them to where the ship is drawn.
        SableCompat.toWorld(lamp.blockPos, lamp.pos, lamp.dir, partialTick);
    }

}
