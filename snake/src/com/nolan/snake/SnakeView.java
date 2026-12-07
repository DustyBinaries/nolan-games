package com.nolan.snake;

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

public class SnakeView extends View {
    private static final int COLS = 15;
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
    private int foodX, foodY;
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

    public SnakeView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("snake", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        cell = w / COLS;
        rows = (h - cell * 2) / cell;           // leave room for a score bar
        offX = (w - cell * COLS) / 2;
        offY = cell * 2 + (h - cell * 2 - rows * cell) / 2;
        reset();
    }

    private void reset() {
        len = 3;
        int cx = COLS / 2, cy = rows / 2;
        for (int i = 0; i < len; i++) { sx[i] = cx - i; sy[i] = cy; }
        dir = nextDir = RIGHT;
        score = 0;
        delay = 220;
        placeFood();
        state = READY;
    }

    private void placeFood() {
        while (true) {
            int x = rnd.nextInt(COLS), y = rnd.nextInt(rows);
            boolean free = true;
            for (int i = 0; i < len; i++) if (sx[i] == x && sy[i] == y) { free = false; break; }
            if (free) { foodX = x; foodY = y; return; }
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
        boolean eat = nx == foodX && ny == foodY;
        int tail = eat ? len : len - 1;
        for (int i = 0; i < tail; i++) {
            if (sx[i] == nx && sy[i] == ny) { die(); return; }
        }
        if (eat && len >= sx.length) { die(); return; }
        for (int i = (eat ? len : len - 1); i > 0; i--) { sx[i] = sx[i - 1]; sy[i] = sy[i - 1]; }
        sx[0] = nx; sy[0] = ny;
        if (eat) {
            len++;
            score++;
            if (delay > 90) delay -= 6;
            placeFood();
        }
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

        // food
        paint.setColor(Color.rgb(230, 50, 50));
        c.drawCircle(offX + foodX * cell + cell / 2f, offY + foodY * cell + cell / 2f, cell / 2f - 1, paint);

        // snake
        for (int i = len - 1; i >= 0; i--) {
            paint.setColor(i == 0 ? Color.rgb(190, 255, 90) : Color.rgb(80, 200, 80));
            int l = offX + sx[i] * cell + 1, t = offY + sy[i] * cell + 1;
            c.drawRect(l, t, l + cell - 2, t + cell - 2, paint);
        }

        // header
        paint.setColor(Color.WHITE);
        paint.setTextSize(cell * 1.1f);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("Score: " + score, offX, cell * 1.4f, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText("Best: " + best, offX + COLS * cell, cell * 1.4f, paint);

        paint.setTextAlign(Paint.Align.CENTER);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        if (state != RUNNING) {
            paint.setColor(Color.argb(170, 0, 0, 0));
            c.drawRect(0, cy - cell * 3, getWidth(), cy + cell * 3, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(cell * 1.8f);
            String title = state == OVER ? "Game Over" : state == PAUSED ? "Paused" : "SNAKE";
            c.drawText(title, cx, cy - cell * 0.3f, paint);
            paint.setTextSize(cell * 1.0f);
            c.drawText(state == OVER ? "Tap to play again" : "Tap or press OK to play", cx, cy + cell * 1.8f, paint);
        }
    }
}
