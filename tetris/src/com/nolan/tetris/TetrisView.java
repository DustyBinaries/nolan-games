package com.nolan.tetris;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

public class TetrisView extends View {
    private static final int COLS = 10, ROWS = 20;
    private static final int READY = 0, RUNNING = 1, PAUSED = 2, OVER = 3;

    // Each piece: 4x4 grid as 16 bits is overkill; store 4 cells (x,y) in a 4x4 box for rotation 0.
    private static final int[][][] SHAPES = {
        {{0,1},{1,1},{2,1},{3,1}},  // I
        {{1,0},{2,0},{1,1},{2,1}},  // O
        {{1,0},{0,1},{1,1},{2,1}},  // T
        {{1,0},{2,0},{0,1},{1,1}},  // S
        {{0,0},{1,0},{1,1},{2,1}},  // Z
        {{0,0},{0,1},{1,1},{2,1}},  // J
        {{2,0},{0,1},{1,1},{2,1}},  // L
    };
    private static final int[] COLORS = {
        Color.rgb(0, 220, 230), Color.rgb(240, 220, 0), Color.rgb(170, 60, 220),
        Color.rgb(60, 210, 60), Color.rgb(230, 50, 50), Color.rgb(60, 90, 230),
        Color.rgb(240, 150, 30)
    };

    private int cell = 16, offX, offY;
    private final int[][] board = new int[ROWS][COLS];   // 0 empty, else color index + 1
    private int type, rot, px, py, nextType;
    private int[][] cur = new int[4][2];
    private int score, best, lines, level;
    private int state = READY;
    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final SharedPreferences prefs;

    private float downX, downY;
    private boolean moved;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (state == RUNNING) {
                tick();
                invalidate();
                sendEmptyMessageDelayed(0, delay());
            }
        }
    };

    public TetrisView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("tetris", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    private long delay() { return Math.max(100, 700 - level * 60); }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        int top = 0;
        cell = Math.min(w / COLS, (h - top) / ROWS);
        offX = (w - cell * COLS) / 2;
        offY = h - cell * ROWS;           // room above the board for the score bar
        if (offY < cell * 2) { cell = (h - cell * 2) / ROWS; offX = (w - cell * COLS) / 2; offY = h - cell * ROWS; }
        reset();
    }

    private void reset() {
        for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) board[y][x] = 0;
        score = 0; lines = 0; level = 0;
        nextType = rnd.nextInt(7);
        spawn();
        state = READY;
    }

    private void compute(int t, int r, int[][] out) {
        for (int i = 0; i < 4; i++) {
            int x = SHAPES[t][i][0], y = SHAPES[t][i][1];
            int size = t == 0 ? 4 : t == 1 ? 4 : 3;
            for (int k = 0; k < r; k++) {            // rotate clockwise within box
                if (t == 1) break;
                int nx = size - 1 - y, ny = x;
                x = nx; y = ny;
            }
            out[i][0] = x; out[i][1] = y;
        }
    }

    private boolean fits(int t, int r, int x, int y) {
        int[][] c = new int[4][2];
        compute(t, r, c);
        for (int i = 0; i < 4; i++) {
            int bx = x + c[i][0], by = y + c[i][1];
            if (bx < 0 || bx >= COLS || by >= ROWS) return false;
            if (by >= 0 && board[by][bx] != 0) return false;
        }
        return true;
    }

    private void spawn() {
        type = nextType;
        nextType = rnd.nextInt(7);
        rot = 0; px = 3; py = type == 0 ? -1 : 0;
        if (!fits(type, rot, px, py)) die();
    }

    private void start() {
        if (state == OVER) reset();
        state = RUNNING;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, delay());
        invalidate();
    }

    public void pause() {
        if (state == RUNNING) { state = PAUSED; handler.removeMessages(0); invalidate(); }
    }

    private void tick() {
        if (fits(type, rot, px, py + 1)) py++; else lock();
    }

    private void lock() {
        int[][] c = new int[4][2];
        compute(type, rot, c);
        for (int i = 0; i < 4; i++) {
            int bx = px + c[i][0], by = py + c[i][1];
            if (by < 0) { die(); return; }
            board[by][bx] = type + 1;
        }
        int cleared = 0;
        for (int y = ROWS - 1; y >= 0; y--) {
            boolean full = true;
            for (int x = 0; x < COLS; x++) if (board[y][x] == 0) { full = false; break; }
            if (full) {
                cleared++;
                for (int yy = y; yy > 0; yy--) System.arraycopy(board[yy - 1], 0, board[yy], 0, COLS);
                for (int x = 0; x < COLS; x++) board[0][x] = 0;
                y++;   // re-check this row
            }
        }
        if (cleared > 0) {
            int[] pts = {0, 100, 300, 500, 800};
            score += pts[cleared] * (level + 1);
            lines += cleared;
            level = lines / 10;
        }
        spawn();
    }

    private void die() {
        state = OVER;
        handler.removeMessages(0);
        if (score > best) { best = score; prefs.edit().putInt("best", best).commit(); }
    }

    private void move(int dx) {
        if (state != RUNNING) { start(); return; }
        if (fits(type, rot, px + dx, py)) px += dx;
        invalidate();
    }

    private void rotate() {
        if (state != RUNNING) { start(); return; }
        int nr = (rot + 1) & 3;
        int[] kicks = {0, -1, 1, -2, 2};
        for (int k : kicks) {
            if (fits(type, nr, px + k, py)) { rot = nr; px += k; break; }
        }
        invalidate();
    }

    private void softDrop() {
        if (state != RUNNING) { start(); return; }
        if (fits(type, rot, px, py + 1)) { py++; score += 1; } else { lock(); }
        invalidate();
    }

    private void hardDrop() {
        if (state != RUNNING) { start(); return; }
        int n = 0;
        while (fits(type, rot, px, py + 1)) { py++; n++; }
        score += n * 2;
        lock();
        invalidate();
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: softDrop(); return true;
            case KeyEvent.KEYCODE_DPAD_UP: rotate(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_SEARCH:
                if (state == RUNNING) pause(); else start();
                return true;
        }
        return super.onKeyDown(k, e);
    }

    @Override
    public boolean onTrackballEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (Math.abs(x) > Math.abs(y)) { if (x > 0.3f) move(1); else if (x < -0.3f) move(-1); }
        else { if (y > 0.3f) softDrop(); else if (y < -0.3f) rotate(); }
        return true;
    }

    // Touch: tap = rotate; drag sideways = move; drag down = soft drop; quick flick down = hard drop.
    private long downTime;
    private float startY;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = startY = e.getY(); moved = false;
                downTime = e.getEventTime();
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (state != RUNNING) return true;
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) >= cell) {
                    int n = (int) (Math.abs(dx) / cell);
                    for (int i = 0; i < n; i++) move(dx > 0 ? 1 : -1);
                    downX += (dx > 0 ? 1 : -1) * n * cell;
                    moved = true;
                }
                if (dy >= cell * 1.2f) {
                    softDrop();
                    downY += cell * 1.2f;
                    moved = true;
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                float totalDy = e.getY() - startY;
                long dt = e.getEventTime() - downTime;
                if (state == RUNNING && totalDy > cell * 4 && dt < 300) hardDrop();
                else if (!moved) {
                    if (state != RUNNING) start(); else rotate();
                }
                return true;
            }
        }
        return true;
    }

    private void block(Canvas c, int gx, int gy, int color) {
        int l = offX + gx * cell, t = offY + gy * cell;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawRect(l + 1, t + 1, l + cell - 1, t + cell - 1, paint);
        paint.setColor(Color.argb(90, 255, 255, 255));
        c.drawRect(l + 1, t + 1, l + cell - 1, t + 3, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Color.rgb(12, 12, 24));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(24, 24, 44));
        c.drawRect(offX, offY, offX + COLS * cell, offY + ROWS * cell, paint);

        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++)
                if (board[y][x] != 0) block(c, x, y, COLORS[board[y][x] - 1]);

        if (state != OVER) {
            int[][] p = new int[4][2];
            compute(type, rot, p);
            // ghost
            int gy = py;
            while (fits(type, rot, px, gy + 1)) gy++;
            for (int i = 0; i < 4; i++) {
                int bx = px + p[i][0], by = gy + p[i][1];
                if (by >= 0) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(COLORS[type]);
                    c.drawRect(offX + bx * cell + 2, offY + by * cell + 2,
                            offX + (bx + 1) * cell - 2, offY + (by + 1) * cell - 2, paint);
                }
            }
            for (int i = 0; i < 4; i++) {
                int by = py + p[i][1];
                if (by >= 0) block(c, px + p[i][0], by, COLORS[type]);
            }
        }

        // header: score, best, level, next piece
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextSize(cell * 0.8f);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("Score " + score, offX, cell * 0.9f, paint);
        c.drawText("Best " + best, offX, cell * 1.8f, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText("Lv " + (level + 1), getWidth() / 2f + cell * 0.5f, cell * 0.9f, paint);
        c.drawText("Lines " + lines, getWidth() / 2f + cell * 0.5f, cell * 1.8f, paint);
        int s = Math.max(4, cell / 2);
        int[][] n = new int[4][2];
        compute(nextType, 0, n);
        int nx0 = offX + COLS * cell - 4 * s - 2, ny0 = 4;
        for (int i = 0; i < 4; i++) {
            paint.setColor(COLORS[nextType]);
            int l = nx0 + n[i][0] * s, t = ny0 + n[i][1] * s;
            c.drawRect(l, t, l + s - 1, t + s - 1, paint);
        }

        if (state != RUNNING) {
            float cx = getWidth() / 2f, cy = offY + ROWS * cell / 2f;
            paint.setColor(Color.argb(190, 0, 0, 0));
            c.drawRect(0, cy - cell * 3, getWidth(), cy + cell * 3, paint);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(cell * 1.6f);
            String title = state == OVER ? "Game Over" : state == PAUSED ? "Paused" : "TETRIS";
            c.drawText(title, cx, cy - cell * 0.2f, paint);
            paint.setTextSize(cell * 0.8f);
            c.drawText(state == OVER ? "Tap to play again" : "Tap or press OK to play", cx, cy + cell * 1.6f, paint);
        }
    }
}
