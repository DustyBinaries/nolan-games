package com.nolan.battle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Random;

/**
 * Batalha: a sandbox battle simulator inspired by neal.fun's Battle Draw. Pick a troop in the tray, tap or drag on the
 * field to place it, then press INICIAR and watch the two teams fight. The world is 240 px tall and is scaled to the
 * screen height.
 */
public class BattleView extends View {
    private static final int FRAME_MS = 33;
    private static final float H = 240, TOP = 26, TRAY = 36;
    private static final int MAX_UNITS = 60;
    private static final int RED = 0xFFE53935, BLUE = 0xFF1E88E5;

    // kinds of attack
    private static final int MELEE = 0, BULLET = 1, ARROW = 2, MAGIC = 3, FIRE = 4, BOMB = 5;

    private static final String[] NAME = {
        "Soldado", "Metralha", "Atirador", "Lanceiro", "Arqueiro", "Cavaleiro", "Ninja", "Bomba",
        "Javali", "Rato", "Formiga", "Jacare", "Cobra", "Urso",
        "Goblin", "Gosma", "Bruxa", "Ogro", "Dragao",
        "Pedra", "Agua", "Arvore", "Mina", "Banana", "Barril"};
    // hp, damage, attack gap (edge to edge), speed, cooldown, radius, kind
    private static final float[][] ST = {
        {40, 6, 70, 0.6f, 40, 7, BULLET},
        {50, 3, 50, 0.55f, 9, 7, BULLET},
        {25, 22, 120, 0.45f, 90, 7, BULLET},
        {60, 9, 12, 0.7f, 30, 7, MELEE},
        {30, 7, 90, 0.6f, 50, 7, ARROW},
        {90, 12, 12, 1.3f, 35, 9, MELEE},
        {35, 8, 4, 1.5f, 18, 6, MELEE},
        {20, 40, 3, 1.1f, 10, 6, BOMB},
        {70, 10, 3, 1.1f, 30, 8, MELEE},
        {12, 3, 2, 1.5f, 15, 5, MELEE},
        {6, 2, 2, 1.2f, 12, 4, MELEE},
        {120, 18, 4, 0.5f, 50, 10, MELEE},
        {25, 7, 3, 1.2f, 22, 6, MELEE},
        {140, 16, 5, 0.7f, 40, 10, MELEE},
        {30, 6, 3, 1.1f, 22, 6, MELEE},
        {80, 4, 3, 0.4f, 25, 8, MELEE},
        {35, 9, 85, 0.5f, 55, 7, MAGIC},
        {200, 22, 6, 0.5f, 55, 12, MELEE},
        {160, 12, 75, 0.7f, 45, 11, FIRE}};
    private static final String[] CAT = {"Tropas", "Bichos", "Mitos", "Terreno"};
    private static final int[] CAT_START = {0, 8, 14, 19};
    private static final int[] CAT_COUNT = {8, 6, 5, 6};
    private static final float[] OR = {9, 15, 5, 6, 5, 7}; // obstacle radius

    private static class Unit {
        float x, y, kx, ky, face = 1, r;
        int type, team, id, hp, maxhp, cd, stun, hurt, atk;
        Unit target;
        boolean moving;
    }

    private static class Obs {
        float x, y, r;
        int type;
        boolean alive = true;
    }

    private static class Proj {
        float x, y, vx, vy, dmg, splash;
        int team, life, kind;
    }

    private static class Part {
        float x, y, vx, vy, size;
        int life, max, col;
        boolean ring;
    }

    private final ArrayList<Unit> units = new ArrayList<Unit>();
    private final ArrayList<Obs> obs = new ArrayList<Obs>();
    private final ArrayList<Proj> projs = new ArrayList<Proj>();
    private final ArrayList<Part> parts = new ArrayList<Part>();
    private final ArrayList<float[]> snapU = new ArrayList<float[]>();
    private final ArrayList<float[]> snapO = new ArrayList<float[]>();

    private int sw = 320, sh = 240;
    private float scale = 1, vw = 320;
    private int frame, nextId;
    private int cat, sel;
    private boolean teamMode = true, eraser, running, ended, paused, placing;
    private float lastPX, lastPY;
    private String msg = "", winText = "";
    private int msgT, winTeam = -1;
    private boolean flash;

    private final RectF bStart = new RectF(), bMode = new RectF(), bErase = new RectF(), bClear = new RectF(),
        bTab = new RectF();
    private float tabW = 46, slotW = 34;
    private float[] gx = new float[24], gy = new float[24];

    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Random rnd = new Random();

    private final Handler handler = new Handler() {
        @Override
        public void handleMessage(Message m) {
            if (paused) return;
            step();
            invalidate();
            sendEmptyMessageDelayed(0, FRAME_MS);
        }
    };

    public BattleView(Context c) {
        super(c);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setFocusable(true);
        setFocusableInTouchMode(true);
        Random g = new Random(7);
        for (int i = 0; i < gx.length; i++) { gx[i] = g.nextFloat(); gy[i] = g.nextFloat(); }
    }

    public void pause() {
        paused = true;
        handler.removeMessages(0);
        placing = false;
    }

    public void resume() {
        paused = false;
        handler.removeMessages(0);
        handler.sendEmptyMessageDelayed(0, FRAME_MS);
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        sw = nw; sh = nh;
        scale = nh / H;
        vw = nw / scale;
        bStart.set(4, 3, 64, 23);
        bMode.set(68, 3, 124, 23);
        bClear.set(vw - 30, 3, vw - 4, 23);
        bErase.set(vw - 60, 3, vw - 34, 23);
        bTab.set(2, H - TRAY + 3, tabW - 2, H - 3);
        slotW = (vw - tabW) / 8f;
    }

    // ------------------------------------------------------------------ actions

    private void toast(String s) { msg = s; msgT = 70; }

    private void toggleRun() {
        if (!running) {
            int alive = 0, first = -1;
            boolean two = false;
            for (int i = 0; i < units.size(); i++) {
                alive++;
                Unit u = units.get(i);
                if (first == -1) first = u.team; else if (u.team != first) two = true;
            }
            if (alive < 2 || !two) {
                toast(teamMode ? "Coloque tropas nos dois lados!" : "Coloque pelo menos 2 tropas!");
                return;
            }
            snapU.clear(); snapO.clear();
            for (int i = 0; i < units.size(); i++) {
                Unit u = units.get(i);
                snapU.add(new float[] {u.type, u.x, u.y});
            }
            for (int i = 0; i < obs.size(); i++) {
                Obs o = obs.get(i);
                snapO.add(new float[] {o.type, o.x, o.y});
            }
            running = true;
            ended = false;
            eraser = false;
        } else {
            units.clear(); obs.clear(); projs.clear(); parts.clear();
            for (int i = 0; i < snapU.size(); i++) {
                float[] s = snapU.get(i);
                addUnit((int) s[0], s[1], s[2]);
            }
            for (int i = 0; i < snapO.size(); i++) {
                float[] s = snapO.get(i);
                addObs((int) s[0], s[1], s[2]);
            }
            running = false;
            ended = false;
        }
    }

    private void toggleMode() {
        if (running) { toast("Aperte REINICIAR primeiro"); return; }
        teamMode = !teamMode;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            u.team = teamMode ? (u.x < vw / 2 ? 0 : 1) : u.id;
        }
    }

    private void clearAll() {
        units.clear(); obs.clear(); projs.clear(); parts.clear();
        running = false; ended = false;
    }

    private void addUnit(int type, float x, float y) {
        Unit u = new Unit();
        u.type = type;
        u.r = ST[type][5];
        u.hp = u.maxhp = (int) ST[type][0];
        u.id = nextId++;
        u.cd = rnd.nextInt(20);
        u.x = Math.max(u.r, Math.min(vw - u.r, x));
        u.y = Math.max(TOP + u.r + 4, Math.min(H - TRAY - 2, y));
        u.team = teamMode ? (u.x < vw / 2 ? 0 : 1) : u.id;
        u.face = u.team == 1 && teamMode ? -1 : 1;
        if (!teamMode) u.face = u.x < vw / 2 ? 1 : -1;
        units.add(u);
    }

    private void addObs(int type, float x, float y) {
        Obs o = new Obs();
        o.type = type;
        o.r = OR[type];
        o.x = Math.max(o.r, Math.min(vw - o.r, x));
        o.y = Math.max(TOP + 6, Math.min(H - TRAY - 2, y));
        int i = 0;
        while (i < obs.size() && obs.get(i).y <= o.y) i++;
        obs.add(i, o);
    }

    private void place(float x, float y) {
        lastPX = x; lastPY = y;
        if (eraser) {
            for (int i = units.size() - 1; i >= 0; i--) {
                Unit u = units.get(i);
                float dx = u.x - x, dy = u.y - y;
                if (dx * dx + dy * dy < 16 * 16) { puff(u.x, u.y, 4); units.remove(i); }
            }
            for (int i = obs.size() - 1; i >= 0; i--) {
                Obs o = obs.get(i);
                float dx = o.x - x, dy = o.y - y;
                if (dx * dx + dy * dy < (o.r + 6) * (o.r + 6)) obs.remove(i);
            }
            return;
        }
        if (sel < 19) {
            if (units.size() >= MAX_UNITS) { toast("Limite de " + MAX_UNITS + " tropas!"); return; }
            addUnit(sel, x, y);
        } else {
            if (obs.size() >= 40) { toast("Muito terreno!"); return; }
            addObs(sel - 19, x, y);
        }
    }

    // ------------------------------------------------------------------ simulation

    private void puff(float x, float y, int n) {
        for (int i = 0; i < n && parts.size() < 160; i++) {
            Part p = new Part();
            p.x = x; p.y = y - 4;
            p.vx = (rnd.nextFloat() - 0.5f) * 3; p.vy = -rnd.nextFloat() * 2 - 0.3f;
            p.life = p.max = 14 + rnd.nextInt(8);
            p.size = 2 + rnd.nextFloat() * 2;
            p.col = 0xFFEEEEEE;
            parts.add(p);
        }
    }

    private void spark(float x, float y, int col, float size) {
        if (parts.size() >= 160) return;
        Part p = new Part();
        p.x = x; p.y = y;
        p.vx = (rnd.nextFloat() - 0.5f) * 1.5f; p.vy = -rnd.nextFloat();
        p.life = p.max = 8 + rnd.nextInt(5);
        p.size = size; p.col = col;
        parts.add(p);
    }

    private void ring(float x, float y, float rad, int col) {
        Part p = new Part();
        p.x = x; p.y = y; p.ring = true; p.size = rad; p.col = col;
        p.life = p.max = 12;
        parts.add(p);
    }

    private void damage(Unit t, float dmg, float fx, float fy, float kb) {
        if (t.hp <= 0) return;
        t.hp -= (int) Math.ceil(dmg);
        t.hurt = 5;
        float dx = t.x - fx, dy = t.y - fy;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 0.01f) { dx = 1; d = 1; }
        t.kx += dx / d * kb;
        t.ky += dy / d * kb;
        spark(t.x, t.y - t.r, 0xFFFFEB3B, 2);
    }

    /** team >= 0: units of that team are spared. */
    private void explode(float x, float y, float rad, float dmg, int team) {
        ring(x, y, rad, 0xFFFFA000);
        for (int i = 0; i < 8; i++) spark(x + (rnd.nextFloat() - 0.5f) * rad, y + (rnd.nextFloat() - 0.5f) * rad * 0.6f,
            i % 2 == 0 ? 0xFFFF7043 : 0xFFFFEB3B, 3 + rnd.nextFloat() * 3);
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            if (u.hp <= 0 || (team >= 0 && u.team == team)) continue;
            float dx = u.x - x, dy = u.y - y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < rad + u.r) damage(u, dmg * (1f - Math.min(0.6f, d / (rad * 1.6f))), x, y, 5);
        }
        for (int i = 0; i < obs.size(); i++) {
            Obs o = obs.get(i);
            if (!o.alive || (o.type != 3 && o.type != 5)) continue;
            float dx = o.x - x, dy = o.y - y;
            if (dx * dx + dy * dy < rad * rad) {
                o.alive = false;
                explode(o.x, o.y, o.type == 5 ? 36 : 30, o.type == 5 ? 60 : 45, -1);
            }
        }
    }

    private void shoot(Unit u, Unit t) {
        Proj p = new Proj();
        int kind = (int) ST[u.type][6];
        float dx = t.x - u.x, dy = (t.y - t.r * 0.5f) - (u.y - u.r);
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 0.01f) d = 0.01f;
        float ang = (float) Math.atan2(dy, dx) + (rnd.nextFloat() - 0.5f) * 0.12f;
        float sp = kind == BULLET ? 6f : kind == ARROW ? 4.2f : kind == MAGIC ? 3.5f : 3f;
        p.x = u.x + (float) Math.cos(ang) * (u.r + 4);
        p.y = u.y - u.r + (float) Math.sin(ang) * (u.r + 4);
        p.vx = (float) Math.cos(ang) * sp;
        p.vy = (float) Math.sin(ang) * sp;
        p.dmg = ST[u.type][1];
        p.team = u.team;
        p.kind = kind;
        p.life = (int) (ST[u.type][2] * 1.5f / sp) + 6;
        p.splash = kind == FIRE ? 16 : 0;
        projs.add(p);
        u.atk = 6;
    }

    private void attack(Unit u, Unit t) {
        int kind = (int) ST[u.type][6];
        u.cd = (int) ST[u.type][4] + rnd.nextInt(5);
        if (kind == MELEE) {
            damage(t, ST[u.type][1], u.x, u.y, 2.5f);
            u.atk = 8;
        } else if (kind == BOMB) {
            u.hp = 0;
            explode(u.x, u.y, 32, ST[u.type][1], u.team);
        } else {
            shoot(u, t);
        }
    }

    private void step() {
        frame++;
        if (msgT > 0) msgT--;
        // keep units sorted by y (insertion sort, nearly sorted already)
        for (int i = 1; i < units.size(); i++) {
            Unit k = units.get(i);
            int j = i - 1;
            while (j >= 0 && units.get(j).y > k.y) { units.set(j + 1, units.get(j)); j--; }
            units.set(j + 1, k);
        }
        if (running && !ended) simulate();
        for (int i = parts.size() - 1; i >= 0; i--) {
            Part p = parts.get(i);
            p.x += p.vx; p.y += p.vy;
            if (!p.ring) p.vy += 0.05f;
            if (--p.life <= 0) parts.remove(i);
        }
    }

    private void simulate() {
        int n = units.size();
        for (int i = 0; i < n; i++) {
            Unit u = units.get(i);
            if (u.hp <= 0) continue;
            if (u.cd > 0) u.cd--;
            if (u.hurt > 0) u.hurt--;
            if (u.atk > 0) u.atk--;
            u.x += u.kx; u.y += u.ky;
            u.kx *= 0.75f; u.ky *= 0.75f;
            u.moving = false;
            if (u.stun > 0) { u.stun--; if (u.stun % 6 == 0) spark(u.x, u.y - u.r * 2, 0xFFFFEB3B, 2); continue; }

            Unit t = u.target;
            if (t == null || t.hp <= 0 || (frame + u.id) % 8 == 0) {
                t = null;
                float best = 1e9f;
                for (int j = 0; j < n; j++) {
                    Unit o = units.get(j);
                    if (o.hp <= 0 || o.team == u.team) continue;
                    float dx = o.x - u.x, dy = o.y - u.y;
                    float d = dx * dx + dy * dy;
                    if (d < best) { best = d; t = o; }
                }
                u.target = t;
            }
            if (t == null) continue;

            float dx = t.x - u.x, dy = t.y - u.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < 0.01f) d = 0.01f;
            if (Math.abs(dx) > 2) u.face = dx > 0 ? 1 : -1;
            float gap = d - u.r - t.r;
            if (gap <= ST[u.type][2]) {
                if (u.cd <= 0) attack(u, t);
            } else {
                float sp = ST[u.type][3];
                float dirx = dx / d, diry = dy / d;
                for (int k = 0; k < obs.size(); k++) {
                    Obs o = obs.get(k);
                    if (!o.alive) continue;
                    if (o.type == 1) {
                        float ox = o.x - u.x, oy = o.y - u.y;
                        if (ox * ox + oy * oy < o.r * o.r) sp *= 0.5f;
                    } else if (o.type == 0 || o.type == 2) {
                        float ox = u.x - o.x, oy = u.y - o.y;
                        float od = (float) Math.sqrt(ox * ox + oy * oy);
                        float lim = u.r + o.r + 9;
                        if (od < lim && od > 0.01f && ox * dirx + oy * diry < 0) {
                            // steer around: add the tangent that agrees with our heading
                            float tx = -oy / od, ty = ox / od;
                            if (tx * dirx + ty * diry < 0) { tx = -tx; ty = -ty; }
                            dirx += tx * 1.2f; diry += ty * 1.2f;
                        }
                    }
                }
                float l = (float) Math.sqrt(dirx * dirx + diry * diry);
                if (l > 0.01f) { dirx /= l; diry /= l; }
                u.x += dirx * sp;
                u.y += diry * sp;
                u.moving = true;
            }
        }
        // separation between units
        for (int i = 0; i < n; i++) {
            Unit a = units.get(i);
            if (a.hp <= 0) continue;
            for (int j = i + 1; j < n; j++) {
                Unit b = units.get(j);
                if (b.hp <= 0) continue;
                float dx = b.x - a.x, dy = b.y - a.y;
                float min = a.r + b.r - 2;
                float d2 = dx * dx + dy * dy;
                if (d2 < min * min) {
                    float d = (float) Math.sqrt(d2);
                    if (d < 0.01f) { dx = rnd.nextFloat() - 0.5f; dy = rnd.nextFloat() - 0.5f; d = 0.5f; }
                    float push = (min - d) * 0.5f * 0.6f;
                    dx = dx / d * push; dy = dy / d * push;
                    a.x -= dx; a.y -= dy; b.x += dx; b.y += dy;
                }
            }
        }
        // obstacles, triggers, bounds
        for (int i = 0; i < n; i++) {
            Unit u = units.get(i);
            if (u.hp <= 0) continue;
            for (int k = 0; k < obs.size(); k++) {
                Obs o = obs.get(k);
                if (!o.alive) continue;
                float dx = u.x - o.x, dy = u.y - o.y;
                float d2 = dx * dx + dy * dy;
                if (o.type == 0 || o.type == 2) {
                    float min = u.r * 0.7f + o.r;
                    if (d2 < min * min) {
                        float d = (float) Math.sqrt(d2);
                        if (d < 0.01f) { dx = 1; d = 1; }
                        u.x = o.x + dx / d * min; u.y = o.y + dy / d * min;
                    }
                } else if (o.type >= 3) {
                    float min = u.r + o.r - 2;
                    if (d2 < min * min) {
                        o.alive = false;
                        if (o.type == 3) explode(o.x, o.y, 30, 45, -1);
                        else if (o.type == 5) explode(o.x, o.y, 36, 60, -1);
                        else { u.stun = 50; puff(u.x, u.y, 4); }
                    }
                }
            }
            u.x = Math.max(u.r, Math.min(vw - u.r, u.x));
            u.y = Math.max(TOP + u.r + 4, Math.min(H - TRAY - 2, u.y));
        }
        // projectiles
        for (int i = projs.size() - 1; i >= 0; i--) {
            Proj p = projs.get(i);
            p.x += p.vx; p.y += p.vy;
            boolean dead = --p.life <= 0 || p.x < 0 || p.x > vw || p.y < TOP || p.y > H - TRAY;
            if (p.kind == FIRE || p.kind == MAGIC) spark(p.x, p.y, p.kind == FIRE ? 0xFFFF7043 : 0xFFCE93D8, 2.5f);
            if (!dead) {
                for (int k = 0; k < obs.size(); k++) {
                    Obs o = obs.get(k);
                    if (!o.alive || (o.type != 0 && o.type != 2)) continue;
                    float dx = p.x - o.x, dy = p.y - (o.y - 4);
                    if (dx * dx + dy * dy < o.r * o.r) { dead = true; break; }
                }
            }
            if (!dead) {
                for (int j = 0; j < units.size(); j++) {
                    Unit u = units.get(j);
                    if (u.hp <= 0 || u.team == p.team) continue;
                    float dx = p.x - u.x, dy = p.y - (u.y - u.r);
                    float rr = u.r + 1;
                    if (dx * dx + dy * dy < rr * rr) {
                        if (p.splash > 0) explode(p.x, p.y, p.splash, p.dmg, p.team);
                        else damage(u, p.dmg, p.x - p.vx, p.y - p.vy, 1.5f);
                        dead = true;
                        break;
                    }
                }
            }
            if (dead) projs.remove(i);
        }
        // cleanup dead obstacles and units, check for a winner
        for (int i = obs.size() - 1; i >= 0; i--) if (!obs.get(i).alive) obs.remove(i);
        for (int i = units.size() - 1; i >= 0; i--) {
            Unit u = units.get(i);
            if (u.hp <= 0) { puff(u.x, u.y, 6); units.remove(i); }
        }
        int first = -1;
        boolean many = false;
        Unit last = null;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            last = u;
            if (first == -1) first = u.team; else if (u.team != first) many = true;
        }
        if (!many) {
            ended = true;
            winTeam = first;
            if (last == null) winText = "Empate!";
            else if (teamMode) winText = first == 0 ? "Vermelho venceu!" : "Azul venceu!";
            else winText = NAME[last.type] + " venceu!";
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() / scale, y = e.getY() / scale;
        switch (e.getAction()) {
        case MotionEvent.ACTION_DOWN:
            placing = false;
            if (y < TOP) {
                if (bStart.contains(x, y)) toggleRun();
                else if (bMode.contains(x, y)) toggleMode();
                else if (bErase.contains(x, y)) eraser = !eraser;
                else if (bClear.contains(x, y)) clearAll();
            } else if (y >= H - TRAY) {
                if (x < tabW) {
                    cat = (cat + 1) % CAT.length;
                    sel = CAT_START[cat];
                    eraser = false;
                } else {
                    int i = (int) ((x - tabW) / slotW);
                    if (i >= 0 && i < CAT_COUNT[cat]) { sel = CAT_START[cat] + i; eraser = false; }
                }
            } else {
                placing = true;
                place(x, y);
            }
            break;
        case MotionEvent.ACTION_MOVE:
            if (placing && y >= TOP && y < H - TRAY) {
                float dx = x - lastPX, dy = y - lastPY;
                float gap = eraser ? 10 : sel < 19 ? Math.max(11, ST[sel][5] * 2 + 2) : OR[sel - 19] * 2 + 2;
                if (dx * dx + dy * dy >= gap * gap) place(x, y);
            }
            break;
        default:
            placing = false;
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_MENU) {
            toggleRun();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ drawing helpers

    private int tint(int col) { return flash ? 0xFFFFFFFF : col; }

    private void oval(Canvas c, float cx, float cy, float rx, float ry, int col) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(col);
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        c.drawOval(rect, paint);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(w);
        paint.setColor(col);
        c.drawLine(x1, y1, x2, y2, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void tri(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int col) {
        path.reset();
        path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(col);
        c.drawPath(path, paint);
    }

    private void eye(Canvas c, float x, float y, float r) {
        oval(c, x, y, r, r * 1.1f, 0xFFFFFFFF);
        oval(c, x + r * 0.35f, y, r * 0.5f, r * 0.6f, 0xFF111111);
    }

    private void human(Canvas c, float r, float by, int col) {
        oval(c, -r * 0.4f, -1, r * 0.35f, 2, tint(0xFF333333));
        oval(c, r * 0.4f, -1, r * 0.35f, 2, tint(0xFF333333));
        oval(c, 0, by, r * 0.9f, r, tint(col));
        eye(c, r * 0.38f, by - r * 0.25f, r * 0.3f);
    }

    /** Draws a troop facing right at (x, y) = feet; face -1 mirrors it. */
    private void drawSprite(Canvas c, int type, float x, float y, float face, float anim, float atk, boolean fl,
                            float s) {
        flash = fl;
        float r = ST[type][5];
        float bob = (float) Math.abs(Math.sin(anim)) * 1.5f;
        float by = -r - bob;
        float lg = atk * 4f; // lunge
        c.save();
        c.translate(x, y);
        c.scale(face * s, s);
        oval(c, 0, 0, r, r * 0.35f, 0x33000000);
        switch (type) {
        case 0:
            human(c, r, by, 0xFF3F6FD8);
            oval(c, 0, by - r * 0.75f, r * 0.95f, r * 0.4f, tint(0xFF2F5F2F));
            line(c, r * 0.3f, by + r * 0.2f, r + 8 + lg, by + r * 0.2f, 2.5f, 0xFF222222);
            break;
        case 1:
            human(c, r, by, 0xFFC0392B);
            line(c, -r * 0.9f, by - r * 0.55f, r * 0.9f, by - r * 0.55f, 2.2f, 0xFFFFD54F);
            line(c, r * 0.2f, by + r * 0.2f, r + 5 + lg, by + r * 0.2f, 3.6f, 0xFF222222);
            break;
        case 2:
            human(c, r, by, 0xFF9C8A55);
            line(c, -r * 1.3f, by - r * 0.6f, r * 1.3f, by - r * 0.6f, 2.4f, 0xFF5D4037);
            oval(c, 0, by - r * 0.9f, r * 0.55f, r * 0.35f, tint(0xFF5D4037));
            line(c, r * 0.2f, by + r * 0.25f, r + 16 + lg, by + r * 0.05f, 2f, 0xFF222222);
            break;
        case 3:
            human(c, r, by, 0xFFD84343);
            oval(c, 0, by - r, r * 0.3f, r * 0.3f, tint(0xFFFFD54F));
            line(c, -r * 0.3f, by + r * 0.9f, r + 13 + lg, by - r * 0.1f, 1.6f, 0xFF8D6E63);
            oval(c, r + 13 + lg, by - r * 0.1f, 2.2f, 1.6f, 0xFFE0E0E0);
            break;
        case 4:
            human(c, r, by, 0xFF8E5BB0);
            tri(c, -r * 0.85f, by - r * 0.5f, 0, by - r * 1.7f, r * 0.85f, by - r * 0.5f, tint(0xFF2E7D32));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f);
            paint.setColor(0xFF8D6E63);
            rect.set(r * 0.7f - 4 - lg * 0.2f, by - 8, r * 0.7f + 4 - lg * 0.2f, by + 8);
            c.drawArc(rect, -80, 160, false, paint);
            paint.setStyle(Paint.Style.FILL);
            line(c, r * 0.7f + 0.8f - lg * 0.2f, by - 7.8f, r * 0.7f + 0.8f - lg * 0.2f, by + 7.8f, 0.8f, 0xFFEEEEEE);
            break;
        case 5: {
            float hy = -r * 0.75f - bob;
            line(c, -r * 0.7f, hy, -r * 0.7f, 0, 2.2f, 0xFFBDBDBD);
            line(c, -r * 0.3f, hy, -r * 0.3f, 0, 2.2f, 0xFFBDBDBD);
            line(c, r * 0.4f, hy, r * 0.4f, 0, 2.2f, 0xFFBDBDBD);
            line(c, r * 0.8f, hy, r * 0.8f, 0, 2.2f, 0xFFBDBDBD);
            line(c, -r * 1.0f, hy - r * 0.2f, -r * 1.5f, hy + r * 0.5f, 2.2f, 0xFFE0E0E0);
            oval(c, -r * 0.1f, hy, r * 1.1f, r * 0.55f, tint(0xFFF5F5F5));
            oval(c, r * 1.0f, hy - r * 0.6f, r * 0.5f, r * 0.34f, tint(0xFFF5F5F5));
            oval(c, r * 1.3f, hy - r * 0.55f, 1, 1, 0xFF111111);
            oval(c, 0, hy - r * 0.8f, r * 0.45f, r * 0.55f, tint(0xFF3F6FD8));
            oval(c, 0, hy - r * 1.3f, r * 0.4f, r * 0.32f, tint(0xFF9E9E9E));
            line(c, r * 0.2f, hy - r * 0.7f, r * 1.6f + lg + 6, hy - r * 0.8f, 1.8f, 0xFF8D6E63);
            break;
        }
        case 6:
            human(c, r, by, 0xFF2B2B38);
            line(c, -r * 0.9f, by - r * 0.4f, r * 0.9f, by - r * 0.4f, 2.2f, 0xFFE53935);
            line(c, r * 0.4f, by + r * 0.3f, r + 8 + lg, by - r * 0.3f, 1.8f, 0xFFE0E0E0);
            break;
        case 7:
            human(c, r, by, 0xFFE0A030);
            oval(c, r * 0.9f + lg * 0.3f, by + r * 0.2f, r * 0.55f, r * 0.55f, 0xFF222222);
            line(c, r * 0.9f, by - r * 0.3f, r * 1.15f, by - r * 0.8f, 1.2f, 0xFF8D6E63);
            oval(c, r * 1.15f, by - r * 0.85f, 1.6f, 1.6f, (frame & 2) == 0 ? 0xFFFFEB3B : 0xFFE53935);
            break;
        case 8: {
            float hy = -r * 0.8f - bob;
            line(c, -r * 0.6f, hy, -r * 0.6f, 0, 2.4f, 0xFF5D3A24);
            line(c, r * 0.5f, hy, r * 0.5f, 0, 2.4f, 0xFF5D3A24);
            line(c, -r * 1.1f, hy - r * 0.2f, -r * 1.5f, hy - r * 0.5f, 1.6f, 0xFF5D3A24);
            oval(c, 0, hy, r * 1.15f, r * 0.8f, tint(0xFF8B5A3C));
            oval(c, r * 1.0f, hy + r * 0.1f, r * 0.5f, r * 0.4f, tint(0xFFA9795A));
            oval(c, r * 1.35f, hy + r * 0.05f, 1.2f, 1.2f, 0xFF222222);
            line(c, r * 1.0f, hy + r * 0.35f, r * 1.3f + lg * 0.3f, hy - r * 0.1f, 1.6f, 0xFFFFFFFF);
            eye(c, r * 0.8f, hy - r * 0.25f, r * 0.2f);
            tri(c, r * 0.2f, hy - r * 0.6f, r * 0.45f, hy - r * 1.1f, r * 0.6f, hy - r * 0.6f, tint(0xFF5D3A24));
            break;
        }
        case 9:
            line(c, -r * 0.9f, by + r * 0.3f, -r * 2.2f, by + r * 0.9f, 1.2f, 0xFFE8A0A0);
            oval(c, 0, by + r * 0.2f, r * 1.1f, r * 0.8f, tint(0xFF9A9A9A));
            oval(c, r * 0.9f, by + r * 0.3f, r * 0.5f, r * 0.4f, tint(0xFFB5B5B5));
            oval(c, r * 1.35f, by + r * 0.3f, 1, 1, 0xFFE57373);
            oval(c, r * 0.2f, by - r * 0.5f, r * 0.4f, r * 0.45f, tint(0xFFF0A8A8));
            eye(c, r * 0.8f, by, r * 0.22f);
            break;
        case 10:
            for (int i = -1; i <= 1; i++) line(c, i * r * 0.9f, by + r * 0.4f, i * r * 1.2f - 1, 0, 0.9f, 0xFF3A0F0F);
            oval(c, -r * 1.1f, by + r * 0.2f, r * 0.9f, r * 0.7f, tint(0xFFC0392B));
            oval(c, 0, by + r * 0.2f, r * 0.55f, r * 0.5f, tint(0xFF8E2A22));
            oval(c, r * 0.9f, by + r * 0.1f, r * 0.55f, r * 0.55f, tint(0xFFC0392B));
            line(c, r * 1.1f, by - r * 0.3f, r * 1.7f + lg * 0.3f, by - r * 1.0f, 0.9f, 0xFF3A0F0F);
            oval(c, r * 1.1f, by, 1, 1, 0xFFFFFFFF);
            break;
        case 11: {
            float hy = -r * 0.55f - bob * 0.5f;
            line(c, -r * 0.7f, hy, -r * 0.7f, 0, 2.6f, 0xFF3C7A2E);
            line(c, r * 0.5f, hy, r * 0.5f, 0, 2.6f, 0xFF3C7A2E);
            tri(c, -r * 1.2f, hy, -r * 2.2f, hy + 2, -r * 1.2f, hy + r * 0.4f, tint(0xFF4C9A3A));
            oval(c, 0, hy, r * 1.4f, r * 0.6f, tint(0xFF4C9A3A));
            oval(c, r * 1.2f, hy - 1, r * 0.8f, r * 0.35f, tint(0xFF5CB04A));
            oval(c, 0, hy + r * 0.3f, r * 1.2f, r * 0.25f, tint(0xFFC5E1A5));
            float jaw = atk > 0 ? 3f : 0;
            for (int i = 0; i < 3; i++) oval(c, r * (0.8f + i * 0.4f), hy + r * 0.3f + jaw * 0.3f, 0.9f, 1.2f, 0xFFFFFFFF);
            eye(c, r * 0.8f, hy - r * 0.4f, r * 0.2f);
            break;
        }
        case 12: {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r * 0.7f);
            paint.setColor(tint(0xFFB8C93A));
            path.reset();
            float ph = frame * 0.4f;
            path.moveTo(-r * 1.6f, -r * 0.4f);
            for (int i = 1; i <= 6; i++) {
                float px = -r * 1.6f + i * r * 0.5f;
                path.lineTo(px + lg * 0.1f, -r * 0.5f + (float) Math.sin(i + ph) * r * 0.5f);
            }
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            oval(c, r * 1.5f + lg * 0.3f, -r * 0.5f, r * 0.55f, r * 0.45f, tint(0xFFB8C93A));
            eye(c, r * 1.6f, -r * 0.7f, r * 0.2f);
            line(c, r * 2.0f + lg * 0.3f, -r * 0.5f, r * 2.5f + lg * 0.3f, -r * 0.5f, 0.9f, 0xFFE53935);
            break;
        }
        case 13: {
            float hy = -r * 0.9f - bob;
            line(c, -r * 0.6f, hy, -r * 0.6f, 0, 3.4f, 0xFF4E341B);
            line(c, r * 0.5f, hy, r * 0.5f, 0, 3.4f, 0xFF4E341B);
            oval(c, 0, hy, r * 1.1f, r * 0.9f, tint(0xFF6B4A2B));
            oval(c, r * 0.9f, hy - r * 0.2f, r * 0.55f, r * 0.5f, tint(0xFF7B5A3B));
            oval(c, r * 0.9f, hy - r * 0.9f, r * 0.2f, r * 0.2f, tint(0xFF4E341B));
            oval(c, r * 0.45f, hy - r * 0.9f, r * 0.2f, r * 0.2f, tint(0xFF4E341B));
            oval(c, r * 1.15f, hy - r * 0.1f, r * 0.28f, r * 0.22f, tint(0xFFD7B98E));
            oval(c, r * 1.3f, hy - r * 0.2f, 1.2f, 1, 0xFF111111);
            eye(c, r * 0.8f, hy - r * 0.45f, r * 0.14f);
            if (atk > 0) line(c, r * 1.0f, hy + r * 0.3f, r * 1.6f + lg, hy + r * 0.6f, 2f, 0xFFEEEEEE);
            break;
        }
        case 14:
            human(c, r, by, 0xFF6FA84A);
            tri(c, -r * 0.8f, by - r * 0.3f, -r * 1.7f, by - r * 0.8f, -r * 0.5f, by - r * 0.7f, tint(0xFF6FA84A));
            tri(c, r * 0.1f, by - r * 0.8f, r * 0.6f, by - r * 1.6f, r * 0.9f, by - r * 0.5f, tint(0xFF6FA84A));
            line(c, r * 0.4f, by + r * 0.4f, r + 6 + lg, by + r * 0.2f, 1.8f, 0xFFE0E0E0);
            break;
        case 15: {
            float sq = 1f + (float) Math.sin(anim * 1.5f) * 0.08f;
            oval(c, 0, -r * 0.7f * sq, r * 1.1f / sq, r * 0.75f * sq, tint(0xFFFF7BAC));
            oval(c, -r * 0.3f, -r * 1.1f, r * 0.3f, r * 0.18f, 0x88FFFFFF);
            eye(c, r * 0.2f, -r * 0.8f, r * 0.22f);
            eye(c, r * 0.65f, -r * 0.8f, r * 0.22f);
            break;
        }
        case 16:
            human(c, r, by, 0xFF7A3FA0);
            tri(c, -r * 1.1f, by - r * 0.55f, 0, by - r * 2.0f, r * 1.1f, by - r * 0.55f, tint(0xFF2A1840));
            line(c, -r * 1.3f, by - r * 0.55f, r * 1.3f, by - r * 0.55f, 2f, 0xFF2A1840);
            line(c, r * 0.8f, by + r * 0.9f, r * 0.9f + lg * 0.5f, by - r * 1.0f, 1.6f, 0xFF8D6E63);
            oval(c, r * 0.9f + lg * 0.5f, by - r * 1.1f, 2.4f, 2.4f, (frame & 4) == 0 ? 0xFFE1BEE7 : 0xFFCE93D8);
            break;
        case 17:
            human(c, r, by, 0xFF9A7A4A);
            line(c, -r * 0.2f, by + r * 0.9f, r + 6 + lg, by - r * 0.9f - lg * 0.3f, 4f, 0xFF6D4C2B);
            line(c, r * 0.3f, by + r * 0.55f, r * 0.55f, by + r * 0.95f, 1.2f, 0xFFFFFFFF);
            line(c, r * 0.1f, by + r * 0.55f, r * 0.1f, by + r * 0.85f, 1.2f, 0xFFFFFFFF);
            break;
        case 18: {
            float wf = (float) Math.sin(frame * 0.4f) * 3f;
            float hy = -r * 0.85f - bob;
            tri(c, -r * 0.2f, hy - r * 0.3f, -r * 1.4f, hy - r * 1.5f - wf, r * 0.3f, hy - r * 0.8f, tint(0xFF8E2A22));
            line(c, -r * 0.5f, hy, -r * 0.6f, 0, 3f, 0xFF7A2020);
            line(c, r * 0.4f, hy, r * 0.4f, 0, 3f, 0xFF7A2020);
            tri(c, -r * 0.9f, hy, -r * 2.0f, hy + r * 0.3f, -r * 0.9f, hy + r * 0.5f, tint(0xFFB03030));
            oval(c, 0, hy, r * 1.05f, r * 0.8f, tint(0xFFB03030));
            oval(c, r * 0.1f, hy + r * 0.3f, r * 0.8f, r * 0.4f, tint(0xFFFFCC80));
            oval(c, r * 1.0f, hy - r * 0.7f, r * 0.55f, r * 0.42f, tint(0xFFB03030));
            tri(c, r * 0.8f, hy - r * 1.0f, r * 0.7f, hy - r * 1.6f, r * 1.1f, hy - r * 1.05f, 0xFFEEEEEE);
            eye(c, r * 1.1f, hy - r * 0.85f, r * 0.2f);
            if (atk > 0) tri(c, r * 1.5f, hy - r * 0.75f, r * 2.6f, hy - r * 0.4f, r * 1.5f, hy - r * 0.5f, 0xFFFFB300);
            break;
        }
        }
        c.restore();
        flash = false;
    }

    private void drawObs(Canvas c, int type, float x, float y, float s) {
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        switch (type) {
        case 0:
            oval(c, 0, 0, 9, 3, 0x33000000);
            oval(c, 0, -5, 9, 7, 0xFF8A8A8A);
            oval(c, -2, -8, 5, 3, 0xFFB0B0B0);
            break;
        case 1:
            oval(c, 0, 0, 16, 11, 0xFF3F8FD0);
            oval(c, 0, -1, 13, 8, 0xFF5BB0EE);
            line(c, -6, -2, -1, -2, 1.2f, 0xFFBFE3FF);
            line(c, 2, 2, 8, 2, 1.2f, 0xFFBFE3FF);
            break;
        case 2:
            oval(c, 0, 0, 7, 2.5f, 0x33000000);
            line(c, 0, 0, 0, -12, 4, 0xFF6D4C2B);
            oval(c, 0, -18, 10, 9, 0xFF2E8B3A);
            oval(c, -3, -21, 6, 5, 0xFF43A84F);
            break;
        case 3:
            oval(c, 0, -2, 6, 3.5f, 0xFF444444);
            oval(c, 0, -2.5f, 2, 1.5f, (frame & 8) == 0 ? 0xFFE53935 : 0xFF7A1F1F);
            break;
        case 4:
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f);
            paint.setColor(0xFFFFD83A);
            rect.set(-5, -9, 5, 1);
            c.drawArc(rect, 20, 140, false, paint);
            paint.setStyle(Paint.Style.FILL);
            break;
        case 5:
            oval(c, 0, 0, 7, 2.5f, 0x33000000);
            rect.set(-6, -13, 6, -1);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFD32F2F);
            c.drawRoundRect(rect, 2, 2, paint);
            line(c, -6, -9, 6, -9, 1.2f, 0xFF7A1F1F);
            line(c, -6, -4, 6, -4, 1.2f, 0xFF7A1F1F);
            oval(c, 0, -6.5f, 2.2f, 2.2f, 0xFFFFD83A);
            break;
        }
        c.restore();
    }

    // ------------------------------------------------------------------ drawing

    private void button(Canvas c, RectF r, String label, int col, boolean on) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(on ? 0xFFFFD54F : col);
        c.drawRoundRect(r, 5, 5, paint);
        paint.setColor(on ? 0xFF3E2A00 : 0xFFFFFFFF);
        paint.setTextSize(11);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(label, r.centerX(), r.centerY() + 4, paint);
    }

    private void text(Canvas c, String s, float x, float y, float size, int col) {
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF000000);
        c.drawText(s, x + 1, y + 1, paint);
        paint.setColor(col);
        c.drawText(s, x, y, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF8BCB6A);
        c.save();
        c.scale(scale, scale);
        paint.setStyle(Paint.Style.FILL);
        if (teamMode) {
            paint.setColor(0x22E53935);
            c.drawRect(0, TOP, vw / 2, H - TRAY, paint);
            paint.setColor(0x221E88E5);
            c.drawRect(vw / 2, TOP, vw, H - TRAY, paint);
        }
        for (int i = 0; i < gx.length; i++) {
            float x = gx[i] * vw, y = TOP + 6 + gy[i] * (H - TRAY - TOP - 12);
            line(c, x - 2, y, x, y - 3, 1, 0xFF6FB257);
            line(c, x, y - 3, x + 2, y, 1, 0xFF6FB257);
        }
        if (teamMode) {
            paint.setColor(0x88FFFFFF);
            for (float y = TOP; y < H - TRAY; y += 10) c.drawRect(vw / 2 - 0.5f, y, vw / 2 + 0.5f, y + 5, paint);
        }
        // flat terrain first
        int on = obs.size();
        for (int i = 0; i < on; i++) {
            Obs o = obs.get(i);
            if (o.type == 1) drawObs(c, 1, o.x, o.y, 1);
        }
        for (int i = 0; i < on; i++) {
            Obs o = obs.get(i);
            if (o.type != 1 && o.type != 2) drawObs(c, o.type, o.x, o.y, 1);
        }
        // units and trees, sorted by y
        int oi = 0;
        for (int i = 0; i < units.size(); i++) {
            Unit u = units.get(i);
            while (true) {
                while (oi < on && obs.get(oi).type != 2) oi++;
                if (oi < on && obs.get(oi).y <= u.y) { drawObs(c, 2, obs.get(oi).x, obs.get(oi).y, 1); oi++; }
                else break;
            }
            if (teamMode) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f);
                paint.setColor(u.team == 0 ? RED : BLUE);
                rect.set(u.x - u.r - 1, u.y - u.r * 0.4f - 1, u.x + u.r + 1, u.y + u.r * 0.4f + 1);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float anim = u.moving ? frame * 0.5f + u.id : 0;
            drawSprite(c, u.type, u.x, u.y, u.face, anim, u.atk / 8f, u.hurt > 0, 1f);
            if (u.hp < u.maxhp) {
                float w = Math.max(10, u.r * 2);
                float bx = u.x - w / 2, by = u.y - u.r * 2.4f - 3;
                paint.setColor(0xFF000000);
                c.drawRect(bx - 1, by - 1, bx + w + 1, by + 3, paint);
                float f = Math.max(0, u.hp) / (float) u.maxhp;
                paint.setColor(f > 0.5f ? 0xFF66BB6A : f > 0.25f ? 0xFFFFCA28 : 0xFFE53935);
                c.drawRect(bx, by, bx + w * f, by + 2, paint);
            }
            if (u.stun > 0) {
                float a = frame * 0.3f;
                oval(c, u.x + (float) Math.cos(a) * 5, u.y - u.r * 2 - 4 + (float) Math.sin(a) * 1.5f, 1.6f, 1.6f, 0xFFFFEB3B);
                oval(c, u.x - (float) Math.cos(a) * 5, u.y - u.r * 2 - 4 - (float) Math.sin(a) * 1.5f, 1.6f, 1.6f, 0xFFFFEB3B);
            }
        }
        while (oi < on) {
            if (obs.get(oi).type == 2) drawObs(c, 2, obs.get(oi).x, obs.get(oi).y, 1);
            oi++;
        }
        // projectiles
        for (int i = 0; i < projs.size(); i++) {
            Proj p = projs.get(i);
            if (p.kind == BULLET) {
                line(c, p.x, p.y, p.x - p.vx * 0.8f, p.y - p.vy * 0.8f, 1.6f, 0xFFFFF176);
            } else if (p.kind == ARROW) {
                line(c, p.x, p.y, p.x - p.vx * 2.4f, p.y - p.vy * 2.4f, 1.2f, 0xFF6D4C2B);
                oval(c, p.x, p.y, 1.6f, 1.6f, 0xFFE0E0E0);
            } else if (p.kind == MAGIC) {
                oval(c, p.x, p.y, 3.6f, 3.6f, 0xFFCE93D8);
                oval(c, p.x, p.y, 1.8f, 1.8f, 0xFFFFFFFF);
            } else {
                oval(c, p.x, p.y, 4.2f, 4.2f, 0xFFFF7043);
                oval(c, p.x, p.y, 2.2f, 2.2f, 0xFFFFEB3B);
            }
        }
        // particles
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            float k = p.life / (float) p.max;
            if (p.ring) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2);
                paint.setColor((p.col & 0x00FFFFFF) | ((int) (200 * k) << 24));
                float rr = p.size * (1.1f - k);
                rect.set(p.x - rr, p.y - rr * 0.7f, p.x + rr, p.y + rr * 0.7f);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
            } else {
                oval(c, p.x, p.y, p.size * k + 0.5f, p.size * k + 0.5f, (p.col & 0x00FFFFFF) | ((int) (255 * k) << 24));
            }
        }
        drawHud(c);
        c.restore();
    }

    private void drawHud(Canvas c) {
        // top bar
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF37474F);
        c.drawRect(0, 0, vw, TOP, paint);
        button(c, bStart, running ? "REINICIAR" : "INICIAR", running ? 0xFF8E24AA : 0xFF43A047, false);
        button(c, bMode, teamMode ? "Times" : "Todos", 0xFF546E7A, false);
        button(c, bErase, "Borr", 0xFF546E7A, eraser);
        button(c, bClear, "Limp", 0xFFC62828, false);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(11);
        paint.setColor(0xFFFFFFFF);
        c.drawText(eraser ? "Borracha" : NAME[sel], 130, 17, paint);

        // counts
        int red = 0, blue = 0;
        for (int i = 0; i < units.size(); i++) { if (units.get(i).team == 0) red++; else if (units.get(i).team == 1) blue++; }
        if (teamMode) {
            paint.setColor(RED);
            c.drawCircle(vw / 2 - 40, TOP + 9, 4, paint);
            paint.setColor(BLUE);
            c.drawCircle(vw / 2 + 24, TOP + 9, 4, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(11);
            paint.setColor(0xFF000000);
            c.drawText("" + red, vw / 2 - 33, TOP + 13, paint);
            c.drawText("" + blue, vw / 2 + 31, TOP + 13, paint);
        }

        // tray
        paint.setColor(0xFF37474F);
        c.drawRect(0, H - TRAY, vw, H, paint);
        button(c, bTab, CAT[cat], 0xFF546E7A, false);
        for (int i = 0; i < CAT_COUNT[cat]; i++) {
            float x = tabW + i * slotW;
            int id = CAT_START[cat] + i;
            if (!eraser && id == sel) {
                paint.setColor(0xFFFFD54F);
                rect.set(x + 1, H - TRAY + 2, x + slotW - 1, H - 2);
                c.drawRoundRect(rect, 5, 5, paint);
                paint.setColor(0xFF5A6D77);
                rect.set(x + 3, H - TRAY + 4, x + slotW - 3, H - 4);
                c.drawRoundRect(rect, 4, 4, paint);
            } else {
                paint.setColor(0xFF4A5C66);
                rect.set(x + 2, H - TRAY + 3, x + slotW - 2, H - 3);
                c.drawRoundRect(rect, 4, 4, paint);
            }
            float cx = x + slotW / 2, cy = H - 6;
            if (id < 19) {
                float s = Math.min(2.2f, 12f / ST[id][5]);
                drawSprite(c, id, cx, cy, 1, 0, 0, false, s);
            } else {
                drawObs(c, id - 19, cx, cy, id == 20 ? 0.75f : 1f);
            }
        }

        if (msgT > 0) text(c, msg, vw / 2, H / 2, 14, 0xFFFFFFFF);
        if (ended) {
            int col = winTeam < 0 ? 0xFFFFFFFF : teamMode ? (winTeam == 0 ? 0xFFFF8A80 : 0xFF82B1FF) : 0xFFFFE082;
            text(c, winText, vw / 2, H / 2 - 4, 22, col);
            text(c, "Aperte REINICIAR para jogar de novo", vw / 2, H / 2 + 14, 11, 0xFFFFFFFF);
        } else if (!running && units.isEmpty() && obs.isEmpty() && msgT == 0) {
            text(c, "Toque no campo para colocar tropas", vw / 2, H / 2 - 6, 12, 0xFFFFFFFF);
            text(c, "Depois aperte INICIAR!", vw / 2, H / 2 + 10, 12, 0xFFFFFFFF);
        }
    }
}
