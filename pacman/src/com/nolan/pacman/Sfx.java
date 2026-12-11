package com.nolan.pacman;

import android.content.Context;
import android.media.AudioManager;
import android.media.SoundPool;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentHashMap;

/** Synthesized sound effects, cached as WAV files and played through SoundPool. */
public class Sfx {
    private static final int RATE = 22050;
    private final SoundPool pool = new SoundPool(6, AudioManager.STREAM_MUSIC, 0);
    private final ConcurrentHashMap<String, Integer> ids = new ConcurrentHashMap<String, Integer>();
    private volatile boolean released = false;

    public Sfx(final Context c) {
        new Thread(new Runnable() {
            public void run() { load(c); }
        }).start();
    }

    public void play(String name) {
        Integer id = ids.get(name);
        if (id != null && !released) pool.play(id, 1f, 1f, 1, 0, 1f);
    }

    public void release() {
        released = true;
        pool.release();
    }

    private void load(Context c) {
        // segment: {freqStart, freqEnd, start, length}
        tone(c, "chomp1", new double[][] {{500, 250, 0, 0.07}}, 0.09, 0.5);
        tone(c, "chomp2", new double[][] {{250, 500, 0, 0.07}}, 0.09, 0.5);
        tone(c, "power", new double[][] {{300, 900, 0, 0.12}, {300, 900, 0.12, 0.12}}, 0.26, 0.6);
        tone(c, "ghost", new double[][] {{300, 1200, 0, 0.25}}, 0.27, 0.6);
        tone(c, "die", new double[][] {{900, 150, 0, 0.5}, {500, 100, 0.55, 0.4}, {300, 60, 0.95, 0.4}}, 1.4, 0.6);
        tone(c, "win", new double[][] {{523, 523, 0, 0.14}, {659, 659, 0.14, 0.14}, {784, 784, 0.28, 0.14}, {1047, 1047, 0.42, 0.4}}, 0.9, 0.5);
        tone(c, "start", new double[][] {{392, 392, 0, 0.12}, {523, 523, 0.12, 0.12}, {659, 659, 0.24, 0.12}, {784, 784, 0.36, 0.3}}, 0.7, 0.5);
    }

    private void tone(Context c, String name, double[][] segs, double total, double vol) {
        File f = new File(c.getCacheDir(), "pac_" + name + ".wav");
        if (!f.exists() || f.length() == 0) {
            int n = (int) (RATE * total);
            short[] pcm = new short[n];
            for (int k = 0; k < segs.length; k++) {
                int i0 = (int) (segs[k][2] * RATE);
                int len = (int) (segs[k][3] * RATE);
                double phase = 0;
                for (int j = 0; j < len && i0 + j < n; j++) {
                    double u = j / (double) len;
                    double fr = segs[k][0] + (segs[k][1] - segs[k][0]) * u;
                    phase += 2 * Math.PI * fr / RATE;
                    double s = Math.sin(phase) > 0 ? 1 : -1; // square wave: arcade feel
                    double env = Math.min(1.0, j / 80.0) * (1 - 0.7 * u);
                    int v = pcm[i0 + j] + (int) (s * env * vol * 9000);
                    pcm[i0 + j] = (short) Math.max(-32000, Math.min(32000, v));
                }
            }
            try {
                writeWav(f, pcm);
            } catch (IOException e) {
                f.delete();
                return;
            }
        }
        ids.put(name, pool.load(f.getAbsolutePath(), 1));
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
}
