package com.nolan.craft;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * An 8x8 (x,z) column of the world, full height, with its own visible-faces-only mesh.
 *
 * The mesh is built as raw bytes because bulk-copying float[] into a direct FloatBuffer is very slow on
 * Froyo, while ByteBuffer.put(byte[]) is a plain memcpy. Vertices are chunk-local GL_BYTE (padded to 4),
 * texture coordinates are GL_SHORT in 1/4096ths of the atlas (the renderer scales the texture matrix),
 * colors are GL_UNSIGNED_BYTE. The renderer translates by (x0, 0, z0) per chunk.
 */
final class Chunk {
    static final int S = 8;
    /** Atlas texture-coordinate units per tile (4 tiles * 1024 = 4096). */
    static final int TEX_UNITS = 4096;

    // 4 corners per face, bottom-left first, counter-clockwise seen from outside
    private static final int[][][] CORNER = {
        {{1, 0, 1}, {1, 0, 0}, {1, 1, 0}, {1, 1, 1}},
        {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}},
        {{0, 1, 1}, {1, 1, 1}, {1, 1, 0}, {0, 1, 0}},
        {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}},
        {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}},
        {{1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}}};
    /** Blocks you can see through: faces of neighbouring blocks stay visible next to them. */
    private static final boolean[] CLEAR = new boolean[16];
    static { CLEAR[World.AIR] = true; CLEAR[World.GLASS] = true; }

    private static final int[] SHADE = {204, 204, 255, 128, 166, 166};
    // corner texture offsets inside a 1024-unit tile, inset slightly to avoid bleeding
    private static final int[] QU = {3, 1021, 1021, 3};
    private static final int[] QV = {1021, 1021, 3, 3};
    private static final int[] TRI = {0, 1, 2, 0, 2, 3};

    // shared scratch arrays, 4 bytes per vertex (render thread only)
    private static byte[] sp = new byte[4096 * 4];
    private static byte[] st = new byte[4096 * 4];
    private static byte[] sc = new byte[4096 * 4];
    private static int sn;

    final int x0, z0;
    ByteBuffer pos, uv, col;
    int verts;

    Chunk(int x0, int z0) { this.x0 = x0; this.z0 = z0; }

    void build(World w) {
        sn = 0;
        final byte[] bl = w.blocks;
        final int W = World.W, D = World.D, H = World.H, WD = W * D;
        for (int y = 0; y <= w.maxY; y++) {
            for (int z = z0; z < z0 + S; z++) {
                int i = (y * D + z) * W + x0;
                for (int x = x0; x < x0 + S; x++, i++) {
                    int b = bl[i];
                    if (b == World.AIR) continue;
                    int lx = x - x0, lz = z - z0;
                    // outside the world counts as air (except below it); neighbours read straight from the array
                    // a face shows when the neighbour is see-through and not the same block (no glass-glass faces)
                    if (x == W - 1 || (CLEAR[bl[i + 1]] && bl[i + 1] != b)) face(lx, y, lz, 0, Atlas.tile(b, 0));
                    if (x == 0 || (CLEAR[bl[i - 1]] && bl[i - 1] != b)) face(lx, y, lz, 1, Atlas.tile(b, 1));
                    if (y == H - 1 || (CLEAR[bl[i + WD]] && bl[i + WD] != b)) face(lx, y, lz, 2, Atlas.tile(b, 2));
                    if (y > 0 && CLEAR[bl[i - WD]] && bl[i - WD] != b) face(lx, y, lz, 3, Atlas.tile(b, 3));
                    if (z == D - 1 || (CLEAR[bl[i + W]] && bl[i + W] != b)) face(lx, y, lz, 4, Atlas.tile(b, 4));
                    if (z == 0 || (CLEAR[bl[i - W]] && bl[i - W] != b)) face(lx, y, lz, 5, Atlas.tile(b, 5));
                }
            }
        }
        upload();
    }

    private static void face(int x, int y, int z, int f, int tile) {
        if ((sn + 6) * 4 > sc.length) grow();
        int tx = (tile % Atlas.TILES) * 1024, ty = (tile / Atlas.TILES) * 1024;
        int[][] c = CORNER[f];
        byte s = (byte) SHADE[f];
        for (int k = 0; k < 6; k++) {
            int i = TRI[k];
            int q = sn * 4;
            sp[q] = (byte) (x + c[i][0]);
            sp[q + 1] = (byte) (y + c[i][1]);
            sp[q + 2] = (byte) (z + c[i][2]);
            int u = tx + QU[i], v = ty + QV[i];
            st[q] = (byte) u; st[q + 1] = (byte) (u >> 8);          // little-endian shorts (ARM)
            st[q + 2] = (byte) v; st[q + 3] = (byte) (v >> 8);
            sc[q] = s; sc[q + 1] = s; sc[q + 2] = s; sc[q + 3] = (byte) 255;
            sn++;
        }
    }

    private static void grow() {
        int cap = sc.length * 2;
        byte[] a = new byte[cap]; System.arraycopy(sp, 0, a, 0, sn * 4); sp = a;
        byte[] b = new byte[cap]; System.arraycopy(st, 0, b, 0, sn * 4); st = b;
        byte[] c = new byte[cap]; System.arraycopy(sc, 0, c, 0, sn * 4); sc = c;
    }

    private void upload() {
        verts = sn;
        int need = sn * 4;
        if (pos == null || pos.capacity() < need) {
            int cap = need + 2048;
            pos = ByteBuffer.allocateDirect(cap).order(ByteOrder.nativeOrder());
            uv = ByteBuffer.allocateDirect(cap).order(ByteOrder.nativeOrder());
            col = ByteBuffer.allocateDirect(cap).order(ByteOrder.nativeOrder());
        }
        pos.position(0); pos.put(sp, 0, need); pos.position(0);
        uv.position(0); uv.put(st, 0, need); uv.position(0);
        col.position(0); col.put(sc, 0, need); col.position(0);
    }
}
