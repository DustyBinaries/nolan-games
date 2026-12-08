package com.nolan.restaum;

import java.util.Random;

/**
 * Board is the 7x7 "English cross" (33 holes). Early levels are made by playing a few jumps
 * backwards from a single peg, so every one of them is guaranteed to be solvable.
 * The last level is the classic game: 32 pegs, centre hole empty.
 */
final class Levels {
    static final int SIZE = 7;
    static final int[] PEGS = {3, 4, 5, 6, 8, 10, 13, 17, 22, 27, 32};
    static final int COUNT = PEGS.length;
    static final int CENTER = 3 * SIZE + 3;

    private Levels() {}

    static boolean valid(int x, int y) {
        if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) return false;
        return (x >= 2 && x <= 4) || (y >= 2 && y <= 4);
    }

    static boolean[] make(int level) {
        boolean[] b = new boolean[SIZE * SIZE];
        if (PEGS[level] == 32) {
            for (int i = 0; i < b.length; i++) b[i] = valid(i % SIZE, i / SIZE);
            b[CENTER] = false;
            return b;
        }
        int[] dx = {0, 1, 0, -1}, dy = {-1, 0, 1, 0};
        boolean[] best = b;
        int bestN = 0;
        for (int attempt = 0; attempt < 300; attempt++) {
            Random r = new Random(level * 7919L + attempt * 104729L + 17);
            boolean[] t = new boolean[SIZE * SIZE];
            int n = 1;
            while (true) {
                int s = r.nextInt(t.length);
                if (valid(s % SIZE, s / SIZE)) { t[s] = true; break; }
            }
            for (int tries = 0; tries < 3000 && n < PEGS[level]; tries++) {
                int c = r.nextInt(t.length);
                if (!t[c]) continue;
                int d = r.nextInt(4);
                int cx = c % SIZE, cy = c / SIZE;
                int bx = cx + dx[d], by = cy + dy[d], ax = cx + 2 * dx[d], ay = cy + 2 * dy[d];
                if (!valid(bx, by) || !valid(ax, ay)) continue;
                if (t[by * SIZE + bx] || t[ay * SIZE + ax]) continue;
                t[by * SIZE + bx] = true;     // reverse of: a jumps over b into c
                t[ay * SIZE + ax] = true;
                t[c] = false;
                n++;
            }
            if (n == PEGS[level]) return t;
            if (n > bestN) { bestN = n; best = t; }
        }
        return best;
    }
}
