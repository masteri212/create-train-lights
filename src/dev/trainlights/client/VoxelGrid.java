package dev.trainlights.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33.*;

/**
 * Occupancy grid of solid blocks around the camera (SECTIONS^3 chunk sections), uploaded as an R8 3D texture.
 * Used by the light pass to stop light at walls. Refreshed a few sections per frame and shifted as the camera moves.
 */
public final class VoxelGrid {
    public static final int SECTIONS = 8;
    public static final int SIZE = SECTIONS * 16; // 128 blocks per axis
    private static final int SECTIONS_PER_FRAME = 24;

    private static int texture;
    private static final byte[] DATA = new byte[SIZE * SIZE * SIZE];
    private static final ByteBuffer UPLOAD = BufferUtils.createByteBuffer(16 * 16 * 16);
    /** Grid origin in section coordinates (min corner). */
    private static int ox = Integer.MIN_VALUE, oy, oz;
    private static int cursor;
    private static ClientLevel lastLevel;

    private VoxelGrid() {
    }

    public static int texture() {
        return texture;
    }

    /** World block coordinate of the grid's min corner. */
    public static int originX() {
        return ox << 4;
    }

    public static int originY() {
        return oy << 4;
    }

    public static int originZ() {
        return oz << 4;
    }

    public static void update(ClientLevel level, double camX, double camY, double camZ) {
        if (texture == 0) {
            texture = glGenTextures();
            int prev = glGetInteger(GL_TEXTURE_BINDING_3D);
            glBindTexture(GL_TEXTURE_3D, texture);
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexImage3D(GL_TEXTURE_3D, 0, GL_R8, SIZE, SIZE, SIZE, 0, GL_RED, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            glBindTexture(GL_TEXTURE_3D, prev);
        }

        int cx = SectionPos.blockToSectionCoord(camX);
        int cy = SectionPos.blockToSectionCoord(camY);
        int cz = SectionPos.blockToSectionCoord(camZ);
        int wantX = cx - SECTIONS / 2, wantY = cy - SECTIONS / 2, wantZ = cz - SECTIONS / 2;

        if (level != lastLevel || ox == Integer.MIN_VALUE) {
            lastLevel = level;
            ox = wantX;
            oy = wantY;
            oz = wantZ;
            java.util.Arrays.fill(DATA, (byte) 0);
            rebuildAll(level);
            return;
        }
        if (Math.abs(wantX - ox) >= 2 || Math.abs(wantY - oy) >= 2 || Math.abs(wantZ - oz) >= 2) {
            shift(level, wantX, wantY, wantZ);
        }

        // Round-robin refresh so block changes show up within a fraction of a second.
        int total = SECTIONS * SECTIONS * SECTIONS;
        for (int i = 0; i < SECTIONS_PER_FRAME; i++) {
            int idx = cursor++ % total;
            int gx = idx % SECTIONS, gy = (idx / SECTIONS) % SECTIONS, gz = idx / (SECTIONS * SECTIONS);
            fillSection(level, gx, gy, gz);
            uploadSection(gx, gy, gz);
        }
    }

    private static void rebuildAll(ClientLevel level) {
        for (int gz = 0; gz < SECTIONS; gz++)
            for (int gy = 0; gy < SECTIONS; gy++)
                for (int gx = 0; gx < SECTIONS; gx++) {
                    fillSection(level, gx, gy, gz);
                }
        uploadAll();
    }

    /** Moves the grid, keeping data that is still inside it, then fills only the new sections. */
    private static void shift(ClientLevel level, int nx, int ny, int nz) {
        int dx = (nx - ox) * 16, dy = (ny - oy) * 16, dz = (nz - oz) * 16;
        byte[] old = DATA.clone();
        java.util.Arrays.fill(DATA, (byte) 0);
        for (int z = 0; z < SIZE; z++) {
            int sz = z + dz;
            if (sz < 0 || sz >= SIZE) continue;
            for (int y = 0; y < SIZE; y++) {
                int sy = y + dy;
                if (sy < 0 || sy >= SIZE) continue;
                int dstRow = (z * SIZE + y) * SIZE;
                int srcRow = (sz * SIZE + sy) * SIZE;
                int x0 = Math.max(0, -dx), x1 = Math.min(SIZE, SIZE - dx);
                if (x1 > x0) {
                    System.arraycopy(old, srcRow + x0 + dx, DATA, dstRow + x0, x1 - x0);
                }
            }
        }
        int sdx = nx - ox, sdy = ny - oy, sdz = nz - oz;
        ox = nx;
        oy = ny;
        oz = nz;
        for (int gz = 0; gz < SECTIONS; gz++)
            for (int gy = 0; gy < SECTIONS; gy++)
                for (int gx = 0; gx < SECTIONS; gx++) {
                    boolean isNew = gx + sdx < 0 || gx + sdx >= SECTIONS || gy + sdy < 0 || gy + sdy >= SECTIONS
                            || gz + sdz < 0 || gz + sdz >= SECTIONS;
                    if (isNew) {
                        fillSection(level, gx, gy, gz);
                    }
                }
        uploadAll();
    }

    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();

    private static void fillSection(ClientLevel level, int gx, int gy, int gz) {
        int sx = ox + gx, sy = oy + gy, sz = oz + gz;
        int bx = gx * 16, by = gy * 16, bz = gz * 16;
        LevelChunkSection section = null;
        if (sy >= level.getMinSection() && sy < level.getMaxSection()) {
            LevelChunk chunk = (LevelChunk) level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
            if (chunk != null) {
                section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
            }
        }
        if (section == null || section.hasOnlyAir()) {
            for (int z = 0; z < 16; z++)
                for (int y = 0; y < 16; y++) {
                    int row = ((bz + z) * SIZE + (by + y)) * SIZE + bx;
                    java.util.Arrays.fill(DATA, row, row + 16, (byte) 0);
                }
            return;
        }
        for (int z = 0; z < 16; z++)
            for (int y = 0; y < 16; y++) {
                int row = ((bz + z) * SIZE + (by + y)) * SIZE + bx;
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    boolean solid = !state.isAir() && state.canOcclude()
                            && state.isSolidRender(level, POS.set((sx << 4) + x, (sy << 4) + y, (sz << 4) + z));
                    DATA[row + x] = solid ? (byte) 255 : 0;
                }
            }
    }

    private static void uploadSection(int gx, int gy, int gz) {
        UPLOAD.clear();
        for (int z = 0; z < 16; z++)
            for (int y = 0; y < 16; y++) {
                int row = ((gz * 16 + z) * SIZE + (gy * 16 + y)) * SIZE + gx * 16;
                UPLOAD.put(DATA, row, 16);
            }
        UPLOAD.flip();
        int prev = glGetInteger(GL_TEXTURE_BINDING_3D);
        int prevAlign = glGetInteger(GL_UNPACK_ALIGNMENT);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glBindTexture(GL_TEXTURE_3D, texture);
        glTexSubImage3D(GL_TEXTURE_3D, 0, gx * 16, gy * 16, gz * 16, 16, 16, 16, GL_RED, GL_UNSIGNED_BYTE, UPLOAD);
        glBindTexture(GL_TEXTURE_3D, prev);
        glPixelStorei(GL_UNPACK_ALIGNMENT, prevAlign);
    }

    private static void uploadAll() {
        ByteBuffer all = BufferUtils.createByteBuffer(DATA.length);
        all.put(DATA).flip();
        int prev = glGetInteger(GL_TEXTURE_BINDING_3D);
        int prevAlign = glGetInteger(GL_UNPACK_ALIGNMENT);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glBindTexture(GL_TEXTURE_3D, texture);
        glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, SIZE, SIZE, SIZE, GL_RED, GL_UNSIGNED_BYTE, all);
        glBindTexture(GL_TEXTURE_3D, prev);
        glPixelStorei(GL_UNPACK_ALIGNMENT, prevAlign);
    }

    public static void reset() {
        ox = Integer.MIN_VALUE;
        lastLevel = null;
    }
}
