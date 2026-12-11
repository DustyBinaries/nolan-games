package com.nolan.drums;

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

/** A 4x2 grid of drum pads. Tap a pad, or slide a finger across pads. */
public class DrumView extends View {
    private static final int RATE = DrumSynth.RATE;
    private static final int COLS = 4, ROWS = 2;
    private static final int N = COLS * ROWS;

    private static final String[] NAMES = {"CRASH", "HI-HAT", "OPEN HAT", "CLAP", "TOM 1", "SNARE", "TOM 2", "KICK"};
    private static final int[] COLORS = {
        0xFFFDD835, 0xFFFB8C00, 0xFF7CB342, 0xFF8E24AA,
        0xFF00ACC1, 0xFFE53935, 0xFF1E88E5, 0xFFD81B60};

    private final SoundPool pool = new SoundPool(6, AudioManager.STREAM_MUSIC, 0);
    private final int[] soundIds = new int[N];
    private final int[] streamIds = new int[N];
    private final long[] hitAt = new long[N];   // when each pad was last struck, for the flash
    private volatile boolean ready = false;
    private volatile boolean released = false;
    private volatile int loaded = 0;
    private final File dir;

    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private int pressed = -1;

    public DrumView(Context c) {
        super(c);
        dir = c.getCacheDir();
        paint.setAntiAlias(true);
        paint.setTextAlign(Paint.Align.CENTER);
        pool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            public void onLoadComplete(SoundPool sp, int id, int status) {
                if (++loaded >= N && !released) {
                    ready = true;
                    postInvalidate();
                }
            }
        });
        new Thread(new Runnable() {
            public void run() { buildSounds(); }
        }).start();
    }

    private void buildSounds() {
        for (int s = 0; s < N && !released; s++) {
            File f = new File(dir, "drum2_" + s + ".wav");
            if (!f.exists() || f.length() == 0) {
                try {
                    writeWav(f, DrumSynth.synth(s));
                } catch (IOException e) {
                    f.delete();
                    continue;
                }
            }
            soundIds[s] = pool.load(f.getAbsolutePath(), 1);
        }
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

    private void play(int pad) {
        // hats choke each other like a real kit
        if (pad == 1) pool.stop(streamIds[2]);
        if (pad == 2) pool.stop(streamIds[1]);
        pool.stop(streamIds[pad]);
        streamIds[pad] = pool.play(soundIds[pad], 1f, 1f, 1, 0, 1f);
        hitAt[pad] = System.currentTimeMillis();
    }

    public void release() {
        released = true;
        ready = false;
        pool.release();
    }

    // ---- input ----

    private int hit(float x, float y) {
        if (x < 0 || y < 0 || x >= getWidth() || y >= getHeight()) return -1;
        int col = (int) (x / (getWidth() / (float) COLS));
        int row = (int) (y / (getHeight() / (float) ROWS));
        return Math.min(ROWS - 1, row) * COLS + Math.min(COLS - 1, col);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getAction();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pressed = -1;
            invalidate();
            return true;
        }
        int pad = hit(e.getX(), e.getY());
        if (pad != pressed) {
            pressed = pad;
            if (pad >= 0 && ready) play(pad);
            invalidate();
        }
        return true;
    }

    // ---- drawing ----

    private static final long FLASH_MS = 220;

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float pw = w / (float) COLS, ph = h / (float) ROWS;
        long now = System.currentTimeMillis();
        boolean animating = false;
        c.drawColor(0xFF222222);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < N; i++) {
            float col = i % COLS, row = i / COLS;
            float l = col * pw, t = row * ph;
            float glow = 1f - (now - hitAt[i]) / (float) FLASH_MS;   // 1 right after a hit, 0 when faded
            if (glow < 0) glow = 0;
            if (i == pressed) glow = Math.max(glow, 0.7f);
            if (glow > 0) animating = true;

            int base = COLORS[i];
            int dim = blend(base, 0xFF222222, 0.55f);
            int fill = blend(dim, Color.WHITE, glow * 0.6f);
            paint.setColor(fill);
            float inset = 6 + glow * 3;
            rect.set(l + 6, t + 6, l + pw - 6, t + ph - 6);
            c.drawRoundRect(rect, 18, 18, paint);

            paint.setColor(base);
            rect.set(l + 6 + inset - 6, t + 6 + inset - 6, l + pw - 6 - (inset - 6), t + ph - 6 - (inset - 6));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4);
            c.drawRoundRect(rect, 18, 18, paint);
            paint.setStyle(Paint.Style.FILL);

            paint.setColor(Color.WHITE);
            paint.setTextSize(Math.max(14, Math.min(pw * 0.17f, 30)));
            c.drawText(NAMES[i], l + pw / 2, t + ph / 2 + paint.getTextSize() / 3, paint);
        }
        if (!ready) {
            paint.setColor(0xCC000000);
            c.drawRect(0, 0, w, h, paint);
            paint.setColor(Color.WHITE);
            paint.setTextSize(24);
            c.drawText("Loading...", w / 2, h / 2, paint);
        }
        if (animating) postInvalidateDelayed(30);
    }

    private static int blend(int a, int b, float t) {
        int r = (int) (Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }
}
