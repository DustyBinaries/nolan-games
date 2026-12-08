package com.nolan.hanoi;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * Torre de Hanoi. Move every disc from the left peg to the right peg, one at a time, never putting a
 * big disc on a small one. No losing: undo is unlimited and the hint shows the next move of the shortest solution.
 */
public class HanoiView extends View {
    private static final int[] DISCS = {2, 3, 4, 5, 6, 7};
    private static final int COUNT = DISCS.length;
    private static final int PEGS = 3, GOAL = 2;
    private static final int PLAYING = 0, WON = 1;
    private static final int B_PREV = 0, B_NEXT = 1, B_UNDO = 2, B_HINT = 3, B_RESTART = 4, NBTN = 5;
    private static final int ANIM = 10;
    private static final int[] COLORS = {0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA};
    private static final int[] CONFETTI = {0xFFE53935, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFFB8C00};

    private int level, unlocked, n;
    private final int[][] stack = new int[PEGS][8];   // disc sizes 1..n, bottom first
    private final int[] cnt = new int[PEGS];
    private int moves;
    private int state = PLAYING;
    private int sel = -1;
    private int[] hist = new int[2048];                // from, to
    private int histLen;

    // animation of the last move
    private int animFrom, animTo, animT = ANIM, animSlotFrom;
    private int tick;
    private boolean ticking;

    // hint / wrong move
    private int hintFrom = -1, hintTo = -1, badPeg = -1, badUntil;

    // layout
    private float colW, discH, baseY, poleW, minW, maxW;
    private int topH, botH;
    private final RectF[] btn = new RectF[NBTN];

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
            ticking = false;
            tick++;
            if (animT < ANIM) animT++;
            invalidate();
            if (needsTick()) kick();
        }
    };

    public HanoiView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("hanoi", Context.MODE_PRIVATE);
        unlocked = Math.max(0, Math.min(COUNT - 1, prefs.getInt("unlocked", 0)));
        level = Math.max(0, Math.min(unlocked, prefs.getInt("level", 0)));
        for (int i = 0; i < NBTN; i++) btn[i] = new RectF();
        p.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        load(level);
    }

    // ---------------------------------------------------------------- game logic

    private void load(int lv) {
        level = lv;
        n = DISCS[lv];
        for (int i = 0; i < PEGS; i++) cnt[i] = 0;
        for (int d = n; d >= 1; d--) stack[0][cnt[0]++] = d;
        moves = 0;
        histLen = 0;
        state = PLAYING;
        sel = -1;
        dragging = false;
        animT = ANIM;
        clearHint();
        badPeg = -1;
        prefs.edit().putInt("level", level).commit();
        invalidate();
        kick();
    }

    private void goTo(int lv) {
        if (lv < 0 || lv > unlocked || lv >= COUNT) return;
        load(lv);
    }

    private void nextLevel() {
        if (level + 1 < COUNT) goTo(level + 1);
        else load(0);
    }

    private int top(int peg) {
        return cnt[peg] == 0 ? 99 : stack[peg][cnt[peg] - 1];
    }

    private boolean canMove(int from, int to) {
        return from != to && cnt[from] > 0 && top(from) < top(to);
    }

    private void move(int from, int to) {
        if (state != PLAYING || !canMove(from, to)) return;
        animSlotFrom = cnt[from] - 1;
        int d = stack[from][--cnt[from]];
        stack[to][cnt[to]++] = d;
        moves++;
        if (histLen == hist.length) {
            System.arraycopy(hist, 2, hist, 0, hist.length - 2);
            histLen -= 2;
        }
        hist[histLen++] = from;
        hist[histLen++] = to;
        animFrom = from; animTo = to; animT = 0;
        sel = -1;
        clearHint();
        if (cnt[GOAL] == n) {
            state = WON;
            if (level + 1 < COUNT && level + 1 > unlocked) {
                unlocked = level + 1;
                prefs.edit().putInt("unlocked", unlocked).commit();
            }
        }
        invalidate();
        kick();
    }

    private void undo() {
        if (histLen == 0) return;
        int to = hist[--histLen], from = hist[--histLen];
        stack[from][cnt[from]++] = stack[to][--cnt[to]];
        moves--;
        state = PLAYING;
        sel = -1;
        dragging = false;
        animT = ANIM;
        clearHint();
        invalidate();
        kick();
    }

    private void clearHint() {
        hintFrom = hintTo = -1;
    }

    /** Next move of the shortest solution from the current position (all discs to the GOAL peg). */
    private void requestHint() {
        if (state != PLAYING) return;
        int[] where = new int[n + 1];
        for (int pg = 0; pg < PEGS; pg++) for (int j = 0; j < cnt[pg]; j++) where[stack[pg][j]] = pg;
        int target = GOAL, from = -1, to = -1;
        for (int d = n; d >= 1; d--) {
            if (where[d] == target) continue;
            from = where[d];
            to = target;
            target = PEGS * (PEGS - 1) / 2 - from - target;    // the third peg: 0+1+2 = 3
        }
        clearHint();
        sel = -1;
        hintFrom = from;
        hintTo = to;
        kick();
    }

    private boolean needsTick() {
        return animT < ANIM || state == WON || sel >= 0 || hintFrom >= 0 || tick < badUntil;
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

    private int minMoves() {
        return (1 << n) - 1;
    }

    private int stars() {
        int m = minMoves();
        if (moves <= m) return 3;
        if (moves * 2 <= m * 3) return 2;
        return 1;
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        topH = Math.round(h * 0.1f);
        botH = Math.round(h * 0.14f);
        colW = w / (float) PEGS;
        float region = h - topH - botH;
        discH = Math.min(region * 0.85f / 8f, w * 0.1f);
        baseY = h - botH - region * 0.1f;
        poleW = discH * 0.36f;
        maxW = colW * 0.94f;
        minW = colW * 0.3f;
        float bw = w / (float) NBTN, pad = bw * 0.08f;
        for (int i = 0; i < NBTN; i++) {
            btn[i].set(i * bw + pad, h - botH + botH * 0.1f, (i + 1) * bw - pad, h - botH * 0.1f);
        }
    }

    private int buttonAt(float x, float y) {
        for (int i = 0; i < NBTN; i++) if (btn[i].contains(x, y)) return i;
        return -1;
    }

    private int pegAt(float x, float y) {
        if (y < topH || y > getHeight() - botH) return -1;
        return Math.max(0, Math.min(PEGS - 1, (int) (x / colW)));
    }

    private float px(int peg) { return (peg + 0.5f) * colW; }
    private float slotY(int slot) { return baseY - (slot + 0.5f) * discH; }
    private float poleTop() { return baseY - (n + 1) * discH; }
    private float liftY() { return poleTop() - discH * 0.6f; }
    private float discW(int d) { return n == 1 ? maxW : minW + (maxW - minW) * (d - 1) / (n - 1); }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF283593);
        c.drawRect(0, 0, w, h, p);
        drawTop(c, w);
        drawBoard(c, w);
        drawButtons(c);
        if (state == WON) drawWin(c, w, h);
    }

    private void drawTop(Canvas c, int w) {
        float m = topH * 0.5f;
        p.setColor(0xFF1A237E);
        r.set(topH * 0.2f, topH * 0.12f, topH * 1.9f, topH * 0.88f);
        c.drawRoundRect(r, topH * 0.3f, topH * 0.3f, p);
        drawStar(c, topH * 0.62f, m, topH * 0.26f, 0xFFFDD835);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        p.setTextSize(topH * 0.5f);
        c.drawText(String.valueOf(level + 1), topH * 1.3f, m + p.getTextSize() * 0.35f, p);
        // moves / minimum
        p.setColor(0xFF1A237E);
        r.set(w - topH * 3.4f, topH * 0.12f, w - topH * 0.2f, topH * 0.88f);
        c.drawRoundRect(r, topH * 0.3f, topH * 0.3f, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(topH * 0.46f);
        c.drawText(moves + " / " + minMoves(), w - topH * 1.8f, m + p.getTextSize() * 0.35f, p);
        p.setFakeBoldText(false);
    }

    private void drawBoard(Canvas c, int w) {
        float pulse = (float) (0.5 + 0.5 * Math.sin(tick * 0.3));
        // base
        p.setColor(0xFF5D4037);
        r.set(colW * 0.04f, baseY, w - colW * 0.04f, baseY + discH * 0.45f);
        c.drawRoundRect(r, discH * 0.2f, discH * 0.2f, p);
        // wrong-move flash
        if (badPeg >= 0 && tick < badUntil && (tick / 2) % 2 == 0) {
            p.setColor(0x66E53935);
            r.set(badPeg * colW + colW * 0.04f, poleTop() - discH, (badPeg + 1) * colW - colW * 0.04f, baseY);
            c.drawRoundRect(r, discH * 0.3f, discH * 0.3f, p);
        }
        // poles
        for (int i = 0; i < PEGS; i++) {
            p.setColor(i == GOAL ? 0xFFFFF59D : 0xFFD7CCC8);
            r.set(px(i) - poleW / 2, poleTop(), px(i) + poleW / 2, baseY);
            c.drawRoundRect(r, poleW / 2, poleW / 2, p);
        }
        drawStar(c, px(GOAL), poleTop() - discH * 0.55f, discH * 0.5f, 0xFFFDD835);
        // hint
        if (hintFrom >= 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(discH * 0.16f);
            p.setColor(0xFFFFEB3B);
            float hw = discW(top(hintFrom)) / 2 + discH * (0.15f + 0.15f * pulse);
            r.set(px(hintFrom) - hw, slotY(cnt[hintFrom] - 1) - discH * 0.65f,
                    px(hintFrom) + hw, slotY(cnt[hintFrom] - 1) + discH * 0.65f);
            c.drawRoundRect(r, discH * 0.5f, discH * 0.5f, p);
            p.setColor(0xFF66BB6A);
            c.drawCircle(px(hintTo), liftY() - discH * 0.1f, discH * (0.5f + 0.2f * pulse), p);
            p.setStyle(Paint.Style.FILL);
        }
        // discs
        for (int pg = 0; pg < PEGS; pg++) {
            for (int j = 0; j < cnt[pg]; j++) {
                boolean topDisc = j == cnt[pg] - 1;
                if (animT < ANIM && pg == animTo && topDisc) continue;
                int d = stack[pg][j];
                if (topDisc && pg == sel) {
                    if (dragging) continue;
                    drawDisc(c, px(pg), liftY() - discH * 0.1f * pulse, d, true);
                } else {
                    drawDisc(c, px(pg), slotY(j), d, false);
                }
            }
        }
        if (animT < ANIM) {
            float t = animT / (float) ANIM;
            float y0 = slotY(animSlotFrom), y1 = slotY(cnt[animTo] - 1), ly = liftY();
            float x0 = px(animFrom), x1 = px(animTo), x, y;
            if (t < 0.34f) { float u = t / 0.34f; x = x0; y = y0 + (ly - y0) * u; }
            else if (t < 0.66f) { float u = (t - 0.34f) / 0.32f; x = x0 + (x1 - x0) * u; y = ly; }
            else { float u = (t - 0.66f) / 0.34f; x = x1; y = ly + (y1 - ly) * u; }
            drawDisc(c, x, y, stack[animTo][cnt[animTo] - 1], false);
        }
        if (dragging && sel >= 0 && cnt[sel] > 0) drawDisc(c, dragX, dragY - discH * 0.8f, top(sel), true);
    }

    private void drawDisc(Canvas c, float x, float y, int d, boolean lifted) {
        float hw = discW(d) / 2, hh = discH * 0.46f;
        int col = COLORS[(d - 1) * (COLORS.length - 1) / Math.max(1, n - 1) % COLORS.length];
        p.setColor(0x55000000);
        r.set(x - hw + discH * 0.06f, y - hh + discH * 0.1f, x + hw + discH * 0.06f, y + hh + discH * 0.1f);
        c.drawRoundRect(r, hh, hh, p);
        p.setColor(lifted ? 0xFFFFFFFF : darker(col));
        r.set(x - hw, y - hh, x + hw, y + hh);
        c.drawRoundRect(r, hh, hh, p);
        p.setColor(col);
        r.set(x - hw + 2, y - hh + 2, x + hw - 2, y + hh - 2);
        c.drawRoundRect(r, hh - 2, hh - 2, p);
        p.setColor(0x44FFFFFF);
        r.set(x - hw * 0.8f, y - hh * 0.7f, x + hw * 0.8f, y - hh * 0.1f);
        c.drawRoundRect(r, hh * 0.4f, hh * 0.4f, p);
    }

    private static int darker(int col) {
        return 0xFF000000 | (((col >> 16 & 0xFF) * 6 / 10) << 16) | (((col >> 8 & 0xFF) * 6 / 10) << 8) | ((col & 0xFF) * 6 / 10);
    }

    private void drawStar(Canvas c, float x, float y, float rad, int color) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? rad : rad * 0.42f;
            float sx = x + (float) Math.cos(a) * rr, sy = y + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(sx, sy); else path.lineTo(sx, sy);
        }
        path.close();
        p.setColor(color);
        c.drawPath(path, p);
    }

    private void drawButtons(Canvas c) {
        for (int i = 0; i < NBTN; i++) {
            boolean off = (i == B_PREV && level == 0) || (i == B_NEXT && level >= unlocked)
                    || (i == B_UNDO && histLen == 0) || (i == B_HINT && state != PLAYING);
            p.setStyle(Paint.Style.FILL);
            p.setColor(btnDown == i ? 0xFF3949AB : 0xFF1A237E);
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
        int st = stars();
        float y = h * 0.45f, u = w / 7f;
        float rad = u * (1.1f + 0.08f * (float) Math.sin(tick * 0.3));
        p.setColor(0x99000000);
        r.set(u * 0.3f, y - u * 1.9f, w - u * 0.3f, y + u * 1.9f);
        c.drawRoundRect(r, u * 0.4f, u * 0.4f, p);
        for (int i = 0; i < 3; i++) {
            drawStar(c, w / 2f + (i - 1) * u * 2f, y - u * 0.3f, rad, i < st ? 0xFFFDD835 : 0xFF616161);
        }
        p.setColor(0xFF43A047);
        c.drawCircle(w / 2f, y + u * 1.05f, u * 0.5f, p);
        p.setColor(0xFFFFFFFF);
        path.reset();
        path.moveTo(w / 2f + u * 0.22f, y + u * 1.05f);
        path.lineTo(w / 2f - u * 0.12f, y + u * 0.8f);
        path.lineTo(w / 2f - u * 0.12f, y + u * 1.3f);
        path.close();
        c.drawPath(path, p);
    }

    // ---------------------------------------------------------------- input

    private void tryMove(int from, int to) {
        if (canMove(from, to)) {
            move(from, to);
        } else if (from != to) {
            badPeg = to;
            badUntil = tick + 12;
            sel = -1;
            kick();
        }
    }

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
                int pg = pegAt(x, y);
                if (pg >= 0 && sel >= 0 && pg != sel) {
                    tryMove(sel, pg);
                } else if (pg >= 0 && cnt[pg] > 0) {
                    wasSel = sel == pg;
                    sel = pg;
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
                    int pg = pegAt(x, y);
                    boolean moved = Math.abs(x - downX) + Math.abs(y - downY) > colW * 0.3f;
                    if (sel >= 0 && pg >= 0 && pg != sel && moved) tryMove(sel, pg);
                    else if (!moved && wasSel) sel = -1;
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
