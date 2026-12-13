package com.nolan.selva;

import java.util.ArrayList;

/**
 * Tile map, 16 rows high. Tiles: . empty, G grass, D dirt, P floating platform (all solid),
 * W/w water (deadly), S spikes (deadly), V vine, c coin, d diamond, r ruby, h heart, k key, E treasure chest.
 */
public class Level {
    public static final int ROWS = 16, COUNT = 3;
    public static final int GATOR = 0, SCORPION = 1, SNAKE = 2;
    public static final int TREE = 0, BUSH = 1, TUFT = 2, SIGN = 3;

    public final int w;
    public final char[][] g;
    public int startCol, startRow;
    /** {type, col, groundRow} */
    public final ArrayList<int[]> enemies = new ArrayList<int[]>();
    /** {kind, col, groundRow} */
    public final ArrayList<int[]> decor = new ArrayList<int[]>();

    private Level(int w) {
        this.w = w;
        g = new char[ROWS][w];
        for (int r = 0; r < ROWS; r++) java.util.Arrays.fill(g[r], '.');
    }

    private void ground(int x0, int x1, int row) {
        for (int c = x0; c <= x1; c++) {
            g[row][c] = 'G';
            for (int r = row + 1; r < ROWS; r++) g[r][c] = 'D';
        }
    }
    private void water(int x0, int x1) { for (int c = x0; c <= x1; c++) { g[14][c] = 'W'; g[15][c] = 'w'; } }
    private void plat(int x0, int x1, int row) { for (int c = x0; c <= x1; c++) g[row][c] = 'P'; }
    private void spikes(int c, int row) { g[row][c] = 'S'; }
    private void vine(int c, int r0, int r1) { for (int r = r0; r <= r1; r++) g[r][c] = 'V'; }
    private void item(char ch, int c, int row) { g[row][c] = ch; }
    private void enemy(int type, int c, int row) { enemies.add(new int[] {type, c, row}); }
    private void tree(int c, int row) { decor.add(new int[] {TREE, c, row}); }
    private void bush(int c, int row) { decor.add(new int[] {BUSH, c, row}); }
    private void tuft(int c, int row) { decor.add(new int[] {TUFT, c, row}); }

    public static Level build(int n) {
        Level l;
        switch (n) {
            case 0: l = new Level(64); l.l1(); break;
            case 1: l = new Level(80); l.l2(); break;
            default: l = new Level(96); l.l3(); break;
        }
        l.decor.add(new int[] {SIGN, l.startCol + 2, l.startRow});
        for (int c = 5; c < l.w - 2; c += 6) {
            int r = Level.ROWS - 3;
            while (r > 0 && l.g[r][c] != 'G') r--;
            if (l.g[r][c] == 'G' && l.g[r - 1][c] == '.') l.tuft(c, r);
        }
        return l;
    }

    private void l1() {
        startCol = 2; startRow = 13;
        ground(0, 10, 13); water(11, 13); ground(14, 26, 13); ground(27, 36, 12);
        water(37, 39); ground(40, 48, 12); water(49, 51); ground(52, 63, 13);
        item('c', 11, 11); item('c', 12, 10); item('c', 13, 11);
        spikes(19, 12); item('c', 18, 10); item('c', 19, 9); item('c', 20, 10);
        enemy(Level.SCORPION, 23, 13);
        enemy(Level.GATOR, 31, 12); item('d', 33, 10);
        plat(41, 43, 9); item('d', 42, 8); item('c', 45, 10); item('h', 46, 10);
        enemy(Level.SNAKE, 46, 12);
        item('c', 50, 10);
        plat(54, 56, 10); item('c', 55, 9);
        plat(58, 60, 8); item('k', 59, 7);
        item('r', 61, 11);
        item('E', 62, 12);
        tree(3, 13); bush(8, 13); tree(17, 13); bush(24, 13); tree(31, 12); bush(36, 12);
        tree(44, 12); bush(47, 12); bush(56, 13); tree(61, 13);
    }

    private void l2() {
        startCol = 2; startRow = 13;
        ground(0, 9, 13); water(10, 12); ground(13, 22, 13); water(23, 32);
        ground(33, 49, 13); ground(50, 56, 6); ground(57, 79, 13);
        spikes(6, 12); item('c', 5, 10); item('c', 6, 9); item('c', 7, 10);
        item('c', 11, 11); item('c', 12, 10);
        enemy(Level.SNAKE, 17, 13);
        plat(24, 26, 11); plat(28, 30, 10);
        item('c', 25, 9); item('d', 29, 8);
        enemy(Level.GATOR, 38, 13); spikes(43, 12);
        item('h', 41, 10); item('c', 42, 11); item('c', 43, 10); item('c', 44, 11);
        vine(49, 5, 12);
        item('c', 51, 4); item('d', 53, 4); item('c', 55, 4);
        spikes(60, 12); item('c', 59, 10); item('c', 60, 9); item('c', 61, 10);
        enemy(Level.SCORPION, 63, 13);
        spikes(66, 12); item('h', 65, 10); item('r', 67, 11);
        enemy(Level.SNAKE, 70, 13);
        plat(71, 73, 10); item('k', 72, 9);
        item('E', 78, 12);
        tree(4, 13); tree(15, 13); bush(20, 13); tree(38, 13); bush(46, 13); tree(53, 6);
        bush(58, 13); tree(62, 13); bush(75, 13);
    }

    private void l3() {
        startCol = 2; startRow = 13;
        ground(0, 8, 13); water(9, 11); ground(12, 22, 13); water(23, 37);
        ground(38, 52, 13); ground(53, 58, 5); water(59, 66); ground(67, 95, 13);
        plat(24, 26, 11); plat(29, 31, 9); plat(34, 36, 11);
        plat(60, 62, 5); plat(64, 66, 6);
        item('c', 10, 10); item('c', 11, 11);
        spikes(15, 12); spikes(16, 12); item('c', 15, 9); item('c', 16, 9);
        enemy(Level.GATOR, 19, 13);
        item('c', 25, 9); item('d', 30, 7); item('r', 35, 9);
        enemy(Level.SNAKE, 42, 13); spikes(44, 12); item('c', 44, 10);
        enemy(Level.SCORPION, 47, 13); item('h', 49, 10);
        vine(52, 4, 12);
        item('c', 54, 3); item('c', 55, 3); item('r', 57, 3); spikes(56, 4);
        item('c', 61, 3); item('d', 65, 4);
        spikes(70, 12); enemy(Level.SCORPION, 72, 13);
        spikes(75, 12); spikes(76, 12); item('c', 75, 9); item('c', 76, 9);
        enemy(Level.GATOR, 80, 13); item('h', 78, 9);
        enemy(Level.SNAKE, 85, 13);
        plat(88, 90, 10); item('k', 89, 9); item('d', 92, 11);
        item('E', 94, 12);
        tree(3, 13); bush(14, 13); tree(20, 13); tree(40, 13); bush(50, 13); tree(55, 5);
        tree(69, 13); bush(74, 13); tree(82, 13); bush(92, 13);
    }
}
