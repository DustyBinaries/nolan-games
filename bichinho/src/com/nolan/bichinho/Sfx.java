package com.nolan.bichinho;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.media.AudioManager;
import android.media.SoundPool;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sound effects (synthesized, cached as WAV) plus optional spoken audio. Any assets/audio/NAME.wav is loaded
 * as NAME, e.g. letter_b.wav and word_bola.wav. Missing sounds are silently skipped.
 */
public class Sfx {
    private static final int RATE = 22050;
    private final SoundPool pool = new SoundPool(6, AudioManager.STREAM_MUSIC, 0);
    private final ConcurrentHashMap<String, Integer> ids = new ConcurrentHashMap<String, Integer>();
    private volatile boolean released = false;
    private int voiceStream;

    public Sfx(final Context c) {
        new Thread(new Runnable() {
            public void run() { load(c); }
        }).start();
    }

    /** Plays an effect, layered over anything else. */
    public void sfx(String name) {
        Integer id = ids.get(name);
        if (id != null && !released) pool.play(id, 1f, 1f, 1, 0, 1f);
    }

    /** Plays a spoken clip, cutting off the previous one. */
    public void say(String name) {
        Integer id = ids.get(name);
        if (id != null && !released) {
            pool.stop(voiceStream);
            voiceStream = pool.play(id, 1f, 1f, 2, 0, 1f);
        }
    }

    public void release() {
        released = true;
        pool.release();
    }

    private void load(Context c) {
        // {freq, start, length} per note
        tone(c, "pop", new double[][] {{880, 0, 0.10}}, 0.15, false);
        tone(c, "ok", new double[][] {{659, 0, 0.25}, {784, 0.10, 0.35}}, 0.5, false);
        tone(c, "win", new double[][] {{523, 0, 0.3}, {659, 0.12, 0.3}, {784, 0.24, 0.3}, {1047, 0.36, 0.6}}, 1.0, false);
        tone(c, "no", new double[][] {{160, 0, 0.14}, {120, 0.12, 0.2}}, 0.35, true);

        AssetManager am = c.getAssets();
        try {
            String[] files = am.list("audio");
            for (int i = 0; files != null && i < files.length && !released; i++) {
                if (files[i].endsWith(".wav")) loadAsset(c, am, files[i]);
            }
        } catch (IOException e) {
            // no spoken audio
        }
    }

    private void loadAsset(Context c, AssetManager am, String file) {
        String name = file.substring(0, file.length() - 4);
        try {
            AssetFileDescriptor afd = am.openFd("audio/" + file);
            ids.put(name, pool.load(afd, 1));
            afd.close();
        } catch (IOException e) {
            // compressed asset: copy it out and load by path
            try {
                File f = new File(c.getCacheDir(), "voice_" + file);
                InputStream in = am.open("audio/" + file);
                FileOutputStream o = new FileOutputStream(f);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                o.close();
                in.close();
                ids.put(name, pool.load(f.getAbsolutePath(), 1));
            } catch (IOException e2) {
                // skip it
            }
        }
    }

    private void tone(Context c, String name, double[][] notes, double total, boolean buzz) {
        File f = new File(c.getCacheDir(), "sfx2_" + name + ".wav");
        if (!f.exists() || f.length() == 0) {
            int n = (int) (RATE * total);
            short[] pcm = new short[n];
            for (int k = 0; k < notes.length; k++) {
                int i0 = (int) (notes[k][1] * RATE);
                int len = (int) (notes[k][2] * RATE);
                for (int j = 0; j < len && i0 + j < n; j++) {
                    double t = j / (double) RATE;
                    double s = Math.sin(2 * Math.PI * notes[k][0] * t);
                    if (buzz) s = s > 0 ? 0.6 : -0.6;
                    double env = Math.min(1.0, j / 100.0) * Math.exp(-t * (buzz ? 6 : 5));
                    int v = pcm[i0 + j] + (int) (s * env * 9000);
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
