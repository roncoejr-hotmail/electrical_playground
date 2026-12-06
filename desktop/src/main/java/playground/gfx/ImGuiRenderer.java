package playground.gfx;

import static org.lwjgl.opengl.GL33C.*;

import imgui.ImDrawData;
import imgui.ImFontAtlas;
import imgui.ImGui;
import imgui.ImVec4;
import imgui.type.ImInt;
import java.nio.ByteBuffer;

/**
 * Minimal OpenGL 3.3 core renderer for Dear ImGui draw data. Avoids glDrawElementsBaseVertex (it crashes
 * some Mesa drivers) by re-pointing vertex attributes at each command's vertex offset instead.
 */
public final class ImGuiRenderer implements AutoCloseable {
    private final Shader shader = new Shader("imgui.vert", "imgui.frag");
    private final int vao = glGenVertexArrays();
    private final int vbo = glGenBuffers();
    private final int ebo = glGenBuffers();
    private final int fontTex;
    private final ImVec4 clip = new ImVec4();

    public ImGuiRenderer() {
        ImFontAtlas atlas = ImGui.getIO().getFonts();
        ImInt w = new ImInt();
        ImInt h = new ImInt();
        ByteBuffer pixels = atlas.getTexDataAsRGBA32(w, h);
        fontTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, fontTex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w.get(), h.get(), 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        atlas.setTexID(fontTex);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        glEnableVertexAttribArray(2);
        glBindVertexArray(0);
    }

    public void render(ImDrawData dd, int fbW, int fbH) {
        if (dd.getCmdListsCount() == 0 || fbW <= 0 || fbH <= 0) return;
        float L = dd.getDisplayPosX();
        float T = dd.getDisplayPosY();
        float W = dd.getDisplaySizeX();
        float H = dd.getDisplaySizeY();
        float sx = dd.getFramebufferScaleX();
        float sy = dd.getFramebufferScaleY();
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, fbW, fbH);
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DEPTH_TEST);
        glEnable(GL_SCISSOR_TEST);
        shader.use().seti("uTex", 0).set("uScale", 2f / W, -2f / H).set("uTranslate", -1f - L * 2f / W, 1f + T * 2f / H);
        glActiveTexture(GL_TEXTURE0);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
        int stride = ImDrawData.sizeOfImDrawVert();
        int idxSize = ImDrawData.sizeOfImDrawIdx();
        int idxType = idxSize == 2 ? GL_UNSIGNED_SHORT : GL_UNSIGNED_INT;
        for (int n = 0; n < dd.getCmdListsCount(); n++) {
            glBufferData(GL_ARRAY_BUFFER, dd.getCmdListVtxBufferData(n), GL_STREAM_DRAW);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, dd.getCmdListIdxBufferData(n), GL_STREAM_DRAW);
            int boundVtx = -1;
            for (int c = 0; c < dd.getCmdListCmdBufferSize(n); c++) {
                dd.getCmdListCmdBufferClipRect(clip, n, c);
                float x0 = (clip.x - L) * sx, y0 = (clip.y - T) * sy, x1 = (clip.z - L) * sx, y1 = (clip.w - T) * sy;
                if (x1 <= x0 || y1 <= y0) continue;
                glScissor((int) x0, (int) (fbH - y1), (int) (x1 - x0), (int) (y1 - y0));
                int vtxOffset = dd.getCmdListCmdBufferVtxOffset(n, c);
                if (vtxOffset != boundVtx) {
                    long base = (long) vtxOffset * stride;
                    glVertexAttribPointer(0, 2, GL_FLOAT, false, stride, base);
                    glVertexAttribPointer(1, 2, GL_FLOAT, false, stride, base + 8);
                    glVertexAttribPointer(2, 4, GL_UNSIGNED_BYTE, true, stride, base + 16);
                    boundVtx = vtxOffset;
                }
                glBindTexture(GL_TEXTURE_2D, (int) dd.getCmdListCmdBufferTextureId(n, c));
                glDrawElements(GL_TRIANGLES, dd.getCmdListCmdBufferElemCount(n, c), idxType,
                        (long) dd.getCmdListCmdBufferIdxOffset(n, c) * idxSize);
            }
        }
        glBindVertexArray(0);
        glDisable(GL_SCISSOR_TEST);
    }

    @Override
    public void close() {
        glDeleteTextures(fontTex);
        glDeleteBuffers(vbo);
        glDeleteBuffers(ebo);
        glDeleteVertexArrays(vao);
        glDeleteProgram(shader.id);
    }
}
