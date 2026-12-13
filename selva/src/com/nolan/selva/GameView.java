package com.nolan.selva;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.LightingColorFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/** Jungle platformer. Logical 240x320 framebuffer (HUD 24 px, world 256 px, controls 40 px), scaled to the screen. */
public class GameView extends View {
    private static final int TITLE = 0, PLAY = 1, DONE = 2, OVER = 3, WIN = 4;
    private static final int FRAME_MS = 33;
    private static final int W = 240, H = 320, HUD = 24, VIEW_H = 256, CTRL_Y = 280, TS = 16;
    private static final float GRAV = 0.55f, JUMP = 7.8f, SPEED = 2.2f, MAXFALL = 8f;
    private static final int PW = 10, PH = 20;
    private static final int MAX_LIVES = 5;

    private final Bitmap fb = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565);
    private final Canvas fc = new Canvas(fb);
    private final Paint paint = new Paint();
    private final Paint blit = new Paint();
    private final Paint btnPaint = new Paint();
    private final Rect dst = new Rect(), src = new Rect(0, 0, W, H);
    private final Path path = new Path();
    private float scale = 1, ox = 0, oy = 0;

    private int state = TITLE, stateT;
    private boolean paused;
    private int frame;
    private int levelNo, lives, score, best, gems;
    private Level lv;
    private int camX;

    // player
    private float px, py, vx, vy, safeX, safeY;
    private boolean onGround, climbing, hasKey, facingRight = true;
    private int coyote, jumpBuf, inv, dirMem, dirMemT = 99;
    private boolean jumpPrev;
    private String msg = "";
    private int msgT;

    // enemies
    private int en;
    private final int[] etype = new int[16];
    private final float[] ex = new float[16], ey = new float[16];
    private final int[] edir = new int[16], ew = new int[16], eh = new int[16];
    private final boolean[] ealive = new boolean[16];
    private final int[] edead = new int[16];

    // input
    private boolean tL, tR, tJ, kL, kR, kJ;
    private final SharedPreferences prefs;
    private String scoreStr = "000000";

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            frame++;
            stateT++;
            if (state == PLAY) update();
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public GameView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("selva", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        Art.init(c);
        paint.setAntiAlias(false);
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        blit.setFilterBitmap(false);
        blit.setAntiAlias(false);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void pause() {
        paused = true;
        handler.removeMessages(0);
        tL = tR = tJ = false;
    }

    public void resume() {
        paused = false;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, FRAME_MS);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        scale = Math.min(nw / (float) W, nh / (float) H);
        ox = (nw - W * scale) / 2f;
        oy = (nh - H * scale) / 2f;
        dst.set((int) ox, (int) oy, (int) (ox + W * scale), (int) (oy + H * scale));
    }

    // ---------------------------------------------------------------- game flow

    private void newGame() {
        levelNo = 0;
        lives = 3;
        setScore(0);
        loadLevel();
    }

    private void setScore(int s) {
        score = s;
        String t = Integer.toString(s);
        scoreStr = "000000".substring(Math.min(6, t.length())) + t;
    }

    private void loadLevel() {
        lv = Level.build(levelNo);
        px = lv.startCol * TS + 3;
        py = lv.startRow * TS - PH;
        safeX = px; safeY = py;
        vx = vy = 0;
        hasKey = false;
        gems = 0;
        inv = 0;
        climbing = false;
        facingRight = true;
        en = 0;
        for (int[] e : lv.enemies) {
            int i = en++;
            etype[i] = e[0];
            ew[i] = e[0] == Level.GATOR ? 28 : e[0] == Level.SCORPION ? 18 : 18;
            eh[i] = e[0] == Level.GATOR ? 10 : e[0] == Level.SCORPION ? 12 : 15;
            ex[i] = e[1] * TS;
            ey[i] = e[2] * TS - eh[i];
            edir[i] = (i % 2 == 0) ? -1 : 1;
            ealive[i] = true;
            edead[i] = 0;
        }
        msg = "FASE " + (levelNo + 1) + ": pegue a chave e abra o baú!";
        msgT = 90;
        camX = clampCam((int) px - W / 2);
        state = PLAY;
        stateT = 0;
    }

    private int clampCam(int x) {
        return Math.max(0, Math.min(lv.w * TS - W, x));
    }

    private void endGame(int newState) {
        state = newState;
        stateT = 0;
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).commit();
        }
    }

    // ---------------------------------------------------------------- tiles

    private char tile(int c, int r) {
        if (c < 0 || c >= lv.w) return 'D';
        if (r < 0 || r >= Level.ROWS) return '.';
        return lv.g[r][c];
    }

    private boolean solid(int c, int r) {
        char t = tile(c, r);
        return t == 'G' || t == 'D' || t == 'P';
    }

    private boolean hitSolid(float x, float y, int w, int h) {
        int c0 = (int) Math.floor(x / TS), c1 = (int) Math.floor((x + w - 0.01f) / TS);
        int r0 = (int) Math.floor(y / TS), r1 = (int) Math.floor((y + h - 0.01f) / TS);
        for (int r = r0; r <= r1; r++) for (int c = c0; c <= c1; c++) if (solid(c, r)) return true;
        return false;
    }

    // ---------------------------------------------------------------- update

    private void update() {
        boolean left = tL || kL, right = tR || kR, jump = tJ || kJ;
        int dir = (left ? -1 : 0) + (right ? 1 : 0);
        if (dir != 0) { dirMem = dir; dirMemT = 0; facingRight = dir > 0; } else dirMemT++;
        boolean jumpPress = jump && !jumpPrev;
        jumpPrev = jump;
        jumpBuf = jumpPress ? 6 : Math.max(0, jumpBuf - 1);
        coyote = onGround ? 5 : Math.max(0, coyote - 1);
        if (inv > 0) inv--;
        if (msgT > 0) msgT--;

        // horizontal speed
        float target = dir * SPEED;
        if (onGround) {
            if (dir != 0) vx += clampF(target - vx, 0.7f);
            else { vx *= 0.5f; if (Math.abs(vx) < 0.15f) vx = 0; }
        } else if (dir != 0) {
            vx += clampF(target - vx, 0.4f);
        }

        // vine
        int cx = (int) Math.floor((px + PW / 2f) / TS);
        boolean onVine = false;
        int vr0 = (int) Math.floor(py / TS), vr1 = (int) Math.floor((py + PH - 0.01f) / TS);
        for (int r = vr0; r <= vr1; r++) if (tile(cx, r) == 'V') onVine = true;
        climbing = onVine && (jump || (vy > 0 && !onGround) || climbing);

        if (onVine && jump) {
            vy = -1.6f;
        } else if (onVine) {
            vy = 0.8f;
        } else {
            vy = Math.min(MAXFALL, vy + GRAV);
        }

        // jump
        if (!onVine && jumpBuf > 0 && coyote > 0) {
            vy = -JUMP;
            if (dir == 0 && dirMemT <= 8) { vx = dirMem * SPEED; facingRight = dirMem > 0; }
            jumpBuf = 0;
            coyote = 0;
            onGround = false;
        }
        if (!jump && vy < -3.2f && !onVine) vy = -3.2f;

        // move X
        px += vx;
        if (px < 0) { px = 0; vx = 0; }
        if (px > lv.w * TS - PW) { px = lv.w * TS - PW; vx = 0; }
        if (hitSolid(px, py, PW, PH)) {
            if (vx > 0) px = (float) Math.floor((px + PW - 0.01f) / TS) * TS - PW;
            else if (vx < 0) px = ((float) Math.floor(px / TS) + 1) * TS;
            vx = 0;
        }
        // move Y
        py += vy;
        onGround = false;
        if (hitSolid(px, py, PW, PH)) {
            if (vy > 0) {
                py = (float) Math.floor((py + PH - 0.01f) / TS) * TS - PH;
                onGround = true;
            } else if (vy < 0) {
                py = ((float) Math.floor(py / TS) + 1) * TS;
            }
            vy = 0;
        }

        if (py > Level.ROWS * TS) { fall(); return; }
        if (onGround) rememberSafe();

        // hazards and items
        int c0 = (int) Math.floor((px + 1) / TS), c1 = (int) Math.floor((px + PW - 1.01f) / TS);
        int r0 = (int) Math.floor((py + 1) / TS), r1 = (int) Math.floor((py + PH - 0.01f) / TS);
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                char t = tile(c, r);
                switch (t) {
                    case 'W': case 'w':
                        fall();
                        return;
                    case 'S':
                        if (py + PH > r * TS + 7) { hurt(0); }
                        break;
                    case 'c': take(c, r); setScore(score + 10); break;
                    case 'd': take(c, r); setScore(score + 50); gems++; break;
                    case 'r': take(c, r); setScore(score + 100); gems++; break;
                    case 'h':
                        take(c, r);
                        if (lives < MAX_LIVES) lives++; else setScore(score + 50);
                        break;
                    case 'k': take(c, r); hasKey = true; setMsg("Pegou a chave! Corra para o baú!"); break;
                    case 'E':
                        if (hasKey) {
                            setScore(score + 500);
                            endGame(DONE);
                            return;
                        } else setMsg("Falta a chave!");
                        break;
                    default: break;
                }
            }
        }

        updateEnemies();
        camX = clampCam((int) (px + PW / 2f) - W / 2);
    }

    private static float clampF(float d, float m) { return d > m ? m : d < -m ? -m : d; }

    private void take(int c, int r) { lv.g[r][c] = '.'; }

    private void setMsg(String s) { msg = s; msgT = 60; }

    private void rememberSafe() {
        int r = (int) Math.floor((py + PH) / TS);
        int cm = (int) Math.floor((px + PW / 2f) / TS);
        int cl = (int) Math.floor((px - 8) / TS), cr = (int) Math.floor((px + PW + 8) / TS);
        if (solid(cl, r) && solid(cm, r) && solid(cr, r) && tile(cm, r - 1) != 'S' && tile(cl, r - 1) != 'S'
            && tile(cr, r - 1) != 'S') {
            safeX = px; safeY = py;
        }
    }

    private void fall() {
        lives--;
        if (lives <= 0) { endGame(OVER); return; }
        px = safeX; py = safeY; vx = vy = 0;
        inv = 60;
        setMsg("Ops! Tente de novo.");
    }

    private void hurt(int knockDir) {
        if (inv > 0) return;
        lives--;
        if (lives <= 0) { endGame(OVER); return; }
        inv = 60;
        vy = -5f;
        vx = knockDir * 2.5f;
        onGround = false;
    }

    private void updateEnemies() {
        for (int i = 0; i < en; i++) {
            if (!ealive[i]) { if (edead[i] > 0) edead[i]--; continue; }
            float sp = etype[i] == Level.GATOR ? 0.7f : etype[i] == Level.SCORPION ? 0.9f : 0.6f;
            float nx = ex[i] + edir[i] * sp;
            int footRow = (int) Math.floor((ey[i] + eh[i] - 1) / TS);
            int frontCol = (int) Math.floor((edir[i] > 0 ? nx + ew[i] : nx) / TS);
            boolean block = solid(frontCol, footRow) || tile(frontCol, footRow) == 'S' || !solid(frontCol, footRow + 1);
            if (block) edir[i] = -edir[i]; else ex[i] = nx;

            // collision with the player
            if (px + PW > ex[i] + 2 && px < ex[i] + ew[i] - 2 && py + PH > ey[i] && py < ey[i] + eh[i]) {
                boolean stomp = etype[i] != Level.GATOR && vy > 0 && py + PH - vy < ey[i] + eh[i] * 0.7f + 1;
                if (stomp) {
                    ealive[i] = false;
                    edead[i] = 10;
                    vy = -5.5f;
                    setScore(score + 100);
                } else {
                    hurt(px + PW / 2f < ex[i] + ew[i] / 2f ? -1 : 1);
                }
            }
        }
    }

    // ---------------------------------------------------------------- input

    private void readTouch(MotionEvent e) {
        int a = e.getAction() & MotionEvent.ACTION_MASK;
        boolean l = false, r = false, j = false;
        if (a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) {
            int skip = a == MotionEvent.ACTION_POINTER_UP
                ? (e.getAction() & MotionEvent.ACTION_POINTER_INDEX_MASK) >> MotionEvent.ACTION_POINTER_INDEX_SHIFT : -1;
            for (int i = 0; i < e.getPointerCount(); i++) {
                if (i == skip) continue;
                float x = (e.getX(i) - ox) / scale, y = (e.getY(i) - oy) / scale;
                if (y >= CTRL_Y) {
                    if (x < 63) l = true; else if (x < 130) r = true; else j = true;
                } else {
                    j = true;
                }
            }
        }
        tL = l; tR = r; tJ = j;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction() & MotionEvent.ACTION_MASK;
        if (state != PLAY) {
            if (a == MotionEvent.ACTION_DOWN && stateT > 10) advance();
            return true;
        }
        readTouch(e);
        return true;
    }

    private void advance() {
        switch (state) {
            case TITLE: case OVER: case WIN: if (state == TITLE || stateT > 20) newGame(); break;
            case DONE:
                levelNo++;
                if (levelNo >= Level.COUNT) endGame(WIN); else loadLevel();
                break;
            default: break;
        }
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_BACK) return super.onKeyDown(k, e);
        if (state != PLAY) {
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_DPAD_UP) {
                if (stateT > 10) advance();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT) kL = true;
        else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) kR = true;
        else if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_CENTER) kJ = true;
        else return super.onKeyDown(k, e);
        return true;
    }

    @Override
    public boolean onKeyUp(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_DPAD_LEFT) kL = false;
        else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) kR = false;
        else if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_CENTER) kJ = false;
        else return super.onKeyUp(k, e);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas canvas) {
        render();
        canvas.drawColor(0xFF000000);
        canvas.drawBitmap(fb, src, dst, blit);
    }

    private void text(String s, float x, float y, int size, int col, Paint.Align al) {
        paint.setTextSize(size);
        paint.setTextAlign(al);
        paint.setColor(col);
        fc.drawText(s, x, y, paint);
    }

    private void rect(int col, int x, int y, int w, int h) {
        paint.setColor(col);
        fc.drawRect(x, y, x + w, y + h, paint);
    }

    private void item(Bitmap b, int x, int y) {
        fc.drawBitmap(b, x + (TS - b.getWidth()) / 2, y + (TS - b.getHeight()) / 2, null);
    }

    private void drawBg(int cam) {
        int off = (int) ((cam * 0.35f)) % 240;
        fc.drawBitmap(Art.bg, -off, HUD, null);
        fc.drawBitmap(Art.bg, 240 - off, HUD, null);
    }

    private void render() {
        if (state == TITLE) { renderTitle(); return; }
        fc.drawColor(0xFF000000);
        // world
        fc.save();
        fc.clipRect(0, HUD, W, CTRL_Y);
        drawBg(camX);
        fc.translate(-camX, HUD);
        int c0 = camX / TS, c1 = Math.min(lv.w - 1, (camX + W) / TS + 1);
        for (int[] d : lv.decor) {
            if (d[1] < c0 - 3 || d[1] > c1 + 3) continue;
            if (d[0] == Level.TREE) fc.drawBitmap(Art.tree, d[1] * TS - 14, d[2] * TS - Art.tree.getHeight() + 2, null);
            else if (d[0] == Level.BUSH) fc.drawBitmap(Art.bush, d[1] * TS - 4, d[2] * TS - Art.bush.getHeight() + 2, null);
            else if (d[0] == Level.TUFT) fc.drawBitmap(Art.tuft, d[1] * TS - 2, d[2] * TS - Art.tuft.getHeight() + 1, null);
            else fc.drawBitmap(Art.sign, d[1] * TS - 1, d[2] * TS - Art.sign.getHeight(), null);
        }
        Bitmap wt = (frame / 8) % 2 == 0 ? Art.water0 : Art.water1;
        int bob = (frame / 6) % 2;
        for (int r = 0; r < Level.ROWS; r++) {
            for (int c = c0; c <= c1; c++) {
                char t = lv.g[r][c];
                if (t == '.') continue;
                int x = c * TS, y = r * TS;
                switch (t) {
                    case 'G': fc.drawBitmap(Art.grass[(c * 7 + r * 3) % 6], x, y, null); break;
                    case 'D': fc.drawBitmap(Art.dirt[(c * 5 + r * 3) % 3], x, y, null); break;
                    case 'P': {
                        boolean pl = tile(c - 1, r) == 'P', pr = tile(c + 1, r) == 'P';
                        fc.drawBitmap(!pl && pr ? Art.platL : pl && !pr ? Art.platR : Art.platM, x, y, null);
                        break;
                    }
                    case 'W': fc.drawBitmap(wt, x, y, null); break;
                    case 'w': fc.drawBitmap(Art.waterDeep, x, y, null); break;
                    case 'S': fc.drawBitmap(Art.spikes, x, y + 16 - Art.spikes.getHeight(), null); break;
                    case 'V': fc.drawBitmap(Art.vine, x, y, null); break;
                    case 'c': item(Art.coin, x, y + bob); break;
                    case 'd': item(Art.diamond, x, y + bob); break;
                    case 'r': item(Art.ruby, x, y + bob); break;
                    case 'h': item(Art.heart, x, y + bob); break;
                    case 'k': item(Art.key, x, y + bob); break;
                    case 'E':
                        fc.drawBitmap(Art.chest, x, y + 1, null);
                        if (hasKey) fc.drawBitmap(Art.star, x, y - 14 - bob * 2, null);
                        break;
                    default: break;
                }
            }
        }
        for (int i = 0; i < en; i++) drawEnemy(i);
        if (state != OVER && (inv == 0 || (frame / 3) % 2 == 0)) drawPlayer((int) px, (int) py);
        fc.restore();

        drawHud();
        drawControls();
        if (state == PLAY && msgT > 0) {
            rect(0xCC000000, 0, HUD + 6, W, 16);
            text(msg, W / 2f, HUD + 18, 11, 0xFFFFFFFF, Paint.Align.CENTER);
        }
        if (state == DONE) {
            overlay("FASE COMPLETA!", levelNo + 1 >= Level.COUNT ? "Toque para continuar" : "Toque para a próxima fase");
        } else if (state == OVER) {
            overlay("FIM DE JOGO", "Pontos " + score + "  Toque p/ jogar");
        } else if (state == WIN) {
            overlay("VOCÊ VENCEU!", "Pontos " + score + "  Toque p/ jogar");
        }
    }

    private void overlay(String big, String small) {
        rect(0xDD000000, 10, 110, 220, 70);
        text(big, W / 2f, 140, 20, 0xFFFFD600, Paint.Align.CENTER);
        text(small, W / 2f, 164, 11, 0xFFFFFFFF, Paint.Align.CENTER);
    }

    private void renderTitle() {
        fc.drawColor(0xFF000000);
        fc.save();
        fc.clipRect(0, 0, W, CTRL_Y + 40);
        fc.translate(0, -HUD + 24);
        drawBg(frame * 3);
        fc.restore();
        // ground strip with a running explorer
        for (int x = 0; x < W; x += TS) {
            fc.drawBitmap(Art.grass[(x / TS) % 6], x, 232, null);
            fc.drawBitmap(Art.dirt[(x / TS) % 3], x, 248, null);
        }
        fc.drawBitmap(Art.tree, 8, 232 - Art.tree.getHeight() + 2, null);
        fc.drawBitmap(Art.bush, 190, 232 - Art.bush.getHeight() + 2, null);
        facingRight = true;
        fc.drawBitmap(Art.run[(frame / 3) % 5], 108, 232 - 26, null);
        rect(0xAA000000, 14, 30, 212, 92);
        text("AVENTURA", W / 2f, 66, 30, 0xFFFFD600, Paint.Align.CENTER);
        text("NA SELVA", W / 2f, 98, 30, 0xFF8BC34A, Paint.Align.CENTER);
        text("do Nolan", W / 2f, 116, 12, 0xFFFFFFFF, Paint.Align.CENTER);
        if ((frame / 12) % 2 == 0) text("Toque para jogar", W / 2f, 290, 14, 0xFFFFFFFF, Paint.Align.CENTER);
        text("Recorde: " + best, W / 2f, 310, 11, 0xFFB0BEC5, Paint.Align.CENTER);
    }

    private void drawEnemy(int i) {
        float x = ex[i], y = ey[i];
        if (x + ew[i] < camX || x > camX + W) return;
        boolean right = edir[i] > 0;
        if (!ealive[i]) {
            if (edead[i] > 0) { // squashed
                paint.setColor(0xFF555555);
                fc.drawRect((int) x, (int) y + 8, (int) x + ew[i], (int) y + 12, paint);
            }
            return;
        }
        int f = (frame / 5) % 4;
        Bitmap[] set;
        switch (etype[i]) {
            case Level.GATOR: set = right ? Art.gator : Art.gatorL; break;
            case Level.SCORPION: set = right ? Art.scorp : Art.scorpL; break;
            default: set = right ? Art.snake : Art.snakeL; break;
        }
        Bitmap b = set[f];
        fc.drawBitmap(b, (int) x + (ew[i] - b.getWidth()) / 2, (int) y + eh[i] - b.getHeight(), null);
    }

    private void drawPlayer(int x, int y) {
        Bitmap b;
        boolean r = facingRight;
        if (climbing) b = r ? Art.climb : Art.climbL;
        else if (!onGround) b = vy < 0 ? (r ? Art.jump : Art.jumpL) : (r ? Art.fall : Art.fallL);
        else if (Math.abs(vx) > 0.3f) b = r ? Art.run[(frame / 3) % 5] : Art.runL[(frame / 3) % 5];
        else b = r ? Art.idle : Art.idleL;
        fc.drawBitmap(b, x + PW / 2 - 12, y + PH - 26, null);
    }

    private void drawHud() {
        rect(0xFF000000, 0, 0, W, HUD);
        rect(0xFF1B5E20, 0, HUD - 1, W, 1);
        text("PONTOS " + scoreStr, 4, 11, 11, 0xFFFFFFFF, Paint.Align.LEFT);
        text("FASE " + (levelNo + 1), W - 4, 11, 11, 0xFFFFFFFF, Paint.Align.RIGHT);
        for (int i = 0; i < lives; i++) fc.drawBitmap(Art.hudHeart, 4 + i * 12, 13, null);
        fc.drawBitmap(Art.hudCoin, 100, 13, null);
        text("x" + gems, 112, 21, 11, 0xFFFFD600, Paint.Align.LEFT);
        fc.drawBitmap(hasKey ? Art.hudKey : Art.hudKeyOff, W - 14, 12, null);
    }

    private void drawControls() {
        rect(0xFF101810, 0, CTRL_Y, W, H - CTRL_Y);
        rect(0xFF2E7D32, 0, CTRL_Y, W, 1);
        button(Art.btnLeft, 6, 286, tL || kL);
        button(Art.btnRight, 66, 286, tR || kR);
        button(Art.btnJump, 138, 286, tJ || kJ);
    }

    private void button(Bitmap b, int x, int y, boolean down) {
        btnPaint.setColorFilter(down ? new LightingColorFilter(0xFFFFFF, 0x606060) : null);
        fc.drawBitmap(b, x, y, btnPaint);
    }
}
