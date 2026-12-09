package com.nolan.ninja;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;

/** Ninja de Frutas: swipe to slice fruit, avoid bombs. World is 240x360. */
public class NinjaView extends View {
    private static final float W = 240, H = 360;
    private static final float GRAV = 330f;
    private static final int NF = 12, NP = 24, NJ = 60, NT = 12;
    private static final int MENU = 0, PLAY = 1, OVER = 2;

    private static final int[] SKIN = {0xFF2E7D32, 0xFFFB8C00, 0xFFD32F2F, 0xFFFDD835, 0xFF8D6E63};
    private static final int[] FLESH = {0xFFE53935, 0xFFFFB74D, 0xFFFFF9C4, 0xFFFFF59D, 0xFF8BC34A};

    // whole fruits / bombs
    private final float[] fx = new float[NF], fy = new float[NF], fvx = new float[NF], fvy = new float[NF];
    private final float[] fr = new float[NF], frot = new float[NF], fvr = new float[NF];
    private final int[] ftype = new int[NF]; // 0..4 fruit, 5 bomb
    private final boolean[] falive = new boolean[NF];
    // halves
    private final float[] px = new float[NP], py = new float[NP], pvx = new float[NP], pvy = new float[NP];
    private final float[] pr = new float[NP], prot = new float[NP], pvr = new float[NP];
    private final int[] ptype = new int[NP];
    private final boolean[] palive = new boolean[NP];
    // juice
    private final float[] jx = new float[NJ], jy = new float[NJ], jvx = new float[NJ], jvy = new float[NJ], jl = new float[NJ];
    private final int[] jc = new int[NJ];
    // trail
    private final float[] tx = new float[NT], ty = new float[NT], ta = new float[NT];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Handler handler = new Handler();
    private final java.util.Random rnd = new java.util.Random();
    private final SharedPreferences prefs;

    private int state = MENU;
    private int score, best, lives;
    private float time, spawnTimer, flash, comboTimer, comboX, comboY, overTimer;
    private int comboShown;
    private boolean newBest;

    private boolean down;
    private float lastX, lastY, swipeLen;
    private int swipeHits;
    private int tHead;

    private float scale = 1, offX, offY;
    private long lastTime;
    private boolean running;

    private final Runnable loop = new Runnable() {
        public void run() {
            if (!running) return;
            long now = System.nanoTime();
            float dt = (now - lastTime) / 1e9f;
            lastTime = now;
            if (dt > 0.05f) dt = 0.05f;
            step(dt);
            invalidate();
            handler.postDelayed(this, 33);
        }
    };

    public NinjaView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("ninja", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        setFocusable(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
    }

    public void resume() {
        running = true;
        lastTime = System.nanoTime();
        handler.post(loop);
    }

    public void pause() {
        running = false;
        handler.removeCallbacks(loop);
    }

    public void restart() {
        score = 0;
        lives = 3;
        time = 0;
        spawnTimer = 0.6f;
        flash = 0;
        comboTimer = 0;
        newBest = false;
        for (int i = 0; i < NF; i++) falive[i] = false;
        for (int i = 0; i < NP; i++) palive[i] = false;
        for (int i = 0; i < NJ; i++) jl[i] = 0;
        state = PLAY;
    }

    private void gameOver(boolean bomb) {
        state = OVER;
        overTimer = 0;
        if (bomb) flash = 0.5f;
        if (score > best) {
            best = score;
            newBest = true;
            prefs.edit().putInt("best", best).commit();
        }
    }

    // ---------------------------------------------------------------- simulation

    private void step(float dt) {
        if (flash > 0) flash -= dt;
        if (comboTimer > 0) comboTimer -= dt;
        for (int i = 0; i < NT; i++) if (ta[i] > 0) ta[i] -= dt * 4f;

        if (state == PLAY) {
            time += dt;
            spawnTimer -= dt;
            if (spawnTimer <= 0) {
                spawnWave();
                float t = Math.min(time / 90f, 1f);
                spawnTimer = 1.7f - 0.8f * t + rnd.nextFloat() * 0.5f;
            }
        } else if (state == OVER) {
            overTimer += dt;
        }

        for (int i = 0; i < NF; i++) {
            if (!falive[i]) continue;
            fvy[i] += GRAV * dt;
            fx[i] += fvx[i] * dt;
            fy[i] += fvy[i] * dt;
            frot[i] += fvr[i] * dt;
            if (fy[i] - fr[i] > H + 10 && fvy[i] > 0) {
                falive[i] = false;
                if (state == PLAY && ftype[i] != 5) {
                    lives--;
                    if (lives <= 0) gameOver(false);
                }
            }
        }
        for (int i = 0; i < NP; i++) {
            if (!palive[i]) continue;
            pvy[i] += GRAV * dt;
            px[i] += pvx[i] * dt;
            py[i] += pvy[i] * dt;
            prot[i] += pvr[i] * dt;
            if (py[i] - pr[i] > H + 10) palive[i] = false;
        }
        for (int i = 0; i < NJ; i++) {
            if (jl[i] <= 0) continue;
            jl[i] -= dt;
            jvy[i] += GRAV * 0.8f * dt;
            jx[i] += jvx[i] * dt;
            jy[i] += jvy[i] * dt;
        }
        if (state == MENU) {
            // idle demo: fruit flies by
            spawnTimer -= dt;
            if (spawnTimer <= 0) {
                launch(rnd.nextInt(5));
                spawnTimer = 1.2f;
            }
        }
    }

    private void spawnWave() {
        float t = Math.min(time / 90f, 1f);
        int n = 1 + rnd.nextInt(2 + (int) (t * 2.5f)); // 1..2 early, up to 1..4
        float bombP = time < 8 ? 0f : 0.12f + 0.12f * t;
        for (int k = 0; k < n; k++) {
            if (rnd.nextFloat() < bombP) launch(5);
            else launch(rnd.nextInt(5));
        }
    }

    private void launch(int type) {
        int i = -1;
        for (int k = 0; k < NF; k++) if (!falive[k]) { i = k; break; }
        if (i < 0) return;
        falive[i] = true;
        ftype[i] = type;
        fr[i] = type == 5 ? 15 : 17 + rnd.nextInt(5);
        fx[i] = 30 + rnd.nextFloat() * (W - 60);
        fy[i] = H + fr[i];
        float h = 190 + rnd.nextFloat() * 130;
        fvy[i] = -(float) Math.sqrt(2 * GRAV * h);
        float target = W / 2 + (rnd.nextFloat() - 0.5f) * 120;
        float air = -2 * fvy[i] / GRAV;
        fvx[i] = (target - fx[i]) / air;
        frot[i] = rnd.nextFloat() * 360;
        fvr[i] = (rnd.nextFloat() - 0.5f) * 360;
    }

    private void slice(int i, float ang) {
        int type = ftype[i];
        falive[i] = false;
        if (type == 5) {
            for (int k = 0; k < 14; k++) juice(fx[i], fy[i], 0xFFFFB300);
            if (state == PLAY) gameOver(true);
            return;
        }
        if (state == PLAY) {
            score++;
            swipeHits++;
            if (swipeHits >= 3) {
                comboShown = swipeHits;
                comboTimer = 1.0f;
                comboX = fx[i];
                comboY = fy[i];
            }
        }
        float nx = -(float) Math.sin(ang), ny = (float) Math.cos(ang);
        for (int s = 0; s < 2; s++) {
            int p = -1;
            for (int k = 0; k < NP; k++) if (!palive[k]) { p = k; break; }
            if (p < 0) break;
            float d = s == 0 ? 1 : -1;
            palive[p] = true;
            ptype[p] = type;
            pr[p] = fr[i];
            px[p] = fx[i] + nx * d * 2;
            py[p] = fy[i] + ny * d * 2;
            pvx[p] = fvx[i] * 0.6f + nx * d * 55;
            pvy[p] = fvy[i] * 0.6f + ny * d * 55 - 30;
            prot[p] = (float) Math.toDegrees(ang) + (s == 0 ? 0 : 180);
            pvr[p] = d * (40 + rnd.nextFloat() * 80);
        }
        for (int k = 0; k < 8; k++) juice(fx[i], fy[i], FLESH[type]);
    }

    private void juice(float x, float y, int color) {
        for (int k = 0; k < NJ; k++) {
            if (jl[k] > 0) continue;
            jl[k] = 0.4f + rnd.nextFloat() * 0.4f;
            jx[k] = x;
            jy[k] = y;
            double a = rnd.nextFloat() * Math.PI * 2;
            float sp = 30 + rnd.nextFloat() * 90;
            jvx[k] = (float) Math.cos(a) * sp;
            jvy[k] = (float) Math.sin(a) * sp - 30;
            jc[k] = color;
            return;
        }
    }

    // ---------------------------------------------------------------- input

    private void addTrail(float x, float y) {
        tHead = (tHead + 1) % NT;
        tx[tHead] = x;
        ty[tHead] = y;
        ta[tHead] = 1f;
    }

    /** Test the swipe segment (x0,y0)-(x1,y1) against every fruit. */
    private void cut(float x0, float y0, float x1, float y1) {
        float dx = x1 - x0, dy = y1 - y0;
        float len2 = dx * dx + dy * dy;
        float ang = (float) Math.atan2(dy, dx);
        for (int i = 0; i < NF; i++) {
            if (!falive[i]) continue;
            float t = len2 > 0 ? ((fx[i] - x0) * dx + (fy[i] - y0) * dy) / len2 : 0;
            if (t < 0) t = 0; else if (t > 1) t = 1;
            float cx = x0 + dx * t - fx[i], cy = y0 + dy * t - fy[i];
            if (cx * cx + cy * cy <= fr[i] * fr[i]) {
                slice(i, len2 > 0 ? ang : 0);
                if (state != PLAY && state != MENU) return;
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = (e.getX() - offX) / scale, y = (e.getY() - offY) / scale;
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                if (state == MENU || (state == OVER && overTimer > 0.8f)) {
                    restart();
                    return true;
                }
                down = true;
                lastX = x;
                lastY = y;
                swipeHits = 0;
                addTrail(x, y);
                if (state == PLAY) cut(x, y, x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (!down) break;
                addTrail(x, y);
                if (state == PLAY || state == OVER) cut(lastX, lastY, x, y);
                lastX = x;
                lastY = y;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (down && swipeHits >= 3) score += swipeHits; // combo bonus
                down = false;
                swipeHits = 0;
                break;
        }
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        scale = Math.min(w / W, h / H);
        offX = (w - W * scale) / 2;
        offY = (h - H * scale) / 2;
        c.drawColor(0xFF000000);
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);
        c.clipRect(0, 0, W, H);

        // background: wooden board
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF4E342E);
        c.drawRect(0, 0, W, H, paint);
        paint.setColor(0xFF5D4037);
        for (int y = 0; y < H; y += 60) c.drawRect(0, y, W, y + 28, paint);
        paint.setColor(0xFF3E2723);
        for (int y = 0; y < H; y += 60) c.drawRect(0, y + 28, W, y + 30, paint);

        for (int i = 0; i < NP; i++) if (palive[i]) drawHalf(c, i);
        for (int i = 0; i < NF; i++) if (falive[i]) drawWhole(c, i);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < NJ; i++) {
            if (jl[i] <= 0) continue;
            paint.setColor(jc[i]);
            c.drawCircle(jx[i], jy[i], 2.5f, paint);
        }

        drawTrail(c);
        drawHud(c);

        if (flash > 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(((int) (Math.min(flash * 2, 1f) * 200) << 24) | 0xFFFFFF);
            c.drawRect(0, 0, W, H, paint);
        }
        c.restore();
    }

    private void drawWhole(Canvas c, int i) {
        float r = fr[i];
        c.save();
        c.translate(fx[i], fy[i]);
        c.rotate(frot[i]);
        paint.setStyle(Paint.Style.FILL);
        if (ftype[i] == 5) {
            paint.setColor(0xFF212121);
            c.drawCircle(0, 0, r, paint);
            paint.setColor(0xFF616161);
            c.drawCircle(-5, -5, 4, paint);
            paint.setColor(0xFF795548);
            c.drawRect(-2, -r - 6, 2, -r + 2, paint);
            paint.setColor(((int) (time * 8) & 1) == 0 ? 0xFFFF1744 : 0xFFFFEB3B);
            c.drawCircle(0, -r - 7, 3.5f, paint);
            // skull-ish X
            paint.setColor(0xFFF5F5F5);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            c.drawLine(2, 2, 10, 10, paint);
            c.drawLine(10, 2, 2, 10, paint);
        } else {
            int t = ftype[i];
            paint.setColor(SKIN[t]);
            c.drawCircle(0, 0, r, paint);
            if (t == 0) { // watermelon stripes
                paint.setColor(0xFF1B5E20);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                c.drawLine(-r * 0.5f, -r * 0.8f, -r * 0.5f, r * 0.8f, paint);
                c.drawLine(r * 0.5f, -r * 0.8f, r * 0.5f, r * 0.8f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setColor(0x55FFFFFF);
            c.drawCircle(-r * 0.35f, -r * 0.35f, r * 0.25f, paint);
            if (t == 2) {
                paint.setColor(0xFF5D4037);
                c.drawRect(-1, -r - 3, 1.5f, -r + 3, paint);
                paint.setColor(0xFF43A047);
                c.drawCircle(4, -r, 3, paint);
            }
        }
        c.restore();
    }

    private void drawHalf(Canvas c, int i) {
        float r = pr[i];
        int t = ptype[i];
        c.save();
        c.translate(px[i], py[i]);
        c.rotate(prot[i]);
        paint.setStyle(Paint.Style.FILL);
        rect.set(-r, -r, r, r);
        paint.setColor(SKIN[t]);
        c.drawArc(rect, 0, 180, true, paint);
        float q = r * 0.82f;
        rect.set(-q, -q, q, q);
        paint.setColor(FLESH[t]);
        c.drawArc(rect, 0, 180, true, paint);
        if (t == 0) {
            paint.setColor(0xFF000000);
            c.drawCircle(-q * 0.4f, q * 0.35f, 1.5f, paint);
            c.drawCircle(q * 0.4f, q * 0.35f, 1.5f, paint);
        } else if (t == 4) {
            paint.setColor(0xFFF1F8E9);
            rect.set(-q * 0.3f, -q * 0.3f, q * 0.3f, q * 0.3f);
            c.drawArc(rect, 0, 180, true, paint);
        }
        c.restore();
    }

    private void drawTrail(Canvas c) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int k = 0; k < NT - 1; k++) {
            int a = (tHead - k + NT) % NT, b = (tHead - k - 1 + NT) % NT;
            if (ta[a] <= 0 || ta[b] <= 0) continue;
            float al = Math.min(ta[b], 1f);
            paint.setColor(((int) (al * 255) << 24) | 0xFFFFFF);
            paint.setStrokeWidth(1 + 5 * al);
            c.drawLine(tx[a], ty[a], tx[b], ty[b], paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align al) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(al);
        paint.setTextSize(size);
        paint.setColor(0xFF000000);
        c.drawText(s, x + 1.5f, y + 1.5f, paint);
        paint.setColor(color);
        c.drawText(s, x, y, paint);
    }

    private void drawHud(Canvas c) {
        if (state != MENU) {
            text(c, "" + score, 8, 26, 24, 0xFFFFFFFF, Paint.Align.LEFT);
            text(c, "Recorde " + best, 8, 42, 12, 0xFFFFCC80, Paint.Align.LEFT);
            for (int i = 0; i < 3; i++) {
                float x = W - 16 - i * 22, y = 20;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                boolean lost = i >= lives;
                paint.setColor(lost ? 0xFFEF5350 : 0xFF66BB6A);
                if (lost) {
                    c.drawLine(x - 6, y - 6, x + 6, y + 6, paint);
                    c.drawLine(x + 6, y - 6, x - 6, y + 6, paint);
                } else {
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(x, y, 7, paint);
                }
            }
        }
        if (comboTimer > 0) {
            text(c, "COMBO x" + comboShown + "!", Math.max(60, Math.min(W - 60, comboX)), comboY - 20 - (1 - comboTimer) * 20,
                    18, 0xFFFFEB3B, Paint.Align.CENTER);
        }
        if (state == MENU) {
            text(c, "NINJA", W / 2, 110, 44, 0xFFFFFFFF, Paint.Align.CENTER);
            text(c, "DE FRUTAS", W / 2, 142, 28, 0xFFFFB300, Paint.Align.CENTER);
            text(c, "Deslize o dedo para cortar", W / 2, 230, 14, 0xFFFFFFFF, Paint.Align.CENTER);
            text(c, "Cuidado com as bombas!", W / 2, 250, 14, 0xFFEF9A9A, Paint.Align.CENTER);
            if (((int) (System.nanoTime() / 500000000L) & 1) == 0)
                text(c, "Toque para jogar", W / 2, 300, 18, 0xFFA5D6A7, Paint.Align.CENTER);
            if (best > 0) text(c, "Recorde: " + best, W / 2, 335, 14, 0xFFFFCC80, Paint.Align.CENTER);
        } else if (state == OVER) {
            text(c, "Fim de jogo", W / 2, 140, 30, 0xFFFF8A80, Paint.Align.CENTER);
            text(c, "Pontos: " + score, W / 2, 180, 20, 0xFFFFFFFF, Paint.Align.CENTER);
            if (newBest) text(c, "Novo recorde!", W / 2, 210, 18, 0xFFFFEB3B, Paint.Align.CENTER);
            if (overTimer > 0.8f) text(c, "Toque para jogar de novo", W / 2, 280, 14, 0xFFA5D6A7, Paint.Align.CENTER);
        }
    }
}
