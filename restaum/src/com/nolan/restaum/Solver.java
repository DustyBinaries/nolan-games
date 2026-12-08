package com.nolan.restaum;

/** Depth-first search for the hint button. Bit i of a state is the peg at the i-th valid hole. */
final class Solver {
    static final int[] BIT = new int[Levels.SIZE * Levels.SIZE];   // cell -> bit, or -1
    static final int[] CELL = new int[33];
    private static final long[] MA, MB, MC;
    private static final int[] FROM, TO;                           // cells of each move
    private static final int LIMIT = 150000;

    static {
        int n = 0;
        for (int i = 0; i < BIT.length; i++) {
            if (Levels.valid(i % Levels.SIZE, i / Levels.SIZE)) { BIT[i] = n; CELL[n++] = i; }
            else BIT[i] = -1;
        }
        int[] dx = {0, 1, 0, -1}, dy = {-1, 0, 1, 0};
        long[] a = new long[200], b = new long[200], c = new long[200];
        int[] f = new int[200], t = new int[200];
        int m = 0;
        for (int i = 0; i < BIT.length; i++) {
            if (BIT[i] < 0) continue;
            int x = i % Levels.SIZE, y = i / Levels.SIZE;
            for (int d = 0; d < 4; d++) {
                int bx = x + dx[d], by = y + dy[d], cx = x + 2 * dx[d], cy = y + 2 * dy[d];
                if (!Levels.valid(bx, by) || !Levels.valid(cx, cy)) continue;
                a[m] = 1L << BIT[i];
                b[m] = 1L << BIT[by * Levels.SIZE + bx];
                c[m] = 1L << BIT[cy * Levels.SIZE + cx];
                f[m] = i;
                t[m] = cy * Levels.SIZE + cx;
                m++;
            }
        }
        MA = new long[m]; MB = new long[m]; MC = new long[m]; FROM = new int[m]; TO = new int[m];
        System.arraycopy(a, 0, MA, 0, m); System.arraycopy(b, 0, MB, 0, m); System.arraycopy(c, 0, MC, 0, m);
        System.arraycopy(f, 0, FROM, 0, m); System.arraycopy(t, 0, TO, 0, m);
    }

    private final long[] seen = new long[1 << 18];
    private int nodes;
    private int first = -1;

    static long pack(boolean[] peg) {
        long s = 0;
        for (int i = 0; i < peg.length; i++) if (peg[i] && BIT[i] >= 0) s |= 1L << BIT[i];
        return s;
    }

    /** Returns from * 100 + to for the first jump of a solution, or -1 if none was found. */
    static int hint(long state) {
        Solver s = new Solver();
        s.dfs(state, 0);
        return s.first < 0 ? -1 : FROM[s.first] * 100 + TO[s.first];
    }

    private boolean dfs(long s, int depth) {
        if (Long.bitCount(s) == 1) return true;
        if (nodes++ > LIMIT) return false;
        int h = (int) ((s * 0x9E3779B97F4A7C15L) >>> 46);
        while (seen[h] != 0) {
            if (seen[h] == s) return false;
            h = (h + 1) & (seen.length - 1);
        }
        for (int m = 0; m < MA.length; m++) {
            if ((s & MA[m]) != 0 && (s & MB[m]) != 0 && (s & MC[m]) == 0) {
                if (dfs(s ^ MA[m] ^ MB[m] ^ MC[m], depth + 1)) {
                    if (depth == 0) first = m;
                    return true;
                }
                if (nodes > LIMIT) return false;
            }
        }
        h = (int) ((s * 0x9E3779B97F4A7C15L) >>> 46);
        while (seen[h] != 0) h = (h + 1) & (seen.length - 1);
        seen[h] = s;
        return false;
    }
}
