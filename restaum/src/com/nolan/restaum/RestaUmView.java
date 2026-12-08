package com.nolan.restaum;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * Resta Um (peg solitaire). Jump a peg over a neighbour into an empty hole to remove the neighbour;
 * finish with a single peg. No losing: undo is unlimited and a hint button finds the next jump.
 */
public class RestaUmView extends View {
    private static final int S = Levels.SIZE;
    private static final int PLAYING = 0, WON = 1;
    private static final int B_PREV = 0, B_NEXT = 1, B_UNDO = 2, B_HINT = 3, B_RESTART = 4, NBTN = 5;
    private static final int ANIM = 8;
    private static final int[] CONFETTI = {0xFFE53935, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFFB8C00};

    private int level, unlocked;
    private boolean[] peg = new boolean[S * S];
    private int pegs;
    private int state = PLAYING;
    private boolean stuck;
    private int sel = -1;
    private final int[] hist = new int[3 * 64];   // from, over, to
    private int histLen;

    // animation of the last jump
    private int animFrom, animOver, animTo, animT = ANIM;
    private int tick;
    private boolean ticking;

    // hint
    private int hintFrom = -1, hintTo = -1, hintGen, undoBlinkUntil;
    private boolean hintBusy;

    // layout
    private float cell, boardX, boardY, pr;
    private int topH, botH;
    private final RectF[] btn = new RectF[NBTN];
    private RadialGradient pegShader, goldShader;

    // touch
    private int btnDown = -1;
    private boolean dragging, wasSel;
    private float downX, downY, dragX, dragY;

    private final Paint p = new Paint();
    private final Path path = new Path();
    private final RectF r = new RectF();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (m.what == 1) {
                if (m.arg1 != hintGen) return;
                hintBusy = false;
                if (m.arg2 < 0) {
                    undoBlinkUntil = tick + 40;      // nothing found: suggest undoing
                } else {
                    hintFrom = m.arg2 / 100;
                    hintTo = m.arg2 % 100;
                }
                kick();
                return;
            }
            ticking = false;
            tick++;
            if (animT < ANIM) animT++;
            invalidate();
            if (needsTick()) kick();
        }
    };

    public RestaUmView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("restaum", Context.MODE_PRIVATE);
        unlocked = Math.max(0, Math.min(Levels.COUNT - 1, prefs.getInt("unlocked", 0)));
        level = Math.max(0, Math.min(unlocked, prefs.getInt("level", 0)));
        for (int i = 0; i < NBTN; i++) btn[i] = new RectF();
        p.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        load(level);
    }

    // ---------------------------------------------------------------- game logic

    private void load(int n) {
        level = n;
        peg = Levels.make(n);
        pegs = 0;
        for (int i = 0; i < peg.length; i++) if (peg[i]) pegs++;
        histLen = 0;
        state = PLAYING;
        sel = -1;
        dragging = false;
        animT = ANIM;
        clearHint();
        stuck = !anyMove();
        prefs.edit().putInt("level", level).commit();
        invalidate();
        kick();
    }

    private void goTo(int n) {
        if (n < 0 || n > unlocked || n >= Levels.COUNT) return;
        load(n);
    }

    private void nextLevel() {
        if (level + 1 < Levels.COUNT) goTo(level + 1);
        else load(0);
    }

    /** Returns the hole jumped over, or -1 if from->to is not a legal jump. */
    private int jumpOver(int from, int to) {
        if (from < 0 || to < 0 || !peg[from] || peg[to]) return -1;
        int fx = from % S, fy = from / S, tx = to % S, ty = to / S;
        int dx = tx - fx, dy = ty - fy;
        if (!((Math.abs(dx) == 2 && dy == 0) || (Math.abs(dy) == 2 && dx == 0))) return -1;
        int mid = (fy + dy / 2) * S + fx + dx / 2;
        return peg[mid] ? mid : -1;
    }

    private boolean anyMove() {
        int[] dx = {0, 1, 0, -1}, dy = {-1, 0, 1, 0};
        for (int i = 0; i < peg.length; i++) {
            if (!peg[i]) continue;
            for (int d = 0; d < 4; d++) {
                int x = i % S + 2 * dx[d], y = i / S + 2 * dy[d];
                if (Levels.valid(x, y) && jumpOver(i, y * S + x) >= 0) return true;
            }
        }
        return false;
    }

    private void jump(int from, int to) {
        int mid = jumpOver(from, to);
        if (mid < 0 || state != PLAYING) return;
        peg[from] = false;
        peg[mid] = false;
        peg[to] = true;
        pegs--;
        if (histLen < 64) {
            hist[histLen * 3] = from; hist[histLen * 3 + 1] = mid; hist[histLen * 3 + 2] = to;
            histLen++;
        }
        animFrom = from; animOver = mid; animTo = to; animT = 0;
        sel = -1;
        clearHint();
        if (pegs == 1) {
            state = WON;
            if (level + 1 < Levels.COUNT && level + 1 > unlocked) {
                unlocked = level + 1;
                prefs.edit().putInt("unlocked", unlocked).commit();
            }
        } else {
            stuck = !anyMove();
        }
        invalidate();
        kick();
    }

    private void undo() {
        if (histLen == 0) return;
        histLen--;
        int from = hist[histLen * 3], mid = hist[histLen * 3 + 1], to = hist[histLen * 3 + 2];
        peg[from] = true;
        peg[mid] = true;
        peg[to] = false;
        pegs++;
        state = PLAYING;
        stuck = false;
        sel = -1;
        dragging = false;
        animT = ANIM;
        clearHint();
        invalidate();
        kick();
    }

    private void clearHint() {
        hintGen++;
        hintBusy = false;
        hintFrom = hintTo = -1;
    }

    private void requestHint() {
        if (state != PLAYING || hintBusy) return;
        clearHint();
        hintBusy = true;
        final int gen = hintGen;
        final long s = Solver.pack(peg);
        new Thread() {
            @Override
            public void run() {
                int mv = Solver.hint(s);
                handler.sendMessage(handler.obtainMessage(1, gen, mv));
            }
        }.start();
        kick();
    }

    private boolean needsTick() {
        return animT < ANIM || state == WON || stuck || sel >= 0 || hintFrom >= 0 || hintBusy
                || tick < undoBlinkUntil;
    }

    private void kick() {
        if (!ticking) {
            ticking = true;
            handler.sendEmptyMessageDelayed(0, 40);
        }
    }

    private void press(int b) {
        switch (b) {
            case B_PREV: goTo(level - 1); break;
            case B_NEXT: goTo(level + 1); break;
            case B_UNDO: undo(); break;
            case B_HINT: requestHint(); break;
            case B_RESTART: load(level); break;
        }
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        topH = Math.round(h * 0.1f);
        botH = Math.round(h * 0.14f);
        cell = Math.min(w / 7.3f, (h - topH - botH) / 7.3f);
        boardX = (w - S * cell) / 2f;
        boardY = topH + (h - topH - botH - S * cell) / 2f;
        pr = cell * 0.37f;
        pegShader = new RadialGradient(-pr * 0.3f, -pr * 0.35f, pr * 1.6f,
                new int[] {0xFFFFCDD2, 0xFFE53935, 0xFF8E0000}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        goldShader = new RadialGradient(-pr * 0.3f, -pr * 0.35f, pr * 1.6f,
                new int[] {0xFFFFF9C4, 0xFFFDD835, 0xFFF57F17}, new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        float bw = w / (float) NBTN, pad = bw * 0.08f;
        for (int i = 0; i < NBTN; i++) {
            btn[i].set(i * bw + pad, h - botH + botH * 0.1f, (i + 1) * bw - pad, h - botH * 0.1f);
        }
    }

    private int buttonAt(float x, float y) {
        for (int i = 0; i < NBTN; i++) if (btn[i].contains(x, y)) return i;
        return -1;
    }

    private int cellAt(float x, float y) {
        int gx = (int) Math.floor((x - boardX) / cell), gy = (int) Math.floor((y - boardY) / cell);
        if (!Levels.valid(gx, gy)) return -1;
        return gy * S + gx;
    }

    private float cx(int i) { return boardX + (i % S + 0.5f) * cell; }
    private float cy(int i) { return boardY + (i / S + 0.5f) * cell; }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1B5E4B);
        c.drawRect(0, 0, w, h, p);
        drawTop(c, w);
        drawBoard(c);
        drawButtons(c);
        if (state == WON) drawWin(c, w, h);
    }

    private void drawTop(Canvas c, int w) {
        float m = topH * 0.5f;
        // level badge
        p.setColor(0xFF004D40);
        r.set(topH * 0.2f, topH * 0.12f, topH * 1.9f, topH * 0.88f);
        c.drawRoundRect(r, topH * 0.3f, topH * 0.3f, p);
        drawStar(c, topH * 0.62f, m, topH * 0.26f, 0xFFFDD835);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        p.setTextSize(topH * 0.5f);
        c.drawText(String.valueOf(level + 1), topH * 1.3f, m + p.getTextSize() * 0.35f, p);
        // pegs left
        p.setColor(0xFF004D40);
        r.set(w - topH * 2.3f, topH * 0.12f, w - topH * 0.2f, topH * 0.88f);
        c.drawRoundRect(r, topH * 0.3f, topH * 0.3f, p);
        float s = topH * 0.3f / pr;
        drawPeg(c, w - topH * 1.8f, m, s, false);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(String.valueOf(pegs), w - topH * 0.95f, m + p.getTextSize() * 0.35f, p);
        p.setFakeBoldText(false);
    }

    private void drawBoard(Canvas c) {
        float pulse = (float) (0.5 + 0.5 * Math.sin(tick * 0.3));
        // wooden cross
        p.setColor(0xFF5D3A1A);
        for (int i = 0; i < peg.length; i++) {
            if (!Levels.valid(i % S, i / S)) continue;
            r.set(cx(i) - cell * 0.56f, cy(i) - cell * 0.56f, cx(i) + cell * 0.56f, cy(i) + cell * 0.56f);
            c.drawRoundRect(r, cell * 0.3f, cell * 0.3f, p);
        }
        p.setColor(0xFFD9964B);
        for (int i = 0; i < peg.length; i++) {
            if (!Levels.valid(i % S, i / S)) continue;
            r.set(cx(i) - cell * 0.52f, cy(i) - cell * 0.52f, cx(i) + cell * 0.52f, cy(i) + cell * 0.52f);
            c.drawRoundRect(r, cell * 0.28f, cell * 0.28f, p);
        }
        // holes
        for (int i = 0; i < peg.length; i++) {
            if (!Levels.valid(i % S, i / S)) continue;
            p.setColor(0xFF4E2E12);
            c.drawCircle(cx(i), cy(i), cell * 0.28f, p);
            p.setColor(0xFF7A4B22);
            c.drawCircle(cx(i), cy(i) + cell * 0.04f, cell * 0.24f, p);
        }
        // legal targets of the selected peg
        if (sel >= 0) {
            for (int i = 0; i < peg.length; i++) {
                if (jumpOver(sel, i) < 0) continue;
                p.setColor(0x66FFFFFF);
                c.drawCircle(cx(i), cy(i), cell * (0.3f + 0.04f * pulse), p);
                p.setColor(0xFF66BB6A);
                c.drawCircle(cx(i), cy(i), cell * 0.17f, p);
            }
        }
        // hint
        if (hintFrom >= 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(cell * 0.09f);
            p.setColor(0xFFFFEB3B);
            c.drawCircle(cx(hintFrom), cy(hintFrom), pr * (1.1f + 0.2f * pulse), p);
            p.setColor(0xFF66BB6A);
            c.drawCircle(cx(hintTo), cy(hintTo), cell * (0.3f + 0.08f * pulse), p);
            p.setStyle(Paint.Style.FILL);
        }
        // pegs
        for (int i = 0; i < peg.length; i++) {
            if (!peg[i]) continue;
            if (animT < ANIM && i == animTo) continue;
            if (dragging && i == sel) continue;
            drawPeg(c, cx(i), cy(i), 1f, i == sel);
        }
        if (animT < ANIM) {
            float t = animT / (float) ANIM;
            drawPeg(c, cx(animOver), cy(animOver), 1f - t, false);
            float x = cx(animFrom) + (cx(animTo) - cx(animFrom)) * t;
            float y = cy(animFrom) + (cy(animTo) - cy(animFrom)) * t - (float) Math.sin(t * Math.PI) * cell * 0.35f;
            drawPeg(c, x, y, 1f + 0.25f * (float) Math.sin(t * Math.PI), false);
        }
        if (dragging && sel >= 0) drawPeg(c, dragX, dragY - cell * 0.4f, 1.25f, true);
    }

    private void drawPeg(Canvas c, float x, float y, float scale, boolean gold) {
        if (scale <= 0.02f) return;
        c.save();
        c.translate(x, y);
        c.scale(scale, scale);
        p.setShader(null);
        p.setColor(0x55000000);
        c.drawCircle(pr * 0.1f, pr * 0.18f, pr, p);
        p.setShader(gold ? goldShader : pegShader);
        c.drawCircle(0, 0, pr, p);
        p.setShader(null);
        c.restore();
    }

    private void drawStar(Canvas c, float x, float y, float rad, int color) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? rad : rad * 0.42f;
            float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        p.setColor(color);
        c.drawPath(path, p);
    }

    private void drawButtons(Canvas c) {
        for (int i = 0; i < NBTN; i++) {
            boolean off = (i == B_PREV && level == 0) || (i == B_NEXT && level >= unlocked)
                    || (i == B_UNDO && histLen == 0) || (i == B_HINT && state != PLAYING);
            boolean blink = i == B_UNDO && (stuck || tick < undoBlinkUntil) && (tick / 4) % 2 == 0;
            p.setStyle(Paint.Style.FILL);
            p.setColor(blink ? 0xFFFB8C00 : (btnDown == i ? 0xFF2E7D32 : 0xFF004D40));
            c.drawRoundRect(btn[i], botH * 0.2f, botH * 0.2f, p);
            float x = btn[i].centerX(), y = btn[i].centerY(), s = botH * 0.26f;
            p.setColor(off ? 0x55FFFFFF : 0xFFFFFFFF);
            p.setStrokeWidth(s * 0.3f);
            switch (i) {
                case B_PREV:
                    path.reset(); path.moveTo(x - s, y); path.lineTo(x + s * 0.7f, y - s); path.lineTo(x + s * 0.7f, y + s);
                    path.close(); c.drawPath(path, p);
                    break;
                case B_NEXT:
                    path.reset(); path.moveTo(x + s, y); path.lineTo(x - s * 0.7f, y - s); path.lineTo(x - s * 0.7f, y + s);
                    path.close(); c.drawPath(path, p);
                    break;
                case B_UNDO:
                    // half circle from right over the top to the left, arrow head pointing down on the left
                    p.setStyle(Paint.Style.STROKE);
                    r.set(x - s, y - s * 0.4f, x + s, y + s * 1.6f);
                    c.drawArc(r, 0, -180, false, p);
                    p.setStyle(Paint.Style.FILL);
                    path.reset(); path.moveTo(x - s, y + s * 1.05f); path.lineTo(x - s * 1.6f, y + s * 0.45f);
                    path.lineTo(x - s * 0.4f, y + s * 0.45f); path.close(); c.drawPath(path, p);
                    break;
                case B_HINT:
                    p.setColor(off ? 0x55FFEB3B : 0xFFFFEB3B);
                    c.drawCircle(x, y - s * 0.25f, s * 0.9f, p);
                    p.setColor(off ? 0x55FFFFFF : 0xFFBDBDBD);
                    r.set(x - s * 0.45f, y + s * 0.6f, x + s * 0.45f, y + s * 1.1f);
                    c.drawRect(r, p);
                    break;
                case B_RESTART:
                    p.setStyle(Paint.Style.STROKE);
                    r.set(x - s, y - s, x + s, y + s);
                    c.drawArc(r, -60, 290, false, p);
                    p.setStyle(Paint.Style.FILL);
                    float ex = x + s * 0.5f, ey = y - s * 0.87f;
                    path.reset(); path.moveTo(ex + s * 0.9f, ey - s * 0.1f); path.lineTo(ex - s * 0.2f, ey - s * 0.8f);
                    path.lineTo(ex - s * 0.3f, ey + s * 0.6f); path.close(); c.drawPath(path, p);
                    break;
            }
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void drawWin(Canvas c, int w, int h) {
        for (int i = 0; i < 36; i++) {
            float x = w * (((i * 37) % 100) / 100f);
            float y = (tick * 7 + i * 53) % (h + 40) - 20;
            p.setColor(CONFETTI[i % CONFETTI.length]);
            c.drawCircle(x, y, 4 + (i % 3) * 2, p);
        }
        boolean perfect = Levels.PEGS[level] == 32 && peg[Levels.CENTER];
        float y = boardY + S * cell * 0.5f;
        float rad = cell * (1.2f + 0.1f * (float) Math.sin(tick * 0.3));
        p.setColor(0x99000000);
        r.set(boardX, y - cell * 1.8f, boardX + S * cell, y + cell * 1.8f);
        c.drawRoundRect(r, cell * 0.4f, cell * 0.4f, p);
        if (perfect) {
            for (int i = -1; i <= 1; i++) drawStar(c, w / 2f + i * cell * 2f, y - cell * 0.2f, rad * 0.85f, 0xFFFDD835);
        } else {
            drawStar(c, w / 2f, y - cell * 0.2f, rad, 0xFFFDD835);
        }
        // "go on" arrow
        p.setColor(0xFF43A047);
        c.drawCircle(w / 2f, y + cell * 1.15f, cell * 0.5f, p);
        p.setColor(0xFFFFFFFF);
        path.reset();
        path.moveTo(w / 2f + cell * 0.22f, y + cell * 1.15f);
        path.lineTo(w / 2f - cell * 0.12f, y + cell * 0.9f);
        path.lineTo(w / 2f - cell * 0.12f, y + cell * 1.4f);
        path.close();
        c.drawPath(path, p);
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN: {
                downX = x; downY = y;
                btnDown = buttonAt(x, y);
                dragging = false;
                if (btnDown >= 0) { invalidate(); return true; }
                if (state != PLAYING || animT < ANIM) return true;
                int cl = cellAt(x, y);
                if (cl >= 0 && sel >= 0 && jumpOver(sel, cl) >= 0) {
                    jump(sel, cl);
                } else if (cl >= 0 && peg[cl]) {
                    wasSel = sel == cl;
                    sel = cl;
                    dragging = true;
                    dragX = x; dragY = y;
                    clearHint();
                } else {
                    sel = -1;
                }
                invalidate();
                kick();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (dragging) { dragX = x; dragY = y; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP:
                if (btnDown >= 0) {
                    if (buttonAt(x, y) == btnDown) press(btnDown);
                    btnDown = -1;
                    invalidate();
                } else if (state == WON) {
                    if (animT >= ANIM) nextLevel();
                } else if (dragging) {
                    dragging = false;
                    int cl = cellAt(x, y - cell * 0.4f);
                    if (cl < 0) cl = cellAt(x, y);
                    boolean moved = Math.abs(x - downX) + Math.abs(y - downY) > cell * 0.5f;
                    if (sel >= 0 && cl >= 0 && jumpOver(sel, cl) >= 0) jump(sel, cl);
                    else if (!moved && wasSel) sel = -1;
                    else if (moved) sel = -1;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                btnDown = -1;
                dragging = false;
                invalidate();
                return true;
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_MENU: undo(); return true;
            case KeyEvent.KEYCODE_SEARCH: load(level); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (state == WON) { nextLevel(); return true; }
                break;
        }
        return super.onKeyDown(code, e);
    }
}
