package playground.gfx;

import static org.lwjgl.opengl.GL33C.*;

/**
 * HDR scene buffer plus a mip-chain bloom and a final composite (ACES tonemap, heat shimmer, vignette,
 * chromatic fringe, grain). A separate low-res heat buffer holds where hot parts are, used to wobble the
 * image above them.
 */
public final class PostFx implements AutoCloseable {
    private static final int LEVELS = 6;

    private final Shader bg = new Shader("fullscreen.vert", "background.frag");
    private final Shader down = new Shader("fullscreen.vert", "bloom_down.frag");
    private final Shader up = new Shader("fullscreen.vert", "bloom_up.frag");
    private final Shader composite = new Shader("fullscreen.vert", "composite.frag");
    private final int vao = glGenVertexArrays();

    private int width;
    private int height;
    private final Target scene = new Target();
    private final Target heat = new Target();
    private final Target[] mips = new Target[LEVELS];

    private static final class Target {
        int fbo;
        int tex;
        int w;
        int h;

        void create(int w, int h, int format) {
            destroy();
            this.w = Math.max(1, w);
            this.h = Math.max(1, h);
            tex = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, tex);
            glTexImage2D(GL_TEXTURE_2D, 0, format, this.w, this.h, 0, GL_RGBA, GL_FLOAT, 0);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            fbo = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete framebuffer " + this.w + "x" + this.h);
            }
        }

        void bind() {
            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glViewport(0, 0, w, h);
        }

        void destroy() {
            if (fbo != 0) glDeleteFramebuffers(fbo);
            if (tex != 0) glDeleteTextures(tex);
            fbo = tex = 0;
        }
    }

    public PostFx() {
        for (int i = 0; i < LEVELS; i++) mips[i] = new Target();
    }

    public void resize(int w, int h) {
        if (w == width && h == height) return;
        width = w;
        height = h;
        scene.create(w, h, GL_RGBA16F);
        heat.create(w / 4, h / 4, GL_RGBA16F);
        int mw = w / 2;
        int mh = h / 2;
        for (Target m : mips) {
            m.create(mw, mh, GL_R11F_G11F_B10F);
            mw = Math.max(1, mw / 2);
            mh = Math.max(1, mh / 2);
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    /** Begin drawing the HDR scene, starting with the animated workbench background. */
    public void beginScene(float time, float cx, float cy, float pxPerUnit) {
        scene.bind();
        glDisable(GL_BLEND);
        bg.use().set("uTime", time).set("uCenter", cx, cy).set("uPx", pxPerUnit).set("uSize", width, height);
        fullscreen();
    }

    public void beginHeat() {
        heat.bind();
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    public void resumeScene() {
        scene.bind();
    }

    /** Bloom the scene and composite it to the default framebuffer. */
    public void finish(float time, float bloomStrength, float flash) {
        glDisable(GL_BLEND);
        int src = scene.tex;
        for (int i = 0; i < LEVELS; i++) {
            mips[i].bind();
            down.use().seti("uSrc", 0).set("uTexel", 1f / (i == 0 ? width : mips[i - 1].w), 1f / (i == 0 ? height : mips[i - 1].h))
                    .set("uThreshold", i == 0 ? 1f : 0f);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, src);
            fullscreen();
            src = mips[i].tex;
        }
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        for (int i = LEVELS - 1; i > 0; i--) {
            mips[i - 1].bind();
            up.use().seti("uSrc", 0).set("uTexel", 1f / mips[i].w, 1f / mips[i].h);
            glBindTexture(GL_TEXTURE_2D, mips[i].tex);
            fullscreen();
        }
        glDisable(GL_BLEND);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, width, height);
        composite.use().seti("uScene", 0).seti("uBloom", 1).seti("uHeat", 2).set("uTime", time)
                .set("uBloomStrength", bloomStrength).set("uFlash", flash).set("uSize", width, height);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, scene.tex);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, mips[0].tex);
        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_2D, heat.tex);
        fullscreen();
        glActiveTexture(GL_TEXTURE0);
    }

    private void fullscreen() {
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindVertexArray(0);
    }

    @Override
    public void close() {
        scene.destroy();
        heat.destroy();
        for (Target m : mips) m.destroy();
        glDeleteVertexArrays(vao);
    }
}
