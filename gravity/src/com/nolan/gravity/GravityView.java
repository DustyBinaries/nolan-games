package com.nolan.gravity;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/**
 * Tilt maze: tilt the phone and the ball rolls that way. Avoid the holes, grab the stars, reach the green goal.
 * The world is a fixed 240x360 "screen" scaled to fit the device.
 */
public class GravityView extends View {
    private static final int TITLE = 0, READY = 1, PLAY = 2, WON = 3;
    private static final int FRAME_MS = 33;
    private static final float W = 240, H = 360;
    private static final int COLS = 12, ROWS = 16;
    private static final float T = 20, MY = 34, R = 7;
    private static final float MAX_TILT = 5f, ACCEL = 0.055f, FRICTION = 0.975f, MAX_SPEED = 5f, BOUNCE = 0.35f;
    private static final int SUB = 4;

    // # wall, . floor, o hole, * star, S start, G goal. Every level has exactly 3 stars.
    private static final String[][] LEVELS = {
        {
            "############",
            "#S.........#",
            "#..........#",
            "#...####...#",
            "#..*.......#",
            "#..........#",
            "#.#####....#",
            "#..........#",
            "#.......*..#",
            "#...####...#",
            "#..........#",
            "#.*........#",
            "#.....####.#",
            "#..........#",
            "#.........G#",
            "############"
        }, {
            "############",
            "#S.........#",
            "#..........#",
            "#....o.....#",
            "#..*.......#",
            "#.......o..#",
            "#..o.......#",
            "#.....*....#",
            "#.o......o.#",
            "#..........#",
            "#...o..*...#",
            "#..........#",
            "#.o.....o..#",
            "#..........#",
            "#.....o...G#",
            "############"
        }, {
            "############",
            "#S.....#...#",
            "#......#.*.#",
            "#..o...#...#",
            "#......#...#",
            "#####.##.o.#",
            "#..........#",
            "#.*..#####.#",
            "#....#.....#",
            "#.o..#.*.o.#",
            "#....#.....#",
            "#.####.###.#",
            "#..........#",
            "#.o.....o..#",
            "#.........G#",
            "############"
        }, {
            "############",
            "#S...#.....#",
            "#.##.#.###.#",
            "#.#..#...#.#",
            "#.#.####.#.#",
            "#.#......#.#",
            "#.######.#.#",
            "#.*....#.#.#",
            "#.####.#.#.#",
            "#......#...#",
            "######.###.#",
            "#....*.#...#",
            "#.######.###",
            "#.......o..#",
            "#.......*.G#",
            "############"
        }, {
            "############",
            "#S.o.....o.#",
            "#..o.....o.#",
            "#..o..*..o.#",
            "#..o.....o.#",
            "#.....o....#",
            "#ooo..ooo..#",
            "#.....*....#",
            "#.o.....o..#",
            "#.o..*..o..#",
            "#.o.....o..#",
            "#.o..o..o..#",
            "#....o.....#",
            "#.ooo..ooo.#",
            "#.........G#",
            "############"
        }, {
            "############",
            "#S.o...#...#",
            "#..o...#.*.#",
            "#..o.......#",
            "#.....##.o.#",
            "####.#.#...#",
            "#....#.#####",
            "#.o..#.....#",
            "#.*..#..o..#",
            "#....#.....#",
            "#.####.##..#",
            "#......#...#",
            "#.####.#.###",
            "#.#..#.o...#",
            "#.*..###..G#",
            "############"
        }
    };
    private static final int NL = LEVELS.length;

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE;
    private int level, frame, stateT, falls, stars;
    private final boolean[][] wall = new boolean[ROWS][COLS];
    private final float[] hx = new float[64], hy = new float[64];
    private int holes;
    private final float[] sx = new float[3], sy = new float[3];
    private final boolean[] got = new boolean[3];
    private float startX, startY, goalX, goalY;

    private float px, py, vx, vy;
    private int fallT, winT; // >0 while the ball is shrinking into a hole / the goal
    private float tx, ty;    // target of the shrink animation

    private float rawX, rawY, fx, fy;     // sensor, low-passed
    private float calX, calY, calSumX, calSumY;
    private int calN;
    private float keyX, keyY;             // d-pad "tilt"
    private float tiltX, tiltY;           // effective tilt, in m/s^2, for the HUD bubble
    private boolean paused;

    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            step();
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public GravityView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("gravity", Context.MODE_PRIVATE);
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
        keyX = keyY = 0;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, FRAME_MS);
        if (state == PLAY) startLevel(level); // re-hold the phone and recalibrate
    }

    /** Called from the sensor thread (the UI thread, in practice) with the raw accelerometer x/y. */
    public void setTilt(float x, float y) {
        rawX = x;
        rawY = y;
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        sw = nw; sh = nh;
        scale = Math.min(nw / W, nh / H);
        ox = (nw - W * scale) / 2f;
        oy = (nh - H * scale) / 2f;
    }

    // ------------------------------------------------------------------ game logic

    private int unlocked() { return Math.min(NL, prefs.getInt("unlocked", 1)); }
    private int bestStars(int l) { return prefs.getInt("stars" + l, 0); }

    private void startLevel(int l) {
        level = l;
        holes = 0;
        int s = 0;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                char ch = LEVELS[l].length > r ? LEVELS[l][r].charAt(c) : '#';
                wall[r][c] = ch == '#';
                float cx = c * T + T / 2, cy = MY + r * T + T / 2;
                if (ch == 'o') { hx[holes] = cx; hy[holes] = cy; holes++; }
                else if (ch == '*' && s < 3) { sx[s] = cx; sy[s] = cy; s++; }
                else if (ch == 'S') { startX = cx; startY = cy; }
                else if (ch == 'G') { goalX = cx; goalY = cy; }
            }
        }
        for (int i = 0; i < 3; i++) got[i] = false;
        stars = 0;
        falls = 0;
        respawn();
        calSumX = calSumY = 0;
        calN = 0;
        fx = rawX; fy = rawY;
        state = READY;
        stateT = 0;
    }

    private void respawn() {
        px = startX; py = startY;
        vx = vy = 0;
        fallT = winT = 0;
    }

    private void step() {
        frame++;
        stateT++;
        // smooth the sensor a little so the ball doesn't jitter
        fx += (rawX - fx) * 0.35f;
        fy += (rawY - fy) * 0.35f;

        if (state == READY) {
            // hold the phone the way you like: the average of the last second is "flat"
            if (stateT > 15) { calSumX += fx; calSumY += fy; calN++; }
            if (stateT >= 45) {
                calX = calSumX / calN;
                calY = calSumY / calN;
                state = PLAY;
                stateT = 0;
            }
            return;
        }
        if (state == WON) return;
        if (state != PLAY) return;

        tiltX = clamp(-(fx - calX), MAX_TILT) + keyX;
        tiltY = clamp(fy - calY, MAX_TILT) + keyY;
        tiltX = clamp(dead(tiltX), MAX_TILT);
        tiltY = clamp(dead(tiltY), MAX_TILT);

        if (fallT > 0) {
            fallT++;
            px += (tx - px) * 0.25f;
            py += (ty - py) * 0.25f;
            if (fallT > 18) { falls++; respawn(); }
            return;
        }
        if (winT > 0) {
            winT++;
            px += (tx - px) * 0.25f;
            py += (ty - py) * 0.25f;
            if (winT > 22) win();
            return;
        }

        for (int i = 0; i < SUB; i++) {
            vx += tiltX * ACCEL / SUB;
            vy += tiltY * ACCEL / SUB;
            px += vx / SUB;
            py += vy / SUB;
            collide();
            pullHoles();
        }
        float f = FRICTION;
        vx *= f; vy *= f;
        float sp = (float) Math.sqrt(vx * vx + vy * vy);
        if (sp > MAX_SPEED) { vx *= MAX_SPEED / sp; vy *= MAX_SPEED / sp; }

        for (int i = 0; i < holes; i++) {
            if (dist(px, py, hx[i], hy[i]) < 6) {
                fallT = 1; tx = hx[i]; ty = hy[i];
                return;
            }
        }
        for (int i = 0; i < 3; i++) {
            if (!got[i] && dist(px, py, sx[i], sy[i]) < 11) { got[i] = true; stars++; }
        }
        if (dist(px, py, goalX, goalY) < 7) { winT = 1; tx = goalX; ty = goalY; }
    }

    private void win() {
        state = WON;
        stateT = 0;
        SharedPreferences.Editor ed = prefs.edit();
        if (stars > bestStars(level)) ed.putInt("stars" + level, stars);
        if (level + 2 > prefs.getInt("unlocked", 1)) ed.putInt("unlocked", level + 2);
        ed.commit();
    }

    private static float clamp(float v, float m) { return v < -m ? -m : v > m ? m : v; }
    private static float dead(float v) {
        if (v > 0.4f) return v - 0.4f;
        if (v < -0.4f) return v + 0.4f;
        return 0;
    }
    private static float dist(float ax, float ay, float bx, float by) {
        float dx = ax - bx, dy = ay - by;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /** Circle-vs-tile collision against the 3x3 tiles around the ball. */
    private void collide() {
        int c0 = (int) (px / T), r0 = (int) ((py - MY) / T);
        for (int r = r0 - 1; r <= r0 + 1; r++) {
            for (int c = c0 - 1; c <= c0 + 1; c++) {
                boolean solid = r < 0 || c < 0 || r >= ROWS || c >= COLS || wall[r][c];
                if (!solid) continue;
                float l = c * T, t = MY + r * T;
                float nx = clamp2(px, l, l + T), ny = clamp2(py, t, t + T);
                float dx = px - nx, dy = py - ny;
                float d2 = dx * dx + dy * dy;
                if (d2 >= R * R) continue;
                if (d2 < 1e-6f) { // centre inside a tile (shouldn't happen): push out the short way
                    float[] gap = {px - l, l + T - px, py - t, t + T - py};
                    int k = 0;
                    for (int i = 1; i < 4; i++) if (gap[i] < gap[k]) k = i;
                    dx = k == 0 ? -1 : k == 1 ? 1 : 0;
                    dy = k == 2 ? -1 : k == 3 ? 1 : 0;
                    px += dx * (gap[k] + R); py += dy * (gap[k] + R);
                } else {
                    float d = (float) Math.sqrt(d2);
                    dx /= d; dy /= d;
                    px = nx + dx * R; py = ny + dy * R;
                }
                float vn = vx * dx + vy * dy;
                if (vn < 0) { vx -= (1 + BOUNCE) * vn * dx; vy -= (1 + BOUNCE) * vn * dy; }
            }
        }
    }

    private static float clamp2(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

    /** A gentle suction near holes so falling in feels natural. */
    private void pullHoles() {
        for (int i = 0; i < holes; i++) {
            float dx = hx[i] - px, dy = hy[i] - py;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < 13 && d > 0.01f) { vx += dx / d * 0.03f; vy += dy / d * 0.03f; }
        }
    }

    // ------------------------------------------------------------------ input

    private float wx(float x) { return (x - ox) / scale; }
    private float wy(float y) { return (y - oy) / scale; }

    private int levelButton(float x, float y) {
        for (int i = 0; i < NL; i++) {
            float l = 14 + (i % 3) * 76, t = 120 + (i / 3) * 86;
            if (x >= l && x <= l + 68 && y >= t && y <= t + 74) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = wx(e.getX()), y = wy(e.getY());
        if (state == TITLE) {
            int l = levelButton(x, y);
            if (l >= 0 && l < unlocked()) startLevel(l);
        } else if (state == WON) {
            if (stateT > 15) nextLevel();
        } else if (y < MY && x < 80) {
            state = TITLE;
        }
        return true;
    }

    private void nextLevel() {
        if (level + 1 < NL) startLevel(level + 1);
        else state = TITLE;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                if (state == TITLE) return super.onKeyDown(code, e);
                state = TITLE;
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (state != TITLE) startLevel(level);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: keyX = -3; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: keyX = 3; return true;
            case KeyEvent.KEYCODE_DPAD_UP: keyY = -3; return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: keyY = 3; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (state == WON && stateT > 15) nextLevel();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: keyX = 0; return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: keyY = 0; return true;
        }
        return super.onKeyUp(code, e);
    }

    // ------------------------------------------------------------------ drawing

    private void text(Canvas c, String s, float x, float y, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(size);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    private void circle(Canvas c, float x, float y, float r, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawCircle(x, y, r, paint);
    }

    private void star(Canvas c, float cx, float cy, float r, int color) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i & 1) == 0 ? r : r * 0.45f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawPath(path, paint);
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
        text(c, "Gravidade", W / 2, 62, 40, 0xFFFFFFFF);
        text(c, "Incline o celular e guie a bolinha!", W / 2, 88, 13, 0xFFB0BEC5);
        int open = unlocked();
        int[] cols = {0xFFE53935, 0xFFFB8C00, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFEC407A};
        for (int i = 0; i < NL; i++) {
            float l = 14 + (i % 3) * 76, t = 120 + (i / 3) * 86;
            boolean on = i < open;
            button(c, l, t, l + 68, t + 74, on ? cols[i % cols.length] : 0xFF2A3166);
            text(c, "" + (i + 1), l + 34, t + 44, 34, on ? 0xFFFFFFFF : 0xFF4A5390);
            int s = bestStars(i);
            for (int k = 0; k < 3; k++) {
                if (on) star(c, l + 16 + k * 18, t + 62, 7, k < s ? 0xFFFFEB3B : 0x55000000);
            }
        }
        text(c, "Toque numa fase para jogar", W / 2, 312, 13, 0xFF78909C);
        text(c, "Setas do teclado também movem", W / 2, 330, 11, 0xFF546E7A);
    }

    private void drawGame(Canvas c) {
        // floor
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                float l = col * T, t = MY + r * T;
                if (wall[r][col]) {
                    paint.setColor(0xFF3949AB);
                    c.drawRect(l, t, l + T, t + T, paint);
                    paint.setColor(0xFF5C6BC0);
                    c.drawRect(l, t, l + T, t + T - 4, paint);
                } else {
                    paint.setColor(((r + col) & 1) == 0 ? 0xFF1C2A5E : 0xFF1A2756);
                    c.drawRect(l, t, l + T, t + T, paint);
                }
            }
        }
        // holes
        for (int i = 0; i < holes; i++) {
            circle(c, hx[i], hy[i], 9, 0xFF0A0F2C);
            circle(c, hx[i], hy[i], 7.5f, 0xFF000000);
        }
        // goal
        float pulse = (float) Math.sin(frame * 0.2) * 1.2f;
        circle(c, goalX, goalY, 9 + pulse, 0xFF2E7D32);
        circle(c, goalX, goalY, 6.5f + pulse, 0xFF66BB6A);
        circle(c, goalX, goalY, 3, 0xFFC8E6C9);
        // stars
        for (int i = 0; i < 3; i++) {
            if (!got[i]) star(c, sx[i], sy[i] + (float) Math.sin(frame * 0.2 + i) * 1.5f, 8, 0xFFFFEB3B);
        }
        // ball
        float br = R;
        if (fallT > 0) br = R * Math.max(0.1f, 1 - fallT / 18f);
        if (winT > 0) br = R * Math.max(0.1f, 1 - winT / 22f);
        circle(c, px + 2, py + 3, br, 0x55000000);
        circle(c, px, py, br, 0xFFE53935);
        circle(c, px - br * 0.3f, py - br * 0.3f, br * 0.35f, 0xFFFFCDD2);

        drawHud(c);

        if (state == READY) {
            button(c, 20, 140, 220, 220, 0xDD000000);
            text(c, "Segure o celular", W / 2, 172, 20, 0xFFFFFFFF);
            text(c, "como quiser e fique parado", W / 2, 192, 13, 0xFFB0BEC5);
            rect.set(60, 202, 60 + 120 * Math.min(1f, stateT / 45f), 210);
            paint.setColor(0xFF66BB6A);
            c.drawRect(rect, paint);
        } else if (state == WON) {
            button(c, 20, 120, 220, 250, 0xEE000000);
            text(c, "Muito bem!", W / 2, 162, 28, 0xFFFFFFFF);
            for (int k = 0; k < 3; k++) star(c, 60 + k * 60, 200, 17, k < stars ? 0xFFFFEB3B : 0xFF37474F);
            text(c, falls == 0 ? "Sem cair em buracos!" : "Caiu " + falls + (falls == 1 ? " vez" : " vezes"),
                 W / 2, 236, 12, 0xFFB0BEC5);
            if (stateT > 15) text(c, level + 1 < NL ? "Toque para continuar" : "Toque para voltar", W / 2, 272, 14, 0xFFFFFFFF);
        }
    }

    private void drawHud(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF0A0F2C);
        c.drawRect(0, 0, W, MY, paint);
        text(c, "< Fase " + (level + 1), 40, 22, 14, 0xFFFFFFFF);
        // tilt bubble: shows where the ball is being pulled
        circle(c, W / 2, 17, 12, 0xFF1C2A5E);
        circle(c, W / 2 + tiltX * 1.8f, 17 + tiltY * 1.8f, 3.5f, 0xFF66BB6A);
        for (int i = 0; i < 3; i++) star(c, 176 + i * 17, 17, 7, got[i] ? 0xFFFFEB3B : 0xFF37474F);
    }
}
