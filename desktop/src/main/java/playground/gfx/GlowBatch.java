package playground.gfx;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * Instanced signed-distance capsules: every line, dot, particle and halo on the board is one instance.
 * Each instance is a segment with a solid core radius plus an exponential glow falloff, so neon strokes
 * stay crisp at any zoom and bloom naturally in the HDR buffer.
 */
public final class GlowBatch implements AutoCloseable {
    private static final int FLOATS = 12;
    private static final int MAX = 1 << 16;

    private final Shader shader = new Shader("capsule.vert", "capsule.frag");
    private final int vao = glGenVertexArrays();
    private final int quad = glGenBuffers();
    private final int inst = glGenBuffers();
    private final FloatBuffer buf = MemoryUtil.memAllocFloat(MAX * FLOATS);
    private int count;

    public GlowBatch() {
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, quad);
        glBufferData(GL_ARRAY_BUFFER, new float[]{-1, -1, 1, -1, -1, 1, 1, 1}, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0);
        glBindBuffer(GL_ARRAY_BUFFER, inst);
        glBufferData(GL_ARRAY_BUFFER, (long) MAX * FLOATS * 4, GL_STREAM_DRAW);
        int stride = FLOATS * 4;
        for (int i = 0; i < 3; i++) {
            glEnableVertexAttribArray(1 + i);
            glVertexAttribPointer(1 + i, 4, GL_FLOAT, false, stride, (long) i * 16);
            glVertexAttribDivisor(1 + i, 1);
        }
        glBindVertexArray(0);
    }

    /**
     * Queue a capsule from (x0,y0) to (x1,y1) in world units. Color is linear HDR (values above 1 bloom).
     * {@code glow} is the halo width in world units; {@code haloGain} scales halo brightness relative to the core.
     */
    public void seg(float x0, float y0, float x1, float y1, float radius, float r, float g, float b, float a, float glow,
                    float haloGain) {
        if (count >= MAX) return;
        buf.put(x0).put(y0).put(x1).put(y1).put(r).put(g).put(b).put(a).put(radius).put(glow).put(haloGain).put(0);
        count++;
    }

    public void dot(float x, float y, float radius, float r, float g, float b, float a, float glow, float haloGain) {
        seg(x, y, x, y, radius, r, g, b, a, glow, haloGain);
    }

    /** Draw queued instances with the given view (world→NDC: ndc = (p - center) * scale). */
    public void flush(float cx, float cy, float sx, float sy, float pxPerUnit, boolean additive) {
        if (count == 0) return;
        buf.flip();
        glBindBuffer(GL_ARRAY_BUFFER, inst);
        glBufferSubData(GL_ARRAY_BUFFER, 0, buf);
        glEnable(GL_BLEND);
        if (additive) glBlendFunc(GL_SRC_ALPHA, GL_ONE);
        else glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        shader.use().set("uView", cx, cy, sx, sy).set("uPx", pxPerUnit);
        glBindVertexArray(vao);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
        glBindVertexArray(0);
        buf.clear();
        count = 0;
    }

    @Override
    public void close() {
        MemoryUtil.memFree(buf);
        glDeleteBuffers(quad);
        glDeleteBuffers(inst);
        glDeleteVertexArrays(vao);
        glDeleteProgram(shader.id);
    }
}
