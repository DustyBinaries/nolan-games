package com.nolan.snakeletras;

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

public class GameView extends View {
    private static final int COLS = 10;
    private static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    private static final int READY = 0, RUNNING = 1, PAUSED = 2, OVER = 3;
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};

    private int rows = 20;
    private int cell = 16;
    private int offX, offY;

    private int[] sx = new int[COLS * 64];
    private int[] sy = new int[COLS * 64];
    private int len;
    private int dir, nextDir;
    private static final int NL = 3;                 // letters on the field: the right one + decoys
    private int[] lx = new int[NL], ly = new int[NL];
    private char[] lc = new char[NL];
    private String word = "";
    private int progress;                           // letters of the word eaten so far
    private long flashUntil;
    private int lastWord = -1;
    private int score, best;
    private int state = READY;
    private long delay;
    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final SharedPreferences prefs;

    private float downX, downY;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (state == RUNNING) {
                step();
                invalidate();
                sendEmptyMessageDelayed(0, delay);
            }
        }
    };

    public GameView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("snakeletras", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        cell = w / COLS;
        rows = (h - cell * 3) / cell;           // leave room for a score bar
        offX = (w - cell * COLS) / 2;
        offY = cell * 3 + (h - cell * 3 - rows * cell) / 2;
        reset();
    }

    private void reset() {
        len = 3;
        int cx = COLS / 2, cy = rows / 2;
        for (int i = 0; i < len; i++) { sx[i] = cx - i; sy[i] = cy; }
        dir = nextDir = RIGHT;
        score = 0;
        delay = 220;
        newWord();
        state = READY;
    }

    private void newWord() {
        int i;
        do { i = rnd.nextInt(Words.LIST.length); } while (i == lastWord);
        lastWord = i;
        word = Words.LIST[i];
        progress = 0;
        placeLetters();
    }

    private boolean occupied(int x, int y, int upTo) {
        for (int i = 0; i < len; i++) if (sx[i] == x && sy[i] == y) return true;
        for (int i = 0; i < upTo; i++) if (lx[i] == x && ly[i] == y) return true;
        return false;
    }

    /** Slot 0 holds the next letter of the word; the others are decoys that differ from it. */
    private void placeLetters() {
        char target = word.charAt(progress);
        for (int k = 0; k < NL; k++) {
            int x, y;
            do { x = rnd.nextInt(COLS); y = rnd.nextInt(rows); } while (occupied(x, y, k));
            lx[k] = x; ly[k] = y;
            if (k == 0) { lc[k] = target; continue; }
            char ch;
            boolean dup;
            do {
                ch = (char) ('A' + rnd.nextInt(26));
                dup = ch == target;
                for (int j = 1; j < k; j++) if (lc[j] == ch) dup = true;
            } while (dup);
            lc[k] = ch;
        }
    }

    private void start() {
        if (state == OVER) reset();
        state = RUNNING;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, delay);
        invalidate();
    }

    public void pause() {
        if (state == RUNNING) { state = PAUSED; handler.removeMessages(0); invalidate(); }
    }

    private void step() {
        dir = nextDir;
        int nx = sx[0] + DX[dir], ny = sy[0] + DY[dir];
        // walls wrap around: friendlier for a young player
        nx = (nx + COLS) % COLS;
        ny = (ny + rows) % rows;
        int hit = -1;
        for (int k = 0; k < NL; k++) if (lx[k] == nx && ly[k] == ny) hit = k;
        boolean eat = hit == 0;                    // only the right letter makes him grow
        int tail = eat ? len : len - 1;
        for (int i = 0; i < tail; i++) {
            if (sx[i] == nx && sy[i] == ny) { die(); return; }
        }
        if (eat && len >= sx.length) { die(); return; }
        for (int i = (eat ? len : len - 1); i > 0; i--) { sx[i] = sx[i - 1]; sy[i] = sy[i - 1]; }
        sx[0] = nx; sy[0] = ny;
        if (hit > 0) {                             // wrong letter: red flash, no penalty
            flashUntil = System.currentTimeMillis() + 250;
            lc[hit] = ' ';
            relocate(hit);
        } else if (eat) {
            len++;
            progress++;
            if (progress == word.length()) {       // word finished
                score++;
                len = Math.max(3, len - word.length());   // keep the snake short for the next word
                if (delay > 90) delay -= 8;
                newWord();
            } else {
                placeLetters();
            }
        }
    }

    private void relocate(int k) {
        char target = word.charAt(progress);
        int x, y;
        do { x = rnd.nextInt(COLS); y = rnd.nextInt(rows); } while (occupied(x, y, NL) );
        lx[k] = x; ly[k] = y;
        char ch;
        boolean dup;
        do {
            ch = (char) ('A' + rnd.nextInt(26));
            dup = ch == target;
            for (int j = 1; j < NL; j++) if (j != k && lc[j] == ch) dup = true;
        } while (dup);
        lc[k] = ch;
    }

    private void die() {
        state = OVER;
        if (score > best) { best = score; prefs.edit().putInt("best", best).commit(); }
    }

    private void turn(int d) {
        if (state == READY || state == PAUSED) start();
        if (((d + 2) & 3) != dir) nextDir = d;   // no 180° reversals
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: turn(UP); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: turn(RIGHT); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: turn(DOWN); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: turn(LEFT); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_SEARCH:
                if (state == RUNNING) pause(); else start();
                return true;
        }
        return super.onKeyDown(k, e);
    }

    @Override
    public boolean onTrackballEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (Math.abs(x) > Math.abs(y)) { if (x > 0.3f) turn(RIGHT); else if (x < -0.3f) turn(LEFT); }
        else { if (y > 0.3f) turn(DOWN); else if (y < -0.3f) turn(UP); }
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                float t = cell * 1.5f;
                if (Math.abs(dx) > t || Math.abs(dy) > t) {   // swipe
                    if (Math.abs(dx) > Math.abs(dy)) turn(dx > 0 ? RIGHT : LEFT);
                    else turn(dy > 0 ? DOWN : UP);
                    downX = e.getX(); downY = e.getY();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (Math.abs(e.getX() - downX) < cell && Math.abs(e.getY() - downY) < cell
                        && state != RUNNING) start();    // tap to start / resume
                return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Color.rgb(16, 24, 16));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(32, 52, 32));
        c.drawRect(offX, offY, offX + COLS * cell, offY + rows * cell, paint);

        // letters
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(cell * 1.05f);
        paint.setFakeBoldText(true);
        for (int k = 0; k < NL; k++) {
            float px = offX + lx[k] * cell + cell / 2f, py = offY + ly[k] * cell + cell / 2f;
            paint.setColor(Color.rgb(250, 210, 60));
            c.drawCircle(px, py, cell / 2f - 1, paint);
            paint.setColor(Color.BLACK);
            c.drawText(String.valueOf(lc[k]), px, py + cell * 0.36f, paint);
        }

        // snake
        for (int i = len - 1; i >= 0; i--) {
            paint.setColor(i == 0 ? Color.rgb(190, 255, 90) : Color.rgb(80, 200, 80));
            int l = offX + sx[i] * cell + 1, t = offY + sy[i] * cell + 1;
            c.drawRect(l, t, l + cell - 2, t + cell - 2, paint);
        }

        // header
        paint.setColor(Color.WHITE);
        paint.setTextSize(cell * 0.7f);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("Palavras: " + score, offX, cell * 0.85f, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText("Recorde: " + best, offX + COLS * cell, cell * 0.85f, paint);

        // the word: eaten letters are green, the next one is yellow, the rest are grey
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(cell * 1.6f);
        float step = Math.min(cell * 1.5f, COLS * cell / (float) Math.max(1, word.length()));
        float x0 = getWidth() / 2f - step * word.length() / 2f + step / 2f;
        for (int i = 0; i < word.length(); i++) {
            paint.setColor(i < progress ? Color.rgb(110, 230, 110)
                    : i == progress ? Color.rgb(255, 220, 60) : Color.rgb(130, 130, 130));
            c.drawText(String.valueOf(word.charAt(i)), x0 + i * step, cell * 2.6f, paint);
        }
        if (System.currentTimeMillis() < flashUntil) {
            paint.setColor(Color.argb(70, 255, 0, 0));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            postInvalidateDelayed(260);
        }

        paint.setTextAlign(Paint.Align.CENTER);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        if (state != RUNNING) {
            paint.setColor(Color.argb(170, 0, 0, 0));
            c.drawRect(0, cy - cell * 3, getWidth(), cy + cell * 3, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(cell * 1.5f);
            String title = state == OVER ? "Fim de jogo" : state == PAUSED ? "Pausado" : "COBRA LETRAS";
            c.drawText(title, cx, cy - cell * 0.3f, paint);
            paint.setTextSize(cell * 1.0f);
            c.drawText(state == OVER ? "Toque para jogar de novo" : "Toque para jogar", cx, cy + cell * 1.8f, paint);
        }
    }
}
