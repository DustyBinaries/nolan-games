package com.nolan.selva;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import java.io.IOException;
import java.io.InputStream;

/** Sprites are cut from the sprite atlas by tools/make_assets.py (PNGs in assets/); only the backdrop is drawn in code. */
public class Art {
    public static Bitmap[] grass = new Bitmap[6], dirt = new Bitmap[3];
    public static Bitmap platL, platM, platR, water0, water1, waterDeep, spikes, vine;
    public static Bitmap coin, diamond, ruby, heart, key, chest, star, sign;
    public static Bitmap[] gator = new Bitmap[4], gatorL = new Bitmap[4], scorp = new Bitmap[4], scorpL = new Bitmap[4];
    public static Bitmap[] snake = new Bitmap[4], snakeL = new Bitmap[4];
    public static Bitmap[] run = new Bitmap[5], runL = new Bitmap[5];
    public static Bitmap idle, idleL, jump, jumpL, fall, fallL, climb, climbL;
    public static Bitmap tree, bush, tuft, bg;
    public static Bitmap hudHeart, hudCoin, hudKey, hudKeyOff, btnLeft, btnRight, btnJump;

    static Bitmap load(AssetManager am, String n) {
        try {
            InputStream in = am.open(n + ".png");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } catch (IOException e) {
            throw new RuntimeException("missing asset " + n);
        }
    }

    static void rect(Canvas c, Paint p, int col, int x, int y, int w, int h) {
        p.setColor(col);
        c.drawRect(x, y, x + w, y + h, p);
    }

    static Bitmap flip(Bitmap b) {
        Matrix m = new Matrix();
        m.preScale(-1, 1);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, false);
    }

    static Bitmap dark(Bitmap b) {
        Bitmap r = b.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(r);
        Paint p = new Paint();
        p.setColor(0x55000040);
        c.drawRect(0, 0, r.getWidth(), r.getHeight(), p);
        return r;
    }

    static Bitmap gray(Bitmap b) {
        Bitmap r = b.copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[r.getWidth() * r.getHeight()];
        r.getPixels(px, 0, r.getWidth(), 0, 0, r.getWidth(), r.getHeight());
        for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24, g = (((px[i] >> 16) & 255) + ((px[i] >> 8) & 255) + (px[i] & 255)) / 6 + 20;
            px[i] = (a << 24) | (g << 16) | (g << 8) | g;
        }
        r.setPixels(px, 0, r.getWidth(), 0, 0, r.getWidth(), r.getHeight());
        return r;
    }

    public static void init(Context ctx) {
        AssetManager am = ctx.getAssets();
        for (int i = 0; i < 6; i++) grass[i] = load(am, "tile_0" + i);
        for (int i = 0; i < 3; i++) dirt[i] = load(am, "dirt" + i);
        platL = load(am, "tile_30");
        platM = load(am, "tile_02");
        platR = flip(platL);
        water0 = load(am, "water0");
        water1 = load(am, "water1");
        waterDeep = dark(water0);
        spikes = load(am, "spikes");
        vine = load(am, "vine");
        coin = load(am, "coin");
        diamond = load(am, "diamond");
        ruby = load(am, "ruby");
        heart = load(am, "heart");
        key = load(am, "key");
        chest = load(am, "chest");
        star = load(am, "star");
        sign = load(am, "sign");
        for (int i = 0; i < 4; i++) {
            gator[i] = load(am, "gator" + i); gatorL[i] = flip(gator[i]);
            scorp[i] = load(am, "scorp" + i); scorpL[i] = flip(scorp[i]);
            snake[i] = load(am, "snake" + i); snakeL[i] = flip(snake[i]);
        }
        for (int i = 0; i < 5; i++) { run[i] = load(am, "p_run" + i); runL[i] = flip(run[i]); }
        idle = load(am, "p_idle0"); idleL = flip(idle);
        jump = load(am, "p_jump2"); jumpL = flip(jump);
        fall = load(am, "p_fall0"); fallL = flip(fall);
        climb = load(am, "p_fall1"); climbL = flip(climb);
        tree = load(am, "tree");
        bush = load(am, "bush");
        tuft = load(am, "tuft");
        hudHeart = load(am, "hud_heart");
        hudCoin = load(am, "hud_coin");
        hudKey = load(am, "key");
        hudKeyOff = gray(hudKey);
        btnLeft = load(am, "btn_left");
        btnRight = load(am, "btn_right");
        btnJump = load(am, "btn_jump");
        makeBg();
    }

    /** 240 x 256 jungle backdrop, tileable horizontally (all periods divide 240). */
    static void makeBg() {
        bg = Bitmap.createBitmap(240, 256, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(bg);
        Paint p = new Paint();
        for (int y = 0; y < 256; y += 8) {
            int g = 0x58 - y / 8 * 2;
            rect(c, p, 0xFF000000 | (0x18 << 16) | (g << 8) | 0x18, 0, y, 240, 8);
        }
        for (int x = 0; x < 240; x += 2) {
            // far canopy
            double t = x / 240.0 * Math.PI * 2;
            int h1 = 70 + (int) (14 * Math.sin(t * 3) + 8 * Math.sin(t * 7 + 1));
            rect(c, p, 0xFF3A9A34, x, 0, 2, h1);
            int h2 = 40 + (int) (10 * Math.sin(t * 4 + 2) + 6 * Math.sin(t * 9));
            rect(c, p, 0xFF22701F, x, 0, 2, h2);
            // far tree trunks
            if ((x / 2) % 15 == 0) rect(c, p, 0xFF2F8A2C, x, h1, 6, 256 - h1);
            // low undergrowth
            int h3 = 190 + (int) (10 * Math.sin(t * 5 + 3) + 6 * Math.sin(t * 11));
            rect(c, p, 0xFF1A5A1A, x, h3, 2, 256 - h3);
        }
    }
}
