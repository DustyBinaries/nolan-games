package com.nolan.letras;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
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

/** Menu + three games: "Sons das Letras", "Monte a Palavra" and "Complete a Palavra" (GA_O: pick the missing piece). */
public class GameView extends View {
    private static final int MENU = 0, SOUNDS = 1, BUILD = 2, COMPLETE = 3;
    private static final int[] PAL = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF7CB342, 0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA};
    private static final int BG = 0xFFFFF3C4, INK = 0xFF3E2723;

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
    private int stars;
    private boolean locked;      // true while waiting to move on to the next round
    private int lastWord = -1;

    // Spaced repetition: each word has a box 0..MAX_BOX per game (saved). Higher box = shown less often.
    private static final int MAX_BOX = 5;
    private int[] box = new int[Words.LIST.length];
    private boolean failed;      // a mistake was made in the current round

    // Sons das Letras
    private int target;
    private final int[] options = new int[3];
    private final boolean[] wrong = new boolean[3];
    private int correctPos;
    private boolean solved;

    // Monte a Palavra
    private String word;
    private char[] tiles;
    private boolean[] used;
    private int pos;
    private int wrongTile = -1;

    // Complete a Palavra
    private String[] parts;          // the word as letters or syllables
    private int blank;               // index of the missing part
    private final String[] choices = new String[3];
    private final boolean[] wrongC = new boolean[3];
    private int correctC;
    private boolean filled;

    private final Runnable nextRound = new Runnable() {
        public void run() { startRound(); }
    };
    private final Runnable clearWrong = new Runnable() {
        public void run() { wrongTile = -1; invalidate(); }
    };

    public GameView(Context c) {
        super(c);
        sfx = new Sfx(c);
        prefs = c.getSharedPreferences("letras", Context.MODE_PRIVATE);
        stars = prefs.getInt("stars", 0);
        p.setAntiAlias(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        bp.setFilterBitmap(true);
    }

    // ---- lifecycle ----

    public void pause() {
        handler.removeCallbacks(nextRound);
        handler.removeCallbacks(clearWrong);
        if (mode != MENU && locked) startRound();
    }

    public void release() { sfx.release(); }

    /** Returns true if it handled Back (a game goes back to the menu). */
    public boolean goBack() {
        if (mode == MENU) return false;
        handler.removeCallbacks(nextRound);
        handler.removeCallbacks(clearWrong);
        mode = MENU;
        invalidate();
        return true;
    }

    // ---- rounds ----

    private void startRound() {
        handler.removeCallbacks(nextRound);
        locked = false;
        loadBoxes();
        failed = false;
        int w = pickWord();
        lastWord = w;
        if (mode == SOUNDS) {
            target = w;
            solved = false;
            char letter = Words.LIST[w].charAt(0);
            int n = 0;
            options[n++] = w;
            while (n < 3) {
                int o = rnd.nextInt(Words.LIST.length);
                boolean ok = true;
                for (int i = 0; i < n; i++) if (options[i] == o) ok = false;
                if (Words.sameSound(letter, Words.LIST[o].charAt(0))) ok = false;
                if (ok) options[n++] = o;
            }
            correctPos = rnd.nextInt(3);
            int t = options[0];
            options[0] = options[correctPos];
            options[correctPos] = t;
            for (int i = 0; i < 3; i++) wrong[i] = false;
            sfx.say("letter_" + Character.toLowerCase(letter));
        } else if (mode == COMPLETE) {
            startComplete(w);
        } else {
            word = Words.LIST[w];
            tiles = word.toCharArray();
            for (int i = tiles.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                char t = tiles[i];
                tiles[i] = tiles[j];
                tiles[j] = t;
            }
            used = new boolean[tiles.length];
            pos = 0;
            wrongTile = -1;
            sfx.say("word_" + word.toLowerCase());
        }
        invalidate();
    }

    private static boolean vowel(char ch) { return "AEIOU".indexOf(ch) >= 0; }

    /** Hides one letter or one syllable of the word and builds 3 choices (1 right, 2 distractors). */
    private void startComplete(int w) {
        word = Words.LIST[w];
        String[] syl = Words.SYL[w].split("-");
        filled = false;
        String answer;
        if (syl.length >= 2 && rnd.nextBoolean()) {
            parts = syl;
            int n = 0;
            for (String s : syl) if (s.length() >= 2) n++;
            do { blank = rnd.nextInt(syl.length); } while (n > 0 && syl[blank].length() < 2);
            answer = syl[blank];
        } else {
            parts = new String[word.length()];
            for (int i = 0; i < parts.length; i++) parts[i] = word.substring(i, i + 1);
            blank = rnd.nextInt(parts.length);
            answer = parts[blank];
        }
        choices[0] = answer;
        int n = 1, tries = 0;
        while (n < 3) {
            String o;
            if (answer.length() == 1) {
                o = "" + "ABCDEFGHIJLMNOPQRSTUVXZ".charAt(rnd.nextInt(23));
                if (tries++ < 40 && vowel(o.charAt(0)) != vowel(answer.charAt(0))) continue;
            } else {
                String[] s2 = Words.SYL[rnd.nextInt(Words.LIST.length)].split("-");
                o = s2[rnd.nextInt(s2.length)];
                if (tries++ < 60 && o.length() != answer.length()) continue;
            }
            boolean ok = !o.equals(answer);
            for (int i = 0; i < n; i++) if (choices[i].equals(o)) ok = false;
            if (ok) choices[n++] = o;
        }
        correctC = rnd.nextInt(3);
        String t = choices[0];
        choices[0] = choices[correctC];
        choices[correctC] = t;
        for (int i = 0; i < 3; i++) wrongC[i] = false;
        sfx.say("word_" + word.toLowerCase());
    }

    private String boxKey(int i) { return (mode == SOUNDS ? "s_" : mode == COMPLETE ? "c_" : "b_") + Words.LIST[i]; }

    private void loadBoxes() {
        for (int i = 0; i < box.length; i++) box[i] = prefs.getInt(boxKey(i), 0);
    }

    /** Weighted random pick: weight 32 for box 0 down to 1 for box 5, never the previous word. */
    private int pickWord() {
        int total = 0;
        for (int i = 0; i < box.length; i++) if (i != lastWord) total += 32 >> box[i];
        int roll = rnd.nextInt(total);
        for (int i = 0; i < box.length; i++) {
            if (i == lastWord) continue;
            roll -= 32 >> box[i];
            if (roll < 0) return i;
        }
        return 0;
    }

    /** Right first time moves the word up one box; any mistake drops it back by two. */
    private void record(int w) {
        int b = failed ? Math.max(0, box[w] - 2) : Math.min(MAX_BOX, box[w] + 1);
        box[w] = b;
        prefs.edit().putInt(boxKey(w), b).commit();
    }

    private void addStar() {
        stars++;
        prefs.edit().putInt("stars", stars).commit();
    }

    // ---- input ----

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) tap(e.getX(), e.getY());
        return true;
    }

    private void tap(float x, float y) {
        int w = getWidth(), h = getHeight();
        if (mode == MENU) {
            for (int i = 0; i < 3; i++) {
                menuButton(i, r);
                if (r.contains(x, y)) {
                    mode = i == 0 ? SOUNDS : i == 1 ? BUILD : COMPLETE;
                    sfx.sfx("pop");
                    startRound();
                    return;
                }
            }
            return;
        }
        if (x < w * 0.22f && y < w * 0.22f) {      // back button
            goBack();
            return;
        }
        if (mode == SOUNDS) {
            letterCircle(r);
            if (r.contains(x, y)) {                // hear the letter again
                sfx.say("letter_" + Character.toLowerCase(Words.LIST[target].charAt(0)));
                return;
            }
            if (locked) return;
            for (int i = 0; i < 3; i++) {
                card(i, r);
                if (!r.contains(x, y) || wrong[i]) continue;
                if (i == correctPos) {
                    solved = true;
                    locked = true;
                    record(target);
                    addStar();
                    sfx.sfx("ok");
                    handler.postDelayed(new Runnable() {
                        public void run() { sfx.say("word_" + Words.LIST[target].toLowerCase()); }
                    }, 500);
                    handler.postDelayed(nextRound, 2800);
                } else {
                    wrong[i] = true;
                    failed = true;
                    sfx.sfx("no");
                }
                invalidate();
                return;
            }
        } else if (mode == COMPLETE) {
            picture(r);
            if (r.contains(x, y)) {                // hear the word again
                sfx.say("word_" + word.toLowerCase());
                return;
            }
            if (locked) return;
            for (int i = 0; i < 3; i++) {
                choiceRect(i, r);
                if (!r.contains(x, y) || wrongC[i]) continue;
                if (i == correctC) {
                    filled = true;
                    locked = true;
                    record(lastWord);
                    addStar();
                    sfx.sfx("win");
                    handler.postDelayed(new Runnable() {
                        public void run() { sfx.say("word_" + word.toLowerCase()); }
                    }, 900);
                    handler.postDelayed(nextRound, 3200);
                } else {
                    wrongC[i] = true;
                    failed = true;
                    sfx.sfx("no");
                }
                invalidate();
                return;
            }
        } else {
            picture(r);
            if (r.contains(x, y)) {                // hear the word again
                sfx.say("word_" + word.toLowerCase());
                return;
            }
            if (locked) return;
            for (int k = 0; k < tiles.length; k++) {
                if (used[k]) continue;
                tileRect(k, r);
                if (!r.contains(x, y)) continue;
                if (tiles[k] == word.charAt(pos)) {
                    used[k] = true;
                    pos++;
                    if (pos == word.length()) {
                        locked = true;
                        record(lastWord);
                        addStar();
                        sfx.sfx("win");
                        handler.postDelayed(new Runnable() {
                            public void run() { sfx.say("word_" + word.toLowerCase()); }
                        }, 900);
                        handler.postDelayed(nextRound, 3200);
                    } else {
                        sfx.sfx("pop");
                    }
                } else {
                    wrongTile = k;
                    failed = true;
                    sfx.sfx("no");
                    handler.removeCallbacks(clearWrong);
                    handler.postDelayed(clearWrong, 350);
                }
                invalidate();
                return;
            }
        }
    }

    // ---- layout ----

    private void menuButton(int i, RectF out) {
        int w = getWidth(), h = getHeight();
        float top = h * (0.27f + i * 0.23f);
        out.set(w * 0.08f, top, w * 0.92f, top + h * 0.2f);
    }

    private void letterCircle(RectF out) {
        int w = getWidth(), h = getHeight();
        float rad = w * 0.17f;
        out.set(w / 2f - rad, h * 0.33f - rad, w / 2f + rad, h * 0.33f + rad);
    }

    private void card(int i, RectF out) {
        int w = getWidth(), h = getHeight();
        float gap = w * 0.03f, cw = (w - 4 * gap) / 3;
        float left = gap + i * (cw + gap), top = h * 0.55f;
        out.set(left, top, left + cw, top + cw * 1.1f);
    }

    private void picture(RectF out) {
        int w = getWidth(), h = getHeight();
        float s = w * 0.38f, top = h * 0.11f;
        out.set((w - s) / 2, top, (w + s) / 2, top + s);
    }

    private float unit() {
        return Math.min(getWidth() * 0.12f, (getWidth() - 24f) / word.length());
    }

    /** Rectangle of the i-th part of the word (width proportional to its letters). */
    private void partRect(int i, RectF out) {
        float u = unit(), gap = 4, total = (parts.length - 1) * gap;
        for (String s : parts) total += u * s.length();
        float left = (getWidth() - total) / 2;
        for (int k = 0; k < i; k++) left += u * parts[k].length() + gap;
        float top = getHeight() * 0.45f;
        out.set(left, top, left + u * parts[i].length(), top + u * 1.3f);
    }

    private void choiceRect(int i, RectF out) {
        int w = getWidth(), h = getHeight();
        float gap = w * 0.03f, cw = (w - 4 * gap) / 3;
        float left = gap + i * (cw + gap), top = h * 0.68f;
        out.set(left, top, left + cw, top + w * 0.24f);
    }

    private float slotW() { return Math.min(getWidth() * 0.16f, (getWidth() - 16f) / word.length() - 4); }

    private void slotRect(int i, RectF out) {
        int w = getWidth(), h = getHeight();
        float sw = slotW(), n = word.length();
        float left = (w - (n * sw + (n - 1) * 4)) / 2 + i * (sw + 4), top = h * 0.44f;
        out.set(left, top, left + sw, top + sw * 1.15f);
    }

    private void tileRect(int k, RectF out) {
        int w = getWidth(), h = getHeight();
        float ts = w * 0.19f, gap = w * 0.035f;
        int perRow = (int) ((w - gap) / (ts + gap));
        int row = k / perRow, col = k % perRow;
        int cnt = Math.min(perRow, tiles.length - row * perRow);
        float left = (w - (cnt * ts + (cnt - 1) * gap)) / 2 + col * (ts + gap);
        float top = h * 0.63f + row * (ts + gap);
        out.set(left, top, left + ts, top + ts);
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

    private void drawPicture(Canvas c, String word, RectF to, int alpha) {
        Bitmap b = bitmap(word);
        if (b == null) return;
        bp.setAlpha(alpha);
        c.drawBitmap(b, null, to, bp);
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

    private void topBar(Canvas c) {
        int w = getWidth();
        float s = w * 0.1f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(s * 1.1f, s * 1.1f, s * 0.9f, p);
        path.reset();                                   // back arrow
        path.moveTo(s * 1.35f, s * 0.6f);
        path.lineTo(s * 0.75f, s * 1.1f);
        path.lineTo(s * 1.35f, s * 1.6f);
        path.close();
        p.setColor(INK);
        c.drawPath(path, p);
        star(c, w - w * 0.2f, s * 1.1f, s * 0.65f);
        p.setTextAlign(Paint.Align.LEFT);
        text(c, "" + stars, w - w * 0.13f, s * 1.1f, w * 0.07f, INK);
        p.setTextAlign(Paint.Align.CENTER);
    }

    /** Draws a word big, in red for the first letter and brown for the rest. */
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
        if (mode == MENU) drawMenu(c, w, h);
        else if (mode == SOUNDS) drawSounds(c, w, h);
        else if (mode == COMPLETE) drawComplete(c, w, h);
        else drawBuild(c, w, h);
    }

    private void drawMenu(Canvas c, int w, int h) {
        String title = "LETRAS";
        float size = w * 0.2f;
        p.setTextSize(size);
        float lw = p.measureText("M") * 0.9f, x = (w - lw * title.length()) / 2 + lw / 2;
        for (int i = 0; i < title.length(); i++) {
            text(c, title.substring(i, i + 1), x + i * lw, h * 0.17f, size, PAL[i % PAL.length]);
        }
        String[] names = {"Sons das Letras", "Monte a Palavra", "Complete a Palavra"};
        String[] hints = {"Qual começa com a letra?", "Forme a palavra", "Qual parte falta?"};
        int[] colors = {0xFF1E88E5, 0xFFFB8C00, 0xFF43A047};
        for (int i = 0; i < 3; i++) {
            menuButton(i, r);
            box(c, r, colors[i], 0, 16);
            text(c, names[i], w / 2f, r.centerY() - h * 0.025f, w * (i == 2 ? 0.075f : 0.085f), Color.WHITE);
            text(c, hints[i], w / 2f, r.centerY() + h * 0.045f, w * 0.05f, 0xFFFFFFFF);
        }
        star(c, w * 0.14f, h * 0.92f, w * 0.05f);
        p.setTextAlign(Paint.Align.LEFT);
        text(c, "" + stars, w * 0.22f, h * 0.92f, w * 0.07f, INK);
        p.setTextAlign(Paint.Align.CENTER);
    }

    private void drawSounds(Canvas c, int w, int h) {
        topBar(c);
        text(c, "Qual começa com a letra", w / 2f, h * 0.155f, w * 0.06f, INK);
        char letter = Words.LIST[target].charAt(0);
        letterCircle(r);
        box(c, r, Color.WHITE, PAL[letter % PAL.length], r.width() / 2);
        text(c, "" + letter + Character.toLowerCase(letter), r.centerX(), r.centerY(), r.width() * 0.62f,
                PAL[letter % PAL.length]);
        for (int i = 0; i < 3; i++) {
            card(i, r);
            boolean good = solved && i == correctPos;
            box(c, r, good ? 0xFF81C784 : wrong[i] ? 0xFFEF9A9A : Color.WHITE, good ? 0xFF2E7D32 : 0xFFBCAAA4, 12);
            float pad = r.width() * 0.1f;
            RectF img = new RectF(r.left + pad, r.top + pad, r.right - pad, r.top + pad + r.width() - 2 * pad);
            drawPicture(c, Words.LIST[options[i]], img, wrong[i] ? 90 : 255);
        }
        if (solved) {
            bigWord(c, Words.LIST[target], w / 2f, h * 0.86f, w * 0.14f);
        }
    }

    private void drawComplete(Canvas c, int w, int h) {
        topBar(c);
        picture(r);
        box(c, r, Color.WHITE, 0xFFBCAAA4, 14);
        RectF img = new RectF(r.left + 6, r.top + 6, r.right - 6, r.bottom - 6);
        drawPicture(c, word, img, 255);
        for (int i = 0; i < parts.length; i++) {
            partRect(i, r);
            if (i != blank) {
                box(c, r, Color.WHITE, 0xFF7CB342, 8);
                text(c, parts[i], r.centerX(), r.centerY(), r.height() * 0.7f, INK);
            } else if (filled) {
                box(c, r, 0xFF81C784, 0xFF2E7D32, 8);
                text(c, parts[i], r.centerX(), r.centerY(), r.height() * 0.7f, INK);
            } else {
                box(c, r, 0x66FFFFFF, 0xFFFB8C00, 8);
                text(c, "?", r.centerX(), r.centerY(), r.height() * 0.7f, 0xFFFB8C00);
            }
        }
        if (filled) {
            for (int i = 0; i < 5; i++) star(c, w * (0.2f + i * 0.15f), h * 0.64f + (i % 2) * h * 0.02f, w * 0.045f);
            return;
        }
        text(c, "Qual parte falta?", w / 2f, h * 0.63f, w * 0.055f, INK);
        for (int i = 0; i < 3; i++) {
            choiceRect(i, r);
            box(c, r, wrongC[i] ? 0xFFEF9A9A : PAL[(i * 2 + 1) % PAL.length], 0, 10);
            float size = Math.min(r.height() * 0.6f, r.width() / (choices[i].length() * 0.7f));
            text(c, choices[i], r.centerX(), r.centerY(), size, Color.WHITE);
        }
    }

    private void drawBuild(Canvas c, int w, int h) {
        topBar(c);
        picture(r);
        box(c, r, Color.WHITE, 0xFFBCAAA4, 14);
        RectF img = new RectF(r.left + 6, r.top + 6, r.right - 6, r.bottom - 6);
        drawPicture(c, word, img, 255);
        boolean won = pos == word.length();
        for (int i = 0; i < word.length(); i++) {
            slotRect(i, r);
            if (i < pos) {
                box(c, r, won ? 0xFF81C784 : Color.WHITE, won ? 0xFF2E7D32 : 0xFF7CB342, 8);
                text(c, "" + word.charAt(i), r.centerX(), r.centerY(), r.width() * 0.8f, INK);
            } else {
                box(c, r, 0x66FFFFFF, i == pos ? 0xFFFB8C00 : 0xFFBCAAA4, 8);
            }
        }
        for (int k = 0; k < tiles.length; k++) {
            if (used[k]) continue;
            tileRect(k, r);
            box(c, r, k == wrongTile ? 0xFFE53935 : PAL[k % PAL.length], 0, 10);
            text(c, "" + tiles[k], r.centerX(), r.centerY(), r.width() * 0.7f, Color.WHITE);
        }
        if (won) {
            for (int i = 0; i < 5; i++) star(c, w * (0.2f + i * 0.15f), h * 0.35f + (i % 2) * h * 0.02f, w * 0.05f);
        }
    }
}
