package com.nolan.riverraid;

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
import java.util.Random;

/**
 * River Raid style shooter. The world is a fixed 240x360 "screen" scaled to fit the device. The river is generated
 * row by row (RH pixels tall) into a ring buffer as the plane flies up it.
 */
public class RiverView extends View {
    private static final int TITLE = 0, PLAY = 1, OVER = 2;
    private static final int FRAME_MS = 33;

    private static final float W = 240, H = 360, DASH = 330, PY = 280, RH = 6;
    private static final int CAP = 160, SECLEN = 150;
    private static final int SHIP = 0, HELI = 1, JET = 2, FUEL = 3, BRIDGE = 4;

    private static class Ent {
        int type, anim;
        float x, wy, vx, w, h, minX, maxX;
        boolean active;
    }

    private static class Bullet {
        float x, sy;
    }

    private static class Expl {
        float x, wy;
        int life;
    }

    private final ArrayList<Ent> ents = new ArrayList<Ent>();
    private final ArrayList<Bullet> bullets = new ArrayList<Bullet>();
    private final ArrayList<Expl> expls = new ArrayList<Expl>();
    private final Random rnd = new Random();

    // river rows (ring buffer): bank positions and island span (IL < 0 = no island)
    private final float[] L = new float[CAP], R = new float[CAP], IL = new float[CAP], IR = new float[CAP];
    private int genR, secRow, bridgeRows, island, tgtRows, rowsSinceFuel;
    private float curC, curW, tgtC, tgtW, islHalf;

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE;
    private int frame, score, best, lives, level, nextLife, fireCd, deathT, invuln, overT, msgT, lowT;
    private float dist, spd, px, fuel;
    private boolean dying, touching, keyUp, keyDown, keyFire;
    private int keyDir;
    private float tx, ty;
    private boolean paused;
    private String msgS = "";

    private final Paint paint = new Paint();
    private final Path path = new Path();
    private final RectF rect = new RectF();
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

    public RiverView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("riverraid", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        setFocusable(true);
        setFocusableInTouchMode(true);
        initWorld();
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
        sw = nw; sh = nh;
        scale = Math.min(nw / W, nh / H);
        ox = (nw - W * scale) / 2f;
        oy = (nh - H * scale) / 2f;
    }

    // ------------------------------------------------------------------ river generation

    private void initWorld() {
        ents.clear(); bullets.clear(); expls.clear();
        genR = 0; secRow = 0; bridgeRows = 0; island = 0; tgtRows = 0; rowsSinceFuel = 0;
        curC = W / 2; curW = 140; tgtC = curC; tgtW = curW;
        dist = 0;
        ensureRows();
    }

    private void ensureRows() {
        while (genR * RH <= dist + H + 80) {
            genRow();
            genR++;
        }
    }

    private float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private void genRow() {
        int r = genR, i = r % CAP;
        boolean bridgeZone = false;
        if (bridgeRows > 0) {
            bridgeRows--;
            bridgeZone = true;
        } else if (secRow >= SECLEN) {
            bridgeRows = 2;
            bridgeZone = true;
            secRow = 0;
            island = 0;
            Ent b = new Ent();
            b.type = BRIDGE; b.x = W / 2; b.wy = (r + 1.5f) * RH; b.w = W; b.h = 3 * RH;
            ents.add(b);
        } else {
            secRow++;
        }
        if (!bridgeZone) {
            if (island > 0) {
                island--;
            } else {
                if (tgtRows <= 0) {
                    tgtC = 70 + rnd.nextFloat() * 100;
                    tgtW = 90 + rnd.nextFloat() * 110;
                    tgtRows = 8 + rnd.nextInt(18);
                }
                tgtRows--;
                curC += clamp(tgtC - curC, -1.6f, 1.6f);
                curW += clamp(tgtW - curW, -1.6f, 1.6f);
                if (curC - curW / 2 < 8) curC = 8 + curW / 2;
                if (curC + curW / 2 > W - 8) curC = W - 8 - curW / 2;
                if (secRow > 8 && secRow < SECLEN - 25 && curW > 140 && rnd.nextFloat() < 0.04f) {
                    island = 12 + rnd.nextInt(14);
                    islHalf = 10 + rnd.nextFloat() * 8;
                }
            }
        }
        L[i] = curC - curW / 2;
        R[i] = curC + curW / 2;
        IL[i] = IR[i] = -1;
        if (!bridgeZone && island > 0) {
            IL[i] = curC - islHalf;
            IR[i] = curC + islHalf;
        }

        if (!bridgeZone && island == 0 && r > 45 && secRow > 3 && secRow < SECLEN - 8) {
            rowsSinceFuel++;
            if (rowsSinceFuel >= 100 && (rnd.nextFloat() < 0.15f || rowsSinceFuel >= 130)) {
                rowsSinceFuel = 0;
                spawn(FUEL, r, i);
            } else if (rnd.nextFloat() < 0.05f + 0.008f * Math.min(level, 8)) {
                float t = rnd.nextFloat();
                spawn(t < 0.45f ? SHIP : (t < 0.8f || level < 1 ? HELI : JET), r, i);
            }
        }
    }

    private void spawn(int type, int r, int i) {
        Ent e = new Ent();
        e.type = type;
        e.wy = (r + 0.5f) * RH;
        if (type == SHIP) { e.w = 26; e.h = 10; }
        else if (type == HELI) { e.w = 20; e.h = 12; }
        else if (type == JET) { e.w = 20; e.h = 8; }
        else { e.w = 14; e.h = 22; }
        if (type == JET) {
            boolean left = rnd.nextBoolean();
            e.x = left ? -30 : W + 30;
            e.vx = left ? 2.6f : -2.6f;
        } else {
            e.minX = L[i] + e.w / 2 + 4;
            e.maxX = R[i] - e.w / 2 - 4;
            e.x = e.minX + rnd.nextFloat() * (e.maxX - e.minX);
            if (type == SHIP) e.vx = rnd.nextBoolean() ? 0.6f : -0.6f;
            else if (type == HELI) e.vx = rnd.nextBoolean() ? 0.9f : -0.9f;
        }
        ents.add(e);
    }

    private int rowIdx(float wy) {
        int r = (int) (wy / RH);
        if (r < 0) r = 0;
        if (r > genR - 1) r = genR - 1;
        return r % CAP;
    }

    private float sy(Ent e) {
        return H - (e.wy - dist);
    }

    // ------------------------------------------------------------------ game flow

    private void startGame() {
        score = 0; lives = 3; level = 0; nextLife = 3000; fuel = 100;
        dying = false; invuln = 60; fireCd = 0; msgT = 0;
        spd = 2f;
        initWorld();
        px = W / 2;
        state = PLAY;
    }

    private float baseSpeed() {
        return 1.8f + 0.15f * Math.min(level, 8);
    }

    private void die() {
        if (dying) return;
        dying = true;
        deathT = 50;
        addExpl(px, dist + H - PY);
        bullets.clear();
    }

    private void afterDeath() {
        lives--;
        dying = false;
        if (lives <= 0) {
            state = OVER;
            overT = 0;
            if (score > best) {
                best = score;
                prefs.edit().putInt("best", best).commit();
            }
            return;
        }
        // clear everything around the plane and put it back in mid-river
        float lo = dist - 60, hi = dist + H + 40;
        for (int i = ents.size() - 1; i >= 0; i--) {
            Ent e = ents.get(i);
            if (e.wy > lo && e.wy < hi) ents.remove(i);
        }
        int r = rowIdx(dist + H - PY);
        px = IL[r] >= 0 ? (L[r] + IL[r]) / 2 : (L[r] + R[r]) / 2;
        fuel = 100;
        invuln = 75;
    }

    private void addExpl(float x, float wy) {
        Expl x2 = new Expl();
        x2.x = x; x2.wy = wy; x2.life = 18;
        expls.add(x2);
    }

    private void addScore(int p) {
        score += p;
        if (score >= nextLife) {
            if (lives < 5) lives++;
            nextLife += 3000;
            msgS = "EXTRA LIFE!";
            msgT = 50;
        }
    }

    private void step() {
        frame++;
        for (int i = expls.size() - 1; i >= 0; i--) {
            if (--expls.get(i).life <= 0) expls.remove(i);
        }
        if (state == TITLE) {
            dist += 1.5f;
            ensureRows();
            updateEnts();
            return;
        }
        if (state == OVER) {
            overT++;
            return;
        }
        if (dying) {
            if (--deathT <= 0) afterDeath();
            return;
        }
        if (msgT > 0) msgT--;
        if (invuln > 0) invuln--;

        // steering
        float target = px;
        if (touching) target = tx;
        float dx = clamp(target - px, -5f, 5f);
        px = clamp(px + dx + keyDir * 4.5f, 8, W - 8);

        float mult = 1f;
        if (touching) {
            if (ty < 150) mult = 1.6f;
            else if (ty > 240) mult = 0.55f;
        }
        if (keyUp) mult = 1.6f;
        if (keyDown) mult = 0.55f;
        spd += (baseSpeed() * mult - spd) * 0.1f;
        dist += spd;
        ensureRows();

        fuel -= 0.085f;
        lowT = fuel < 25 ? lowT + 1 : 0;
        if (fuel <= 0) { fuel = 0; die(); return; }

        if (fireCd > 0) fireCd--;
        else if (keyFire && bullets.size() < 3) {
            Bullet b = new Bullet();
            b.x = px; b.sy = PY - 10;
            bullets.add(b);
            fireCd = 9;
        }

        updateEnts();
        moveBullets();
        if (!dying && invuln == 0) planeCollisions();
        if (!dying) refuel();
    }

    private void updateEnts() {
        for (int i = ents.size() - 1; i >= 0; i--) {
            Ent e = ents.get(i);
            float s = sy(e);
            if (s > H + 40) { ents.remove(i); continue; }
            e.anim++;
            if (e.type == SHIP || e.type == HELI) {
                if (s > -30) {
                    e.x += e.vx;
                    if (e.x < e.minX) { e.x = e.minX; e.vx = -e.vx; }
                    if (e.x > e.maxX) { e.x = e.maxX; e.vx = -e.vx; }
                }
            } else if (e.type == JET) {
                if (!e.active && s > -10) e.active = true;
                if (e.active) {
                    e.x += e.vx;
                    if (e.x < -45 || e.x > W + 45) ents.remove(i);
                }
            }
        }
    }

    private void moveBullets() {
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i);
            b.sy -= 9;
            if (b.sy < -10) { bullets.remove(i); continue; }
            int r = rowIdx(dist + H - b.sy);
            if (b.x < L[r] || b.x > R[r] || (IL[r] >= 0 && b.x > IL[r] && b.x < IR[r])) {
                bullets.remove(i);
                continue;
            }
            for (int j = ents.size() - 1; j >= 0; j--) {
                Ent e = ents.get(j);
                if (Math.abs(b.x - e.x) <= e.w / 2 + 2 && Math.abs(b.sy - sy(e)) <= e.h / 2 + 4) {
                    bullets.remove(i);
                    ents.remove(j);
                    addExpl(e.x, e.wy);
                    if (e.type == SHIP) addScore(30);
                    else if (e.type == HELI) addScore(60);
                    else if (e.type == JET) addScore(100);
                    else if (e.type == FUEL) addScore(80);
                    else {
                        addScore(500);
                        level++;
                        msgS = "BRIDGE DESTROYED!";
                        msgT = 60;
                    }
                    break;
                }
            }
        }
    }

    private void planeCollisions() {
        for (int k = -1; k <= 1; k++) {
            int r = rowIdx(dist + H - (PY + k * 6));
            if (px - 6 < L[r] || px + 6 > R[r] || (IL[r] >= 0 && px + 6 > IL[r] && px - 6 < IR[r])) {
                die();
                return;
            }
        }
        for (int j = ents.size() - 1; j >= 0; j--) {
            Ent e = ents.get(j);
            if (e.type == FUEL) continue;
            if (Math.abs(px - e.x) < 6 + e.w / 2 - 1 && Math.abs(PY - sy(e)) < 7 + e.h / 2 - 1) {
                if (e.type != BRIDGE) { ents.remove(j); addExpl(e.x, e.wy); }
                die();
                return;
            }
        }
    }

    private void refuel() {
        for (int j = ents.size() - 1; j >= 0; j--) {
            Ent e = ents.get(j);
            if (e.type == FUEL && Math.abs(px - e.x) < 6 + e.w / 2 && Math.abs(PY - sy(e)) < 7 + e.h / 2) {
                fuel = Math.min(100, fuel + 2f);
            }
        }
    }

    // ------------------------------------------------------------------ input

    private float wx(float x) { return (x - ox) / scale; }
    private float wy(float y) { return (y - oy) / scale; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        tx = wx(e.getX());
        ty = wy(e.getY());
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            touching = true;
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            touching = false;
            if (a == MotionEvent.ACTION_UP) {
                if (state == TITLE) startGame();
                else if (state == OVER && overT > 45) { state = TITLE; initWorld(); }
            }
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                if (state == TITLE) return super.onKeyDown(code, e);
                state = TITLE;
                initWorld();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: keyDir = -1; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: keyDir = 1; return true;
            case KeyEvent.KEYCODE_DPAD_UP: keyUp = true; return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: keyDown = true; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                keyFire = true;
                if (e.getRepeatCount() > 0) return true;
                if (state == TITLE) startGame();
                else if (state == OVER && overT > 45) { state = TITLE; initWorld(); }
                return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (keyDir < 0) keyDir = 0; return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (keyDir > 0) keyDir = 0; return true;
            case KeyEvent.KEYCODE_DPAD_UP: keyUp = false; return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: keyDown = false; return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: keyFire = false; return true;
        }
        return super.onKeyUp(code, e);
    }

    // ------------------------------------------------------------------ drawing

    private void fill(Canvas c, int color, float l, float t, float r, float b) {
        paint.setColor(color);
        c.drawRect(l, t, r, b, paint);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        paint.setTextSize(size);
        paint.setTextAlign(al);
        paint.setColor(0xFF000000);
        c.drawText(s, x + 1, y + 1, paint);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF000000);
        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);
        c.clipRect(0, 0, W, H);

        paint.setStyle(Paint.Style.FILL);
        fill(c, 0xFF2E7D32, 0, 0, W, H);
        drawRiver(c);
        for (int i = 0; i < ents.size(); i++) drawEnt(c, ents.get(i));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFF8D);
        for (int i = 0; i < bullets.size(); i++) {
            Bullet b = bullets.get(i);
            c.drawRect(b.x - 1.5f, b.sy - 4, b.x + 1.5f, b.sy + 4, paint);
        }
        if (state == PLAY && !dying && (invuln == 0 || (frame / 3) % 2 == 0)) drawPlane(c, px, PY, 1f);
        for (int i = 0; i < expls.size(); i++) {
            Expl x = expls.get(i);
            float s = H - (x.wy - dist);
            float t = 18 - x.life;
            paint.setColor(0xFFFF6F00);
            c.drawCircle(x.x, s, 4 + t * 1.2f, paint);
            paint.setColor(0xFFFFEB3B);
            c.drawCircle(x.x, s, 2 + t * 0.7f, paint);
        }

        if (state != TITLE) drawHud(c);
        if (state == TITLE) drawTitle(c);
        if (state == OVER) {
            fill(c, 0xAA000000, 0, 110, W, 230);
            text(c, "GAME OVER", W / 2, 150, 28, 0xFFFF5252, Paint.Align.CENTER);
            text(c, "Score " + score, W / 2, 180, 18, 0xFFFFFFFF, Paint.Align.CENTER);
            text(c, "Best " + best, W / 2, 202, 14, 0xFFFFD600, Paint.Align.CENTER);
            if (overT > 45) text(c, "Tap to continue", W / 2, 222, 12, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        c.restore();
    }

    private void drawRiver(Canvas c) {
        int r0 = (int) (dist / RH);
        int r1 = (int) ((dist + H) / RH);
        for (int r = r0; r <= r1 && r < genR; r++) {
            int i = r % CAP;
            float top = H - ((r + 1) * RH - dist);
            float bot = top + RH + 1;
            fill(c, 0xFF1565C0, L[i], top, R[i], bot);
            fill(c, 0xFFD7CCA0, L[i] - 3, top, L[i], bot);
            fill(c, 0xFFD7CCA0, R[i], top, R[i] + 3, bot);
            if (IL[i] >= 0) {
                fill(c, 0xFFD7CCA0, IL[i] - 3, top, IR[i] + 3, bot);
                fill(c, 0xFF2E7D32, IL[i], top, IR[i], bot);
            }
            // little darker blobs on the grass so the scrolling is visible
            if ((r * 7 + r / 5) % 11 == 0) {
                fill(c, 0xFF1B5E20, (r * 37) % 24, top, (r * 37) % 24 + 8, top + RH);
                fill(c, 0xFF1B5E20, W - 8 - (r * 53) % 24, top, W - (r * 53) % 24, top + RH);
            }
        }
    }

    private void drawEnt(Canvas c, Ent e) {
        float s = sy(e);
        if (s < -30 || s > H + 30) return;
        float x = e.x;
        paint.setStyle(Paint.Style.FILL);
        switch (e.type) {
            case BRIDGE:
                fill(c, 0xFF455A64, 0, s - 9, W, s + 9);
                fill(c, 0xFF78909C, 0, s - 9, W, s - 6);
                fill(c, 0xFF263238, 0, s + 6, W, s + 9);
                paint.setColor(0xFFFFEB3B);
                for (int k = 0; k < 12; k++) c.drawRect(k * 20 + 4, s - 1, k * 20 + 14, s + 1, paint);
                break;
            case SHIP:
                path.reset();
                path.moveTo(x - 13, s - 2); path.lineTo(x + 13, s - 2);
                path.lineTo(x + 9, s + 5); path.lineTo(x - 9, s + 5); path.close();
                paint.setColor(0xFF37474F);
                c.drawPath(path, paint);
                fill(c, 0xFFECEFF1, x - 5, s - 6, x + 5, s - 2);
                fill(c, 0xFFD32F2F, x - 2, s - 9, x + 2, s - 6);
                break;
            case HELI:
                paint.setColor(0xFFD32F2F);
                rect.set(x - 7, s - 4, x + 7, s + 5);
                c.drawRoundRect(rect, 4, 4, paint);
                float dir = e.vx >= 0 ? 1 : -1;
                fill(c, 0xFFD32F2F, dir > 0 ? x - 12 : x + 7, s - 2, dir > 0 ? x - 6 : x + 12, s);
                fill(c, 0xFFB3E5FC, x + dir * 2, s - 3, x + dir * 6, s + 1);
                paint.setColor(0xFF212121);
                float rl = (e.anim / 2) % 2 == 0 ? 11 : 6;
                c.drawRect(x - rl, s - 7, x + rl, s - 5, paint);
                c.drawRect(x - 6, s + 6, x + 6, s + 7, paint);
                break;
            case JET:
                float d = e.vx > 0 ? 1 : -1;
                path.reset();
                path.moveTo(x + d * 11, s);
                path.lineTo(x + d * 2, s - 3); path.lineTo(x - d * 4, s - 9); path.lineTo(x - d * 7, s - 9);
                path.lineTo(x - d * 5, s - 2); path.lineTo(x - d * 10, s - 3); path.lineTo(x - d * 10, s + 1);
                path.lineTo(x - d * 5, s + 2); path.lineTo(x - d * 7, s + 9); path.lineTo(x - d * 4, s + 9);
                path.lineTo(x + d * 2, s + 3); path.close();
                paint.setColor(0xFF8E24AA);
                c.drawPath(path, paint);
                break;
            case FUEL:
                fill(c, 0xFFD32F2F, x - 7, s - 11, x + 7, s + 11);
                fill(c, 0xFFFFFFFF, x - 7, s - 4, x + 7, s + 3);
                text(c, "F", x, s - 5, 9, 0xFFFFFFFF, Paint.Align.CENTER);
                text(c, "U", x, s + 2, 8, 0xFFD32F2F, Paint.Align.CENTER);
                text(c, "EL", x, s + 10, 8, 0xFFFFFFFF, Paint.Align.CENTER);
                break;
        }
    }

    private static final float[] PLANE = {0, -10, 3, -4, 11, 3, 11, 6, 3, 4, 3, 8, 6, 10, 0, 8};

    private void drawPlane(Canvas c, float x, float y, float s) {
        int n = PLANE.length / 2;
        path.reset();
        path.moveTo(x + PLANE[0] * s, y + PLANE[1] * s);
        for (int i = 1; i < n; i++) path.lineTo(x + PLANE[2 * i] * s, y + PLANE[2 * i + 1] * s);
        for (int i = n - 2; i >= 1; i--) path.lineTo(x - PLANE[2 * i] * s, y + PLANE[2 * i + 1] * s);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFD600);
        c.drawPath(path, paint);
        paint.setColor(0xFF263238);
        c.drawRect(x - 1.5f * s, y - 5 * s, x + 1.5f * s, y + 1 * s, paint);
    }

    private void drawHud(Canvas c) {
        text(c, "" + score, 6, 17, 15, 0xFFFFFFFF, Paint.Align.LEFT);
        for (int i = 0; i < lives; i++) drawPlane(c, W - 12 - i * 16, 12, 0.7f);
        fill(c, 0xFF37474F, 0, DASH, W, H);
        fill(c, 0xFF90A4AE, 0, DASH, W, DASH + 2);
        text(c, "FUEL", 6, 351, 12, 0xFFFFFFFF, Paint.Align.LEFT);
        fill(c, 0xFF000000, 44, 341, 196, 355);
        float f = fuel / 100f;
        fill(c, f < 0.25f ? 0xFFE53935 : (f < 0.5f ? 0xFFFFB300 : 0xFF43A047), 46, 343, 46 + 148 * f, 353);
        text(c, "E", 36, 351, 9, 0xFFFFFFFF, Paint.Align.RIGHT);
        text(c, "F", 204, 351, 9, 0xFFFFFFFF, Paint.Align.LEFT);
        if (fuel < 25 && (lowT / 6) % 2 == 0 && state == PLAY) {
            text(c, "LOW FUEL!", W / 2, 60, 18, 0xFFFF5252, Paint.Align.CENTER);
        }
        if (msgT > 0 && state == PLAY) {
            text(c, msgS, W / 2, 90, 16, 0xFFFFFFFF, Paint.Align.CENTER);
        }
    }

    private void drawTitle(Canvas c) {
        fill(c, 0x99000000, 0, 60, W, 300);
        text(c, "RIVER", W / 2, 110, 38, 0xFFFFD600, Paint.Align.CENTER);
        text(c, "RAID", W / 2, 148, 38, 0xFFFFD600, Paint.Align.CENTER);
        drawPlane(c, W / 2, 185, 2f);
        text(c, "Drag to steer. Middle button shoots!", W / 2, 225, 11, 0xFFFFFFFF, Paint.Align.CENTER);
        text(c, "Top = faster   Bottom = slower", W / 2, 241, 11, 0xFFFFFFFF, Paint.Align.CENTER);
        text(c, "Fly over FUEL. Shoot the bridges!", W / 2, 257, 11, 0xFFFFFFFF, Paint.Align.CENTER);
        if ((frame / 12) % 2 == 0) text(c, "TAP TO START", W / 2, 285, 16, 0xFF69F0AE, Paint.Align.CENTER);
        if (best > 0) text(c, "Best " + best, W / 2, 50, 14, 0xFFFFFFFF, Paint.Align.CENTER);
    }
}
