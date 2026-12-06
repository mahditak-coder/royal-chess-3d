package com.royalchess.gfx;

import android.opengl.Matrix;

/** Procedural mesh generation: no external models, textures or licensed assets. */
public final class Geometry {
    public static final class Mesh {
        public final float[] pos, normal, uv;
        public final short[] index;
        Mesh(float[] p, float[] n, float[] u, short[] i) { pos = p; normal = n; uv = u; index = i; }
    }

    private Geometry() {}

    private static float[] arr(int n) { return new float[n]; }

    /** Surface of revolution around Y from a {radius, y} profile. */
    public static Mesh lathe(float[][] profile, int sides) {
        int rings = profile.length;
        int verts = rings * (sides + 1);
        float[] p = arr(verts * 3), n = arr(verts * 3), uv = arr(verts * 2);
        for (int j = 0; j < rings; j++) {
            float r0 = profile[Math.max(0, j - 1)][0], y0 = profile[Math.max(0, j - 1)][1];
            float r1 = profile[Math.min(rings - 1, j + 1)][0], y1 = profile[Math.min(rings - 1, j + 1)][1];
            float dr = r1 - r0, dy = y1 - y0;
            float len = (float) Math.sqrt(dr * dr + dy * dy);
            if (len < 0.0001f) { dr = 0; dy = 1; len = 1; }
            for (int i = 0; i <= sides; i++) {
                float a = (float) (2.0 * Math.PI * i / sides);
                float c = (float) Math.cos(a), s = (float) Math.sin(a);
                int k = j * (sides + 1) + i;
                p[k * 3] = profile[j][0] * c;
                p[k * 3 + 1] = profile[j][1];
                p[k * 3 + 2] = profile[j][0] * s;
                n[k * 3] = dy * c / len;
                n[k * 3 + 1] = -dr / len;
                n[k * 3 + 2] = dy * s / len;
                uv[k * 2] = (float) i / sides;
                uv[k * 2 + 1] = (float) j / (rings - 1);
            }
        }
        short[] idx = new short[(rings - 1) * sides * 6];
        int o = 0;
        for (int j = 0; j < rings - 1; j++) {
            for (int i = 0; i < sides; i++) {
                int a = j * (sides + 1) + i, b = a + 1, c = a + sides + 1, d = c + 1;
                idx[o++] = (short) a; idx[o++] = (short) c; idx[o++] = (short) b;
                idx[o++] = (short) b; idx[o++] = (short) c; idx[o++] = (short) d;
            }
        }
        return new Mesh(p, n, uv, idx);
    }

    public static Mesh box(float sx, float sy, float sz) {
        float x = sx / 2, y = sy / 2, z = sz / 2;
        float[][] faces = {
            { x,-y, z,  x, y, z,  x, y,-z,  x,-y,-z,  1,0,0},
            {-x,-y,-z, -x, y,-z, -x, y, z, -x,-y, z, -1,0,0},
            {-x, y, z, -x, y,-z,  x, y,-z,  x, y, z,  0,1,0},
            {-x,-y,-z, -x,-y, z,  x,-y, z,  x,-y,-z,  0,-1,0},
            {-x,-y, z, -x, y, z,  x, y, z,  x,-y, z,  0,0,1},
            { x,-y,-z,  x, y,-z, -x, y,-z, -x,-y,-z,  0,0,-1}
        };
        float[] p = arr(24 * 3), n = arr(24 * 3), uv = arr(24 * 2);
        short[] idx = new short[36];
        int o = 0;
        for (int f = 0; f < 6; f++) {
            float[] q = faces[f];
            for (int v = 0; v < 4; v++) {
                int k = (f * 4 + v) * 3;
                p[k] = q[v * 3]; p[k + 1] = q[v * 3 + 1]; p[k + 2] = q[v * 3 + 2];
                n[k] = q[12]; n[k + 1] = q[13]; n[k + 2] = q[14];
                uv[(f * 4 + v) * 2] = (v == 1 || v == 2) ? 1 : 0;
                uv[(f * 4 + v) * 2 + 1] = (v >= 2) ? 1 : 0;
            }
            int st = f * 4;
            idx[o++] = (short) st; idx[o++] = (short) (st + 1); idx[o++] = (short) (st + 2);
            idx[o++] = (short) st; idx[o++] = (short) (st + 2); idx[o++] = (short) (st + 3);
        }
        return new Mesh(p, n, uv, idx);
    }

    public static Mesh sphere(float r, int sides) {
        float[][] prof = new float[sides / 2 + 1][2];
        for (int i = 0; i < prof.length; i++) {
            float a = (float) (Math.PI * i / (prof.length - 1));
            prof[i][0] = r * (float) Math.sin(a);
            prof[i][1] = r * (float) Math.cos(a);
        }
        return lathe(prof, sides);
    }

    public static Mesh transform(Mesh m, float[] mat) {
        float[] p = new float[m.pos.length], n = new float[m.normal.length];
        float[] v = new float[4];
        for (int i = 0; i < p.length / 3; i++) {
            v[0] = m.pos[i * 3]; v[1] = m.pos[i * 3 + 1]; v[2] = m.pos[i * 3 + 2]; v[3] = 1;
            Matrix.multiplyMV(v, 0, mat, 0, v, 0);
            p[i * 3] = v[0]; p[i * 3 + 1] = v[1]; p[i * 3 + 2] = v[2];
            v[0] = m.normal[i * 3]; v[1] = m.normal[i * 3 + 1]; v[2] = m.normal[i * 3 + 2]; v[3] = 0;
            Matrix.multiplyMV(v, 0, mat, 0, v, 0);
            float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            if (l > 0.0001f) { v[0] /= l; v[1] /= l; v[2] /= l; }
            n[i * 3] = v[0]; n[i * 3 + 1] = v[1]; n[i * 3 + 2] = v[2];
        }
        return new Mesh(p, n, m.uv, m.index);
    }

    public static Mesh placed(Mesh m, float x, float y, float z, float rx, float ry, float scale) {
        float[] mat = new float[16];
        Matrix.setIdentityM(mat, 0);
        Matrix.translateM(mat, 0, x, y, z);
        Matrix.rotateM(mat, 0, rx, 1, 0, 0);
        Matrix.rotateM(mat, 0, ry, 0, 1, 0);
        Matrix.scaleM(mat, 0, scale, scale, scale);
        return transform(m, mat);
    }

    public static Mesh merge(Mesh... parts) {
        int vc = 0, ic = 0;
        for (Mesh m : parts) { vc += m.pos.length / 3; ic += m.index.length; }
        float[] p = arr(vc * 3), n = arr(vc * 3), uv = arr(vc * 2);
        short[] idx = new short[ic];
        int vo = 0, io = 0;
        for (Mesh m : parts) {
            System.arraycopy(m.pos, 0, p, vo * 3, m.pos.length);
            System.arraycopy(m.normal, 0, n, vo * 3, m.normal.length);
            System.arraycopy(m.uv, 0, uv, vo * 2, m.uv.length);
            for (short s : m.index) idx[io++] = (short) (s + vo);
            vo += m.pos.length / 3;
        }
        return new Mesh(p, n, uv, idx);
    }

    /** Bevelled foot and collar shared by all pieces. */
    private static Mesh base(int sides, float height) {
        return lathe(new float[][] {
            {0,0}, {0.27f,0}, {0.33f,0.025f}, {0.34f,0.055f}, {0.31f,0.085f},
            {0.22f,0.12f}, {0.18f,0.16f}, {0.165f,0.22f}, {0.16f,height - 0.03f}, {0.19f,height}
        }, sides);
    }

    /** index 0 unused; PAWN=1 ... KING=6 */
    public static Mesh[] buildPieces(int quality) {
        int s = quality == 0 ? 14 : 24;
        Mesh[] out = new Mesh[7];

        out[1] = merge(base(s, 0.42f),
                lathe(new float[][] {{0.16f,0.40f},{0.11f,0.50f},{0.17f,0.58f}}, s),
                placed(sphere(0.16f, s), 0, 0.67f, 0, 0, 0, 1f));

        out[2] = merge(base(s, 0.56f),
                lathe(new float[][] {{0.17f,0.54f},{0.21f,0.70f},{0.17f,0.82f}}, s),
                placed(box(0.25f,0.34f,0.22f), 0, 0.97f, 0.07f, -26, 0, 1f),
                placed(box(0.20f,0.14f,0.31f), 0, 1.03f, 0.28f, -8, 0, 1f),
                placed(box(0.07f,0.13f,0.07f), -0.10f, 1.14f, 0.04f, -26, 0, 1f),
                placed(box(0.07f,0.13f,0.07f),  0.10f, 1.14f, 0.04f, -26, 0, 1f),
                placed(box(0.10f,0.10f,0.26f), 0, 0.96f, -0.16f, -35, 0, 1f));

        out[3] = merge(base(s, 0.62f),
                lathe(new float[][] {{0.16f,0.60f},{0.24f,0.72f},{0.20f,0.84f},{0.27f,0.96f},{0.12f,1.10f},{0,1.20f}}, s),
                placed(sphere(0.075f, s), 0, 1.22f, 0, 0, 0, 1f));

        Mesh rook = merge(base(s, 0.76f),
                lathe(new float[][] {{0.17f,0.74f},{0.21f,0.88f},{0.28f,0.98f},{0.32f,1.05f},{0.32f,1.18f}}, s));
        for (int i = 0; i < 6; i++) {
            double a = 2 * Math.PI * i / 6;
            rook = merge(rook, placed(box(0.13f,0.15f,0.13f),
                    (float) (0.245 * Math.cos(a)), 1.23f, (float) (0.245 * Math.sin(a)), 0, 0, 1f));
        }
        out[4] = rook;

        Mesh queen = merge(base(s, 0.74f),
                lathe(new float[][] {{0.17f,0.72f},{0.24f,0.84f},{0.21f,0.96f},{0.29f,1.06f},{0.15f,1.12f}}, s),
                placed(sphere(0.10f, s), 0, 1.22f, 0, 0, 0, 1f));
        for (int i = 0; i < 8; i++) {
            double a = 2 * Math.PI * i / 8;
            queen = merge(queen, placed(sphere(0.065f, s),
                    (float) (0.26 * Math.cos(a)), 1.16f, (float) (0.26 * Math.sin(a)), 0, 0, 1f));
        }
        out[5] = queen;

        out[6] = merge(base(s, 0.80f),
                lathe(new float[][] {{0.18f,0.78f},{0.26f,0.92f},{0.23f,1.08f},{0.28f,1.18f},{0.19f,1.24f}}, s),
                lathe(new float[][] {{0.22f,1.22f},{0.27f,1.30f},{0.16f,1.34f}}, s),
                placed(box(0.10f,0.32f,0.10f), 0, 1.50f, 0, 0, 0, 1f),
                placed(box(0.26f,0.10f,0.10f), 0, 1.54f, 0, 0, 0, 1f));

        return out;
    }

    public static Mesh squareMesh(float top, float thickness) {
        return placed(box(1f, thickness, 1f), 0, top - thickness / 2, 0, 0, 0, 1f);
    }

    /** Horizontal quad with 0..1 UV, used for shadows and text labels. */
    public static Mesh quadMesh(float size, float y) {
        float h = size / 2;
        float[] p = {-h,y,-h, h,y,-h, h,y,h, -h,y,h};
        float[] n = {0,1,0, 0,1,0, 0,1,0, 0,1,0};
        float[] uv = {0,0, 1,0, 1,1, 0,1};
        return new Mesh(p, n, uv, new short[]{0,1,2, 0,2,3});
    }

    public static Mesh shadowMesh() { return quadMesh(0.92f, 0.002f); }
}
