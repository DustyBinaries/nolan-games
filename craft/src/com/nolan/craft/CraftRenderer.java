package com.nolan.craft;

import android.graphics.Bitmap;
import android.opengl.GLSurfaceView;
import android.opengl.GLU;
import android.opengl.GLUtils;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class CraftRenderer implements GLSurfaceView.Renderer {
    static final int K_LEFT = 1, K_RIGHT = 2, K_FWD = 4, K_BACK = 8, K_UP = 16, K_DOWN = 32;
    private static final int[] VIEW_DISTS = {8, 12, 16, 24, 32, 48};
    private static final float FOV = 60f;
    private static final float[] SKY = {0.53f, 0.81f, 0.92f, 1f};

    volatile int keys;
    static final int A_BREAK = 1, A_PLACE = 2, A_TOGGLE = 4;
    private static final float EYE = 1.6f, BODY_H = 1.8f, HALF_W = 0.3f;
    private static final float REACH = 6f;
    volatile int selected = World.GRASS;
    private int pendingActions;
    volatile String hud = "starting...";
    private volatile int viewIdx = 2;
    private float lookDx, lookDy;

    private final File saveFile;
    private volatile boolean ready;
    private boolean walking = true, onGround;
    private float vy;

    private final World world = new World();
    private Chunk[] chunks;
    private final int cw = World.W / Chunk.S, cd = World.D / Chunk.S;
    private boolean[] dirty;
    private float rebuildMs, editMs;
    private boolean hit;
    private int hx, hy, hz, qx, qy, qz;   // targeted block and the empty cell in front of it
    private FloatBuffer outline;

    private float px = World.W / 2f, py = 17f, pz = World.D / 2f + 14f;
    private float yaw = 0f, pitch = -20f;
    private float aspect = 0.75f;
    private String glInfo = "";

    private long last, statStart;
    private int frames;
    private float worst;
    private int tris;

    CraftRenderer(File saveFile) { this.saveFile = saveFile; }

    /** Called from the UI thread on pause. Copying the block array while the GL thread edits one byte is harmless. */
    void save() {
        if (!ready) return;
        try {
            world.save(saveFile, new float[] {px, py, pz, yaw, pitch});
        } catch (IOException e) {
            android.util.Log.w("craft", "save failed: " + e);
        }
    }

    void cycleViewDistance() { viewIdx = (viewIdx + 1) % VIEW_DISTS.length; }

    synchronized void requestAction(int a) { pendingActions |= a; }

    private synchronized int takeActions() { int a = pendingActions; pendingActions = 0; return a; }

    synchronized void addLook(float dx, float dy) { lookDx += dx; lookDy += dy; }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        glInfo = gl.glGetString(GL10.GL_RENDERER) + " | " + gl.glGetString(GL10.GL_VERSION);

        gl.glClearColor(SKY[0], SKY[1], SKY[2], 1f);
        gl.glEnable(GL10.GL_DEPTH_TEST);
        gl.glEnable(GL10.GL_CULL_FACE);
        gl.glCullFace(GL10.GL_BACK);
        gl.glDisable(GL10.GL_DITHER);
        gl.glEnable(GL10.GL_ALPHA_TEST);            // glass: transparent pixels are discarded, no sorting needed
        gl.glAlphaFunc(GL10.GL_GREATER, 0.5f);
        gl.glHint(GL10.GL_PERSPECTIVE_CORRECTION_HINT, GL10.GL_FASTEST);
        gl.glEnable(GL10.GL_FOG);
        gl.glFogf(GL10.GL_FOG_MODE, GL10.GL_LINEAR);
        gl.glFogfv(GL10.GL_FOG_COLOR, SKY, 0);

        int[] tex = new int[1];
        gl.glGenTextures(1, tex, 0);
        gl.glBindTexture(GL10.GL_TEXTURE_2D, tex[0]);
        gl.glTexParameterf(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_MIN_FILTER, GL10.GL_NEAREST);
        gl.glTexParameterf(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_MAG_FILTER, GL10.GL_NEAREST);
        gl.glTexParameterf(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_WRAP_S, GL10.GL_CLAMP_TO_EDGE);
        gl.glTexParameterf(GL10.GL_TEXTURE_2D, GL10.GL_TEXTURE_WRAP_T, GL10.GL_CLAMP_TO_EDGE);
        Bitmap bmp = Atlas.build();
        GLUtils.texImage2D(GL10.GL_TEXTURE_2D, 0, bmp, 0);
        bmp.recycle();
        gl.glEnable(GL10.GL_TEXTURE_2D);
        // chunk texture coordinates are GL_SHORT in 1/4096ths of the atlas
        gl.glMatrixMode(GL10.GL_TEXTURE);
        gl.glLoadIdentity();
        gl.glScalef(1f / Chunk.TEX_UNITS, 1f / Chunk.TEX_UNITS, 1f);
        gl.glMatrixMode(GL10.GL_MODELVIEW);

        gl.glEnableClientState(GL10.GL_VERTEX_ARRAY);
        gl.glEnableClientState(GL10.GL_TEXTURE_COORD_ARRAY);
        gl.glEnableClientState(GL10.GL_COLOR_ARRAY);

        if (chunks == null) {
            float[] pl = new float[5];
            if (world.load(saveFile, pl) && validPlayer(pl)) {
                px = pl[0]; py = pl[1]; pz = pl[2]; yaw = pl[3]; pitch = pl[4];
            } else {
                world.generate();
                py = world.topY((int) px, (int) pz) + 3f;
                pitch = -30f;
            }
            chunks = new Chunk[cw * cd];
            dirty = new boolean[chunks.length];
            for (int i = 0; i < chunks.length; i++) {
                chunks[i] = new Chunk((i % cw) * Chunk.S, (i / cw) * Chunk.S);
            }
            rebuildAll();
            ready = true;
        }
        if (outline == null) outline = makeOutline();
        last = statStart = System.nanoTime();
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        gl.glViewport(0, 0, w, h);
        aspect = (float) w / h;
    }

    private void rebuildAll() {
        long t0 = System.nanoTime();
        for (int i = 0; i < chunks.length; i++) chunks[i].build(world);
        rebuildMs = (System.nanoTime() - t0) / 1e6f;
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = (now - last) / 1e9f;
        last = now;
        if (dt > 0.1f) dt = 0.1f;
        if (dt * 1000f > worst) worst = dt * 1000f;

        update(dt);

        float far = VIEW_DISTS[viewIdx];
        gl.glFogf(GL10.GL_FOG_START, far * 0.5f);
        gl.glFogf(GL10.GL_FOG_END, far);

        gl.glClear(GL10.GL_COLOR_BUFFER_BIT | GL10.GL_DEPTH_BUFFER_BIT);
        gl.glMatrixMode(GL10.GL_PROJECTION);
        gl.glLoadIdentity();
        GLU.gluPerspective(gl, FOV, aspect, 0.3f, far);
        gl.glMatrixMode(GL10.GL_MODELVIEW);
        gl.glLoadIdentity();

        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        float fx = (float) (Math.sin(yr) * Math.cos(pr));
        float fy = (float) Math.sin(pr);
        float fz = (float) (-Math.cos(yr) * Math.cos(pr));
        GLU.gluLookAt(gl, px, py, pz, px + fx, py + fy, pz + fz, 0f, 1f, 0f);

        raycast(px, py, pz, fx, fy, fz);
        int act = takeActions();
        if ((act & A_TOGGLE) != 0) toggleMode();
        if (act != 0) edit(act);
        rebuildDirty();

        drawChunks(gl, far, fx, fy, fz);
        if (hit) drawOutline(gl);

        frames++;
        if (now - statStart >= 1000000000L) {
            float secs = (now - statStart) / 1e9f;
            hud = String.format(java.util.Locale.US, "%.0f fps  worst %.0fms\n%d tris  view %d\nbuild %.0fms  edit %.0fms  %s  %.1f,%.1f,%.1f",
                    frames / secs, worst, tris, (int) far, rebuildMs, editMs, walking ? "walk" : "fly", px, py, pz);
            android.util.Log.i("craft", hud.replace("\n", " | "));
            frames = 0; worst = 0; statStart = now;
        }
    }

    private void drawChunks(GL10 gl, float far, float fx, float fy, float fz) {
        // camera basis for a cheap frustum test
        float rx = -fz, rz = fx;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl > 1e-4f) { rx /= rl; rz /= rl; } else { rx = 1; rz = 0; }
        // up = right x forward (right has no y component)
        float ux = -rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy;
        float tanV = (float) Math.tan(Math.toRadians(FOV / 2));
        float tanH = tanV * aspect;
        final float r = 12f;

        int t = 0;
        float half = Chunk.S / 2f, halfY = World.H / 2f;
        for (int i = 0; i < chunks.length; i++) {
            Chunk c = chunks[i];
            if (c.verts == 0) continue;
            float vx = c.x0 + half - px, vy = halfY - py, vz = c.z0 + half - pz;
            float z = vx * fx + vy * fy + vz * fz;
            if (z < -r || z > far + r) continue;
            float x = vx * rx + vz * rz;
            if (Math.abs(x) > z * tanH + r) continue;
            float y = vx * ux + vy * uy + vz * uz;
            if (Math.abs(y) > z * tanV + r + halfY) continue;
            gl.glPushMatrix();
            gl.glTranslatef(c.x0, 0f, c.z0);
            gl.glVertexPointer(3, GL10.GL_BYTE, 4, c.pos);
            gl.glTexCoordPointer(2, GL10.GL_SHORT, 0, c.uv);
            gl.glColorPointer(4, GL10.GL_UNSIGNED_BYTE, 0, c.col);
            gl.glDrawArrays(GL10.GL_TRIANGLES, 0, c.verts);
            gl.glPopMatrix();
            t += c.verts / 3;
        }
        tris = t;
    }

    /** Voxel ray walk (Amanatides-Woo): finds the first solid block along the view direction. */
    private void raycast(float ox, float oy, float oz, float dx, float dy, float dz) {
        hit = false;
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        final float inf = 1e30f;
        float tdx = dx != 0 ? Math.abs(1f / dx) : inf;
        float tdy = dy != 0 ? Math.abs(1f / dy) : inf;
        float tdz = dz != 0 ? Math.abs(1f / dz) : inf;
        float tx = dx > 0 ? (x + 1 - ox) * tdx : dx < 0 ? (ox - x) * tdx : inf;
        float ty = dy > 0 ? (y + 1 - oy) * tdy : dy < 0 ? (oy - y) * tdy : inf;
        float tz = dz > 0 ? (z + 1 - oz) * tdz : dz < 0 ? (oz - z) * tdz : inf;
        int lx = x, ly = y, lz = z;
        while (true) {
            float t;
            lx = x; ly = y; lz = z;
            if (tx < ty && tx < tz) { t = tx; x += sx; tx += tdx; }
            else if (ty < tz) { t = ty; y += sy; ty += tdy; }
            else { t = tz; z += sz; tz += tdz; }
            if (t > REACH) return;
            if (world.get(x, y, z) != World.AIR && y >= 0) {
                hit = true;
                hx = x; hy = y; hz = z;
                qx = lx; qy = ly; qz = lz;
                return;
            }
        }
    }

    private void edit(int act) {
        if (!hit) return;
        if ((act & A_BREAK) != 0) {
            if (hy > 0) setBlock(hx, hy, hz, World.AIR);   // keep the bottom layer as the floor
        } else if ((act & A_PLACE) != 0) {
            float fy = py - EYE;
            boolean inBody = qx < px + HALF_W && qx + 1 > px - HALF_W && qy < fy + BODY_H && qy + 1 > fy
                    && qz < pz + HALF_W && qz + 1 > pz - HALF_W;
            if (!inBody && qy < World.H) setBlock(qx, qy, qz, selected);
        }
    }

    private void setBlock(int x, int y, int z, int b) {
        if (x < 0 || z < 0 || x >= World.W || z >= World.D) return;
        world.set(x, y, z, b);
        int cx = x / Chunk.S, cz = z / Chunk.S;
        dirty[cz * cw + cx] = true;
        // faces on a chunk border depend on the neighbouring chunk's blocks
        if (x % Chunk.S == 0 && cx > 0) dirty[cz * cw + cx - 1] = true;
        if (x % Chunk.S == Chunk.S - 1 && cx < cw - 1) dirty[cz * cw + cx + 1] = true;
        if (z % Chunk.S == 0 && cz > 0) dirty[(cz - 1) * cw + cx] = true;
        if (z % Chunk.S == Chunk.S - 1 && cz < cd - 1) dirty[(cz + 1) * cw + cx] = true;
    }

    private void rebuildDirty() {
        long t0 = 0;
        boolean any = false;
        for (int i = 0; i < chunks.length; i++) {
            if (!dirty[i]) continue;
            if (!any) { any = true; t0 = System.nanoTime(); }
            dirty[i] = false;
            chunks[i].build(world);
        }
        if (any) editMs = (System.nanoTime() - t0) / 1e6f;
    }

    private static FloatBuffer makeOutline() {
        final float a = -0.003f, b = 1.003f;
        float[][] c = {{a, a, a}, {b, a, a}, {b, a, b}, {a, a, b}, {a, b, a}, {b, b, a}, {b, b, b}, {a, b, b}};
        int[] e = {0, 1, 1, 2, 2, 3, 3, 0, 4, 5, 5, 6, 6, 7, 7, 4, 0, 4, 1, 5, 2, 6, 3, 7};
        FloatBuffer fb = ByteBuffer.allocateDirect(e.length * 12).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < e.length; i++) fb.put(c[e[i]]);
        fb.position(0);
        return fb;
    }

    private void drawOutline(GL10 gl) {
        gl.glDisable(GL10.GL_TEXTURE_2D);
        gl.glDisableClientState(GL10.GL_TEXTURE_COORD_ARRAY);
        gl.glDisableClientState(GL10.GL_COLOR_ARRAY);
        gl.glColor4f(0f, 0f, 0f, 1f);
        gl.glLineWidth(2f);
        gl.glPushMatrix();
        gl.glTranslatef(hx, hy, hz);
        gl.glVertexPointer(3, GL10.GL_FLOAT, 0, outline);
        gl.glDrawArrays(GL10.GL_LINES, 0, 24);
        gl.glPopMatrix();
        gl.glEnable(GL10.GL_TEXTURE_2D);
        gl.glEnableClientState(GL10.GL_TEXTURE_COORD_ARRAY);
        gl.glEnableClientState(GL10.GL_COLOR_ARRAY);
    }

    private void update(float dt) {
        int k = keys;
        float dx, dy;
        synchronized (this) { dx = lookDx; dy = lookDy; lookDx = lookDy = 0; }
        yaw += dx * 0.4f;
        pitch -= dy * 0.4f;
        if ((k & K_LEFT) != 0) yaw -= 90f * dt;
        if ((k & K_RIGHT) != 0) yaw += 90f * dt;
        if (pitch > 89f) pitch = 89f;
        if (pitch < -89f) pitch = -89f;

        double yr = Math.toRadians(yaw);
        float sx = (float) Math.sin(yr), sz = (float) -Math.cos(yr);
        float dir = 0;
        if ((k & K_FWD) != 0) dir += 1;
        if ((k & K_BACK) != 0) dir -= 1;
        if (!walking) {
            float speed = 6f * dt;
            px += sx * dir * speed; pz += sz * dir * speed;
            if ((k & K_UP) != 0) py += speed;
            if ((k & K_DOWN) != 0) py -= speed;
            return;
        }
        if (dt > 0.05f) dt = 0.05f;   // keep each physics step well under one block
        float step = 4.5f * dt * dir;
        float fy = py - EYE;
        if (step != 0) {
            if (!collides(px + sx * step, fy, pz)) px += sx * step;
            if (!collides(px, fy, pz + sz * step)) pz += sz * step;
        }
        if ((k & K_UP) != 0 && onGround) vy = 7.5f;   // jump: just over one block
        vy -= 22f * dt;
        if (vy < -15f) vy = -15f;
        float ny = fy + vy * dt;
        if (!collides(px, ny, pz)) {
            fy = ny;
            onGround = false;
        } else {
            if (vy < 0) { onGround = true; fy = (float) Math.floor(ny) + 1.001f; }
            vy = 0;
        }
        py = fy + EYE;
    }

    private boolean solidAt(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= World.W || z >= World.D) return true;   // invisible wall around the world
        return world.get(x, y, z) != World.AIR;
    }

    private boolean collides(float x, float fy, float z) {
        int x0 = (int) Math.floor(x - HALF_W), x1 = (int) Math.floor(x + HALF_W);
        int y0 = (int) Math.floor(fy), y1 = (int) Math.floor(fy + BODY_H);
        int z0 = (int) Math.floor(z - HALF_W), z1 = (int) Math.floor(z + HALF_W);
        for (int y = y0; y <= y1; y++)
            for (int zz = z0; zz <= z1; zz++)
                for (int xx = x0; xx <= x1; xx++)
                    if (solidAt(xx, y, zz)) return true;
        return false;
    }

    private void toggleMode() {
        walking = !walking;
        vy = 0;
        if (walking) {
            // pop out of any blocks we were flying through
            for (int i = 0; i < World.H && collides(px, py - EYE, pz); i++) py += 1f;
        }
    }

    private static boolean validPlayer(float[] p) {
        for (int i = 0; i < p.length; i++) if (Float.isNaN(p[i]) || Float.isInfinite(p[i])) return false;
        return p[0] > 0 && p[0] < World.W && p[2] > 0 && p[2] < World.D && p[1] > 0 && p[1] < World.H + 20;
    }
}
