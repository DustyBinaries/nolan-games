package com.nolan.breakout;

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

import java.util.ArrayList;

/** Breakout. The world is a fixed 240x360 "screen" scaled to fit the device. */
public class BreakoutView extends View {
    private static final int TITLE = 0, PLAY = 1, OVER = 2, CLEAR = 3;
    private static final int FRAME_MS = 33;
    private static final float W = 240, H = 360;
    private static final int COLS = 8, ROWS = 8;
    private static final float BW = 28, BH = 13, BX = 8, BY = 44;
    private static final float PY = 332, PH = 10, R = 4.5f;
    private static final int LIVES = 5;

    private static final String[][] LEVELS = {
        {"11111111", "11111111", "11111111", "11111111"},
        {"1.1.1.1.", ".1.1.1.1", "1.1.1.1.", ".1.1.1.1", "11111111"},
        {"...11...", "..1111..", ".111111.", "11111111", "22222222"},
        {"22222222", "11111111", "11111111", "22222222", "11111111"},
        {"1......1", "21....12", "121..121", "2121.212", "12121212", "11111111"},
        {"22222222", "2......2", "2.1111.2", "2.1221.2", "2.1111.2", "2......2", "22222222"},
    };
    private static final int[] ROW_COLORS = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFEC407A, 0xFF00ACC1
    };

    private static class Drop {
        float x, y;
        int type;
    }

    private final byte[][] bricks = new byte[ROWS][COLS];
    private final ArrayList<Drop> drops = new ArrayList<Drop>();

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE;
    private int score, best, lives, level, left, wideT, slowT, msgT, overT, frame;
    private float px, bx, by, dx, dy, pw = 56;
    private boolean stuck, touching, paused;
    private int keyDir;
    private float tx;
    private String msg = "";

    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final SharedPreferences prefs;
    private final Sfx sfx;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            step();
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public BreakoutView(Context c) {
        super(c);
        sfx = new Sfx(c);
        prefs = c.getSharedPreferences("breakout", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        setFocusable(true);
        setFocusableInTouchMode(true);
        px = W / 2;
        loadLevel();
    }

    public void release() { sfx.release(); }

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

    private void loadLevel() {
        String[] rows = LEVELS[level % LEVELS.length];
        left = 0;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                char ch = r < rows.length ? rows[r].charAt(c) : '.';
                bricks[r][c] = (byte) (ch == '.' ? 0 : ch - '0');
                if (bricks[r][c] > 0) left++;
            }
        }
        drops.clear();
        wideT = 0; slowT = 0;
        pw = 56;
        resetBall();
    }

    private void resetBall() {
        stuck = true;
        bx = px; by = PY - R;
        dx = 0.4f; dy = -0.917f;
    }

    private void startGame() {
        score = 0; lives = LIVES; level = 0;
        px = W / 2;
        loadLevel();
        state = PLAY;
    }

    private float speed() {
        float s = 3.6f + 0.35f * Math.min(level, 8);
        return slowT > 0 ? s * 0.7f : s;
    }

    private void launch() {
        stuck = false;
        sfx.play("launch");
        float a = (px - W / 2) / W * 0.5f; // slight aim from paddle position
        dx = a; dy = -1;
        norm();
    }

    private void norm() {
        float l = (float) Math.sqrt(dx * dx + dy * dy);
        dx /= l; dy /= l;
        // never let the ball get too flat (boring, endless)
        if (Math.abs(dy) < 0.3f) {
            dy = dy < 0 ? -0.3f : 0.3f;
            dx = dx < 0 ? -0.954f : 0.954f;
        }
    }

    private void step() {
        frame++;
        if (state == OVER) { overT++; return; }
        if (state == CLEAR) {
            if (--msgT <= 0) { level++; loadLevel(); state = PLAY; }
            return;
        }
        if (state != PLAY) return;

        // paddle
        if (touching) {
            px = tx;
        }
        px += keyDir * 6;
        if (wideT > 0 && --wideT == 0) pw = 56;
        else if (wideT > 0) pw = 84;
        if (slowT > 0) slowT--;
        px = clamp(px, pw / 2, W - pw / 2);
        if (msgT > 0) msgT--;

        // drops
        for (int i = drops.size() - 1; i >= 0; i--) {
            Drop d = drops.get(i);
            d.y += 2;
            if (d.y > PY - 6 && d.y < PY + PH + 6 && Math.abs(d.x - px) < pw / 2 + 8) {
                collect(d.type);
                drops.remove(i);
            } else if (d.y > H + 10) {
                drops.remove(i);
            }
        }

        if (stuck) {
            bx = px; by = PY - R;
            return;
        }

        float sp = speed();
        int n = (int) Math.ceil(sp / 2.5f);
        float sx = dx * sp / n, sy = dy * sp / n;
        for (int i = 0; i < n && state == PLAY && !stuck; i++) {
            bx += sx;
            if (bx < R) { bx = R; sx = -sx; dx = -dx; sfx.play("wall"); }
            if (bx > W - R) { bx = W - R; sx = -sx; dx = -dx; sfx.play("wall"); }
            if (hitBricks()) { bx -= sx; sx = -sx; dx = -dx; }
            by += sy;
            if (by < R + 24) { by = R + 24; sy = -sy; dy = -dy; sfx.play("wall"); }
            if (hitBricks()) { by -= sy; sy = -sy; dy = -dy; }
            if (dy > 0 && by + R >= PY && by + R <= PY + PH + 4 && bx > px - pw / 2 - R && bx < px + pw / 2 + R) {
                by = PY - R;
                sfx.play("paddle");
                float off = clamp((bx - px) / (pw / 2 + R), -1, 1);
                dx = off * 0.95f; dy = -1;
                norm();
                sx = dx * sp / n; sy = dy * sp / n;
            }
            if (by - R > H) {
                lives--;
                if (lives > 0) sfx.play("life");
                wideT = 0; pw = 56;
                if (lives <= 0) {
                    state = OVER; overT = 0;
                    sfx.play("over");
                    if (score > best) { best = score; prefs.edit().putInt("best", best).commit(); }
                } else {
                    resetBall();
                }
            }
        }
    }

    /** True if the ball overlaps a brick (and damages it). */
    private boolean hitBricks() {
        int c0 = (int) ((bx - R - BX) / BW), c1 = (int) ((bx + R - BX) / BW);
        int r0 = (int) ((by - R - BY) / BH), r1 = (int) ((by + R - BY) / BH);
        for (int r = Math.max(r0, 0); r <= r1 && r < ROWS; r++) {
            for (int c = Math.max(c0, 0); c <= c1 && c < COLS; c++) {
                if (bricks[r][c] == 0) continue;
                bricks[r][c]--;
                if (bricks[r][c] == 0) {
                    left--;
                    sfx.play("brick");
                    score += 10 * (ROWS - r) / 2 + 5;
                    if ((frame * 7 + r * 13 + c * 5) % 6 == 0) {
                        Drop d = new Drop();
                        d.x = BX + c * BW + BW / 2; d.y = BY + r * BH;
                        d.type = (frame + c) % 3;
                        drops.add(d);
                    }
                    if (left == 0) {
                        state = CLEAR; msgT = 60; msg = "Level " + (level + 1) + " clear!";
                        score += 50;
                        sfx.play("win");
                    }
                } else {
                    sfx.play("hit");
                    score += 2;
                }
                return true;
            }
        }
        return false;
    }

    private void collect(int type) {
        score += 20;
        sfx.play("power");
        if (type == 0) { wideT = 450; pw = 84; }
        else if (type == 1) slowT = 360;
        else if (lives < 9) lives++;
    }

    private float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ------------------------------------------------------------------ input

    private float wx(float x) { return (x - ox) / scale; }

    private void tapAction() {
        if (state == TITLE) startGame();
        else if (state == OVER && overT > 30) state = TITLE;
        else if (state == PLAY && stuck) launch();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        tx = wx(e.getX());
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            touching = true;
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            touching = false;
            if (a == MotionEvent.ACTION_UP) tapAction();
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
            case KeyEvent.KEYCODE_DPAD_LEFT: keyDir = -1; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: keyDir = 1; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() == 0) tapAction();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (keyDir < 0) keyDir = 0; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (keyDir > 0) keyDir = 0; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: return true;
        }
        return super.onKeyUp(code, e);
    }

    // ------------------------------------------------------------------ drawing

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        paint.setTextSize(size);
        paint.setTextAlign(al);
        paint.setColor(0xFF000000);
        c.drawText(s, x + 1, y + 1, paint);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    private void drawBricks(Canvas c) {
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                int hp = bricks[r][col];
                if (hp == 0) continue;
                float l = BX + col * BW, t = BY + r * BH;
                rect.set(l + 1, t + 1, l + BW - 1, t + BH - 1);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(hp > 1 ? 0xFF90A4AE : ROW_COLORS[r % ROW_COLORS.length]);
                c.drawRoundRect(rect, 2, 2, paint);
                paint.setColor(0x55FFFFFF);
                c.drawRect(l + 3, t + 2, l + BW - 3, t + 4, paint);
                if (hp > 1) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.5f);
                    paint.setColor(0xFF37474F);
                    c.drawRoundRect(rect, 2, 2, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
        }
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

        if (state == TITLE) {
            drawBricks(c);
            text(c, "BREAKOUT", W / 2, 210, 36, 0xFFFFD600, Paint.Align.CENTER);
            text(c, "Drag to move, lift to launch", W / 2, 245, 13, 0xFFFFFFFF, Paint.Align.CENTER);
            text(c, "Break all the bricks!", W / 2, 265, 13, 0xFFFFFFFF, Paint.Align.CENTER);
            if ((frame / 15) % 2 == 0) text(c, "Tap to play", W / 2, 305, 18, 0xFF69F0AE, Paint.Align.CENTER);
            text(c, "Best: " + best, W / 2, 335, 14, 0xFFB0BEC5, Paint.Align.CENTER);
            c.restore();
            return;
        }

        drawBricks(c);

        // falling power-ups
        for (Drop d : drops) {
            int col = d.type == 0 ? 0xFF43A047 : d.type == 1 ? 0xFF1E88E5 : 0xFFE53935;
            rect.set(d.x - 10, d.y - 6, d.x + 10, d.y + 6);
            paint.setColor(col);
            c.drawRoundRect(rect, 6, 6, paint);
            text(c, d.type == 0 ? "W" : d.type == 1 ? "S" : "+", d.x, d.y + 5, 12, 0xFFFFFFFF, Paint.Align.CENTER);
        }

        // paddle
        rect.set(px - pw / 2, PY, px + pw / 2, PY + PH);
        paint.setColor(wideT > 0 ? 0xFF69F0AE : 0xFFECEFF1);
        c.drawRoundRect(rect, 5, 5, paint);
        paint.setColor(0xFFE53935);
        c.drawRect(px - pw / 2 + 6, PY + 3, px + pw / 2 - 6, PY + 6, paint);

        // ball
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(bx, by, R, paint);
        if (stuck && state == PLAY && (frame / 10) % 2 == 0) {
            text(c, "Lift finger to launch", W / 2, 300, 13, 0xFF69F0AE, Paint.Align.CENTER);
        }

        // HUD
        paint.setColor(0xFF1B2250);
        c.drawRect(0, 0, W, 24, paint);
        text(c, "" + score, 6, 17, 15, 0xFFFFFFFF, Paint.Align.LEFT);
        text(c, "Lv " + (level + 1), W / 2, 17, 14, 0xFFFFD600, Paint.Align.CENTER);
        for (int i = 0; i < lives && i < 9; i++) {
            paint.setColor(0xFFECEFF1);
            c.drawCircle(W - 10 - i * 11, 12, 4, paint);
        }
        if (slowT > 0) text(c, "slow", 6, 38, 10, 0xFF64B5F6, Paint.Align.LEFT);
        if (wideT > 0) text(c, "wide", W - 6, 38, 10, 0xFF69F0AE, Paint.Align.RIGHT);

        if (state == CLEAR) {
            text(c, msg, W / 2, 200, 26, 0xFFFFD600, Paint.Align.CENTER);
        } else if (state == OVER) {
            text(c, "GAME OVER", W / 2, 190, 32, 0xFFFF5252, Paint.Align.CENTER);
            text(c, "Score: " + score, W / 2, 222, 18, 0xFFFFFFFF, Paint.Align.CENTER);
            text(c, "Best: " + best, W / 2, 245, 16, 0xFFB0BEC5, Paint.Align.CENTER);
            if (overT > 30 && (frame / 15) % 2 == 0) text(c, "Tap to continue", W / 2, 285, 16, 0xFF69F0AE, Paint.Align.CENTER);
        }
        c.restore();
    }
}
