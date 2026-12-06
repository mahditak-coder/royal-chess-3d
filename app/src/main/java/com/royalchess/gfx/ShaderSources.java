package com.royalchess.gfx;

/** GLSL ES 1.00 sources kept free of Android dependencies so JVM tests can audit them. */
public final class ShaderSources {
    private ShaderSources() {}

    public static final String VS =
        "attribute vec3 aPosition;\n" +
        "attribute vec3 aNormal;\n" +
        "attribute vec2 aUV;\n" +
        "uniform mat4 uProj;\n" +
        "uniform mat4 uView;\n" +
        "uniform mat4 uModel;\n" +
        "varying vec3 vNormal;\n" +
        "varying vec3 vWorld;\n" +
        "varying vec2 vUV;\n" +
        "void main() {\n" +
        "  vec4 world = uModel * vec4(aPosition, 1.0);\n" +
        "  vWorld = world.xyz;\n" +
        "  vNormal = normalize((uModel * vec4(aNormal, 0.0)).xyz);\n" +
        "  vUV = aUV;\n" +
        "  gl_Position = uProj * uView * world;\n" +
        "}\n";

    public static final String FS =
        "precision mediump float;\n" +
        "varying vec3 vNormal;\n" +
        "varying vec3 vWorld;\n" +
        "varying vec2 vUV;\n" +
        "uniform vec3 uColor;\n" +
        "uniform vec3 uCam;\n" +
        "uniform vec3 uLight;\n" +
        "uniform vec3 uFill;\n" +
        "uniform float uAlpha;\n" +
        "uniform float uShadow;\n" +
        "uniform float uSpec;\n" +
        "uniform float uShine;\n" +
        "uniform float uUseTex;\n" +
        "uniform sampler2D uTex;\n" +
        "void main() {\n" +
        "  if (uShadow > 0.5) {\n" +
        "    float d = length(vUV - vec2(0.5)) * 2.0;\n" +
        "    float a = (1.0 - smoothstep(0.12, 1.0, d)) * uAlpha;\n" +
        "    gl_FragColor = vec4(0.0, 0.0, 0.0, a);\n" +
        "    return;\n" +
        "  }\n" +
        "  vec4 texel = texture2D(uTex, vUV);\n" +
        "  vec4 colorBase = vec4(uColor, 1.0);\n" +
        "  vec4 base = mix(colorBase, colorBase * texel, uUseTex);\n" +
        "  vec3 N = normalize(vNormal);\n" +
        "  vec3 V = normalize(uCam - vWorld);\n" +
        "  vec3 L = normalize(uLight);\n" +
        "  vec3 F = normalize(uFill);\n" +
        "  float dk = max(dot(N, L), 0.0);\n" +
        "  float df = max(dot(N, F), 0.0);\n" +
        "  vec3 H = normalize(L + V);\n" +
        "  float spec = pow(max(dot(N, H), 0.0), uShine) * uSpec;\n" +
        "  float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.22;\n" +
        "  vec3 lit = base.rgb * (0.30 + 0.62 * dk + 0.16 * df + rim) + vec3(spec);\n" +
        "  gl_FragColor = vec4(lit, base.a * uAlpha);\n" +
        "}\n";

    public static final String[] ATTRIBUTES = {"aPosition", "aNormal", "aUV"};
    public static final String[] UNIFORMS = {"uProj", "uView", "uModel", "uColor", "uCam",
            "uLight", "uFill", "uAlpha", "uShadow", "uSpec", "uShine", "uUseTex", "uTex"};
    public static final String[] VARYINGS = {"vNormal", "vWorld", "vUV"};
}
