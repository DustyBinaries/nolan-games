package com.nolan.studio;

/** Project data: 4 patterns x 8 channels x 16 steps. A step is -1 (off) or a note row (0 for drums). */
public class Song {
    public static final int CH = 8, STEPS = 16, PATS = 4, MEL0 = 6, ROWS = 12;
    public static final String[] NAMES = {"BUMBO", "CAIXA", "PALMAS", "HAT", "HAT AB.", "TOM", "BAIXO", "SYNTH"};
    public static final int[] COLORS = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF7CB342,
        0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA, 0xFFD81B60};
    /** Which Synth drum each of channels 0..5 plays. */
    public static final int[] PAD = {7, 5, 3, 1, 2, 4};
    public static final int[] GAIN = {256, 230, 200, 140, 130, 230, 230, 150};   // /256

    private static final int[] SCALE = {0, 3, 5, 7, 10};          // A minor pentatonic
    private static final int[] BASE = {0, 0, 0, 0, 0, 0, 45, 57};  // A2 bass, A3 lead

    public final int[][][] pat = new int[PATS][CH][STEPS];
    public final boolean[] mute = new boolean[CH];
    public final int[] lastNote = {0, 0, 0, 0, 0, 0, 0, 5};
    public volatile int bpm = 110, cur = 0;

    public Song() {
        for (int[][] p : pat) for (int[] c : p) java.util.Arrays.fill(c, -1);
        int[] kick = {0, 4, 8, 12}, snare = {4, 12}, hat = {2, 6, 10, 14};
        for (int s : kick) pat[0][0][s] = 0;
        for (int s : snare) pat[0][1][s] = 0;
        for (int s : hat) pat[0][3][s] = 0;
        pat[0][2][12] = 0;
        int[][] bass = {{0, 0}, {3, 0}, {6, 3}, {8, 0}, {10, 0}, {11, 2}, {14, 4}};
        for (int[] n : bass) pat[0][6][n[0]] = n[1];
        int[][] lead = {{0, 5}, {3, 7}, {6, 8}, {8, 10}, {10, 8}, {13, 7}};
        for (int[] n : lead) pat[0][7][n[0]] = n[1];
    }

    public static int semis(int row) { return 12 * (row / 5) + SCALE[row % 5]; }
    public static int midi(int ch, int row) { return BASE[ch] + semis(row); }
    public static double freq(int ch, int row) { return 440.0 * Math.pow(2, (midi(ch, row) - 69) / 12.0); }

    private static final String[] NOTE = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
    public static String noteName(int ch, int row) {
        int m = midi(ch, row);
        return NOTE[m % 12] + (m / 12 - 1);
    }

    public String save() {
        StringBuilder b = new StringBuilder();
        b.append(bpm).append(',').append(cur).append(',');
        for (int i = 0; i < CH; i++) b.append(mute[i] ? '1' : '0');
        b.append(',');
        for (int[][] p : pat) for (int[] c : p) for (int v : c) b.append((char) ('a' + v + 1));
        return b.toString();
    }

    public void load(String s) {
        try {
            String[] f = s.split(",");
            int n = PATS * CH * STEPS;
            if (f.length != 4 || f[3].length() != n || f[2].length() != CH) return;
            int[][][] tmp = new int[PATS][CH][STEPS];
            for (int i = 0; i < n; i++) {
                int v = f[3].charAt(i) - 'a' - 1;
                if (v < -1 || v >= ROWS) return;
                tmp[i / (CH * STEPS)][(i / STEPS) % CH][i % STEPS] = v;
            }
            for (int p = 0; p < PATS; p++) for (int c = 0; c < CH; c++)
                System.arraycopy(tmp[p][c], 0, pat[p][c], 0, STEPS);
            for (int i = 0; i < CH; i++) mute[i] = f[2].charAt(i) == '1';
            bpm = Math.max(60, Math.min(200, Integer.parseInt(f[0])));
            cur = Math.max(0, Math.min(PATS - 1, Integer.parseInt(f[1])));
        } catch (RuntimeException e) { /* keep defaults */ }
    }
}
