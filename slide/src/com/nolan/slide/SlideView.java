package com.nolan.slide;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/** Sliding puzzle (8/15 puzzle). The world is a fixed 240x360 "screen" scaled to fit the device. */
public class SlideView extends View {
    private static final int TITLE = 0, PLAY = 1, WON = 2;
    private static final int FRAME_MS = 33;
    private static final float W = 240, H = 360;
    private static final float BX = 10, BY = 78, BS = 220;
    private static final int[] SIZES = {2, 3, 4};
    private static final int[] COLORS = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFEC407A, 0xFF00ACC1
    };

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE;
    private int n = 3, moves, best, frame, wonT;
    private int[] grid = new int[16];
    private boolean[] moving = new boolean[16];
    private float animT, animDx, animDy;
    private boolean paused;

    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            frame++;
            if (animT > 0) animT = Math.max(0, animT - 0.2f);
            if (state == WON) wonT++;
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public SlideView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("slide", Context.MODE_PRIVATE);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void pause() {
        paused = true;
        handler.removeMessages(0);
    }

    public void resume() {
        paused = false;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, FRAME_MS);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        sw = nw; sh = nh;
        scale = Math.min(nw / W, nh / H);
        ox = (nw - W * scale) / 2f;
        oy = (nh - H * scale) / 2f;
    }

    // ------------------------------------------------------------------ game logic

    private void newGame(int size) {
        n = size;
        best = prefs.getInt("best" + n, 0);
        int cells = n * n;
        for (int i = 0; i < 16; i++) { grid[i] = i < cells - 1 ? i + 1 : 0; moving[i] = false; }
        // Shuffle by making random legal moves from the solved board: always solvable.
        int blank = cells - 1, prev = -1;
        int steps = n == 2 ? 20 : n == 3 ? 60 : 150;
        for (int s = 0; s < steps || isSolved(); s++) {
            int r = blank / n, col = blank % n;
            int[] opts = new int[4];
            int k = 0;
            if (r > 0) opts[k++] = blank - n;
            if (r < n - 1) opts[k++] = blank + n;
            if (col > 0) opts[k++] = blank - 1;
            if (col < n - 1) opts[k++] = blank + 1;
            int t = opts[rnd.nextInt(k)];
            if (t == prev && k > 1) continue;
            grid[blank] = grid[t];
            grid[t] = 0;
            prev = blank;
            blank = t;
        }
        moves = 0;
        animT = 0;
        state = PLAY;
    }

    private boolean isSolved() {
        int cells = n * n;
        for (int i = 0; i < cells - 1; i++) if (grid[i] != i + 1) return false;
        return true;
    }

    /** Slides the tile at cell idx (and any tiles between it and the blank) toward the blank. */
    private void tapCell(int idx) {
        if (animT > 0.5f) return;
        int cells = n * n, blank = -1;
        for (int i = 0; i < cells; i++) if (grid[i] == 0) blank = i;
        int r = idx / n, c = idx % n, br = blank / n, bc = blank % n;
        if (idx == blank || (r != br && c != bc)) return;
        int dr = Integer.signum(br - r), dc = Integer.signum(bc - c);
        for (int i = 0; i < cells; i++) moving[i] = false;
        // walk from the blank back to the tapped tile, shifting each tile one step
        int cur = blank;
        while (cur != idx) {
            int from = cur - (dr * n + dc);
            grid[cur] = grid[from];
            moving[cur] = true;
            cur = from;
        }
        grid[idx] = 0;
        animDx = -dc;
        animDy = -dr;
        animT = 1;
        moves++;
        if (isSolved()) {
            state = WON;
            wonT = 0;
            if (best == 0 || moves < best) {
                best = moves;
                prefs.edit().putInt("best" + n, best).commit();
            }
        }
    }

    private void moveBlank(int dr, int dc) {
        int cells = n * n, blank = 0;
        for (int i = 0; i < cells; i++) if (grid[i] == 0) blank = i;
        int r = blank / n - dr, c = blank % n - dc; // tile that slides into the blank
        if (r < 0 || c < 0 || r >= n || c >= n) return;
        tapCell(r * n + c);
    }

    // ------------------------------------------------------------------ input

    private float wx(float x) { return (x - ox) / scale; }
    private float wy(float y) { return (y - oy) / scale; }

    private int titleButton(float x, float y) {
        for (int i = 0; i < SIZES.length; i++) {
            float top = 120 + i * 70;
            if (x >= 30 && x <= 210 && y >= top && y <= top + 58) return SIZES[i];
        }
        return 0;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = wx(e.getX()), y = wy(e.getY());
        if (state == TITLE) {
            int s = titleButton(x, y);
            if (s > 0) newGame(s);
        } else if (state == PLAY) {
            if (y > 316 && x < 110) { state = TITLE; return true; }
            if (y > 316 && x > 130) { newGame(n); return true; }
            float cell = BS / n;
            int c = (int) ((x - BX) / cell), r = (int) ((y - BY) / cell);
            if (x >= BX && y >= BY && c < n && r < n) tapCell(r * n + c);
        } else if (wonT > 20) {
            newGame(n);
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                if (state == TITLE) return super.onKeyDown(code, e);
                state = TITLE;
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (state != TITLE) newGame(n);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (state == PLAY) moveBlank(0, -1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (state == PLAY) moveBlank(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: if (state == PLAY) moveBlank(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (state == PLAY) moveBlank(1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (state == WON && wonT > 20) newGame(n);
                return true;
        }
        return super.onKeyDown(code, e);
    }

    // ------------------------------------------------------------------ drawing

    private void text(Canvas c, String s, float x, float y, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(size);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    private void button(Canvas c, float l, float t, float r, float b, int color) {
        rect.set(l, t, r, b);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawRoundRect(rect, 12, 12, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF000000);
        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);
        c.clipRect(0, 0, W, H);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF10153A);
        c.drawRect(0, 0, W, H, paint);

        if (state == TITLE) drawTitle(c);
        else drawGame(c);
        c.restore();
    }

    private void drawTitle(Canvas c) {
        text(c, "Slide", W / 2, 66, 44, 0xFFFFFFFF);
        text(c, "Coloque os números em ordem!", W / 2, 92, 14, 0xFFB0BEC5);
        String[] names = {"Fácil  2 x 2", "Médio  3 x 3", "Grande  4 x 4"};
        for (int i = 0; i < SIZES.length; i++) {
            float top = 120 + i * 70;
            button(c, 30, top, 210, top + 58, COLORS[(i * 2 + 3) % 8]);
            text(c, names[i], W / 2, top + 37, 24, 0xFFFFFFFF);
            int b = prefs.getInt("best" + SIZES[i], 0);
            if (b > 0) text(c, "melhor " + b, 196, top + 14, 10, 0xFFFFFFFF);
        }
        text(c, "Toque num tamanho para jogar", W / 2, 346, 13, 0xFF78909C);
    }

    private void drawGame(Canvas c) {
        text(c, "Jogadas " + moves, 70, 36, 22, 0xFFFFFFFF);
        text(c, best > 0 ? "Melhor " + best : "", 175, 36, 18, 0xFFFDD835);
        text(c, "quebra-cabeça de " + (n * n - 1), W / 2, 62, 13, 0xFF78909C);

        float cell = BS / n;
        // board background
        button(c, BX - 4, BY - 4, BX + BS + 4, BY + BS + 4, 0xFF1B2250);
        float pad = n == 4 ? 2 : 3;
        float radius = n == 4 ? 8 : 12;
        for (int i = 0; i < n * n; i++) {
            int v = grid[i];
            if (v == 0) continue;
            float cx = BX + (i % n) * cell, cy = BY + (i / n) * cell;
            if (moving[i] && animT > 0) {
                cx += animDx * animT * cell;
                cy += animDy * animT * cell;
            }
            boolean home = grid[i] == i + 1;
            rect.set(cx + pad, cy + pad, cx + cell - pad, cy + cell - pad);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(COLORS[(v - 1) % 8]);
            c.drawRoundRect(rect, radius, radius, paint);
            // highlight
            paint.setColor(0x33FFFFFF);
            rect.set(cx + pad, cy + pad, cx + cell - pad, cy + pad + (cell - 2 * pad) / 2);
            c.drawRoundRect(rect, radius, radius, paint);
            if (home) {
                rect.set(cx + pad + 1, cy + pad + 1, cx + cell - pad - 1, cy + cell - pad - 1);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                paint.setColor(0xFFFFFFFF);
                c.drawRoundRect(rect, radius, radius, paint);
            }
            float ts = cell * 0.55f;
            text(c, String.valueOf(v), cx + cell / 2, cy + cell / 2 + ts * 0.35f, ts, 0xFFFFFFFF);
        }

        // bottom buttons
        button(c, 10, 320, 110, 350, 0xFF37474F);
        text(c, "Menu", 60, 342, 17, 0xFFFFFFFF);
        button(c, 130, 320, 230, 350, 0xFF37474F);
        text(c, "Embaralhar", 180, 342, 15, 0xFFFFFFFF);

        if (state == WON) {
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 24; i++) {
                float t = wonT * 0.9f + i * 37;
                float x = (i * 53 + 17) % 240;
                float y = (t * (1.5f + (i % 3) * 0.5f)) % 380 - 10;
                paint.setColor(COLORS[i % 8]);
                c.drawCircle(x, y, 4 + i % 3, paint);
            }
            button(c, 30, 130, 210, 250, 0xDD10153A);
            text(c, "Parabéns!", W / 2, 176, 32, 0xFFFDD835);
            text(c, moves + " jogadas", W / 2, 206, 20, 0xFFFFFFFF);
            if (wonT > 20) text(c, "Toque para jogar de novo", W / 2, 235, 14, 0xFFB0BEC5);
        }
    }
}
