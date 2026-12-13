package com.nolan.studio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Channel rack (8 channels x 16 steps) and piano roll for the two melodic channels. World is 320x240. */
public class StudioView extends View {
    private static final float W = 320, H = 240, TOP = 30, ROWH = 24, LAB = 56, CELL = 16, KEYH = 16;
    private static final int BG = 0xFF1B1F23, PANEL = 0xFF37424A, OFF_A = 0xFF3A4046, OFF_B = 0xFF2B3035, ACCENT = 0xFFFF9800;

    private final Song song;
    private final Engine eng;
    private final Paint p = new Paint();
    private final RectF r = new RectF();
    private final Path path = new Path();

    private boolean roll = false;
    private int sel = Song.MEL0;
    private float scale = 1, ox = 0, oy = 0;

    // touch state
    private int paintCh = -1, paintMode, lastCol = -1;
    private int holdDir = 0;
    private long holdStart, holdLast;

    private int drawnStep = -2;
    private boolean drawnReady = false, attached = false;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!attached) return;
            long now = System.currentTimeMillis();
            if (holdDir != 0 && now - holdStart > 350 && now - holdLast > 70) {
                holdLast = now;
                changeBpm(holdDir);
                invalidate();
            }
            int st = eng.step;
            boolean rd = Engine.isReady();
            if (st != drawnStep || rd != drawnReady) invalidate();
            postDelayed(this, 25);
        }
    };

    public StudioView(Context c, Song song, Engine eng) {
        super(c);
        this.song = song;
        this.eng = eng;
        p.setAntiAlias(true);
        p.setTextAlign(Paint.Align.CENTER);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attached = true; post(tick); }
    @Override protected void onDetachedFromWindow() { attached = false; removeCallbacks(tick); super.onDetachedFromWindow(); }

    public void onStopped() { holdDir = 0; invalidate(); }

    public void clearPattern() {
        for (int[] c : song.pat[song.cur]) java.util.Arrays.fill(c, -1);
        invalidate();
    }

    private void changeBpm(int d) { song.bpm = Math.max(60, Math.min(200, song.bpm + d)); }

    // ---------------------------------------------------------------- input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = (e.getX() - ox) / scale, y = (e.getY() - oy) / scale;
        int a = e.getAction();
        if (a == MotionEvent.ACTION_DOWN) {
            paintCh = -1; lastCol = -1;
            if (y < TOP) topDown(x, y);
            else if (y >= TOP + (roll ? Song.ROWS * KEYH : Song.CH * ROWH)) footerDown(x);
            else if (roll) rollTouch(x, y, true);
            else rackTouch(x, y, true);
        } else if (a == MotionEvent.ACTION_MOVE) {
            if (paintCh >= 0 || (roll && lastCol >= 0)) {
                if (roll) rollTouch(x, y, false); else rackTouch(x, y, false);
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            paintCh = -1; lastCol = -1; holdDir = 0;
        }
        invalidate();
        return true;
    }

    private void topDown(float x, float y) {
        if (x < 48) {
            eng.setPlaying(!eng.isPlaying());
        } else if (x >= 48 && x < 72) {
            changeBpm(-1); holdDir = -1; holdStart = holdLast = System.currentTimeMillis();
        } else if (x >= 110 && x < 134) {
            changeBpm(1); holdDir = 1; holdStart = holdLast = System.currentTimeMillis();
        } else if (x >= 140 && x < 244) {
            song.cur = Math.max(0, Math.min(Song.PATS - 1, (int) ((x - 140) / 26)));
        } else if (x >= 248) {
            roll = !roll;
            if (roll && sel < Song.MEL0) sel = Song.MEL0;
        }
    }

    private void footerDown(float x) {
        if (!roll) return;
        if (x < 120) sel = Song.MEL0; else if (x < 240) sel = Song.MEL0 + 1;
    }

    private int stepAt(float x) { return Math.max(0, Math.min(Song.STEPS - 1, (int) ((x - LAB) / CELL))); }

    private void rackTouch(float x, float y, boolean down) {
        if (down) {
            int ch = (int) ((y - TOP) / ROWH);
            if (ch < 0 || ch >= Song.CH) return;
            if (x < LAB) {
                if (x < 20) song.mute[ch] = !song.mute[ch];
                else { sel = ch; eng.audition(ch, song.lastNote[ch]); }
                return;
            }
            sel = ch;
            paintCh = ch;
            int s = stepAt(x);
            paintMode = song.pat[song.cur][ch][s] >= 0 ? 0 : 1;
            lastCol = -1;
        }
        if (paintCh < 0 || x < LAB) return;
        int s = stepAt(x);
        if (s == lastCol) return;
        lastCol = s;
        int[] row = song.pat[song.cur][paintCh];
        if (paintMode == 1) {
            int v = song.lastNote[paintCh];
            if (row[s] != v) { row[s] = v; eng.audition(paintCh, v); }
        } else {
            row[s] = -1;
        }
    }

    private void rollTouch(float x, float y, boolean down) {
        int note = Math.max(0, Math.min(Song.ROWS - 1, Song.ROWS - 1 - (int) ((y - TOP) / KEYH)));
        if (x < LAB) {
            if (down) eng.audition(sel, note);
            return;
        }
        int s = stepAt(x);
        int[] row = song.pat[song.cur][sel];
        if (down) { paintMode = row[s] == note ? 0 : 1; lastCol = -1; }
        if (s == lastCol) return;
        lastCol = s;
        if (paintMode == 1) {
            if (row[s] != note) { row[s] = note; song.lastNote[sel] = note; eng.audition(sel, note); }
        } else {
            row[s] = -1;
        }
    }

    // ---------------------------------------------------------------- drawing

    private void box(float l, float t, float w, float h, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        r.set(l, t, l + w, t + h);
        c.drawRoundRect(r, 3, 3, p);
    }

    private Canvas c;

    private void label(String s, float cx, float baseline, float size, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTextSize(size);
        c.drawText(s, cx, baseline, p);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        c = canvas;
        scale = Math.min(getWidth() / W, getHeight() / H);
        ox = (getWidth() - W * scale) / 2;
        oy = (getHeight() - H * scale) / 2;
        c.drawColor(0xFF000000);
        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);
        p.setColor(BG);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, W, H, p);

        drawnStep = eng.step;
        drawnReady = Engine.isReady();

        drawTop();
        if (roll) drawRoll(); else drawRack();
        drawFooter();
        if (!drawnReady) {
            p.setColor(0xCC000000);
            c.drawRect(0, 0, W, H, p);
            label("Carregando...", W / 2, H / 2, 20, 0xFFFFFFFF);
        }
        c.restore();
    }

    private void drawTop() {
        boolean playing = eng.isPlaying();
        box(2, 2, 44, 26, playing ? 0xFF7F1F1F : 0xFF1F6F2F);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL);
        if (playing) {
            c.drawRect(15, 9, 33, 21, p);
        } else {
            path.reset();
            path.moveTo(17, 7); path.lineTo(33, 15); path.lineTo(17, 23); path.close();
            c.drawPath(path, p);
        }
        // tempo
        box(50, 4, 20, 22, PANEL);
        label("-", 60, 21, 18, 0xFFFFFFFF);
        label(String.valueOf(song.bpm), 91, 20, 17, ACCENT);
        label("BPM", 91, 9, 7, 0xFF9AA5AD);
        box(112, 4, 20, 22, PANEL);
        label("+", 122, 21, 18, 0xFFFFFFFF);
        // patterns
        for (int i = 0; i < Song.PATS; i++) {
            boolean on = i == song.cur;
            box(140 + i * 26, 4, 24, 22, on ? ACCENT : PANEL);
            label(String.valueOf(i + 1), 152 + i * 26, 21, 16, on ? 0xFF000000 : 0xFFFFFFFF);
        }
        // view toggle
        box(248, 4, 70, 22, 0xFF3F51B5);
        label(roll ? "RACK" : "PIANO ROLL", 283, 19, roll ? 13 : 10, 0xFFFFFFFF);
    }

    private void drawRack() {
        int[][] pat = song.pat[song.cur];
        for (int ch = 0; ch < Song.CH; ch++) {
            float t = TOP + ch * ROWH;
            int col = Song.COLORS[ch];
            boolean muted = song.mute[ch];
            if (ch == sel) box(0, t + 1, LAB - 2, ROWH - 2, 0xFF2F3A42);
            // mute LED
            p.setStyle(Paint.Style.FILL);
            p.setColor(muted ? 0xFF4A2A2A : 0xFF66FF33);
            c.drawCircle(9, t + ROWH / 2, 5, p);
            label(Song.NAMES[ch], 38, t + ROWH / 2 + 3, 8, muted ? 0xFF78828A : 0xFFFFFFFF);
            for (int s = 0; s < Song.STEPS; s++) {
                float l = LAB + s * CELL;
                int v = pat[ch][s];
                int fill = v >= 0 ? (muted ? dim(col) : col) : ((s / 4) % 2 == 0 ? OFF_A : OFF_B);
                box(l + 1, t + 1, CELL - 2, ROWH - 2, fill);
                if (v >= 0 && ch >= Song.MEL0) {
                    // little marker showing the pitch of the step
                    float my = t + ROWH - 5 - (ROWH - 10) * v / (Song.ROWS - 1f);
                    p.setColor(0xFF000000);
                    c.drawRect(l + 3, my - 1, l + CELL - 3, my + 1, p);
                }
            }
        }
        drawPlayhead(TOP, Song.CH * ROWH);
    }

    private void drawRoll() {
        int[][] pat = song.pat[song.cur];
        int col = Song.COLORS[sel];
        int[] row = pat[sel];
        for (int n = 0; n < Song.ROWS; n++) {
            int rowIdx = Song.ROWS - 1 - n;               // top = highest
            float t = TOP + n * KEYH;
            boolean tonic = Song.semis(rowIdx) % 12 == 0;
            box(0, t + 1, LAB - 2, KEYH - 2, tonic ? 0xFFE0E0E0 : 0xFFB0B8BE);
            label(Song.noteName(sel, rowIdx), 27, t + KEYH - 4, 10, 0xFF000000);
            for (int s = 0; s < Song.STEPS; s++) {
                float l = LAB + s * CELL;
                int fill = (s / 4) % 2 == 0 ? OFF_A : OFF_B;
                if (tonic) fill = blend(fill, 0xFFFFFFFF, 0.08f);
                if (row[s] == rowIdx) fill = song.mute[sel] ? dim(col) : col;
                box(l + 1, t + 1, CELL - 2, KEYH - 2, fill);
            }
        }
        drawPlayhead(TOP, Song.ROWS * KEYH);
    }

    private void drawPlayhead(float top, float h) {
        int st = eng.step;
        if (st < 0) return;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55FFFFFF);
        c.drawRect(LAB + st * CELL, top, LAB + (st + 1) * CELL, top + h, p);
    }

    private void drawFooter() {
        if (roll) {
            for (int i = 0; i < 2; i++) {
                int ch = Song.MEL0 + i;
                boolean on = sel == ch;
                box(2 + i * 120, 224, 116, 14, on ? Song.COLORS[ch] : PANEL);
                label(Song.NAMES[ch], 60 + i * 120, 235, 10, 0xFFFFFFFF);
            }
            label("Toque/arraste para notas", 280, 235, 8, 0xFF78828A);
        } else {
            label("Toque nos passos  |  LED = mudo  |  MENU = limpar", W / 2, 235, 9, 0xFF78828A);
        }
    }

    private static int dim(int c) { return blend(c, 0xFF1B1F23, 0.65f); }

    private static int blend(int a, int b, float t) {
        int rr = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int gg = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bb = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (rr << 16) | (gg << 8) | bb;
    }
}
