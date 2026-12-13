package com.nolan.studio;

import java.util.Random;

/**
 * Drum synthesis, pure Java (no Android classes) so it can also run on the PC to preview WAVs.
 * Tuned for a tiny phone speaker: little energy below ~80 Hz, extra harmonics so the low drums are
 * audible, and inharmonic metallic partials for the cymbals instead of plain white noise.
 */
public class Synth {
    public static final int RATE = 22050;
    private static final double TWO_PI = 2 * Math.PI;

    /** Pads: 0 crash, 1 hat, 2 open hat, 3 clap, 4 tom1, 5 snare, 6 tom2, 7 kick. */
    public static short[] drum(int pad) {
        switch (pad) {
            case 0: return crash();
            case 1: return hat(0.09, 55);
            case 2: return hat(0.55, 7);
            case 3: return clap();
            case 4: return tom(230, 0.5);
            case 5: return snare();
            case 6: return tom(165, 0.6);
            default: return kick();
        }
    }

    // ---- building blocks ----

    /** One-pole high-pass filter state. */
    private static class HP {
        final double a; double px, py;
        HP(double fc) { a = Math.exp(-TWO_PI * fc / RATE); }
        double f(double x) { double y = a * (py + x - px); px = x; py = y; return y; }
    }

    /** One-pole low-pass filter state. */
    private static class LP {
        final double k; double y;
        LP(double fc) { k = 1 - Math.exp(-TWO_PI * fc / RATE); }
        double f(double x) { y += k * (x - y); return y; }
    }

    private static double sq(double phase) { return Math.sin(phase) >= 0 ? 1 : -1; }

    /** Soft-clip, normalise to the requested peak (0..1) and fade the last few ms to avoid clicks. */
    private static short[] finish(double[] b, double peak) {
        double max = 1e-9;
        for (int i = 0; i < b.length; i++) {
            b[i] = Math.tanh(b[i]);
            max = Math.max(max, Math.abs(b[i]));
        }
        short[] out = new short[b.length];
        int fade = Math.min(b.length, (int) (RATE * 0.01));
        for (int i = 0; i < b.length; i++) {
            double g = peak * 32767 / max;
            int left = b.length - i;
            if (left < fade) g *= left / (double) fade;
            out[i] = (short) (b[i] * g);
        }
        return out;
    }

    // ---- drums ----

    /** Sine with a fast pitch drop, driven into saturation (adds harmonics) plus a beater click. */
    private static short[] kick() {
        int n = (int) (RATE * 0.5);
        double[] b = new double[n];
        Random r = new Random(1);
        LP clickLp = new LP(4500);
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double f = 52 + 120 * Math.exp(-t * 38);
            phase += TWO_PI * f / RATE;
            double body = Math.sin(phase) * Math.exp(-t * 8);
            // second, higher partial so the phone speaker has something to reproduce
            double up = Math.sin(phase * 2.0) * 0.35 * Math.exp(-t * 14);
            double click = clickLp.f(r.nextDouble() * 2 - 1) * Math.exp(-t * 400) * 1.2;
            b[i] = 2.6 * (body + up) + click * 1.5;
        }
        return finish(b, 0.95);
    }

    /** Membrane tom: fundamental + inharmonic overtones, pitch drop, stick click. */
    private static short[] tom(double base, double secs) {
        int n = (int) (RATE * secs);
        double[] b = new double[n];
        Random r = new Random(2);
        LP clickLp = new LP(3000);
        double p1 = 0, p2 = 0, p3 = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double f = base * (1 + 0.55 * Math.exp(-t * 28));
            p1 += TWO_PI * f / RATE;
            p2 += TWO_PI * f * 1.59 / RATE;   // typical membrane modes
            p3 += TWO_PI * f * 2.14 / RATE;
            double v = Math.sin(p1) * Math.exp(-t * 7)
                     + 0.45 * Math.sin(p2) * Math.exp(-t * 13)
                     + 0.25 * Math.sin(p3) * Math.exp(-t * 20);
            double click = clickLp.f(r.nextDouble() * 2 - 1) * Math.exp(-t * 250);
            b[i] = 1.8 * v + 0.9 * click;
        }
        return finish(b, 0.92);
    }

    /** Two shell tones plus band-limited snare wires. */
    private static short[] snare() {
        int n = (int) (RATE * 0.3);
        double[] b = new double[n];
        Random r = new Random(5);
        HP hp = new HP(1400);
        LP lp = new LP(7500);
        double p1 = 0, p2 = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            p1 += TWO_PI * (190 + 70 * Math.exp(-t * 45)) / RATE;
            p2 += TWO_PI * (335 + 90 * Math.exp(-t * 45)) / RATE;
            double shell = Math.sin(p1) * Math.exp(-t * 24) + 0.5 * Math.sin(p2) * Math.exp(-t * 30);
            double wires = lp.f(hp.f(r.nextDouble() * 2 - 1)) * (0.8 * Math.exp(-t * 17) + 0.5 * Math.exp(-t * 80));
            b[i] = 1.2 * shell + 1.6 * wires;
        }
        return finish(b, 0.92);
    }

    /** Hand clap: several noise bursts through a band-pass, then a short room tail. */
    private static short[] clap() {
        int n = (int) (RATE * 0.4);
        double[] b = new double[n];
        Random r = new Random(3);
        HP hp = new HP(700);
        LP lp = new LP(3200);
        double[] starts = {0, 0.011, 0.023, 0.036};
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double x = lp.f(hp.f(r.nextDouble() * 2 - 1));
            double env = 0.35 * Math.exp(-t * 14);   // tail
            for (int s = 0; s < starts.length; s++) {
                if (t >= starts[s]) {
                    double dt = t - starts[s];
                    env += (s < starts.length - 1 ? 0.8 : 1.1) * Math.exp(-dt * (s < starts.length - 1 ? 150 : 45));
                }
            }
            b[i] = x * env * 3;
        }
        return finish(b, 0.9);
    }

    /** 808-style metallic partials: six inharmonic square waves, high-passed. */
    private static final double[] METAL = {205.3, 304.4, 369.6, 522.7, 540.0, 800.0};

    private static short[] hat(double secs, double decay) {
        int n = (int) (RATE * secs);
        double[] b = new double[n];
        Random r = new Random(7);
        HP h1 = new HP(5500), h2 = new HP(5500), h3 = new HP(3000);
        double[] ph = new double[METAL.length];
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double s = 0;
            for (int k = 0; k < METAL.length; k++) {
                ph[k] += TWO_PI * METAL[k] * 2.7 / RATE;
                s += sq(ph[k]);
            }
            double x = h2.f(h1.f(s / 6)) * 1.4 + h3.f(r.nextDouble() * 2 - 1) * 0.3;
            double attack = Math.min(1.0, i / 25.0);
            b[i] = x * attack * Math.exp(-t * decay) * 2.2;
        }
        return finish(b, 0.8);
    }

    /** Crash: same metallic bank, more noise, slow swell and long decay. */
    private static short[] crash() {
        int n = (int) (RATE * 1.6);
        double[] b = new double[n];
        Random r = new Random(11);
        HP h1 = new HP(3500), h2 = new HP(3500), h3 = new HP(2500);
        double[] ph = new double[METAL.length];
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double s = 0;
            for (int k = 0; k < METAL.length; k++) {
                ph[k] += TWO_PI * METAL[k] * (1.9 + 0.13 * k) / RATE;
                s += sq(ph[k]);
            }
            double x = h2.f(h1.f(s / 6)) * 0.9 + h3.f(r.nextDouble() * 2 - 1) * 0.8;
            double env = (0.6 * Math.exp(-t * 2.4) + 0.5 * Math.exp(-t * 9)) * Math.min(1.0, i / 60.0);
            b[i] = x * env * 2;
        }
        return finish(b, 0.85);
    }

    // ---- melodic instruments (cheap: naive oscillators + enveloped low-pass, no sin/exp per sample) ----

    private static double saw(double ph) { return 2 * (ph - Math.floor(ph)) - 1; }

    /** Detuned saws through a 2-pole low-pass whose cutoff closes over time, then driven a bit. */
    public static short[] bass(double f) {
        int n = (int) (RATE * 0.34);
        double[] b = new double[n];
        double p1 = 0, p2 = 0, y1 = 0, y2 = 0;
        double kHi = 1 - Math.exp(-TWO_PI * 2200 / RATE), kLo = 1 - Math.exp(-TWO_PI * 350 / RATE);
        double fall = Math.exp(-9.0 / RATE), env = 1, amp = 1, ampFall = Math.exp(-4.5 / RATE);
        for (int i = 0; i < n; i++) {
            p1 += f / RATE; p2 += f * 1.006 / RATE;
            double x = 0.6 * saw(p1) + 0.6 * saw(p2) + 0.5 * Math.sin(TWO_PI * p1);
            double k = kLo + (kHi - kLo) * env;
            y1 += k * (x - y1); y2 += k * (y1 - y2);
            b[i] = 2.2 * y2 * amp * Math.min(1.0, i / 60.0);
            env *= fall; amp *= ampFall;
        }
        return finish(b, 0.85);
    }

    /** Pulse + saw "pluck" lead. */
    public static short[] lead(double f) {
        int n = (int) (RATE * 0.36);
        double[] b = new double[n];
        double p1 = 0, p2 = 0, y1 = 0, y2 = 0;
        double kHi = 1 - Math.exp(-TWO_PI * 6500 / RATE), kLo = 1 - Math.exp(-TWO_PI * 1400 / RATE);
        double fall = Math.exp(-14.0 / RATE), env = 1, amp = 1, ampFall = Math.exp(-6.0 / RATE);
        for (int i = 0; i < n; i++) {
            p1 += f / RATE; p2 += f * 1.004 / RATE;
            double ph = p1 - Math.floor(p1);
            double x = (ph < 0.3 ? 1 : -1) * 0.7 + 0.5 * saw(p2);
            double k = kLo + (kHi - kLo) * env;
            y1 += k * (x - y1); y2 += k * (y1 - y2);
            b[i] = 1.8 * y2 * amp * Math.min(1.0, i / 30.0);
            env *= fall; amp *= ampFall;
        }
        return finish(b, 0.8);
    }
}
