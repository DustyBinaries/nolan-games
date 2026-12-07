package com.nolan.simon;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/** Simon: watch the sequence of lights and sounds, then repeat it. Four big pads. */
public class SimonView extends View {
    private static final int RATE = 22050;
    private static final int PADS = 4;
    private static final int ERROR = PADS;   // sound index of the "wrong" buzzer

    // Pad layout (clockwise from top-left): green, red, blue, yellow.
    private static final int[] DIM = {0xFF1B7A2B, 0xFF8E1B1B, 0xFF1B3A8E, 0xFF9A8A12};
    private static final int[] BRIGHT = {0xFF4CFF6A, 0xFFFF5A5A, 0xFF5A8CFF, 0xFFFFF050};
    private static final double[] FREQ = {392.00, 329.63, 261.63, 196.00};   // G4 E4 C4 G3

    private enum State { IDLE, SHOWING, INPUT, OVER }

    private final SoundPool pool = new SoundPool(4, AudioManager.STREAM_MUSIC, 0);
    private final int[] soundIds = new int[PADS + 1];
    private int stream = 0;
    private volatile boolean ready = false;
    private volatile boolean released = false;
    private volatile int loaded = 0;
    private final File dir;

    private final Handler handler = new Handler();
    private final Random rnd = new Random();
    private final int[] seq = new int[200];
    private int len = 0;        // current sequence length
    private int showIdx = 0;    // next step to show
    private int inputIdx = 0;   // next step the player must press
    private int lit = -1;       // pad currently lit
    private State state = State.IDLE;
    private int best;
    private int gen = 0;        // bumps to cancel pending callbacks
    private final SharedPreferences prefs;

    private final Paint paint = new Paint();
    private final RectF rect = new RectF();

    public SimonView(Context c) {
        super(c);
        dir = c.getCacheDir();
        prefs = c.getSharedPreferences("simon", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        paint.setAntiAlias(true);
        paint.setTextAlign(Paint.Align.CENTER);
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            public void onLoadComplete(SoundPool sp, int id, int status) {
                if (++loaded >= soundIds.length && !released) {
                    ready = true;
                    postInvalidate();
                }
            }
        });
        new Thread(new Runnable() {
            public void run() { buildSounds(); }
        }).start();
    }

    // ---- sound ----

    private void buildSounds() {
        for (int s = 0; s < soundIds.length && !released; s++) {
            File f = new File(dir, "simon" + s + ".wav");
            if (!f.exists() || f.length() == 0) {
                try {
                    writeWav(f, s == ERROR ? buzz() : tone(FREQ[s]));
                } catch (IOException e) {
                    f.delete();
                    continue;
                }
            }
            soundIds[s] = pool.load(f.getAbsolutePath(), 1);
        }
    }

    /** A clear, slightly organ-like tone (sine + 2nd and 3rd harmonics), 0.7 s with soft edges. */
    private static short[] tone(double f) {
        int n = (int) (RATE * 0.7);
        short[] out = new short[n];
        int fade = RATE / 100;
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * f * i / RATE;
            double v = Math.sin(t) + 0.3 * Math.sin(2 * t) + 0.15 * Math.sin(3 * t);
            double env = Math.min(1.0, Math.min(i, n - i) / (double) fade);
            out[i] = (short) (v * env * 8500);
        }
        return out;
    }

    /** Low raspy buzzer for a wrong answer. */
    private static short[] buzz() {
        int n = (int) (RATE * 0.8);
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            double ph = (i * 110.0 / RATE) % 1.0;
            double v = ph < 0.5 ? 1 : -1;   // square wave
            double env = Math.min(1.0, (n - i) / (double) (RATE / 4));
            out[i] = (short) (v * env * 6000);
        }
        return out;
    }

    private static void writeWav(File f, short[] pcm) throws IOException {
        int bytes = pcm.length * 2;
        ByteBuffer b = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
         .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes()).putInt(bytes);
        for (int i = 0; i < pcm.length; i++) b.putShort(pcm[i]);
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(b.array()); } finally { o.close(); }
    }

    private void play(int s) {
        stopSound();
        stream = pool.play(soundIds[s], 1f, 1f, 1, 0, 1f);
    }

    private void stopSound() {
        if (stream != 0) pool.stop(stream);
        stream = 0;
    }

    // ---- game logic ----

    private void startGame() {
        len = 0;
        addStep();
    }

    private void addStep() {
        seq[len++] = rnd.nextInt(PADS);
        state = State.SHOWING;
        showIdx = 0;
        lit = -1;
        final int g = ++gen;
        invalidate();
        handler.postDelayed(new Runnable() {
            public void run() { if (g == gen) showNext(g); }
        }, 800);
    }

    /** Lights the next pad of the sequence; gets quicker as the sequence grows. */
    private void showNext(final int g) {
        if (showIdx >= len) {
            state = State.INPUT;
            inputIdx = 0;
            lit = -1;
            invalidate();
            return;
        }
        int pad = seq[showIdx++];
        light(pad);
        int on = len < 6 ? 550 : len < 10 ? 420 : 300;
        final int off = on / 3;
        handler.postDelayed(new Runnable() {
            public void run() {
                if (g != gen) return;
                unlight();
                handler.postDelayed(new Runnable() {
                    public void run() { if (g == gen) showNext(g); }
                }, off);
            }
        }, on);
    }

    private void light(int pad) {
        lit = pad;
        if (ready) play(pad);
        invalidate();
    }

    private void unlight() {
        lit = -1;
        stopSound();
        invalidate();
    }

    private void press(int pad) {
        light(pad);
        final int g = ++gen;
        handler.postDelayed(new Runnable() {
            public void run() { if (g == gen && state != State.SHOWING) unlight(); }
        }, 250);
        if (pad != seq[inputIdx]) {
            gameOver();
            return;
        }
        inputIdx++;
        if (inputIdx >= len) {
            final int g2 = gen;
            handler.postDelayed(new Runnable() {
                public void run() { if (g2 == gen) { unlight(); addStep(); } }
            }, 600);
            state = State.SHOWING;   // ignore taps until the next round starts
        }
    }

    private void gameOver() {
        state = State.OVER;
        int score = len - 1;
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).commit();
        }
        if (ready) play(ERROR);
        final int g = ++gen;
        handler.postDelayed(new Runnable() {
            public void run() { if (g == gen) { lit = -1; invalidate(); } }
        }, 800);
        lit = -2;   // flash all pads
        invalidate();
    }

    public void pause() {
        gen++;
        handler.removeCallbacksAndMessages(null);
        stopSound();
        lit = -1;
        if (state != State.IDLE) state = State.OVER;
        invalidate();
    }

    public void release() {
        released = true;
        ready = false;
        gen++;
        handler.removeCallbacksAndMessages(null);
        pool.release();
    }

    // ---- geometry ----

    private float cx() { return getWidth() / 2f; }
    private float cy() { return getHeight() / 2f; }
    private float radius() { return Math.min(getWidth(), getHeight()) / 2f - 6; }
    private float hub() { return radius() * 0.3f; }

    /** 0..3 for a pad, 4 for the center hub, -1 outside. */
    private int hit(float x, float y) {
        float dx = x - cx(), dy = y - cy();
        float d2 = dx * dx + dy * dy;
        float r = radius();
        if (d2 > r * r) return -1;
        if (d2 < hub() * hub()) return PADS;
        return dy < 0 ? (dx < 0 ? 0 : 1) : (dx < 0 ? 3 : 2);
    }

    // ---- input ----

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        int p = hit(e.getX(), e.getY());
        if (state == State.INPUT && p >= 0 && p < PADS) {
            press(p);
        } else if ((state == State.IDLE || state == State.OVER) && p >= 0 && ready) {
            startGame();
        }
        return true;
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas c) {
        float x = cx(), y = cy(), r = radius();
        c.drawColor(0xFF111111);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < PADS; i++) {
            boolean on = lit == i || lit == -2;
            paint.setColor(on ? BRIGHT[i] : DIM[i]);
            rect.set(x - r, y - r, x + r, y + r);
            // pads are 90-degree wedges: green top-left, red top-right, blue bottom-right, yellow bottom-left
            float start = 180 + i * 90;
            c.drawArc(rect, start + 1.5f, 87, true, paint);
        }
        // black cross and hub
        paint.setColor(0xFF111111);
        c.drawRect(x - 3, y - r, x + 3, y + r, paint);
        c.drawRect(x - r, y - 3, x + r, y + 3, paint);
        float h = hub();
        paint.setColor(0xFF111111);
        c.drawCircle(x, y, h + 6, paint);
        paint.setColor(0xFFEEEEEE);
        c.drawCircle(x, y, h, paint);

        paint.setColor(0xFF222222);
        if (state == State.IDLE || state == State.OVER) {
            paint.setTextSize(h * 0.5f);
            c.drawText(state == State.IDLE ? "PLAY" : "AGAIN", x, y + h * 0.18f, paint);
        } else {
            paint.setTextSize(h * 1.1f);
            c.drawText(String.valueOf(len), x, y + h * 0.38f, paint);
        }

        paint.setColor(0xFFCCCCCC);
        paint.setTextSize(18);
        c.drawText("Best " + best, 44, 26, paint);
        if (state == State.OVER) {
            paint.setColor(0xFFFFFFFF);
            paint.setTextSize(22);
            c.drawText("Score " + (len - 1), getWidth() - 50, 26, paint);
        }
        if (state == State.SHOWING && lit != -2) {
            paint.setColor(0xFFCCCCCC);
            paint.setTextSize(18);
            c.drawText("Watch!", getWidth() - 40, 26, paint);
        } else if (state == State.INPUT) {
            paint.setColor(0xFFCCCCCC);
            paint.setTextSize(18);
            c.drawText("Your turn!", getWidth() - 50, 26, paint);
        }
        if (!ready) {
            paint.setColor(0xCC000000);
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(24);
            c.drawText("Loading...", x, y, paint);
        }
    }
}
