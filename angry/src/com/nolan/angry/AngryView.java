package com.nolan.angry;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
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
 * Slingshot game. Everything lives in a fixed 400x240 "world" that is scaled to fit the screen, so the
 * same code works on any resolution. Blocks and pigs are axis-aligned boxes with simple physics.
 */
public class AngryView extends View {
    private static final int MENU = 0, AIM = 1, FLY = 2, SETTLE = 3, WIN = 4, LOSE = 5;
    private static final int FRAME_MS = 33;

    private static final float WW = 400, WH = 240, GROUND = 200, G = 0.25f;
    private static final float SX = 62, SY = 156;          // sling pouch rest position
    private static final float BR = 7, MAXPULL = 45, POWER = 0.21f;
    private static final int LEVELS = 6, BIRDS = 5;
    private static final int WOOD = 0, GLASS = 1, STONE = 2, PIG = 3;

    private static class Body {
        int type;
        float x, y, w, h, vx, vy, hp, maxHp, mass;
    }

    private static class Puff {
        float x, y, vx, vy;
        int life, color;
    }

    private final ArrayList<Body> bodies = new ArrayList<Body>();
    private final ArrayList<Puff> puffs = new ArrayList<Puff>();

    private int sw = 320, sh = 240;
    private float scale = 0.8f, ox = 0, oy = 48;

    private int state = MENU;
    private int level, birdsLeft, pigs, frame, winT, waitT, flight, settle, stars;
    private float bx, by, bvx, bvy;                  // bird
    private boolean birdOnGround;
    private float pullX = SX, pullY = SY;
    private boolean pulling;
    private boolean paused;
    private final int[] best = new int[LEVELS];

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

    public AngryView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("angry", Context.MODE_PRIVATE);
        for (int i = 0; i < LEVELS; i++) best[i] = prefs.getInt("stars" + i, 0);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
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
        sw = nw; sh = nh;
        scale = Math.min(nw / WW, nh / WH);
        ox = (nw - WW * scale) / 2f;
        oy = nh - WH * scale;                        // keep the ground glued to the bottom
    }

    // ------------------------------------------------------------------ levels

    private void block(int type, float x, float y, float w, float h) {
        Body b = new Body();
        b.type = type; b.x = x; b.y = y; b.w = w; b.h = h;
        float density = 1f;
        if (type == WOOD) b.hp = 4f;
        else if (type == GLASS) { b.hp = 1.5f; density = 0.8f; }
        else if (type == STONE) { b.hp = 12f; density = 2.2f; }
        else { b.hp = 2f; }
        b.maxHp = b.hp;
        b.mass = w * h / 80f * density;
        bodies.add(b);
    }

    private void pig(float x, float y) {
        block(PIG, x, y, 15, 15);
    }

    /** A little house: two posts and a roof plank per floor. mask bit f = pig inside floor f, topPig = pig on the roof. */
    private void house(float x, int type, int floors, int mask, boolean topPig) {
        float y = GROUND;
        for (int f = 0; f < floors; f++) {
            float top = y - 26;
            block(type, x, top, 6, 26);
            block(type, x + 34, top, 6, 26);
            if ((mask & (1 << f)) != 0) pig(x + 12.5f, y - 15);
            block(type, x - 2, top - 6, 44, 6);
            y = top - 6;
        }
        if (topPig) pig(x + 12.5f, y - 15);
    }

    private void startLevel(int n) {
        level = n;
        bodies.clear();
        puffs.clear();
        switch (n) {
            case 0:
                house(290, WOOD, 1, 1, false);
                break;
            case 1:
                house(250, WOOD, 1, 1, false);
                house(320, WOOD, 1, 1, false);
                break;
            case 2:
                house(290, GLASS, 2, 3, false);
                pig(230, GROUND - 15);
                break;
            case 3:
                block(STONE, 232, GROUND - 48, 10, 48);
                house(285, WOOD, 2, 3, false);
                pig(350, GROUND - 15);
                break;
            case 4:
                house(235, WOOD, 1, 1, true);
                house(305, GLASS, 3, 4, true);
                pig(365, GROUND - 15);
                break;
            default:
                block(STONE, 225, GROUND - 40, 10, 40);
                house(260, WOOD, 2, 1, true);
                house(320, GLASS, 3, 2, false);
                block(STONE, 362, GROUND - 24, 24, 24);
                pig(366, GROUND - 39);
                break;
        }
        pigs = 0;
        for (Body b : bodies) if (b.type == PIG) pigs++;
        birdsLeft = BIRDS;
        frame = 0; winT = 0; waitT = 0;
        loadBird();
    }

    private void loadBird() {
        state = AIM;
        pulling = false;
        pullX = SX; pullY = SY;
        bx = SX; by = SY; bvx = bvy = 0;
    }

    // ------------------------------------------------------------------ physics

    private void damage(Body b, float d) {
        if (d > 3f) d = 3f;
        b.hp -= d;
    }

    private void groundClamp(Body b) {
        if (b.y + b.h > GROUND) {
            b.y = GROUND - b.h;
            if (b.vy > 2.5f) damage(b, (b.vy - 2.5f) * 0.35f);
            b.vy = 0;
            b.vx *= 0.8f;
        }
    }

    private void collide(Body a, Body b) {
        float ovx = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x);
        float ovy = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
        if (ovx <= 0 || ovy <= 0) return;
        float nx = 0, ny = 0, pen;
        if (ovy < ovx) {
            pen = ovy;
            ny = (a.y + a.h / 2 < b.y + b.h / 2) ? 1 : -1;
        } else {
            pen = ovx;
            nx = (a.x + a.w / 2 < b.x + b.w / 2) ? 1 : -1;
        }
        float im = 1f / a.mass, jm = 1f / b.mass, s = im + jm;
        a.x -= nx * pen * im / s; a.y -= ny * pen * im / s;
        b.x += nx * pen * jm / s; b.y += ny * pen * jm / s;

        float rel = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
        if (rel >= 0) return;
        float j = -1.05f * rel / s;
        a.vx -= j * im * nx; a.vy -= j * im * ny;
        b.vx += j * jm * nx; b.vy += j * jm * ny;
        float impact = -rel;
        if (impact > 2.2f) {
            float d = (impact - 2.2f) * 0.35f;
            damage(a, d);
            damage(b, d);
        }
        // friction along the contact
        float jt;
        if (ny != 0) {
            jt = (b.vx - a.vx) * 0.25f / s;
            a.vx += jt * im; b.vx -= jt * jm;
        } else {
            jt = (b.vy - a.vy) * 0.25f / s;
            a.vy += jt * im; b.vy -= jt * jm;
        }
    }

    private void birdHits(Body b) {
        float cx = Math.max(b.x, Math.min(bx, b.x + b.w));
        float cy = Math.max(b.y, Math.min(by, b.y + b.h));
        float dx = bx - cx, dy = by - cy;
        float d2 = dx * dx + dy * dy;
        if (d2 >= BR * BR) return;
        float d = (float) Math.sqrt(d2), nx, ny;
        if (d < 0.001f) {                            // centre is inside the box: push out the nearest side
            float l = bx - b.x, r = b.x + b.w - bx, t = by - b.y, bo = b.y + b.h - by;
            float m = Math.min(Math.min(l, r), Math.min(t, bo));
            nx = ny = 0;
            if (m == l) nx = -1; else if (m == r) nx = 1; else if (m == t) ny = -1; else ny = 1;
            d = -m;
        } else {
            nx = dx / d; ny = dy / d;
        }
        bx += nx * (BR - d); by += ny * (BR - d);
        float birdMass = 4f;
        float rel = (bvx - b.vx) * nx + (bvy - b.vy) * ny;
        if (rel >= 0) return;
        float s = 1f / birdMass + 1f / b.mass;
        float j = -1.3f * rel / s;
        bvx += j / birdMass * nx; bvy += j / birdMass * ny;
        b.vx -= j / b.mass * nx; b.vy -= j / b.mass * ny;
        float impact = -rel;
        if (impact > 1.5f) damage(b, (impact - 1.5f) * 0.5f);
        flight = Math.max(flight, 140);              // after a hit, don't let the bird linger forever
    }

    private void step() {
        frame++;
        stepBodies();
        if (state == FLY) stepBird();
        stepPuffs();

        if ((state == FLY || state == SETTLE) && pigs == 0) {
            if (++winT > 45) finish(true);
        }
        if (state == SETTLE) {
            waitT++;
            if (pigs > 0 && (waitT > 100 || (waitT > 15 && restless() < 0.2f))) {
                if (birdsLeft > 0) loadBird(); else finish(false);
            }
        }
    }

    private void finish(boolean won) {
        if (won) {
            stars = birdsLeft >= 3 ? 3 : birdsLeft >= 1 ? 2 : 1;
            if (stars > best[level]) {
                best[level] = stars;
                prefs.edit().putInt("stars" + level, stars).commit();
            }
            state = WIN;
        } else {
            state = LOSE;
        }
    }

    private float restless() {
        float m = 0;
        for (Body b : bodies) m = Math.max(m, Math.abs(b.vx) + Math.abs(b.vy));
        return m;
    }

    private void stepBodies() {
        int n = bodies.size();
        for (int i = 0; i < n; i++) {
            Body b = bodies.get(i);
            b.vy += G;
            b.x += b.vx;
            b.y += b.vy;
        }
        for (int it = 0; it < 4; it++) {
            for (int i = 0; i < n; i++) groundClamp(bodies.get(i));
            for (int i = 0; i < n; i++) {
                Body a = bodies.get(i);
                for (int j = i + 1; j < n; j++) collide(a, bodies.get(j));
            }
        }
        for (int i = 0; i < n; i++) groundClamp(bodies.get(i));

        for (int i = bodies.size() - 1; i >= 0; i--) {
            Body b = bodies.get(i);
            boolean gone = b.x > WW + 80 || b.x + b.w < -60;
            if (b.hp <= 0 || gone) {
                if (!gone) burst(b);
                if (b.type == PIG) pigs--;
                bodies.remove(i);
            }
        }
    }

    private void stepBird() {
        bvy += G;
        bx += bvx;
        by += bvy;
        flight++;
        for (int i = 0; i < bodies.size(); i++) birdHits(bodies.get(i));
        birdOnGround = false;
        if (by + BR > GROUND) {
            by = GROUND - BR;
            bvy = bvy > 1.5f ? -bvy * 0.3f : 0;
            bvx *= 0.93f;
            birdOnGround = true;
        }
        float speed = Math.abs(bvx) + Math.abs(bvy);
        if (birdOnGround && speed < 0.5f) settle++; else settle = 0;
        if (settle > 20 || flight > 200 || bx > WW + 60 || bx < -60) {
            state = SETTLE;
            waitT = 0;
        }
    }

    private void burst(Body b) {
        int color;
        switch (b.type) {
            case PIG: color = 0xFF9CCC65; break;
            case GLASS: color = 0xFFB3E5FC; break;
            case STONE: color = 0xFF9E9E9E; break;
            default: color = 0xFFD7A86E; break;
        }
        int count = b.type == PIG ? 10 : 6;
        for (int i = 0; i < count && puffs.size() < 80; i++) {
            Puff p = new Puff();
            p.x = b.x + b.w / 2; p.y = b.y + b.h / 2;
            p.vx = (float) (Math.random() * 4 - 2) + b.vx * 0.5f;
            p.vy = (float) (Math.random() * -4);
            p.life = 18 + (int) (Math.random() * 12);
            p.color = color;
            puffs.add(p);
        }
    }

    private void stepPuffs() {
        for (int i = puffs.size() - 1; i >= 0; i--) {
            Puff p = puffs.get(i);
            p.vy += 0.2f;
            p.x += p.vx; p.y += p.vy;
            if (--p.life <= 0) puffs.remove(i);
        }
    }

    // ------------------------------------------------------------------ input

    private float wx(float tx) { return (tx - ox) / scale; }
    private float wy(float ty) { return (ty - oy) / scale; }

    private void aimAt(float x, float y) {
        float dx = x - SX, dy = y - SY;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d > MAXPULL) { dx = dx * MAXPULL / d; dy = dy * MAXPULL / d; }
        pullX = SX + dx; pullY = SY + dy;
        if (pullY > GROUND - BR) pullY = GROUND - BR;
        bx = pullX; by = pullY;
    }

    private void launch() {
        float vx = (SX - pullX) * POWER, vy = (SY - pullY) * POWER;
        pulling = false;
        if (vx * vx + vy * vy < 1.5f) {              // barely pulled: cancel
            bx = SX; by = SY; pullX = SX; pullY = SY;
            return;
        }
        bvx = vx; bvy = vy;
        birdsLeft--;
        flight = 0; settle = 0;
        state = FLY;
    }

    private boolean inRect(float x, float y, float l, float t, float w, float h) {
        return x >= l && x <= l + w && y >= t && y <= t + h;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = wx(e.getX()), y = wy(e.getY());
        int a = e.getAction();
        switch (state) {
            case MENU:
                if (a == MotionEvent.ACTION_UP) {
                    for (int i = 0; i < LEVELS; i++) {
                        if (inRect(x, y, btnX(i), btnY(i), 100, 62)) { startLevel(i); break; }
                    }
                }
                break;
            case AIM:
                if (a == MotionEvent.ACTION_DOWN) {
                    if (inRect(x, y, WW - 34, 4, 30, 22)) { state = MENU; break; }
                    pulling = true;
                    aimAt(x, y);
                } else if (a == MotionEvent.ACTION_MOVE && pulling) {
                    aimAt(x, y);
                } else if (a == MotionEvent.ACTION_UP && pulling) {
                    launch();
                }
                break;
            case FLY:
            case SETTLE:
                if (a == MotionEvent.ACTION_DOWN && inRect(x, y, WW - 34, 4, 30, 22)) state = MENU;
                break;
            case WIN:
            case LOSE:
                if (a == MotionEvent.ACTION_UP) {
                    if (y > 125 && y < 170) {
                        if (x > 105 && x < 195) state = MENU;
                        else if (x > 205 && x < 295) startLevel(state == WIN ? (level + 1) % LEVELS : level);
                    }
                }
                break;
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                if (state == MENU) return super.onKeyDown(code, e);
                state = MENU;
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SEARCH:
                if (state != MENU) startLevel(level);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (state == WIN) startLevel((level + 1) % LEVELS);
                else if (state == LOSE) startLevel(level);
                return true;
        }
        return super.onKeyDown(code, e);
    }

    // ------------------------------------------------------------------ drawing

    private float btnX(int i) { return 35 + (i % 3) * 115; }
    private float btnY(int i) { return 82 + (i / 3) * 76; }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF81D4FA);
        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);
        drawBackground(c);
        if (state == MENU) {
            drawMenu(c);
        } else {
            drawGame(c);
        }
        c.restore();
    }

    private void drawBackground(Canvas c) {
        // extend scenery past the 400x240 box so wide screens have no bars
        float l = -ox / scale - 2, r = (sw - ox) / scale + 2, t = -oy / scale - 2;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFB3E5FC);
        c.drawRect(l, t, r, GROUND - 60, paint);
        paint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 4; i++) {
            float cx = 40 + i * 110 + ((frame * 0.15f + i * 70) % 40);
            c.drawCircle(cx, 40 + (i % 2) * 22, 12, paint);
            c.drawCircle(cx + 14, 44 + (i % 2) * 22, 9, paint);
            c.drawCircle(cx - 13, 46 + (i % 2) * 22, 8, paint);
        }
        paint.setColor(0xFF9CCC65);
        rect.set(-60, GROUND - 50, 200, GROUND + 40);
        c.drawOval(rect, paint);
        paint.setColor(0xFF7CB342);
        rect.set(150, GROUND - 38, 460, GROUND + 40);
        c.drawOval(rect, paint);
        paint.setColor(0xFF8D6E63);
        c.drawRect(l, GROUND, r, WH + 60, paint);
        paint.setColor(0xFF66BB6A);
        c.drawRect(l, GROUND, r, GROUND + 6, paint);
        paint.setColor(0xFF6D4C41);
        for (int i = 0; i < 14; i++) c.drawRect(i * 31 % 400, GROUND + 14 + (i % 3) * 9, i * 31 % 400 + 14, GROUND + 18 + (i % 3) * 9, paint);
    }

    private void star(Canvas c, float cx, float cy, float r, boolean on) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? r : r * 0.42f;
            float px = cx + (float) Math.cos(ang) * rr, py = cy + (float) Math.sin(ang) * rr;
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(on ? 0xFFFFD600 : 0x55000000);
        c.drawPath(path, paint);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(0xAA000000);
        c.drawText(s, x + 1, y + 1.5f, paint);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    private void drawMenu(Canvas c) {
        drawBird(c, 70, 44, 14);
        text(c, "ANGRY BIRDS", 200, 52, 34, 0xFFE53935);
        drawPig(c, 330, 38, 8, 1f);
        for (int i = 0; i < LEVELS; i++) {
            float x = btnX(i), y = btnY(i);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF6D4C41);
            rect.set(x, y + 3, x + 100, y + 65);
            c.drawRoundRect(rect, 10, 10, paint);
            paint.setColor(best[i] > 0 ? 0xFFFFB74D : 0xFFD7A86E);
            rect.set(x, y, x + 100, y + 62);
            c.drawRoundRect(rect, 10, 10, paint);
            text(c, "" + (i + 1), x + 50, y + 33, 28, 0xFFFFFFFF);
            for (int s = 0; s < 3; s++) star(c, x + 28 + s * 22, y + 50, 8, best[i] > s);
        }
    }

    private void drawGame(Canvas c) {
        // sling back arm
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(5);
        paint.setColor(0xFF4E342E);
        c.drawLine(SX + 4, SY + 6, SX + 6, GROUND, paint);

        if (state == AIM && pulling) {
            paint.setStrokeWidth(3);
            paint.setColor(0xFF3E2723);
            c.drawLine(SX + 4, SY + 4, bx, by, paint);
        }
        // waiting birds
        int waiting = state == AIM ? birdsLeft - 1 : birdsLeft;
        for (int i = 0; i < waiting; i++) drawBird(c, 14 + i * 17, GROUND - BR, BR);

        // bodies
        for (int i = 0; i < bodies.size(); i++) drawBody(c, bodies.get(i));

        // bird
        if (state == AIM || state == FLY || (state == SETTLE && waitT < 20)) drawBird(c, bx, by, BR);

        // sling front arm and band
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(6);
        paint.setColor(0xFF6D4C41);
        c.drawLine(SX - 4, SY + 8, SX - 6, GROUND, paint);
        paint.setStrokeWidth(5);
        c.drawLine(SX - 4, SY + 8, SX - 12, SY - 6, paint);
        c.drawLine(SX + 4, SY + 6, SX + 12, SY - 8, paint);
        if (state == AIM && pulling) {
            paint.setStrokeWidth(3);
            paint.setColor(0xFF3E2723);
            c.drawLine(SX - 11, SY - 5, bx, by, paint);
            drawTrajectory(c);
        }

        // puffs
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < puffs.size(); i++) {
            Puff p = puffs.get(i);
            paint.setColor(p.color);
            c.drawCircle(p.x, p.y, 2 + p.life / 8f, paint);
        }

        drawHud(c);
        if (state == WIN || state == LOSE) drawOverlay(c);
    }

    private void drawTrajectory(Canvas c) {
        float x = pullX, y = pullY;
        float vx = (SX - pullX) * POWER, vy = (SY - pullY) * POWER;
        paint.setStyle(Paint.Style.FILL);
        for (int k = 1; k <= 36; k++) {
            vy += G; x += vx; y += vy;
            if (y > GROUND) break;
            if (k % 3 == 0) {
                paint.setColor(0xFFFFFFFF);
                paint.setAlpha(Math.max(40, 230 - k * 6));
                c.drawCircle(x, y, 2.2f, paint);
            }
        }
        paint.setAlpha(255);
    }

    private void drawHud(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x88000000);
        rect.set(WW - 34, 4, WW - 4, 26);
        c.drawRoundRect(rect, 5, 5, paint);
        paint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 3; i++) c.drawRect(WW - 27, 9 + i * 5, WW - 11, 11 + i * 5, paint);
        text(c, "Level " + (level + 1), 40, 20, 14, 0xFFFFFFFF);
        // pigs left
        drawPig(c, 100, 15, 6, 1f);
        text(c, "x" + pigs, 120, 20, 14, 0xFFFFFFFF);
    }

    private void drawOverlay(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x66000000);
        c.drawRect(-ox / scale, -oy / scale, (sw - ox) / scale, WH, paint);
        paint.setColor(0xFF6D4C41);
        rect.set(95, 40, 305, 182);
        c.drawRoundRect(rect, 14, 14, paint);
        paint.setColor(0xFFFFE0B2);
        rect.set(99, 44, 301, 178);
        c.drawRoundRect(rect, 11, 11, paint);
        if (state == WIN) {
            text(c, "Level clear!", 200, 76, 24, 0xFF2E7D32);
            for (int s = 0; s < 3; s++) star(c, 160 + s * 40, 102, 15, stars > s);
        } else {
            text(c, "Oh no! Try again", 200, 76, 22, 0xFFC62828);
            drawPig(c, 200, 102, 12, 1f);
        }
        button(c, 105, "Menu", 0xFF1E88E5);
        button(c, 205, state == WIN ? "Next" : "Retry", 0xFF43A047);
    }

    private void button(Canvas c, float x, String label, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF333333);
        rect.set(x, 128, x + 90, 172);
        c.drawRoundRect(rect, 9, 9, paint);
        paint.setColor(color);
        rect.set(x, 125, x + 90, 168);
        c.drawRoundRect(rect, 9, 9, paint);
        text(c, label, x + 45, 153, 20, 0xFFFFFFFF);
    }

    private void drawBody(Canvas c, Body b) {
        if (b.type == PIG) {
            float damaged = 1f - b.hp / b.maxHp;
            drawPig(c, b.x + b.w / 2, b.y + b.h / 2, b.w / 2, damaged);
            return;
        }
        int fill, edge;
        switch (b.type) {
            case GLASS: fill = 0xAAB3E5FC; edge = 0xFF4FC3F7; break;
            case STONE: fill = 0xFF9E9E9E; edge = 0xFF616161; break;
            default: fill = 0xFFD7A86E; edge = 0xFF8D6E63; break;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        c.drawRect(b.x, b.y, b.x + b.w, b.y + b.h, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(edge);
        c.drawRect(b.x + 0.75f, b.y + 0.75f, b.x + b.w - 0.75f, b.y + b.h - 0.75f, paint);
        if (b.hp < b.maxHp * 0.55f) {                // cracks
            paint.setStrokeWidth(1f);
            paint.setColor(0xFF4E342E);
            float cx = b.x + b.w / 2, cy = b.y + b.h / 2;
            c.drawLine(cx - 3, b.y + 1, cx + 2, cy, paint);
            c.drawLine(cx + 2, cy, cx - 1, b.y + b.h - 1, paint);
        }
    }

    private void drawPig(Canvas c, float cx, float cy, float r, float damaged) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(damaged > 0.4f ? 0xFF8BC34A : 0xFF9CCC65);
        c.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, r / 6));
        paint.setColor(0xFF33691E);
        c.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(cx - r * 0.4f, cy - r * 0.25f, r * 0.27f, paint);
        c.drawCircle(cx + r * 0.4f, cy - r * 0.25f, r * 0.27f, paint);
        paint.setColor(0xFF222222);
        c.drawCircle(cx - r * 0.35f, cy - r * 0.2f, r * 0.12f, paint);
        c.drawCircle(cx + r * 0.45f, cy - r * 0.2f, r * 0.12f, paint);
        paint.setColor(0xFFAED581);
        rect.set(cx - r * 0.35f, cy + r * 0.05f, cx + r * 0.35f, cy + r * 0.55f);
        c.drawOval(rect, paint);
        paint.setColor(0xFF33691E);
        c.drawCircle(cx - r * 0.13f, cy + r * 0.3f, r * 0.07f, paint);
        c.drawCircle(cx + r * 0.13f, cy + r * 0.3f, r * 0.07f, paint);
    }

    private void drawBird(Canvas c, float cx, float cy, float rr) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE53935);
        c.drawCircle(cx, cy, rr, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, rr / 7));
        paint.setColor(0xFF7F0000);
        c.drawCircle(cx, cy, rr, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFCDD2);
        rect.set(cx - rr * 0.6f, cy + rr * 0.15f, cx + rr * 0.5f, cy + rr * 0.95f);
        c.drawOval(rect, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(cx + rr * 0.15f, cy - rr * 0.2f, rr * 0.3f, paint);
        c.drawCircle(cx + rr * 0.6f, cy - rr * 0.2f, rr * 0.3f, paint);
        paint.setColor(0xFF111111);
        c.drawCircle(cx + rr * 0.25f, cy - rr * 0.15f, rr * 0.13f, paint);
        c.drawCircle(cx + rr * 0.65f, cy - rr * 0.15f, rr * 0.13f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, rr / 4));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFF111111);
        c.drawLine(cx - rr * 0.1f, cy - rr * 0.65f, cx + rr * 0.75f, cy - rr * 0.35f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFC107);
        path.reset();
        path.moveTo(cx + rr * 0.85f, cy + rr * 0.05f);
        path.lineTo(cx + rr * 1.5f, cy + rr * 0.3f);
        path.lineTo(cx + rr * 0.85f, cy + rr * 0.55f);
        path.close();
        c.drawPath(path, paint);
    }
}
