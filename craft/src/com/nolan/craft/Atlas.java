package com.nolan.craft;

import android.graphics.Bitmap;

import java.util.Random;

/** Procedurally generated 64x64 texture atlas: 4x4 tiles of 16x16 pixels. */
final class Atlas {
    static final int TILES = 4, TS = 16;

    static final int T_GRASS_TOP = 0, T_GRASS_SIDE = 1, T_DIRT = 2, T_STONE = 3,
            T_SAND = 4, T_WOOD = 5, T_LEAVES = 6, T_PLANKS = 7, T_BRICK = 8, T_GLASS = 9;

    /** face: 0 +X, 1 -X, 2 +Y (top), 3 -Y (bottom), 4 +Z, 5 -Z */
    static int tile(int block, int face) {
        switch (block) {
            case World.GRASS: return face == 2 ? T_GRASS_TOP : face == 3 ? T_DIRT : T_GRASS_SIDE;
            case World.DIRT: return T_DIRT;
            case World.STONE: return T_STONE;
            case World.SAND: return T_SAND;
            case World.WOOD: return T_WOOD;
            case World.LEAVES: return T_LEAVES;
            case World.BRICK: return T_BRICK;
            case World.GLASS: return T_GLASS;
            default: return T_PLANKS;
        }
    }

    static Bitmap build() {
        int size = TILES * TS;
        int[] px = new int[size * size];
        Random r = new Random(42);
        for (int t = 0; t < TILES * TILES; t++) {
            int ox = (t % TILES) * TS, oy = (t / TILES) * TS;
            for (int y = 0; y < TS; y++) {
                for (int x = 0; x < TS; x++) {
                    px[(oy + y) * size + ox + x] = pixel(t, x, y, r);
                }
            }
        }
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        bmp.setPixels(px, 0, size, 0, 0, size, size);
        return bmp;
    }

    private static int pixel(int t, int x, int y, Random r) {
        int n = r.nextInt(25) - 12;
        switch (t) {
            case T_GRASS_TOP: return rgb(90 + n, 160 + n, 60 + n);
            case T_GRASS_SIDE:
                if (y < 4 || (y == 4 && (x & 1) == 0)) return rgb(90 + n, 160 + n, 60 + n);
                return rgb(134 + n, 96 + n, 67 + n);
            case T_DIRT: return rgb(134 + n, 96 + n, 67 + n);
            case T_STONE: return rgb(125 + n, 125 + n, 125 + n);
            case T_SAND: return rgb(219 + n, 207 + n, 142 + n);
            case T_WOOD: return (x % 4 == 0) ? rgb(70, 52, 30) : rgb(102 + n, 81 + n, 50 + n);
            case T_LEAVES: return r.nextInt(4) == 0 ? rgb(30, 85, 25) : rgb(50 + n, 120 + n, 40 + n);
            case T_PLANKS: return (y % 8 == 0) ? rgb(120, 92, 50) : rgb(162 + n, 130 + n, 78 + n);
            case T_BRICK:
                if (y % 4 == 3 || x % 8 == (y / 4 % 2) * 4) return rgb(190 + n, 185 + n, 175 + n);   // mortar
                return rgb(150 + n, 68 + n, 52 + n);
            case T_GLASS:
                if (x == 0 || y == 0 || x == TS - 1 || y == TS - 1) return argb(255, 200, 232, 242);
                if ((x + y) % 12 == 4 && x > 2 && x < 9) return argb(255, 225, 245, 250);          // shine
                return 0;                                                                            // see-through
            default: return rgb(255, 0, 255);
        }
    }

    private static int argb(int a, int r, int g, int b) {
        return (a << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
}
