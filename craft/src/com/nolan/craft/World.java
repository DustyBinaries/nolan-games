package com.nolan.craft;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Random;

/** Fixed-size block world stored in one byte array. 0 = air. */
final class World {
    static final int W = 64, D = 64, H = 24;

    static final int AIR = 0, GRASS = 1, DIRT = 2, STONE = 3, SAND = 4, WOOD = 5, LEAVES = 6, PLANKS = 7,
            BRICK = 8, GLASS = 9;

    private static final int MAGIC = 0x43524631;

    final byte[] blocks = new byte[W * D * H];
    int maxY;   // highest y that has ever held a block (bounds the mesher's loop)

    int get(int x, int y, int z) {
        if (y < 0) return STONE;           // solid floor: bottom faces never drawn
        if (x < 0 || z < 0 || x >= W || z >= D || y >= H) return AIR;
        return blocks[(y * D + z) * W + x];
    }

    void set(int x, int y, int z, int b) {
        if (x < 0 || z < 0 || x >= W || z >= D || y < 0 || y >= H) return;
        blocks[(y * D + z) * W + x] = (byte) b;
        if (b != AIR && y > maxY) maxY = y;
    }

    void generate() {
        Random rnd = new Random(1234);
        for (int z = 0; z < D; z++) {
            for (int x = 0; x < W; x++) {
                double n = 2.0 * Math.sin(x * 0.25) + 2.0 * Math.sin(z * 0.21) + 1.5 * Math.sin((x + z) * 0.13);
                int h = 7 + (int) Math.round(n);
                if (h < 3) h = 3;
                if (h > H - 6) h = H - 6;
                for (int y = 0; y <= h; y++) {
                    int b;
                    if (y < h - 3) b = STONE;
                    else if (y < h) b = DIRT;
                    else b = (h <= 5) ? SAND : GRASS;
                    set(x, y, z, b);
                }
            }
        }
        for (int i = 0; i < 40; i++) {
            int x = 3 + rnd.nextInt(W - 6), z = 3 + rnd.nextInt(D - 6);
            int y = topY(x, z);
            if (get(x, y, z) == GRASS) tree(x, y + 1, z, 3 + rnd.nextInt(2));
        }
    }

    /** Saves blocks plus player state (x, y, z, yaw, pitch). Atomic via temp file + rename. */
    void save(File f, float[] player) throws IOException {
        byte[] copy = blocks.clone();
        File tmp = new File(f.getPath() + ".tmp");
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
        try {
            out.writeInt(MAGIC);
            out.writeInt(W); out.writeInt(D); out.writeInt(H);
            out.write(copy);
            for (int i = 0; i < player.length; i++) out.writeFloat(player[i]);
        } finally {
            out.close();
        }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
    }

    /** Returns false (leaving the world untouched or to be regenerated) if there is no valid save. */
    boolean load(File f, float[] player) {
        if (!f.exists()) return false;
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)));
            try {
                if (in.readInt() != MAGIC || in.readInt() != W || in.readInt() != D || in.readInt() != H) return false;
                in.readFully(blocks);
                for (int i = 0; i < player.length; i++) player[i] = in.readFloat();
            } finally {
                in.close();
            }
        } catch (IOException e) {
            return false;
        }
        maxY = 0;
        for (int i = 0; i < blocks.length; i++) if (blocks[i] != AIR && i / (W * D) > maxY) maxY = i / (W * D);
        return true;
    }

    int topY(int x, int z) {
        for (int y = H - 1; y >= 0; y--) if (get(x, y, z) != AIR) return y;
        return 0;
    }

    private void tree(int x, int y, int z, int trunk) {
        for (int i = 0; i < trunk; i++) set(x, y + i, z, WOOD);
        int top = y + trunk;
        for (int dy = -1; dy <= 1; dy++) {
            int r = (dy == 1) ? 1 : 2;
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (r == 2 && Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                    if (get(x + dx, top + dy, z + dz) == AIR) set(x + dx, top + dy, z + dz, LEAVES);
                }
            }
        }
    }
}
