package com.nolan.craft;

import android.app.Activity;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private GLSurfaceView view;
    private CraftRenderer renderer;
    private TextView hud;
    private ImageView swatch;
    private Bitmap atlas;
    private static final int[] PALETTE = {World.GRASS, World.DIRT, World.STONE, World.SAND,
            World.WOOD, World.LEAVES, World.PLANKS};
    private int paletteIdx;
    private final Handler handler = new Handler();
    private float lastX, lastY;

    private final Runnable hudTick = new Runnable() {
        public void run() {
            hud.setText(renderer.hud);
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        renderer = new CraftRenderer(new java.io.File(getFilesDir(), "world.dat"));
        view = new GLSurfaceView(this);
        view.setRenderer(renderer);

        hud = new TextView(this);
        hud.setTextColor(Color.WHITE);
        hud.setShadowLayer(2, 1, 1, Color.BLACK);
        hud.setTextSize(9);
        hud.setPadding(4, 2, 4, 2);

        FrameLayout root = new FrameLayout(this);
        root.addView(view, new ViewGroup.LayoutParams(-1, -1));
        root.addView(hud, new FrameLayout.LayoutParams(-2, -2));

        TextView cross = new TextView(this);
        cross.setText("+");
        cross.setTextColor(Color.WHITE);
        cross.setShadowLayer(2, 0, 0, Color.BLACK);
        cross.setTextSize(20);
        root.addView(cross, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        atlas = Atlas.build();
        swatch = new ImageView(this);
        swatch.setBackgroundColor(Color.WHITE);
        swatch.setPadding(2, 2, 2, 2);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(52, 52, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = 6;
        root.addView(swatch, lp);
        selectBlock(0);
        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); view.onResume(); handler.post(hudTick); }
    @Override protected void onPause() { super.onPause(); renderer.save(); view.onPause(); handler.removeCallbacks(hudTick); }

    private void selectBlock(int idx) {
        paletteIdx = (idx + PALETTE.length) % PALETTE.length;
        int block = PALETTE[paletteIdx];
        renderer.selected = block;
        int tile = Atlas.tile(block, 4);
        int ts = Atlas.TS;
        Bitmap t = Bitmap.createBitmap(atlas, (tile % Atlas.TILES) * ts, (tile / Atlas.TILES) * ts, ts, ts);
        swatch.setImageBitmap(Bitmap.createScaledBitmap(t, 48, 48, false));
    }

    private static int bit(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return CraftRenderer.K_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return CraftRenderer.K_RIGHT;
            case KeyEvent.KEYCODE_DPAD_UP: return CraftRenderer.K_FWD;
            case KeyEvent.KEYCODE_DPAD_DOWN: return CraftRenderer.K_BACK;
            case KeyEvent.KEYCODE_VOLUME_UP: return CraftRenderer.K_UP;
            case KeyEvent.KEYCODE_VOLUME_DOWN: return CraftRenderer.K_DOWN;
            default: return 0;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        int bit = bit(keyCode);
        if (bit != 0) { renderer.keys |= bit; return true; }
        if (e.getRepeatCount() == 0) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_CENTER: renderer.requestAction(CraftRenderer.A_BREAK); return true;
                case KeyEvent.KEYCODE_MENU: e.startTracking(); return true;   // tap: next block, hold: view distance
                case KeyEvent.KEYCODE_CALL: renderer.requestAction(CraftRenderer.A_TOGGLE); return true;
            }
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_CALL
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) return true;
        return super.onKeyDown(keyCode, e);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_MENU) { renderer.cycleViewDistance(); return true; }
        return super.onKeyLongPress(keyCode, e);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (e.isTracking() && !e.isCanceled()) selectBlock(paletteIdx + 1);
            return true;
        }
        int bit = bit(keyCode);
        if (bit != 0) { renderer.keys &= ~bit; return true; }
        return super.onKeyUp(keyCode, e);
    }

    /** Search button: place the selected block. */
    @Override
    public boolean onSearchRequested() { renderer.requestAction(CraftRenderer.A_PLACE); return true; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_MOVE) renderer.addLook(e.getX() - lastX, e.getY() - lastY);
        lastX = e.getX(); lastY = e.getY();
        return true;
    }
}
