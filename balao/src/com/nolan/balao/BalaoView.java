package com.nolan.balao;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Message;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * "Balões de Sílabas": balloons rise carrying syllables and the game asks "Estoure o MA".
 * The world is a fixed 240x360 "screen" scaled to fit the device.
 */
public class BalaoView extends View {
    private static final int TITLE = 0, PLAY = 1;
    private static final int FRAME_MS = 33;
    private static final float W = 240, H = 360;
    private static final int LANES = 4, PER_LANE = 2, N = LANES * PER_LANE;
    private static final float SPACING = 210, SPAWN_Y = 380, EXIT_Y = -40, RX = 24, RY = 30;
    private static final int ROUND = 10;
    private static final int[] COLORS = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA, 0xFFEC407A, 0xFF00ACC1
    };
    // consonants per level (cumulative); C and G only with A/O/U to avoid the soft sounds
    private static final String[][] CONS = {
        {"B", "M", "P", "T", "L"},
        {"B", "M", "P", "T", "L", "C", "D", "F", "N", "V"},
        {"B", "M", "P", "T", "L", "C", "D", "F", "N", "V", "G", "J", "R", "S", "Z"}
    };
    private static final String[] LEVEL_NAMES = {"Fácil", "Médio", "Difícil"};

    private int sw = 240, sh = 360;
    private float scale = 1, ox = 0, oy = 0;
    private int state = TITLE;
    private int level;
    private String[] pool = new String[80];
    private int poolN;

    private final float[] bx = new float[N], by = new float[N], bph = new float[N];
    private final String[] bs = new String[N];
    private final int[] bc = new int[N], shake = new int[N];
    private final float[] laneSpeed = new float[LANES];

    private String target = "MA";
    private String last = "";
    private String prompt = "";
    private int right, stars, streakWrong, idle, bannerT, hintT, frame;
    private boolean hint;
    private boolean paused;

    private static final int NP = 14;
    private final float[] px = new float[NP], py = new float[NP], pvx = new float[NP], pvy = new float[NP];
    private final int[] plife = new int[NP], pcol = new int[NP];

    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final SharedPreferences prefs;
    private final Sfx sfx;
    private final float[] btnY = {150, 200, 250};

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            step();
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public BalaoView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("balao", Context.MODE_PRIVATE);
        stars = prefs.getInt("stars", 0);
        sfx = new Sfx(c);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        setLevel(0);
        setFocusable(true);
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

    public void release() {
        sfx.release();
    }

    /** Back button: returns to the title screen. False means "let the app exit". */
    public boolean back() {
        if (state == PLAY) {
            state = TITLE;
            invalidate();
            return true;
        }
        return false;
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        sw = nw;
        sh = nh;
        scale = Math.min(nw / W, nh / H);
        ox = (nw - W * scale) / 2f;
        oy = (nh - H * scale) / 2f;
    }

    // ---- game logic ----

    private void setLevel(int lv) {
        level = lv;
        poolN = 0;
        for (int i = 0; i < CONS[lv].length; i++) {
            String c = CONS[lv][i];
            String vs = (c.equals("C") || c.equals("G")) ? "AOU" : "AEIOU";
            for (int j = 0; j < vs.length(); j++) pool[poolN++] = c + vs.charAt(j);
        }
        float k = 1f + 0.25f * lv;
        laneSpeed[0] = 0.8f * k;
        laneSpeed[1] = 1.05f * k;
        laneSpeed[2] = 0.9f * k;
        laneSpeed[3] = 1.2f * k;
        for (int i = 0; i < N; i++) bs[i] = null;
        for (int l = 0; l < LANES; l++) {
            float off = 30 + rnd.nextFloat() * (SPACING - 60);
            for (int k2 = 0; k2 < PER_LANE; k2++) {
                int i = l + k2 * LANES;
                bx[i] = 30 + 60 * l;
                by[i] = off + k2 * SPACING;
                bph[i] = rnd.nextFloat() * 6.28f;
                shake[i] = 0;
                bc[i] = COLORS[rnd.nextInt(COLORS.length)];
                bs[i] = randomSyllable();
            }
        }
        for (int i = 0; i < NP; i++) plife[i] = 0;
    }

    private String randomSyllable() {
        return pool[rnd.nextInt(poolN)];
    }

    private void startPlay(int lv) {
        setLevel(lv);
        right = 0;
        bannerT = 0;
        state = PLAY;
        newTarget();
    }

    private boolean anyHas(String s, int except) {
        for (int i = 0; i < N; i++) if (i != except && s.equals(bs[i])) return true;
        return false;
    }

    private void newTarget() {
        // pick among balloons currently on screen, different from the previous target if possible
        String pick = null;
        int tries = 0;
        while (tries++ < 20) {
            int i = rnd.nextInt(N);
            if (by[i] > 60 && by[i] < 330 && !bs[i].equals(last)) { pick = bs[i]; break; }
        }
        if (pick == null) pick = randomSyllable();
        target = pick;
        last = pick;
        prompt = "Estoure o ";
        hint = false;
        streakWrong = 0;
        idle = 0;
        // make sure it exists: if no balloon carries it, change the lowest-visible one
        if (!anyHas(target, -1)) {
            int best = 0;
            for (int i = 1; i < N; i++) if (by[i] > by[best]) best = i;
            bs[best] = target;
        }
        sfx.say(target);
    }

    private void step() {
        frame++;
        for (int i = 0; i < N; i++) {
            int lane = i % LANES;
            by[i] -= laneSpeed[lane];
            if (shake[i] > 0) shake[i]--;
            if (by[i] < EXIT_Y) {
                int other = (i + LANES) % N;
                by[i] = by[other] + SPACING;
                if (by[i] < SPAWN_Y) by[i] = SPAWN_Y;
                bc[i] = COLORS[rnd.nextInt(COLORS.length)];
                bs[i] = randomSyllable();
                if (state == PLAY && !anyHas(target, i)) bs[i] = target;
            }
        }
        for (int i = 0; i < NP; i++) {
            if (plife[i] > 0) {
                plife[i]--;
                px[i] += pvx[i];
                py[i] += pvy[i];
                pvy[i] += 0.4f;
            }
        }
        if (state == PLAY) {
            if (bannerT > 0) bannerT--;
            idle++;
            if (idle >= 270) {
                idle = 0;
                sfx.say(target);
            }
        }
    }

    private void burst(float x, float y, int color) {
        for (int i = 0; i < NP; i++) {
            double a = i * 2 * Math.PI / NP;
            float v = 2.5f + rnd.nextFloat() * 2.5f;
            px[i] = x;
            py[i] = y;
            pvx[i] = (float) Math.cos(a) * v;
            pvy[i] = (float) Math.sin(a) * v - 1.5f;
            plife[i] = 14;
            pcol[i] = color;
        }
    }

    private float wx(float x) { return (x - ox) / scale; }
    private float wy(float y) { return (y - oy) / scale; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = wx(e.getX()), y = wy(e.getY());
        if (state == TITLE) {
            for (int i = 0; i < 3; i++) {
                if (x > 40 && x < 200 && y > btnY[i] && y < btnY[i] + 38) startPlay(i);
            }
            return true;
        }
        idle = 0;
        if (y < 48) {            // tap the top panel to hear the prompt again
            sfx.say(target);
            return true;
        }
        int hit = -1;
        float bestD = 1e9f;
        for (int i = 0; i < N; i++) {
            float dx = (x - bx[i]) / (RX + 8), dy = (y - by[i]) / (RY + 8);
            float d = dx * dx + dy * dy;
            if (d <= 1 && d < bestD) { bestD = d; hit = i; }
        }
        if (hit < 0) return true;
        if (bs[hit].equals(target)) {
            burst(bx[hit], by[hit], bc[hit]);
            sfx.sfx("pop");
            by[hit] = EXIT_Y - 1;   // respawn through the normal path
            stars++;
            right++;
            prefs.edit().putInt("stars", stars).commit();
            if (right % ROUND == 0) {
                bannerT = 60;
                sfx.sfx("win");
            }
            newTarget();
        } else {
            shake[hit] = 10;
            sfx.sfx("no");
            streakWrong++;
            if (streakWrong >= 3) {
                hint = true;
                sfx.say(target);
                streakWrong = 0;
            }
        }
        return true;
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF81D4FA);
        c.drawRect(0, 0, sw, sh, paint);
        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);
        c.clipRect(0, 0, W, H);
        paint.setColor(0xFFB3E5FC);
        c.drawRect(0, 0, W, H, paint);
        drawCloud(c, 40, 120, 1f);
        drawCloud(c, 190, 230, 1.2f);
        drawCloud(c, 90, 320, 0.9f);
        for (int i = 0; i < N; i++) drawBalloon(c, i);
        drawParticles(c);
        if (state == PLAY) drawPanel(c); else drawTitle(c);
        c.restore();
    }

    private void drawCloud(Canvas c, float x, float y, float s) {
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, 14 * s, paint);
        c.drawCircle(x + 16 * s, y - 6 * s, 18 * s, paint);
        c.drawCircle(x + 34 * s, y, 13 * s, paint);
        rect.set(x - 12 * s, y, x + 44 * s, y + 13 * s);
        c.drawRect(rect, paint);
    }

    private void drawBalloon(Canvas c, int i) {
        float x = bx[i] + (float) Math.sin(frame * 0.08 + bph[i]) * 4;
        if (shake[i] > 0) x += (shake[i] % 2 == 0 ? -4 : 4);
        float y = by[i];
        if (y < -RY - 40 || y > H + RY + 5) return;
        // string
        paint.setColor(0xFF607D8B);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        path.reset();
        path.moveTo(x, y + RY);
        path.quadTo(x - 6, y + RY + 10, x, y + RY + 20);
        path.quadTo(x + 6, y + RY + 30, x, y + RY + 38);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        // knot
        path.reset();
        path.moveTo(x, y + RY - 1);
        path.lineTo(x - 5, y + RY + 6);
        path.lineTo(x + 5, y + RY + 6);
        path.close();
        paint.setColor(bc[i]);
        c.drawPath(path, paint);
        // body
        boolean glow = hint && bs[i].equals(target) && (frame / 5) % 2 == 0;
        if (glow) {
            paint.setColor(0xFFFFFFFF);
            rect.set(x - RX - 4, y - RY - 4, x + RX + 4, y + RY + 4);
            c.drawOval(rect, paint);
        }
        paint.setColor(bc[i]);
        rect.set(x - RX, y - RY, x + RX, y + RY);
        c.drawOval(rect, paint);
        paint.setColor(0x66FFFFFF);
        rect.set(x - RX + 6, y - RY + 6, x - RX + 14, y - RY + 20);
        c.drawOval(rect, paint);
        // syllable
        paint.setColor(bc[i] == 0xFFFDD835 ? 0xFF3E2723 : 0xFFFFFFFF);
        paint.setTextSize(22);
        c.drawText(bs[i], x, y + 8, paint);
    }

    private void drawParticles(Canvas c) {
        for (int i = 0; i < NP; i++) {
            if (plife[i] <= 0) continue;
            paint.setColor(pcol[i]);
            c.drawCircle(px[i], py[i], 2 + plife[i] / 4f, paint);
        }
    }

    private void drawStar(Canvas c, float cx, float cy, float r) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? r : r * 0.45f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        paint.setColor(0xFFFDD835);
        c.drawPath(path, paint);
    }

    private void drawPanel(Canvas c) {
        paint.setColor(0xFF1565C0);
        c.drawRect(0, 0, W, 46, paint);
        paint.setColor(0xFF0D47A1);
        c.drawRect(0, 46, W, 48, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(20);
        c.drawText(prompt, 118, 32, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(0xFFFDD835);
        paint.setTextSize(34);
        c.drawText(target, 122, 36, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        drawStar(c, 206, 14, 8);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(14);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(String.valueOf(stars), 190, 19, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        if (bannerT > 0) {
            paint.setColor(0xDDFFFFFF);
            rect.set(30, 150, 210, 210);
            c.drawRoundRect(rect, 14, 14, paint);
            paint.setColor(0xFFE53935);
            paint.setTextSize(26);
            c.drawText("Parabéns!", 120, 190, paint);
        }
    }

    private void drawTitle(Canvas c) {
        paint.setColor(0xCCFFFFFF);
        rect.set(14, 20, 226, 118);
        c.drawRoundRect(rect, 16, 16, paint);
        paint.setColor(0xFFE53935);
        paint.setTextSize(36);
        c.drawText("Balões", 120, 64, paint);
        paint.setColor(0xFF1565C0);
        paint.setTextSize(26);
        c.drawText("de Sílabas", 120, 98, paint);
        for (int i = 0; i < 3; i++) {
            paint.setColor(COLORS[(i * 3 + 3) % COLORS.length]);
            rect.set(40, btnY[i], 200, btnY[i] + 38);
            c.drawRoundRect(rect, 12, 12, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setTextSize(22);
            c.drawText(LEVEL_NAMES[i], 120, btnY[i] + 27, paint);
        }
        drawStar(c, 100, 312, 10);
        paint.setColor(0xFF1565C0);
        paint.setTextSize(18);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText(String.valueOf(stars), 116, 319, paint);
        paint.setTextAlign(Paint.Align.CENTER);
    }
}
