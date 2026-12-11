package com.nolan.pacman;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

public class PacmanView extends View {
    // '#' wall, '=' ghost door, '.' dot, 'o' power pellet, 'P' Pacman start, ' ' empty path
    private static final String[] MAZE = {
        "###################",
        "#........#........#",
        "#o##.###.#.###.##o#",
        "#.................#",
        "#.##.#.#.#.#.#.##.#",
        "#....#...#...#....#",
        "####.###.#.###.####",
        "####.#.......#.####",
        "####.#.##=##.#.####",
        "    ...#   #...    ",
        "####.#.#####.#.####",
        "####.#.......#.####",
        "####.#.#####.#.####",
        "#........#........#",
        "#.##.###.#.###.##.#",
        "#o.#.....P.....#.o#",
        "##.#.#.#####.#.#.##",
        "#....#...#...#....#",
        "#.######.#.######.#",
        "#.................#",
        "###################",
    };
    private static final int COLS = 19, ROWS = 21;
    private static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3, NONE = -1;
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};
    private static final int READY = 0, RUNNING = 1, PAUSED = 2, DYING = 3, OVER = 4;
    private static final int[] GHOST_COLORS = {
        Color.rgb(255, 40, 40), Color.rgb(255, 150, 200), Color.rgb(60, 220, 230), Color.rgb(255, 160, 40)
    };
    private static final float[] CHASE = {0.8f, 0.6f, 0.45f, 0.3f};
    private static final float PAC_SPEED = 5.5f;

    private static class Ent {
        int x, y, dir;
        float p;          // progress 0..1 from (x,y) toward the next tile
        float px() { return x + (dir == NONE ? 0 : DX[dir] * p); }
        float py() { return y + (dir == NONE ? 0 : DY[dir] * p); }
    }

    private static class Ghost extends Ent {
        boolean inHouse;
        float releaseIn;
        boolean fright;
    }

    private final byte[][] dots = new byte[ROWS][COLS];
    private int dotsLeft;
    private final Ent pac = new Ent();
    private final Ghost[] ghosts = new Ghost[4];
    private int nGhosts;
    private int want = NONE;
    private int pacFacing = RIGHT;
    private float mouth;
    private float frightLeft;
    private int combo;
    private int score, best, lives, level;
    private final Sfx sfx;
    private boolean chompAlt;
    private int state = READY;
    private float stateTime;
    private boolean won;       // between levels: "READY" shows next level
    private int cell = 12, offX, offY;
    private long last;

    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final SharedPreferences prefs;
    private float downX, downY;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            long now = System.nanoTime();
            float dt = (now - last) / 1e9f;
            last = now;
            if (dt > 0.05f) dt = 0.05f;
            if (state == RUNNING || state == DYING) update(dt);
            invalidate();
            if (state == RUNNING || state == DYING) sendEmptyMessageDelayed(0, 30);
        }
    };

    public PacmanView(Context c) {
        super(c);
        sfx = new Sfx(c);
        prefs = c.getSharedPreferences("pacman", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        for (int i = 0; i < ghosts.length; i++) ghosts[i] = new Ghost();
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        int head = Math.max(24, h / 14);
        cell = Math.min(w / COLS, (h - head) / ROWS);
        offX = (w - cell * COLS) / 2;
        offY = head + (h - head - cell * ROWS) / 2;
        newGame();
    }

    // ---- setup ----

    private void newGame() {
        score = 0; lives = 3; level = 1;
        loadMaze();
        resetActors();
        state = READY;
    }

    private void loadMaze() {
        dotsLeft = 0;
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++) {
                char ch = MAZE[y].charAt(x);
                dots[y][x] = (byte) (ch == '.' ? 1 : ch == 'o' ? 2 : 0);
                if (dots[y][x] != 0) dotsLeft++;
            }
    }

    private void resetActors() {
        for (int y = 0; y < ROWS; y++) {
            int x = MAZE[y].indexOf('P');
            if (x >= 0) { pac.x = x; pac.y = y; }
        }
        pac.dir = NONE; pac.p = 0;
        want = NONE; pacFacing = LEFT;
        frightLeft = 0; combo = 0;
        nGhosts = Math.min(2 + level, 4);
        for (int i = 0; i < ghosts.length; i++) {
            Ghost g = ghosts[i];
            g.fright = false;
            g.p = 0;
            g.dir = LEFT;
            if (i == 0) { g.inHouse = false; g.x = 9; g.y = 7; g.releaseIn = 0; }
            else {
                g.inHouse = true;
                g.x = 8 + (i - 1) % 3; g.y = 9;      // i=1,2,3 -> cols 8,9,10
                g.releaseIn = 2f * i;
            }
        }
    }

    private void start() {
        if (state == OVER) newGame();
        if (state == READY && !won && lives == 3 && score == 0) sfx.play("start");
        state = RUNNING;
        last = System.nanoTime();
        handler.removeMessages(0);
        handler.sendEmptyMessage(0);
    }

    public void pause() {
        if (state == RUNNING) { state = PAUSED; handler.removeMessages(0); invalidate(); }
    }

    // ---- movement helpers ----

    private boolean open(int x, int y, int d) {
        int nx = (x + DX[d] + COLS) % COLS, ny = y + DY[d];
        if (ny < 0 || ny >= ROWS) return false;
        char ch = MAZE[ny].charAt(nx);
        return ch != '#' && ch != '=';
    }

    // ---- game logic ----

    private void update(float dt) {
        stateTime += dt;
        if (state == DYING) {
            if (stateTime > 1.4f) afterDeath();
            return;
        }
        if (frightLeft > 0) {
            frightLeft -= dt;
            if (frightLeft <= 0) { frightLeft = 0; for (int i = 0; i < ghosts.length; i++) ghosts[i].fright = false; }
        }
        movePac(dt);
        for (int i = 0; i < nGhosts; i++) moveGhost(ghosts[i], i, dt);
        checkCollisions();
    }

    private void movePac(float dt) {
        // reversing mid-tile is always allowed
        if (pac.dir != NONE && want == ((pac.dir + 2) & 3) && pac.p > 0) {
            pac.x = (pac.x + DX[pac.dir] + COLS) % COLS;
            pac.y += DY[pac.dir];
            pac.dir = want;
            pac.p = 1 - pac.p;
        }
        float move = PAC_SPEED * dt;
        while (move > 0) {
            if (pac.dir == NONE) {
                if (want != NONE && open(pac.x, pac.y, want)) pac.dir = want; else break;
            }
            pacFacing = pac.dir;
            float need = 1 - pac.p;
            if (move < need) { pac.p += move; break; }
            move -= need;
            pac.x = (pac.x + DX[pac.dir] + COLS) % COLS;
            pac.y += DY[pac.dir];
            pac.p = 0;
            eat();
            if (want != NONE && open(pac.x, pac.y, want)) pac.dir = want;
            else if (!open(pac.x, pac.y, pac.dir)) pac.dir = NONE;
        }
        if (pac.dir != NONE) mouth += dt * 9f;
    }

    private void eat() {
        byte d = dots[pac.y][pac.x];
        if (d == 0) return;
        dots[pac.y][pac.x] = 0;
        dotsLeft--;
        if (d == 1) { addScore(10); chompAlt = !chompAlt; sfx.play(chompAlt ? "chomp1" : "chomp2"); }
        else {
            addScore(50);
            sfx.play("power");
            frightLeft = Math.max(3f, 7f - level * 0.5f);
            combo = 0;
            for (int i = 0; i < ghosts.length; i++) if (!ghosts[i].inHouse) ghosts[i].fright = true;
        }
        if (dotsLeft == 0) levelDone();
    }

    public void release() { sfx.release(); }

    private void addScore(int n) {
        score += n;
        if (score > best) { best = score; prefs.edit().putInt("best", best).commit(); }
    }

    private void levelDone() {
        sfx.play("win");
        level++;
        loadMaze();
        resetActors();
        state = READY;
        won = true;
        handler.removeMessages(0);
    }

    private void moveGhost(Ghost g, int idx, float dt) {
        if (g.inHouse) {
            g.releaseIn -= dt;
            if (g.releaseIn <= 0) {
                g.inHouse = false;
                g.x = 9; g.y = 7; g.p = 0;
                g.dir = rnd.nextBoolean() ? LEFT : RIGHT;
                g.fright = frightLeft > 0;
            }
            return;
        }
        float speed = g.fright ? 2.8f : Math.min(5.2f, 3.9f + 0.3f * level);
        float move = speed * dt;
        while (move > 0) {
            float need = 1 - g.p;
            if (move < need) { g.p += move; break; }
            move -= need;
            g.x = (g.x + DX[g.dir] + COLS) % COLS;
            g.y += DY[g.dir];
            g.p = 0;
            g.dir = chooseDir(g, idx);
        }
    }

    private int chooseDir(Ghost g, int idx) {
        int back = (g.dir + 2) & 3;
        int[] opts = new int[4];
        int n = 0;
        for (int d = 0; d < 4; d++) if (d != back && open(g.x, g.y, d)) opts[n++] = d;
        if (n == 0) return back;
        if (n == 1) return opts[0];
        if (!g.fright && rnd.nextFloat() < CHASE[idx]) {
            int best = opts[0];
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                int d = opts[i];
                int dx = g.x + DX[d] - pac.x, dy = g.y + DY[d] - pac.y;
                int dist = dx * dx + dy * dy;
                if (dist < bestDist) { bestDist = dist; best = d; }
            }
            return best;
        }
        return opts[rnd.nextInt(n)];
    }

    private void checkCollisions() {
        float ax = pac.px(), ay = pac.py();
        for (int i = 0; i < nGhosts; i++) {
            Ghost g = ghosts[i];
            if (g.inHouse) continue;
            float dx = g.px() - ax, dy = g.py() - ay;
            if (dx * dx + dy * dy > 0.5f) continue;
            if (g.fright) {
                combo++;
                sfx.play("ghost");
                addScore(Math.min(1600, 100 << combo));
                g.fright = false;
                g.inHouse = true;
                g.x = 8 + i % 3; g.y = 9; g.p = 0;
                g.releaseIn = 2.5f;
            } else {
                state = DYING;
                sfx.play("die");
                stateTime = 0;
                return;
            }
        }
    }

    private void afterDeath() {
        lives--;
        if (lives <= 0) { state = OVER; handler.removeMessages(0); return; }
        resetActors();
        won = false;
        state = READY;
        handler.removeMessages(0);
    }

    // ---- input ----

    private void turn(int d) {
        want = d;
        if (state == READY || state == PAUSED) start();
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: turn(UP); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: turn(RIGHT); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: turn(DOWN); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: turn(LEFT); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_SEARCH:
                if (state == RUNNING) pause(); else if (state != DYING) start();
                return true;
        }
        return super.onKeyDown(k, e);
    }

    @Override
    public boolean onTrackballEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (Math.abs(x) > Math.abs(y)) { if (x > 0.3f) turn(RIGHT); else if (x < -0.3f) turn(LEFT); }
        else { if (y > 0.3f) turn(DOWN); else if (y < -0.3f) turn(UP); }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                float t = cell * 1.2f;
                if (Math.abs(dx) > t || Math.abs(dy) > t) {
                    if (Math.abs(dx) > Math.abs(dy)) turn(dx > 0 ? RIGHT : LEFT);
                    else turn(dy > 0 ? DOWN : UP);
                    downX = e.getX(); downY = e.getY();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (Math.abs(e.getX() - downX) < cell && Math.abs(e.getY() - downY) < cell
                        && (state == PAUSED || state == READY || state == OVER)) start();
                return true;
        }
        return true;
    }

    // ---- drawing ----

    private void drawPac(Canvas c, float cx, float cy, float r, int facing, float open) {
        paint.setColor(Color.rgb(255, 230, 0));
        paint.setStyle(Paint.Style.FILL);
        rect.set(cx - r, cy - r, cx + r, cy + r);
        float base = facing == RIGHT ? 0 : facing == DOWN ? 90 : facing == LEFT ? 180 : 270;
        c.drawArc(rect, base + open, 360 - 2 * open, true, paint);
    }

    private void drawGhost(Canvas c, Ghost g, int i) {
        float gx = offX + (g.px() + 0.5f) * cell, gy = offY + (g.py() + 0.5f) * cell;
        float r = cell * 0.48f;
        int col = GHOST_COLORS[i];
        if (g.fright) {
            boolean flash = frightLeft < 2f && ((int) (frightLeft * 5)) % 2 == 0;
            col = flash ? Color.WHITE : Color.rgb(40, 60, 230);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(col);
        c.drawCircle(gx, gy - r * 0.15f, r, paint);
        float bot = gy + r;
        c.drawRect(gx - r, gy - r * 0.15f, gx + r, bot, paint);
        // eyes
        int ed = g.dir == NONE ? LEFT : g.dir;
        float ex = DX[ed] * r * 0.15f, ey = DY[ed] * r * 0.15f;
        if (g.fright) {
            paint.setColor(Color.WHITE);
            c.drawCircle(gx - r * 0.35f, gy - r * 0.2f, r * 0.15f, paint);
            c.drawCircle(gx + r * 0.35f, gy - r * 0.2f, r * 0.15f, paint);
        } else {
            paint.setColor(Color.WHITE);
            c.drawCircle(gx - r * 0.35f, gy - r * 0.2f, r * 0.3f, paint);
            c.drawCircle(gx + r * 0.35f, gy - r * 0.2f, r * 0.3f, paint);
            paint.setColor(Color.rgb(20, 20, 160));
            c.drawCircle(gx - r * 0.35f + ex, gy - r * 0.2f + ey, r * 0.15f, paint);
            c.drawCircle(gx + r * 0.35f + ex, gy - r * 0.2f + ey, r * 0.15f, paint);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Color.BLACK);
        float half = cell / 2f;

        // maze walls
        paint.setStyle(Paint.Style.FILL);
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLS; x++) {
                char ch = MAZE[y].charAt(x);
                float l = offX + x * cell, t = offY + y * cell;
                if (ch == '#') {
                    paint.setColor(Color.rgb(30, 50, 200));
                    rect.set(l + 1, t + 1, l + cell - 1, t + cell - 1);
                    c.drawRoundRect(rect, 3, 3, paint);
                    paint.setColor(Color.BLACK);
                    c.drawRect(l + 3, t + 3, l + cell - 3, t + cell - 3, paint);
                } else if (ch == '=') {
                    paint.setColor(Color.rgb(255, 150, 200));
                    c.drawRect(l, t + half - 1, l + cell, t + half + 1, paint);
                }
            }
        }
        // dots
        paint.setColor(Color.rgb(255, 220, 180));
        boolean blink = ((int) (System.currentTimeMillis() / 250)) % 2 == 0;
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++) {
                byte d = dots[y][x];
                if (d == 1) c.drawCircle(offX + x * cell + half, offY + y * cell + half, Math.max(1.5f, cell * 0.12f), paint);
                else if (d == 2 && blink) c.drawCircle(offX + x * cell + half, offY + y * cell + half, cell * 0.33f, paint);
            }

        // Pacman
        float pxx = offX + (pac.px() + 0.5f) * cell, pyy = offY + (pac.py() + 0.5f) * cell;
        float r = cell * 0.48f;
        if (state == DYING) {
            float f = Math.min(1f, stateTime / 1.2f);
            drawPac(c, pxx, pyy, r, UP, 15 + 165 * f);
        } else {
            float open = state == RUNNING ? Math.abs((float) Math.sin(mouth)) * 38 : 25;
            drawPac(c, pxx, pyy, r, pacFacing, open);
        }

        // ghosts
        if (state != DYING)
            for (int i = 0; i < nGhosts; i++) drawGhost(c, ghosts[i], i);

        // header
        paint.setColor(Color.WHITE);
        paint.setTextSize(Math.max(14, cell * 1.2f));
        paint.setTextAlign(Paint.Align.LEFT);
        float ty = offY - cell * 0.6f;
        c.drawText("" + score, offX, ty, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText("Best " + best, offX + COLS * cell, ty, paint);
        for (int i = 0; i < lives - 1 && i < 6; i++)
            drawPac(c, offX + cell * 8f + i * cell * 1.2f, ty - cell * 0.4f, cell * 0.45f, RIGHT, 25);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(cell * 0.9f);
        paint.setColor(Color.rgb(150, 150, 150));
        c.drawText("L" + level, offX + cell * 5.5f, ty, paint);

        // overlays
        if (state == READY || state == PAUSED || state == OVER) {
            float cx = getWidth() / 2f, cy = offY + 12.5f * cell;
            paint.setColor(Color.argb(190, 0, 0, 0));
            c.drawRect(0, cy - cell * 3, getWidth(), cy + cell * 3, paint);
            paint.setColor(Color.rgb(255, 230, 0));
            paint.setTextSize(cell * 1.8f);
            String title = state == OVER ? "Game Over" : state == PAUSED ? "Paused"
                    : won ? "Level " + level + "!" : lives == 3 && score == 0 ? "PAC-MAN" : "Ready!";
            c.drawText(title, cx, cy - cell * 0.3f, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(cell * 1.0f);
            c.drawText(state == OVER ? "Tap to play again" : "Tap or use the D-pad", cx, cy + cell * 1.8f, paint);
        }
    }
}
