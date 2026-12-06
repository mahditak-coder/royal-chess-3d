package com.royalchess.tests;

import com.royalchess.gfx.ShaderSources;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;

/** Independent GLSL ES 1.00 audit: source checks + real glslangValidator compile/link. */
public class ShaderTests {
    private static int passed = 0, failed = 0;
    private static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name + (detail.isEmpty() ? "" : " | " + detail)); }
        else { failed++; System.out.println("FAIL " + name + " | " + detail); }
    }

    public static void main(String[] args) {
        String vs = ShaderSources.VS, fs = ShaderSources.FS;

        check("FS uses vec4 color base", fs.contains("vec4 colorBase = vec4(uColor, 1.0)"), "type fix present");
        check("FS has no vec3/vec4 mix operand", !fs.contains("mix(uColor"), "no raw vec3 mix");
        check("FS fragment precision", fs.contains("precision mediump float;"), "precision declared");
        check("FS gl_FragColor is vec4", fs.contains("gl_FragColor = vec4("), "output type");

        for (String v : ShaderSources.VARYINGS) {
            check("varying " + v + " in VS", vs.contains("varying") && vs.contains(v), "declared");
            check("varying " + v + " in FS", fs.contains("varying") && fs.contains(v), "declared");
        }
        for (String a : ShaderSources.ATTRIBUTES)
            check("attribute " + a, vs.contains("attribute") && vs.contains(a), "declared");
        for (String u : ShaderSources.UNIFORMS)
            check("uniform " + u, (vs + fs).contains(u), "declared");

        File dir = new File("/data/data/com.termux/files/usr/tmp/opencode/shader_test");
        dir.mkdirs();
        File vert = new File(dir, "royal.vert"), frag = new File(dir, "royal.frag");
        write(vert, "#version 100\n" + vs);
        write(frag, "#version 100\n" + fs);

        int vCompile = run("glslangValidator", "-S", "vert", vert.getAbsolutePath());
        check("vertex shader compile", vCompile == 0, "glslangValidator exit=" + vCompile);
        int fCompile = run("glslangValidator", "-S", "frag", frag.getAbsolutePath());
        check("fragment shader compile", fCompile == 0, "glslangValidator exit=" + fCompile);

        int linked = run("glslangValidator", "-l", vert.getAbsolutePath(), frag.getAbsolutePath());
        check("program link (offline)", linked == 0, "glslangValidator exit=" + linked);

        System.out.println("SHADER passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }

    private static void write(File f, String content) {
        try (BufferedWriter w = new BufferedWriter(new FileWriter(f))) { w.write(content); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private static int run(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output = new String(readAll(p.getInputStream()), "UTF-8");
            int code = p.waitFor();
            if (code != 0) System.out.println("glslang output:\n" + output);
            return code;
        } catch (Exception e) { System.out.println("glslang unavailable: " + e); return 99; }
    }
    private static byte[] readAll(java.io.InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
