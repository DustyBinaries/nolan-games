package com.nolan.balao;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.SoundPool;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentHashMap;

/** Synthesized effects (SoundPool) plus spoken prompts assets/audio/say_<syl>.wav (MediaPlayer, one at a time). */
public class Sfx {
    private static final int RATE = 22050;
    private final Context ctx;
    private final SoundPool pool = new SoundPool(4, AudioManager.STREAM_MUSIC, 0);
    private final ConcurrentHashMap<String, Integer> ids = new ConcurrentHashMap<String, Integer>();
    private MediaPlayer mp;
    private volatile boolean released = false;

    public Sfx(Context c) {
        ctx = c.getApplicationContext();
        final Context cc = c;
        new Thread(new Runnable() {
            public void run() {
                tone(cc, "pop", new double[][] {{700, 0, 0.05}, {1200, 0.02, 0.08}}, 0.15, false);
                tone(cc, "win", new double[][] {{523, 0, 0.3}, {659, 0.12, 0.3}, {784, 0.24, 0.3}, {1047, 0.36, 0.6}}, 1.0, false);
                tone(cc, "no", new double[][] {{160, 0, 0.14}, {120, 0.12, 0.2}}, 0.35, true);
            }
        }).start();
    }

    public void sfx(String name) {
        Integer id = ids.get(name);
        if (id != null && !released) pool.play(id, 1f, 1f, 1, 0, 1f);
    }

    /** Says "Estoure o <syl>". */
    public synchronized void say(String syl) {
        if (released) return;
        stopVoice();
        try {
            AssetFileDescriptor afd = ctx.getAssets().openFd("audio/say_" + syl.toLowerCase() + ".wav");
            mp = new MediaPlayer();
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            mp.prepare();
            mp.start();
        } catch (Exception e) {
            stopVoice();
        }
    }

    private void stopVoice() {
        if (mp != null) {
            try { mp.release(); } catch (Exception e) { }
            mp = null;
        }
    }

    public synchronized void release() {
        released = true;
        stopVoice();
        pool.release();
    }

    private void tone(Context c, String name, double[][] notes, double total, boolean buzz) {
        File f = new File(c.getCacheDir(), "bsfx_" + name + ".wav");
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
                    double env = Math.min(1.0, j / 60.0) * Math.exp(-t * (buzz ? 6 : 5));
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
