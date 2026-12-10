package com.nolan.invaders;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Space Invaders. Drawn in a virtual space that is VW units wide (height depends on the screen),
 * scaled to fit. The ship fires while D-pad center (or the touchscreen) is held.
 */
public class InvadersView extends View {
    private static final int READY = 0, RUNNING = 1, PAUSED = 2, OVER = 3;
    private static final int FRAME_MS = 33;
    private static final float VW = 240f;

    private static final int COLS = 6, MAX_ROWS = 5;
    private static final float CELL_W = 30f, CELL_H = 22f, PX = 2.2f;
    private static final float INV_W = 8 * PX, INV_H = 8 * PX;
    private static final int MAX_BOMBS = 3, MAX_SHOTS = 2;

    // 8x8 sprites: [type][frame][row]
    private static final String[][][] SPRITES = {
        {   // squid
            {"...XX...", "..XXXX..", ".XXXXXX.", "XX.XX.XX", "XXXXXXXX", "..X..X..", ".X.XX.X.", "X.X..X.X"},
            {"...XX...", "..XXXX..", ".XXXXXX.", "XX.XX.XX", "XXXXXXXX", ".X.XX.X.", "X......X", ".X....X."}
        },
        {   // crab
            {"..X..X..", "...XX...", "..XXXX..", ".XX..XX.", "XXXXXXXX", "X.XXXX.X", "X.X..X.X", "...XX..."},
            {"..X..X..", "X..XX..X", "X.XXXX.X", "XXX..XXX", "XXXXXXXX", ".XXXXXX.", "..X..X..", ".X....X."}
        },
        {   // octopus
            {"..XXXX..", ".XXXXXX.", "XXXXXXXX", "XX.XX.XX", "XXXXXXXX", "..X..X..", ".XX..XX.", "XX....XX"},
            {"..XXXX..", ".XXXXXX.", "XXXXXXXX", "XX.XX.XX", "XXXXXXXX", ".XX..XX.", "XX.XX.XX", ".X....X."}
        }
    };
    private static final int[] COLORS = {
        Color.rgb(255, 90, 200), Color.rgb(90, 220, 255), Color.rgb(120, 255, 90)
    };
    private static final int[] POINTS = {30, 20, 10};

    private int sw = 240, sh = 320;
    private float scale = 1f, H = 320f;

    // player
    private float shipX, targetX, shipY;
    private boolean left, right, touching, firing;
    private int fireCd, respawn, invuln, lives;
    // bullets
    private final float[] shotX = new float[MAX_SHOTS], shotY = new float[MAX_SHOTS];
    private final boolean[] shotOn = new boolean[MAX_SHOTS];
    private final float[] bombX = new float[MAX_BOMBS], bombY = new float[MAX_BOMBS];
    private final boolean[] bombOn = new boolean[MAX_BOMBS];
    // invaders
    private final boolean[][] alive = new boolean[MAX_ROWS][COLS];
    private int rows, aliveCount;
    private float ox, oy, dir = 1;
    private int stepTimer, frameAnim;
    // bunkers: 3 of 7x4 cells
    private static final int BC = 7, BR = 4;
    private static final float BCELL = 4f;
    private final boolean[][][] bunker = new boolean[3][BR][BC];
    private float bunkerY;
    // ufo
    private float ufoX, ufoDir;
    private boolean ufoOn;
    private int ufoTimer;
    // explosions
    private final float[] exX = new float[8], exY = new float[8];
    private final int[] exT = new int[8];
    private final int[] exColor = new int[8];

    private int score, best, level, banner, state = READY;
    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (state == RUNNING) {
                step();
                invalidate();
                sendEmptyMessageDelayed(0, FRAME_MS);
            }
        }
    };

    public InvadersView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("invaders", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(false);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        sw = nw; sh = nh;
        scale = sw / VW;
        H = sh / scale;
        shipY = H - 26;
        bunkerY = H - 82;
        newGame();
        state = READY;
    }

    // ---- setup ----

    private void newGame() {
        score = 0;
        level = 1;
        lives = 3;
        shipX = targetX = VW / 2;
        startWave(true);
    }

    private void startWave(boolean freshBunkers) {
        rows = Math.min(MAX_ROWS, 3 + (level - 1) / 2);
        for (int r = 0; r < MAX_ROWS; r++)
            for (int c = 0; c < COLS; c++) alive[r][c] = r < rows;
        aliveCount = rows * COLS;
        ox = 20;
        oy = 36 + Math.min(level - 1, 4) * 8;
        dir = 1;
        stepTimer = 0;
        for (int i = 0; i < MAX_SHOTS; i++) shotOn[i] = false;
        for (int i = 0; i < MAX_BOMBS; i++) bombOn[i] = false;
        ufoOn = false;
        ufoTimer = 300 + rnd.nextInt(300);
        respawn = 0;
        invuln = 30;
        banner = 45;
        if (freshBunkers) buildBunkers();
    }

    private void buildBunkers() {
        for (int b = 0; b < 3; b++)
            for (int r = 0; r < BR; r++)
                for (int c = 0; c < BC; c++) {
                    boolean notch = r == BR - 1 && c >= 2 && c <= BC - 3;
                    boolean corner = r == 0 && (c == 0 || c == BC - 1);
                    bunker[b][r][c] = !notch && !corner;
                }
    }

    private float bunkerX(int b) {
        return VW * (b + 0.5f) / 3f - BC * BCELL / 2;
    }

    // ---- simulation ----

    private void step() {
        frameAnim++;
        if (banner > 0) banner--;
        if (invuln > 0) invuln--;
        for (int i = 0; i < exT.length; i++) if (exT[i] > 0) exT[i]--;

        movePlayer();
        moveShots();
        moveInvaders();
        dropBombs();
        moveBombs();
        moveUfo();

        if (aliveCount == 0) {
            level++;
            startWave(level % 3 == 1);
        }
    }

    private void movePlayer() {
        if (respawn > 0) {
            if (--respawn == 0) invuln = 60;
            return;
        }
        float speed = 4.5f;
        if (left) { targetX = shipX - 20; touching = false; }
        if (right) { targetX = shipX + 20; touching = false; }
        float d = targetX - shipX;
        if (d > speed) d = speed;
        if (d < -speed) d = -speed;
        shipX += d;
        if (shipX < 12) shipX = 12;
        if (shipX > VW - 12) shipX = VW - 12;
        if (targetX < 12) targetX = 12;
        if (targetX > VW - 12) targetX = VW - 12;

        if (fireCd > 0) fireCd--;
        else if (banner < 30 && (firing || touching)) {
            for (int i = 0; i < MAX_SHOTS; i++) {
                if (!shotOn[i]) {
                    shotOn[i] = true;
                    shotX[i] = shipX;
                    shotY[i] = shipY - 8;
                    fireCd = 11;
                    break;
                }
            }
        }
    }

    private void moveShots() {
        for (int i = 0; i < MAX_SHOTS; i++) {
            if (!shotOn[i]) continue;
            shotY[i] -= 7.5f;
            if (shotY[i] < 12) { shotOn[i] = false; continue; }
            if (hitBunker(shotX[i], shotY[i], false)) { shotOn[i] = false; continue; }
            if (ufoOn && Math.abs(shotX[i] - ufoX) < 12 && Math.abs(shotY[i] - 24) < 7) {
                score += 50 + 50 * rnd.nextInt(3);
                explode(ufoX, 24, Color.rgb(255, 80, 80));
                ufoOn = false;
                shotOn[i] = false;
                continue;
            }
            // invaders
            for (int r = 0; r < rows && shotOn[i]; r++) {
                for (int c = 0; c < COLS; c++) {
                    if (!alive[r][c]) continue;
                    float ix = ox + c * CELL_W, iy = oy + r * CELL_H;
                    if (shotX[i] > ix - 2 && shotX[i] < ix + INV_W + 2
                            && shotY[i] > iy && shotY[i] < iy + INV_H) {
                        alive[r][c] = false;
                        aliveCount--;
                        score += POINTS[typeOf(r)];
                        explode(ix + INV_W / 2, iy + INV_H / 2, COLORS[typeOf(r)]);
                        shotOn[i] = false;
                        break;
                    }
                }
            }
        }
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).commit();
        }
    }

    private int typeOf(int r) {
        return r % 3 == 0 ? 0 : (r % 3 == 1 ? 1 : 2);
    }

    private void moveInvaders() {
        if (banner > 20) return;
        float f = Math.max(0.45f, 1f - 0.08f * (level - 1));
        int interval = Math.max(2, (int) ((3 + aliveCount * 0.9f) * f));
        if (++stepTimer < interval) return;
        stepTimer = 0;
        marchCount++;

        int minC = COLS, maxC = -1, lowR = -1;
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < COLS; c++)
                if (alive[r][c]) {
                    if (c < minC) minC = c;
                    if (c > maxC) maxC = c;
                    lowR = r;
                }
        if (maxC < 0) return;
        float left = ox + minC * CELL_W, rightEdge = ox + maxC * CELL_W + INV_W;
        float dx = 5f * dir;
        if (left + dx < 6 || rightEdge + dx > VW - 6) {
            dir = -dir;
            oy += 9;
        } else {
            ox += dx;
        }

        float bottom = oy + lowR * CELL_H + INV_H;
        // invaders chew through bunkers
        if (bottom > bunkerY) {
            for (int b = 0; b < 3; b++)
                for (int r = 0; r < BR; r++)
                    for (int c = 0; c < BC; c++) bunker[b][r][c] = false;
        }
        if (bottom >= shipY - 8) gameOver();
    }

    private void dropBombs() {
        if (banner > 0 || aliveCount == 0) return;
        float chance = 0.018f + 0.004f * level;
        if (rnd.nextFloat() > chance) return;
        int slot = -1;
        for (int i = 0; i < MAX_BOMBS; i++) if (!bombOn[i]) { slot = i; break; }
        if (slot < 0) return;
        int c = rnd.nextInt(COLS);
        for (int k = 0; k < COLS; k++) {
            int cc = (c + k) % COLS;
            for (int r = rows - 1; r >= 0; r--) {
                if (alive[r][cc]) {
                    bombOn[slot] = true;
                    bombX[slot] = ox + cc * CELL_W + INV_W / 2;
                    bombY[slot] = oy + r * CELL_H + INV_H;
                    return;
                }
            }
        }
    }

    private void moveBombs() {
        float speed = 2.2f + 0.15f * Math.min(level, 8);
        for (int i = 0; i < MAX_BOMBS; i++) {
            if (!bombOn[i]) continue;
            bombY[i] += speed;
            if (bombY[i] > H) { bombOn[i] = false; continue; }
            if (hitBunker(bombX[i], bombY[i] + 4, true)) { bombOn[i] = false; continue; }
            if (respawn == 0 && invuln == 0 && Math.abs(bombX[i] - shipX) < 10
                    && bombY[i] > shipY - 6 && bombY[i] < shipY + 8) {
                bombOn[i] = false;
                hitPlayer();
            }
        }
    }

    private void hitPlayer() {
        explode(shipX, shipY, Color.rgb(80, 255, 120));
        lives--;
        if (lives <= 0) {
            gameOver();
        } else {
            respawn = 40;
            for (int i = 0; i < MAX_BOMBS; i++) bombOn[i] = false;
        }
    }

    private void moveUfo() {
        if (ufoOn) {
            ufoX += ufoDir * 1.6f;
            if (ufoX < -20 || ufoX > VW + 20) ufoOn = false;
        } else if (banner == 0 && --ufoTimer <= 0) {
            ufoOn = true;
            ufoDir = rnd.nextBoolean() ? 1 : -1;
            ufoX = ufoDir > 0 ? -16 : VW + 16;
            ufoTimer = 450 + rnd.nextInt(450);
        }
    }

    /** Erase the bunker cell under (x,y); bombs also splash a neighbour. */
    private boolean hitBunker(float x, float y, boolean splash) {
        if (y < bunkerY || y > bunkerY + BR * BCELL) return false;
        for (int b = 0; b < 3; b++) {
            float bx = bunkerX(b);
            if (x < bx || x >= bx + BC * BCELL) continue;
            int c = (int) ((x - bx) / BCELL), r = (int) ((y - bunkerY) / BCELL);
            if (r < 0 || r >= BR || !bunker[b][r][c]) continue;
            bunker[b][r][c] = false;
            if (splash && r + 1 < BR) bunker[b][r + 1][c] = false;
            if (!splash && r > 0) bunker[b][r - 1][c] = false;
            return true;
        }
        return false;
    }

    private void explode(float x, float y, int color) {
        for (int i = 0; i < exT.length; i++) {
            if (exT[i] <= 0) {
                exX[i] = x; exY[i] = y; exT[i] = 10; exColor[i] = color;
                return;
            }
        }
    }

    private void gameOver() {
        if (state == OVER) return;
        state = OVER;
        handler.removeMessages(0);
        if (score > best) best = score;
        prefs.edit().putInt("best", best).commit();
        postInvalidate();
    }

    // ---- input ----

    private void action() {
        switch (state) {
            case READY:
                state = RUNNING;
                handler.removeMessages(0);
                handler.sendEmptyMessage(0);
                break;
            case PAUSED:
                state = RUNNING;
                handler.sendEmptyMessage(0);
                break;
            case OVER:
                newGame();
                state = READY;
                invalidate();
                break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        if (a == MotionEvent.ACTION_DOWN && state != RUNNING) {
            action();
            return true;
        }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            touching = true;
            targetX = e.getX() / scale;
        } else {
            touching = false;
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: left = true; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: right = true; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
                firing = true;
                if (state != RUNNING) action();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
                if (state != RUNNING) action();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) { left = false; return true; }
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { right = false; return true; }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER) { firing = false; return true; }
        return super.onKeyUp(code, e);
    }

    public void pause() {
        left = right = false;
        if (state == RUNNING) {
            state = PAUSED;
            handler.removeMessages(0);
            invalidate();
        }
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(8, 8, 28));
        c.drawRect(0, 0, sw, sh, paint);

        c.save();
        c.scale(scale, scale);

        drawStars(c);

        // ground line
        paint.setColor(Color.rgb(60, 200, 90));
        c.drawRect(0, shipY + 12, VW, shipY + 13.5f, paint);

        drawBunkers(c);
        drawInvaders(c);

        if (ufoOn) drawUfo(c);

        // player
        if (respawn == 0 && (invuln == 0 || (frameAnim / 3) % 2 == 0)) drawShip(c, shipX, shipY);

        // shots and bombs
        paint.setColor(Color.WHITE);
        for (int i = 0; i < MAX_SHOTS; i++)
            if (shotOn[i]) c.drawRect(shotX[i] - 1, shotY[i] - 5, shotX[i] + 1, shotY[i] + 3, paint);
        paint.setColor(Color.rgb(255, 220, 60));
        for (int i = 0; i < MAX_BOMBS; i++) {
            if (!bombOn[i]) continue;
            float zig = (frameAnim / 2) % 2 == 0 ? 1.5f : -1.5f;
            c.drawRect(bombX[i] - 1.2f + zig, bombY[i] - 4, bombX[i] + 1.2f + zig, bombY[i], paint);
            c.drawRect(bombX[i] - 1.2f - zig, bombY[i], bombX[i] + 1.2f - zig, bombY[i] + 4, paint);
        }

        // explosions
        for (int i = 0; i < exT.length; i++) {
            if (exT[i] <= 0) continue;
            float t = 10 - exT[i];
            paint.setColor(exColor[i]);
            for (int k = 0; k < 8; k++) {
                double ang = k * Math.PI / 4;
                float d = 3 + t * 1.5f;
                float px = exX[i] + (float) Math.cos(ang) * d, py = exY[i] + (float) Math.sin(ang) * d;
                c.drawRect(px - 1.5f, py - 1.5f, px + 1.5f, py + 1.5f, paint);
            }
        }

        drawHud(c);
        drawMessages(c);
        c.restore();
    }

    private void drawStars(Canvas c) {
        paint.setColor(Color.rgb(150, 150, 190));
        long seed = 12345;
        for (int i = 0; i < 40; i++) {
            seed = (seed * 1103515245L + 12345L) & 0x7fffffffL;
            float x = (seed % 240);
            seed = (seed * 1103515245L + 12345L) & 0x7fffffffL;
            float y = (seed % (int) H);
            c.drawRect(x, y, x + 1, y + 1, paint);
        }
    }

    private void drawSprite(Canvas c, String[] rowsStr, float x, float y, int color) {
        paint.setColor(color);
        for (int r = 0; r < 8; r++) {
            String s = rowsStr[r];
            int c0 = -1;
            for (int k = 0; k <= 8; k++) {
                boolean on = k < 8 && s.charAt(k) == 'X';
                if (on && c0 < 0) c0 = k;
                if (!on && c0 >= 0) {
                    c.drawRect(x + c0 * PX, y + r * PX, x + k * PX, y + (r + 1) * PX, paint);
                    c0 = -1;
                }
            }
        }
    }

    private void drawInvaders(Canvas c) {
        int f = marchCount % 2;
        for (int r = 0; r < rows; r++) {
            for (int col = 0; col < COLS; col++) {
                if (!alive[r][col]) continue;
                int t = typeOf(r);
                drawSprite(c, SPRITES[t][f], ox + col * CELL_W, oy + r * CELL_H, COLORS[t]);
            }
        }
    }

    private int marchCount;

    private void drawBunkers(Canvas c) {
        paint.setColor(Color.rgb(60, 200, 90));
        for (int b = 0; b < 3; b++) {
            float bx = bunkerX(b);
            for (int r = 0; r < BR; r++)
                for (int col = 0; col < BC; col++)
                    if (bunker[b][r][col])
                        c.drawRect(bx + col * BCELL, bunkerY + r * BCELL,
                                bx + (col + 1) * BCELL, bunkerY + (r + 1) * BCELL, paint);
        }
    }

    private void drawShip(Canvas c, float x, float y) {
        paint.setColor(Color.rgb(80, 255, 120));
        c.drawRect(x - 12, y, x + 12, y + 8, paint);
        c.drawRect(x - 8, y - 4, x + 8, y, paint);
        c.drawRect(x - 2, y - 9, x + 2, y - 4, paint);
    }

    private void drawUfo(Canvas c) {
        paint.setColor(Color.rgb(255, 80, 80));
        c.drawRect(ufoX - 8, 19, ufoX + 8, 25, paint);
        c.drawRect(ufoX - 12, 23, ufoX + 12, 28, paint);
        c.drawRect(ufoX - 4, 16, ufoX + 4, 19, paint);
        paint.setColor(Color.rgb(255, 240, 120));
        for (int i = -1; i <= 1; i++) c.drawRect(ufoX + i * 7 - 1.5f, 24, ufoX + i * 7 + 1.5f, 26.5f, paint);
    }

    private void drawHud(Canvas c) {
        paint.setFakeBoldText(true);
        paint.setTextSize(13);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("SCORE " + score, 6, 13, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.rgb(150, 200, 255));
        c.drawText("WAVE " + level, VW / 2 + 20, 13, paint);
        // lives as little ships
        for (int i = 0; i < lives; i++) {
            float x = VW - 14 - i * 18, y = 9;
            paint.setColor(Color.rgb(80, 255, 120));
            c.drawRect(x - 6, y, x + 6, y + 4, paint);
            c.drawRect(x - 4, y - 2, x + 4, y, paint);
            c.drawRect(x - 1, y - 5, x + 1, y - 2, paint);
        }
        paint.setFakeBoldText(false);
    }

    private void drawMessages(Canvas c) {
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        if (state == READY) {
            text(c, "SPACE", VW / 2, H * 0.32f, 34, Color.rgb(120, 255, 90));
            text(c, "INVADERS", VW / 2, H * 0.32f + 32, 34, Color.rgb(90, 220, 255));
            text(c, "D-pad: move, center = fire", VW / 2, H * 0.62f, 15, Color.WHITE);
            text(c, "Touch: slide to move+fire", VW / 2, H * 0.62f + 18, 15, Color.WHITE);
            text(c, "Tap to start", VW / 2, H * 0.62f + 46, 17, Color.rgb(255, 220, 60));
            if (best > 0) text(c, "Best: " + best, VW / 2, H * 0.62f + 66, 13, Color.rgb(150, 200, 255));
        } else if (state == PAUSED) {
            text(c, "Paused", VW / 2, H * 0.45f, 30, Color.WHITE);
            text(c, "Tap to continue", VW / 2, H * 0.45f + 22, 15, Color.rgb(255, 220, 60));
        } else if (state == OVER) {
            text(c, "GAME OVER", VW / 2, H * 0.38f, 30, Color.rgb(255, 90, 90));
            text(c, "Score " + score + "   Best " + best, VW / 2, H * 0.38f + 26, 15, Color.WHITE);
            text(c, "Tap to play again", VW / 2, H * 0.38f + 50, 16, Color.rgb(255, 220, 60));
        } else if (banner > 0 && level > 1) {
            text(c, "Wave " + level + "!", VW / 2, H * 0.5f, 28, Color.rgb(255, 220, 60));
        }
        paint.setFakeBoldText(false);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color) {
        paint.setTextSize(size);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, size / 8));
        paint.setColor(Color.BLACK);
        c.drawText(s, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }
}
