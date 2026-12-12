package com.nolan.bichinho;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Random;

/**
 * Bichinho: Nolan names an egg and cares for it by reading. The pet asks for something ("Quero a bola"), Nolan
 * picks the matching word in a short activity, the pet reacts, grows (egg, baby, grown) and unlocks clothes that he
 * buys with coins. No punishment, no timers: after a few rounds the pet just goes to sleep.
 * Fixed 240x320 world scaled to the screen.
 */
public class GameView extends View {
    private static final int NAME = 0, HOME = 1, ACT = 2, REACT = 3, EVOLVE = 4, WARD = 5, SLEEP = 6;
    private static final float W = 240, H = 320;
    private static final int INK = 0xFF2E2A5C, SKY = 0xFFCDEBFF, YEL = 0xFFFFD23F, YEL_D = 0xFFC99A00;
    private static final int GRN = 0xFF6CC24A, GRN_D = 0xFF3F9A33, PINK = 0xFFD6336C, GREY = 0xFF6D689E;
    private static final int WHITE = 0xFFFFFFFF, MUTE = 0xFF9A97B8;
    private static final int T1 = 6, T2 = 18, SESSION = 5, CRACK = 3;
    private static final int[] PRICE_H = {0, 12, 18, 8}, PRICE_G = {0, 8, 12}, PRICE_C = {0, 6, 6, 6, 6};
    private static final int[][] PRICE = {PRICE_H, PRICE_G, PRICE_C};
    private static final String[][] ITEM_NAME = {Pet.HAT_NAMES, Pet.GLASS_NAMES, Pet.COLOR_NAMES};
    private static final String[] TAB_NAME = {"Chapéu", "Óculos", "Cor"};
    private static final String KEYS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int MAX_NAME = 8;

    private int mode = NAME;
    private int fr;                         // frame counter
    private final Sfx sfx;
    private final Handler handler = new Handler();
    private final Random rnd = new Random();
    private final Pet pet = new Pet();
    private final Paint p = new Paint();
    private final Paint bp = new Paint();
    private final RectF r = new RectF();
    private final RectF r2 = new RectF();
    private final Rect src = new Rect();
    private final Path path = new Path();
    private final HashMap<String, Bitmap> bitmaps = new HashMap<String, Bitmap>();
    private final SharedPreferences prefs;
    private float sc = 1, ox, oy;

    // saved state
    private String name;
    private int pts, coins;
    private final int[] own = new int[3];   // bit i = item i owned (hat, glasses, color)
    private final int[] eq = new int[3];    // equipped item per category
    private final int[] box = new int[Words.LIST.length];

    // session (not saved: no streaks, every launch starts fresh)
    private int session;
    private int thinkUntil;

    // current need (what the pet asks for on the home screen)
    private int needCat, needW, needAdj;
    private Rich bubLabel, bubL1, bubL2;
    private int lastW = -1;

    // activity
    private int[] optNoun = new int[3], optAdj = new int[3], optSt = new int[3];
    private Rich[] optRich = new Rich[3];
    private int correct, teachIdx, fails;
    private boolean teach, failed, locked;
    private Rich teachRich;

    // reaction / evolution
    private int rt, evolveTo, giftType, giftId;
    private boolean gotFirstTry;
    private int gain;

    // name entry / wardrobe
    private final StringBuilder nameBuf = new StringBuilder();
    private int wTab;
    private String wMsg = "";

    private final Runnable tick = new Runnable() {
        public void run() {
            fr++;
            update();
            invalidate();
            handler.postDelayed(this, 33);
        }
    };
    private final Runnable toReact = new Runnable() {
        public void run() { startReact(); }
    };
    private final Runnable sayNeed = new Runnable() {
        public void run() { sfx.say("word_" + Words.LIST[needW].toLowerCase()); }
    };

    /** Text made of colored pieces (syllables alternate colors). */
    private static class Rich {
        String[] t;
        int[] c;
    }

    public GameView(Context ctx) {
        super(ctx);
        sfx = new Sfx(ctx);
        prefs = ctx.getSharedPreferences("bichinho", Context.MODE_PRIVATE);
        name = prefs.getString("name", "");
        pts = prefs.getInt("pts", 0);
        coins = prefs.getInt("coins", 0);
        own[0] = prefs.getInt("ownH", 1);
        own[1] = prefs.getInt("ownG", 1);
        own[2] = prefs.getInt("ownC", 1);
        eq[0] = prefs.getInt("eqH", 0);
        eq[1] = prefs.getInt("eqG", 0);
        eq[2] = prefs.getInt("eqC", 0);
        for (int i = 0; i < box.length; i++) box[i] = prefs.getInt("b_" + Words.LIST[i], 0);
        p.setAntiAlias(true);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        bp.setFilterBitmap(true);
        if (name.length() > 0) {
            mode = HOME;
            newNeed();
        }
        resume();
    }

    // ---- lifecycle ----

    public void resume() {
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 33);
    }

    public void pause() {
        handler.removeCallbacks(tick);
        handler.removeCallbacks(toReact);
        handler.removeCallbacks(sayNeed);
        if (mode == ACT && locked) startReact();
    }

    public void release() { sfx.release(); }

    /** Back: closes a sub-screen. From the home screen (or while naming) it leaves the app. */
    public boolean goBack() {
        if (mode == ACT) {
            handler.removeCallbacks(toReact);
            mode = HOME;
            return true;
        }
        if (mode == WARD) {
            afterEvolve();
            return true;
        }
        if (mode == EVOLVE) {
            afterEvolve();
            return true;
        }
        return false;
    }

    private void save() {
        prefs.edit().putString("name", name).putInt("pts", pts).putInt("coins", coins)
            .putInt("ownH", own[0]).putInt("ownG", own[1]).putInt("ownC", own[2])
            .putInt("eqH", eq[0]).putInt("eqG", eq[1]).putInt("eqC", eq[2]).commit();
    }

    private int stage() { return pts >= T2 ? 2 : pts >= T1 ? 1 : 0; }

    private boolean cracked() { return stage() == 0 && pts >= CRACK; }

    // ---- needs and words ----

    private static String art(int w) { return Words.GEN[w] == 1 ? "A" : "O"; }

    private static String adj(int w, int a) { return Words.GEN[w] == 1 ? Words.ADJ_F[a] : Words.ADJ_M[a]; }

    private Rich rich(String pre, int w, String post) {
        ArrayList<String> t = new ArrayList<String>();
        ArrayList<Integer> c = new ArrayList<Integer>();
        if (pre.length() > 0) { t.add(pre); c.add(INK); }
        if (w >= 0) {
            String[] sy = Words.SYL[w].split("-");
            for (int i = 0; i < sy.length; i++) { t.add(sy[i]); c.add(i % 2 == 0 ? INK : PINK); }
        }
        if (post.length() > 0) { t.add(post); c.add(INK); }
        Rich r = new Rich();
        r.t = t.toArray(new String[t.size()]);
        r.c = new int[c.size()];
        for (int i = 0; i < r.c.length; i++) r.c[i] = c.get(i);
        return r;
    }

    private Rich plain(String s) { return rich(s, -1, ""); }

    private int pickWord(int cat, int st, int avoid) {
        int[] wt = new int[Words.LIST.length];
        int total = 0;
        for (int i = 0; i < wt.length; i++) {
            if (Words.CAT[i] == cat && Words.MIN[i] <= st && (st < 2 || !Words.LONG[i]) && i != avoid) {
                wt[i] = 32 >> box[i];
                total += wt[i];
            }
        }
        int roll = rnd.nextInt(total);
        for (int i = 0; i < wt.length; i++) {
            roll -= wt[i];
            if (roll < 0 && wt[i] > 0) return i;
        }
        return 0;
    }

    private int anyWord(int st, int not1, int not2) {
        while (true) {
            int i = rnd.nextInt(Words.LIST.length);
            if (Words.MIN[i] <= st && (st < 2 || !Words.LONG[i]) && i != not1 && i != not2) return i;
        }
    }

    private void newNeed() {
        int st = stage();
        needCat = rnd.nextInt(2);
        needW = pickWord(needCat, st, lastW);
        lastW = needW;
        needAdj = st == 2 ? rnd.nextInt(Words.ADJ_M.length) : -1;
        bubLabel = plain(needCat == 0 ? "Estou com fome!" : "Quero brincar!");
        if (st == 0) {
            bubL1 = rich("", needW, "");
            bubL2 = null;
        } else if (st == 1) {
            bubL1 = rich("QUERO " + art(needW) + " ", needW, "");
            bubL2 = null;
        } else {
            bubL1 = plain("QUERO " + art(needW));
            bubL2 = rich("", needW, " " + adj(needW, needAdj));
        }
    }

    private Rich phrase(int w, int a) {
        int st = stage();
        if (st == 0) return rich("", w, "");
        return rich(art(w) + " ", w, st == 2 ? " " + adj(w, a) : "");
    }

    private void buildActivity() {
        int st = stage();
        teach = st >= 1 && rnd.nextInt(4) == 0;
        int d2 = anyWord(st, needW, -1);
        int d1, a1 = needAdj;
        if (st == 2) {
            d1 = needW;
            a1 = (needAdj + 1 + rnd.nextInt(Words.ADJ_M.length - 1)) % Words.ADJ_M.length;
        } else {
            d1 = anyWord(st, needW, d2);
        }
        int[] nn = {needW, d1, d2}, aa = {needAdj, a1, needAdj};
        int[] order = {0, 1, 2};
        for (int i = 2; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        teachIdx = -1;
        for (int i = 0; i < 3; i++) {
            int k = order[i];
            optNoun[i] = nn[k];
            optAdj[i] = aa[k];
            optRich[i] = phrase(nn[k], aa[k]);
            optSt[i] = 0;
            if (k == 0) correct = i;
            if (k == 2) teachIdx = i;
        }
        if (teach) teachRich = rich("", d2, (st == 2 ? " " + adj(d2, needAdj) : "") + "?");
        fails = 0;
        failed = false;
        locked = false;
        mode = ACT;
    }

    // ---- flow ----

    private void startReact() {
        handler.removeCallbacks(toReact);
        if (mode != ACT) return;
        int w = needW;
        box[w] = failed ? Math.max(0, box[w] - 2) : Math.min(5, box[w] + 1);
        prefs.edit().putInt("b_" + Words.LIST[w], box[w]).commit();
        int before = stage();
        gain = failed ? 1 : 2;
        coins += gain;
        pts++;
        session++;
        evolveTo = stage() > before ? stage() : 0;
        if (evolveTo == 1) { giftType = 1; giftId = 1; }
        else if (evolveTo == 2) { giftType = 0; giftId = 1; }
        if (evolveTo > 0) own[giftType] |= 1 << giftId;
        save();
        rt = 0;
        mode = REACT;
        handler.postDelayed(sayNeed, 300);
    }

    private void update() {
        if (mode == REACT) {
            rt++;
            if (rt == 22) sfx.sfx("pop");
            if (rt >= 78) {
                if (evolveTo > 0) {
                    mode = EVOLVE;
                    rt = 0;
                    sfx.sfx("win");
                } else {
                    afterEvolve();
                }
            }
        } else if (mode == EVOLVE) {
            rt++;
        }
    }

    private void afterEvolve() {
        evolveTo = 0;
        if (session >= SESSION) {
            mode = SLEEP;
            rt = 0;
        } else {
            newNeed();
            mode = HOME;
        }
    }

    // ---- input ----

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        float x = (e.getX() - ox) / sc, y = (e.getY() - oy) / sc;
        switch (mode) {
            case NAME: touchName(x, y); break;
            case HOME: touchHome(x, y); break;
            case ACT: touchAct(x, y); break;
            case REACT:
                if (rt > 30) rt = 77;
                break;
            case EVOLVE: touchEvolve(x, y); break;
            case WARD: touchWard(x, y); break;
            case SLEEP:
                if (in(x, y, 60, 262, 180, 308)) {
                    session = 2;
                    newNeed();
                    mode = HOME;
                    sfx.sfx("ok");
                }
                break;
            default:
        }
        invalidate();
        return true;
    }

    private static boolean in(float x, float y, float x0, float y0, float x1, float y1) {
        return x >= x0 && x <= x1 && y >= y0 && y <= y1;
    }

    private static boolean inCircle(float x, float y, float cx, float cy, float rad) {
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) <= rad * rad;
    }

    // name keyboard geometry: 7 columns, rows of 7 (last row: V..Z and a wide backspace)
    private static final float KX = 2, KY = 92, KW = 32, KH = 40, KG = 2;

    private void keyRect(int i, RectF out) {
        float x = KX + (i % 7) * (KW + KG), y = KY + (i / 7) * (KH + KG);
        out.set(x, y, x + KW, y + KH);
    }

    private void backRect(RectF out) {
        float x = KX + 5 * (KW + KG), y = KY + 3 * (KH + KG);
        out.set(x, y, x + 2 * KW + KG, y + KH);
    }

    private void touchName(float x, float y) {
        for (int i = 0; i < 26; i++) {
            keyRect(i, r);
            if (r.contains(x, y)) {
                if (nameBuf.length() < MAX_NAME) nameBuf.append(KEYS.charAt(i));
                sfx.say("letter_" + Character.toLowerCase(KEYS.charAt(i)));
                return;
            }
        }
        backRect(r);
        if (r.contains(x, y) && nameBuf.length() > 0) {
            nameBuf.deleteCharAt(nameBuf.length() - 1);
            sfx.sfx("pop");
        } else if (in(x, y, 20, 266, 220, 312) && nameBuf.length() > 0) {
            String s = nameBuf.toString();
            name = s.substring(0, 1) + s.substring(1).toLowerCase();
            save();
            sfx.sfx("win");
            newNeed();
            mode = HOME;
        }
    }

    private void touchHome(float x, float y) {
        if (inCircle(x, y, 212, 46, 20) || in(x, y, 10, 40, 200, 118) || in(x, y, 70, 130, 170, 256)) {
            sfx.say("word_" + Words.LIST[needW].toLowerCase());
            return;
        }
        if (in(x, y, 12, 262, 76, 314)) buttonCat(1);
        else if (in(x, y, 88, 262, 152, 314)) buttonCat(0);
        else if (in(x, y, 164, 262, 228, 314)) {
            if (stage() == 0) {
                thinkUntil = fr + 30;
                sfx.sfx("no");
            } else {
                wTab = 0;
                wMsg = "";
                mode = WARD;
            }
        }
    }

    private void buttonCat(int cat) {
        if (cat == needCat) {
            sfx.sfx("pop");
            buildActivity();
        } else {
            thinkUntil = fr + 30;       // gentle "hm?": the pet wants the other thing
            sfx.sfx("no");
        }
    }

    private void optRect(int i, RectF out) {
        float y = 158 + i * 56;
        out.set(20, y, 220, y + 48);
    }

    private void touchAct(float x, float y) {
        if (in(x, y, 0, 0, 56, 40)) {
            goBack();
            return;
        }
        if (inCircle(x, y, 190, 115, 26)) {
            sfx.say("word_" + Words.LIST[needW].toLowerCase());
            return;
        }
        if (locked) return;
        for (int i = 0; i < 3; i++) {
            optRect(i, r);
            if (r.contains(x, y) && optSt[i] == 0) {
                if (i == correct) {
                    optSt[i] = 2;
                    locked = true;
                    sfx.sfx("ok");
                    handler.postDelayed(toReact, 900);
                } else {
                    optSt[i] = 1;
                    fails++;
                    failed = true;
                    thinkUntil = fr + 24;
                    sfx.sfx("no");
                    if (fails >= 2) sfx.say("word_" + Words.LIST[needW].toLowerCase());
                }
                return;
            }
        }
    }

    private void touchEvolve(float x, float y) {
        if (in(x, y, 10, 272, 114, 316)) {
            eq[giftType] = giftId;
            save();
            wTab = giftType;
            wMsg = ITEM_NAME[giftType][giftId];
            sfx.sfx("ok");
            mode = WARD;
        } else if (in(x, y, 126, 272, 230, 316)) {
            sfx.sfx("pop");
            afterEvolve();
        }
    }

    private void cellRect(int i, int n, RectF out) {
        float x0 = (W - (n * 40 + (n - 1) * 4)) / 2f + i * 44;
        out.set(x0, 214, x0 + 40, 270);
    }

    private void touchWard(float x, float y) {
        if (in(x, y, 0, 0, 56, 40)) {
            afterEvolve();
            return;
        }
        for (int t = 0; t < 3; t++) {
            if (in(x, y, 10 + t * 76, 178, 10 + t * 76 + 68, 204)) {
                wTab = t;
                wMsg = "";
                sfx.sfx("pop");
                return;
            }
        }
        int n = tabCount(wTab);
        for (int i = 0; i < n; i++) {
            cellRect(i, n, r);
            if (!r.contains(x, y)) continue;
            String nm = ITEM_NAME[wTab][i];
            if ((own[wTab] & (1 << i)) != 0) {
                eq[wTab] = i;
                wMsg = nm;
                sfx.sfx("pop");
                save();
            } else if (coins >= PRICE[wTab][i]) {
                coins -= PRICE[wTab][i];
                own[wTab] |= 1 << i;
                eq[wTab] = i;
                wMsg = "Novo: " + nm.toLowerCase();
                sfx.sfx("ok");
                thinkUntil = 0;
                save();
            } else {
                wMsg = "Faltam " + (PRICE[wTab][i] - coins) + " moedas";
                thinkUntil = fr + 24;
                sfx.sfx("no");
            }
            return;
        }
    }

    private static int tabCount(int t) { return t == 0 ? 4 : t == 1 ? 3 : 5; }

    // ---- drawing helpers ----

    private void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void rrect(Canvas c, float x, float y, float w, float h, float rad, int fillC, int strokeC, float sw) {
        r2.set(x, y, x + w, y + h);
        fill(fillC);
        c.drawRoundRect(r2, rad, rad, p);
        if (sw > 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setColor(strokeC);
            c.drawRoundRect(r2, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void circle(Canvas c, float cx, float cy, float rad, int fillC, int strokeC, float sw) {
        fill(fillC);
        c.drawCircle(cx, cy, rad, p);
        if (sw > 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            p.setColor(strokeC);
            c.drawCircle(cx, cy, rad, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void oval(Canvas c, float cx, float cy, float rx, float ry, int color) {
        r2.set(cx - rx, cy - ry, cx + rx, cy + ry);
        fill(color);
        c.drawOval(r2, p);
    }

    private void txt(Canvas c, String s, float x, float y, float size, int color, boolean bold) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    private void txtL(Canvas c, String s, float x, float y, float size, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    /** tint: 0 normal colors, 1 on a green button, 2 greyed out. */
    private void drawRich(Canvas c, Rich rc, float cx, float y, float size, float maxW, int tint) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        float w;
        while (true) {
            p.setTextSize(size);
            w = 0;
            for (int i = 0; i < rc.t.length; i++) w += p.measureText(rc.t[i]);
            if (w <= maxW || size <= 13) break;
            size -= 1;
        }
        float x = cx - w / 2;
        for (int i = 0; i < rc.t.length; i++) {
            int col = rc.c[i];
            if (tint == 1) col = col == PINK ? 0xFFFFF3A8 : WHITE;
            else if (tint == 2) col = MUTE;
            p.setColor(col);
            c.drawText(rc.t[i], x, y, p);
            x += p.measureText(rc.t[i]);
        }
    }

    private void button(Canvas c, float x, float y, float w, float h, int dark, int light) {
        rrect(c, x, y, w, h, 12, dark, INK, 3);
        rrect(c, x + 1.5f, y + 1.5f, w - 3, h - 7, 10.5f, light, INK, 0);
    }

    private void star(Canvas c, float cx, float cy, float s, int color) {
        path.reset();
        float[] pt = {0, -8, 2.4f, -2.5f, 8, -2.5f, 3.5f, 1.2f, 5.2f, 7, 0, 3.6f, -5.2f, 7, -3.5f, 1.2f, -8, -2.5f, -2.4f, -2.5f};
        path.moveTo(cx + pt[0] * s, cy + pt[1] * s);
        for (int i = 2; i < pt.length; i += 2) path.lineTo(cx + pt[i] * s, cy + pt[i + 1] * s);
        path.close();
        fill(color);
        c.drawPath(path, p);
    }

    private void speaker(Canvas c, float cx, float cy, float s) {
        c.save();
        c.translate(cx, cy);
        c.scale(s, s);
        path.reset();
        path.moveTo(-10, -5);
        path.lineTo(-4, -5);
        path.lineTo(4, -12);
        path.lineTo(4, 12);
        path.lineTo(-4, 5);
        path.lineTo(-10, 5);
        path.close();
        fill(INK);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(INK);
        path.reset();
        path.moveTo(8, -6);
        path.quadTo(13, 0, 8, 6);
        path.moveTo(12, -11);
        path.quadTo(21, 0, 12, 11);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private void apple(Canvas c, float cx, float cy, float s) {
        c.save();
        c.translate(cx, cy);
        c.scale(s, s);
        path.reset();
        path.moveTo(0, -12);
        path.cubicTo(-8, -20, -26, -14, -24, 6);
        path.cubicTo(-22, 24, -8, 30, 0, 26);
        path.cubicTo(8, 30, 22, 24, 24, 6);
        path.cubicTo(26, -14, 8, -20, 0, -12);
        path.close();
        fill(0xFFE8403A);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f / s);
        p.setColor(INK);
        c.drawPath(path, p);
        c.drawLine(0, -12, 6, -26, p);
        p.setStyle(Paint.Style.FILL);
        oval(c, 11, -20, 9, 5, 0xFF5BBF4A);
        oval(c, -12, 2, 4, 7, WHITE);
        c.restore();
    }

    private void coin(Canvas c, float cx, float cy, float rad) {
        circle(c, cx, cy, rad, YEL, YEL_D, 2);
    }

    private void check(Canvas c, float cx, float cy) {
        circle(c, cx, cy, 12, WHITE, INK, 2.5f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(GRN_D);
        path.reset();
        path.moveTo(cx - 7, cy);
        path.lineTo(cx - 2, cy + 6);
        path.lineTo(cx + 8, cy - 6);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private Bitmap bmp(int w) {
        String k = Words.LIST[w].toLowerCase();
        Bitmap b = bitmaps.get(k);
        if (b == null) {
            try {
                InputStream in = getContext().getAssets().open("img/" + k + ".png");
                b = BitmapFactory.decodeStream(in);
                in.close();
                bitmaps.put(k, b);
            } catch (IOException e) {
                return null;
            }
        }
        return b;
    }

    private void picture(Canvas c, int w, float cx, float cy, float size) {
        Bitmap b = bmp(w);
        if (b == null) return;
        src.set(0, 0, b.getWidth(), b.getHeight());
        r2.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        c.drawBitmap(b, src, r2, bp);
    }

    // ---- scenes ----

    private void meadow(Canvas c, boolean night) {
        fill(night ? 0xFF4B3FA8 : SKY);
        c.drawRect(0, 0, W, H, p);
        if (night) {
            circle(c, 196, 90, 16, YEL, YEL, 0);
            circle(c, 203, 85, 14, 0xFF4B3FA8, YEL, 0);
            for (int i = 0; i < 7; i++) {
                float sx = 20 + (i * 67) % 200, sy = 50 + (i * 41) % 90;
                star(c, sx, sy, 0.6f + 0.3f * ((fr / 8 + i) % 3), WHITE);
            }
        } else {
            circle(c, 212, 138, 16, YEL, YEL, 0);
            oval(c, 28, 142, 22, 10, WHITE);
            oval(c, 40, 134, 16, 11, WHITE);
        }
        path.reset();
        path.moveTo(0, 232);
        path.quadTo(60, 204, 120, 226);
        path.quadTo(180, 248, 240, 220);
        path.lineTo(240, 320);
        path.lineTo(0, 320);
        path.close();
        fill(night ? 0xFF3E9A4A : 0xFF7BD36B);
        c.drawPath(path, p);
        path.reset();
        path.moveTo(0, 266);
        path.quadTo(80, 244, 160, 262);
        path.quadTo(200, 270, 240, 256);
        path.lineTo(240, 320);
        path.lineTo(0, 320);
        path.close();
        fill(night ? 0xFF2F7A3A : 0xFF5FBF55);
        c.drawPath(path, p);
    }

    private void topBar(Canvas c) {
        fill(INK);
        c.drawRect(0, 0, W, 32, p);
        coin(c, 20, 16, 10);
        txtL(c, "" + coins, 38, 22, 16, WHITE);
        txtL(c, name, 84, 21, 13, 0xFFCFCBF0);
        int st = stage();
        for (int i = 0; i < 3; i++) circle(c, 160 + i * 24, 16, 8, i <= st ? YEL : GREY, 0, 0);
        float frac = 1;
        if (st < 2) {
            int from = st == 0 ? 0 : T1, to = st == 0 ? T1 : T2;
            frac = (pts - from) / (float) (to - from);
        }
        fill(0xFF3B3770);
        c.drawRect(0, 32, W, 36, p);
        fill(YEL);
        c.drawRect(0, 32, W * frac, 36, p);
    }

    private int blinkEyes(int eyes) {
        return (eyes == Pet.EYES_OPEN && fr % 110 < 4) ? Pet.EYES_SLEEP : eyes;
    }

    private void drawPet(Canvas c, int eyes, int mouth, boolean up, float x, float ground, float scale, float rot) {
        pet.draw(c, stage(), blinkEyes(eyes), mouth, up, cracked(), eq[2], eq[0], eq[1], x, ground, scale, rot);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        sc = Math.min(w / W, h / H);
        ox = (w - W * sc) / 2;
        oy = (h - H * sc) / 2;
        c.drawColor(0xFF1B1840);
        c.save();
        c.translate(ox, oy);
        c.scale(sc, sc);
        c.clipRect(0, 0, W, H);
        switch (mode) {
            case NAME: drawName(c); break;
            case HOME: drawHome(c); break;
            case ACT: drawAct(c); break;
            case REACT: drawReact(c); break;
            case EVOLVE: drawEvolve(c); break;
            case WARD: drawWard(c); break;
            case SLEEP: drawSleep(c); break;
            default:
        }
        c.restore();
    }

    // ---- name entry ----

    private void drawName(Canvas c) {
        fill(SKY);
        c.drawRect(0, 0, W, H, p);
        txt(c, "Como ele se chama?", 120, 26, 18, INK, true);
        float tw = 26, x0 = (W - (MAX_NAME * tw + (MAX_NAME - 1) * 2)) / 2;
        for (int i = 0; i < MAX_NAME; i++) {
            float x = x0 + i * (tw + 2);
            boolean has = i < nameBuf.length();
            rrect(c, x, 40, tw, 40, 7, has ? WHITE : 0xFFE3F3FF, has ? INK : 0xFF9FB8D0, 2.5f);
            if (has) txt(c, "" + nameBuf.charAt(i), x + tw / 2, 69, 26, INK, true);
        }
        for (int i = 0; i < 26; i++) {
            keyRect(i, r);
            rrect(c, r.left, r.top, r.width(), r.height(), 8, 0xFFB9B4D9, INK, 2.5f);
            rrect(c, r.left + 1.5f, r.top + 1.5f, r.width() - 3, r.height() - 7, 6.5f, WHITE, INK, 0);
            txt(c, "" + KEYS.charAt(i), r.centerX(), r.centerY() + 8, 22, INK, true);
        }
        backRect(r);
        rrect(c, r.left, r.top, r.width(), r.height(), 8, YEL_D, INK, 2.5f);
        rrect(c, r.left + 1.5f, r.top + 1.5f, r.width() - 3, r.height() - 7, 6.5f, YEL, INK, 0);
        float cx = r.centerX(), cy = r.centerY() - 2;
        path.reset();
        path.moveTo(cx - 16, cy);
        path.lineTo(cx - 6, cy - 9);
        path.lineTo(cx + 14, cy - 9);
        path.lineTo(cx + 14, cy + 9);
        path.lineTo(cx - 6, cy + 9);
        path.close();
        fill(INK);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(YEL);
        c.drawLine(cx - 3, cy - 4, cx + 7, cy + 4, p);
        c.drawLine(cx + 7, cy - 4, cx - 3, cy + 4, p);
        p.setStyle(Paint.Style.FILL);
        boolean ok = nameBuf.length() > 0;
        button(c, 20, 266, 200, 46, ok ? GRN_D : 0xFF9A97B8, ok ? GRN : 0xFFC9C6DD);
        txt(c, "Pronto!", 120, 296, 22, WHITE, true);
    }

    // ---- home ----

    private void drawHome(Canvas c) {
        meadow(c, false);
        topBar(c);
        int st = stage();
        boolean think = fr < thinkUntil;
        float bob = (float) Math.sin(fr * 0.15) * 2;
        float ground = 256;
        float s = Pet.homeScale(st);
        oval(c, 120, 254, 52, 8, 0xFF4EA84A);
        int eyes = think ? Pet.EYES_THINK : Pet.EYES_OPEN;
        int mouth = think ? Pet.MOUTH_THINK : (needCat == 0 ? Pet.MOUTH_OPEN : Pet.MOUTH_SMILE);
        boolean up = !think && needCat == 1 && (fr / 12) % 2 == 0;
        float rot = st == 0 ? (float) Math.sin(fr * (think ? 0.5 : 0.1)) * (think ? 7 : (cracked() ? 4 : 1.5f)) : 0;
        drawPet(c, eyes, mouth, up, 120, ground - Math.abs(bob), s, rot);
        drawBubble(c);
        // buttons
        boolean pulse = (fr / 10) % 2 == 0;
        button(c, 12, 262, 64, 52, 0xFF2E8FC0, 0xFF5BC0EB);
        circle(c, 44, 279, 13, 0xFFFF6B6B, INK, 2.5f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(WHITE);
        path.reset();
        path.moveTo(32, 275);
        path.quadTo(44, 284, 56, 275);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        txt(c, "Brincar", 44, 303, 12, INK, true);
        button(c, 88, 262, 64, 52, YEL_D, YEL);
        apple(c, 120, 281, 0.45f);
        txt(c, "Comer", 120, 303, 12, INK, true);
        boolean can = st > 0;
        button(c, 164, 262, 64, 52, can ? 0xFFC8456A : 0xFF9A97B8, can ? 0xFFFF8FAB : 0xFFC9C6DD);
        c.save();
        c.translate(196, 300);
        c.scale(0.4f, 0.4f);
        pet.hat(c, 1);
        c.restore();
        txt(c, "Roupas", 196, 303, 12, INK, true);
        if (pulse) {
            float bx = needCat == 1 ? 12 : 88;
            rrect(c, bx - 2, 260, 68, 56, 14, 0, WHITE, 3);
        }
    }

    private void drawBubble(Canvas c) {
        boolean two = bubL2 != null;
        float bottom = two ? 118 : 108;
        path.reset();
        path.moveTo(98, bottom - 2);
        path.lineTo(126, bottom - 2);
        path.lineTo(114, bottom + 20);
        path.close();
        fill(WHITE);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(INK);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        rrect(c, 10, 40, 200, bottom - 40, 16, WHITE, INK, 3);
        fill(WHITE);
        c.drawRect(101, bottom - 5, 123, bottom + 1, p);
        txt(c, bubLabel.t[0], 108, 60, 13, GREY, false);
        if (two) {
            drawRich(c, bubL1, 108, 83, 22, 170, 0);
            drawRich(c, bubL2, 108, 108, 22, 170, 0);
        } else {
            drawRich(c, bubL1, 108, 98, 34, 176, 0);
        }
        circle(c, 212, 46, 18, YEL, INK, 3);
        speaker(c, 212, 46, 0.75f);
    }

    // ---- activity ----

    private void drawAct(Canvas c) {
        int st = stage();
        fill(SKY);
        c.drawRect(0, 0, W, H, p);
        fill(INK);
        c.drawRect(0, 0, W, 40, p);
        rrect(c, 6, 3, 46, 34, 9, YEL, 0, 0);
        path.reset();
        float[] arrow = {18, 20, 29, 10, 29, 16, 42, 16, 42, 24, 29, 24, 29, 30};
        path.moveTo(arrow[0], arrow[1]);
        for (int i = 2; i < arrow.length; i += 2) path.lineTo(arrow[i], arrow[i + 1]);
        path.close();
        fill(INK);
        c.drawPath(path, p);
        for (int i = 0; i < SESSION; i++) {
            int col = i < session ? GRN : i == session ? YEL : GREY;
            circle(c, 112 + i * 24, 20, i == session ? 8 : 7, col, WHITE, i == session ? 2 : 0);
        }
        if (teach) {
            txt(c, name + " acha que é:", 120, 56, 12, GREY, true);
            drawRich(c, teachRich, 120, 74, 18, 210, 0);
        } else {
            txt(c, st == 0 ? "Qual é a palavra?" : "Qual combina?", 120, 66, 15, INK, true);
        }
        // picture box
        int tint = st == 2 ? Words.ADJ_COLOR[needAdj] : WHITE;
        if (st == 2) tint = blend(tint, WHITE, 0.55f);
        rrect(c, 52, 80, 104, 74, 14, tint, INK, 3);
        picture(c, needW, 104, 117, 64);
        if (st == 2) circle(c, 140, 94, 9, Words.ADJ_COLOR[needAdj], INK, 2);
        circle(c, 190, 117, 22, YEL, INK, 3);
        speaker(c, 190, 117, 1.1f);
        star(c, 224, 84, 1, YEL);
        star(c, 222, 150, 0.9f, YEL);
        // waiting pet
        boolean think = fr < thinkUntil;
        boolean ok = locked;
        int eyes = ok ? Pet.EYES_HAPPY : think ? Pet.EYES_THINK : Pet.EYES_OPEN;
        int mouth = ok ? Pet.MOUTH_HAPPY : think ? Pet.MOUTH_THINK : Pet.MOUTH_OPEN;
        float ps = st == 2 ? 0.38f : st == 1 ? 0.5f : 0.45f;
        drawPet(c, eyes, mouth, false, 26, 144, ps, 0);
        // options
        for (int i = 0; i < 3; i++) {
            optRect(i, r);
            float y = r.top;
            if (optSt[i] == 0 && i == correct && fails >= 2 && !locked) y -= Math.abs((float) Math.sin(fr * 0.3)) * 4;
            int dark, light, tn;
            if (optSt[i] == 2) { dark = GRN_D; light = GRN; tn = 1; }
            else if (optSt[i] == 1) { dark = 0xFFC9C6DD; light = 0xFFEDEBF5; tn = 2; }
            else { dark = 0xFFB9B4D9; light = WHITE; tn = 0; }
            rrect(c, r.left, y, 200, 48, 12, dark, INK, 3);
            rrect(c, r.left + 1.5f, y + 1.5f, 197, 41, 10.5f, light, INK, 0);
            drawRich(c, optRich[i], 120, y + 32, st == 0 ? 28 : 26, optSt[i] == 2 ? 158 : 176, tn);
            if (optSt[i] == 2) check(c, 205, y + 24);
        }
    }

    private static int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    // ---- reaction ----

    private void drawReact(Canvas c) {
        meadow(c, false);
        topBar(c);
        int st = evolveTo > 0 ? evolveTo - 1 : stage();   // the egg hatches on the next screen
        float s = Pet.homeScale(st);
        float ground = 256;
        boolean food = Words.CAT[needW] == 0;
        float hop = 0, rot = 0;
        int eyes = Pet.EYES_HAPPY, mouth = Pet.MOUTH_HAPPY;
        boolean up = false;
        oval(c, 120, 254, 52, 8, 0xFF4EA84A);
        float mouthY = ground - Pet.bottom(st) * s + (st == 2 ? 18 : 15) * s;
        if (st == 0) {
            rot = rt > 20 ? (float) Math.sin(rt * 0.7) * 8 : 0;
        } else if (food) {
            if (rt < 22) { eyes = Pet.EYES_OPEN; mouth = Pet.MOUTH_OPEN; }
            else if (rt < 56) mouth = (rt / 5) % 2 == 0 ? Pet.MOUTH_CHEW : Pet.MOUTH_SMILE;
            else { up = true; hop = Math.abs((float) Math.sin(rt * 0.4)) * 12; }
        } else {
            up = true;
            hop = Math.abs((float) Math.sin(rt * 0.35)) * 16;
        }
        pet.draw(c, st, blinkEyes(eyes), mouth, up, st == 0 && (evolveTo > 0 || cracked()), eq[2], eq[0], eq[1], 120, ground - hop, s, rot);
        // the picture flies to the mouth (food, egg) or bounces beside the pet (toy)
        if (food || st == 0) {
            if (rt < 22) {
                float q = rt / 22f;
                picture(c, needW, 120, 100 + (mouthY - 100) * q, 64 * (1 - 0.65f * q));
            }
        } else {
            picture(c, needW, 186, 236 - Math.abs((float) Math.sin(rt * 0.3)) * 36, 52);
        }
        if (rt > 20 && rt < 70) {
            float cy = 150 - (rt - 20) * 1.4f;
            coin(c, 100, cy, 10);
            txtL(c, "+" + gain, 114, cy + 7, 20, INK);
        }
        if (rt > 20) {
            for (int i = 0; i < 4; i++) {
                double a = i * 1.57 + rt * 0.1;
                star(c, (float) (120 + Math.cos(a) * 70), (float) (170 + Math.sin(a) * 50), 0.8f + 0.4f * ((rt / 6 + i) % 2), i % 2 == 0 ? YEL : WHITE);
            }
        }
    }

    // ---- evolution ----

    private void drawEvolve(Canvas c) {
        fill(0xFF4B3FA8);
        c.drawRect(0, 0, W, H, p);
        fill(0xFF5A4DB8);
        for (int i = 0; i < 12; i++) {
            c.save();
            c.translate(120, 170);
            c.rotate(i * 30 + rt * 0.4f);
            path.reset();
            path.moveTo(0, 0);
            path.lineTo(300, -40);
            path.lineTo(300, 40);
            path.close();
            c.drawPath(path, p);
            c.restore();
        }
        int[] conf = {0xFFFFD23F, 0xFFFF8FAB, 0xFF6CC24A, 0xFF5BC0EB};
        for (int i = 0; i < 8; i++) {
            float cx = i % 2 == 0 ? 20 + (i * 13) % 20 : 210 - (i * 9) % 16;
            float cy = 98 + i * 18 + (rt * 1.2f + i * 20) % 30;
            fill(conf[i % 4]);
            if (i % 2 == 0) c.drawRect(cx, cy, cx + 8, cy + 8, p);
            else c.drawCircle(cx, cy, 4, p);
        }
        rrect(c, 14, 12, 212, 46, 10, YEL_D, INK, 3);
        rrect(c, 15.5f, 13.5f, 209, 38, 8.5f, YEL, INK, 0);
        txt(c, "Parabéns, Nolan!", 120, 39, 20, INK, true);
        // stages
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        p.setColor(0xFF8F83E0);
        c.drawLine(62, 78, 178, 78, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 3; i++) {
            boolean cur = i == evolveTo;
            circle(c, 62 + i * 58, 78, cur ? 15 : 13, i < evolveTo ? GRN : cur ? YEL : GREY, INK, cur ? 3 : 2.5f);
            txt(c, "" + (i + 1), 62 + i * 58, 84, cur ? 17 : 16, cur ? INK : WHITE, true);
        }
        float tw = 0.5f + 0.5f * (float) Math.sin(rt * 0.2);
        star(c, 48, 150, 1.3f + 0.2f * tw, YEL);
        star(c, 196, 146, 1, WHITE);
        star(c, 58, 214, 0.9f, WHITE);
        star(c, 190, 208, 1.1f - 0.2f * tw, YEL);
        // pet wearing the gift
        int st = evolveTo;
        float s = st == 2 ? 1.05f : 1.3f;
        float hop = Math.abs((float) Math.sin(rt * 0.25)) * 10;
        int hat = giftType == 0 ? giftId : eq[0], gl = giftType == 1 ? giftId : eq[1];
        pet.draw(c, st, Pet.EYES_HAPPY, Pet.MOUTH_HAPPY, true, false, eq[2], hat, gl, 120, 236 - hop, s, 0);
        // unlocked item
        rrect(c, 20, 244, 200, 24, 12, WHITE, INK, 2.5f);
        txt(c, "Novo: " + ITEM_NAME[giftType][giftId].toLowerCase(), 120, 261, 13, INK, true);
        button(c, 10, 272, 104, 44, YEL_D, YEL);
        txt(c, "Vestir", 62, 297, 20, INK, true);
        button(c, 126, 272, 104, 44, GRN_D, GRN);
        txt(c, "Seguir", 178, 297, 20, WHITE, true);
    }

    // ---- wardrobe ----

    private void drawWard(Canvas c) {
        fill(0xFFE4F3FF);
        c.drawRect(0, 0, W, H, p);
        fill(INK);
        c.drawRect(0, 0, W, 40, p);
        rrect(c, 6, 3, 46, 34, 9, YEL, 0, 0);
        path.reset();
        float[] arrow = {18, 20, 29, 10, 29, 16, 42, 16, 42, 24, 29, 24, 29, 30};
        path.moveTo(arrow[0], arrow[1]);
        for (int i = 2; i < arrow.length; i += 2) path.lineTo(arrow[i], arrow[i + 1]);
        path.close();
        fill(INK);
        c.drawPath(path, p);
        txt(c, "Roupas", 120, 26, 16, WHITE, true);
        coin(c, 188, 20, 9);
        txtL(c, "" + coins, 202, 26, 15, WHITE);
        // stage
        fill(0xFF7BD36B);
        c.drawRect(0, 150, W, 172, p);
        oval(c, 120, 164, 50, 7, 0xFF4EA84A);
        boolean think = fr < thinkUntil;
        int st = stage();
        float s = st == 2 ? 0.95f : 1.2f;
        float bob = (float) Math.abs(Math.sin(fr * 0.15)) * 2;
        drawPet(c, think ? Pet.EYES_THINK : Pet.EYES_OPEN, think ? Pet.MOUTH_THINK : Pet.MOUTH_SMILE, false, 120, 166 - bob, s, 0);
        // tabs
        for (int t = 0; t < 3; t++) {
            boolean sel = t == wTab;
            rrect(c, 10 + t * 76, 178, 68, 26, 9, sel ? YEL : 0xFFB9B4D9, INK, sel ? 3 : 2);
            txt(c, TAB_NAME[t], 10 + t * 76 + 34, 196, 13, INK, true);
        }
        int n = tabCount(wTab);
        for (int i = 0; i < n; i++) {
            cellRect(i, n, r);
            boolean owned = (own[wTab] & (1 << i)) != 0;
            boolean worn = eq[wTab] == i;
            rrect(c, r.left, r.top, r.width(), r.height(), 10, owned ? WHITE : 0xFFEDEBF5, worn ? 0xFFE8403A : INK, worn ? 4 : 2.5f);
            float cx = r.centerX(), cy = r.top + 24;
            drawIcon(c, wTab, i, cx, cy);
            if (!owned) {
                coin(c, cx - 9, r.bottom - 9, 6);
                txtL(c, "" + PRICE[wTab][i], cx - 1, r.bottom - 4, 12, INK);
            } else if (worn) {
                check(c, r.right - 9, r.top + 9);
            }
        }
        txt(c, wMsg.length() > 0 ? wMsg : "Toque para vestir", 120, 296, 15, INK, true);
    }

    private void drawIcon(Canvas c, int tab, int i, float cx, float cy) {
        if (i == 0 && tab != 2) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(MUTE);
            c.drawCircle(cx, cy, 11, p);
            c.drawLine(cx - 8, cy + 8, cx + 8, cy - 8, p);
            p.setStyle(Paint.Style.FILL);
            return;
        }
        c.save();
        c.translate(cx, cy);
        if (tab == 0) {
            c.translate(0, 24);
            c.scale(0.5f, 0.5f);
            pet.hat(c, i);
        } else if (tab == 1) {
            c.scale(0.7f, 0.7f);
            pet.glasses(c, i, 17, 0, 13);
        } else {
            int[] k = Pet.COLORS[i];
            circle(c, 0, 0, 13, k[0], INK, 2.5f);
            oval(c, 0, 5, 7, 6, 0xFFFFE9A8);
        }
        c.restore();
    }

    // ---- sleep ----

    private void drawSleep(Canvas c) {
        rt++;
        meadow(c, true);
        txt(c, name + " foi dormir!", 120, 52, 20, WHITE, true);
        txt(c, "Até amanhã!", 120, 76, 15, 0xFFCFCBF0, false);
        int st = stage();
        float s = Pet.homeScale(st);
        oval(c, 120, 254, 52, 8, 0xFF2F7A3A);
        float bob = (float) Math.sin(rt * 0.08) * 1.5f;
        pet.draw(c, st, Pet.EYES_SLEEP, Pet.MOUTH_SLEEP, false, cracked(), eq[2], eq[0], eq[1], 120, 256 + bob, s, 0);
        for (int i = 0; i < 3; i++) {
            float t = ((rt + i * 25) % 75) / 75f;
            int col = (((int) (255 * (1 - t))) << 24) | 0xFFFFFF;
            txt(c, "Z", 160 + t * 30 + i * 4, 170 - t * 50, 14 + i * 4, col, true);
        }
        button(c, 60, 262, 120, 46, YEL_D, YEL);
        txt(c, "Acordar", 120, 292, 20, INK, true);
    }
}
