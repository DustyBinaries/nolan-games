package com.nolan.piano;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.SoundPool;
import android.view.MotionEvent;
import android.view.View;

/** A 10-white-key piano (C4 to E5). Touch or slide a finger across the keys. */
public class PianoView extends View {
    private static final int RATE = 22050;
    private static final double SECONDS = 1.3;

    // Semitones above C4 for the white keys, and the black keys that sit after white key i (-1 = none).
    private static final int[] WHITE = {0, 2, 4, 5, 7, 9, 11, 12, 14, 16};
    private static final int[] BLACK_AFTER = {1, 3, -1, 6, 8, 10, -1, 13, 15, -1};
    private static final String[] NAMES = {"C", "D", "E", "F", "G", "A", "B", "C", "D", "E"};
    private static final int[] COLORS = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF7CB342, 0xFF00ACC1,
        0xFF1E88E5, 0xFF8E24AA, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835};

    private final SoundPool pool = new SoundPool(6, AudioManager.STREAM_MUSIC, 0);
    private final int[] soundIds = new int[17];   // indexed by semitone
    private final int[] streamIds = new int[17];
    private volatile boolean ready = false;
    private volatile boolean released = false;
    private volatile int loaded = 0;
    private final File dir;

    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private int pressedSemi = -1;

    public PianoView(Context c) {
        super(c);
        dir = c.getCacheDir();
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

    /** Writes each note as a WAV in the cache dir (only the first time) and hands it to SoundPool. */
    private void buildSounds() {
        for (int s = 0; s < soundIds.length && !released; s++) {
            File f = new File(dir, "note" + s + ".wav");
            if (!f.exists() || f.length() == 0) {
                try {
                    writeWav(f, synth(261.6256 * Math.pow(2, s / 12.0)));
                } catch (IOException e) {
                    f.delete();
                    continue;
                }
            }
            soundIds[s] = pool.load(f.getAbsolutePath(), 1);
        }
    }

    private static final int TABLE = 1024;
    private static final float[] SINE = new float[TABLE];
    static {
        for (int i = 0; i < TABLE; i++) SINE[i] = (float) Math.sin(2 * Math.PI * i / TABLE);
    }

    /** A soft piano-ish tone: a few harmonics with a fast attack and exponential decay (table-based, fast). */
    private short[] synth(double freq) {
        int n = (int) (RATE * SECONDS);
        short[] out = new short[n];
        float[] amp = {1.0f, 0.5f, 0.25f, 0.12f};
        float[] decay = new float[amp.length];
        float[] level = new float[amp.length];
        float[] phase = new float[amp.length];
        float[] step = new float[amp.length];
        for (int h = 0; h < amp.length; h++) {
            decay[h] = (float) Math.exp(-(2.0 + h * 1.5) / RATE);
            level[h] = amp[h];
            step[h] = (float) (freq * (h + 1) * TABLE / RATE);
        }
        int attack = RATE / 200;   // 5 ms, avoids a click
        int tail = 2000;           // fade out at the very end
        for (int i = 0; i < n; i++) {
            float v = 0;
            for (int h = 0; h < amp.length; h++) {
                v += level[h] * SINE[(int) phase[h] & (TABLE - 1)];
                level[h] *= decay[h];
                phase[h] += step[h];
                if (phase[h] >= TABLE) phase[h] -= TABLE;
            }
            float env = i < attack ? i / (float) attack : 1f;
            if (n - i < tail) env *= (n - i) / (float) tail;
            out[i] = (short) (v * env * 9000);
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

    private void play(int semi) {
        pool.stop(streamIds[semi]);   // restart the note instead of layering it
        streamIds[semi] = pool.play(soundIds[semi], 1f, 1f, 1, 0, 1f);
    }

    public void release() {
        released = true;
        ready = false;
        pool.release();
    }

    // ---- geometry ----

    private float whiteW() { return getWidth() / (float) WHITE.length; }
    private float blackW() { return whiteW() * 0.6f; }
    private float blackH() { return getHeight() * 0.6f; }

    private float blackLeft(int i) { return (i + 1) * whiteW() - blackW() / 2; }

    /** Returns the semitone under (x, y), or -1. Black keys win over white. */
    private int hit(float x, float y) {
        if (y < 0 || y > getHeight() || x < 0 || x >= getWidth()) return -1;
        if (y < blackH()) {
            for (int i = 0; i < WHITE.length; i++) {
                if (BLACK_AFTER[i] >= 0 && x >= blackLeft(i) && x < blackLeft(i) + blackW()) {
                    return BLACK_AFTER[i];
                }
            }
        }
        int i = Math.min(WHITE.length - 1, (int) (x / whiteW()));
        return WHITE[i];
    }

    // ---- input ----

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getAction();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pressedSemi = -1;
            invalidate();
            return true;
        }
        int semi = hit(e.getX(), e.getY());
        if (semi != pressedSemi) {
            pressedSemi = semi;
            if (semi >= 0 && ready) play(semi);
            invalidate();
        }
        return true;
    }

    // ---- drawing ----

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float ww = whiteW();
        c.drawColor(0xFF222222);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < WHITE.length; i++) {
            boolean down = WHITE[i] == pressedSemi;
            paint.setColor(down ? COLORS[i] : Color.WHITE);
            rect.set(i * ww + 1, 0, (i + 1) * ww - 1, h - 2);
            c.drawRoundRect(rect, 6, 6, paint);

            paint.setColor(down ? Color.WHITE : 0xFF555555);
            paint.setTextSize(Math.max(14, ww * 0.5f));
            c.drawText(NAMES[i], i * ww + ww / 2, h - 14, paint);
        }
        for (int i = 0; i < WHITE.length; i++) {
            if (BLACK_AFTER[i] < 0) continue;
            boolean down = BLACK_AFTER[i] == pressedSemi;
            paint.setColor(down ? COLORS[i] : Color.BLACK);
            float l = blackLeft(i);
            rect.set(l, 0, l + blackW(), blackH());
            c.drawRoundRect(rect, 4, 4, paint);
        }
        if (!ready) {
            paint.setColor(0xCC000000);
            c.drawRect(0, 0, w, h, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(24);
            c.drawText("Loading...", w / 2, h / 2, paint);
        }
    }
}
