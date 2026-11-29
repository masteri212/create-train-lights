package dev.trainlights;

// Housing shapes for each lamp style. Keep in sync with the block models (style_*.json).

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.Block;

import java.util.EnumMap;
import java.util.Map;

/** Lamp housing shapes. Boxes are in pixels for a lamp facing north (light toward -Z). */
public enum LampStyle {
    MODERN(8.99F, new float[][]{{3F, 3F, 9F, 13F, 13F, 16F}, {2.5F, 13F, 7F, 13.5F, 14F, 16F}}),
    LANTERN(8.5F, new float[][]{{4F, 3F, 9F, 12F, 12F, 16F}, {3F, 12F, 8F, 13F, 13F, 16F}, {6.5F, 13F, 11F, 9.5F, 15F, 14F}, {6F, 15F, 10.5F, 10F, 16F, 14.5F}, {5F, 2F, 10F, 11F, 3F, 16F}, {4F, 3F, 8F, 4.75F, 12F, 9F}, {11.25F, 3F, 8F, 12F, 12F, 9F}, {4.75F, 3F, 8F, 11.25F, 4F, 9F}, {4.75F, 11F, 8F, 11.25F, 12F, 9F}}),
    FLAT(12.99F, new float[][]{{2F, 2F, 14F, 14F, 14F, 16F}, {4F, 4F, 13F, 12F, 12F, 14F}, {3F, 12F, 11F, 13F, 13F, 14F}});

    /** Housing boxes in pixels, facing north. Used for collision and for copycat housing quads. */
    public final float[][] boxes;
    /** Lens plane offset from the block centre along the facing direction, in blocks. */
    public final float lensOffset;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    LampStyle(float lensZ, float[][] boxes) {
        this.boxes = boxes;
        this.lensOffset = (8.0F - lensZ) / 16.0F;
        for (Direction d : Direction.values()) {
            VoxelShape shape = Shapes.empty();
            for (float[] b : boxes) {
                float[] r = rotate(b, d);
                shape = Shapes.or(shape, Block.box(r[0], r[1], r[2], r[3], r[4], r[5]));
            }
            shapes.put(d, shape.optimize());
        }
    }

    public VoxelShape shape(Direction facing) {
        return shapes.get(facing);
    }

    /** Blockstate rotation for a facing: {x, y} in degrees (matches the generated blockstate files). */
    public static int[] modelRotation(Direction d) {
        return switch (d) {
            case NORTH -> new int[]{0, 0};
            case EAST -> new int[]{0, 90};
            case SOUTH -> new int[]{0, 180};
            case WEST -> new int[]{0, 270};
            case UP -> new int[]{270, 0};
            case DOWN -> new int[]{90, 0};
        };
    }

    /** Same rotations as the blockstate file: east y90, south y180, west y270, up x270, down x90. */
    private static float[] rotate(float[] b, Direction d) {
        float[] p = corner(b[0], b[1], b[2], d);
        float[] q = corner(b[3], b[4], b[5], d);
        return new float[]{Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.min(p[2], q[2]),
                Math.max(p[0], q[0]), Math.max(p[1], q[1]), Math.max(p[2], q[2])};
    }

    private static float[] corner(float x, float y, float z, Direction d) {
        return switch (d) {
            case NORTH -> new float[]{x, y, z};
            case EAST -> new float[]{16 - z, y, x};
            case SOUTH -> new float[]{16 - x, y, 16 - z};
            case WEST -> new float[]{z, y, 16 - x};
            case DOWN -> new float[]{x, z, 16 - y};
            case UP -> new float[]{x, 16 - z, y};
        };
    }
}
