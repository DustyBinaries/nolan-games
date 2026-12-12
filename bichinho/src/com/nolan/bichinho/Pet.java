package com.nolan.bichinho;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Draws the pet (egg, baby, grown) from flat shapes, with swappable eyes, mouth, arms and accessories. */
public class Pet {
    public static final int EYES_OPEN = 0, EYES_THINK = 1, EYES_HAPPY = 2, EYES_SLEEP = 3;
    public static final int MOUTH_SMILE = 0, MOUTH_OPEN = 1, MOUTH_HAPPY = 2, MOUTH_SLEEP = 3, MOUTH_THINK = 4, MOUTH_CHEW = 5;
    public static final int INK = 0xFF2E2A5C;

    /** Body colors: main, dark (tail, feet), mid (arms). */
    public static final int[][] COLORS = {
        {0xFF9B7BE8, 0xFF7E5CD0, 0xFF8B6BE0}, {0xFF5BA8F0, 0xFF3F86CC, 0xFF4E97E0},
        {0xFF6CC24A, 0xFF4FA03A, 0xFF5DB23F}, {0xFFFF9A3C, 0xFFE07A1F, 0xFFF08A2D},
        {0xFFFF8FAB, 0xFFE06C8C, 0xFFF07C9C}};
    public static final String[] COLOR_NAMES = {"Roxo", "Azul", "Verde", "Laranja", "Rosa"};
    public static final String[] HAT_NAMES = {"Sem chapéu", "Chapéu de mago", "Coroa", "Laço"};
    public static final String[] GLASS_NAMES = {"Sem óculos", "Óculos redondos", "Óculos escuros"};

    private final Paint f = new Paint();
    private final Paint s = new Paint();
    private final RectF r = new RectF();
    private final Path path = new Path();

    public Pet() {
        f.setAntiAlias(true);
        f.setStyle(Paint.Style.FILL);
        s.setAntiAlias(true);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeJoin(Paint.Join.ROUND);
        s.setStrokeCap(Paint.Cap.ROUND);
        s.setColor(INK);
        s.setStrokeWidth(2.5f);
    }

    /** Distance from the pet's center to the bottom of its feet, in unscaled units. */
    public static float bottom(int stage) { return stage == 2 ? 59 : stage == 1 ? 47 : 46; }

    /** Scale used on the home screen (1 = full grown size). */
    public static float homeScale(int stage) { return stage == 2 ? 1f : stage == 1 ? 1.3f : 1.2f; }

    /**
     * Draws the pet with its feet at (x, ground). rot tilts it (degrees) around its center.
     * cracked only matters for the egg.
     */
    public void draw(Canvas c, int stage, int eyes, int mouth, boolean armsUp, boolean cracked, int col, int hat, int gl,
                     float x, float ground, float sc, float rot) {
        float cy = ground - bottom(stage) * sc;
        c.save();
        c.translate(x, cy);
        if (rot != 0) c.rotate(rot);
        c.scale(sc, sc);
        int[] k = COLORS[col];
        if (stage == 0) egg(c, cracked, k[0]);
        else if (stage == 1) baby(c, eyes, mouth, armsUp, k, hat, gl);
        else adult(c, eyes, mouth, armsUp, k, hat, gl);
        c.restore();
    }

    // ---- primitives (local coordinates) ----

    private void oval(Canvas c, float cx, float cy, float rx, float ry, int fill, boolean stroke) {
        r.set(cx - rx, cy - ry, cx + rx, cy + ry);
        f.setColor(fill);
        c.drawOval(r, f);
        if (stroke) c.drawOval(r, s);
    }

    private void rotOval(Canvas c, float cx, float cy, float rx, float ry, float deg, int fill, boolean stroke) {
        c.save();
        c.rotate(deg, cx, cy);
        oval(c, cx, cy, rx, ry, fill, stroke);
        c.restore();
    }

    private void poly(Canvas c, int fill, boolean stroke, float... p) {
        path.reset();
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        path.close();
        f.setColor(fill);
        c.drawPath(path, f);
        if (stroke) c.drawPath(path, s);
    }

    private void curve(Canvas c, float x0, float y0, float cx, float cy, float x1, float y1, float w) {
        path.reset();
        path.moveTo(x0, y0);
        path.quadTo(cx, cy, x1, y1);
        s.setStrokeWidth(w);
        c.drawPath(path, s);
        s.setStrokeWidth(2.5f);
    }

    // ---- bodies ----

    private void egg(Canvas c, boolean cracked, int main) {
        oval(c, 0, 0, 36, 46, 0xFFF1ECFF, true);
        if (!cracked) {
            oval(c, -14, -20, 6, 6, main, false);
            oval(c, 14, -8, 5, 5, main, false);
            oval(c, -8, 18, 7, 7, main, false);
            oval(c, 16, 22, 4, 4, main, false);
            return;
        }
        oval(c, -14, -22, 6, 6, main, false);
        oval(c, 16, -20, 4, 4, main, false);
        oval(c, 18, 26, 4, 4, main, false);
        poly(c, main, false, -35, -4, -18, -14, -10, -2, 2, -16, 14, -4, 35, -12, 35, 14, -35, 14);
        s.setStrokeWidth(2);
        oval(c, -14, 4, 7, 7, 0xFFFFFFFF, true);
        oval(c, 14, 4, 7, 7, 0xFFFFFFFF, true);
        s.setStrokeWidth(2.5f);
        oval(c, -13, 5, 3, 3, INK, false);
        oval(c, 15, 5, 3, 3, INK, false);
        s.setStrokeWidth(3);
        path.reset();
        path.moveTo(-35, -4);
        path.lineTo(-18, -14);
        path.lineTo(-10, -2);
        path.lineTo(2, -16);
        path.lineTo(14, -4);
        path.lineTo(35, -12);
        c.drawPath(path, s);
        r.set(-36, -46, 36, 46);
        c.drawOval(r, s);
        s.setStrokeWidth(2.5f);
    }

    private void baby(Canvas c, int eyes, int mouth, boolean up, int[] k, int hat, int gl) {
        oval(c, -16, 40, 11, 7, k[1], true);
        oval(c, 16, 40, 11, 7, k[1], true);
        if (up) {
            rotOval(c, -42, 2, 6, 10, -35, k[2], true);
            rotOval(c, 42, 2, 6, 10, 35, k[2], true);
        } else {
            oval(c, -38, 18, 6, 8, k[2], true);
            oval(c, 38, 18, 6, 8, k[2], true);
        }
        oval(c, 0, 8, 38, 34, k[0], true);
        oval(c, 0, 22, 21, 16, 0xFFFFE9A8, false);
        oval(c, -16, -24, 5, 5, 0xFFFFD23F, true);
        oval(c, 16, -24, 5, 5, 0xFFFFD23F, true);
        oval(c, -27, 10, 6, 4.5f, 0xFFFFB3C7, false);
        oval(c, 27, 10, 6, 4.5f, 0xFFFFB3C7, false);
        eyes(c, eyes, 14, -2, 12, 7);
        c.save();
        c.translate(0, 15);
        c.scale(0.75f, 0.75f);
        c.translate(0, -15);
        mouth(c, mouth);
        c.restore();
        glasses(c, gl, 14, -2, 13.5f);
        c.save();
        c.translate(0, 6);
        c.scale(0.9f, 0.9f);
        hat(c, hat);
        c.restore();
    }

    private void adult(Canvas c, int eyes, int mouth, boolean up, int[] k, int hat, int gl) {
        poly(c, k[1], true, 38, 28, 58, 38, 74, 30, 76, 10, 62, 20, 44, 12);
        rotOval(c, -40, -6, 13, 22, -25, 0xFFFFE08A, true);
        rotOval(c, 40, -6, 13, 22, 25, 0xFFFFE08A, true);
        oval(c, 0, 10, 46, 42, k[0], true);
        oval(c, 0, 26, 28, 24, 0xFFFFE9A8, false);
        s.setColor(0xFFE8C766);
        curve(c, -14, 22, 0, 28, 14, 22, 2);
        curve(c, -14, 34, 0, 40, 14, 34, 2);
        s.setColor(INK);
        oval(c, -22, 50, 15, 9, k[1], true);
        oval(c, 22, 50, 15, 9, k[1], true);
        poly(c, 0xFFFFD23F, true, -26, -24, -18, -42, -10, -28);
        poly(c, 0xFFFFD23F, true, 10, -28, 18, -42, 26, -24);
        oval(c, -31, 10, 7, 5, 0xFFFFB3C7, false);
        oval(c, 31, 10, 7, 5, 0xFFFFB3C7, false);
        if (up) {
            rotOval(c, -52, 4, 8, 13, -35, k[2], true);
            rotOval(c, 52, 4, 8, 13, 35, k[2], true);
        } else {
            oval(c, -46, 26, 8, 10, k[2], true);
            oval(c, 46, 26, 8, 10, k[2], true);
        }
        eyes(c, eyes, 17, -4, 11, 5.5f);
        mouth(c, mouth);
        glasses(c, gl, 17, -4, 13);
        hat(c, hat);
    }

    // ---- face ----

    private void eyes(Canvas c, int kind, float ex, float ey, float big, float pupil) {
        if (kind == EYES_HAPPY || kind == EYES_SLEEP) {
            s.setStrokeWidth(3.5f);
            float d = kind == EYES_HAPPY ? -10 : 7;
            float e = kind == EYES_HAPPY ? 3 : -2;
            for (int i = -1; i <= 1; i += 2) {
                path.reset();
                path.moveTo(i * ex - 10, ey + e);
                path.quadTo(i * ex, ey + d, i * ex + 10, ey + e);
                c.drawPath(path, s);
            }
            s.setStrokeWidth(2.5f);
            return;
        }
        float px = kind == EYES_THINK ? 4 : 2, py = kind == EYES_THINK ? -5 : 1;
        for (int i = -1; i <= 1; i += 2) {
            oval(c, i * ex, ey, big, big, 0xFFFFFFFF, true);
            oval(c, i * ex + px, ey + py, pupil, pupil, INK, false);
            oval(c, i * ex + px + 2, ey + py - 3, pupil * 0.36f, pupil * 0.36f, 0xFFFFFFFF, false);
        }
    }

    private void mouth(Canvas c, int kind) {
        switch (kind) {
            case MOUTH_OPEN:
                oval(c, 0, 18, 8, 10, 0xFF7A2E4E, true);
                oval(c, 0, 24, 5, 3.5f, 0xFFFF8FAB, false);
                break;
            case MOUTH_HAPPY:
                poly(c, 0xFF7A2E4E, false, -13, 12, -6, 22, 0, 26, 6, 22, 13, 12);
                path.reset();
                path.moveTo(-13, 12);
                path.quadTo(0, 34, 13, 12);
                path.close();
                f.setColor(0xFF7A2E4E);
                c.drawPath(path, f);
                c.drawPath(path, s);
                oval(c, 0, 21, 5, 3, 0xFFFF8FAB, false);
                break;
            case MOUTH_SLEEP:
                curve(c, -6, 18, 0, 23, 6, 18, 3);
                break;
            case MOUTH_THINK:
                curve(c, -8, 19, 2, 24, 10, 16, 3);
                break;
            case MOUTH_CHEW:
                curve(c, -11, 13, 0, 24, 11, 13, 3);
                break;
            default:
                curve(c, -13, 15, 0, 28, 13, 15, 3);
        }
    }

    // ---- accessories ----

    /** Glasses over eyes at (+-ex, ey). id: 1 round, 2 dark. */
    public void glasses(Canvas c, int id, float ex, float ey, float lr) {
        if (id == 0) return;
        for (int i = -1; i <= 1; i += 2) {
            if (id == 2) {
                oval(c, i * ex, ey, lr, lr * 0.85f, INK, true);
                oval(c, i * ex - 4, ey - 4, 3.5f, 2.5f, 0xFF6D689E, false);
            } else {
                r.set(i * ex - lr, ey - lr, i * ex + lr, ey + lr);
                s.setStrokeWidth(3);
                s.setColor(0xFFFFD23F);
                c.drawOval(r, s);
                s.setColor(INK);
                s.setStrokeWidth(2.5f);
            }
        }
        s.setStrokeWidth(3);
        c.drawLine(-ex + lr, ey, ex - lr, ey, s);
        s.setStrokeWidth(2.5f);
    }

    /** Hat with its brim at y = -28. id: 1 wizard, 2 crown, 3 bow. */
    public void hat(Canvas c, int id) {
        if (id == 1) {
            poly(c, 0xFF3B3A8F, true, -20, -28, 20, -28, 4, -74);
            oval(c, 0, -28, 28, 8, 0xFF4B49B0, true);
            oval(c, -2, -50, 2.5f, 2.5f, 0xFFFFD23F, false);
            oval(c, 6, -38, 2, 2, 0xFFFFD23F, false);
        } else if (id == 2) {
            poly(c, 0xFFFFD23F, true, -20, -26, 20, -26, 23, -52, 10, -40, 0, -56, -10, -40, -23, -52);
            oval(c, -23, -52, 3, 3, 0xFFE8403A, true);
            oval(c, 0, -56, 3, 3, 0xFFE8403A, true);
            oval(c, 23, -52, 3, 3, 0xFFE8403A, true);
        } else if (id == 3) {
            poly(c, 0xFFFF8FAB, true, 24, -34, 6, -46, 6, -24);
            poly(c, 0xFFFF8FAB, true, 24, -34, 42, -46, 42, -24);
            oval(c, 24, -34, 5, 5, 0xFFD6336C, true);
        }
    }
}
