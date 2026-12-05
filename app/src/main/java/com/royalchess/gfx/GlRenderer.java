package com.royalchess.gfx;

import android.opengl.GLES20;
import android.opengl.GLES10;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

import com.royalchess.engine.Move;
import com.royalchess.engine.Position;
import com.royalchess.gfx.Geometry.Mesh;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** OpenGL ES 2.0 renderer: board, pieces, lighting, shadows, animations, free camera. */
public class GlRenderer implements GLSurfaceView.Renderer {
    private static final String VS =
        "attribute vec3 aPosition; attribute vec3 aNormal; attribute vec2 aUV;" +
        "uniform mat4 uProj, uView, uModel;" +
        "varying vec3 vNormal, vWorld; varying vec2 vUV;" +
        "void main(){ vec4 w = uModel * vec4(aPosition,1.0); vWorld=w.xyz;" +
        " vNormal = normalize((uModel*vec4(aNormal,0.0)).xyz); vUV=aUV;" +
        " gl_Position = uProj*uView*w; }";

    private static final String FS =
        "precision mediump float;" +
        "varying vec3 vNormal, vWorld; varying vec2 vUV;" +
        "uniform vec3 uColor, uCam, uLight;" +
        "uniform float uAlpha, uShadow, uSpec, uShine;" +
        "void main(){ if(uShadow > 0.5){ float d = length(vUV - vec2(0.5))*2.0;" +
        " float a = smoothstep(1.0, 0.05, d) * uAlpha; gl_FragColor = vec4(0.0,0.0,0.0,a); return; }" +
        " vec3 N=normalize(vNormal), L=normalize(uLight), V=normalize(uCam-vWorld);" +
        " float diff=max(dot(N,L),0.0); vec3 H=normalize(L+V);" +
        " float spec=pow(max(dot(N,H),0.0), uShine)*uSpec;" +
        " vec3 c=uColor*(0.32+0.68*diff)+vec3(spec);" +
        " gl_FragColor=vec4(c,uAlpha); }";

    private static final class Gpu {
        int vb, nb, ub, ib, count;
    }
    private static final class Anim {
        int from, to, piece, captured, capSq, promo;
        int rookFrom = -1, rookTo = -1;
        boolean castle, ep;
        long start;
    }

    private final Runnable requestFrame;
    private int program;
    private int aPos, aNormal, aUV;
    private int uProj, uView, uModel, uColor, uCam, uLight, uAlpha, uShadow, uSpec, uShine;
    private Gpu[] pieces;
    private Gpu squaresLight, squaresDark, base, frame, floor, shadow, highlight, hint, select;
    private final int[] board = new int[128];
    private final float[] proj = new float[16], view = new float[16], vp = new float[16], invVP = new float[16];
    private final float[] eye = new float[3];
    private int viewW = 1, viewH = 1;
    private int selected = -1, lastFrom = -1, lastTo = -1;
    private int[] hints = new int[0];
    private Anim anim;
    private float azimuth = 0f, elevation = 0.66f, distance = 12f;
    private float targetAz = 0f, targetEl = 0.66f, targetDist = 12f;
    private boolean shadows = true, cameraMoving = false;
    private int quality = 1, builtQuality = -1, theme = 0, pieceSet = 0;

    private static final float[][] THEMES = {
        {0.80f,0.64f,0.42f, 0.33f,0.21f,0.12f, 0.20f,0.11f,0.06f, 0.045f,0.04f,0.035f},
        {0.88f,0.87f,0.83f, 0.22f,0.26f,0.32f, 0.11f,0.13f,0.17f, 0.04f,0.05f,0.07f},
        {0.18f,0.34f,0.42f, 0.05f,0.11f,0.17f, 0.02f,0.05f,0.08f, 0.01f,0.02f,0.03f}
    };
    private static final float[][] SETS = {
        {0.94f,0.90f,0.79f, 0.17f,0.14f,0.12f},
        {0.91f,0.93f,0.96f, 0.07f,0.08f,0.11f},
        {0.96f,0.81f,0.46f, 0.46f,0.13f,0.10f}
    };

    public GlRenderer(Runnable requestFrame) { this.requestFrame = requestFrame; }

    public void setPosition(Position p) {
        System.arraycopy(p.board, 0, board, 0, 128);
    }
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
        else { targetAz = 0f; targetEl = 0.32f; targetDist = 8.5f; }
    }
    public void rotate(float dx, float dy) {
        targetAz -= dx * 0.008f;
        targetEl = clamp(targetEl + dy * 0.006f, 0.10f, 1.52f);
    }
    public void zoom(float factor) { targetDist = clamp(targetDist * factor, 5.5f, 19f); }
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

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.02f, 0.025f, 0.035f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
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
        uAlpha = GLES20.glGetUniformLocation(program, "uAlpha");
        uShadow = GLES20.glGetUniformLocation(program, "uShadow");
        uSpec = GLES20.glGetUniformLocation(program, "uSpec");
        uShine = GLES20.glGetUniformLocation(program, "uShine");
        buildMeshes();
    }

    private void buildMeshes() {
        builtQuality = quality;
        pieces = new Gpu[7];
        Mesh[] built = Geometry.buildPieces(quality);
        for (int i = 1; i <= 6; i++) pieces[i] = upload(built[i]);
        squaresLight = upload(Geometry.squareMesh(0f, 0.06f));
        squaresDark = squaresLight;
        highlight = upload(Geometry.squareMesh(0.008f, 0.008f));
        hint = highlight;
        select = highlight;
        base = upload(Geometry.placed(Geometry.box(9.7f, 0.30f, 9.7f), 0, -0.22f, 0, 0, 0, 1));
        frame = upload(Geometry.merge(
            Geometry.placed(Geometry.box(9.9f, 0.09f, 0.20f), 0, 0.02f, 4.85f, 0, 0, 1),
            Geometry.placed(Geometry.box(9.9f, 0.09f, 0.20f), 0, 0.02f, -4.85f, 0, 0, 1),
            Geometry.placed(Geometry.box(0.20f, 0.09f, 9.9f), 4.85f, 0.02f, 0, 0, 0, 1),
            Geometry.placed(Geometry.box(0.20f, 0.09f, 9.9f), -4.85f, 0.02f, 0, 0, 0, 1)));
        floor = upload(Geometry.placed(Geometry.box(40f, 0.1f, 40f), 0, -0.42f, 0, 0, 0, 1));
        shadow = upload(Geometry.shadowMesh());
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        viewW = Math.max(1, w); viewH = Math.max(1, h);
        GLES20.glViewport(0, 0, viewW, viewH);
        Matrix.perspectiveM(proj, 0, 45f, (float) viewW / viewH, 0.1f, 100f);
    }

    private void updateCamera() {
        float da = targetAz - azimuth, de = targetEl - elevation, dd = targetDist - distance;
        cameraMoving = Math.abs(da) > 0.002f || Math.abs(de) > 0.002f || Math.abs(dd) > 0.01f;
        if (cameraMoving) {
            azimuth += da * 0.18f; elevation += de * 0.18f; distance += dd * 0.18f;
        }
        eye[0] = distance * (float) Math.cos(elevation) * (float) Math.sin(azimuth);
        eye[1] = distance * (float) Math.sin(elevation);
        eye[2] = distance * (float) Math.cos(elevation) * (float) Math.cos(azimuth);
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], 0, 0, 0, 0, 1, 0);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        Matrix.invertM(invVP, 0, vp, 0);
    }

    @Override public void onDrawFrame(GL10 gl) {
        if (pieces != null && builtQuality != quality) buildMeshes();
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        updateCamera();
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uProj, 1, false, proj, 0);
        GLES20.glUniformMatrix4fv(uView, 1, false, view, 0);
        GLES20.glUniform3f(uCam, eye[0], eye[1], eye[2]);
        GLES20.glUniform3f(uLight, 0.35f, 0.92f, 0.40f);
        float[] t = THEMES[Math.max(0, Math.min(2, theme))];
        float[] set = SETS[Math.max(0, Math.min(2, pieceSet))];

        draw(base, 0, 0, 0, 1, t, 0.16f, 12f, 1f, 0, 0, 0);
        draw(floor, 0, 0, 0, 1, new float[]{t[9],t[10],t[11]}, 0.05f, 8f, 1f, 0, 0, 0);
        draw(frame, 0, 0, 0, 1, new float[]{t[6],t[7],t[8]}, 0.55f, 25f, 1f, 0, 0, 0);
        for (int r = 0; r < 8; r++) for (int f = 0; f < 8; f++) {
            int sq = Position.sq(f, r);
            float[] c = ((f + r) % 2 == 0) ? new float[]{t[3],t[4],t[5]} : new float[]{t[0],t[1],t[2]};
            draw(squaresDark, wx(f), 0, wz(r), 1, c, 0.10f, 18f, 1f, 0, 0, 0);
        }

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        if (lastFrom >= 0) {
            draw(highlight, wx(Position.file(lastFrom)), 0, wz(Position.rank(lastFrom)), 1,
                    new float[]{0.15f,0.55f,0.75f}, 0f, 1f, 0.42f, 0, 0, 0);
            draw(highlight, wx(Position.file(lastTo)), 0, wz(Position.rank(lastTo)), 1,
                    new float[]{0.15f,0.55f,0.75f}, 0f, 1f, 0.42f, 0, 0, 0);
        }
        if (selected >= 0) draw(select, wx(Position.file(selected)), 0, wz(Position.rank(selected)), 1,
                new float[]{0.95f,0.75f,0.15f}, 0f, 1f, 0.5f, 0, 0, 0);
        for (int sq : hints) draw(hint, wx(Position.file(sq)), 0, wz(Position.rank(sq)), 1,
                new float[]{0.20f,0.80f,0.35f}, 0f, 1f, 0.38f, 0, 0, 0);
        GLES20.glDepthMask(true);

        if (shadows) {
            GLES20.glDepthMask(false);
            GLES20.glUniform1f(uShadow, 1f);
            for (int s = 0; s < 128; s++) {
                if (!Position.valid(s) || board[s] == 0) continue;
                if (anim != null && (s == anim.from || s == anim.to || s == anim.capSq
                        || s == anim.rookFrom || s == anim.rookTo)) continue;
                float[] model = modelMatrix(wx(Position.file(s)), 0, wz(Position.rank(s)), 0, 1f);
                GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
                GLES20.glUniform3f(uColor, 0, 0, 0);
                GLES20.glUniform1f(uAlpha, 0.30f);
                bindAndDraw(shadow);
            }
            GLES20.glUniform1f(uShadow, 0f);
            GLES20.glDepthMask(true);
        }
        GLES20.glDisable(GLES20.GL_BLEND);

        float prog = 0f;
        if (anim != null) {
            prog = (System.currentTimeMillis() - anim.start) / 330f;
            if (prog >= 1f) { anim = null; prog = 0f; }
            else prog = prog * prog * (3f - 2f * prog);
        }
        for (int s = 0; s < 128; s++) {
            if (!Position.valid(s) || board[s] == 0) continue;
            if (anim != null && (s == anim.from || s == anim.to || s == anim.capSq
                    || s == anim.rookFrom || s == anim.rookTo)) continue;
            drawPiece(board[s], wx(Position.file(s)), 0, wz(Position.rank(s)), 1f, set);
        }
        if (anim != null) {
            int type = anim.promo != 0 ? anim.promo : Position.type(anim.piece);
            float[] from = world(anim.from), to = world(anim.to);
            float x = from[0] + (to[0] - from[0]) * prog;
            float z = from[1] + (to[1] - from[1]) * prog;
            float y = 0.45f * (float) Math.sin(Math.PI * prog);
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
        if (anim != null || cameraMoving) requestFrame.run();
    }

    private static float wx(int file) { return file - 3.5f; }
    private static float wz(int rank) { return 3.5f - rank; }
    private static float[] world(int sq) { return new float[]{wx(Position.file(sq)), wz(Position.rank(sq))}; }

    private void drawPiece(int piece, float x, float y, float z, float scale, float[] set) {
        boolean white = piece > 0;
        int type = Position.type(piece);
        float rot = white ? 0f : 180f;
        float[] color = white ? new float[]{set[0],set[1],set[2]} : new float[]{set[3],set[4],set[5]};
        draw(pieces[type], x, y, z, scale, color, 0.45f, 28f, 1f, rot, 0, 0);
    }

    private float[] modelMatrix(float x, float y, float z, float ry, float scale) {
        float[] m = new float[16];
        Matrix.setIdentityM(m, 0);
        Matrix.translateM(m, 0, x, y, z);
        if (ry != 0) Matrix.rotateM(m, 0, ry, 0, 1, 0);
        if (scale != 1f) Matrix.scaleM(m, 0, scale, scale, scale);
        return m;
    }

    private void draw(Gpu g, float x, float y, float z, float scale, float[] color,
                      float spec, float shine, float alpha, float ry, int unused, int unused2) {
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix(x, y, z, ry, scale), 0);
        GLES20.glUniform3f(uColor, color[0], color[1], color[2]);
        GLES20.glUniform1f(uAlpha, alpha);
        GLES20.glUniform1f(uShadow, 0f);
        GLES20.glUniform1f(uSpec, spec);
        GLES20.glUniform1f(uShine, shine);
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
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.index.length * 2, shortBuffer(m.index), GLES20.GL_STATIC_DRAW);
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
        int v = shader(GLES20.GL_VERTEX_SHADER, vs), f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f); GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("Shader link: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }
    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("Shader compile: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    /** Converts a touch position to a board square, or -1 when the ray misses the board. */
    public int pick(float x, float y) {
        updateCamera();
        float nx = 2f * x / viewW - 1f, ny = 1f - 2f * y / viewH;
        float[] a = unproject(nx, ny, -1f), b = unproject(nx, ny, 1f);
        float dx = b[0]-a[0], dy = b[1]-a[1], dz = b[2]-a[2];
        if (Math.abs(dy) < 0.00001f) return -1;
        float t = -a[1] / dy;
        if (t <= 0) return -1;
        float hx = a[0] + t*dx, hz = a[2] + t*dz;
        int f = (int) Math.floor(hx + 4f), r = (int) Math.floor(4f - hz);
        if (f < 0 || f > 7 || r < 0 || r > 7) return -1;
        return Position.sq(f, r);
    }
    private float[] unproject(float x, float y, float z) {
        float[] v = {x, y, z, 1f};
        Matrix.multiplyMV(v, 0, invVP, 0, v, 0);
        if (v[3] != 0) { v[0]/=v[3]; v[1]/=v[3]; v[2]/=v[3]; }
        return new float[]{v[0], v[1], v[2]};
    }
}
