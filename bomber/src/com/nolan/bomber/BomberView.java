package com.nolan.bomber;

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

import java.util.ArrayList;
import java.util.Random;

public class BomberView extends View {
    private static final int COLS = 11, ROWS = 13;
    private static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3, NONE = -1;
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};
    private static final int READY = 0, RUNNING = 1, PAUSED = 2, DYING = 3, OVER = 4, CLEAR = 5;
    private static final byte EMPTY = 0, WALL = 1, BLOCK = 2;
    private static final int I_BOMB = 1, I_FLAME = 2, I_SPEED = 3;
    private static final float FUSE = 2.4f, FIRE_TIME = 0.5f;

    private static class Ent {
        int x, y, dir = NONE;
        float p;   // progress 0..1 from (x,y) toward the next tile
        float px() { return x + (dir == NONE ? 0 : DX[dir] * p); }
        float py() { return y + (dir == NONE ? 0 : DY[dir] * p); }
        int tx() { return (dir != NONE && p >= 0.5f) ? x + DX[dir] : x; }
        int ty() { return (dir != NONE && p >= 0.5f) ? y + DY[dir] : y; }
    }

    private static class Enemy extends Ent {
        int type, last = NONE;
        float speed, dieT = -1, phase;
    }

    private static class Bomb {
        int x, y, range;
        float t = FUSE;
    }

    private final byte[][] g = new byte[ROWS][COLS];
    private final byte[][] item = new byte[ROWS][COLS];
    private final float[][] fire = new float[ROWS][COLS];
    private int doorX, doorY;
    private final ArrayList<Bomb> bombs = new ArrayList<Bomb>();
    private final ArrayList<Enemy> enemies = new ArrayList<Enemy>();
    private final Ent pl = new Ent();
    private int want = NONE, facing = DOWN;
    private boolean oneShot;
    private int maxBombs, range, speedLvl;
    private int score, best, lives, level;
    private int state = READY;
    private float stateTime, invul, clock, bombFlash;

    // layout
    private int cell = 18, offX, offY, head, W, H;

    private long last;
    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            long now = System.nanoTime();
            float dt = (now - last) / 1e9f;
            last = now;
            if (dt > 0.05f) dt = 0.05f;
            if (state == RUNNING || state == DYING || state == CLEAR) update(dt);
            invalidate();
            if (state == RUNNING || state == DYING || state == CLEAR) sendEmptyMessageDelayed(0, 30);
        }
    };

    public BomberView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("bomber", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w; H = h;
        head = Math.max(22, h / 14);
        cell = Math.max(8, Math.min(w / COLS, (h - head) / ROWS));
        offX = (w - cell * COLS) / 2;
        offY = head + (h - head - cell * ROWS) / 2;
        newGame();
    }

    // ---- setup ----

    private void newGame() {
        score = 0; lives = 3; level = 1;
        maxBombs = 1; range = 2; speedLvl = 0;
        buildLevel();
        state = READY;
        handler.removeMessages(0);
    }

    private void buildLevel() {
        ArrayList<int[]> blocks = new ArrayList<int[]>();
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++) {
                item[y][x] = 0;
                fire[y][x] = 0;
                if (x == 0 || y == 0 || x == COLS - 1 || y == ROWS - 1 || (x % 2 == 0 && y % 2 == 0)) {
                    g[y][x] = WALL;
                } else if ((x <= 2 && y == 1) || (x == 1 && y == 2)) {
                    g[y][x] = EMPTY;
                } else if (rnd.nextFloat() < 0.62f) {
                    g[y][x] = BLOCK;
                    blocks.add(new int[]{x, y});
                } else {
                    g[y][x] = EMPTY;
                }
            }
        int[] d = blocks.remove(rnd.nextInt(blocks.size()));
        doorX = d[0]; doorY = d[1];
        for (int[] b : blocks)
            if (rnd.nextFloat() < 0.22f) item[b[1]][b[0]] = (byte) (1 + rnd.nextInt(3));
        bombs.clear();
        enemies.clear();
        int n = Math.min(2 + level, 7);
        for (int i = 0; i < n; i++) {
            int x, y, tries = 0;
            do {
                x = 1 + rnd.nextInt(COLS - 2);
                y = 1 + rnd.nextInt(ROWS - 2);
                tries++;
            } while (tries < 300 && (g[y][x] == WALL || (x == doorX && y == doorY)
                    || x + y < 8 || enemyAt(x, y)));
            if (g[y][x] == WALL) continue;
            g[y][x] = EMPTY; item[y][x] = 0;
            int nd = rnd.nextInt(4);
            for (int k = 0; k < 4; k++) {
                int dd = (nd + k) % 4, nx = x + DX[dd], ny = y + DY[dd];
                if (g[ny][nx] != WALL && !(nx == doorX && ny == doorY)) { g[ny][nx] = EMPTY; item[ny][nx] = 0; break; }
            }
            Enemy e = new Enemy();
            e.x = x; e.y = y;
            e.type = (level >= 2 && i % 2 == 1) ? 1 : 0;
            e.speed = e.type == 0 ? Math.min(2.6f, 1.5f + 0.12f * level) : Math.min(3.0f, 2.0f + 0.1f * level);
            e.phase = rnd.nextFloat() * 6f;
            enemies.add(e);
        }
        resetPlayer();
    }

    private void resetPlayer() {
        pl.x = 1; pl.y = 1; pl.dir = NONE; pl.p = 0;
        facing = DOWN;
        invul = 2f;
    }

    private boolean enemyAt(int x, int y) {
        for (Enemy e : enemies) if (e.x == x && e.y == y) return true;
        return false;
    }

    private Bomb bombAt(int x, int y) {
        for (Bomb b : bombs) if (b.x == x && b.y == y) return b;
        return null;
    }

    private boolean open(int x, int y) {
        return x >= 0 && y >= 0 && x < COLS && y < ROWS && g[y][x] == EMPTY && bombAt(x, y) == null;
    }

    // ---- state ----

    private void start() {
        if (state == OVER) newGame();
        if (state == READY || state == PAUSED) {
            state = RUNNING;
            last = System.nanoTime();
            handler.removeMessages(0);
            handler.sendEmptyMessage(0);
        }
        invalidate();
    }

    public void pause() {
        if (state == RUNNING) state = PAUSED;
        want = NONE;
        handler.removeMessages(0);
        invalidate();
    }

    private void die() {
        if (state != RUNNING || invul > 0) return;
        state = DYING;
        stateTime = 0;
    }

    private void loseLife() {
        lives--;
        if (lives <= 0) {
            state = OVER;
            if (score > best) { best = score; prefs.edit().putInt("best", best).commit(); }
            handler.removeMessages(0);
            return;
        }
        bombs.clear();
        for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++) fire[y][x] = 0;
        resetPlayer();
        state = RUNNING;
    }

    private void nextLevel() {
        level++;
        buildLevel();
        state = RUNNING;
    }

    // ---- update ----

    private void update(float dt) {
        clock += dt;
        if (bombFlash > 0) bombFlash -= dt;
        if (state == DYING) {
            stateTime += dt;
            decayFire(dt);
            if (stateTime > 1.4f) loseLife();
            return;
        }
        if (state == CLEAR) {
            stateTime += dt;
            if (stateTime > 2f) nextLevel();
            return;
        }
        if (invul > 0) invul -= dt;
        movePlayer(dt);
        for (Bomb b : bombs) b.t -= dt;
        Bomb due;
        while ((due = dueBomb()) != null) explode(due);
        decayFire(dt);
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            if (e.dieT >= 0) {
                e.dieT += dt;
                if (e.dieT > 0.5f) enemies.remove(i);
                continue;
            }
            moveEnemy(e, dt);
            if (fire[e.ty()][e.tx()] > 0) {
                e.dieT = 0;
                score += 100;
                continue;
            }
            float dx = pl.px() - e.px(), dy = pl.py() - e.py();
            if (dx * dx + dy * dy < 0.36f) die();
        }
        if (state != RUNNING) return;
        if (fire[pl.ty()][pl.tx()] > 0) die();
        if (state != RUNNING) return;
        if (pl.dir == NONE && pl.x == doorX && pl.y == doorY && g[doorY][doorX] == EMPTY && aliveEnemies() == 0) {
            score += 500;
            state = CLEAR;
            stateTime = 0;
            want = NONE;
        }
    }

    private int aliveEnemies() {
        int n = 0;
        for (Enemy e : enemies) if (e.dieT < 0) n++;
        return n;
    }

    private void decayFire(float dt) {
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++)
                if (fire[y][x] > 0) fire[y][x] -= dt;
    }

    private Bomb dueBomb() {
        for (Bomb b : bombs) if (b.t <= 0) return b;
        return null;
    }

    private void explode(Bomb b) {
        bombs.remove(b);
        fire[b.y][b.x] = FIRE_TIME;
        for (int d = 0; d < 4; d++) {
            for (int i = 1; i <= b.range; i++) {
                int x = b.x + DX[d] * i, y = b.y + DY[d] * i;
                if (g[y][x] == WALL) break;
                fire[y][x] = FIRE_TIME;
                if (g[y][x] == BLOCK) {
                    g[y][x] = EMPTY;
                    score += 10;
                    break;
                }
                Bomb o = bombAt(x, y);
                if (o != null) o.t = 0;
            }
        }
    }

    private void movePlayer(float dt) {
        float move = (3.6f + 0.5f * speedLvl) * dt;
        // turning around mid-tile is always allowed
        if (pl.dir != NONE && want == (pl.dir + 2) % 4) {
            pl.x += DX[pl.dir]; pl.y += DY[pl.dir];
            pl.p = 1 - pl.p;
            pl.dir = want;
            facing = want;
        }
        int guard = 0;
        while (move > 0 && guard++ < 4) {
            if (pl.dir == NONE) {
                if (want == NONE) break;
                facing = want;
                if (!open(pl.x + DX[want], pl.y + DY[want])) { if (oneShot) { want = NONE; oneShot = false; } break; }
                pl.dir = want; pl.p = 0;
                if (oneShot) { want = NONE; oneShot = false; }
            }
            float step = Math.min(move, 1 - pl.p);
            pl.p += step;
            move -= step;
            if (pl.p >= 1f) {
                pl.x += DX[pl.dir]; pl.y += DY[pl.dir];
                pl.p = 0; pl.dir = NONE;
                pickUp();
            }
        }
    }

    private void pickUp() {
        byte it = item[pl.y][pl.x];
        if (it == 0 || g[pl.y][pl.x] != EMPTY) return;
        item[pl.y][pl.x] = 0;
        score += 50;
        if (it == I_BOMB) maxBombs = Math.min(5, maxBombs + 1);
        else if (it == I_FLAME) range = Math.min(7, range + 1);
        else speedLvl = Math.min(3, speedLvl + 1);
    }

    private void placeBomb() {
        if (state != RUNNING) return;
        bombFlash = 0.15f;
        if (bombs.size() >= maxBombs) return;
        int x = pl.tx(), y = pl.ty();
        if (bombAt(x, y) != null) return;
        Bomb b = new Bomb();
        b.x = x; b.y = y; b.range = range;
        bombs.add(b);
    }

    private void moveEnemy(Enemy e, float dt) {
        float move = e.speed * dt;
        int guard = 0;
        while (move > 0 && guard++ < 4) {
            if (e.dir == NONE) {
                pickEnemyDir(e);
                if (e.dir == NONE) break;
            }
            float step = Math.min(move, 1 - e.p);
            e.p += step;
            move -= step;
            if (e.p >= 1f) {
                e.x += DX[e.dir]; e.y += DY[e.dir];
                e.last = e.dir;
                e.p = 0; e.dir = NONE;
            }
        }
    }

    private void pickEnemyDir(Enemy e) {
        int[] cand = new int[4];
        int n = 0;
        for (int d = 0; d < 4; d++) {
            int nx = e.x + DX[d], ny = e.y + DY[d];
            if (open(nx, ny) && fire[ny][nx] <= 0) cand[n++] = d;
        }
        if (n == 0) return;
        if (e.type == 1 && rnd.nextFloat() < 0.6f) {
            int bestD = cand[0], bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                int d = cand[i];
                int dist = Math.abs(e.x + DX[d] - pl.tx()) + Math.abs(e.y + DY[d] - pl.ty());
                if (dist < bestDist) { bestDist = dist; bestD = d; }
            }
            e.dir = bestD;
            return;
        }
        if (e.last != NONE && rnd.nextFloat() < 0.65f) {
            for (int i = 0; i < n; i++) if (cand[i] == e.last) { e.dir = e.last; return; }
        }
        int back = e.last == NONE ? NONE : (e.last + 2) % 4;
        int pick;
        int tries = 0;
        do { pick = cand[rnd.nextInt(n)]; tries++; } while (n > 1 && pick == back && tries < 8);
        e.dir = pick;
    }

    // ---- input ----

    private void press(int d) {
        want = d;
        oneShot = false;
        if (state == READY || state == PAUSED || state == OVER) start();
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: press(UP); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: press(RIGHT); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: press(DOWN); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: press(LEFT); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_CALL:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                if (state == RUNNING) { if (e.getRepeatCount() == 0) placeBomb(); } else start();
                return true;
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_MENU:
                if (state == RUNNING) pause(); else start();
                return true;
        }
        return super.onKeyDown(k, e);
    }

    @Override
    public boolean onKeyUp(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_CALL) return true;
        int d = k == KeyEvent.KEYCODE_DPAD_UP ? UP : k == KeyEvent.KEYCODE_DPAD_RIGHT ? RIGHT
                : k == KeyEvent.KEYCODE_DPAD_DOWN ? DOWN : k == KeyEvent.KEYCODE_DPAD_LEFT ? LEFT : NONE;
        if (d != NONE) { if (want == d) want = NONE; return true; }
        return super.onKeyUp(k, e);
    }

    @Override
    public boolean onTrackballEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int d = NONE;
        if (Math.abs(x) > Math.abs(y)) { if (x > 0.3f) d = RIGHT; else if (x < -0.3f) d = LEFT; }
        else { if (y > 0.3f) d = DOWN; else if (y < -0.3f) d = UP; }
        if (d != NONE) { press(d); oneShot = true; }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        if (state == RUNNING) placeBomb(); else start();
        return true;
    }

    // ---- drawing ----

    private float cx(float tx) { return offX + (tx + 0.5f) * cell; }
    private float cy(float ty) { return offY + (ty + 0.5f) * cell; }

    @Override
    protected void onDraw(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(24, 26, 44));
        c.drawRect(0, 0, W, H, paint);
        drawField(c);
        drawHud(c);
        drawOverlay(c);
    }

    private void drawField(Canvas c) {
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++) {
                float l = offX + x * cell, t = offY + y * cell;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(((x + y) & 1) == 0 ? Color.rgb(64, 160, 64) : Color.rgb(74, 174, 72));
                c.drawRect(l, t, l + cell, t + cell, paint);
                if (g[y][x] == EMPTY && y > 0 && g[y - 1][x] != EMPTY) {
                    paint.setColor(Color.argb(60, 0, 0, 0));
                    c.drawRect(l, t, l + cell, t + cell * 0.28f, paint);
                }
                if (g[y][x] == EMPTY) {
                    if (x == doorX && y == doorY) drawDoor(c, l, t);
                    else if (item[y][x] != 0) drawItem(c, item[y][x], l, t);
                }
            }
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++) {
                float l = offX + x * cell, t = offY + y * cell;
                if (g[y][x] == WALL) drawWall(c, l, t);
                else if (g[y][x] == BLOCK) drawBlock(c, l, t);
            }
        for (Bomb b : bombs) drawBomb(c, b);
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++)
                if (fire[y][x] > 0) drawFire(c, x, y, fire[y][x] / FIRE_TIME);
        for (Enemy e : enemies) drawEnemy(c, e);
        if (state != OVER) drawPlayer(c);
    }

    private void drawWall(Canvas c, float l, float t) {
        paint.setColor(Color.rgb(120, 124, 140));
        c.drawRect(l, t, l + cell, t + cell, paint);
        paint.setColor(Color.rgb(176, 180, 196));
        c.drawRect(l, t, l + cell, t + cell * 0.14f, paint);
        c.drawRect(l, t, l + cell * 0.14f, t + cell, paint);
        paint.setColor(Color.rgb(80, 84, 100));
        c.drawRect(l, t + cell * 0.86f, l + cell, t + cell, paint);
        c.drawRect(l + cell * 0.86f, t, l + cell, t + cell, paint);
        paint.setColor(Color.rgb(140, 144, 160));
        c.drawRect(l + cell * 0.3f, t + cell * 0.3f, l + cell * 0.7f, t + cell * 0.7f, paint);
    }

    private void drawBlock(Canvas c, float l, float t) {
        paint.setColor(Color.rgb(196, 112, 60));
        c.drawRect(l, t, l + cell, t + cell, paint);
        paint.setColor(Color.rgb(226, 150, 90));
        c.drawRect(l, t, l + cell, t + cell * 0.1f, paint);
        paint.setColor(Color.rgb(130, 70, 34));
        float m = cell / 2f;
        c.drawRect(l, t + m - 0.5f, l + cell, t + m + 0.5f, paint);
        c.drawRect(l + m / 2, t, l + m / 2 + 1, t + m, paint);
        c.drawRect(l + m * 1.5f, t + m, l + m * 1.5f + 1, t + cell, paint);
        c.drawRect(l, t + cell - 1, l + cell, t + cell, paint);
        c.drawRect(l + cell - 1, t, l + cell, t + cell, paint);
    }

    private void drawDoor(Canvas c, float l, float t) {
        boolean ready = aliveEnemies() == 0;
        paint.setColor(ready ? Color.rgb(255, 235, 59) : Color.rgb(120, 60, 60));
        c.drawRect(l + cell * 0.1f, t + cell * 0.06f, l + cell * 0.9f, t + cell, paint);
        paint.setColor(ready ? Color.rgb(30, 30, 90) : Color.rgb(40, 20, 20));
        c.drawRect(l + cell * 0.22f, t + cell * 0.2f, l + cell * 0.78f, t + cell, paint);
        if (ready) {
            paint.setColor(Color.argb(120 + (int) (100 * Math.sin(clock * 6)), 255, 255, 255));
            c.drawCircle(l + cell / 2f, t + cell * 0.6f, cell * 0.16f, paint);
        }
    }

    private void drawItem(Canvas c, int type, float l, float t) {
        float cxx = l + cell / 2f, cyy = t + cell / 2f, r = cell * 0.4f;
        float bob = (float) Math.sin(clock * 5) * cell * 0.04f;
        cyy += bob;
        paint.setColor(type == I_BOMB ? Color.rgb(40, 90, 210) : type == I_FLAME ? Color.rgb(210, 50, 40) : Color.rgb(230, 170, 20));
        rect.set(cxx - r, cyy - r, cxx + r, cyy + r);
        c.drawRoundRect(rect, r * 0.4f, r * 0.4f, paint);
        paint.setColor(Color.WHITE);
        if (type == I_BOMB) {
            paint.setColor(Color.rgb(20, 20, 20));
            c.drawCircle(cxx, cyy + r * 0.1f, r * 0.55f, paint);
            paint.setColor(Color.WHITE);
            c.drawRect(cxx + r * 0.2f, cyy - r * 0.75f, cxx + r * 0.55f, cyy - r * 0.4f, paint);
        } else if (type == I_FLAME) {
            paint.setColor(Color.rgb(255, 220, 60));
            path.reset();
            path.moveTo(cxx, cyy - r * 0.75f);
            path.lineTo(cxx + r * 0.55f, cyy + r * 0.2f);
            path.lineTo(cxx + r * 0.3f, cyy + r * 0.7f);
            path.lineTo(cxx - r * 0.3f, cyy + r * 0.7f);
            path.lineTo(cxx - r * 0.55f, cyy + r * 0.2f);
            path.close();
            c.drawPath(path, paint);
        } else {
            path.reset();
            path.moveTo(cxx + r * 0.15f, cyy - r * 0.8f);
            path.lineTo(cxx - r * 0.5f, cyy + r * 0.1f);
            path.lineTo(cxx - r * 0.05f, cyy + r * 0.1f);
            path.lineTo(cxx - r * 0.2f, cyy + r * 0.8f);
            path.lineTo(cxx + r * 0.5f, cyy - r * 0.15f);
            path.lineTo(cxx + r * 0.05f, cyy - r * 0.15f);
            path.close();
            c.drawPath(path, paint);
        }
    }

    private void drawBomb(Canvas c, Bomb b) {
        float cxx = cx(b.x), cyy = cy(b.y);
        float pulse = 1f + 0.1f * (float) Math.sin((FUSE - b.t) * (8 + 12 * (FUSE - b.t) / FUSE));
        float r = cell * 0.4f * pulse;
        paint.setColor(Color.argb(70, 0, 0, 0));
        c.drawOval(new RectF(cxx - r, cyy + r * 0.6f, cxx + r, cyy + r * 1.2f), paint);
        paint.setColor(Color.rgb(24, 24, 30));
        c.drawCircle(cxx, cyy + cell * 0.04f, r, paint);
        paint.setColor(Color.argb(150, 255, 255, 255));
        c.drawCircle(cxx - r * 0.35f, cyy - r * 0.3f, r * 0.22f, paint);
        paint.setColor(Color.rgb(150, 110, 70));
        paint.setStrokeWidth(Math.max(1.5f, cell * 0.08f));
        c.drawLine(cxx + r * 0.3f, cyy - r * 0.8f, cxx + r * 0.7f, cyy - r * 1.2f, paint);
        boolean on = ((int) (b.t * 10)) % 2 == 0;
        paint.setColor(on ? Color.rgb(255, 230, 60) : Color.rgb(255, 90, 30));
        c.drawCircle(cxx + r * 0.75f, cyy - r * 1.25f, Math.max(1.5f, cell * 0.1f), paint);
    }

    private void drawFire(Canvas c, int x, int y, float k) {
        float l = offX + x * cell, t = offY + y * cell;
        float m = cell * (0.04f + 0.1f * (1 - k));
        paint.setColor(Color.rgb(255, 120, 20));
        rect.set(l + m, t + m, l + cell - m, t + cell - m);
        c.drawRoundRect(rect, cell * 0.3f, cell * 0.3f, paint);
        paint.setColor(Color.rgb(255, 210, 50));
        rect.set(l + cell * 0.22f, t + cell * 0.22f, l + cell * 0.78f, t + cell * 0.78f);
        c.drawRoundRect(rect, cell * 0.2f, cell * 0.2f, paint);
        paint.setColor(Color.rgb(255, 255, 220));
        c.drawCircle(l + cell / 2f, t + cell / 2f, cell * 0.14f, paint);
    }

    private void drawEnemy(Canvas c, Enemy e) {
        float cxx = cx(e.px()), cyy = cy(e.py());
        float bob = (float) Math.sin(clock * 6 + e.phase) * cell * 0.05f;
        float s = 1f;
        if (e.dieT >= 0) s = Math.max(0.05f, 1 - e.dieT * 2f);
        float r = cell * 0.42f * s;
        cyy += bob;
        paint.setColor(Color.argb(60, 0, 0, 0));
        c.drawOval(new RectF(cxx - r * 0.8f, cyy + r * 0.7f, cxx + r * 0.8f, cyy + r * 1.1f), paint);
        paint.setColor(e.type == 0 ? Color.rgb(255, 120, 170) : Color.rgb(160, 90, 220));
        c.drawCircle(cxx, cyy, r, paint);
        // wavy feet
        for (int i = -1; i <= 1; i++) c.drawCircle(cxx + i * r * 0.6f, cyy + r * 0.8f, r * 0.28f, paint);
        paint.setColor(Color.argb(110, 255, 255, 255));
        c.drawCircle(cxx - r * 0.45f, cyy - r * 0.5f, r * 0.2f, paint);
        int ed = e.dir == NONE ? (e.last == NONE ? DOWN : e.last) : e.dir;
        float ex = DX[ed] * r * 0.12f, ey = DY[ed] * r * 0.12f;
        for (int i = -1; i <= 1; i += 2) {
            paint.setColor(Color.WHITE);
            c.drawCircle(cxx + i * r * 0.38f, cyy - r * 0.1f, r * 0.3f, paint);
            paint.setColor(Color.BLACK);
            c.drawCircle(cxx + i * r * 0.38f + ex, cyy - r * 0.1f + ey, r * 0.15f, paint);
        }
        if (e.type == 1) {
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(Math.max(1.5f, cell * 0.07f));
            c.drawLine(cxx - r * 0.75f, cyy - r * 0.55f, cxx - r * 0.1f, cyy - r * 0.35f, paint);
            c.drawLine(cxx + r * 0.75f, cyy - r * 0.55f, cxx + r * 0.1f, cyy - r * 0.35f, paint);
        }
    }

    private void drawPlayer(Canvas c) {
        if (state == RUNNING && invul > 0 && ((int) (clock * 12)) % 2 == 0) return;
        float cxx = cx(pl.px()), cyy = cy(pl.py());
        float s = 1f;
        c.save();
        if (state == DYING) {
            s = Math.max(0.05f, 1 - stateTime / 1.2f);
            c.rotate(stateTime * 540, cxx, cyy);
        }
        float r = cell * 0.4f * s;
        paint.setColor(Color.argb(60, 0, 0, 0));
        c.drawOval(new RectF(cxx - r, cyy + r * 0.8f, cxx + r, cyy + r * 1.3f), paint);
        // feet
        paint.setColor(Color.rgb(40, 80, 200));
        float fo = (pl.dir != NONE) ? (float) Math.sin(clock * 20) * r * 0.2f : 0;
        c.drawOval(new RectF(cxx - r * 0.8f, cyy + r * 0.5f + fo, cxx - r * 0.1f, cyy + r * 1.15f + fo), paint);
        c.drawOval(new RectF(cxx + r * 0.1f, cyy + r * 0.5f - fo, cxx + r * 0.8f, cyy + r * 1.15f - fo), paint);
        // head
        paint.setColor(Color.WHITE);
        c.drawCircle(cxx, cyy - r * 0.05f, r, paint);
        paint.setColor(Color.rgb(255, 214, 180));
        rect.set(cxx - r * 0.68f, cyy - r * 0.5f, cxx + r * 0.68f, cyy + r * 0.45f);
        c.drawRoundRect(rect, r * 0.4f, r * 0.4f, paint);
        float ex = DX[facing] * r * 0.15f, ey = DY[facing] * r * 0.1f;
        paint.setColor(Color.BLACK);
        c.drawOval(new RectF(cxx - r * 0.4f + ex, cyy - r * 0.3f + ey, cxx - r * 0.15f + ex, cyy + r * 0.12f + ey), paint);
        c.drawOval(new RectF(cxx + r * 0.15f + ex, cyy - r * 0.3f + ey, cxx + r * 0.4f + ex, cyy + r * 0.12f + ey), paint);
        // antenna
        paint.setColor(Color.rgb(230, 80, 140));
        c.drawCircle(cxx, cyy - r * 1.25f, r * 0.24f, paint);
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(Math.max(1.5f, r * 0.12f));
        c.drawLine(cxx, cyy - r * 1.0f, cxx, cyy - r * 1.15f, paint);
        c.restore();
    }

    private void drawHud(Canvas c) {
        paint.setTextSize(head * 0.62f);
        paint.setFakeBoldText(true);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("PTS " + score, 6, head * 0.72f, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText("FASE " + level, W / 2f, head * 0.72f, paint);
        // lives as little heads
        for (int i = 0; i < lives; i++) {
            float x = W - 10 - i * head * 0.75f, y = head * 0.5f, r = head * 0.28f;
            paint.setColor(Color.WHITE);
            c.drawCircle(x, y, r, paint);
            paint.setColor(Color.rgb(255, 214, 180));
            c.drawRect(x - r * 0.6f, y - r * 0.4f, x + r * 0.6f, y + r * 0.4f, paint);
        }
        paint.setFakeBoldText(false);
    }

    private void drawOverlay(Canvas c) {
        String t1 = null, t2 = null;
        if (state == READY) { t1 = "BOMBER"; t2 = "Aperte OK para jogar"; }
        else if (state == PAUSED) { t1 = "PAUSADO"; t2 = "Aperte OK para continuar"; }
        else if (state == OVER) { t1 = "FIM DE JOGO"; t2 = "PTS " + score + "  Recorde " + best; }
        else if (state == CLEAR) { t1 = "FASE COMPLETA!"; t2 = "+500"; }
        if (t1 == null) return;
        float gw = cell * COLS, gh = cell * ROWS;
        paint.setColor(Color.argb(170, 0, 0, 0));
        c.drawRect(offX, offY + gh * 0.32f, offX + gw, offY + gh * 0.68f, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setColor(Color.rgb(255, 214, 80));
        paint.setTextSize(cell * 1.3f);
        c.drawText(t1, offX + gw / 2, offY + gh * 0.5f, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(cell * 0.7f);
        c.drawText(t2, offX + gw / 2, offY + gh * 0.6f, paint);
        if (state == READY) {
            paint.setTextSize(cell * 0.55f);
            paint.setColor(Color.rgb(200, 200, 220));
            c.drawText("Setas: andar   OK: bomba", offX + gw / 2, offY + gh * 0.66f, paint);
        }
        paint.setFakeBoldText(false);
    }
}
