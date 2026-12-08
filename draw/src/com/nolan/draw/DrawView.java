package com.nolan.draw;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;

/**
 * Drawing and coloring book. Two layers: "paint" (what the child draws, opaque, white background) and "lines"
 * (the coloring-page outline, transparent, always drawn on top so paint stays inside the lines).
 * The bottom of the screen is a toolbar: two rows of colors and one row of tools.
 */
public class DrawView extends View {
    private static final int PENCIL = 0, RAINBOW = 1, ERASER = 2, FILL = 3, STAMP = 4;
    private static final int[] COLORS = {
        0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF9CCC65, 0xFF2E7D32, 0xFF00ACC1, 0xFF4FC3F7, 0xFF1E3FD8,
        0xFF8E24AA, 0xFFEC407A, 0xFFF8BBD0, 0xFF6D4C41, 0xFFFFCC99, 0xFF9E9E9E, 0xFF212121, 0xFFFFFFFF,
    };
    private static final float[] SIZES = {3, 8, 16}; // in 240-wide screen units
    private static final int PAGES = 7;              // 0 = blank
    private static final int WALL_ALPHA = 32;
    private static final int MAX_UNDO = 6;
    private static final String PAINT_FILE = "paint.png";

    private static class Snap {
        Bitmap bmp;
        int page;
    }

    private final ArrayList<Snap> undo = new ArrayList<Snap>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint clearFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final SharedPreferences prefs;

    private Bitmap paintBmp, lineBmp;
    private Canvas pc, lc;
    private int w, h, cell, ch;
    private float unit = 1;

    private int tool = PENCIL, color = COLORS[0], sizeIdx = 1, page, stampShape;
    private boolean drawing, clearArmed;
    private float lastX, lastY, hue;

    public DrawView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("draw", Context.MODE_PRIVATE);
        page = prefs.getInt("page", 0);
        clearFill.setStyle(Paint.Style.FILL);
        clearFill.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setColor(0xFF000000);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setFocusableInTouchMode(true);
        requestFocus();
    }

    // ------------------------------------------------------------------ setup / persistence

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw;
        h = nh;
        cell = w / 8;
        ch = h - 3 * cell;
        unit = w / 240f;
        paintBmp = Bitmap.createBitmap(w, ch, Bitmap.Config.ARGB_8888);
        lineBmp = Bitmap.createBitmap(w, ch, Bitmap.Config.ARGB_8888);
        pc = new Canvas(paintBmp);
        lc = new Canvas(lineBmp);
        pc.drawColor(0xFFFFFFFF);
        try {
            FileInputStream in = getContext().openFileInput(PAINT_FILE);
            Bitmap old = BitmapFactory.decodeStream(in);
            in.close();
            if (old != null) {
                rect.set(0, 0, w, ch);
                pc.drawBitmap(old, null, rect, null);
                old.recycle();
            }
        } catch (Exception e) {
            // first run
        }
        drawLines();
    }

    /** Called from the activity's onPause. */
    public void save() {
        if (paintBmp == null) return;
        prefs.edit().putInt("page", page).commit();
        try {
            FileOutputStream out = getContext().openFileOutput(PAINT_FILE, Context.MODE_PRIVATE);
            paintBmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
        } catch (Exception e) {
            // not fatal
        }
    }

    private void saveToGallery() {
        String msg;
        try {
            Bitmap out = paintBmp.copy(Bitmap.Config.ARGB_8888, true);
            new Canvas(out).drawBitmap(lineBmp, 0, 0, null);
            String url = MediaStore.Images.Media.insertImage(getContext().getContentResolver(), out,
                "Drawing " + System.currentTimeMillis(), "Drawing by Nolan");
            out.recycle();
            msg = url != null ? "Saved to Gallery!" : "Could not save";
        } catch (Exception e) {
            msg = "Could not save";
        }
        Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ undo

    private void pushUndo() {
        Snap s;
        if (undo.size() >= MAX_UNDO) {
            s = undo.remove(0);
            s.bmp.recycle();
        } else {
            s = new Snap();
        }
        s.bmp = paintBmp.copy(Bitmap.Config.ARGB_8888, false);
        s.page = page;
        undo.add(s);
    }

    private void doUndo() {
        if (undo.isEmpty()) return;
        Snap s = undo.remove(undo.size() - 1);
        pc.drawBitmap(s.bmp, 0, 0, null);
        s.bmp.recycle();
        page = s.page;
        drawLines();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                if (y >= ch) {
                    drawing = false;
                    toolbarTap(x, y);
                } else {
                    drawing = true;
                    lastX = x;
                    lastY = y;
                    if (tool == PENCIL || tool == RAINBOW || tool == ERASER) {
                        pushUndo();
                        hue = 0;
                        brushColor();
                        pc.drawCircle(x, y, brushWidth() / 2, paint);
                    }
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (drawing && (tool == PENCIL || tool == RAINBOW || tool == ERASER)) {
                    int n = e.getHistorySize();
                    for (int i = 0; i < n; i++) stroke(e.getHistoricalX(i), e.getHistoricalY(i));
                    stroke(x, y);
                } else if (drawing) {
                    lastX = x;
                    lastY = y;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (drawing) {
                    if (tool == FILL) {
                        pushUndo();
                        floodFill((int) lastX, (int) Math.min(lastY, ch - 1), color);
                    } else if (tool == STAMP) {
                        pushUndo();
                        drawStamp(pc, stampShape, lastX, lastY, stampRadius(), color, paint);
                    }
                }
                drawing = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                drawing = false;
                break;
        }
        invalidate();
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            sizeIdx = Math.min(SIZES.length - 1, sizeIdx + 1);
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            sizeIdx = Math.max(0, sizeIdx - 1);
        } else if (keyCode == KeyEvent.KEYCODE_MENU) {
            saveToGallery();
        } else {
            return super.onKeyDown(keyCode, event);
        }
        invalidate();
        return true;
    }

    private void toolbarTap(float x, float y) {
        int col = Math.max(0, Math.min(7, (int) (x / cell)));
        int row = Math.max(0, Math.min(2, (int) ((y - ch) / cell)));
        if (row < 2) {
            color = COLORS[row * 8 + col];
            if (tool == ERASER) tool = PENCIL;
            return;
        }
        if (col < 5) {
            if (tool == col) {
                if (col == STAMP) stampShape = (stampShape + 1) % 3;
                else sizeIdx = (sizeIdx + 1) % SIZES.length;
            } else {
                tool = col;
            }
        } else if (col == 5) {
            doUndo();
        } else if (col == 6) {
            pushUndo();
            pc.drawColor(0xFFFFFFFF);
            page = (page + 1) % PAGES;
            drawLines();
        } else {
            if (clearArmed) {
                clearArmed = false;
                pushUndo();
                pc.drawColor(0xFFFFFFFF);
            } else {
                clearArmed = true;
                postDelayed(new Runnable() {
                    public void run() {
                        clearArmed = false;
                        invalidate();
                    }
                }, 2500);
            }
        }
    }

    // ------------------------------------------------------------------ painting

    private float brushWidth() {
        float s = SIZES[sizeIdx] * unit;
        return tool == ERASER ? s * 2.5f : s;
    }

    private float stampRadius() {
        return (10 + sizeIdx * 9) * unit;
    }

    private void brushColor() {
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        if (tool == ERASER) {
            paint.setColor(0xFFFFFFFF);
        } else if (tool == RAINBOW) {
            paint.setColor(Color.HSVToColor(new float[] {hue % 360, 0.9f, 1f}));
        } else {
            paint.setColor(color);
        }
        paint.setStrokeWidth(brushWidth());
    }

    private void stroke(float x, float y) {
        float dx = x - lastX, dy = y - lastY;
        hue += (float) Math.sqrt(dx * dx + dy * dy) * 2.5f;
        brushColor();
        pc.drawLine(lastX, lastY, x, y, paint);
        lastX = x;
        lastY = y;
    }

    /** Draws a stamp (0 star, 1 heart, 2 smiley) centered at x,y. */
    private void drawStamp(Canvas c, int shape, float x, float y, float r, int col, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        Path s = new Path();
        if (shape == 0) {
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = (i % 2 == 0) ? r * 1.15f : r * 0.48f;
                float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
                if (i == 0) s.moveTo(px, py);
                else s.lineTo(px, py);
            }
            s.close();
            c.drawPath(s, p);
        } else if (shape == 1) {
            s.moveTo(x, y + r * 0.95f);
            s.cubicTo(x - r * 1.5f, y - r * 0.1f, x - r * 0.75f, y - r * 1.15f, x, y - r * 0.4f);
            s.cubicTo(x + r * 0.75f, y - r * 1.15f, x + r * 1.5f, y - r * 0.1f, x, y + r * 0.95f);
            c.drawPath(s, p);
        } else {
            c.drawCircle(x, y, r, p);
            int lum = (Color.red(col) * 3 + Color.green(col) * 6 + Color.blue(col)) / 10;
            p.setColor(lum < 110 ? 0xFFFFFFFF : 0xFF212121);
            c.drawCircle(x - r * 0.35f, y - r * 0.25f, r * 0.13f, p);
            c.drawCircle(x + r * 0.35f, y - r * 0.25f, r * 0.13f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, r * 0.12f));
            rect.set(x - r * 0.55f, y - r * 0.5f, x + r * 0.55f, y + r * 0.55f);
            c.drawArc(rect, 25, 130, false, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    private void floodFill(int sx, int sy, int fill) {
        if (sx < 0 || sx >= w || sy < 0) return;
        int[] px = new int[w * ch];
        int[] lp = new int[w * ch];
        paintBmp.getPixels(px, 0, w, 0, 0, w, ch);
        lineBmp.getPixels(lp, 0, w, 0, 0, w, ch);
        if ((lp[sy * w + sx] >>> 24) >= WALL_ALPHA) return; // tapped on an outline
        int seed = px[sy * w + sx];
        if ((seed & 0xFFFFFF) == (fill & 0xFFFFFF)) return;
        boolean[] seen = new boolean[w * ch];
        int[] stack = new int[4096];
        int sp = 0;
        stack[sp++] = sx;
        stack[sp++] = sy;
        while (sp > 0) {
            int y = stack[--sp], x = stack[--sp];
            if (!fillOk(px, lp, seen, y * w + x, seed)) continue;
            int l = x, r = x;
            while (l > 0 && fillOk(px, lp, seen, y * w + l - 1, seed)) l--;
            while (r < w - 1 && fillOk(px, lp, seen, y * w + r + 1, seed)) r++;
            for (int k = l; k <= r; k++) {
                seen[y * w + k] = true;
                px[y * w + k] = fill;
            }
            for (int dy = -1; dy <= 1; dy += 2) {
                int ny = y + dy;
                if (ny < 0 || ny >= ch) continue;
                boolean in = false;
                for (int k = l; k <= r; k++) {
                    boolean ok = fillOk(px, lp, seen, ny * w + k, seed);
                    if (ok && !in) {
                        if (sp + 2 > stack.length) {
                            int[] bigger = new int[stack.length * 2];
                            System.arraycopy(stack, 0, bigger, 0, sp);
                            stack = bigger;
                        }
                        stack[sp++] = k;
                        stack[sp++] = ny;
                    }
                    in = ok;
                }
            }
        }
        paintBmp.setPixels(px, 0, w, 0, 0, w, ch);
    }

    private static boolean fillOk(int[] px, int[] lp, boolean[] seen, int i, int seed) {
        if (seen[i] || (lp[i] >>> 24) >= WALL_ALPHA) return false;
        int c = px[i];
        int d = Math.abs(((c >> 16) & 255) - ((seed >> 16) & 255)) + Math.abs(((c >> 8) & 255) - ((seed >> 8) & 255))
            + Math.abs((c & 255) - (seed & 255));
        return d <= 96; // tolerance swallows the soft edges of anti-aliased strokes
    }

    // ------------------------------------------------------------------ coloring pages (240x240 design space)

    private void drawLines() {
        lineBmp.eraseColor(0);
        if (page == 0) return;
        float s = Math.min(w, ch) / 240f;
        lc.save();
        lc.translate((w - 240 * s) / 2, (ch - 240 * s) / 2);
        lc.scale(s, s);
        linePaint.setStrokeWidth(Math.max(3.2f, 3.4f * unit) / s);
        switch (page) {
            case 1: house(); break;
            case 2: flower(); break;
            case 3: fish(); break;
            case 4: cat(); break;
            case 5: car(); break;
            default: butterfly(); break;
        }
        lc.restore();
    }

    /** Fills the path with "nothing" (hiding lines drawn earlier) and outlines it. */
    private void put(Path p) {
        lc.drawPath(p, clearFill);
        lc.drawPath(p, linePaint);
    }

    private void circ(float x, float y, float r) {
        path.reset();
        path.addCircle(x, y, r, Path.Direction.CW);
        put(path);
    }

    private void oval(float l, float t, float r, float b) {
        path.reset();
        rect.set(l, t, r, b);
        path.addOval(rect, Path.Direction.CW);
        put(path);
    }

    private void ovalRot(float cx, float cy, float rx, float ry, float deg) {
        lc.save();
        lc.rotate(deg, cx, cy);
        oval(cx - rx, cy - ry, cx + rx, cy + ry);
        lc.restore();
    }

    private void box(float l, float t, float r, float b) {
        path.reset();
        path.addRect(l, t, r, b, Path.Direction.CW);
        put(path);
    }

    private void rbox(float l, float t, float r, float b, float rad) {
        path.reset();
        rect.set(l, t, r, b);
        path.addRoundRect(rect, rad, rad, Path.Direction.CW);
        put(path);
    }

    private void poly(float... p) {
        path.reset();
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        path.close();
        put(path);
    }

    /** Open polyline: just the line, no fill. */
    private void line(float... p) {
        path.reset();
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        lc.drawPath(path, linePaint);
    }

    private void curve(float x0, float y0, float cx, float cy, float x1, float y1) {
        path.reset();
        path.moveTo(x0, y0);
        path.quadTo(cx, cy, x1, y1);
        lc.drawPath(path, linePaint);
    }

    private void sun(float x, float y, float r) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            line(x + (float) Math.cos(a) * (r + 6), y + (float) Math.sin(a) * (r + 6),
                x + (float) Math.cos(a) * (r + 16), y + (float) Math.sin(a) * (r + 16));
        }
        circ(x, y, r);
    }

    private void house() {
        sun(40, 40, 18);
        line(-300, 215, 540, 215);
        box(55, 112, 185, 215);
        box(155, 55, 177, 105);
        poly(35, 115, 120, 50, 205, 115);
        box(70, 135, 102, 167);
        line(86, 135, 86, 167);
        line(70, 151, 102, 151);
        box(138, 135, 170, 167);
        line(154, 135, 154, 167);
        line(138, 151, 170, 151);
        box(106, 150, 134, 215);
        circ(127, 184, 3);
    }

    private void flower() {
        line(-300, 212, 540, 212);
        box(115, 120, 125, 212);
        ovalRot(145, 165, 24, 10, -30);
        ovalRot(95, 180, 24, 10, 30);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            circ(120 + (float) Math.cos(a) * 40, 85 + (float) Math.sin(a) * 40, 22);
        }
        circ(120, 85, 22);
        circ(112, 80, 3);
        circ(128, 80, 3);
        curve(110, 92, 120, 102, 130, 92);
        sun(205, 30, 12);
    }

    private void fish() {
        poly(180, 120, 228, 78, 228, 162);
        poly(90, 88, 115, 50, 148, 90);
        poly(110, 152, 130, 188, 148, 152);
        oval(35, 80, 195, 160);
        circ(78, 112, 10);
        circ(78, 112, 3);
        curve(108, 92, 124, 120, 108, 148);
        line(37, 126, 56, 130);
        circ(60, 55, 7);
        circ(78, 33, 5);
        circ(50, 30, 4);
        curve(30, 236, 8, 208, 30, 190);
        curve(30, 190, 52, 172, 30, 150);
        curve(205, 236, 183, 208, 205, 190);
        curve(205, 190, 227, 172, 205, 150);
    }

    private void cat() {
        oval(70, 150, 170, 236);
        poly(52, 100, 62, 22, 112, 62);
        poly(188, 100, 178, 22, 128, 62);
        oval(42, 52, 198, 192);
        circ(88, 110, 15);
        circ(152, 110, 15);
        circ(92, 112, 5);
        circ(148, 112, 5);
        poly(111, 136, 129, 136, 120, 148);
        curve(120, 150, 120, 154, 120, 157);
        curve(120, 157, 108, 174, 96, 160);
        curve(120, 157, 132, 174, 144, 160);
        line(30, 134, 88, 142);
        line(30, 156, 88, 150);
        line(210, 134, 152, 142);
        line(210, 156, 152, 150);
    }

    private void car() {
        sun(36, 36, 16);
        poly(52, 125, 78, 78, 164, 78, 192, 125);
        rbox(12, 120, 228, 178, 14);
        poly(68, 120, 86, 90, 114, 90, 114, 120);
        poly(126, 120, 126, 90, 156, 90, 174, 120);
        circ(216, 140, 6);
        circ(65, 182, 26);
        circ(65, 182, 10);
        circ(175, 182, 26);
        circ(175, 182, 10);
        line(-300, 214, 540, 214);
    }

    private void butterfly() {
        ovalRot(75, 88, 54, 34, -35);
        ovalRot(85, 152, 38, 26, 30);
        ovalRot(165, 88, 54, 34, 35);
        ovalRot(155, 152, 38, 26, -30);
        circ(70, 84, 11);
        circ(170, 84, 11);
        circ(88, 154, 9);
        circ(152, 154, 9);
        line(116, 62, 98, 28);
        line(124, 62, 142, 28);
        circ(97, 26, 5);
        circ(143, 26, 5);
        circ(120, 70, 12);
        oval(110, 82, 130, 190);
    }

    // ------------------------------------------------------------------ drawing the screen

    @Override
    protected void onDraw(Canvas c) {
        if (paintBmp == null) return;
        c.drawBitmap(paintBmp, 0, 0, null);
        c.drawBitmap(lineBmp, 0, 0, null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF263238);
        c.drawRect(0, ch, w, h, paint);
        int m = Math.max(2, cell / 14);
        for (int i = 0; i < 16; i++) {
            float x = (i % 8) * cell, y = ch + (i / 8) * cell;
            rect.set(x + m, y + m, x + cell - m, y + cell - m);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(COLORS[i]);
            c.drawRoundRect(rect, cell / 6f, cell / 6f, paint);
            paint.setStyle(Paint.Style.STROKE);
            if (COLORS[i] == color) {
                paint.setStrokeWidth(m * 2.6f);
                paint.setColor(0xFF000000);
                c.drawRoundRect(rect, cell / 6f, cell / 6f, paint);
                paint.setStrokeWidth(m * 1.3f);
                paint.setColor(0xFFFFFFFF);
                c.drawRoundRect(rect, cell / 6f, cell / 6f, paint);
            } else if (COLORS[i] == 0xFFFFFFFF) {
                paint.setStrokeWidth(1);
                paint.setColor(0xFF90A4AE);
                c.drawRoundRect(rect, cell / 6f, cell / 6f, paint);
            }
        }
        for (int i = 0; i < 8; i++) drawTool(c, i, i * cell, ch + 2 * cell);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawTool(Canvas c, int i, float x, float y) {
        int m = Math.max(2, cell / 14);
        float cx = x + cell / 2f, cy = y + cell / 2f, q = cell * 0.3f;
        rect.set(x + m, y + m, x + cell - m, y + cell - m);
        paint.setStyle(Paint.Style.FILL);
        boolean armed = i == 7 && clearArmed;
        paint.setColor(armed ? 0xFFE53935 : (i == tool ? 0xFF78909C : 0xFF37474F));
        c.drawRoundRect(rect, cell / 6f, cell / 6f, paint);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        switch (i) {
            case PENCIL:
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cell * 0.2f);
                paint.setColor(color);
                c.drawLine(cx - q, cy + q, cx + q * 0.7f, cy - q * 0.7f, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFFFCC80);
                path.reset();
                path.moveTo(cx - q * 1.3f, cy + q * 1.3f);
                path.lineTo(cx - q * 1.0f, cy + q * 0.5f);
                path.lineTo(cx - q * 0.4f, cy + q * 1.1f);
                path.close();
                c.drawPath(path, paint);
                break;
            case RAINBOW:
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cell * 0.09f);
                int[] rc = {0xFFE53935, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5};
                for (int k = 0; k < 4; k++) {
                    float rr = q * 1.25f - k * cell * 0.085f;
                    rect.set(cx - rr, cy + q * 0.6f - rr, cx + rr, cy + q * 0.6f + rr);
                    paint.setColor(rc[k]);
                    c.drawArc(rect, 180, 180, false, paint);
                }
                break;
            case ERASER:
                c.save();
                c.rotate(-35, cx, cy);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFF48FB1);
                rect.set(cx - q * 1.2f, cy - q * 0.6f, cx + q * 1.2f, cy + q * 0.6f);
                c.drawRoundRect(rect, 3, 3, paint);
                paint.setColor(0xFFFFFFFF);
                rect.set(cx + q * 0.1f, cy - q * 0.6f, cx + q * 1.2f, cy + q * 0.6f);
                c.drawRoundRect(rect, 3, 3, paint);
                c.restore();
                break;
            case FILL:
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                path.reset();
                path.moveTo(cx - q, cy - q * 0.1f);
                path.lineTo(cx + q, cy - q * 0.1f);
                path.lineTo(cx + q * 0.65f, cy + q);
                path.lineTo(cx - q * 0.65f, cy + q);
                path.close();
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2, cell * 0.06f));
                paint.setColor(0xFFFFFFFF);
                c.drawPath(path, paint);
                c.drawArc(new RectF(cx - q * 0.7f, cy - q * 0.9f, cx + q * 0.7f, cy + q * 0.7f), 200, 140, false, paint);
                break;
            case STAMP:
                drawStamp(c, stampShape, cx, cy, q * 0.95f, color, paint);
                break;
            case 5:
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cell * 0.09f);
                paint.setColor(0xFFFFFFFF);
                path.reset();
                path.moveTo(cx + q, cy + q * 0.7f);
                path.quadTo(cx + q, cy - q * 0.5f, cx - q * 0.2f, cy - q * 0.5f);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(cx - q * 0.2f, cy - q * 1.1f);
                path.lineTo(cx - q * 0.2f, cy + q * 0.1f);
                path.lineTo(cx - q * 1.1f, cy - q * 0.5f);
                path.close();
                c.drawPath(path, paint);
                break;
            case 6:
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFFFFFFF);
                rect.set(cx - q * 0.8f, cy - q * 1.1f, cx + q * 0.8f, cy + q * 1.1f);
                c.drawRoundRect(rect, 3, 3, paint);
                paint.setColor(0xFF263238);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextSize(cell * 0.5f);
                c.drawText(String.valueOf(page), cx, cy + cell * 0.18f, paint);
                break;
            default:
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(0xFFFFFFFF);
                paint.setStrokeWidth(cell * 0.12f);
                if (armed) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTypeface(Typeface.DEFAULT_BOLD);
                    paint.setTextSize(cell * 0.7f);
                    c.drawText("?", cx, cy + cell * 0.25f, paint);
                } else {
                    c.drawLine(cx - q, cy - q, cx + q, cy + q, paint);
                    c.drawLine(cx - q, cy + q, cx + q, cy - q, paint);
                }
                break;
        }
        if (i <= ERASER || i == STAMP) { // size badge
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(i == tool ? 0xFFFFFFFF : 0xFF90A4AE);
            c.drawCircle(x + cell - m * 3.5f, y + m * 3.5f, 1.5f + (sizeIdx + 1) * cell * 0.035f, paint);
        }
        paint.setStrokeWidth(1);
    }
}
