package com.nolan.plantas;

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
 * Plants vs Zombies clone. Fixed 240x360 world scaled to the screen.
 * Touch: tap a card then a lawn tile, tap suns to collect. D-pad: move cursor, centre = plant/collect,
 * Menu/Search/Volume = change selected card.
 */
public class PlantasView extends View {
    private static final int TITLE = 0, PLAY = 1, WON = 2, LOST = 3;
    private static final int FRAME_MS = 33;
    private static final float DT = 0.033f;
    private static final float W = 240, H = 360;
    private static final int ROWS = 5, COLS = 6;
    private static final float GX = 14, GY = 112, CW = 34, CH = 44;
    private static final int NL = 5;
    private static final int NP = 5, SHOVEL = 5, NCARD = 6;

    private static final String[] NAMES = {"Girassol", "Atiradora", "Noz", "Cereja-bomba", "Atiradora gelada", "Pá"};
    private static final int[] COST = {50, 100, 50, 150, 175};
    private static final float[] COOLDOWN = {4, 4, 12, 20, 6};
    private static final float[] PHP = {250, 250, 1600, 250, 250};
    private static final float[] ZHP = {200, 420, 800};
    private static final int MAXZ = 48, MAXPEA = 40, MAXSUN = 24;

    private final java.util.Random rnd = new java.util.Random();

    private int state = TITLE;
    private int level, sel;
    private int stateT;
    private float time;

    // plants
    private final int[][] ptype = new int[ROWS][COLS];
    private final float[][] php = new float[ROWS][COLS];
    private final float[][] ptimer = new float[ROWS][COLS];
    private final float[][] exT = new float[ROWS][COLS];
    // zombies
    private final boolean[] zAlive = new boolean[MAXZ];
    private final int[] zRow = new int[MAXZ], zType = new int[MAXZ];
    private final float[] zx = new float[MAXZ], zhp = new float[MAXZ], zSlow = new float[MAXZ], zPh = new float[MAXZ];
    private final boolean[] zEat = new boolean[MAXZ];
    // peas
    private final boolean[] pAlive = new boolean[MAXPEA];
    private final int[] pRow = new int[MAXPEA];
    private final boolean[] pIce = new boolean[MAXPEA];
    private final float[] px = new float[MAXPEA];
    // suns
    private final boolean[] sAlive = new boolean[MAXSUN];
    private final float[] sx = new float[MAXSUN], sy = new float[MAXSUN], sty = new float[MAXSUN], sLife = new float[MAXSUN];
    private final int[] sVal = new int[MAXSUN];
    // mowers: state 0 idle, 1 running, 2 gone
    private final int[] mState = new int[ROWS];
    private final float[] mx = new float[ROWS];

    private int sun, tool = -1;
    private final float[] cd = new float[NP];
    private int total, spawned, killed;
    private int[] queue = new int[64];
    private float spawnT, skyT;
    private String msg = "";
    private float msgT;
    private int curR = 2, curC = 0;
    private boolean cursorOn;

    private float scale = 1, ox = 0, oy = 0;
    private boolean paused;
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final SharedPreferences prefs;
    private final float[] cosT = new float[8], sinT = new float[8];

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            step();
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public PlantasView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("plantas", Context.MODE_PRIVATE);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 8; i++) {
            cosT[i] = (float) Math.cos(i * Math.PI / 4);
            sinT[i] = (float) Math.sin(i * Math.PI / 4);
        }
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
        scale = Math.min(nw / W, nh / H);
        ox = (nw - W * scale) / 2f;
        oy = (nh - H * scale) / 2f;
    }

    // ------------------------------------------------------------------ game logic

    private int unlocked() { return Math.min(NL, prefs.getInt("unlocked", 1)); }
    private int avail() { return level == 0 ? 3 : level == 1 ? 4 : 5; }

    private void startLevel(int l) {
        level = l;
        state = PLAY;
        stateT = 0;
        time = 0;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) { ptype[r][c] = -1; exT[r][c] = 0; }
            mState[r] = 0;
            mx[r] = 7;
        }
        for (int i = 0; i < MAXZ; i++) zAlive[i] = false;
        for (int i = 0; i < MAXPEA; i++) pAlive[i] = false;
        for (int i = 0; i < MAXSUN; i++) sAlive[i] = false;
        for (int i = 0; i < NP; i++) cd[i] = 0;
        sun = 100;
        tool = -1;
        total = 8 + 4 * l;
        spawned = 0;
        killed = 0;
        queue = new int[total + 4];
        for (int i = 0; i < queue.length; i++) {
            float r = rnd.nextFloat();
            float bucket = Math.max(0, (l - 1) * 0.12f);
            float cone = l * 0.15f;
            queue[i] = l == 0 ? 0 : r < bucket ? 2 : r < bucket + cone ? 1 : 0;
        }
        spawnT = l == 0 ? 25 : 18;
        skyT = 4;
        say("Plante o girassol primeiro!", 4);
        cursorOn = false;
    }

    private void say(String s, float t) { msg = s; msgT = t; }

    private void addSun(float x, float y, float ty, int v) {
        for (int i = 0; i < MAXSUN; i++) {
            if (!sAlive[i]) {
                sAlive[i] = true; sx[i] = x; sy[i] = y; sty[i] = ty; sLife[i] = 10; sVal[i] = v;
                return;
            }
        }
    }

    private void spawnZombie() {
        int t = queue[Math.min(spawned, queue.length - 1)];
        spawned++;
        for (int i = 0; i < MAXZ; i++) {
            if (!zAlive[i]) {
                zAlive[i] = true;
                zRow[i] = rnd.nextInt(ROWS);
                zType[i] = t;
                zx[i] = W + 10 + rnd.nextInt(12);
                zhp[i] = ZHP[t];
                zSlow[i] = 0;
                zPh[i] = rnd.nextFloat() * 6;
                zEat[i] = false;
                return;
            }
        }
    }

    private float cellX(int c) { return GX + c * CW + CW / 2; }
    private float cellY(int r) { return GY + r * CH + CH / 2; }

    private boolean zombieAhead(int r, float x) {
        for (int i = 0; i < MAXZ; i++)
            if (zAlive[i] && zRow[i] == r && zx[i] > x - 6 && zx[i] < W + 4) return true;
        return false;
    }

    private void step() {
        stateT++;
        if (msgT > 0) msgT -= DT;
        if (state != PLAY) return;
        time += DT;

        // sun from the sky
        skyT -= DT;
        if (skyT <= 0) {
            skyT = 8 + rnd.nextFloat() * 3;
            float x = GX + 10 + rnd.nextInt((int) (COLS * CW - 20));
            addSun(x, 90, GY + 20 + rnd.nextInt((int) (ROWS * CH - 40)), 25);
        }
        // zombie spawning
        if (spawned < total) {
            spawnT -= DT;
            if (spawnT <= 0) {
                if (spawned == total / 2 && total > 8) {
                    say("Uma grande onda!", 3);
                    spawnZombie(); spawnZombie(); spawnZombie();
                } else {
                    if (spawned == 0) say("Os zumbis estão chegando!", 3);
                    spawnZombie();
                }
                spawnT = Math.max(5f, 13f - 1.5f * level) + rnd.nextFloat() * 3 - 1.5f;
            }
        }
        for (int i = 0; i < NP; i++) if (cd[i] > 0) cd[i] -= DT;

        // plants
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                if (exT[r][c] > 0) exT[r][c] -= DT;
                int t = ptype[r][c];
                if (t < 0) continue;
                float cx = cellX(c);
                if (t == 0) {
                    ptimer[r][c] -= DT;
                    if (ptimer[r][c] <= 0) {
                        ptimer[r][c] = 8;
                        addSun(cx + rnd.nextInt(10) - 5, cellY(r) - 10, cellY(r) + 8, 25);
                    }
                } else if (t == 1 || t == 4) {
                    if (ptimer[r][c] > 0) ptimer[r][c] -= DT;
                    if (ptimer[r][c] <= 0 && zombieAhead(r, cx)) {
                        ptimer[r][c] = 1.4f;
                        for (int i = 0; i < MAXPEA; i++) {
                            if (!pAlive[i]) { pAlive[i] = true; pRow[i] = r; px[i] = cx + 12; pIce[i] = t == 4; break; }
                        }
                    }
                } else if (t == 3) {
                    ptimer[r][c] -= DT;
                    if (ptimer[r][c] <= 0) explode(r, c);
                }
            }
        }

        // zombies
        for (int i = 0; i < MAXZ; i++) {
            if (!zAlive[i]) continue;
            int r = zRow[i];
            if (zSlow[i] > 0) zSlow[i] -= DT;
            float speed = (8f + level * 0.8f) * (zSlow[i] > 0 ? 0.5f : 1f);
            zPh[i] += DT * (zSlow[i] > 0 ? 3 : 6);
            int c = (int) Math.floor((zx[i] - 6 - GX) / CW);
            zEat[i] = false;
            if (c >= 0 && c < COLS && ptype[r][c] >= 0 && zx[i] < W) {
                zEat[i] = true;
                php[r][c] -= 40 * DT * (zSlow[i] > 0 ? 0.5f : 1f);
                if (php[r][c] <= 0) ptype[r][c] = -1;
            } else {
                zx[i] -= speed * DT;
            }
            if (zx[i] - 6 < GX - 2 && mState[r] == 0) mState[r] = 1;
            if (zx[i] < -8) { state = LOST; stateT = 0; return; }
        }

        // lawn mowers
        for (int r = 0; r < ROWS; r++) {
            if (mState[r] != 1) continue;
            mx[r] += 200 * DT;
            for (int i = 0; i < MAXZ; i++)
                if (zAlive[i] && zRow[i] == r && Math.abs(zx[i] - mx[r]) < 14) zhp[i] = 0;
            if (mx[r] > W + 10) mState[r] = 2;
        }

        // peas
        for (int p = 0; p < MAXPEA; p++) {
            if (!pAlive[p]) continue;
            px[p] += 110 * DT;
            if (px[p] > W) { pAlive[p] = false; continue; }
            for (int i = 0; i < MAXZ; i++) {
                if (zAlive[i] && zRow[i] == pRow[p] && px[p] > zx[i] - 7 && px[p] < zx[i] + 7) {
                    zhp[i] -= 20;
                    if (pIce[p]) zSlow[i] = 3;
                    pAlive[p] = false;
                    break;
                }
            }
        }

        // deaths
        for (int i = 0; i < MAXZ; i++) {
            if (zAlive[i] && zhp[i] <= 0) { zAlive[i] = false; killed++; }
        }

        // suns
        for (int i = 0; i < MAXSUN; i++) {
            if (!sAlive[i]) continue;
            if (sy[i] < sty[i]) sy[i] += 30 * DT;
            else { sLife[i] -= DT; if (sLife[i] <= 0) sAlive[i] = false; }
        }

        if (spawned >= total && killed >= spawned) {
            state = WON; stateT = 0;
            if (unlocked() < level + 2)
                prefs.edit().putInt("unlocked", Math.min(NL, level + 2)).commit();
        }
    }

    private void explode(int r, int c) {
        ptype[r][c] = -1;
        exT[r][c] = 0.5f;
        float x0 = cellX(c) - CW * 1.5f, x1 = cellX(c) + CW * 1.5f;
        for (int i = 0; i < MAXZ; i++) {
            if (zAlive[i] && Math.abs(zRow[i] - r) <= 1 && zx[i] > x0 && zx[i] < x1) zhp[i] -= 1800;
        }
    }

    private boolean collectSunNear(float x, float y, float rad) {
        boolean got = false;
        for (int i = 0; i < MAXSUN; i++) {
            if (sAlive[i] && Math.abs(sx[i] - x) < rad && Math.abs(sy[i] - y) < rad) {
                sAlive[i] = false;
                sun += sVal[i];
                got = true;
            }
        }
        return got;
    }

    private void useTool(int r, int c, boolean keep) {
        if (tool < 0) { say("Escolha uma planta", 2); return; }
        if (tool == SHOVEL) {
            if (ptype[r][c] >= 0) ptype[r][c] = -1;
            if (!keep) tool = -1;
            return;
        }
        if (ptype[r][c] >= 0) return;
        if (cd[tool] > 0) { say("Ainda recarregando...", 1.5f); return; }
        if (sun < COST[tool]) { say("Sol insuficiente!", 1.5f); return; }
        sun -= COST[tool];
        cd[tool] = COOLDOWN[tool];
        ptype[r][c] = tool;
        php[r][c] = PHP[tool];
        ptimer[r][c] = tool == 0 ? 5 : tool == 3 ? 1.1f : 0;
        if (!keep) tool = -1;
    }

    private void selectTool(int t) {
        if (t == tool) { tool = -1; return; }
        if (t < NP && t >= avail()) { say("Bloqueada! Vença mais fases.", 2); return; }
        tool = t;
    }

    private void cycleTool(int dir) {
        int t = tool;
        for (int k = 0; k < NCARD + 1; k++) {
            t += dir;
            if (t >= NCARD) t = 0;
            if (t < 0) t = NCARD - 1;
            if (t == SHOVEL || t < avail()) { tool = t; return; }
        }
    }

    // ------------------------------------------------------------------ input

    private float wx(float x) { return (x - ox) / scale; }
    private float wy(float y) { return (y - oy) / scale; }

    private float btnX(int i) { return 20 + (i % 3) * 68; }
    private float btnY(int i) { return 150 + (i / 3) * 72; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = wx(e.getX()), y = wy(e.getY());
        cursorOn = false;
        if (state == TITLE) {
            for (int i = 0; i < NL; i++) {
                if (x >= btnX(i) && x < btnX(i) + 56 && y >= btnY(i) && y < btnY(i) + 56 && i < unlocked()) startLevel(i);
            }
        } else if (state == PLAY) {
            if (collectSunNear(x, y, 20)) return true;
            if (y >= 30 && y < 80) {
                int i = (int) (x / 40);
                if (i >= 0 && i < NCARD) selectTool(i);
            } else if (x >= GX && x < GX + COLS * CW && y >= GY && y < GY + ROWS * CH) {
                useTool((int) ((y - GY) / CH), (int) ((x - GX) / CW), false);
            }
        } else if (stateT > 15) {
            endScreen();
        }
        return true;
    }

    private void endScreen() {
        if (state == WON && level + 1 < NL) startLevel(level + 1);
        else if (state == LOST) startLevel(level);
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
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_VOLUME_UP:
                if (state == PLAY) cycleTool(1);
                return true;
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                if (state == PLAY) cycleTool(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: moveCursor(0, -1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: moveCursor(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: moveCursor(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: moveCursor(1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (state == TITLE) { if (sel < unlocked()) startLevel(sel); }
                else if (state == PLAY) {
                    cursorOn = true;
                    if (!collectSunNear(cellX(curC), cellY(curR), 22)) useTool(curR, curC, true);
                } else if (stateT > 15) endScreen();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    private void moveCursor(int dr, int dc) {
        if (state == TITLE) {
            sel = Math.max(0, Math.min(NL - 1, sel + dc + dr * 3));
            return;
        }
        cursorOn = true;
        curR = Math.max(0, Math.min(ROWS - 1, curR + dr));
        curC = Math.max(0, Math.min(COLS - 1, curC + dc));
    }

    // ------------------------------------------------------------------ drawing

    private void fill(int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(color); }
    private void stroke(int color, float w) { paint.setStyle(Paint.Style.STROKE); paint.setColor(color); paint.setStrokeWidth(w); }

    private void text(Canvas c, String s, float x, float y, float size, int color) {
        fill(color);
        paint.setTextSize(size);
        c.drawText(s, x, y, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF000000);
        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);
        c.clipRect(0, 0, W, H);
        if (state == TITLE) drawTitle(c); else drawGame(c);
        c.restore();
    }

    private void drawTitle(Canvas c) {
        fill(0xFF7cb342); c.drawRect(0, 0, W, H, paint);
        fill(0xFF558b2f); c.drawRect(0, 250, W, H, paint);
        text(c, "Plantas", W / 2, 50, 34, 0xFF1b5e20);
        text(c, "vs Zumbis", W / 2, 88, 30, 0xFF33691e);
        text(c, "Escolha a fase", W / 2, 130, 14, 0xFFffffff);
        int un = unlocked();
        for (int i = 0; i < NL; i++) {
            float bx = btnX(i), by = btnY(i);
            rect.set(bx, by, bx + 56, by + 56);
            fill(i < un ? 0xFFfff176 : 0xFF6d6d6d);
            c.drawRoundRect(rect, 8, 8, paint);
            stroke(i == sel ? 0xFFd50000 : 0xFF3e2723, i == sel ? 4 : 2);
            c.drawRoundRect(rect, 8, 8, paint);
            text(c, i < un ? String.valueOf(i + 1) : "?", bx + 28, by + 38, 26, 0xFF3e2723);
        }
        c.save(); c.translate(40, 318); c.scale(1.2f, 1.2f); drawPlant(c, 0, 0, 0, 1, time); c.restore();
        c.save(); c.translate(190, 336); drawZombie(c, 1, 0, 0); c.restore();
        time += DT;
        text(c, "Toque numa fase", W / 2, 350, 11, 0xFFffffff);
    }

    private void drawGame(Canvas c) {
        // background and lawn
        fill(0xFF2e4a22); c.drawRect(0, 0, W, H, paint);
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                fill(((r + col) & 1) == 0 ? 0xFF8bc34a : 0xFF7cb342);
                c.drawRect(GX + col * CW, GY + r * CH, GX + (col + 1) * CW, GY + (r + 1) * CH, paint);
            }
            fill(0xFF7cb342);
            c.drawRect(GX + COLS * CW, GY + r * CH, W, GY + (r + 1) * CH, paint);
            fill(0xFF689f38);
            c.drawRect(0, GY + r * CH, GX, GY + (r + 1) * CH, paint);
        }
        // mowers
        for (int r = 0; r < ROWS; r++) {
            if (mState[r] == 2) continue;
            float y = cellY(r) + 8;
            fill(0xFFd32f2f); c.drawRect(mx[r] - 6, y - 7, mx[r] + 6, y + 3, paint);
            fill(0xFF212121); c.drawCircle(mx[r] - 4, y + 4, 3, paint); c.drawCircle(mx[r] + 4, y + 4, 3, paint);
        }
        // cursor
        if (cursorOn) {
            stroke(0xFFffffff, 2);
            c.drawRect(GX + curC * CW + 1, GY + curR * CH + 1, GX + (curC + 1) * CW - 1, GY + (curR + 1) * CH - 1, paint);
        }
        // plants, zombies by row
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                if (ptype[r][col] >= 0) {
                    float s = 1;
                    if (ptype[r][col] == 3) s = 1 + (1.1f - Math.max(0, ptimer[r][col])) * 0.35f;
                    drawPlant(c, ptype[r][col], cellX(col), cellY(r), s, time * 4 + r + col, php[r][col] / PHP[ptype[r][col]]);
                }
            }
            for (int i = 0; i < MAXZ; i++) {
                if (zAlive[i] && zRow[i] == r) {
                    c.save();
                    c.translate(zx[i], cellY(r) + 18);
                    c.scale(0.85f, 0.85f);
                    drawZombie(c, zType[i], zPh[i], zEat[i] ? 1 : 0);
                    if (zSlow[i] > 0) { fill(0x554fc3f7); c.drawRect(-10, -40, 8, 0, paint); }
                    c.restore();
                }
            }
        }
        for (int p = 0; p < MAXPEA; p++) {
            if (!pAlive[p]) continue;
            fill(pIce[p] ? 0xFF81d4fa : 0xFF4caf50);
            c.drawCircle(px[p], cellY(pRow[p]) - 6, 4, paint);
        }
        // explosions
        for (int r = 0; r < ROWS; r++) {
            for (int col = 0; col < COLS; col++) {
                if (exT[r][col] > 0) {
                    float k = 1 - exT[r][col] / 0.5f;
                    fill(0xAAff9800); c.drawCircle(cellX(col), cellY(r), 20 + k * 40, paint);
                    fill(0xCCffeb3b); c.drawCircle(cellX(col), cellY(r), 10 + k * 25, paint);
                }
            }
        }
        // suns
        for (int i = 0; i < MAXSUN; i++) {
            if (!sAlive[i]) continue;
            if (sLife[i] < 3 && ((int) (sLife[i] * 6) & 1) == 0) continue;
            drawSun(c, sx[i], sy[i], 9);
        }
        drawHud(c);
        if (state == WON || state == LOST) {
            fill(0xAA000000); c.drawRect(0, 120, W, 240, paint);
            if (state == WON) {
                text(c, "Você venceu!", W / 2, 165, 26, 0xFFffeb3b);
                text(c, level + 1 < NL ? "Toque: próxima fase" : "Toque para voltar", W / 2, 205, 14, 0xFFffffff);
            } else {
                text(c, "Os zumbis chegaram!", W / 2, 165, 20, 0xFFff5252);
                text(c, "Toque para tentar de novo", W / 2, 205, 14, 0xFFffffff);
            }
        }
    }

    private void drawHud(Canvas c) {
        fill(0xFF3e2723); c.drawRect(0, 0, W, 28, paint);
        drawSun(c, 14, 14, 9);
        text(c, String.valueOf(sun), 44, 20, 16, 0xFFffffff);
        // progress
        rect.set(80, 9, 190, 19);
        fill(0xFF1b1b1b); c.drawRoundRect(rect, 4, 4, paint);
        float f = total == 0 ? 0 : Math.min(1f, killed / (float) total);
        if (f > 0) { rect.set(80, 9, 80 + 110 * f, 19); fill(0xFF9ccc65); c.drawRoundRect(rect, 4, 4, paint); }
        text(c, "Fase " + (level + 1), 215, 20, 13, 0xFFffffff);
        // cards
        for (int i = 0; i < NCARD; i++) {
            float x = i * 40;
            boolean locked = i < NP && i >= avail();
            fill(i == tool ? 0xFFfff59d : 0xFFd7ccc8);
            c.drawRect(x + 1, 30, x + 39, 80, paint);
            stroke(i == tool ? 0xFFd50000 : 0xFF5d4037, i == tool ? 3 : 1);
            c.drawRect(x + 1, 30, x + 39, 80, paint);
            if (i == SHOVEL) {
                stroke(0xFF5d4037, 3); c.drawLine(x + 14, 44, x + 26, 66, paint);
                fill(0xFF90a4ae); c.drawRect(x + 22, 62, x + 32, 72, paint);
                text(c, "Pá", x + 20, 78, 9, 0xFF3e2723);
            } else {
                c.save(); c.translate(x + 20, 56); c.scale(0.55f, 0.55f);
                drawPlant(c, i, 0, 0, 1, 0, 1);
                c.restore();
                text(c, String.valueOf(COST[i]), x + 20, 78, 11, sun >= COST[i] ? 0xFF3e2723 : 0xFFc62828);
                if (cd[i] > 0) {
                    fill(0xAA000000);
                    c.drawRect(x + 2, 31, x + 38, 31 + 48 * Math.min(1, cd[i] / COOLDOWN[i]), paint);
                }
            }
            if (locked) { fill(0xCC000000); c.drawRect(x + 1, 30, x + 39, 80, paint); text(c, "?", x + 20, 62, 22, 0xFFffffff); }
        }
        // message band
        String m = msgT > 0 ? msg : tool >= 0 ? NAMES[tool] + (tool < NP ? " - " + COST[tool] : "") : "";
        text(c, m, W / 2, 100, 13, 0xFFffffff);
        text(c, "Menu: trocar planta", W / 2, 352, 10, 0xFFa5d6a7);
    }

    private void drawSun(Canvas c, float x, float y, float r) {
        fill(0x66ffeb3b); c.drawCircle(x, y, r + 4, paint);
        fill(0xFFffd600); c.drawCircle(x, y, r, paint);
        fill(0xFFffee58); c.drawCircle(x - 2, y - 2, r * 0.55f, paint);
    }

    private void drawPlant(Canvas c, int t, float cx, float cy, float s, float anim) {
        drawPlant(c, t, cx, cy, s, anim, 1);
    }

    private void drawPlant(Canvas c, int t, float cx, float cy, float s, float anim, float hp) {
        c.save();
        c.translate(cx, cy);
        c.scale(s, s);
        float sway = (float) Math.sin(anim) * 1.2f;
        if (t == 0) {
            stroke(0xFF2e7d32, 3); c.drawLine(0, 18, sway, 2, paint);
            fill(0xFF43a047); c.drawOval(rectSet(2, 10, 12, 15), paint);
            for (int i = 0; i < 8; i++) { fill(0xFFffd600); c.drawCircle(sway + cosT[i] * 9, -4 + sinT[i] * 9, 4.5f, paint); }
            fill(0xFF6d4c41); c.drawCircle(sway, -4, 6.5f, paint);
            fill(0xFF000000); c.drawCircle(sway - 2, -5, 1, paint); c.drawCircle(sway + 2, -5, 1, paint);
        } else if (t == 1 || t == 4) {
            boolean ice = t == 4;
            stroke(0xFF2e7d32, 3); c.drawLine(0, 18, sway, 4, paint);
            fill(0xFF43a047); c.drawOval(rectSet(-12, 10, -2, 15), paint);
            fill(ice ? 0xFF4fc3f7 : 0xFF66bb6a); c.drawCircle(sway - 1, -4, 9, paint);
            fill(ice ? 0xFF29b6f6 : 0xFF43a047); c.drawRect(sway + 6, -8, sway + 15, -1, paint);
            fill(0xFF1b3a1b); c.drawCircle(sway + 15, -4.5f, 3, paint);
            fill(0xFFffffff); c.drawCircle(sway - 2, -7, 2.5f, paint);
            fill(0xFF000000); c.drawCircle(sway - 1, -7, 1.2f, paint);
        } else if (t == 2) {
            fill(0xFFa1887f); c.drawOval(rectSet(-12, -16, 12, 17), paint);
            stroke(0xFF6d4c41, 1.5f); c.drawOval(rectSet(-12, -16, 12, 17), paint);
            fill(0xFFffffff); c.drawCircle(-4, -4, 3, paint); c.drawCircle(4, -4, 3, paint);
            fill(0xFF000000); c.drawCircle(-4, -4, 1.3f, paint); c.drawCircle(4, -4, 1.3f, paint);
            stroke(0xFF3e2723, 1.5f); c.drawLine(-3, 5, 3, 5, paint);
            if (hp < 0.66f) { stroke(0xFF3e2723, 1.5f); c.drawLine(-6, -14, -2, -9, paint); }
            if (hp < 0.33f) { stroke(0xFF3e2723, 1.5f); c.drawLine(6, 14, 2, 8, paint); c.drawLine(8, -8, 4, -3, paint); }
        } else if (t == 3) {
            stroke(0xFF2e7d32, 2); c.drawLine(-7, 2, 0, -14, paint); c.drawLine(7, 2, 0, -14, paint);
            fill(0xFF43a047); c.drawOval(rectSet(0, -18, 10, -12), paint);
            fill(0xFFd32f2f); c.drawCircle(-8, 6, 9, paint); c.drawCircle(8, 6, 9, paint);
            fill(0xFFef9a9a); c.drawCircle(-11, 3, 2.5f, paint); c.drawCircle(5, 3, 2.5f, paint);
            fill(0xFF000000); c.drawCircle(-9, 7, 1.3f, paint); c.drawCircle(-5, 7, 1.3f, paint);
            c.drawCircle(5, 7, 1.3f, paint); c.drawCircle(9, 7, 1.3f, paint);
        }
        c.restore();
    }

    private RectF rectSet(float l, float t, float r, float b) { rect.set(l, t, r, b); return rect; }

    /** Draws a zombie with feet at (0,0). */
    private void drawZombie(Canvas c, int type, float ph, int eating) {
        float bob = (float) Math.sin(ph) * 2;
        float leg = (float) Math.sin(ph) * 3;
        fill(0xFF455a64);
        c.drawRect(-6 + leg, -12, -1 + leg, 0, paint);
        c.drawRect(1 - leg, -12, 6 - leg, 0, paint);
        fill(0xFF607d8b); c.drawRect(-6, -26, 6, -11, paint);
        fill(0xFFc62828); c.drawRect(-1, -25, 1, -16, paint);
        float armY = eating == 1 ? (float) Math.sin(ph * 2) * 3 : bob * 0.5f;
        stroke(0xFF9ccc65, 3); c.drawLine(-4, -23, -15, -21 + armY, paint);
        c.drawLine(-4, -20, -14, -17 - armY, paint);
        fill(0xFF9ccc65); c.drawCircle(-1, -32, 7, paint);
        fill(0xFFffffff); c.drawCircle(-4, -33, 2.4f, paint); c.drawCircle(1.5f, -33, 2.4f, paint);
        fill(0xFF000000); c.drawCircle(-4.5f, -33, 1.1f, paint); c.drawCircle(1, -33, 1.1f, paint);
        stroke(0xFF33691e, 1); c.drawLine(-4, -28, 1, -28, paint);
        if (type == 1) {
            path.reset(); path.moveTo(-7, -36); path.lineTo(5, -36); path.lineTo(-1, -51); path.close();
            fill(0xFFef6c00); c.drawPath(path, paint);
            fill(0xFFffffff); c.drawRect(-6, -38, 4, -36, paint);
        } else if (type == 2) {
            fill(0xFF9e9e9e); c.drawRect(-7, -46, 5, -36, paint);
            fill(0xFF757575); c.drawRect(-8, -38, 6, -35, paint);
        }
    }
}
