package playground.gfx;

import static org.lwjgl.opengl.GL33C.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** A linked GLSL program loaded from /shaders on the classpath. */
public final class Shader {
    public final int id;
    private final Map<String, Integer> uniforms = new HashMap<>();

    public Shader(String vert, String frag) {
        int vs = compile(GL_VERTEX_SHADER, load(vert), vert);
        int fs = compile(GL_FRAGMENT_SHADER, load(frag), frag);
        id = glCreateProgram();
        glAttachShader(id, vs);
        glAttachShader(id, fs);
        glLinkProgram(id);
        if (glGetProgrami(id, GL_LINK_STATUS) == GL_FALSE) {
            throw new IllegalStateException("Link failed (" + vert + " + " + frag + "): " + glGetProgramInfoLog(id));
        }
        glDeleteShader(vs);
        glDeleteShader(fs);
    }

    static String load(String name) {
        try (InputStream in = Shader.class.getResourceAsStream("/shaders/" + name)) {
            if (in == null) throw new IllegalStateException("Missing shader " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int compile(int type, String src, String name) {
        int s = glCreateShader(type);
        glShaderSource(s, src);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) == GL_FALSE) {
            throw new IllegalStateException("Compile failed (" + name + "): " + glGetShaderInfoLog(s));
        }
        return s;
    }

    public Shader use() {
        glUseProgram(id);
        return this;
    }

    private int loc(String name) {
        return uniforms.computeIfAbsent(name, n -> glGetUniformLocation(id, n));
    }

    public Shader set(String name, float x) {
        glUniform1f(loc(name), x);
        return this;
    }

    public Shader set(String name, float x, float y) {
        glUniform2f(loc(name), x, y);
        return this;
    }

    public Shader set(String name, float x, float y, float z, float w) {
        glUniform4f(loc(name), x, y, z, w);
        return this;
    }

    public Shader seti(String name, int x) {
        glUniform1i(loc(name), x);
        return this;
    }
}
