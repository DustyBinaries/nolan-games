package com.nolan.silaba;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Random;

/**
 * "Monte a Silaba": drag a consonant and a vowel into the two slots (B + A = BA) and hear the syllable.
 * Brincar = free play; Desafio = hear a syllable and build it. Fixed 240x360 world scaled to the screen.
 */
public class GameView extends View {
    private static final int MENU = 0, FREE = 1, CHALL = 2;
    private static final float W = 240, H = 360;
    private static final int BG = 0xFFFFF3C4, INK = 0xFF3E2723, BLUE = 0xFF1E88E5, RED = 0xFFE53935;
    private static final int NC = 15, NV = 5, MAX_BOX = 5;
    private static final float TRAY_Y = 198, VOW_Y = 322, DROP_Y = 192;

    private int mode = MENU;
    private final Sfx sfx;
    private final Handler handler = new Handler();
    private final Random rnd = new Random();
    private final Paint p = new Paint();
    private final Paint bp = new Paint();
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final HashMap<String, Bitmap> bitmaps = new HashMap<String, Bitmap>();
    private final SharedPreferences prefs;
    private float sc = 1, ox, oy;
    private int stars;

    private int cons = -1, vow = -1;          // placed letters (indexes into CONS / VOW)
    private String exWord;                    // example word shown for the built syllable
    private boolean locked;                   // waiting for the next round (or the wrong-answer flash)
    private boolean bad;                      // wrong answer flash
    private boolean[] enabled = new boolean[NC];
    private int tc, tv;                       // challenge target
    private int fails;
    private boolean failed;
    private int lastSyl = -1;
    private final int[] box = new int[NC * NV];

    // dragging
    private boolean dragging, dragCons;
    private int dragIdx;
    private float dragX, dragY, downX, downY;

    private final Runnable nextRound = new Runnable() {
        public void run() { startRound(); }
    };
    private final Runnable sayWord = new Runnable() {
        public void run() { if (exWord != null) sfx.say("word_" + exWord.toLowerCase()); }
    };
    private final Runnable clearBad = new Runnable() {
        public void run() {
            bad = false;
            locked = false;
            cons = -1;
            vow = -1;
            invalidate();
        }
    };

    public GameView(Context c) {
        super(c);
        sfx = new Sfx(c);
        prefs = c.getSharedPreferences("silaba", Context.MODE_PRIVATE);
        stars = prefs.getInt("stars", 0);
        p.setAntiAlias(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        bp.setFilterBitmap(true);
    }

    // ---- lifecycle ----

    private void cancelAll() {
        handler.removeCallbacks(nextRound);
        handler.removeCallbacks(sayWord);
        handler.removeCallbacks(clearBad);
    }

    public void pause() {
        cancelAll();
        dragging = false;
        if (mode == CHALL && locked) startRound();
    }

    public void release() { sfx.release(); }

    /** Returns true if it handled Back (a game goes back to the menu). */
    public boolean goBack() {
        if (mode == MENU) return false;
        cancelAll();
        dragging = false;
        mode = MENU;
        invalidate();
        return true;
    }

    // ---- rounds ----

    private void startRound() {
        cancelAll();
        cons = -1;
        vow = -1;
        exWord = null;
        locked = false;
        bad = false;
        failed = false;
        fails = 0;
        for (int i = 0; i < NC; i++) enabled[i] = mode == FREE;
        if (mode == CHALL) {
            for (int i = 0; i < box.length; i++) box[i] = prefs.getInt("b_" + syl(i / NV, i % NV), 0);
            int total = 0;
            for (int i = 0; i < box.length; i++) if (i != lastSyl) total += 32 >> box[i];
            int roll = rnd.nextInt(total), pick = 0;
            for (int i = 0; i < box.length; i++) {
                if (i == lastSyl) continue;
                roll -= 32 >> box[i];
                if (roll < 0) { pick = i; break; }
            }
            lastSyl = pick;
            tc = pick / NV;
            tv = pick % NV;
            enabled[tc] = true;
            int n = 1;
            while (n < 5) {
                int o = rnd.nextInt(NC);
                if (!enabled[o]) { enabled[o] = true; n++; }
            }
            sfx.say("syl_" + syl(tc, tv).toLowerCase());
        }
        invalidate();
    }

    private static String syl(int c, int v) { return "" + Syl.CONS.charAt(c) + Syl.VOW.charAt(v); }

    private void place(boolean isCons, int idx) {
        if (isCons) cons = idx; else vow = idx;
        handler.removeCallbacks(sayWord);
        exWord = null;
        sfx.sfx("pop");
        if (cons >= 0 && vow >= 0) complete();
        invalidate();
    }

    private void pickExample(String s) {
        String[] ex = Syl.examples(s);
        exWord = ex == null ? null : ex[rnd.nextInt(ex.length)];
    }

    private void complete() {
        final String s = syl(cons, vow);
        if (mode == CHALL) {
            locked = true;
            if (Syl.sound(s).equals(Syl.sound(syl(tc, tv)))) {
                int w = lastSyl;
                int b = failed ? Math.max(0, box[w] - 2) : Math.min(MAX_BOX, box[w] + 1);
                prefs.edit().putInt("b_" + syl(tc, tv), b).putInt("stars", ++stars).commit();
                pickExample(s);
                sfx.sfx("win");
                handler.postDelayed(new Runnable() {
                    public void run() { sfx.say("syl_" + s.toLowerCase()); }
                }, 700);
                handler.postDelayed(sayWord, 2000);
                handler.postDelayed(nextRound, 4000);
            } else {
                failed = true;
                fails++;
                bad = true;
                sfx.sfx("no");
                handler.postDelayed(clearBad, 900);
            }
        } else {
            pickExample(s);
            sfx.say("syl_" + s.toLowerCase());
            if (exWord != null) handler.postDelayed(sayWord, 1300);
        }
    }

    // ---- input ----

    private void consRect(int i, RectF out) {
        float x = 8 + (i % 5) * 46, y = TRAY_Y + (i / 5) * 40;
        out.set(x, y, x + 40, y + 34);
    }

    private void vowRect(int i, RectF out) {
        float x = 8 + i * 46;
        out.set(x, VOW_Y, x + 40, VOW_Y + 34);
    }

    private void slotRect(int i, RectF out) {
        float x = i == 0 ? 40 : 130;
        out.set(x, 34, x + 70, 104);
    }

    private void menuButton(int i, RectF out) {
        float y = 150 + i * 84;
        out.set(30, y, 210, y + 68);
    }

    private boolean back(float x, float y) {
        return x < 38 && y < 38;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = (e.getX() - ox) / sc, y = (e.getY() - oy) / sc;
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                down(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    dragX = x;
                    dragY = y;
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    dragging = false;
                    float dx = x - downX, dy = y - downY;
                    boolean tap = dx * dx + dy * dy < 100;
                    if (tap || y < DROP_Y) place(dragCons, dragIdx);
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                break;
        }
        return true;
    }

    private void down(float x, float y) {
        if (mode == MENU) {
            for (int i = 0; i < 2; i++) {
                menuButton(i, r);
                if (r.contains(x, y)) {
                    mode = i == 0 ? FREE : CHALL;
                    sfx.sfx("pop");
                    startRound();
                    return;
                }
            }
            return;
        }
        if (back(x, y)) {
            goBack();
            return;
        }
        // replay the syllable / the word / the challenge prompt
        if (y > 108 && y < 192) {
            if (cons >= 0 && vow >= 0 && !bad) {
                String s = syl(cons, vow);
                boolean pic = exWord != null && x >= 120;
                if (pic) sfx.say("word_" + exWord.toLowerCase());
                else sfx.say("syl_" + s.toLowerCase());
            } else if (mode == CHALL && !locked) {
                sfx.say("syl_" + syl(tc, tv).toLowerCase());
            }
            return;
        }
        if (locked) return;
        for (int i = 0; i < 2; i++) {                   // tapping a filled slot empties it
            slotRect(i, r);
            if (r.contains(x, y) && (i == 0 ? cons : vow) >= 0) {
                if (i == 0) cons = -1; else vow = -1;
                exWord = null;
                handler.removeCallbacks(sayWord);
                invalidate();
                return;
            }
        }
        for (int i = 0; i < NC; i++) {
            consRect(i, r);
            if (enabled[i] && r.contains(x, y)) { startDrag(true, i, x, y); return; }
        }
        for (int i = 0; i < NV; i++) {
            vowRect(i, r);
            if (r.contains(x, y)) { startDrag(false, i, x, y); return; }
        }
    }

    private void startDrag(boolean isCons, int idx, float x, float y) {
        dragging = true;
        dragCons = isCons;
        dragIdx = idx;
        dragX = downX = x;
        dragY = downY = y;
        sfx.say("letter_" + (isCons ? Syl.CONS : Syl.VOW).substring(idx, idx + 1).toLowerCase());
        invalidate();
    }

    // ---- drawing ----

    private Bitmap bitmap(String word) {
        String key = word.toLowerCase();
        Bitmap b = bitmaps.get(key);
        if (b == null) {
            try {
                InputStream in = getContext().getAssets().open("img/" + key + ".png");
                b = BitmapFactory.decodeStream(in);
                in.close();
                bitmaps.put(key, b);
            } catch (IOException e) {
                return null;
            }
        }
        return b;
    }

    private void text(Canvas c, String s, float x, float cy, float size, int color) {
        p.setColor(color);
        p.setTextSize(size);
        c.drawText(s, x, cy + size * 0.35f, p);
    }

    private void box(Canvas c, RectF b, int fill, int border, float radius) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(b, radius, radius, p);
        if (border != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(border);
            c.drawRoundRect(b, radius, radius, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void star(Canvas c, float cx, float cy, float rad) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? rad : rad * 0.45f;
            float px = cx + (float) Math.cos(a) * rr, py = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFB300);
        c.drawPath(path, p);
    }

    private void tile(Canvas c, RectF b, String ch, int color, boolean dim) {
        int a = dim ? 0x55000000 : 0xFF000000;
        box(c, b, (color & 0xFFFFFF) | a, dim ? 0 : 0xFFFFFFFF, 8);
        text(c, ch, b.centerX(), b.centerY(), 24, 0xFFFFFFFF);
    }

    private void bigPair(Canvas c, String a, String b, float cx, float cy, float size) {
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.LEFT);
        float wa = p.measureText(a), wb = p.measureText(b);
        float x = cx - (wa + wb) / 2, y = cy + size * 0.35f;
        p.setColor(BLUE);
        c.drawText(a, x, y, p);
        p.setColor(RED);
        c.drawText(b, x + wa, y, p);
        p.setTextAlign(Paint.Align.CENTER);
    }

    private void speaker(Canvas c, float cx, float cy) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF00897B);
        c.drawCircle(cx, cy, 32, p);
        p.setColor(0xFFFFFFFF);
        path.reset();
        path.moveTo(cx - 16, cy - 7);
        path.lineTo(cx - 8, cy - 7);
        path.lineTo(cx + 2, cy - 17);
        path.lineTo(cx + 2, cy + 17);
        path.lineTo(cx - 8, cy + 7);
        path.lineTo(cx - 16, cy + 7);
        path.close();
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        r.set(cx - 2, cy - 10, cx + 10, cy + 10);
        c.drawArc(r, -60, 120, false, p);
        r.set(cx - 6, cy - 18, cx + 18, cy + 18);
        c.drawArc(r, -60, 120, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void topBar(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(18, 18, 14, p);
        path.reset();
        path.moveTo(22, 9);
        path.lineTo(11, 18);
        path.lineTo(22, 27);
        path.close();
        p.setColor(INK);
        c.drawPath(path, p);
        star(c, 200, 18, 11);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(INK);
        p.setTextSize(16);
        c.drawText("" + stars, 214, 24, p);
        p.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onDraw(Canvas c) {
        int vw = getWidth(), vh = getHeight();
        c.drawColor(BG);
        sc = Math.min(vw / W, vh / H);
        ox = (vw - W * sc) / 2;
        oy = (vh - H * sc) / 2;
        c.save();
        c.translate(ox, oy);
        c.scale(sc, sc);
        if (mode == MENU) drawMenu(c); else drawGame(c);
        c.restore();
    }

    private void drawMenu(Canvas c) {
        text(c, "Monte a Sílaba", 120, 50, 26, INK);
        bigPair(c, "B", "A", 120, 100, 44);
        String[] names = {"Brincar", "Desafio"};
        String[] sub = {"monte e ouça", "ouça e monte"};
        int[] cols = {0xFF43A047, 0xFFFB8C00};
        for (int i = 0; i < 2; i++) {
            menuButton(i, r);
            box(c, r, cols[i], 0xFFFFFFFF, 16);
            text(c, names[i], 120, r.top + 24, 26, 0xFFFFFFFF);
            text(c, sub[i], 120, r.top + 50, 15, 0xFFFFFFFF);
        }
        star(c, 200, 18, 11);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(INK);
        p.setTextSize(16);
        c.drawText("" + stars, 214, 24, p);
        p.setTextAlign(Paint.Align.CENTER);
    }

    private void drawGame(Canvas c) {
        topBar(c);
        // slots
        for (int i = 0; i < 2; i++) {
            slotRect(i, r);
            int col = i == 0 ? BLUE : RED;
            int v = i == 0 ? cons : vow;
            box(c, r, bad ? 0xFFFFCDD2 : 0xFFFFFFFF, bad ? 0xFFD32F2F : col, 12);
            if (v >= 0) {
                text(c, (i == 0 ? Syl.CONS : Syl.VOW).substring(v, v + 1), r.centerX(), r.centerY(), 52, col);
            }
        }
        text(c, "+", 120, 69, 26, INK);

        // result area
        boolean done = cons >= 0 && vow >= 0 && !bad;
        if (done) {
            String a = Syl.CONS.substring(cons, cons + 1), b = Syl.VOW.substring(vow, vow + 1);
            Bitmap bm = exWord == null ? null : bitmap(exWord);
            if (bm != null) {
                bigPair(c, a, b, 68, 148, 56);
                r.set(128, 112, 192, 176);
                bp.setAlpha(255);
                c.drawBitmap(bm, null, r, bp);
                text(c, exWord, 160, 184, 14, INK);
            } else {
                bigPair(c, a, b, 120, 148, 64);
            }
        } else if (mode == CHALL && !locked) {
            speaker(c, 120, 146);
        } else if (mode == FREE) {
            text(c, "Arraste uma consoante", 120, 134, 15, INK);
            text(c, "e uma vogal", 120, 154, 15, INK);
        }

        // consonant tray
        for (int i = 0; i < NC; i++) {
            consRect(i, r);
            tile(c, r, Syl.CONS.substring(i, i + 1), BLUE, !enabled[i] || i == cons || (dragging && dragCons && dragIdx == i));
        }
        for (int i = 0; i < NV; i++) {
            vowRect(i, r);
            tile(c, r, Syl.VOW.substring(i, i + 1), RED, i == vow || (dragging && !dragCons && dragIdx == i));
        }
        // hint after two mistakes: outline the tile that is still missing
        if (mode == CHALL && fails >= 2 && !locked) {
            if (cons != tc) consRect(tc, r); else vowRect(tv, r);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4);
            p.setColor(0xFFFFD600);
            c.drawRoundRect(r, 8, 8, p);
            p.setStyle(Paint.Style.FILL);
        }
        if (dragging) {
            float s = 46;
            r.set(dragX - s / 2, dragY - 50, dragX + s / 2, dragY - 50 + 40);
            tile(c, r, (dragCons ? Syl.CONS : Syl.VOW).substring(dragIdx, dragIdx + 1), dragCons ? BLUE : RED, false);
        }
    }
}
