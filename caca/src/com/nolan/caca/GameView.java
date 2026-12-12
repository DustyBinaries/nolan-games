package com.nolan.caca;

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
 * "Caça ao som": a picture is shown (target); the child taps the one of three pictures whose name starts with
 * the same sound. The app speaks the name of every picture, and a tapped picture is spoken too.
 */
public class GameView extends View {
    private static final int BG = 0xFFD7F0FF, INK = 0xFF3E2723;
    private static final int MAX_BOX = 5;
    private static final int GAP_MS = 1300;     // spacing between spoken names in the intro

    private final Sfx sfx;
    private final Handler handler = new Handler();
    private final Random rnd = new Random();
    private final Paint p = new Paint();
    private final Paint bp = new Paint();
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final HashMap<String, Bitmap> bitmaps = new HashMap<String, Bitmap>();
    private final SharedPreferences prefs;
    private int stars;

    private final int[] box = new int[Words.LIST.length];   // spaced repetition: higher = shown less
    private int target = -1;
    private final int[] options = new int[3];
    private final boolean[] wrong = new boolean[3];
    private int correctPos;
    private boolean solved, locked, failed;
    private int speaking = -1;      // option highlighted while its name is spoken (-1 none)

    private final Runnable nextRound = new Runnable() {
        public void run() { startRound(); }
    };

    public GameView(Context c) {
        super(c);
        sfx = new Sfx(c);
        prefs = c.getSharedPreferences("caca", Context.MODE_PRIVATE);
        stars = prefs.getInt("stars", 0);
        p.setAntiAlias(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        bp.setFilterBitmap(true);
        startRound();
    }

    public void pause() {
        handler.removeCallbacksAndMessages(null);
        if (locked) startRound();     // the pending next round was just cancelled
    }

    public void release() { sfx.release(); }

    private static String clip(int w) { return "word_" + Words.LIST[w].toLowerCase(); }

    // ---- rounds ----

    private boolean hasPartner(int w) {
        for (int i = 0; i < Words.LIST.length; i++) {
            if (i != w && Words.sameSound(Words.LIST[w].charAt(0), Words.LIST[i].charAt(0))) return true;
        }
        return false;
    }

    private void startRound() {
        handler.removeCallbacksAndMessages(null);
        locked = false;
        solved = false;
        failed = false;
        speaking = -1;
        int n = Words.LIST.length;
        for (int i = 0; i < n; i++) box[i] = prefs.getInt("b_" + Words.LIST[i], 0);

        // weighted pick of a target (needs another word with the same sound), not the previous one
        int total = 0;
        for (int i = 0; i < n; i++) if (i != target && hasPartner(i)) total += 32 >> box[i];
        int roll = rnd.nextInt(total), t = 0;
        for (int i = 0; i < n; i++) {
            if (i == target || !hasPartner(i)) continue;
            roll -= 32 >> box[i];
            if (roll < 0) { t = i; break; }
        }
        target = t;
        char letter = Words.LIST[t].charAt(0);

        int answer;
        do {
            answer = rnd.nextInt(n);
        } while (answer == t || !Words.sameSound(letter, Words.LIST[answer].charAt(0)));
        int[] o = new int[3];
        o[0] = answer;
        int k = 1;
        while (k < 3) {
            int d = rnd.nextInt(n);
            boolean ok = !Words.sameSound(letter, Words.LIST[d].charAt(0));
            for (int i = 0; i < k; i++) {
                if (o[i] == d || Words.LIST[o[i]].charAt(0) == Words.LIST[d].charAt(0)) ok = false;
            }
            if (ok) o[k++] = d;
        }
        correctPos = rnd.nextInt(3);
        int tmp = o[0];
        o[0] = o[correctPos];
        o[correctPos] = tmp;
        for (int i = 0; i < 3; i++) { options[i] = o[i]; wrong[i] = false; }

        // intro: say the target, then each option in turn
        sfx.say(clip(t));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            handler.postDelayed(new Runnable() {
                public void run() {
                    if (locked) return;
                    speaking = idx;
                    sfx.say(clip(options[idx]));
                    invalidate();
                }
            }, GAP_MS * (i + 1) + 200);
        }
        handler.postDelayed(new Runnable() {
            public void run() { speaking = -1; invalidate(); }
        }, GAP_MS * 4 + 200);
        invalidate();
    }

    private void cancelIntro() {
        handler.removeCallbacksAndMessages(null);
        speaking = -1;
    }

    private void record() {
        int b = failed ? Math.max(0, box[target] - 2) : Math.min(MAX_BOX, box[target] + 1);
        box[target] = b;
        stars++;
        prefs.edit().putInt("b_" + Words.LIST[target], b).putInt("stars", stars).commit();
    }

    // ---- input ----

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) tap(e.getX(), e.getY());
        return true;
    }

    private void tap(float x, float y) {
        picture(r);
        if (r.contains(x, y)) {                      // hear the target again
            cancelIntro();
            sfx.say(clip(target));
            invalidate();
            return;
        }
        for (int i = 0; i < 3; i++) {
            card(i, r);
            if (!r.contains(x, y) || wrong[i]) continue;
            cancelIntro();
            sfx.say(clip(options[i]));
            if (locked) { invalidate(); return; }
            if (i == correctPos) {
                solved = true;
                locked = true;
                record();
                sfx.sfx("ok");
                handler.postDelayed(new Runnable() {
                    public void run() { sfx.say(clip(target)); }
                }, 1300);
                handler.postDelayed(nextRound, 3300);
            } else {
                wrong[i] = true;
                failed = true;
                sfx.sfx("no");
            }
            invalidate();
            return;
        }
    }

    // ---- layout ----

    private void picture(RectF out) {
        int w = getWidth(), h = getHeight();
        float s = w * 0.36f, top = h * 0.19f;
        out.set((w - s) / 2, top, (w + s) / 2, top + s);
    }

    private void card(int i, RectF out) {
        int w = getWidth(), h = getHeight();
        float gap = w * 0.03f, cw = (w - 4 * gap) / 3;
        float left = gap + i * (cw + gap), top = h * 0.57f;
        out.set(left, top, left + cw, top + cw * 1.1f);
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
            p.setStrokeWidth(4);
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

    /** Draws a word with its first letter in red. */
    private void bigWord(Canvas c, String s, float cx, float cy, float size) {
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.LEFT);
        float first = p.measureText(s.substring(0, 1)), total = p.measureText(s);
        float x = cx - total / 2;
        p.setColor(0xFFE53935);
        c.drawText(s.substring(0, 1), x, cy + size * 0.35f, p);
        p.setColor(INK);
        c.drawText(s.substring(1), x + first, cy + size * 0.35f, p);
        p.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(BG);
        star(c, w * 0.08f, h * 0.05f, w * 0.05f);
        p.setTextAlign(Paint.Align.LEFT);
        text(c, "" + stars, w * 0.14f, h * 0.05f, w * 0.07f, INK);
        p.setTextAlign(Paint.Align.CENTER);
        text(c, "Qual começa com o mesmo som?", w / 2f, h * 0.12f, w * 0.058f, INK);

        picture(r);
        box(c, r, 0xFFFFFFFF, 0xFF1E88E5, 16);
        RectF img = new RectF(r.left + 6, r.top + 6, r.right - 6, r.bottom - 6);
        Bitmap tb = bitmap(Words.LIST[target]);
        if (tb != null) { bp.setAlpha(255); c.drawBitmap(tb, null, img, bp); }

        for (int i = 0; i < 3; i++) {
            card(i, r);
            boolean good = solved && i == correctPos;
            int border = good ? 0xFF2E7D32 : speaking == i ? 0xFFFB8C00 : 0xFFBCAAA4;
            box(c, r, good ? 0xFF81C784 : wrong[i] ? 0xFFEF9A9A : speaking == i ? 0xFFFFE082 : 0xFFFFFFFF, border, 12);
            float pad = r.width() * 0.1f;
            RectF im = new RectF(r.left + pad, r.top + pad, r.right - pad, r.top + pad + r.width() - 2 * pad);
            Bitmap b = bitmap(Words.LIST[options[i]]);
            if (b != null) { bp.setAlpha(wrong[i] ? 90 : 255); c.drawBitmap(b, null, im, bp); }
        }
        if (solved) {
            bigWord(c, Words.LIST[target], w / 2f, h * 0.86f, w * 0.12f);
            bigWord(c, Words.LIST[options[correctPos]], w / 2f, h * 0.94f, w * 0.12f);
        }
    }
}
