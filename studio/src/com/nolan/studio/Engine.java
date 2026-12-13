package com.nolan.studio;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Process;

/** Sample-accurate step sequencer + mixer streaming into one AudioTrack. */
public class Engine implements Runnable {
    public static final int RATE = Synth.RATE;
    private static final int CHUNK = 512;

    // ---- shared sample bank, built once per process ----
    private static final short[][] drums = new short[6][];
    private static final short[][][] mel = new short[2][Song.ROWS][];
    private static volatile boolean ready = false, started = false;

    public static boolean isReady() { return ready; }

    public static synchronized void buildSamples() {
        if (started) return;
        started = true;
        new Thread(new Runnable() {
            public void run() {
                for (int i = 0; i < 6; i++) drums[i] = Synth.drum(Song.PAD[i]);
                for (int r = 0; r < Song.ROWS; r++) {
                    mel[0][r] = Synth.bass(Song.freq(6, r));
                    mel[1][r] = Synth.lead(Song.freq(7, r));
                }
                ready = true;
            }
        }).start();
    }

    private static short[] sample(int ch, int note) {
        if (!ready) return null;
        return ch < Song.MEL0 ? drums[ch] : mel[ch - Song.MEL0][note];
    }

    // ---- engine ----
    private final Song song;
    private final Object lock = new Object();
    private Thread thread;
    private volatile boolean running;
    private volatile boolean playing;
    /** Step most recently triggered, or -1 when stopped. */
    public volatile int step = -1;
    private double countdown;
    private int nextStep;

    // two voice slots per channel so a retrigger doesn't chop the previous tail
    private final short[][] vb = new short[Song.CH * 2][];
    private final int[] vp = new int[Song.CH * 2];
    private final int[] vg = new int[Song.CH * 2];
    private final int[] flip = new int[Song.CH];
    private final int[] acc = new int[CHUNK];
    private final short[] out = new short[CHUNK];

    public Engine(Song song) { this.song = song; }

    public boolean isPlaying() { return playing; }

    public void start() {
        if (running) return;
        running = true;
        thread = new Thread(this, "audio");
        thread.start();
    }

    public void stop() {
        running = false;
        playing = false;
        step = -1;
        if (thread != null) {
            try { thread.join(1000); } catch (InterruptedException e) { }
            thread = null;
        }
    }

    public void setPlaying(boolean p) {
        synchronized (lock) {
            if (p) { countdown = 0; nextStep = 0; }
            playing = p;
            if (!p) step = -1;
        }
    }

    /** Preview a sound (ignores mute). */
    public void audition(int ch, int note) {
        synchronized (lock) { trigger(ch, note); }
    }

    private void trigger(int ch, int note) {
        short[] b = sample(ch, note);
        if (b == null) return;
        if (ch == 3) kill(4);          // hats choke each other
        else if (ch == 4) kill(3);
        int slot = ch * 2 + (flip[ch] ^= 1);
        vb[slot] = b;
        vp[slot] = 0;
        vg[slot] = Song.GAIN[ch];
    }

    private void kill(int ch) { vb[ch * 2] = null; vb[ch * 2 + 1] = null; }

    private void triggerStep() {
        int[][] p = song.pat[song.cur];
        for (int ch = 0; ch < Song.CH; ch++)
            if (!song.mute[ch] && p[ch][nextStep] >= 0) trigger(ch, p[ch][nextStep]);
        step = nextStep;
        nextStep = (nextStep + 1) % Song.STEPS;
    }

    public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 4), AudioTrack.MODE_STREAM);
        track.play();
        while (running) {
            synchronized (lock) { renderChunk(); }
            track.write(out, 0, CHUNK);
        }
        track.stop();
        track.release();
    }

    private void renderChunk() {
        int done = 0;
        while (done < CHUNK) {
            int seg = CHUNK - done;
            if (playing) {
                if (countdown <= 0) {
                    triggerStep();
                    countdown += RATE * 60.0 / song.bpm / 4;
                }
                seg = Math.min(seg, Math.max(1, (int) Math.ceil(countdown)));
            }
            mix(done, seg);
            if (playing) countdown -= seg;
            done += seg;
        }
        for (int i = 0; i < CHUNK; i++) {
            int v = (acc[i] * 150) >> 8;       // master gain ~0.6
            if (v > 32767) v = 32767; else if (v < -32768) v = -32768;
            out[i] = (short) v;
            acc[i] = 0;
        }
    }

    private void mix(int off, int n) {
        for (int v = 0; v < vb.length; v++) {
            short[] b = vb[v];
            if (b == null) continue;
            int p = vp[v], g = vg[v];
            int cnt = Math.min(n, b.length - p);
            for (int j = 0; j < cnt; j++) acc[off + j] += (b[p + j] * g) >> 8;
            p += cnt;
            if (p >= b.length) vb[v] = null;
            vp[v] = p;
        }
    }
}
