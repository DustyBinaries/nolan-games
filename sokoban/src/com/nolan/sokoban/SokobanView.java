package com.nolan.sokoban;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * Puppy Boxes: a gentle Sokoban. Push every wooden box onto a star.
 * No losing, no timer: undo is unlimited and restart is one tap away.
 */
public class SokobanView extends View {
    private static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};
    private static final int PLAYING = 0, WON = 1;
    private static final int B_PREV = 0, B_NEXT = 1, B_UNDO = 2, B_RESTART = 3, NBTN = 4;

    // current level
    private int level, unlocked;
    private int cols, rows;
    private boolean[][] wall, star, inside;
    private boolean[][] box;
    private int px, py, face = DOWN;
    private int state = PLAYING;
    private int moves;
    private int[] hist = new int[4096];   // dir | 4 if a box was pushed
    private int histLen;
    private int tick;

    // layout
    private int cell, boardX, boardY, topH, botH;
    private final RectF[] btn = new RectF[NBTN];

    // touch
    private float ax, ay;
    private boolean dragged;
    private int btnDown = -1;

    private final Paint p = new Paint();
    private final Path path = new Path();
    private final RectF r = new RectF();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (state == WON) {
                tick++;
                invalidate();
                sendEmptyMessageDelayed(0, 50);
            }
        }
    };

    public SokobanView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("sokoban", Context.MODE_PRIVATE);
        int n = Levels.ALL.length;
        unlocked = Math.max(0, Math.min(n - 1, prefs.getInt("unlocked", 0)));
        level = Math.max(0, Math.min(unlocked, prefs.getInt("level", 0)));
        for (int i = 0; i < NBTN; i++) btn[i] = new RectF();
        p.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        load(level);
    }

    // ---------------------------------------------------------------- level handling

    private void load(int n) {
        level = n;
        String[] src = Levels.ALL[n];
        rows = src.length;
        cols = 0;
        for (int i = 0; i < rows; i++) cols = Math.max(cols, src[i].length());
        wall = new boolean[rows][cols];
        star = new boolean[rows][cols];
        box = new boolean[rows][cols];
        inside = new boolean[rows][cols];
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < src[y].length(); x++) {
                char ch = src[y].charAt(x);
                if (ch == '#') wall[y][x] = true;
                if (ch == '.' || ch == '*' || ch == '+') star[y][x] = true;
                if (ch == '$' || ch == '*') box[y][x] = true;
                if (ch == '@' || ch == '+') { px = x; py = y; }
            }
        }
        floodInside(px, py);
        face = DOWN;
        histLen = 0;
        moves = 0;
        state = PLAYING;
        handler.removeMessages(0);
        prefs.edit().putInt("level", level).commit();
        layout();
        invalidate();
    }

    private void floodInside(int x, int y) {
        if (x < 0 || y < 0 || x >= cols || y >= rows || wall[y][x] || inside[y][x]) return;
        inside[y][x] = true;
        for (int d = 0; d < 4; d++) floodInside(x + DX[d], y + DY[d]);
    }

    private void restart() {
        load(level);
    }

    private void goTo(int n) {
        if (n < 0 || n > unlocked || n >= Levels.ALL.length) return;
        load(n);
    }

    private void nextLevel() {
        if (level + 1 < Levels.ALL.length) goTo(level + 1);
        else load(0);          // finished them all: start over, he can play again
    }

    // ---------------------------------------------------------------- game logic

    private void move(int d) {
        if (state != PLAYING) return;
        face = d;
        int nx = px + DX[d], ny = py + DY[d];
        if (nx < 0 || ny < 0 || nx >= cols || ny >= rows || wall[ny][nx]) { invalidate(); return; }
        int code = d;
        if (box[ny][nx]) {
            int bx = nx + DX[d], by = ny + DY[d];
            if (bx < 0 || by < 0 || bx >= cols || by >= rows || wall[by][bx] || box[by][bx]) {
                invalidate();
                return;
            }
            box[ny][nx] = false;
            box[by][bx] = true;
            code |= 4;
        }
        px = nx;
        py = ny;
        moves++;
        if (histLen == hist.length) {      // keep the most recent half
            System.arraycopy(hist, hist.length / 2, hist, 0, hist.length / 2);
            histLen = hist.length / 2;
        }
        hist[histLen++] = code;
        if (solved()) win();
        invalidate();
    }

    private void undo() {
        if (histLen == 0) return;
        if (state == WON) return;
        int code = hist[--histLen];
        int d = code & 3;
        if ((code & 4) != 0) {
            int bx = px + DX[d], by = py + DY[d];
            box[by][bx] = false;
            box[py][px] = true;
        }
        px -= DX[d];
        py -= DY[d];
        face = d;
        moves--;
        invalidate();
    }

    private boolean solved() {
        for (int y = 0; y < rows; y++)
            for (int x = 0; x < cols; x++)
                if (box[y][x] && !star[y][x]) return false;
        return true;
    }

    private void win() {
        state = WON;
        tick = 0;
        if (level + 1 < Levels.ALL.length && level + 1 > unlocked) {
            unlocked = level + 1;
            prefs.edit().putInt("unlocked", unlocked).commit();
        }
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, 50);
    }

    public void pause() {
        handler.removeMessages(0);
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        layout();
    }

    private void layout() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        topH = h / 9;
        botH = h / 7;
        int availH = h - topH - botH;
        cell = Math.min(w / cols, availH / rows);
        cell = Math.min(cell, w / 5);          // tiny levels shouldn't turn into giant blobs
        boardX = (w - cell * cols) / 2;
        boardY = topH + (availH - cell * rows) / 2;

        int pad = Math.max(4, w / 40);
        int bh = topH - pad;
        btn[B_PREV].set(pad, pad / 2f, pad + bh * 1.4f, pad / 2f + bh);
        btn[B_NEXT].set(w - pad - bh * 1.4f, pad / 2f, w - pad, pad / 2f + bh);
        float bw = w / 2f - pad * 1.5f;
        float by = h - botH + pad;
        btn[B_UNDO].set(pad, by, pad + bw, h - pad);
        btn[B_RESTART].set(w - pad - bw, by, w - pad, h - pad);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(120, 200, 235));       // sky
        c.drawRect(0, 0, w, h, p);

        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                float l = boardX + x * cell, t = boardY + y * cell;
                if (wall[y][x]) drawWall(c, l, t);
                else if (inside[y][x]) drawFloor(c, l, t, (x + y) % 2 == 0);
            }
        }
        for (int y = 0; y < rows; y++)
            for (int x = 0; x < cols; x++)
                if (star[y][x]) drawStar(c, boardX + x * cell + cell / 2f, boardY + y * cell + cell / 2f,
                        cell * 0.38f, Color.rgb(255, 214, 0), Color.rgb(230, 150, 0));
        for (int y = 0; y < rows; y++)
            for (int x = 0; x < cols; x++)
                if (box[y][x]) drawBox(c, boardX + x * cell, boardY + y * cell, star[y][x]);
        drawPuppy(c, boardX + px * cell, boardY + py * cell);

        drawBars(c, w, h);
        if (state == WON) drawWin(c, w, h);
    }

    private void drawFloor(Canvas c, float l, float t, boolean alt) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(alt ? Color.rgb(247, 232, 180) : Color.rgb(240, 220, 160));
        c.drawRect(l, t, l + cell, t + cell, p);
    }

    private void drawWall(Canvas c, float l, float t) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(190, 90, 60));
        c.drawRect(l, t, l + cell, t + cell, p);
        p.setColor(Color.rgb(235, 200, 180));        // mortar
        float m = Math.max(1, cell / 16f);
        float half = cell / 2f;
        c.drawRect(l, t + half - m / 2, l + cell, t + half + m / 2, p);
        c.drawRect(l, t, l + cell, t + m / 2, p);
        c.drawRect(l, t + cell - m / 2, l + cell, t + cell, p);
        c.drawRect(l + half - m / 2, t, l + half + m / 2, t + half, p);
        c.drawRect(l + cell / 4f - m / 2, t + half, l + cell / 4f + m / 2, t + cell, p);
        c.drawRect(l + cell * 0.75f - m / 2, t + half, l + cell * 0.75f + m / 2, t + cell, p);
    }

    private void drawBox(Canvas c, float l, float t, boolean done) {
        float g = cell * 0.08f;
        r.set(l + g, t + g, l + cell - g, t + cell - g);
        p.setStyle(Paint.Style.FILL);
        p.setColor(done ? Color.rgb(90, 200, 90) : Color.rgb(205, 140, 60));
        c.drawRoundRect(r, cell * 0.12f, cell * 0.12f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2, cell * 0.08f));
        p.setColor(done ? Color.rgb(40, 130, 50) : Color.rgb(120, 70, 25));
        c.drawRoundRect(r, cell * 0.12f, cell * 0.12f, p);
        p.setStrokeWidth(Math.max(1, cell * 0.06f));
        c.drawLine(r.left, r.top, r.right, r.bottom, p);
        c.drawLine(r.left, r.bottom, r.right, r.top, p);
        p.setStyle(Paint.Style.FILL);
        if (done) {
            drawStar(c, l + cell / 2f, t + cell / 2f, cell * 0.22f, Color.rgb(255, 235, 59), Color.rgb(230, 150, 0));
        }
    }

    private void drawStar(Canvas c, float cx, float cy, float rad, int fill, int line) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? rad : rad * 0.45f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, cell / 24f));
        p.setColor(line);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void drawPuppy(Canvas c, float l, float t) {
        float cx = l + cell / 2f, cy = t + cell / 2f, u = cell / 100f;
        p.setStyle(Paint.Style.FILL);
        // floppy ears
        p.setColor(Color.rgb(110, 70, 40));
        r.set(cx - 44 * u, cy - 34 * u, cx - 20 * u, cy + 14 * u);
        c.drawOval(r, p);
        r.set(cx + 20 * u, cy - 34 * u, cx + 44 * u, cy + 14 * u);
        c.drawOval(r, p);
        // face
        p.setColor(Color.rgb(235, 180, 110));
        c.drawCircle(cx, cy, 34 * u, p);
        // muzzle
        p.setColor(Color.rgb(250, 230, 200));
        r.set(cx - 18 * u, cy + 2 * u, cx + 18 * u, cy + 30 * u);
        c.drawOval(r, p);
        // eyes look where he's heading
        float ex = DX[face] * 4 * u, ey = DY[face] * 4 * u;
        for (int s = -1; s <= 1; s += 2) {
            float x = cx + s * 14 * u;
            p.setColor(Color.WHITE);
            c.drawCircle(x, cy - 8 * u, 10 * u, p);
            p.setColor(Color.rgb(30, 30, 30));
            c.drawCircle(x + ex, cy - 8 * u + ey, 5 * u, p);
        }
        // nose and tongue
        p.setColor(Color.rgb(30, 30, 30));
        r.set(cx - 7 * u, cy + 6 * u, cx + 7 * u, cy + 15 * u);
        c.drawOval(r, p);
        p.setColor(Color.rgb(240, 100, 120));
        r.set(cx - 5 * u, cy + 20 * u, cx + 5 * u, cy + 34 * u);
        c.drawOval(r, p);
    }

    private void drawBars(Canvas c, int w, int h) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(60, 100, 170));
        c.drawRect(0, 0, w, topH, p);
        c.drawRect(0, h - botH, w, h, p);

        // level number between the arrows
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        p.setTextSize(topH * 0.6f);
        c.drawText(String.valueOf(level + 1), w / 2f, topH * 0.5f + p.getTextSize() * 0.35f, p);
        p.setFakeBoldText(false);
        // little dots: how far he has got
        float dot = Math.max(2, w / 80f);
        int n = Levels.ALL.length;
        float gap = dot * 3.2f, x0 = (w - gap * (n - 1)) / 2f;
        for (int i = 0; i < n; i++) {
            p.setColor(i == level ? Color.rgb(255, 214, 0) : (i <= unlocked ? Color.WHITE : Color.rgb(40, 70, 130)));
            c.drawCircle(x0 + i * gap, topH - dot * 1.6f, dot, p);
        }

        drawButton(c, B_PREV, level > 0);
        drawButton(c, B_NEXT, level < unlocked);
        drawButton(c, B_UNDO, histLen > 0);
        drawButton(c, B_RESTART, true);
    }

    private void drawButton(Canvas c, int id, boolean enabled) {
        RectF b = btn[id];
        p.setStyle(Paint.Style.FILL);
        int base = (id == B_PREV || id == B_NEXT) ? Color.rgb(255, 170, 40) : (id == B_UNDO ? Color.rgb(60, 180, 90) : Color.rgb(235, 90, 80));
        p.setColor(enabled ? base : Color.rgb(90, 110, 150));
        c.drawRoundRect(b, b.height() * 0.3f, b.height() * 0.3f, p);
        p.setColor(enabled ? Color.WHITE : Color.rgb(140, 155, 190));
        float cx = b.centerX(), cy = b.centerY(), s = b.height() * 0.28f;
        switch (id) {
            case B_PREV:
            case B_NEXT: {
                float d = id == B_PREV ? -1 : 1;
                path.reset();
                path.moveTo(cx + d * s, cy);
                path.lineTo(cx - d * s * 0.8f, cy - s);
                path.lineTo(cx - d * s * 0.8f, cy + s);
                path.close();
                c.drawPath(path, p);
                break;
            }
            case B_UNDO:
                curvedArrow(c, cx, cy, s * 1.1f, true);
                break;
            default:
                curvedArrow(c, cx, cy, s * 1.1f, false);
                break;
        }
    }

    /** Circular arrow. Restart turns clockwise; undo is the mirror image (counter-clockwise). */
    private void curvedArrow(Canvas c, float cx, float cy, float rad, boolean undo) {
        c.save();
        if (undo) c.scale(-1, 1, cx, cy);
        float start = -70, sweep = undo ? 250 : 290;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rad * 0.45f);
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(r, start, sweep, false, p);
        p.setStyle(Paint.Style.FILL);
        double e = Math.toRadians(start + sweep);
        float ca = (float) Math.cos(e), sa = (float) Math.sin(e);
        float ex = cx + ca * rad, ey = cy + sa * rad;
        float k = rad * 0.8f;
        path.reset();
        path.moveTo(ex - sa * k * 1.1f, ey + ca * k * 1.1f);     // tip, along the clockwise tangent
        path.lineTo(ex + ca * k, ey + sa * k);
        path.lineTo(ex - ca * k, ey - sa * k);
        path.close();
        c.drawPath(path, p);
        c.restore();
    }

    private void drawWin(Canvas c, int w, int h) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb(110, 255, 255, 255));
        c.drawRect(0, topH, w, h - botH, p);
        // falling confetti stars
        int[] col = {Color.rgb(255, 214, 0), Color.rgb(235, 90, 80), Color.rgb(60, 180, 90),
                Color.rgb(60, 100, 170), Color.rgb(255, 130, 200)};
        for (int i = 0; i < 24; i++) {
            float x = ((i * 53) % 100) / 100f * w;
            float speed = 3 + (i % 5);
            float y = topH + ((i * 37 + tick * speed) % (h - topH - botH));
            drawStar(c, x, y, w / 22f, col[i % col.length], Color.WHITE);
        }
        // big bouncing star with the puppy
        float cx = w / 2f, cy = h / 2f + (float) Math.sin(tick * 0.3) * h / 40f;
        drawStar(c, cx, cy, w * 0.33f, Color.rgb(255, 214, 0), Color.rgb(230, 150, 0));
        int save = cell;
        cell = (int) (w * 0.28f);
        drawPuppy(c, cx - cell / 2f, cy - cell / 2f);
        cell = save;
        // "go on" arrow
        RectF b = btn[B_NEXT];
        float s = b.height() * 0.5f, pulse = 1 + 0.15f * (float) Math.sin(tick * 0.4);
        float ax2 = cx, ay2 = h - botH - s * 1.6f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(60, 180, 90));
        c.drawCircle(ax2, ay2, s * 1.2f * pulse, p);
        p.setColor(Color.WHITE);
        path.reset();
        path.moveTo(ax2 + s * 0.7f * pulse, ay2);
        path.lineTo(ax2 - s * 0.5f * pulse, ay2 - s * 0.7f * pulse);
        path.lineTo(ax2 - s * 0.5f * pulse, ay2 + s * 0.7f * pulse);
        path.close();
        c.drawPath(path, p);
    }

    // ---------------------------------------------------------------- input

    private int buttonAt(float x, float y) {
        for (int i = 0; i < NBTN; i++) if (btn[i].contains(x, y)) return i;
        return -1;
    }

    private void press(int id) {
        switch (id) {
            case B_PREV: goTo(level - 1); break;
            case B_NEXT: goTo(level + 1); break;
            case B_UNDO: undo(); break;
            default: restart(); break;
        }
    }

    private static int dirOf(float dx, float dy) {
        if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? RIGHT : LEFT;
        return dy > 0 ? DOWN : UP;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                ax = x; ay = y;
                dragged = false;
                btnDown = buttonAt(x, y);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (btnDown >= 0 || state != PLAYING) return true;
                float dx = x - ax, dy = y - ay, thr = Math.max(cell * 0.7f, 16);
                if (Math.max(Math.abs(dx), Math.abs(dy)) >= thr) {
                    move(dirOf(dx, dy));
                    ax = x; ay = y;
                    dragged = true;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (btnDown >= 0) {
                    if (buttonAt(x, y) == btnDown) press(btnDown);
                } else if (state == WON) {
                    nextLevel();
                } else if (!dragged) {
                    // tap: step towards the tapped side of the puppy
                    float tx = x - (boardX + px * cell + cell / 2f);
                    float ty = y - (boardY + py * cell + cell / 2f);
                    if (Math.abs(tx) + Math.abs(ty) > cell * 0.3f) move(dirOf(tx, ty));
                }
                btnDown = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                btnDown = -1;
                return true;
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (state == WON) {
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                nextLevel();
                return true;
            }
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: move(UP); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(RIGHT); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(DOWN); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: move(LEFT); return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_DPAD_CENTER: undo(); return true;
            case KeyEvent.KEYCODE_SEARCH: restart(); return true;
        }
        return super.onKeyDown(code, e);
    }
}
