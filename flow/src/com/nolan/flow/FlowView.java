package com.nolan.flow;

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

/** Flow Free clone: connect same-colored dots with pipes that fill the whole board. Fixed 240x360 world. */
public class FlowView extends View {
    private static final int TITLE = 0, PLAY = 1, WON = 2;
    private static final int FRAME_MS = 33;
    private static final float W = 240, H = 360;
    private static final float BX = 10, BY = 76, BS = 220;
    private static final int[] SIZES = {4, 5, 6};
    private static final int[] COLORS = {
        0xFFEE1C1C, 0xFF1E50FF, 0xFF1FAA1F, 0xFFF0E010, 0xFFFF9800, 0xFF00BCD4, 0xFFAB47BC, 0xFFEC407A
    };
    private static final int[] FILL = new int[8];
    static { for (int i = 0; i < 8; i++) FILL[i] = (COLORS[i] & 0x00FFFFFF) | 0x44000000; }

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE;
    private int n = 5, k = 5, moves, best, frame, wonT;
    private final int[] dotColor = new int[36];
    private final int[] owner = new int[36];
    private final int[][] path = new int[8][36];
    private final int[] len = new int[8];
    private final int[] ends = new int[16]; // ends[2*c], ends[2*c+1]
    private int active = -1;      // color being drawn by touch, -1 none
    private boolean touching;
    private int cursor = 0, keyColor = -1;
    private boolean paused;

    // generator scratch
    private final int[] order = new int[36];
    private final boolean[] seen = new boolean[36];
    private int nodes;

    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            frame++;
            if (state == WON) wonT++;
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public FlowView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("flow", Context.MODE_PRIVATE);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeCap(Paint.Cap.ROUND);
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

    // ------------------------------------------------------------------ generator

    /** Random Hamiltonian path by DFS (fewest-onward-moves first); solvable by construction. */
    private boolean dfs(int cur, int cnt) {
        order[cnt - 1] = cur;
        seen[cur] = true;
        if (cnt == n * n) return true;
        if (++nodes > 4000) { seen[cur] = false; return false; }
        int[] nb = new int[4];
        int[] deg = new int[4];
        int m = 0, r = cur / n, c = cur % n;
        for (int d = 0; d < 4; d++) {
            int nr = r + (d == 0 ? -1 : d == 1 ? 1 : 0), nc = c + (d == 2 ? -1 : d == 3 ? 1 : 0);
            if (nr < 0 || nc < 0 || nr >= n || nc >= n || seen[nr * n + nc]) continue;
            int t = nr * n + nc, dg = 0;
            for (int e = 0; e < 4; e++) {
                int rr = nr + (e == 0 ? -1 : e == 1 ? 1 : 0), cc = nc + (e == 2 ? -1 : e == 3 ? 1 : 0);
                if (rr >= 0 && cc >= 0 && rr < n && cc < n && !seen[rr * n + cc]) dg++;
            }
            // insertion with a random tie-break
            int pos = m++;
            int key = dg * 2 + rnd.nextInt(2);
            while (pos > 0 && deg[pos - 1] > key) { deg[pos] = deg[pos - 1]; nb[pos] = nb[pos - 1]; pos--; }
            deg[pos] = key; nb[pos] = t;
        }
        for (int i = 0; i < m; i++) if (dfs(nb[i], cnt + 1)) return true;
        seen[cur] = false;
        return false;
    }

    private void newGame(int size) {
        n = size;
        k = size;
        best = prefs.getInt("best" + n, 0);
        int cells = n * n;
        boolean ok = false;
        while (!ok) {
            for (int i = 0; i < cells; i++) seen[i] = false;
            nodes = 0;
            ok = dfs(rnd.nextInt(cells), 1);
        }
        // cut the path into k segments of at least 3 cells
        int[] seg = new int[k];
        for (int i = 0; i < k; i++) seg[i] = 3;
        for (int r = cells - 3 * k; r > 0; r--) seg[rnd.nextInt(k)]++;
        for (int i = 0; i < cells; i++) { dotColor[i] = -1; owner[i] = -1; }
        int pos = 0;
        for (int i = 0; i < k; i++) {
            ends[2 * i] = order[pos];
            ends[2 * i + 1] = order[pos + seg[i] - 1];
            dotColor[ends[2 * i]] = i;
            dotColor[ends[2 * i + 1]] = i;
            pos += seg[i];
            len[i] = 0;
        }
        // shuffle which color each segment gets
        for (int i = k - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int a0 = ends[2 * i], a1 = ends[2 * i + 1];
            ends[2 * i] = ends[2 * j]; ends[2 * i + 1] = ends[2 * j + 1];
            ends[2 * j] = a0; ends[2 * j + 1] = a1;
        }
        for (int i = 0; i < k; i++) { dotColor[ends[2 * i]] = i; dotColor[ends[2 * i + 1]] = i; }
        moves = 0;
        active = -1;
        keyColor = -1;
        touching = false;
        cursor = 0;
        state = PLAY;
    }

    // ------------------------------------------------------------------ game logic

    private void resetPath(int c, int dot) {
        for (int i = 0; i < len[c]; i++) owner[path[c][i]] = -1;
        len[c] = 1;
        path[c][0] = dot;
        owner[dot] = c;
    }

    private void truncate(int c, int newLen) {
        for (int i = newLen; i < len[c]; i++) owner[path[c][i]] = -1;
        len[c] = newLen;
    }

    private int indexOf(int c, int cell) {
        for (int i = 0; i < len[c]; i++) if (path[c][i] == cell) return i;
        return -1;
    }

    private boolean complete(int c) {
        if (len[c] < 2) return false;
        int h = path[c][len[c] - 1];
        return h != path[c][0] && dotColor[h] == c;
    }

    /** Begins drawing at a cell; returns the color being drawn or -1. */
    private int startAt(int cell) {
        int c = dotColor[cell];
        if (c >= 0) { resetPath(c, cell); return c; }
        c = owner[cell];
        if (c >= 0) { truncate(c, indexOf(c, cell) + 1); return c; }
        return -1;
    }

    private boolean tryStep(int c, int next) {
        int head = path[c][len[c] - 1];
        if (len[c] >= 2 && next == path[c][len[c] - 2]) { truncate(c, len[c] - 1); return true; }
        if (complete(c)) return false;
        int dc = dotColor[next];
        if (dc >= 0 && dc != c) return false;
        if (owner[next] == c) {
            int idx = indexOf(c, next);
            if (idx == 0) return false;
            truncate(c, idx + 1);
            return true;
        }
        int o = owner[next];
        if (o >= 0) truncate(o, indexOf(o, next));
        path[c][len[c]++] = next;
        owner[next] = c;
        return true;
    }

    /** Walks the head of color c toward target cell, one adjacent cell at a time. */
    private void stepTo(int c, int target) {
        for (int guard = 0; guard < 12; guard++) {
            int head = path[c][len[c] - 1];
            if (head == target) return;
            int dr = target / n - head / n, dcol = target % n - head % n;
            int next;
            if (Math.abs(dr) >= Math.abs(dcol)) next = head + (dr > 0 ? n : -n);
            else next = head + (dcol > 0 ? 1 : -1);
            if (!tryStep(c, next)) return;
        }
    }

    private int flows() {
        int f = 0;
        for (int i = 0; i < k; i++) if (complete(i)) f++;
        return f;
    }

    private void checkWin() {
        if (state != PLAY) return;
        int filled = 0;
        for (int i = 0; i < n * n; i++) if (owner[i] >= 0) filled++;
        if (flows() == k && filled == n * n) {
            state = WON;
            wonT = 0;
            active = -1;
            keyColor = -1;
            if (best == 0 || moves < best) {
                best = moves;
                prefs.edit().putInt("best" + n, best).commit();
            }
        }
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

    private int cellAt(float x, float y) {
        float cell = BS / n;
        int c = (int) Math.floor((x - BX) / cell), r = (int) Math.floor((y - BY) / cell);
        if (c < 0 || r < 0 || c >= n || r >= n) return -1;
        return r * n + c;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        float x = wx(e.getX()), y = wy(e.getY());
        if (state == TITLE) {
            if (a == MotionEvent.ACTION_DOWN) {
                int s = titleButton(x, y);
                if (s > 0) newGame(s);
            }
            return true;
        }
        if (state == WON) {
            if (a == MotionEvent.ACTION_DOWN && wonT > 20) newGame(n);
            return true;
        }
        if (a == MotionEvent.ACTION_DOWN) {
            if (y > 316 && x < 110) { state = TITLE; return true; }
            if (y > 316 && x > 130) { newGame(n); return true; }
            int cell = cellAt(x, y);
            if (cell >= 0) {
                keyColor = -1;
                active = startAt(cell);
                touching = active >= 0;
                cursor = cell;
                if (touching) moves++;
            }
        } else if (a == MotionEvent.ACTION_MOVE && touching) {
            int cell = cellAt(x, y);
            if (cell >= 0) { stepTo(active, cell); cursor = path[active][len[active] - 1]; }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            touching = false;
            active = -1;
            checkWin();
        }
        return true;
    }

    private void moveCursor(int dr, int dc) {
        int r = cursor / n + dr, c = cursor % n + dc;
        if (r < 0 || c < 0 || r >= n || c >= n) return;
        int next = r * n + c;
        if (keyColor >= 0) {
            stepTo(keyColor, next);
            cursor = path[keyColor][len[keyColor] - 1];
            checkWin();
        } else {
            cursor = next;
        }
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
            case KeyEvent.KEYCODE_DPAD_LEFT: if (state == PLAY) moveCursor(0, -1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (state == PLAY) moveCursor(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: if (state == PLAY) moveCursor(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (state == PLAY) moveCursor(1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (state == WON) { if (wonT > 20) newGame(n); }
                else if (state == PLAY) {
                    if (keyColor >= 0) { keyColor = -1; checkWin(); }
                    else {
                        keyColor = startAt(cursor);
                        if (keyColor >= 0) moves++;
                    }
                }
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
        text(c, "Flow", W / 2, 66, 44, 0xFFFFFFFF);
        text(c, "Ligue as cores e preencha tudo!", W / 2, 92, 13, 0xFFB0BEC5);
        String[] names = {"Fácil  4 x 4", "Médio  5 x 5", "Grande  6 x 6"};
        for (int i = 0; i < SIZES.length; i++) {
            float top = 120 + i * 70;
            button(c, 30, top, 210, top + 58, COLORS[(i * 2 + 1) % 8]);
            text(c, names[i], W / 2, top + 37, 24, 0xFFFFFFFF);
            int b = prefs.getInt("best" + SIZES[i], 0);
            if (b > 0) text(c, "melhor " + b, 196, top + 14, 10, 0xFFFFFFFF);
        }
        text(c, "Toque num tamanho para jogar", W / 2, 346, 13, 0xFF78909C);
    }

    private void drawGame(Canvas c) {
        text(c, "Jogadas " + moves, 70, 36, 20, 0xFFFFFFFF);
        text(c, best > 0 ? "Melhor " + best : "", 180, 36, 16, 0xFFFDD835);
        text(c, "Fluxos " + flows() + "/" + k, W / 2, 62, 15, 0xFFB0BEC5);

        float cell = BS / n;
        button(c, BX - 4, BY - 4, BX + BS + 4, BY + BS + 4, 0xFF000000);
        // owned cell tint
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n * n; i++) {
            if (owner[i] < 0) continue;
            float cx = BX + (i % n) * cell, cy = BY + (i / n) * cell;
            paint.setColor(FILL[owner[i]]);
            c.drawRect(cx, cy, cx + cell, cy + cell, paint);
        }
        // grid
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(0xFF3A3F55);
        for (int i = 0; i <= n; i++) {
            c.drawLine(BX + i * cell, BY, BX + i * cell, BY + BS, paint);
            c.drawLine(BX, BY + i * cell, BX + BS, BY + i * cell, paint);
        }
        // pipes
        paint.setStrokeWidth(cell * 0.34f);
        for (int col = 0; col < k; col++) {
            paint.setColor(COLORS[col]);
            for (int i = 1; i < len[col]; i++) {
                int a = path[col][i - 1], b = path[col][i];
                c.drawLine(BX + (a % n + 0.5f) * cell, BY + (a / n + 0.5f) * cell,
                           BX + (b % n + 0.5f) * cell, BY + (b / n + 0.5f) * cell, paint);
            }
        }
        // dots
        paint.setStyle(Paint.Style.FILL);
        for (int col = 0; col < k; col++) {
            paint.setColor(COLORS[col]);
            for (int j = 0; j < 2; j++) {
                int d = ends[2 * col + j];
                c.drawCircle(BX + (d % n + 0.5f) * cell, BY + (d / n + 0.5f) * cell, cell * 0.36f, paint);
            }
        }
        // cursor (D-pad)
        if (state == PLAY && (keyColor >= 0 || frame % 20 < 14) && !touching) {
            float cx = BX + (cursor % n) * cell, cy = BY + (cursor / n) * cell;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setColor(keyColor >= 0 ? COLORS[keyColor] | 0xFF000000 : 0xFFFFFFFF);
            if (keyColor >= 0) paint.setColor(0xFFFFFFFF);
            c.drawRect(cx + 1, cy + 1, cx + cell - 1, cy + cell - 1, paint);
        }

        button(c, 10, 320, 110, 350, 0xFF37474F);
        text(c, "Menu", 60, 342, 17, 0xFFFFFFFF);
        button(c, 130, 320, 230, 350, 0xFF37474F);
        text(c, "Outro", 180, 342, 17, 0xFFFFFFFF);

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
