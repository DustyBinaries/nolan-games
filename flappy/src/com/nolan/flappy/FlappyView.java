package com.nolan.flappy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

public class FlappyView extends View {
    private static final int READY = 0, RUNNING = 1, PAUSED = 2, OVER = 3;
    private static final int FRAME_MS = 33;
    private static final int PIPES = 3;

    private int w = 240, h = 320, groundY = 280;
    private float unit = 1f;          // pixels per 1/320 of screen height

    // bird
    private float bx, by, vy, birdR;
    // pipes
    private final float[] px = new float[PIPES];
    private final float[] gapY = new float[PIPES];   // centre of the gap
    private final boolean[] passed = new boolean[PIPES];
    private float pipeW, gapH, pipeSpacing, speed;

    private float groundScroll, wing, deadTimer;
    private int score, best, state = READY;
    private final Random rnd = new Random();
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final SharedPreferences prefs;

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (state == RUNNING || state == OVER) {
                step();
                invalidate();
                sendEmptyMessageDelayed(0, FRAME_MS);
            }
        }
    };

    public FlappyView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("flappy", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw; h = nh;
        unit = h / 320f;
        groundY = (int) (h - 40 * unit);
        birdR = 11 * unit;
        pipeW = 44 * unit;
        gapH = 112 * unit;            // generous gap for a young player
        pipeSpacing = 150 * unit;
        speed = 2.2f * unit;
        reset();
    }

    private void reset() {
        bx = w * 0.28f;
        by = groundY / 2f;
        vy = 0;
        score = 0;
        deadTimer = 0;
        for (int i = 0; i < PIPES; i++) {
            px[i] = w + i * pipeSpacing;
            gapY[i] = randomGap();
            passed[i] = false;
        }
        state = READY;
    }

    private float randomGap() {
        float margin = 30 * unit + gapH / 2;
        return margin + rnd.nextFloat() * (groundY - 2 * margin);
    }

    private void flap() {
        vy = -6.2f * unit;
    }

    private void step() {
        groundScroll = (groundScroll + (state == RUNNING ? speed : 0)) % (24 * unit);
        wing += 0.4f;
        vy += 0.42f * unit;
        if (vy > 9 * unit) vy = 9 * unit;
        by += vy;

        if (state == OVER) {
            // fall to the ground, then stop animating
            if (by >= groundY - birdR) {
                by = groundY - birdR;
                state = OVER;
                handler.removeMessages(0);
                postInvalidate();
            }
            return;
        }

        if (by < birdR) { by = birdR; if (vy < 0) vy = 0; }

        for (int i = 0; i < PIPES; i++) {
            px[i] -= speed;
            if (px[i] + pipeW < 0) {
                float far = 0;
                for (int j = 0; j < PIPES; j++) if (px[j] > far) far = px[j];
                px[i] = far + pipeSpacing;
                gapY[i] = randomGap();
                passed[i] = false;
            }
            if (!passed[i] && px[i] + pipeW < bx - birdR) {
                passed[i] = true;
                score++;
            }
            // collision: shrink the bird's hitbox slightly to be forgiving
            float r = birdR * 0.8f;
            if (bx + r > px[i] && bx - r < px[i] + pipeW) {
                if (by - r < gapY[i] - gapH / 2 || by + r > gapY[i] + gapH / 2) die();
            }
        }
        if (by + birdR * 0.8f >= groundY) { by = groundY - birdR * 0.8f; die(); }
    }

    private void die() {
        if (state == OVER) return;
        state = OVER;
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).commit();
        }
        vy = -3 * unit;
    }

    // ---- input ----

    private void action() {
        switch (state) {
            case READY:
                state = RUNNING;
                flap();
                handler.removeMessages(0);
                handler.sendEmptyMessage(0);
                break;
            case RUNNING:
                flap();
                break;
            case PAUSED:
                state = RUNNING;
                handler.sendEmptyMessage(0);
                break;
            case OVER:
                reset();
                invalidate();
                break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) action();
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_SEARCH:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
                action();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    public void pause() {
        if (state == RUNNING) {
            state = PAUSED;
            handler.removeMessages(0);
            invalidate();
        }
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas c) {
        // sky
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(112, 197, 206));
        c.drawRect(0, 0, w, h, paint);

        // clouds
        paint.setColor(Color.argb(150, 255, 255, 255));
        c.drawCircle(w * 0.2f, h * 0.18f, 16 * unit, paint);
        c.drawCircle(w * 0.2f + 16 * unit, h * 0.18f + 4 * unit, 13 * unit, paint);
        c.drawCircle(w * 0.75f, h * 0.30f, 14 * unit, paint);
        c.drawCircle(w * 0.75f + 14 * unit, h * 0.30f + 3 * unit, 11 * unit, paint);

        // pipes
        for (int i = 0; i < PIPES; i++) drawPipe(c, px[i], gapY[i]);

        // ground
        paint.setColor(Color.rgb(222, 216, 149));
        c.drawRect(0, groundY, w, h, paint);
        paint.setColor(Color.rgb(115, 191, 46));
        c.drawRect(0, groundY, w, groundY + 8 * unit, paint);
        paint.setColor(Color.rgb(84, 140, 33));
        float stripe = 24 * unit;
        for (float x = -groundScroll; x < w; x += stripe) {
            c.drawRect(x, groundY + 8 * unit, x + stripe / 2, groundY + 12 * unit, paint);
        }

        drawBird(c);

        // score
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        if (state != READY) drawOutlined(c, String.valueOf(score), w / 2f, h * 0.14f, 40 * unit);

        if (state == READY) {
            drawOutlined(c, "FLAPPY", w / 2f, h * 0.30f, 38 * unit);
            drawOutlined(c, "Tap to fly!", w / 2f, h * 0.70f, 20 * unit);
            if (best > 0) drawOutlined(c, "Best: " + best, w / 2f, h * 0.78f, 16 * unit);
        } else if (state == PAUSED) {
            drawOutlined(c, "Paused", w / 2f, h * 0.40f, 30 * unit);
            drawOutlined(c, "Tap to continue", w / 2f, h * 0.48f, 16 * unit);
        } else if (state == OVER) {
            drawOutlined(c, "Game Over", w / 2f, h * 0.34f, 32 * unit);
            drawOutlined(c, "Score " + score + "   Best " + best, w / 2f, h * 0.43f, 17 * unit);
            drawOutlined(c, "Tap to try again", w / 2f, h * 0.52f, 17 * unit);
        }
        paint.setFakeBoldText(false);
    }

    private void drawOutlined(Canvas c, String s, float x, float y, float size) {
        paint.setTextSize(size);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2, size / 7));
        paint.setColor(Color.rgb(60, 40, 20));
        c.drawText(s, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        c.drawText(s, x, y, paint);
    }

    private void drawPipe(Canvas c, float x, float gy) {
        float top = gy - gapH / 2, bot = gy + gapH / 2;
        float cap = 14 * unit, ext = 4 * unit;
        paint.setStyle(Paint.Style.FILL);
        // body
        paint.setColor(Color.rgb(115, 191, 46));
        c.drawRect(x, 0, x + pipeW, top, paint);
        c.drawRect(x, bot, x + pipeW, groundY, paint);
        // caps
        c.drawRect(x - ext, top - cap, x + pipeW + ext, top, paint);
        c.drawRect(x - ext, bot, x + pipeW + ext, bot + cap, paint);
        // highlight
        paint.setColor(Color.rgb(160, 225, 90));
        c.drawRect(x + 4 * unit, 0, x + 9 * unit, top - cap, paint);
        c.drawRect(x + 4 * unit, bot + cap, x + 9 * unit, groundY, paint);
        // outline
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, 2 * unit));
        paint.setColor(Color.rgb(60, 80, 30));
        c.drawRect(x, -5, x + pipeW, top - cap, paint);
        c.drawRect(x, bot + cap, x + pipeW, groundY, paint);
        c.drawRect(x - ext, top - cap, x + pipeW + ext, top, paint);
        c.drawRect(x - ext, bot, x + pipeW + ext, bot + cap, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawBird(Canvas c) {
        c.save();
        float angle = state == READY ? 0 : Math.max(-25f, Math.min(80f, vy / unit * 6f));
        float yy = state == READY ? by + (float) Math.sin(wing * 0.5f) * 4 * unit : by;
        c.rotate(angle, bx, yy);
        paint.setStyle(Paint.Style.FILL);
        // body
        paint.setColor(Color.rgb(250, 210, 40));
        rect.set(bx - birdR * 1.2f, yy - birdR, bx + birdR * 1.2f, yy + birdR);
        c.drawOval(rect, paint);
        // belly
        paint.setColor(Color.rgb(255, 240, 170));
        rect.set(bx - birdR * 0.8f, yy + birdR * 0.1f, bx + birdR * 0.9f, yy + birdR * 0.85f);
        c.drawOval(rect, paint);
        // wing
        paint.setColor(Color.rgb(235, 160, 30));
        float wy = yy + (float) Math.sin(wing) * 3 * unit;
        rect.set(bx - birdR * 1.0f, wy - birdR * 0.25f, bx - birdR * 0.1f, wy + birdR * 0.55f);
        c.drawOval(rect, paint);
        // eye
        paint.setColor(Color.WHITE);
        c.drawCircle(bx + birdR * 0.6f, yy - birdR * 0.35f, birdR * 0.4f, paint);
        paint.setColor(Color.BLACK);
        c.drawCircle(bx + birdR * 0.75f, yy - birdR * 0.35f, birdR * 0.18f, paint);
        // beak
        paint.setColor(Color.rgb(240, 90, 40));
        rect.set(bx + birdR * 0.8f, yy - birdR * 0.1f, bx + birdR * 1.7f, yy + birdR * 0.45f);
        c.drawOval(rect, paint);
        c.restore();
    }
}
