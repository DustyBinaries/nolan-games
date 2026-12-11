package com.nolan.canos;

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

/** Pipe puzzle: build a path before the liquid arrives. Fixed 240x360 world scaled to the screen. */
public class CanosView extends View {
    private static final int TITLE = 0, PLAY = 1, WON = 2, LOST = 3;
    private static final int FRAME_MS = 33;
    private static final float W = 240, H = 360;
    private static final int COLS = 5, ROWS = 6;
    private static final float CS = 40, GX = 20, GY = 64;
    private static final int LEVELS = 8;
    // openings bitmask: N=1 E=2 S=4 W=8
    private static final int[] BAG = {10, 5, 10, 5, 3, 6, 12, 9, 3, 6, 12, 9, 15};
    private static final float[] CELL_SEC = {5f, 4.5f, 4f, 3.5f, 3f, 2.6f, 2.3f, 2f};
    private static final int[] DELAY_SEC = {20, 18, 16, 15, 14, 13, 12, 11};
    private static final int[] GOAL = {5, 6, 7, 8, 9, 10, 11, 12};
    private static final int[] ROCKS = {0, 1, 2, 3, 3, 4, 4, 5};
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE;
    private int level, unlocked, frame, endT;
    private final int[] pipe = new int[COLS * ROWS];   // opening mask, 0 = empty
    private final boolean[] rock = new boolean[COLS * ROWS];
    private final int[] axes = new int[COLS * ROWS];   // bit0: N/S pass done, bit1: E/W pass done
    private int src, srcDir;
    private final int[] queue = new int[4];
    private int countdown;           // frames until the liquid starts
    private boolean flowing, fast;
    private int cur, ent, count;
    private float prog;
    private float leakX, leakY;
    private int curX = 2, curY = 3;
    private boolean keyMode;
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
            if (state == PLAY) step();
            else if (state == WON || state == LOST) endT++;
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public CanosView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("canos", Context.MODE_PRIVATE);
        unlocked = prefs.getInt("unlocked", 1);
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

    private int randomPiece() { return BAG[rnd.nextInt(BAG.length)]; }

    private void newLevel(int lv) {
        level = lv;
        for (int i = 0; i < pipe.length; i++) { pipe[i] = 0; rock[i] = false; axes[i] = 0; }
        // source on the left edge facing east, or on the top edge facing south
        int sc, sr;
        if (rnd.nextBoolean()) { sc = 0; sr = 1 + rnd.nextInt(ROWS - 2); srcDir = 1; }
        else { sr = 0; sc = 1 + rnd.nextInt(COLS - 2); srcDir = 2; }
        src = sr * COLS + sc;
        pipe[src] = 1 << srcDir;
        int ahead = (sr + DY[srcDir]) * COLS + sc + DX[srcDir];
        for (int k = 0; k < ROCKS[lv]; ) {
            int i = rnd.nextInt(pipe.length);
            if (i == src || i == ahead || rock[i]) continue;
            // keep rocks off the source's own row/column neighbours so it can always turn
            rock[i] = true;
            k++;
        }
        for (int i = 0; i < queue.length; i++) queue[i] = randomPiece();
        countdown = DELAY_SEC[lv] * 30;
        flowing = false;
        fast = false;
        count = 0;
        curX = Math.min(COLS - 1, sc + DX[srcDir]);
        curY = Math.min(ROWS - 1, sr + DY[srcDir]);
        state = PLAY;
    }

    private int exitDir(int mask, int entry) {
        if (mask == 15) return (entry + 2) & 3;
        int rest = mask & ~(1 << entry);
        for (int d = 0; d < 4; d++) if ((rest & (1 << d)) != 0) return d;
        return (entry + 2) & 3;
    }

    private void startFlow() {
        flowing = true;
        countdown = 0;
        cur = src;
        ent = (srcDir + 2) & 3;
        prog = 0.5f;
    }

    private void step() {
        if (!flowing) {
            if (--countdown <= 0) startFlow();
            return;
        }
        prog += (fast ? 3f : 1f) / (CELL_SEC[level] * 30f);
        while (prog >= 1f && state == PLAY) {
            prog -= 1f;
            if (!advance()) return;
        }
    }

    /** Current cell is full: mark it and move on. Returns false when the game ended. */
    private boolean advance() {
        axes[cur] |= 1 << (ent & 1);
        if (cur != src) count++;
        if (count >= GOAL[level]) {
            state = WON;
            endT = 0;
            if (level + 1 < LEVELS && unlocked < level + 2) {
                unlocked = level + 2;
                prefs.edit().putInt("unlocked", unlocked).commit();
            }
            return false;
        }
        int e = exitDir(pipe[cur], ent);
        int r = cur / COLS, c = cur % COLS;
        int nr = r + DY[e], nc = c + DX[e];
        int back = (e + 2) & 3;
        boolean ok = nr >= 0 && nc >= 0 && nr < ROWS && nc < COLS;
        int ni = nr * COLS + nc;
        if (ok) {
            int m = pipe[ni];
            if (m == 0 || rock[ni] || (m & (1 << back)) == 0) ok = false;
            else if (m == 15 ? (axes[ni] & (1 << (back & 1))) != 0 : axes[ni] != 0) ok = false;
        }
        if (!ok) {
            state = LOST;
            endT = 0;
            leakX = GX + c * CS + CS / 2 + DX[e] * CS / 2;
            leakY = GY + r * CS + CS / 2 + DY[e] * CS / 2;
            return false;
        }
        cur = ni;
        ent = back;
        return true;
    }

    private boolean locked(int i) {
        return i == src || rock[i] || axes[i] != 0 || (flowing && i == cur);
    }

    private void place(int c, int r) {
        if (c < 0 || r < 0 || c >= COLS || r >= ROWS) return;
        int i = r * COLS + c;
        if (locked(i)) return;
        pipe[i] = queue[0];
        for (int k = 0; k < queue.length - 1; k++) queue[k] = queue[k + 1];
        queue[queue.length - 1] = randomPiece();
    }

    // ------------------------------------------------------------------ input

    private float wx(float x) { return (x - ox) / scale; }
    private float wy(float y) { return (y - oy) / scale; }

    private boolean in(float x, float y, float l, float t, float r, float b) {
        return x >= l && x <= r && y >= t && y <= b;
    }

    private int levelButton(float x, float y) {
        for (int i = 0; i < LEVELS; i++) {
            float l = 20 + (i % 4) * 52, t = 130 + (i / 4) * 64;
            if (in(x, y, l, t, l + 44, t + 52)) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = wx(e.getX()), y = wy(e.getY());
        keyMode = false;
        if (state == TITLE) {
            int b = levelButton(x, y);
            if (b >= 0 && b < unlocked) newLevel(b);
        } else if (state == PLAY) {
            if (in(x, y, 4, 6, 64, 34)) { state = TITLE; return true; }
            if (in(x, y, 176, 312, 236, 352)) { speedButton(); return true; }
            if (in(x, y, GX, GY, GX + COLS * CS, GY + ROWS * CS)) {
                place((int) ((x - GX) / CS), (int) ((y - GY) / CS));
            }
        } else if (endT > 15) {
            if (state == WON && level + 1 < LEVELS) newLevel(level + 1);
            else if (state == WON) state = TITLE;
            else newLevel(level);
        }
        return true;
    }

    private void speedButton() {
        if (!flowing) startFlow();
        else fast = !fast;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                if (state == TITLE) return super.onKeyDown(code, e);
                state = TITLE;
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (state != TITLE) newLevel(level);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: keyMode = true; if (curX > 0) curX--; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: keyMode = true; if (curX < COLS - 1) curX++; return true;
            case KeyEvent.KEYCODE_DPAD_UP: keyMode = true; if (curY > 0) curY--; return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: keyMode = true; if (curY < ROWS - 1) curY++; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                keyMode = true;
                if (state == PLAY) place(curX, curY);
                else if (state != TITLE && endT > 15) {
                    if (state == WON && level + 1 < LEVELS) newLevel(level + 1);
                    else if (state == WON) state = TITLE;
                    else newLevel(level);
                }
                return true;
            case KeyEvent.KEYCODE_SEARCH:
                if (state == PLAY) speedButton();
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
        c.drawRoundRect(rect, 10, 10, paint);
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
        text(c, "Canos", W / 2, 66, 44, 0xFFFFFFFF);
        text(c, "Ligue os canos antes do líquido!", W / 2, 92, 13, 0xFFB0BEC5);
        text(c, "Escolha a fase", W / 2, 120, 14, 0xFF78909C);
        for (int i = 0; i < LEVELS; i++) {
            float l = 20 + (i % 4) * 52, t = 130 + (i / 4) * 64;
            boolean open = i < unlocked;
            button(c, l, t, l + 44, t + 52, open ? 0xFF1E88E5 : 0xFF2A3166);
            text(c, String.valueOf(i + 1), l + 22, t + 34, 26, open ? 0xFFFFFFFF : 0xFF4A5390);
        }
        text(c, "Toque numa fase para jogar", W / 2, 346, 13, 0xFF78909C);
    }

    /** Draws a line from the cell centre toward edge d, fraction f of the half-cell. */
    private void arm(Canvas c, float cx, float cy, int d, float f) {
        float half = CS / 2 * f;
        c.drawLine(cx, cy, cx + DX[d] * half, cy + DY[d] * half, paint);
    }

    private void drawPipe(Canvas c, float cx, float cy, int mask, float size) {
        c.save();
        c.translate(cx, cy);
        c.scale(size / CS, size / CS);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        for (int pass = 0; pass < 2; pass++) {
            paint.setStrokeWidth(pass == 0 ? 18 : 12);
            paint.setColor(pass == 0 ? 0xFF3A4170 : 0xFFB0B8C8);
            for (int d = 0; d < 4; d++) if ((mask & (1 << d)) != 0) arm(c, 0, 0, d, 1f);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(0, 0, pass == 0 ? 9 : 6, paint);
            paint.setStyle(Paint.Style.STROKE);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        c.restore();
    }

    private void liquidArm(Canvas c, float cx, float cy, int d, float f) {
        if (f <= 0) return;
        arm(c, cx, cy, d, f);
    }

    private void drawLiquid(Canvas c, int i) {
        int r = i / COLS, col = i % COLS;
        float cx = GX + col * CS + CS / 2, cy = GY + r * CS + CS / 2;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(7);
        paint.setColor(0xFF29D6FF);
        boolean partial = flowing && state != WON && i == cur;
        if (partial) {
            int ex = exitDir(pipe[i], ent);
            float ex0 = cx + DX[ent] * CS / 2, ey0 = cy + DY[ent] * CS / 2;
            if (prog <= 0.5f) {
                float t = prog * 2f;
                c.drawLine(ex0, ey0, ex0 + (cx - ex0) * t, ey0 + (cy - ey0) * t, paint);
            } else {
                c.drawLine(ex0, ey0, cx, cy, paint);
                liquidArm(c, cx, cy, ex, (prog - 0.5f) * 2f);
            }
            return;
        }
        int a = axes[i];
        if (a == 0) return;
        int m = pipe[i];
        for (int d = 0; d < 4; d++) {
            if ((m & (1 << d)) == 0) continue;
            if (m == 15 && (a & (1 << (d & 1))) == 0) continue;
            arm(c, cx, cy, d, 1f);
        }
    }

    private void drawGame(Canvas c) {
        // top bar
        button(c, 4, 6, 64, 34, 0xFF37474F);
        text(c, "Menu", 34, 26, 15, 0xFFFFFFFF);
        text(c, "Fase " + (level + 1), 140, 26, 20, 0xFFFFFFFF);
        text(c, count + "/" + GOAL[level], 214, 26, 18, 0xFFFDD835);
        // countdown / flow bar
        button(c, 20, 42, 220, 56, 0xFF1B2250);
        if (!flowing) {
            float f = countdown / (DELAY_SEC[level] * 30f);
            button(c, 20, 42, 20 + 200 * f, 56, countdown < 150 ? 0xFFE53935 : 0xFF43A047);
            text(c, "Líquido em " + (countdown / 30 + 1) + "s", W / 2, 54, 12, 0xFFFFFFFF);
        } else {
            float f = Math.min(1f, count / (float) GOAL[level]);
            if (f > 0) button(c, 20, 42, 20 + 200 * f, 56, 0xFF29D6FF);
            text(c, "Correndo!", W / 2, 54, 12, 0xFFFFFFFF);
        }

        // grid
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                int i = r * COLS + col;
                float x = GX + col * CS, y = GY + r * CS;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(((r + col) & 1) == 0 ? 0xFF1B2250 : 0xFF222A5E);
                c.drawRect(x, y, x + CS, y + CS, paint);
                if (rock[i]) {
                    button(c, x + 5, y + 7, x + CS - 5, y + CS - 5, 0xFF6D4C41);
                    paint.setColor(0xFF8D6E63);
                    c.drawCircle(x + 15, y + 16, 5, paint);
                    c.drawCircle(x + 26, y + 26, 4, paint);
                } else if (pipe[i] != 0) {
                    drawPipe(c, x + CS / 2, y + CS / 2, pipe[i], CS);
                    drawLiquid(c, i);
                }
            }
        }
        // source tank
        {
            int r = src / COLS, col = src % COLS;
            float x = GX + col * CS + CS / 2, y = GY + r * CS + CS / 2;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF3A4170);
            c.drawCircle(x, y, 15, paint);
            paint.setColor(0xFF1E88E5);
            c.drawCircle(x, y, 12, paint);
            paint.setColor(0xFFBBDEFB);
            c.drawCircle(x - 3, y - 3, 4, paint);
            if (flowing && cur == src) drawLiquid(c, src);
            else if (axes[src] != 0) drawLiquid(c, src);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(0xFF3A4170);
        c.drawRect(GX, GY, GX + COLS * CS, GY + ROWS * CS, paint);
        if (keyMode && state == PLAY) {
            paint.setStrokeWidth(3);
            paint.setColor(0xFFFDD835);
            c.drawRect(GX + curX * CS + 1, GY + curY * CS + 1, GX + curX * CS + CS - 1, GY + curY * CS + CS - 1, paint);
        }

        // queue
        text(c, "Próximos", 62, 322, 11, 0xFF78909C);
        for (int k = 0; k < queue.length; k++) {
            float sz = k == 0 ? 40 : 28;
            float x = k == 0 ? 8 : 52 + (k - 1) * 40;
            float y = k == 0 ? 318 : 330;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(k == 0 ? 0xFF2E3A80 : 0xFF1B2250);
            c.drawRect(x, y, x + sz, y + sz, paint);
            drawPipe(c, x + sz / 2, y + sz / 2, queue[k], sz);
        }
        String label = !flowing ? "Já!" : fast ? "Normal" : "Rápido";
        button(c, 176, 312, 236, 352, !flowing ? 0xFF43A047 : 0xFFFB8C00);
        text(c, label, 206, 338, 17, 0xFFFFFFFF);

        if (state == WON) {
            button(c, 24, 120, 216, 240, 0xEE10153A);
            text(c, "Muito bem!", W / 2, 168, 30, 0xFFFDD835);
            text(c, "Fase " + (level + 1) + " completa", W / 2, 198, 16, 0xFFFFFFFF);
            if (endT > 15) text(c, level + 1 < LEVELS ? "Toque para a próxima" : "Toque para o menu",
                    W / 2, 224, 14, 0xFFB0BEC5);
        } else if (state == LOST) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF29D6FF);
            for (int i = 0; i < 6; i++) {
                float t = Math.min(endT, 30) / 30f;
                float dx = (i - 2.5f) * 7 * t;
                c.drawCircle(leakX + dx, leakY + t * (14 + (i % 3) * 8) + 3, 4, paint);
            }
            button(c, 24, 120, 216, 240, 0xEE10153A);
            text(c, "Vazou!", W / 2, 168, 30, 0xFFE53935);
            text(c, "O líquido escapou", W / 2, 198, 16, 0xFFFFFFFF);
            if (endT > 15) text(c, "Toque para tentar de novo", W / 2, 224, 14, 0xFFB0BEC5);
        }
    }
}
