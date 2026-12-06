package com.royalchess.gfx;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;

import com.royalchess.engine.Move;
import com.royalchess.engine.Position;
import com.royalchess.gfx.Geometry.Mesh;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** OpenGL ES 2.0 renderer: bevelled board, detailed pieces, textures, lighting, shadows. */
public class GlRenderer implements GLSurfaceView.Renderer {
    private static final String TAG = "RoyalChessGL";
    private static final String VS = ShaderSources.VS;
    private static final String FS = ShaderSources.FS;

    private static final class Gpu { int vb, nb, ub, ib, count; }
    private static final class Anim {
        int from, to, piece, captured, capSq, promo;
        int rookFrom = -1, rookTo = -1;
        boolean castle, ep;
        long start;
    }

    private final Runnable requestFrame;
    private int program;
    private int aPos, aNormal, aUV;
    private int uProj, uView, uModel, uColor, uCam, uLight, uFill, uAlpha;
    private int uShadow, uSpec, uShine, uUseTex, uTex;

    private Gpu[] pieces;
    private Gpu squares, base, frame, floor, shadow, quad;
    private final Gpu[] owned = new Gpu[32];
    private int ownedCount = 0;
    private final int[] ownedTex = new int[64];
    private int ownedTexCount = 0;
    private int lightTex = -1, darkTex = -1, whiteTex = -1;
    private int pieceLightTex = -1, pieceDarkTex = -1, floorTex = -1;
    private int builtPieceSet = -1;
    private boolean texturesAvailable = true;
    private final float[] scratchColor = new float[3];
    private final int[] fileLabels = new int[8], rankLabels = new int[8];

    private final int[] board = new int[128];
    private final float[] proj = new float[16], view = new float[16], vp = new float[16], invVP = new float[16];
    private final float[] eye = new float[3], modelScratch = new float[16], vec4 = new float[4];
    private final float[] pickNear = new float[4], pickFar = new float[4];
    private int viewW = 1, viewH = 1;
    private int selected = -1, lastFrom = -1, lastTo = -1;
    private int[] hints = new int[0];
    private Anim anim;
    private float azimuth = 0f, elevation = 0.66f, distance = 12f;
    private float targetAz = 0f, targetEl = 0.66f, targetDist = 12f;
    private boolean shadows = true, cameraMoving = false;
    private int quality = 1, builtQuality = -1, theme = 0, builtTheme = -1, pieceSet = 0;

    private static final float[][] THEMES = {
        {0.82f,0.66f,0.44f, 0.34f,0.22f,0.13f, 0.24f,0.14f,0.08f, 0.045f,0.04f,0.035f},
        {0.90f,0.89f,0.85f, 0.24f,0.28f,0.34f, 0.13f,0.15f,0.19f, 0.05f,0.06f,0.08f},
        {0.86f,0.74f,0.46f, 0.24f,0.18f,0.11f, 0.16f,0.11f,0.06f, 0.03f,0.03f,0.04f}
    };
    private static final float[][] SETS = {
        {0.95f,0.91f,0.80f, 0.20f,0.16f,0.13f},
        {0.93f,0.94f,0.97f, 0.09f,0.10f,0.13f},
        {0.98f,0.83f,0.48f, 0.42f,0.13f,0.09f}
    };
    private static final float WHITE[] = {1f,1f,1f};

    public GlRenderer(Runnable requestFrame) { this.requestFrame = requestFrame; }

    public void setPosition(Position p) { System.arraycopy(p.board, 0, board, 0, 128); }
    public void setSelected(int sq) { selected = sq; }
    public void setHints(int[] sqs) { hints = sqs == null ? new int[0] : sqs; }
    public void setLastMove(int from, int to) { lastFrom = from; lastTo = to; }
    public void setOptions(int theme, int pieceSet, int quality, boolean shadows) {
        this.theme = theme; this.pieceSet = pieceSet;
        this.quality = quality; this.shadows = shadows;
    }
    public void setView(int preset) {
        if (preset == 0) { targetAz = 0; targetEl = 1.45f; targetDist = 13f; }
        else if (preset == 1) { targetAz = 0.35f; targetEl = 0.66f; targetDist = 12f; }
        else { targetAz = 0f; targetEl = 0.34f; targetDist = 8.5f; }
    }
    public void rotate(float dx, float dy) {
        targetAz -= dx * 0.008f;
        targetEl = clamp(targetEl + dy * 0.006f, 0.14f, 1.50f);
    }
    public void zoom(float factor) { targetDist = clamp(targetDist * factor, 6f, 18f); }
    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

    public void animate(Move m) {
        Anim a = new Anim();
        a.from = m.from; a.to = m.to; a.piece = m.piece; a.captured = m.captured;
        a.capSq = m.isEnPassant() ? m.to - (m.piece > 0 ? 16 : -16) : m.to;
        a.promo = m.promotion; a.ep = m.isEnPassant(); a.castle = m.isCastle();
        if (a.castle) {
            boolean white = m.piece > 0;
            if (m.to > m.from) {
                a.rookFrom = white ? Position.sq(7,0) : Position.sq(7,7);
                a.rookTo = white ? Position.sq(5,0) : Position.sq(5,7);
            } else {
                a.rookFrom = white ? Position.sq(0,0) : Position.sq(0,7);
                a.rookTo = white ? Position.sq(3,0) : Position.sq(3,7);
            }
        }
        a.start = System.currentTimeMillis();
        anim = a;
    }
    public boolean isBusy() { return anim != null || cameraMoving; }

    @Override public void onSurfaceCreated(javax.microedition.khronos.opengles.GL10 gl,
                                            javax.microedition.khronos.egl.EGLConfig config) {
        GLES20.glClearColor(0.02f, 0.025f, 0.035f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        ownedCount = 0; ownedTexCount = 0;
        builtQuality = -1; builtTheme = -1;
        program = createProgram(VS, FS);
        aPos = GLES20.glGetAttribLocation(program, "aPosition");
        aNormal = GLES20.glGetAttribLocation(program, "aNormal");
        aUV = GLES20.glGetAttribLocation(program, "aUV");
        uProj = GLES20.glGetUniformLocation(program, "uProj");
        uView = GLES20.glGetUniformLocation(program, "uView");
        uModel = GLES20.glGetUniformLocation(program, "uModel");
        uColor = GLES20.glGetUniformLocation(program, "uColor");
        uCam = GLES20.glGetUniformLocation(program, "uCam");
        uLight = GLES20.glGetUniformLocation(program, "uLight");
        uFill = GLES20.glGetUniformLocation(program, "uFill");
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha");
        uShadow = GLES20.glGetUniformLocation(program, "uShadow");
        uSpec = GLES20.glGetUniformLocation(program, "uSpec");
        uShine = GLES20.glGetUniformLocation(program, "uShine");
        uUseTex = GLES20.glGetUniformLocation(program, "uUseTex");
        uTex = GLES20.glGetUniformLocation(program, "uTex");
        validateLocations();
        try {
            buildMeshes();
            buildTextures();
            Log.i(TAG, "GL startup OK: program=" + program + " meshes=6 textures=" + ownedTexCount);
        } catch (Throwable e) {
            Log.e(TAG, "GL startup FAILED", e);
            throw new RuntimeException("Royal Chess GL initialization failed", e);
        }
    }

    private void validateLocations() {
        String[] attrs = {"aPosition", "aNormal", "aUV"};
        int[] ids = {aPos, aNormal, aUV};
        for (int i = 0; i < attrs.length; i++) if (ids[i] < 0)
            throw new IllegalStateException("Missing attribute: " + attrs[i]);
        String[] uniforms = {"uProj","uView","uModel","uColor","uCam","uLight","uFill",
                "uAlpha","uShadow","uSpec","uShine","uUseTex","uTex"};
        int[] uids = {uProj,uView,uModel,uColor,uCam,uLight,uFill,uAlpha,uShadow,uSpec,uShine,uUseTex,uTex};
        for (int i = 0; i < uniforms.length; i++) if (uids[i] < 0)
            throw new IllegalStateException("Missing uniform: " + uniforms[i]);
    }

    private Gpu keep(Gpu g) { if (ownedCount < owned.length) owned[ownedCount++] = g; return g; }
    private int keepTex(int t) { if (ownedTexCount < ownedTex.length) ownedTex[ownedTexCount++] = t; return t; }

    private void releaseResources() {
        int[] b = new int[4];
        for (int i = 0; i < ownedCount; i++) {
            Gpu g = owned[i];
            if (g == null) continue;
            b[0]=g.vb; b[1]=g.nb; b[2]=g.ub; b[3]=g.ib;
            GLES20.glDeleteBuffers(4, b, 0);
        }
        ownedCount = 0;
        if (ownedTexCount > 0) GLES20.glDeleteTextures(ownedTexCount, ownedTex, 0);
        ownedTexCount = 0;
    }

    private void buildMeshes() {
        // Free every GPU object from the previous generation before allocating new ones.
        releaseResources();
        builtTheme = -1;
        lightTex = -1;
        builtQuality = quality;
        Mesh[] built = Geometry.buildPieces(quality);
        pieces = new Gpu[7];
        for (int i = 1; i <= 6; i++) pieces[i] = keep(upload(built[i]));
        squares = keep(upload(Geometry.squareMesh(0f, 0.07f)));
        Gpu bevel = keep(upload(Geometry.placed(Geometry.box(0.98f, 0.012f, 0.98f), 0, -0.072f, 0, 0, 0, 1f)));
        // Bevel is drawn by reusing the square slot via a second mesh kept in `frame` area below.
        bevelMesh = bevel;
        base = keep(upload(Geometry.merge(
                Geometry.placed(Geometry.box(9.4f, 0.26f, 9.4f), 0, -0.24f, 0, 0, 0, 1f),
                Geometry.placed(Geometry.box(9.8f, 0.10f, 9.8f), 0, -0.40f, 0, 0, 0, 1f),
                Geometry.placed(Geometry.box(10.0f, 0.06f, 10.0f), 0, -0.47f, 0, 0, 0, 1f))));
        frame = keep(upload(Geometry.merge(
                Geometry.placed(Geometry.box(9.9f, 0.10f, 0.22f), 0, 0.015f, 4.86f, 0, 0, 1f),
                Geometry.placed(Geometry.box(9.9f, 0.10f, 0.22f), 0, 0.015f, -4.86f, 0, 0, 1f),
                Geometry.placed(Geometry.box(0.22f, 0.10f, 9.9f), 4.86f, 0.015f, 0, 0, 0, 1f),
                Geometry.placed(Geometry.box(0.22f, 0.10f, 9.9f), -4.86f, 0.015f, 0, 0, 0, 1f))));
        floor = keep(upload(Geometry.placed(Geometry.box(40f, 0.1f, 40f), 0, -0.53f, 0, 0, 0, 1f)));
        shadow = keep(upload(Geometry.shadowMesh()));
        quad = keep(upload(Geometry.quadMesh(1f, 0.014f)));
        checkGlError("buildMeshes complete");
    }
    private Gpu bevelMesh;

    /** Rebuilds every texture (called on theme/piece-set change and after context loss). */
    private void buildTextures() {
        builtTheme = theme;
        builtPieceSet = pieceSet;
        if (ownedTexCount > 0) GLES20.glDeleteTextures(ownedTexCount, ownedTex, 0);
        ownedTexCount = 0;
        try {
            // Always-valid white texture: the shader samples a sampler unconditionally.
            whiteTex = keepTex(uploadTexture(new int[]{0xFFFFFFFF}, 1));
            float[] t = THEMES[Math.max(0, Math.min(2, theme))];
            lightTex = keepTex(makeSurfaceTexture(new float[]{t[0],t[1],t[2]}, theme, 7, false));
            darkTex = keepTex(makeSurfaceTexture(new float[]{t[3],t[4],t[5]}, theme, 19, false));
            float[] set = SETS[Math.max(0, Math.min(2, pieceSet))];
            pieceLightTex = keepTex(makeSurfaceTexture(new float[]{set[0],set[1],set[2]}, pieceSet, 31, false));
            pieceDarkTex = keepTex(makeSurfaceTexture(new float[]{set[3],set[4],set[5]}, pieceSet, 47, false));
            floorTex = keepTex(makeFloorTexture());
            String[] fl = {"a","b","c","d","e","f","g","h"};
            for (int i = 0; i < 8; i++) {
                fileLabels[i] = keepTex(makeLabelTexture(fl[i]));
                rankLabels[i] = keepTex(makeLabelTexture(String.valueOf(i + 1)));
            }
            texturesAvailable = true;
        } catch (Throwable e) {
            // Log loudly, then fall back to solid colours so the app still opens.
            Log.e(TAG, "Texture creation failed; using solid-colour fallback", e);
            texturesAvailable = false;
            lightTex = darkTex = whiteTex;
            pieceLightTex = pieceDarkTex = floorTex = whiteTex;
            for (int i = 0; i < 8; i++) fileLabels[i] = rankLabels[i] = whiteTex;
        }
    }

    private int makeSurfaceTexture(float[] base, int kind, int seed, boolean gradient) {
        int size = 96;
        int[] data = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float grain;
                if (kind == 1) {
                    float vein = (float) Math.abs(Math.sin((x * 0.7f + y * 0.35f) * 0.06f
                            + Math.sin(y * 0.03f) * 1.6f));
                    grain = 0.92f + 0.10f * vein - (vein < 0.11f ? 0.18f : 0f);
                } else if (kind == 2) {
                    grain = 0.90f + 0.12f * (float) Math.sin((x + y) * 0.09f)
                            + 0.04f * (float) Math.sin(y * 0.5f);
                } else {
                    grain = 0.88f + 0.14f * (float) Math.sin(x * 0.21f + Math.sin(y * 0.06f) * 4f)
                            + 0.04f * (float) Math.sin(y * 0.31f);
                }
                grain += (((x * 31 + y * 17 + seed) % 13) - 6) * 0.003f;
                // Subtle inset border gives every square a crisp, hand-finished edge.
                if (!gradient && (x < 3 || y < 3 || x > size - 4 || y > size - 4)) grain *= 0.82f;
                int r = clampByte(base[0] * grain), g = clampByte(base[1] * grain), b = clampByte(base[2] * grain);
                data[y * size + x] = (255 << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return uploadTexture(data, size);
    }

    /** Soft radial vignette for the environment floor; no external image needed. */
    private int makeFloorTexture() {
        int size = 64;
        int[] data = new int[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            float dx = (x - size / 2f) / (size / 2f), dy = (y - size / 2f) / (size / 2f);
            float d = Math.min(1f, (float) Math.sqrt(dx * dx + dy * dy));
            float g = 0.62f - 0.34f * d * d;
            int r = clampByte(70 * g), gg = clampByte(82 * g), b = clampByte(104 * g);
            data[y * size + x] = (255 << 24) | (r << 16) | (gg << 8) | b;
        }
        return uploadTexture(data, size);
    }

    private int makeLabelTexture(String s) {
        int size = 64;
        Bitmap bm = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextSize(46f);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(s, size / 2f, 48f, p);
        int[] px = new int[size * size];
        bm.getPixels(px, 0, size, 0, 0, size, size);
        bm.recycle();
        return uploadTexture(px, size);
    }

    /**
     * Uploads RGBA8888 data from a direct native-order buffer. Some GLES2 drivers
     * reject heap IntBuffers here, so bytes are packed explicitly and the buffer is
     * rewound before the call.
     */
    private int uploadTexture(int[] pixels, int size) {
        int[] tex = new int[1];
        GLES20.glGenTextures(1, tex, 0);
        checkGlError("glGenTextures");
        if (tex[0] == 0) throw new IllegalStateException("glGenTextures returned 0");
        ByteBuffer buffer = ByteBuffer.allocateDirect(size * size * 4)
                .order(java.nio.ByteOrder.nativeOrder());
        for (int p : pixels) {
            buffer.put((byte) ((p >> 16) & 0xFF)); // R
            buffer.put((byte) ((p >> 8) & 0xFF));  // G
            buffer.put((byte) (p & 0xFF));         // B
            buffer.put((byte) ((p >>> 24) & 0xFF));// A
        }
        buffer.position(0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer);
        checkGlError("glTexImage2D " + size + "x" + size);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        checkGlError("glTexParameteri");
        return tex[0];
    }

    private static void checkGlError(String operation) {
        int error = GLES20.glGetError();
        if (error != GLES20.GL_NO_ERROR) {
            String message = operation + ": GL error 0x" + Integer.toHexString(error);
            Log.e(TAG, message, new IllegalStateException(message));
            throw new IllegalStateException(message);
        }
    }
    private static int clampByte(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }

    @Override public void onSurfaceChanged(javax.microedition.khronos.opengles.GL10 gl, int w, int h) {
        viewW = Math.max(1, w); viewH = Math.max(1, h);
        GLES20.glViewport(0, 0, viewW, viewH);
        Matrix.perspectiveM(proj, 0, 45f, (float) viewW / viewH, 0.1f, 100f);
    }

    private void updateCamera() {
        float da = targetAz - azimuth, de = targetEl - elevation, dd = targetDist - distance;
        cameraMoving = Math.abs(da) > 0.002f || Math.abs(de) > 0.002f || Math.abs(dd) > 0.01f;
        if (cameraMoving) { azimuth += da * 0.18f; elevation += de * 0.18f; distance += dd * 0.18f; }
        eye[0] = distance * (float) Math.cos(elevation) * (float) Math.sin(azimuth);
        eye[1] = distance * (float) Math.sin(elevation);
        eye[2] = distance * (float) Math.cos(elevation) * (float) Math.cos(azimuth);
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], 0, 0, 0, 0, 1, 0);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        Matrix.invertM(invVP, 0, vp, 0);
    }

    @Override public void onDrawFrame(javax.microedition.khronos.opengles.GL10 gl) {
        if (pieces == null || builtQuality != quality) buildMeshes();
        if (builtTheme != theme || builtPieceSet != pieceSet || lightTex < 0) buildTextures();
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        updateCamera();
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uProj, 1, false, proj, 0);
        GLES20.glUniformMatrix4fv(uView, 1, false, view, 0);
        GLES20.glUniform3f(uCam, eye[0], eye[1], eye[2]);
        GLES20.glUniform3f(uLight, 0.38f, 0.92f, 0.32f);
        GLES20.glUniform3f(uFill, -0.55f, 0.38f, -0.60f);
        float[] t = THEMES[Math.max(0, Math.min(2, theme))];
        float[] set = SETS[Math.max(0, Math.min(2, pieceSet))];

        setColor(scratchColor, t[6], t[7], t[8]);
        draw(base, 0, 0, 0, 1f, scratchColor, 0.16f, 14f, 1f, 0f, false, 0);
        draw(floor, 0, 0, 0, 1f, WHITE, 0.02f, 8f, 1f, 0f, texturesAvailable, floorTex);
        draw(frame, 0, 0, 0, 1f, scratchColor, 0.35f, 22f, 1f, 0f, false, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, whiteTex);
        GLES20.glUniform1i(uTex, 0);
        for (int r = 0; r < 8; r++) for (int f = 0; f < 8; f++) {
            boolean darkSquare = (f + r) % 2 == 0;
            if (!texturesAvailable) {
                if (darkSquare) setColor(scratchColor, t[3], t[4], t[5]);
                else setColor(scratchColor, t[0], t[1], t[2]);
            } else setColor(scratchColor, 1f, 1f, 1f);
            draw(squares, wx(f), 0, wz(r), 1f, scratchColor,
                    0.10f, 16f, 1f, 0f, texturesAvailable, darkSquare ? darkTex : lightTex);
            setColor(scratchColor, t[6], t[7], t[8]);
            draw(bevelMesh, wx(f), 0, wz(r), 1f, scratchColor, 0.08f, 12f, 1f, 0f, false, 0);
        }

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glUniform1f(uUseTex, 0f);
        setColor(scratchColor, 0.14f, 0.50f, 0.72f);
        if (lastFrom >= 0) {
            draw(quad, wx(Position.file(lastFrom)), 0.012f, wz(Position.rank(lastFrom)), 0.94f,
                    scratchColor, 0f, 1f, 0.38f, 0f, false, 0);
            draw(quad, wx(Position.file(lastTo)), 0.012f, wz(Position.rank(lastTo)), 0.94f,
                    scratchColor, 0f, 1f, 0.38f, 0f, false, 0);
        }
        setColor(scratchColor, 0.96f, 0.76f, 0.16f);
        if (selected >= 0) draw(quad, wx(Position.file(selected)), 0.014f, wz(Position.rank(selected)), 0.94f,
                scratchColor, 0f, 1f, 0.48f, 0f, false, 0);
        setColor(scratchColor, 0.20f, 0.82f, 0.36f);
        for (int sq : hints) draw(quad, wx(Position.file(sq)), 0.014f, wz(Position.rank(sq)), 0.60f,
                scratchColor, 0f, 1f, 0.42f, 0f, false, 0);

        if (shadows) {
            GLES20.glUniform1f(uShadow, 1f);
            setColor(scratchColor, 0f, 0f, 0f);
            for (int s = 0; s < 128; s++) {
                if (!Position.valid(s) || board[s] == 0) continue;
                if (anim != null && skipAnimated(s)) continue;
                draw(shadow, wx(Position.file(s)), 0, wz(Position.rank(s)), 1f,
                        scratchColor, 0f, 1f, 0.26f, 0f, false, 0);
                draw(shadow, wx(Position.file(s)), 0, wz(Position.rank(s)), 0.62f,
                        scratchColor, 0f, 1f, 0.22f, 0f, false, 0);
            }
            GLES20.glUniform1f(uShadow, 0f);
        }
        GLES20.glDepthMask(true);

        // Coordinates on the board edge (textures generated locally with Canvas).
        if (texturesAvailable) {
            for (int f = 0; f < 8; f++) draw(quad, wx(f), 0.016f, 4.62f, 0.46f, WHITE, 0f, 1f, 0.9f, 0f, true, fileLabels[f]);
            for (int r = 0; r < 8; r++) draw(quad, -4.62f, 0.016f, wz(r), 0.46f, WHITE, 0f, 1f, 0.9f, 0f, true, rankLabels[r]);
        }

        float prog = 0f;
        if (anim != null) {
            prog = (System.currentTimeMillis() - anim.start) / 330f;
            if (prog >= 1f) { anim = null; prog = 0f; }
            else prog = prog * prog * (3f - 2f * prog);
        }
        for (int s = 0; s < 128; s++) {
            if (!Position.valid(s) || board[s] == 0) continue;
            if (anim != null && skipAnimated(s)) continue;
            drawPiece(board[s], wx(Position.file(s)), 0, wz(Position.rank(s)), 1f, set);
        }
        if (anim != null) {
            int type = anim.promo != 0 ? anim.promo : Position.type(anim.piece);
            float[] from = world(anim.from), to = world(anim.to);
            float x = from[0] + (to[0] - from[0]) * prog;
            float z = from[1] + (to[1] - from[1]) * prog;
            float y = 0.42f * (float) Math.sin(Math.PI * prog);
            drawPiece(anim.piece > 0 ? type : -type, x, y, z, 1f, set);
            if (anim.captured != 0 && anim.capSq != anim.to) {
                float[] cp = world(anim.capSq);
                drawPiece(anim.captured, cp[0], 0, cp[1], Math.max(0.01f, 1f - prog), set);
            }
            if (anim.castle) {
                float[] rf = world(anim.rookFrom), rt = world(anim.rookTo);
                drawPiece(anim.piece > 0 ? Position.ROOK : -Position.ROOK,
                        rf[0] + (rt[0] - rf[0]) * prog, 0, rf[1] + (rt[1] - rf[1]) * prog, 1f, set);
            }
        }
        GLES20.glDisable(GLES20.GL_BLEND);
        if (anim != null || cameraMoving) requestFrame.run();
    }

    private boolean skipAnimated(int s) {
        return s == anim.from || s == anim.to || s == anim.capSq
                || s == anim.rookFrom || s == anim.rookTo;
    }

    private static float wx(int file) { return file - 3.5f; }
    private static float wz(int rank) { return 3.5f - rank; }
    private static float[] world(int sq) { return new float[]{wx(Position.file(sq)), wz(Position.rank(sq))}; }

    /** Piece material: ivory/wood, pearl/stone or polished metal, with matching highlight. */
    private void drawPiece(int piece, float x, float y, float z, float scale, float[] set) {
        boolean white = piece > 0;
        int type = Position.type(piece);
        float rot = white ? 0f : 180f;
        float spec = pieceSet == 2 ? 0.72f : pieceSet == 1 ? 0.34f : 0.26f;
        float shine = pieceSet == 2 ? 32f : pieceSet == 1 ? 22f : 18f;
        if (!texturesAvailable) {
            setColor(scratchColor, white ? set[0] : set[3], white ? set[1] : set[4], white ? set[2] : set[5]);
            draw(pieces[type], x, y, z, scale, scratchColor, spec, shine, 1f, rot, false, 0);
        } else {
            draw(pieces[type], x, y, z, scale, WHITE, spec, shine, 1f, rot, true,
                    white ? pieceLightTex : pieceDarkTex);
        }
    }

    private static void setColor(float[] target, float r, float g, float b) {
        target[0] = r; target[1] = g; target[2] = b;
    }

    private float[] modelMatrix(float x, float y, float z, float ry, float scale) {
        Matrix.setIdentityM(modelScratch, 0);
        Matrix.translateM(modelScratch, 0, x, y, z);
        if (ry != 0) Matrix.rotateM(modelScratch, 0, ry, 0, 1, 0);
        if (scale != 1f) Matrix.scaleM(modelScratch, 0, scale, scale, scale);
        return modelScratch;
    }

    private void draw(Gpu g, float x, float y, float z, float scale, float[] color,
                      float spec, float shine, float alpha, float ry, boolean textured, int tex) {
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix(x, y, z, ry, scale), 0);
        GLES20.glUniform3f(uColor, color[0], color[1], color[2]);
        GLES20.glUniform1f(uAlpha, alpha);
        GLES20.glUniform1f(uShadow, 0f);
        GLES20.glUniform1f(uSpec, spec);
        GLES20.glUniform1f(uShine, shine);
        GLES20.glUniform1f(uUseTex, textured ? 1f : 0f);
        if (textured) GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        bindAndDraw(g);
    }

    private void bindAndDraw(Gpu g) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.vb);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.nb);
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glEnableVertexAttribArray(aNormal);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.ub);
        GLES20.glVertexAttribPointer(aUV, 2, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glEnableVertexAttribArray(aUV);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.ib);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, g.count, GLES20.GL_UNSIGNED_SHORT, 0);
    }

    private Gpu upload(Mesh m) {
        Gpu g = new Gpu();
        int[] buffers = new int[4];
        GLES20.glGenBuffers(4, buffers, 0);
        g.vb = buffers[0]; g.nb = buffers[1]; g.ub = buffers[2]; g.ib = buffers[3];
        bindBuffer(g.vb, floatBuffer(m.pos));
        bindBuffer(g.nb, floatBuffer(m.normal));
        bindBuffer(g.ub, floatBuffer(m.uv));
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.ib);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.index.length * 2,
                shortBuffer(m.index), GLES20.GL_STATIC_DRAW);
        g.count = m.index.length;
        return g;
    }
    private static void bindBuffer(int id, FloatBuffer b) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, b.capacity() * 4, b, GLES20.GL_STATIC_DRAW);
    }
    private static FloatBuffer floatBuffer(float[] a) {
        FloatBuffer b = ByteBuffer.allocateDirect(a.length * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(a); b.position(0); return b;
    }
    private static ShortBuffer shortBuffer(short[] a) {
        ShortBuffer b = ByteBuffer.allocateDirect(a.length * 2).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer();
        b.put(a); b.position(0); return b;
    }

    private static int createProgram(String vs, String fs) {
        int v = shader(GLES20.GL_VERTEX_SHADER, vs, "vertex");
        int f = shader(GLES20.GL_FRAGMENT_SHADER, fs, "fragment");
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f); GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        String log = GLES20.glGetProgramInfoLog(p);
        if (ok[0] == 0) {
            String message = "Program link failed\n" + log;
            Log.e(TAG, message, new IllegalStateException(message));
            throw new IllegalStateException(message);
        }
        Log.i(TAG, "Program linked OK (id=" + p + ")" + (log == null ? "" : " log=" + log));
        checkGlError("glLinkProgram");
        return p;
    }
    private static int shader(int type, String src, String name) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        String log = GLES20.glGetShaderInfoLog(s);
        if (ok[0] == 0) {
            String message = name + " shader compile failed\n" + log;
            Log.e(TAG, message, new IllegalStateException(message));
            throw new IllegalStateException(message);
        }
        Log.i(TAG, name + " shader compiled OK" + (log == null ? "" : " log=" + log));
        return s;
    }

    public int pick(float x, float y) {
        updateCamera();
        float nx = 2f * x / viewW - 1f, ny = 1f - 2f * y / viewH;
        unproject(nx, ny, -1f, pickNear);
        unproject(nx, ny, 1f, pickFar);
        float dx = pickFar[0]-pickNear[0], dy = pickFar[1]-pickNear[1], dz = pickFar[2]-pickNear[2];
        if (Math.abs(dy) < 0.00001f) return -1;
        float t = -pickNear[1] / dy;
        if (t <= 0) return -1;
        float hx = pickNear[0] + t*dx, hz = pickNear[2] + t*dz;
        int f = (int) Math.floor(hx + 4f), r = (int) Math.floor(4f - hz);
        if (f < 0 || f > 7 || r < 0 || r > 7) return -1;
        return Position.sq(f, r);
    }
    private void unproject(float x, float y, float z, float[] out) {
        vec4[0] = x; vec4[1] = y; vec4[2] = z; vec4[3] = 1f;
        Matrix.multiplyMV(vec4, 0, invVP, 0, vec4, 0);
        if (vec4[3] != 0) { out[0]=vec4[0]/vec4[3]; out[1]=vec4[1]/vec4[3]; out[2]=vec4[2]/vec4[3]; }
    }
}
