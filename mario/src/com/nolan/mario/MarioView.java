package com.nolan.mario;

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

import java.util.ArrayList;

/**
 * Super Nolan: a side-scrolling platformer. The world is 240 px tall (15 tiles of 16 px) and is scaled to the screen
 * height. Single-touch controls: the screen is split in 3 columns x 2 rows. Bottom row = walk left / stop / walk right,
 * top row = jump (while walking left / straight / right).
 */
public class MarioView extends View {
    private static final int TITLE = 0, PLAY = 1, CLEAR = 2, OVER = 3, WIN = 4;
    private static final int FRAME_MS = 33;
    private static final int T = 16, ROWS = 15;
    private static final float H = 240;
    private static final float GRAV = 0.5f, JUMP = 8.4f, MAXFALL = 9f, RUN = 2.8f;
    private static final int LIVES = 5;

    private static final int[] SKY = {0xFF6EC6FF, 0xFF9AD8FF, 0xFFFF9E80, 0xFF1A237E};
    private static final int[] HILL = {0xFF7CCB6A, 0xFF5FB860, 0xFFB5651D, 0xFF283593};
    private static final int[] GTOP = {0xFF4CAF50, 0xFF66BB6A, 0xFFFFB74D, 0xFF5C6BC0};

    private static class Body {
        float x, y, w, h, vx, vy;
        boolean onGround, hitX;
    }

    private static class Enemy extends Body {
        int type, state, timer;
        boolean active;
    }

    private static class Item extends Body {
        boolean alive = true;
    }

    private static class Part {
        float x, y, vx, vy;
        int life, type, val;
    }

    private char[][] map;
    private int cols;
    private final ArrayList<Enemy> enemies = new ArrayList<Enemy>();
    private final ArrayList<Item> items = new ArrayList<Item>();
    private final ArrayList<Part> parts = new ArrayList<Part>();
    private final ArrayList<Integer> checkpoints = new ArrayList<Integer>();

    private final Body pl = new Body();
    private boolean big, facingRight = true;
    private int invuln, coyote, deadT, introT, clearT, landedT, bumpC, bumpR, bumpT, lastBumpRow, walkT;
    private float spawnX, spawnY, camX;

    private int sw = 320, sh = 240;
    private float scale = 1, vw = 320;

    private int state = TITLE, stateT;
    private int score, best, lives, coins, level, savedLevel, frame;
    private boolean paused;

    private boolean touching, touchTop;
    private int touchDir, keyDir;
    private boolean keyJump;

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

    public MarioView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("mario", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        savedLevel = Math.min(prefs.getInt("level", 0), Levels.DATA.length - 1);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        setFocusable(true);
        setFocusableInTouchMode(true);
        loadLevel(savedLevel);
    }

    public void pause() {
        paused = true;
        handler.removeMessages(0);
        touching = false;
    }

    public void resume() {
        paused = false;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, FRAME_MS);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        sw = nw; sh = nh;
        scale = nh / H;
        vw = nw / scale;
    }

    // ------------------------------------------------------------------ level setup

    private void loadLevel(int lv) {
        level = lv;
        String[] rows = Levels.DATA[lv];
        cols = rows[0].length();
        map = new char[ROWS][cols];
        enemies.clear(); items.clear(); parts.clear(); checkpoints.clear();
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < cols; c++) {
                char ch = rows[r].charAt(c);
                if (ch == 'g' || ch == 'x') {
                    Enemy e = new Enemy();
                    e.type = ch == 'g' ? 0 : 1;
                    e.w = 12; e.h = 12;
                    e.x = c * T + 2; e.y = r * T + 4;
                    e.vx = e.type == 0 ? -0.7f : -0.55f;
                    enemies.add(e);
                    ch = '.';
                } else if (ch == '@') {
                    spawnX = c * T + 2;
                    ch = '.';
                } else if (ch == 'C') {
                    if (!checkpoints.contains(c)) checkpoints.add(c);
                    ch = '.';
                }
                map[r][c] = ch;
            }
        }
        big = false;
        spawnY = 13 * T;
        placePlayer();
        camX = 0;
        updateCamera();
        introT = 45;
        bumpT = 0;
    }

    private void placePlayer() {
        big = false;
        pl.w = 12; pl.h = 14;
        pl.x = spawnX; pl.y = spawnY - pl.h - 0.01f;
        pl.vx = 0; pl.vy = 0;
        facingRight = true;
        invuln = 90;
        deadT = 0;
    }

    private void startGame() {
        score = 0; coins = 0; lives = LIVES;
        loadLevel(savedLevel);
        setState(PLAY);
    }

    private void setState(int s) {
        state = s;
        stateT = 0;
    }

    private void saveBest() {
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).commit();
        }
    }

    // ------------------------------------------------------------------ physics helpers

    private boolean solid(int c, int r) {
        if (c < 0 || c >= cols) return true;
        if (r < 0 || r >= ROWS) return false;
        char ch = map[r][c];
        return ch == '#' || ch == 'B' || ch == '?' || ch == 'M' || ch == 'U' || ch == 'S' || ch == 'P';
    }

    private static int fl(float v) {
        return (int) Math.floor(v);
    }

    private void moveX(Body b) {
        b.hitX = false;
        b.x += b.vx;
        int r0 = fl(b.y / T), r1 = fl((b.y + b.h - 0.01f) / T);
        if (b.vx > 0) {
            int c = fl((b.x + b.w) / T);
            for (int r = r0; r <= r1; r++) {
                if (solid(c, r)) { b.x = c * T - b.w - 0.001f; b.hitX = true; break; }
            }
        } else if (b.vx < 0) {
            int c = fl(b.x / T);
            for (int r = r0; r <= r1; r++) {
                if (solid(c, r)) { b.x = (c + 1) * T; b.hitX = true; break; }
            }
        }
    }

    /** Moves vertically. Returns the column of a block hit from below, or -1 (row in lastBumpRow). */
    private int moveY(Body b) {
        b.y += b.vy;
        b.onGround = false;
        int bump = -1;
        int c0 = fl(b.x / T), c1 = fl((b.x + b.w - 0.01f) / T);
        if (b.vy > 0) {
            int r = fl((b.y + b.h) / T);
            for (int c = c0; c <= c1; c++) {
                if (solid(c, r)) { b.y = r * T - b.h - 0.001f; b.vy = 0; b.onGround = true; break; }
            }
        } else if (b.vy < 0) {
            int r = fl(b.y / T);
            float mid = b.x + b.w / 2;
            float bestD = 1e9f;
            for (int c = c0; c <= c1; c++) {
                if (solid(c, r)) {
                    float d = Math.abs(c * T + T / 2 - mid);
                    if (d < bestD) { bestD = d; bump = c; }
                }
            }
            if (bump >= 0) {
                b.y = (r + 1) * T;
                b.vy = 0;
                lastBumpRow = r;
            }
        }
        return bump;
    }

    // ------------------------------------------------------------------ game logic

    private void step() {
        frame++;
        stateT++;
        if (state == PLAY) {
            if (introT > 0) { introT--; return; }
            if (deadT > 0) updateDead();
            else {
                updatePlayer();
                updateItems();
            }
            updateEnemies();
            if (deadT == 0) checkEnemyHits();
            updateParts();
            if (bumpT > 0) bumpT--;
            updateCamera();
        } else if (state == CLEAR) {
            updateClear();
            updateParts();
            updateCamera();
        }
    }

    private void updatePlayer() {
        int dir = touching ? touchDir : keyDir;
        boolean jumpHeld = touching ? touchTop : keyJump;
        float acc = pl.onGround ? 0.4f : 0.28f;
        if (dir != 0) {
            float target = dir * RUN;
            if (pl.vx < target) pl.vx = Math.min(target, pl.vx + acc);
            else if (pl.vx > target) pl.vx = Math.max(target, pl.vx - acc);
            facingRight = dir > 0;
        } else if (pl.onGround) {
            if (pl.vx > 0) pl.vx = Math.max(0, pl.vx - 0.35f);
            else pl.vx = Math.min(0, pl.vx + 0.35f);
        } else {
            pl.vx *= 0.99f;
        }

        coyote = pl.onGround ? 5 : coyote - 1;
        if (jumpHeld && coyote > 0) {
            pl.vy = -JUMP;
            coyote = 0;
            pl.onGround = false;
        }
        if (!jumpHeld && pl.vy < -3.5f) pl.vy = -3.5f;
        pl.vy = Math.min(MAXFALL, pl.vy + GRAV);

        moveX(pl);
        if (pl.hitX) pl.vx = 0;
        int bc = moveY(pl);
        if (bc >= 0) bumpBlock(bc, lastBumpRow);
        if (pl.onGround && Math.abs(pl.vx) > 0.3f) walkT++;

        if (invuln > 0) invuln--;
        if (pl.y > ROWS * T + 20) { die(); return; }

        // coins, flag and checkpoints
        int c0 = fl(pl.x / T), c1 = fl((pl.x + pl.w - 0.01f) / T);
        int r0 = fl(pl.y / T), r1 = fl((pl.y + pl.h - 0.01f) / T);
        for (int r = Math.max(0, r0); r <= Math.min(ROWS - 1, r1); r++) {
            for (int c = Math.max(0, c0); c <= Math.min(cols - 1, c1); c++) {
                char ch = map[r][c];
                if (ch == 'o') {
                    map[r][c] = '.';
                    addCoin(50);
                } else if (ch == 'F') {
                    startClear(c);
                    return;
                }
            }
        }
        for (int i = 0; i < checkpoints.size(); i++) {
            int cc = checkpoints.get(i);
            if (pl.x > cc * T && spawnX < cc * T) spawnX = cc * T + 2;
        }
    }

    private void addCoin(int pts) {
        score += pts;
        coins++;
        if (coins >= 100) {
            coins -= 100;
            lives++;
            pop(pl.x, pl.y - 10, 2, -1);
        }
    }

    private void pop(float x, float y, int type, int val) {
        Part p = new Part();
        p.x = x; p.y = y; p.type = type; p.val = val;
        if (type == 1) { p.vy = -6; p.life = 22; }
        else { p.vy = -1; p.life = 36; }
        parts.add(p);
    }

    private void bumpBlock(int c, int r) {
        char ch = map[r][c];
        bumpC = c; bumpR = r; bumpT = 8;
        if (ch == '?') {
            map[r][c] = 'U';
            pop(c * T + 4, r * T - 8, 1, 0);
            addCoin(100);
        } else if (ch == 'M') {
            map[r][c] = 'U';
            Item it = new Item();
            it.w = 12; it.h = 12;
            it.x = c * T + 2; it.y = r * T - 12;
            it.vx = 1.2f;
            items.add(it);
        } else if (ch == 'B') {
            if (big) {
                map[r][c] = '.';
                score += 50;
                for (int i = 0; i < 4; i++) {
                    Part p = new Part();
                    p.type = 0;
                    p.x = c * T + (i % 2) * 8 + 2; p.y = r * T + (i / 2) * 8 + 2;
                    p.vx = (i % 2 == 0 ? -1.5f : 1.5f); p.vy = -5 + (i / 2) * 2; p.life = 40;
                    parts.add(p);
                }
            }
        } else {
            return;
        }
        // enemies standing on the block get knocked out
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            if (e.state == 0 && e.x + e.w > c * T && e.x < (c + 1) * T && Math.abs(e.y + e.h - r * T) < 3) squash(e, false);
        }
    }

    private void squash(Enemy e, boolean stomp) {
        e.state = 1;
        e.timer = stomp ? 14 : 2;
        score += 100;
        pop(e.x, e.y - 6, 2, 100);
    }

    private void hurt() {
        if (invuln > 0) return;
        if (big) {
            big = false;
            pl.y += 14;
            pl.h = 14;
            invuln = 90;
        } else {
            die();
        }
    }

    private void die() {
        if (deadT > 0) return;
        deadT = 1;
        pl.vx = 0;
        pl.vy = -8;
    }

    private void updateDead() {
        deadT++;
        pl.vy += GRAV;
        pl.y += pl.vy;
        if (deadT > 75) {
            lives--;
            if (lives <= 0) {
                saveBest();
                setState(OVER);
            } else {
                placePlayer();
                introT = 20;
            }
        }
    }

    private void updateEnemies() {
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            if (e.state == 2) { enemies.remove(i); continue; }
            if (e.state == 1) {
                if (--e.timer <= 0) e.state = 2;
                continue;
            }
            if (!e.active) {
                if (e.x < camX + vw + 24 && e.x > camX - 48) e.active = true;
                else continue;
            }
            e.vy = Math.min(MAXFALL, e.vy + GRAV);
            moveX(e);
            if (e.hitX) e.vx = -e.vx;
            moveY(e);
            if (e.y > ROWS * T + 20) e.state = 2;
        }
    }

    private void checkEnemyHits() {
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            if (e.state != 0 || !e.active) continue;
            if (pl.x + pl.w > e.x + 1 && pl.x < e.x + e.w - 1 && pl.y + pl.h > e.y && pl.y < e.y + e.h) {
                boolean above = pl.vy > 0 && (pl.y + pl.h) - e.y < 10;
                if (above && e.type == 0) {
                    squash(e, true);
                    boolean held = touching ? touchTop : keyJump;
                    pl.vy = held ? -8.5f : -5.5f;
                } else if (above) {
                    hurt(); // can't stomp spikes
                } else {
                    hurt();
                }
                if (deadT > 0) return;
            }
        }
    }

    private void updateItems() {
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            it.vy = Math.min(MAXFALL, it.vy + GRAV);
            moveX(it);
            if (it.hitX) it.vx = -it.vx;
            moveY(it);
            if (it.y > ROWS * T + 20) { items.remove(i); continue; }
            if (pl.x + pl.w > it.x && pl.x < it.x + it.w && pl.y + pl.h > it.y && pl.y < it.y + it.h) {
                items.remove(i);
                if (!big) {
                    big = true;
                    pl.y -= 14;
                    pl.h = 28;
                    score += 1000;
                } else {
                    score += 1000;
                }
                pop(pl.x, pl.y - 6, 2, 1000);
            }
        }
    }

    private void updateParts() {
        for (int i = parts.size() - 1; i >= 0; i--) {
            Part p = parts.get(i);
            p.x += p.vx;
            p.y += p.vy;
            if (p.type != 2) p.vy += p.type == 0 ? 0.4f : 0.35f;
            if (--p.life <= 0) parts.remove(i);
        }
    }

    private void startClear(int col) {
        setState(CLEAR);
        clearT = 0; landedT = 0;
        pl.x = col * T + T / 2 - pl.w / 2;
        pl.vx = 0; pl.vy = 0;
        score += 1000;
        pop(pl.x, pl.y - 6, 2, 1000);
        saveBest();
    }

    private void updateClear() {
        clearT++;
        if (landedT == 0) {
            pl.vy = 2f;
            moveY(pl);
            if (pl.onGround) landedT = 1;
        } else {
            landedT++;
            if (landedT > 20 && landedT < 80) {
                facingRight = true;
                pl.vx = 1.5f;
                pl.vy = Math.min(MAXFALL, pl.vy + GRAV);
                moveX(pl);
                moveY(pl);
                walkT++;
            }
        }
    }

    private void nextLevel() {
        int next = level + 1;
        if (next >= Levels.DATA.length) {
            savedLevel = 0;
            prefs.edit().putInt("level", 0).commit();
            saveBest();
            setState(WIN);
            return;
        }
        if (next > savedLevel) {
            savedLevel = next;
            prefs.edit().putInt("level", savedLevel).commit();
        }
        loadLevel(next);
        setState(PLAY);
    }

    private void updateCamera() {
        float target = pl.x + pl.w / 2 - vw * 0.42f;
        float max = cols * T - vw;
        if (target > max) target = max;
        if (target < 0) target = 0;
        camX += (target - camX) * 0.25f;
        if (Math.abs(target - camX) < 0.3f) camX = target;
    }

    // ------------------------------------------------------------------ input

    private void tapAction() {
        if (state == TITLE) startGame();
        else if (state == OVER && stateT > 30) setState(TITLE);
        else if (state == WIN && stateT > 30) setState(TITLE);
        else if (state == CLEAR && landedT >= 80) nextLevel();
    }

    private void touchZone(float x, float y) {
        touchDir = Math.min(2, Math.max(0, (int) (x * 3 / sw))) - 1;
        touchTop = y < sh * 0.5f;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            touching = true;
            touchZone(e.getX(), e.getY());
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
                saveBest();
                setState(TITLE);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: keyDir = -1; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: keyDir = 1; return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_SPACE:
                keyJump = true;
                if (e.getRepeatCount() == 0 && state != PLAY) tapAction();
                return true;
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
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_SPACE: keyJump = false; return true;
            case KeyEvent.KEYCODE_ENTER: return true;
        }
        return super.onKeyUp(code, e);
    }

    // ------------------------------------------------------------------ drawing

    private void fill(Canvas c, float x0, float y0, float x1, float y1, int color) {
        paint.setColor(color);
        c.drawRect(x0, y0, x1, y1, paint);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        paint.setTextSize(size);
        paint.setTextAlign(al);
        paint.setColor(0xAA000000);
        c.drawText(s, x + 1, y + 1, paint);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.save();
        c.scale(scale, scale);
        int th = Math.min(level, SKY.length - 1);
        fill(c, 0, 0, vw, H, SKY[th]);
        if (state == TITLE) {
            drawTitle(c);
        } else {
            drawWorld(c, th);
            drawHud(c);
            if (state == PLAY && introT > 0) {
                fill(c, 0, 0, vw, H, 0xFF000000);
                text(c, "LEVEL " + (level + 1), vw / 2, H / 2 + 8, 28, 0xFFFFFFFF, Paint.Align.CENTER);
                text(c, "x " + lives, vw / 2, H / 2 + 34, 16, 0xFFFFEB3B, Paint.Align.CENTER);
            } else if (state == PLAY) {
                drawControls(c);
            } else if (state == CLEAR && landedT >= 80) {
                fill(c, 0, 70, vw, 170, 0xAA000000);
                text(c, "LEVEL CLEAR!", vw / 2, 112, 28, 0xFFFFEB3B, Paint.Align.CENTER);
                text(c, "Score " + score, vw / 2, 138, 16, 0xFFFFFFFF, Paint.Align.CENTER);
                text(c, "Tap to go on", vw / 2, 160, 13, 0xFFFFFFFF, Paint.Align.CENTER);
            } else if (state == OVER) {
                fill(c, 0, 0, vw, H, 0xCC000000);
                text(c, "GAME OVER", vw / 2, 110, 30, 0xFFFF5252, Paint.Align.CENTER);
                text(c, "Score " + score + "   Best " + best, vw / 2, 138, 14, 0xFFFFFFFF, Paint.Align.CENTER);
                if (stateT > 30) text(c, "Tap to continue", vw / 2, 170, 13, 0xFFFFFFFF, Paint.Align.CENTER);
            } else if (state == WIN) {
                fill(c, 0, 0, vw, H, 0xCC000000);
                text(c, "YOU WIN!", vw / 2, 100, 32, 0xFFFFEB3B, Paint.Align.CENTER);
                text(c, "Great job, Nolan!", vw / 2, 128, 16, 0xFFFFFFFF, Paint.Align.CENTER);
                text(c, "Score " + score + "   Best " + best, vw / 2, 150, 14, 0xFFFFFFFF, Paint.Align.CENTER);
                if (stateT > 30) text(c, "Tap to continue", vw / 2, 180, 13, 0xFFFFFFFF, Paint.Align.CENTER);
            }
        }
        c.restore();
    }

    private void drawTitle(Canvas c) {
        drawBackdrop(c, 0, 0);
        fill(c, 0, 192, vw, H, 0xFF8D5A2B);
        fill(c, 0, 192, vw, 200, GTOP[0]);
        text(c, "SUPER NOLAN", vw / 2, 62, 34, 0xFFFFEB3B, Paint.Align.CENTER);
        text(c, "Level " + (savedLevel + 1) + "   Best " + best, vw / 2, 84, 13, 0xFFFFFFFF, Paint.Align.CENTER);
        c.save();
        c.translate(vw / 2 - 40, 192);
        c.scale(3, 3);
        drawPlayerSprite(c, true, 14, false, 0);
        c.restore();
        drawGoomba(c, vw / 2 + 36, 180, 0, false, 0);
        if ((frame / 12) % 2 == 0) text(c, "Tap to play", vw / 2, 130, 16, 0xFFFFFFFF, Paint.Align.CENTER);
        text(c, "Bottom: walk   Top: jump", vw / 2, 226, 11, 0xFFFFFFFF, Paint.Align.CENTER);
    }

    private void drawBackdrop(Canvas c, float cam, int th) {
        if (th == 3) {
            paint.setColor(0xFFFFFFFF);
            for (int i = 0; i < 30; i++) {
                float sx = ((i * 97 + 13) % 400) - (cam * 0.1f) % 400;
                if (sx < 0) sx += 400;
                if (sx < vw) c.drawRect(sx, (i * 53) % 130 + 4, sx + 1.5f, (i * 53) % 130 + 5.5f, paint);
            }
            paint.setColor(0xFFFFF59D);
            c.drawCircle(vw - 50, 40, 16, paint);
            paint.setColor(SKY[3]);
            c.drawCircle(vw - 44, 36, 14, paint);
        } else {
            paint.setColor(0xFFFFFFFF);
            float off = (cam * 0.5f) % 190;
            for (float x = -off - 190; x < vw + 60; x += 190) {
                for (int k = 0; k < 2; k++) {
                    float cx = x + 40 + k * 110, cy = 40 + k * 22;
                    c.drawCircle(cx, cy, 10, paint);
                    c.drawCircle(cx + 12, cy - 5, 13, paint);
                    c.drawCircle(cx + 26, cy, 10, paint);
                    c.drawRect(cx, cy, cx + 26, cy + 10, paint);
                }
            }
        }
        paint.setColor(HILL[th]);
        float off = (cam * 0.3f) % 220;
        for (float x = -off - 220; x < vw + 100; x += 220) {
            rect.set(x + 10, 150, x + 130, 260);
            c.drawOval(rect, paint);
            rect.set(x + 100, 170, x + 220, 270);
            c.drawOval(rect, paint);
        }
    }

    private void drawWorld(Canvas c, int th) {
        int cam = (int) camX;
        drawBackdrop(c, cam, th);
        c.save();
        c.translate(-cam, 0);
        int c0 = Math.max(0, cam / T), c1 = Math.min(cols - 1, (int) ((cam + vw) / T) + 1);
        for (int r = 0; r < ROWS; r++) {
            for (int col = c0; col <= c1; col++) {
                char ch = map[r][col];
                if (ch != '.') drawTile(c, ch, col, r, th);
            }
        }
        for (int i = 0; i < checkpoints.size(); i++) {
            int cc = checkpoints.get(i);
            boolean on = spawnX > cc * T;
            fill(c, cc * T + 7, 10 * T, cc * T + 9, 13 * T, 0xFFECEFF1);
            fill(c, cc * T + 9, 10 * T + 2, cc * T + 22, 10 * T + 10, on ? 0xFF43A047 : 0xFFE53935);
        }
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            drawMushroom(c, it.x, it.y);
        }
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            if (e.state == 2 || (!e.active && e.state == 0 && e.x > cam + vw + 24)) continue;
            drawGoomba(c, e.x, e.y, e.type, e.state == 1, (frame / 6) % 2);
        }
        boolean blink = invuln > 0 && deadT == 0 && (frame / 3) % 2 == 0;
        if (!blink) {
            c.save();
            c.translate(pl.x + pl.w / 2, pl.y + pl.h);
            float u = pl.h / 14f;
            c.scale(u, u);
            drawPlayerSprite(c, facingRight, pl.h, !pl.onGround, pl.onGround ? (walkT / 4) % 2 : 0);
            c.restore();
        }
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            if (p.type == 0) {
                fill(c, p.x, p.y, p.x + 6, p.y + 6, 0xFFC96A2B);
            } else if (p.type == 1) {
                float w = Math.abs((float) Math.cos(p.life * 0.6f)) * 4 + 1;
                paint.setColor(0xFFFFD600);
                rect.set(p.x + 4 - w, p.y, p.x + 4 + w, p.y + 10);
                c.drawOval(rect, paint);
            } else {
                text(c, p.val < 0 ? "1UP" : String.valueOf(p.val), p.x + 6, p.y, 10, 0xFFFFFFFF, Paint.Align.CENTER);
            }
        }
        c.restore();
    }

    private void drawTile(Canvas c, char ch, int col, int r, int th) {
        float x = col * T, y = r * T;
        if (col == bumpC && r == bumpR && bumpT > 0) y -= (bumpT > 4 ? 8 - bumpT : bumpT) * 1.5f;
        switch (ch) {
            case '#': {
                boolean top = r == 0 || !solid(col, r - 1);
                fill(c, x, y, x + T, y + T, 0xFF8D5A2B);
                fill(c, x + 2, y + 6, x + 5, y + 9, 0xFF6D4420);
                fill(c, x + 10, y + 11, x + 13, y + 14, 0xFF6D4420);
                if (top) {
                    fill(c, x, y, x + T, y + 5, GTOP[th]);
                    fill(c, x, y + 5, x + T, y + 6, 0x33000000);
                }
                break;
            }
            case 'B':
                fill(c, x, y, x + T, y + T, 0xFFC96A2B);
                fill(c, x, y + 5, x + T, y + 6, 0xFF6D3A12);
                fill(c, x, y + 10, x + T, y + 11, 0xFF6D3A12);
                fill(c, x, y + T - 1, x + T, y + T, 0xFF6D3A12);
                fill(c, x + 8, y, x + 9, y + 5, 0xFF6D3A12);
                fill(c, x + 4, y + 6, x + 5, y + 10, 0xFF6D3A12);
                fill(c, x + 12, y + 6, x + 13, y + 10, 0xFF6D3A12);
                fill(c, x + 8, y + 11, x + 9, y + T, 0xFF6D3A12);
                break;
            case '?':
            case 'M': {
                int f = (frame / 8) % 4;
                fill(c, x, y, x + T, y + T, 0xFF8A6100);
                fill(c, x + 1, y + 1, x + T - 1, y + T - 1, f == 0 ? 0xFFFFF176 : 0xFFFFC107);
                fill(c, x + 2, y + 2, x + 3, y + 3, 0xFF8A6100);
                fill(c, x + 13, y + 2, x + 14, y + 3, 0xFF8A6100);
                text(c, "?", x + 8, y + 13, 13, 0xFF6D4C00, Paint.Align.CENTER);
                break;
            }
            case 'U':
                fill(c, x, y, x + T, y + T, 0xFF4E342E);
                fill(c, x + 1, y + 1, x + T - 1, y + T - 1, 0xFF8D6E63);
                fill(c, x + 3, y + 3, x + T - 3, y + T - 3, 0xFF6D4C41);
                break;
            case 'S':
                fill(c, x, y, x + T, y + T, 0xFF607D8B);
                fill(c, x, y, x + T, y + 2, 0xFFB0BEC5);
                fill(c, x, y, x + 2, y + T, 0xFF90A4AE);
                fill(c, x + T - 2, y, x + T, y + T, 0xFF37474F);
                fill(c, x, y + T - 2, x + T, y + T, 0xFF37474F);
                break;
            case 'P': {
                boolean cap = r == 0 || map[r - 1][col] != 'P';
                boolean left = col == 0 || map[r][col - 1] != 'P';
                boolean right = col == cols - 1 || map[r][col + 1] != 'P';
                fill(c, x, y, x + T, y + T, 0xFF2E9E3E);
                fill(c, x + (left ? 2 : 0), y, x + (left ? 6 : T), y + T, 0xFF7BE07F);
                if (right) fill(c, x + T - 3, y, x + T, y + T, 0xFF1B6B28);
                if (cap) {
                    fill(c, x - (left ? 0 : 0), y, x + T, y + 8, 0xFF2E9E3E);
                    fill(c, x + (left ? 0 : 0), y, x + (left ? 6 : T), y + 8, 0xFF7BE07F);
                    fill(c, x, y + 7, x + T, y + 8, 0xFF1B6B28);
                }
                break;
            }
            case 'o': {
                float w = Math.abs((float) Math.cos(frame * 0.18f + col)) * 4 + 1.5f;
                paint.setColor(0xFFFFD600);
                rect.set(x + 8 - w, y + 2, x + 8 + w, y + 14);
                c.drawOval(rect, paint);
                paint.setColor(0xFFFFF59D);
                rect.set(x + 8 - w / 2, y + 4, x + 8 + w / 2, y + 12);
                c.drawOval(rect, paint);
                break;
            }
            case 'F': {
                fill(c, x + 7, y, x + 9, y + T, 0xFFECEFF1);
                if (r == 0 || map[r - 1][col] != 'F') {
                    paint.setColor(0xFFFFD600);
                    c.drawCircle(x + 8, y + 2, 4, paint);
                    path.reset();
                    path.moveTo(x + 7, y + 4);
                    path.lineTo(x - 10, y + 10);
                    path.lineTo(x + 7, y + 16);
                    path.close();
                    paint.setColor(0xFF43A047);
                    c.drawPath(path, paint);
                }
                break;
            }
        }
    }

    /** Draws the hero with its origin at the bottom centre, in a 12x14 box. */
    private void drawPlayerSprite(Canvas c, boolean right, float h, boolean jumping, int legs) {
        c.save();
        if (!right) c.scale(-1, 1);
        fill(c, -5, -14, 4, -11, 0xFFD32F2F);       // cap
        fill(c, 2, -12, 7, -10.5f, 0xFFD32F2F);     // brim
        fill(c, -4, -11, 5, -7, 0xFFFFCC80);        // face
        fill(c, 5, -9.5f, 6.5f, -8, 0xFFFFCC80);    // nose
        fill(c, 2, -10, 3.5f, -8.5f, 0xFF000000);   // eye
        fill(c, -4, -9, -3, -6.5f, 0xFF5D4037);     // hair
        fill(c, -5, -7, 5, -4, 0xFFD32F2F);         // shirt
        fill(c, -4, -4, 4, -2, 0xFF1565C0);         // overalls
        fill(c, -3, -7, -1, -4, 0xFF1565C0);        // strap
        fill(c, 5, -7, 7, -5, 0xFFFFCC80);          // hand
        if (jumping) {
            fill(c, -5, -2, -1, 0, 0xFF5D4037);
            fill(c, 1, -3, 6, -1, 0xFF5D4037);
        } else if (legs == 0) {
            fill(c, -5, -2, -1, 0, 0xFF5D4037);
            fill(c, 1, -2, 5, 0, 0xFF5D4037);
        } else {
            fill(c, -3, -2, 1, 0, 0xFF5D4037);
            fill(c, 0, -2, 4, 0, 0xFF5D4037);
        }
        c.restore();
    }

    private void drawGoomba(Canvas c, float x, float y, int type, boolean flat, int anim) {
        if (flat) {
            paint.setColor(type == 0 ? 0xFF8D5524 : 0xFFD32F2F);
            rect.set(x - 1, y + 8, x + 13, y + 12);
            c.drawOval(rect, paint);
            return;
        }
        if (type == 0) {
            paint.setColor(0xFF4E342E);
            rect.set(x + (anim == 0 ? 0 : 2), y + 8, x + (anim == 0 ? 6 : 8), y + 12);
            c.drawOval(rect, paint);
            rect.set(x + (anim == 0 ? 6 : 4), y + 8, x + (anim == 0 ? 12 : 10), y + 12);
            c.drawOval(rect, paint);
            paint.setColor(0xFF8D5524);
            rect.set(x - 1, y, x + 13, y + 10);
            c.drawOval(rect, paint);
            fill(c, x + 3, y + 7, x + 9, y + 10, 0xFFFFCC80);
            fill(c, x + 2, y + 3, x + 5, y + 6, 0xFFFFFFFF);
            fill(c, x + 7, y + 3, x + 10, y + 6, 0xFFFFFFFF);
            fill(c, x + 4, y + 4, x + 5, y + 6, 0xFF000000);
            fill(c, x + 7, y + 4, x + 8, y + 6, 0xFF000000);
            fill(c, x + 1.5f, y + 2, x + 5, y + 3, 0xFF3E2723);
            fill(c, x + 7, y + 2, x + 10.5f, y + 3, 0xFF3E2723);
        } else {
            paint.setColor(0xFFCFD8DC);
            paint.setStrokeWidth(2);
            float cx = x + 6, cy = y + 6;
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4 + (anim == 0 ? 0 : 0.2);
                c.drawLine(cx, cy, cx + (float) Math.cos(a) * 8, cy + (float) Math.sin(a) * 8, paint);
            }
            paint.setColor(0xFFD32F2F);
            c.drawCircle(cx, cy, 6, paint);
            fill(c, x + 2, y + 3, x + 5, y + 6, 0xFFFFFFFF);
            fill(c, x + 7, y + 3, x + 10, y + 6, 0xFFFFFFFF);
            fill(c, x + 3, y + 4, x + 4, y + 6, 0xFF000000);
            fill(c, x + 8, y + 4, x + 9, y + 6, 0xFF000000);
        }
    }

    private void drawMushroom(Canvas c, float x, float y) {
        fill(c, x + 3, y + 7, x + 9, y + 12, 0xFFFFE0B2);
        paint.setColor(0xFFE53935);
        rect.set(x - 1, y, x + 13, y + 13);
        c.drawArc(rect, 180, 180, true, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(x + 3, y + 5, 2, paint);
        c.drawCircle(x + 9, y + 5, 2, paint);
        c.drawCircle(x + 6, y + 2, 1.5f, paint);
    }

    private void drawHud(Canvas c) {
        text(c, "SCORE " + score, 6, 14, 11, 0xFFFFFFFF, Paint.Align.LEFT);
        paint.setColor(0xFFFFD600);
        c.drawCircle(vw / 2 - 12, 10, 4, paint);
        text(c, "x" + coins, vw / 2 - 5, 14, 11, 0xFFFFFFFF, Paint.Align.LEFT);
        text(c, "LIVES " + lives, vw - 56, 14, 11, 0xFFFFFFFF, Paint.Align.LEFT);
        text(c, "LV" + (level + 1), vw - 6, 28, 10, 0xFFFFEB3B, Paint.Align.RIGHT);
    }

    private void drawControls(Canvas c) {
        float zw = vw / 3;
        for (int z = 0; z < 3; z++) {
            for (int row = 0; row < 2; row++) {
                boolean active = touching && touchDir == z - 1 && touchTop == (row == 0);
                float x0 = z * zw, y0 = row * H / 2;
                if (active) fill(c, x0, y0, x0 + zw, y0 + H / 2, 0x26FFFFFF);
                paint.setColor(active ? 0xAAFFFFFF : 0x44FFFFFF);
                float cx = x0 + zw / 2, cy = y0 + H / 4;
                path.reset();
                if (row == 0) {
                    path.moveTo(cx, cy - 9); path.lineTo(cx - 10, cy + 7); path.lineTo(cx + 10, cy + 7);
                } else if (z == 0) {
                    path.moveTo(cx - 10, cy); path.lineTo(cx + 8, cy - 10); path.lineTo(cx + 8, cy + 10);
                } else if (z == 2) {
                    path.moveTo(cx + 10, cy); path.lineTo(cx - 8, cy - 10); path.lineTo(cx - 8, cy + 10);
                } else {
                    path.addRect(cx - 7, cy - 7, cx + 7, cy + 7, Path.Direction.CW);
                }
                path.close();
                c.drawPath(path, paint);
            }
        }
    }
}
