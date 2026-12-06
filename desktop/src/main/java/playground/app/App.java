package playground.app;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

import imgui.ImFont;
import imgui.ImFontConfig;
import imgui.ImFontGlyphRangesBuilder;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImGuiStyle;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiSliderFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.glfw.ImGuiImplGlfw;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import playground.gfx.GlowBatch;
import playground.gfx.ImGuiRenderer;
import playground.gfx.PostFx;
import playground.sim.Catalog;
import playground.sim.Geometry;
import playground.sim.Lessons;
import playground.sim.Part;
import playground.sim.PartKind;
import playground.sim.Pt;
import playground.sim.Reading;
import playground.sim.Si;
import playground.sim.Simulator;

/** The desktop workbench: window, GPU pipeline, simulation loop, editor input and ImGui panels. */
public final class App {
    private static final double DT = 5e-4;
    private static final float LEFT_W = 230;
    private static final float RIGHT_W = 350;
    private static final float TOP_H = 52;
    private static final float[] SPEEDS = {0.1f, 0.25f, 0.5f, 1, 2, 3};

    private long window;
    private final ImGuiImplGlfw imguiGlfw = new ImGuiImplGlfw();
    private ImGuiRenderer imguiGl;
    private ImFont fontUi;
    private ImFont fontMono;
    private ImFont fontTitle;
    private PostFx post;
    private GlowBatch fillBatch;
    private GlowBatch glowBatch;
    private GlowBatch heatBatch;
    private BoardPainter painter;

    private final Simulator sim = new Simulator();
    private List<Part> parts = new ArrayList<>();
    private final Deque<List<Part>> undo = new ArrayDeque<>();
    private final Deque<List<Part>> redo = new ArrayDeque<>();
    private String selectedId;
    private String hoverId;
    private PartKind placeKind;
    private boolean wireTool;
    private int ghostRot;
    private boolean running = true;
    private int speedIdx = 3;
    private float bloom = 0.9f;
    private float camX = 16;
    private float camY = 12;
    private float px = 34;

    private Lessons.Lesson lesson;
    private final Map<String, Object> lessonMem = new HashMap<>();
    private final Set<String> doneGoals = new HashSet<>();
    private final Set<String> burnedEver = new HashSet<>();
    private final Set<String> completedLessons;
    private boolean showGuide;
    private boolean showLessons;

    private final float[] scopeV = new float[400];
    private final float[] scopeI = new float[400];
    private int scopeN;
    private String scopeFor;
    private float struggle;
    private long lastEditMs;
    private String lastEditKey = "";

    private Pt dragStart;
    private Pt dragLast;
    private boolean dragMoved;
    private boolean panning;
    private Pt wireStart;
    private final Map<String, ImString> siText = new HashMap<>();
    private String siEditing = "";

    /** @param lessonId lesson to open at startup, or null to resume the sandbox (or start lesson 1 on first launch) */
    public App(String lessonId) {
        completedLessons = Persistence.loadProgress();
        List<Part> saved = Persistence.loadSandbox();
        Lessons.Lesson start = lessonId == null ? null : Lessons.byId(lessonId);
        if (start != null) openLesson(start);
        else if (saved != null && !saved.isEmpty()) setParts(saved);
        else openLesson(Lessons.ALL.getFirst());
    }

    public void run() {
        init();
        double last = glfwGetTime();
        while (!glfwWindowShouldClose(window)) {
            glfwPollEvents();
            double now = glfwGetTime();
            float dt = (float) Math.min(0.1, now - last);
            last = now;
            imguiGlfw.newFrame();
            ImGui.newFrame();
            ui();
            boardInput();
            List<String> burned = simulate(dt);
            render((float) now, dt, burned);
            ImGui.render();
            int[] fbw = new int[1];
            int[] fbh = new int[1];
            glfwGetFramebufferSize(window, fbw, fbh);
            imguiGl.render(ImGui.getDrawData(), fbw[0], fbh[0]);
            glfwSwapBuffers(window);
        }
        shutdown();
    }

    // ---------------------------------------------------------------- setup

    private void init() {
        GLFWErrorCallback.createPrint(System.err).set();
        if (!glfwInit()) throw new IllegalStateException("GLFW init failed");
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        glfwWindowHint(GLFW_COCOA_RETINA_FRAMEBUFFER, GLFW_TRUE);
        glfwWindowHint(GLFW_MAXIMIZED, GLFW_TRUE);
        window = glfwCreateWindow(1600, 960, "Electrical Playground — GPU Edition", 0, 0);
        if (window == 0) throw new IllegalStateException("Could not create an OpenGL 3.3 window. Is your GPU driver up to date?");
        glfwMakeContextCurrent(window);
        glfwSwapInterval(1);
        GL.createCapabilities();

        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);
        io.setConfigWindowsMoveFromTitleBarOnly(true);
        ImFontGlyphRangesBuilder rb = new ImFontGlyphRangesBuilder();
        rb.addRanges(io.getFonts().getGlyphRangesDefault());
        rb.addText("ΩµβτΔ≈→−×÷±°✓•…▶↺↻—–");
        short[] ranges = rb.buildRanges();
        byte[] symbols = resource("/fonts/DejaVuSans-Symbols.ttf");
        fontUi = addFont(io, "/fonts/Rajdhani-SemiBold.ttf", 19, symbols, ranges);
        fontMono = addFont(io, "/fonts/ShareTechMono-Regular.ttf", 16, symbols, ranges);
        fontTitle = addFont(io, "/fonts/Rajdhani-Bold.ttf", 30, symbols, ranges);
        io.getFonts().build();
        theme();
        imguiGlfw.init(window, true);
        imguiGl = new ImGuiRenderer();

        post = new PostFx();
        fillBatch = new GlowBatch();
        glowBatch = new GlowBatch();
        heatBatch = new GlowBatch();
        painter = new BoardPainter(fillBatch, glowBatch, heatBatch);
        fit();
    }

    private static byte[] resource(String path) {
        try (InputStream in = App.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("Missing resource " + path);
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ImFont addFont(ImGuiIO io, String path, float size, byte[] symbols, short[] ranges) {
        ImFontConfig cfg = new ImFontConfig();
        cfg.setOversampleH(2);
        ImFont f = io.getFonts().addFontFromMemoryTTF(resource(path), size, cfg, ranges);
        ImFontConfig merge = new ImFontConfig();
        merge.setMergeMode(true);
        io.getFonts().addFontFromMemoryTTF(symbols, size * 0.9f, merge, ranges);
        cfg.destroy();
        merge.destroy();
        return f;
    }

    private void theme() {
        ImGuiStyle s = ImGui.getStyle();
        s.setWindowRounding(10);
        s.setFrameRounding(6);
        s.setGrabRounding(6);
        s.setScrollbarRounding(6);
        s.setWindowBorderSize(1);
        s.setWindowPadding(14, 12);
        s.setFramePadding(10, 6);
        s.setItemSpacing(8, 7);
        s.setColor(ImGuiCol.Text, 0.86f, 0.92f, 1f, 1f);
        s.setColor(ImGuiCol.TextDisabled, 0.48f, 0.56f, 0.70f, 1f);
        s.setColor(ImGuiCol.WindowBg, 0.025f, 0.04f, 0.09f, 0.86f);
        s.setColor(ImGuiCol.ChildBg, 0.03f, 0.05f, 0.11f, 0.6f);
        s.setColor(ImGuiCol.PopupBg, 0.03f, 0.05f, 0.11f, 0.97f);
        s.setColor(ImGuiCol.Border, 0.15f, 0.45f, 0.85f, 0.45f);
        s.setColor(ImGuiCol.FrameBg, 0.07f, 0.11f, 0.22f, 1f);
        s.setColor(ImGuiCol.FrameBgHovered, 0.10f, 0.18f, 0.34f, 1f);
        s.setColor(ImGuiCol.FrameBgActive, 0.12f, 0.24f, 0.44f, 1f);
        s.setColor(ImGuiCol.TitleBg, 0.03f, 0.06f, 0.14f, 1f);
        s.setColor(ImGuiCol.TitleBgActive, 0.05f, 0.12f, 0.26f, 1f);
        s.setColor(ImGuiCol.Button, 0.08f, 0.16f, 0.32f, 1f);
        s.setColor(ImGuiCol.ButtonHovered, 0.12f, 0.32f, 0.58f, 1f);
        s.setColor(ImGuiCol.ButtonActive, 0.10f, 0.55f, 0.85f, 1f);
        s.setColor(ImGuiCol.Header, 0.10f, 0.22f, 0.42f, 1f);
        s.setColor(ImGuiCol.HeaderHovered, 0.14f, 0.34f, 0.60f, 1f);
        s.setColor(ImGuiCol.HeaderActive, 0.10f, 0.55f, 0.85f, 1f);
        s.setColor(ImGuiCol.SliderGrab, 0.22f, 0.80f, 1f, 1f);
        s.setColor(ImGuiCol.SliderGrabActive, 1f, 0.82f, 0.3f, 1f);
        s.setColor(ImGuiCol.CheckMark, 0.3f, 1f, 0.65f, 1f);
        s.setColor(ImGuiCol.Separator, 0.15f, 0.35f, 0.65f, 0.5f);
        s.setColor(ImGuiCol.PlotLines, 1f, 0.8f, 0.3f, 1f);
        s.setColor(ImGuiCol.PlotHistogram, 0.3f, 0.85f, 1f, 1f);
    }

    private void shutdown() {
        fillBatch.close();
        glowBatch.close();
        heatBatch.close();
        post.close();
        imguiGl.close();
        imguiGlfw.shutdown();
        ImGui.destroyContext();
        glfwDestroyWindow(window);
        glfwTerminate();
    }

    // ---------------------------------------------------------------- circuit state

    private void setParts(List<Part> next) {
        parts = Geometry.normalizeWires(next);
        sim.setCircuit(parts);
        if (selectedId != null && find(selectedId) == null) selectedId = null;
    }

    private static List<Part> copy(List<Part> ps) {
        List<Part> out = new ArrayList<>(ps.size());
        for (Part p : ps) out.add(p.copy());
        return out;
    }

    private void edit(Runnable change) {
        undo.push(copy(parts));
        if (undo.size() > 200) undo.removeLast();
        redo.clear();
        change.run();
        setParts(parts);
        if (lesson == null) Persistence.saveSandbox(parts);
    }

    /** Coalesces slider drags into one undo step per property. */
    private void editProp(Part p, String key, Object value) {
        long now = System.currentTimeMillis();
        String k = p.id + "/" + key;
        if (!k.equals(lastEditKey) || now - lastEditMs > 600) {
            undo.push(copy(parts));
            redo.clear();
        }
        lastEditKey = k;
        lastEditMs = now;
        p.props.put(key, value);
        sim.setCircuit(parts);
        if (lesson == null) Persistence.saveSandbox(parts);
    }

    private void undoRedo(Deque<List<Part>> from, Deque<List<Part>> to) {
        if (from.isEmpty()) return;
        to.push(copy(parts));
        setParts(from.pop());
        if (lesson == null) Persistence.saveSandbox(parts);
    }

    private Part find(String id) {
        for (Part p : parts) if (p.id.equals(id)) return p;
        return null;
    }

    private void openLesson(Lessons.Lesson l) {
        lesson = l;
        lessonMem.clear();
        doneGoals.clear();
        burnedEver.clear();
        undo.clear();
        redo.clear();
        selectedId = null;
        scopeN = 0;
        setParts(l.buildCircuit());
        sim.reset();
        if (window != 0) fit();
    }

    private void openSandbox() {
        lesson = null;
        burnedEver.clear();
        undo.clear();
        redo.clear();
        selectedId = null;
        List<Part> saved = Persistence.loadSandbox();
        setParts(saved == null ? new ArrayList<>() : saved);
        fit();
    }

    // ---------------------------------------------------------------- simulation

    private List<String> simulate(float dt) {
        List<String> burned = new ArrayList<>();
        if (!running) return burned;
        int steps = (int) Math.max(1, Math.min(800, Math.round(dt * SPEEDS[speedIdx] / DT)));
        long deadline = System.nanoTime() + 10_000_000L;
        int ran = 0;
        int failed = 0;
        for (int i = 0; i < steps && System.nanoTime() < deadline; i++) {
            burned.addAll(sim.step(DT));
            ran++;
            if (!sim.converged) failed++;
        }
        struggle += ((float) failed / Math.max(ran, 1) - struggle) * 0.1f;
        for (String id : burned) {
            Part p = find(id);
            if (p == null) continue;
            p.broken = true;
            burnedEver.add(id);
            float[] c = null;
            if (p.kind == PartKind.LED) {
                Catalog.LedColor lc = Catalog.ledColor(p.props.get("color"));
                c = new float[]{lc.r(), lc.g(), lc.b()};
            }
            painter.burst(p, c);
        }
        if (!burned.isEmpty() && lesson == null) Persistence.saveSandbox(parts);
        Reading r = selectedId == null ? null : sim.reading(selectedId);
        if (r != null) {
            if (!selectedId.equals(scopeFor)) {
                scopeN = 0;
                scopeFor = selectedId;
            }
            if (scopeN == scopeV.length) {
                System.arraycopy(scopeV, 1, scopeV, 0, scopeN - 1);
                System.arraycopy(scopeI, 1, scopeI, 0, scopeN - 1);
                scopeN--;
            }
            scopeV[scopeN] = (float) r.vab();
            scopeI[scopeN] = (float) r.current();
            scopeN++;
        }
        checkGoals();
        return burned;
    }

    private void checkGoals() {
        if (lesson == null) return;
        var ctx = new Lessons.GoalCtx(parts, sim.readings(), selectedId, burnedEver, lessonMem);
        for (var g : lesson.goals()) {
            if (doneGoals.contains(g.id())) continue;
            boolean ok;
            try {
                ok = g.check().test(ctx);
            } catch (RuntimeException e) {
                ok = false;
            }
            if (ok) doneGoals.add(g.id());
            else break;
        }
        if (doneGoals.size() == lesson.goals().size() && completedLessons.add(lesson.id())) Persistence.saveProgress(completedLessons);
    }

    private double vmax() {
        double v = 1;
        for (Reading r : sim.readings().values()) for (double t : r.terminalV()) v = Math.max(v, Math.abs(t));
        return v;
    }

    // ---------------------------------------------------------------- rendering

    private void render(float time, float dt, List<String> burned) {
        int[] fw = new int[1];
        int[] fh = new int[1];
        glfwGetFramebufferSize(window, fw, fh);
        int[] ww = new int[1];
        int[] wh = new int[1];
        glfwGetWindowSize(window, ww, wh);
        if (fw[0] == 0 || fh[0] == 0) return;
        float scale = (float) fw[0] / Math.max(1, ww[0]);
        float pxFb = px * scale;
        post.resize(fw[0], fh[0]);
        float sx = 2f * pxFb / fw[0];
        float sy = -2f * pxFb / fh[0];

        Part ghost = ghostPart();
        double vmax = vmax();
        painter.draw(parts, sim, selectedId, hoverId, vmax, time, dt, running, ghost);
        if (wireStart != null && dragLast != null) {
            for (Part w : wireParts(wireStart, dragLast)) {
                glowBatch.seg(w.a.x(), w.a.y(), w.b.x(), w.b.y(), 0.07f, 0.3f, 0.9f, 1.4f, 0.8f, 0.25f, 0.6f);
            }
        }
        post.beginHeat();
        heatBatch.flush(camX, camY, sx, sy, pxFb / 4, true);
        post.beginScene(time, camX, camY, pxFb);
        fillBatch.flush(camX, camY, sx, sy, pxFb, false);
        glowBatch.flush(camX, camY, sx, sy, pxFb, true);
        post.finish(time, bloom, painter.flash);

        var dl = ImGui.getBackgroundDrawList();
        float fontSize = Math.max(11, Math.min(20, px * 0.42f));
        for (BoardPainter.Label l : painter.labels) {
            float[] s = toScreen(l.x(), l.y());
            String t = l.text();
            float w = t.length() * fontSize * 0.28f;
            dl.addText(fontMono, (int) fontSize, s[0] - w, s[1] - fontSize / 2, l.color(), t);
        }
    }

    private float[] toScreen(float x, float y) {
        float[] ws = windowSize();
        return new float[]{(x - camX) * px + ws[0] / 2, (y - camY) * px + ws[1] / 2};
    }

    private float[] windowSize() {
        int[] w = new int[1];
        int[] h = new int[1];
        glfwGetWindowSize(window, w, h);
        return new float[]{w[0], h[0]};
    }

    private void fit() {
        if (window == 0) return;
        float[] ws = windowSize();
        if (parts.isEmpty()) {
            camX = 16;
            camY = 12;
            px = 34;
            return;
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (Part p : parts) {
            for (Pt t : Geometry.terminals(p)) {
                minX = Math.min(minX, t.x());
                maxX = Math.max(maxX, t.x());
                minY = Math.min(minY, t.y());
                maxY = Math.max(maxY, t.y());
            }
        }
        float availW = ws[0] - LEFT_W - RIGHT_W - 60;
        float availH = ws[1] - TOP_H - 260;
        px = Math.max(14, Math.min(64, Math.min(availW / (maxX - minX + 4), availH / (maxY - minY + 4))));
        float centerScreenX = LEFT_W + 30 + availW / 2;
        float centerScreenY = TOP_H + 20 + availH / 2;
        camX = (minX + maxX) / 2 - (centerScreenX - ws[0] / 2) / px;
        camY = (minY + maxY) / 2 - (centerScreenY - ws[1] / 2) / px;
    }

    // ---------------------------------------------------------------- editor input

    private float[] mouseWorld() {
        float[] ws = windowSize();
        return new float[]{camX + (ImGui.getMousePosX() - ws[0] / 2) / px, camY + (ImGui.getMousePosY() - ws[1] / 2) / px};
    }

    private Pt mouseGrid() {
        float[] m = mouseWorld();
        return new Pt(Math.round(m[0]), Math.round(m[1]));
    }

    private Part ghostPart() {
        if (placeKind == null || ImGui.getIO().getWantCaptureMouse()) return null;
        return makePart(placeKind, mouseGrid(), ghostRot);
    }

    private static Part makePart(PartKind kind, Pt at, int rot) {
        Map<String, Object> props = new HashMap<>(Catalog.info(kind).defaults());
        Pt b = at;
        if (kind != PartKind.GROUND && !kind.isTransistor()) {
            double[] d = Geometry.rotate(4, 0, rot);
            b = at.plus((int) d[0], (int) d[1]);
        }
        Part p = Part.of(kind, Geometry.newId(kind.name().toLowerCase()), at, b, props);
        if (kind.isTransistor()) p.rot = rot;
        return p;
    }

    private Part hit(float x, float y) {
        Part best = null;
        double bestD = 0.6;
        for (Part p : parts) {
            double d;
            if (p.kind.isTransistor()) {
                double[] c = Geometry.transistorLocal(p, 1.5, 0);
                d = Math.hypot(x - c[0], y - c[1]) - 1.0;
            } else if (p.kind == PartKind.GROUND) {
                d = Math.hypot(x - p.a.x(), y - (p.a.y() + 0.6));
            } else {
                d = segDist(x, y, p.a.x(), p.a.y(), p.b.x(), p.b.y()) - (p.kind == PartKind.WIRE ? 0 : 0.25);
            }
            if (d < bestD || (best != null && best.kind == PartKind.WIRE && p.kind != PartKind.WIRE && d < 0.6)) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private static double segDist(double x, double y, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay;
        double t = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / Math.max(dx * dx + dy * dy, 1e-9)));
        return Math.hypot(x - ax - dx * t, y - ay - dy * t);
    }

    private static List<Part> wireParts(Pt a, Pt b) {
        List<Part> out = new ArrayList<>();
        if (a.equals(b)) return out;
        if (a.x() == b.x() || a.y() == b.y()) {
            out.add(Part.of(PartKind.WIRE, Geometry.newId("wire"), a, b, new HashMap<>()));
        } else {
            Pt corner = new Pt(b.x(), a.y());
            out.add(Part.of(PartKind.WIRE, Geometry.newId("wire"), a, corner, new HashMap<>()));
            out.add(Part.of(PartKind.WIRE, Geometry.newId("wire"), corner, b, new HashMap<>()));
        }
        return out;
    }

    private void boardInput() {
        ImGuiIO io = ImGui.getIO();
        boolean keys = !io.getWantCaptureKeyboard();
        if (keys) shortcuts(io);
        boolean overUi = io.getWantCaptureMouse();
        float[] m = mouseWorld();
        Part h = overUi ? null : hit(m[0], m[1]);
        hoverId = h == null || placeKind != null || wireTool ? null : h.id;

        if (!overUi && io.getMouseWheel() != 0) {
            float before = px;
            px = Math.max(10, Math.min(120, px * (float) Math.pow(1.15, io.getMouseWheel())));
            camX = m[0] - (m[0] - camX) * before / px;
            camY = m[1] - (m[1] - camY) * before / px;
        }
        if (!overUi && (ImGui.isMouseDown(1) || ImGui.isMouseDown(2))) {
            camX -= io.getMouseDeltaX() / px;
            camY -= io.getMouseDeltaY() / px;
        }
        if (ImGui.isMouseClicked(0) && !overUi) {
            Pt g = mouseGrid();
            if (placeKind != null) {
                Part placed = makePart(placeKind, g, ghostRot);
                edit(() -> parts = Geometry.place(parts, placed));
                selectedId = placed.id;
            } else if (wireTool) {
                wireStart = g;
                dragLast = g;
            } else if (h != null) {
                selectedId = h.id;
                dragStart = g;
                dragLast = g;
                dragMoved = false;
            } else {
                selectedId = null;
                panning = true;
            }
        }
        if (ImGui.isMouseDown(0)) {
            Pt g = mouseGrid();
            if (panning) {
                camX -= io.getMouseDeltaX() / px;
                camY -= io.getMouseDeltaY() / px;
            } else if (wireStart != null) {
                dragLast = g;
            } else if (dragStart != null && selectedId != null && !g.equals(dragLast)) {
                Part p = find(selectedId);
                if (p != null) {
                    if (!dragMoved) {
                        undo.push(copy(parts));
                        redo.clear();
                    }
                    dragMoved = true;
                    int dx = g.x() - dragLast.x(), dy = g.y() - dragLast.y();
                    p.a = p.a.plus(dx, dy);
                    p.b = p.b.plus(dx, dy);
                    sim.setCircuit(parts);
                }
                dragLast = g;
            }
        }
        if (ImGui.isMouseReleased(0)) {
            if (wireStart != null) {
                List<Part> ws = wireParts(wireStart, mouseGrid());
                if (!ws.isEmpty()) edit(() -> {
                    for (Part w : ws) parts = Geometry.place(parts, w);
                });
            } else if (dragStart != null && selectedId != null) {
                Part p = find(selectedId);
                if (dragMoved) {
                    setParts(parts);
                    if (lesson == null) Persistence.saveSandbox(parts);
                } else if (p != null && p.kind == PartKind.SWITCH) {
                    edit(() -> p.props.put("closed", !p.flag("closed")));
                }
            }
            wireStart = null;
            dragStart = null;
            panning = false;
        }
    }

    private void shortcuts(ImGuiIO io) {
        boolean mod = io.getKeyCtrl() || io.getKeySuper();
        if (mod && ImGui.isKeyPressed(ImGuiKey.Z)) {
            if (io.getKeyShift()) undoRedo(redo, undo);
            else undoRedo(undo, redo);
            return;
        }
        if (mod && ImGui.isKeyPressed(ImGuiKey.Y)) {
            undoRedo(redo, undo);
            return;
        }
        if (ImGui.isKeyPressed(ImGuiKey.Escape)) {
            placeKind = null;
            wireTool = false;
            selectedId = null;
        }
        if (ImGui.isKeyPressed(ImGuiKey.Space)) running = !running;
        if (ImGui.isKeyPressed(ImGuiKey.W)) {
            wireTool = !wireTool;
            placeKind = null;
        }
        if (ImGui.isKeyPressed(ImGuiKey.R)) {
            if (placeKind != null) ghostRot = (ghostRot + 1) % 4;
            else rotateSelected();
        }
        if (ImGui.isKeyPressed(ImGuiKey.F)) flipSelected();
        if (ImGui.isKeyPressed(ImGuiKey.Delete) || ImGui.isKeyPressed(ImGuiKey.Backspace)) deleteSelected();
    }

    private void rotateSelected() {
        Part p = selectedId == null ? null : find(selectedId);
        if (p == null) return;
        edit(() -> {
            if (p.kind.isTransistor()) p.rot = (p.rot + 1) % 4;
            else if (p.kind != PartKind.GROUND) {
                double[] d = Geometry.rotate(p.b.x() - p.a.x(), p.b.y() - p.a.y(), 1);
                p.b = new Pt(p.a.x() + (int) d[0], p.a.y() + (int) d[1]);
            }
        });
    }

    private void flipSelected() {
        Part p = selectedId == null ? null : find(selectedId);
        if (p == null) return;
        edit(() -> {
            if (p.kind.isTransistor()) p.props.put("mirror", !p.flag("mirror"));
            else {
                Pt t = p.a;
                p.a = p.b;
                p.b = t;
            }
        });
    }

    private void deleteSelected() {
        if (selectedId == null) return;
        String id = selectedId;
        edit(() -> parts.removeIf(p -> p.id.equals(id)));
        selectedId = null;
    }

    // ---------------------------------------------------------------- panels

    private void ui() {
        float[] ws = windowSize();
        topBar(ws);
        palette(ws);
        inspector(ws);
        lessonPanel(ws);
        if (showGuide) guide(ws);
        if (showLessons) lessonPicker(ws);
    }

    private static final int PANEL = ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoCollapse
            | ImGuiWindowFlags.NoSavedSettings;

    private void topBar(float[] ws) {
        ImGui.setNextWindowPos(0, 0);
        ImGui.setNextWindowSize(ws[0], TOP_H);
        ImGui.begin("##top", PANEL | ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoScrollbar);
        ImGui.pushFont(fontTitle);
        ImGui.textColored(0.35f, 0.85f, 1f, 1f, "ELECTRICAL PLAYGROUND");
        ImGui.popFont();
        ImGui.sameLine(330);
        if (ImGui.button("Lessons")) showLessons = true;
        ImGui.sameLine();
        if (ImGui.button(lesson == null ? "• Sandbox" : "Sandbox")) openSandbox();
        ImGui.sameLine();
        if (ImGui.button("Parts Guide")) showGuide = !showGuide;
        ImGui.sameLine(0, 24);
        if (ImGui.button(running ? "Pause" : "▶ Play")) running = !running;
        ImGui.sameLine();
        ImGui.pushItemWidth(90);
        ImInt sp = new ImInt(speedIdx);
        if (ImGui.combo("##speed", sp, new String[]{"0.1×", "0.25×", "0.5×", "1×", "2×", "3×"})) speedIdx = sp.get();
        ImGui.popItemWidth();
        ImGui.sameLine();
        if (ImGui.button("Reset sim")) sim.reset();
        ImGui.sameLine(0, 24);
        if (ImGui.button("↺ Undo")) undoRedo(undo, redo);
        ImGui.sameLine();
        if (ImGui.button("↻ Redo")) undoRedo(redo, undo);
        ImGui.sameLine();
        if (ImGui.button("Fit")) fit();
        ImGui.sameLine(0, 24);
        ImGui.pushItemWidth(120);
        float[] b = {bloom};
        if (ImGui.sliderFloat("Glow", b, 0, 2, "%.2f")) bloom = b[0];
        ImGui.popItemWidth();
        ImGui.sameLine();
        ImGui.textDisabled(String.format("t = %s   %.0f fps", Si.fmt(sim.time, "s"), ImGui.getIO().getFramerate()));
        if (struggle > 0.25f) {
            ImGui.sameLine();
            ImGui.textColored(1f, 0.6f, 0.3f, 1f, "Solver struggling…");
        }
        boolean shorted = false;
        for (Part p : parts) {
            Reading r = sim.reading(p.id);
            if ((p.kind == PartKind.BATTERY || p.kind == PartKind.AC) && r != null && Math.abs(r.current()) > Simulator.SHORT_CIRCUIT_AMPS) shorted = true;
        }
        if (shorted) {
            ImGui.sameLine();
            ImGui.textColored(1f, 0.35f, 0.3f, 1f, "SHORT CIRCUIT!");
        }
        ImGui.end();
    }

    private void palette(float[] ws) {
        ImGui.setNextWindowPos(10, TOP_H + 10);
        ImGui.setNextWindowSize(LEFT_W, ws[1] - TOP_H - 20);
        ImGui.begin("Parts", PANEL);
        if (ImGui.selectable("Select / move", placeKind == null && !wireTool)) {
            placeKind = null;
            wireTool = false;
        }
        if (ImGui.selectable("Draw wire  (W)", wireTool)) {
            wireTool = true;
            placeKind = null;
        }
        for (Catalog.PaletteGroup g : Catalog.PALETTE) {
            ImGui.spacing();
            ImGui.textDisabled(g.category().toUpperCase());
            for (PartKind k : g.kinds()) {
                if (k == PartKind.WIRE) continue;
                if (ImGui.selectable(Catalog.info(k).name(), placeKind == k)) {
                    placeKind = placeKind == k ? null : k;
                    wireTool = false;
                }
                if (ImGui.isItemHovered()) ImGui.setTooltip(esc(Catalog.info(k).summary()));
            }
        }
        ImGui.spacing();
        ImGui.separator();
        ImGui.textWrapped("Click to place (R rotates). Drag parts to move. Click a switch to flip it. Right-drag pans, wheel zooms. "
                + "Del deletes, F flips, Space pauses, Ctrl+Z / Ctrl+Y undo/redo.");
        ImGui.end();
    }

    private void inspector(float[] ws) {
        Part p = selectedId == null ? null : find(selectedId);
        ImGui.setNextWindowPos(ws[0] - RIGHT_W - 10, TOP_H + 10);
        ImGui.setNextWindowSize(RIGHT_W, ws[1] - TOP_H - 20);
        ImGui.begin("Inspector", PANEL);
        if (p == null) {
            ImGui.textWrapped("Select a part to see its live readings, tweak its values, and learn how it works.");
            ImGui.end();
            return;
        }
        Catalog.PartInfo info = Catalog.info(p.kind);
        ImGui.pushFont(fontTitle);
        ImGui.textColored(1f, 0.82f, 0.4f, 1f, info.name());
        ImGui.popFont();
        if (p.broken) {
            ImGui.textColored(1f, 0.4f, 0.3f, 1f, "Burnt out!");
            ImGui.sameLine();
            if (ImGui.button("Repair")) edit(() -> p.broken = false);
        }
        for (Catalog.PropSpec spec : info.props()) propEditor(p, spec);
        Reading r = sim.reading(p.id);
        if (r != null && p.kind != PartKind.WIRE && p.kind != PartKind.GROUND) {
            ImGui.separator();
            ImGui.pushFont(fontMono);
            if (p.kind.isTransistor()) {
                ImGui.text("Base current   " + Si.fmt(r.currents()[0], "A"));
                ImGui.text("Collector I    " + Si.fmt(r.currents()[1], "A"));
                double ib = Math.abs(r.currents()[0]);
                if (ib > 1e-9) ImGui.text("Ic / Ib        " + String.format("%.0f", Math.abs(r.currents()[1]) / ib));
            } else {
                ImGui.text("Voltage   " + Si.fmt(r.vab(), "V"));
                ImGui.text("Current   " + Si.fmt(r.current(), "A"));
            }
            ImGui.text("Power     " + Si.fmt(r.power(), "W"));
            if (p.kind == PartKind.CAPACITOR && !p.broken) {
                double c = p.num("capacitance", 1e-4);
                ImGui.text("Charge    " + Si.fmt(c * Math.abs(r.vab()), "C"));
                ImGui.text("Energy    " + Si.fmt(0.5 * c * r.vab() * r.vab(), "J"));
            }
            if (p.kind == PartKind.RESISTOR) {
                ImGui.textDisabled(String.format("V = I × R  →  %s × %s", Si.fmt(Math.abs(r.current()), "A"), Si.fmt(p.num("resistance", 1000), "Ω")));
            }
            ImGui.popFont();
            ImGui.text("Heat");
            ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.PlotHistogram, 1f, (float) (0.8 - r.heat() * 0.6), 0.2f, 1f);
            ImGui.progressBar((float) Math.min(1, r.heat()), -1, 0, "");
            ImGui.popStyleColor();
            if (scopeN > 2 && p.id.equals(scopeFor)) {
                ImGui.textDisabled("Scope — voltage");
                ImGui.plotLines("##sv", scopeV, scopeN, 0, Si.fmt(scopeV[scopeN - 1], "V"), Float.MAX_VALUE, Float.MAX_VALUE, ImGui.getContentRegionAvailX(), 70);
                ImGui.textDisabled("Scope — current");
                ImGui.pushStyleColor(ImGuiCol.PlotLines, 0.3f, 0.85f, 1f, 1f);
                ImGui.plotLines("##si", scopeI, scopeN, 0, Si.fmt(scopeI[scopeN - 1], "A"), Float.MAX_VALUE, Float.MAX_VALUE, ImGui.getContentRegionAvailX(), 70);
                ImGui.popStyleColor();
            }
        }
        ImGui.separator();
        if (ImGui.button("Rotate (R)")) rotateSelected();
        ImGui.sameLine();
        if (ImGui.button("Flip (F)")) flipSelected();
        ImGui.sameLine();
        if (ImGui.button("Delete")) deleteSelected();
        ImGui.separator();
        ImGui.pushTextWrapPos(0);
        ImGui.textWrapped(esc(info.summary()));
        if (has(info.analogy())) ImGui.textColored(0.55f, 0.85f, 1f, 1f, esc("Think of it as: " + info.analogy()));
        if (has(info.formula())) {
            ImGui.pushFont(fontMono);
            ImGui.textColored(1f, 0.82f, 0.4f, 1f, esc(info.formula()));
            ImGui.popFont();
        }
        for (String tip : info.tips() == null ? List.<String>of() : info.tips()) ImGui.textWrapped(esc("• " + tip));
        ImGui.popTextWrapPos();
        ImGui.end();
    }

    private void propEditor(Part p, Catalog.PropSpec spec) {
        switch (spec.type()) {
            case TOGGLE -> {
                if (ImGui.checkbox(spec.label(), p.flag(spec.key()))) editProp(p, spec.key(), !p.flag(spec.key()));
            }
            case SELECT -> {
                List<Catalog.Option> opts = spec.options();
                String[] labels = new String[opts.size()];
                int cur = 0;
                for (int i = 0; i < opts.size(); i++) {
                    labels[i] = opts.get(i).label();
                    if (opts.get(i).value().equals(String.valueOf(p.props.get(spec.key())))) cur = i;
                }
                ImInt sel = new ImInt(cur);
                if (ImGui.combo(spec.label(), sel, labels)) editProp(p, spec.key(), opts.get(sel.get()).value());
            }
            case RANGE -> {
                double v = p.num(spec.key(), spec.min());
                ImGui.text(spec.label());
                ImGui.pushItemWidth(-1);
                if (spec.log()) {
                    float[] lv = {(float) Math.log10(Math.max(v, spec.min()))};
                    if (ImGui.sliderFloat("##" + spec.key(), lv, (float) Math.log10(spec.min()), (float) Math.log10(spec.max()), Si.fmt(v, spec.unit()), ImGuiSliderFlags.AlwaysClamp)) {
                        editProp(p, spec.key(), Math.max(spec.min(), Math.min(spec.max(), snap(Math.pow(10, lv[0])))));
                    }
                } else {
                    float[] fv = {(float) v};
                    if (ImGui.sliderFloat("##" + spec.key(), fv, (float) spec.min(), (float) spec.max(), Si.fmt(v, spec.unit()), ImGuiSliderFlags.AlwaysClamp)) {
                        double step = spec.step() > 0 ? spec.step() : 0;
                        editProp(p, spec.key(), step > 0 ? Math.round(fv[0] / step) * step : fv[0]);
                    }
                }
                String key = p.id + "/" + spec.key();
                ImString text = siText.computeIfAbsent(spec.key(), k -> new ImString(32));
                if (!key.equals(siEditing)) text.set(Si.fmt(v, ""));
                boolean entered = ImGui.inputText("##exact" + spec.key(), text, ImGuiInputTextFlags.EnterReturnsTrue | ImGuiInputTextFlags.AutoSelectAll);
                if (ImGui.isItemActive()) siEditing = key;
                else if (key.equals(siEditing)) siEditing = "";
                if (entered) {
                    Double parsed = Si.parse(text.get());
                    if (parsed != null && parsed >= spec.min() && parsed <= spec.max()) editProp(p, spec.key(), parsed);
                    siEditing = "";
                }
                if (ImGui.isItemHovered()) ImGui.setTooltip("Type an exact value like 4.7k, 220, 10u or 1e3 and press Enter");
                ImGui.popItemWidth();
            }
        }
    }

    private static boolean has(String s) {
        return s != null && !s.isEmpty();
    }

    /** ImGui treats text as a printf format; keep literal percent signs. */
    private static String esc(String s) {
        return s.replace("%", "%%");
    }

    /** Round log-slider values to 2 significant figures so they land on friendly component values. */
    private static double snap(double v) {
        double mag = Math.pow(10, Math.floor(Math.log10(v)) - 1);
        return Math.round(v / mag) * mag;
    }

    private void lessonPanel(float[] ws) {
        if (lesson == null) return;
        float w = Math.min(680, ws[0] - LEFT_W - RIGHT_W - 60);
        ImGui.setNextWindowPos(LEFT_W + 30, ws[1] - 12, ImGuiCond.Always, 0, 1);
        ImGui.setNextWindowSizeConstraints(w, 0, w, ws[1] * 0.45f);
        ImGui.begin("Lesson", PANEL | ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.AlwaysAutoResize);
        ImGui.pushFont(fontTitle);
        ImGui.textColored(0.35f, 0.85f, 1f, 1f, lesson.title());
        ImGui.popFont();
        ImGui.sameLine();
        ImGui.textDisabled(lesson.tagline());
        for (String para : lesson.intro()) ImGui.textWrapped(esc(para));
        ImGui.spacing();
        boolean next = true;
        for (var g : lesson.goals()) {
            boolean done = doneGoals.contains(g.id());
            if (done) ImGui.textColored(0.3f, 1f, 0.6f, 1f, esc("✓ " + g.text()));
            else if (next) {
                ImGui.textColored(1f, 0.85f, 0.4f, 1f, esc("→ " + g.text()));
                next = false;
            } else ImGui.textDisabled(esc("• " + g.text()));
        }
        if (doneGoals.size() == lesson.goals().size()) {
            ImGui.spacing();
            ImGui.textColored(0.55f, 0.85f, 1f, 1f, esc("Takeaway: " + lesson.takeaway()));
            int idx = Lessons.ALL.indexOf(lesson);
            if (idx + 1 < Lessons.ALL.size() && ImGui.button("Next lesson →")) openLesson(Lessons.ALL.get(idx + 1));
        }
        if (ImGui.button("Restart lesson")) openLesson(lesson);
        ImGui.end();
    }

    private void lessonPicker(float[] ws) {
        ImGui.setNextWindowPos(ws[0] / 2 - 260, TOP_H + 40, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(520, 0, ImGuiCond.Appearing);
        imgui.type.ImBoolean open = new imgui.type.ImBoolean(true);
        ImGui.begin("Lessons##picker", open, ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.AlwaysAutoResize);
        for (int i = 0; i < Lessons.ALL.size(); i++) {
            var l = Lessons.ALL.get(i);
            String mark = completedLessons.contains(l.id()) ? "✓ " : "   ";
            if (ImGui.selectable(mark + (i + 1) + ". " + l.title() + "  —  " + l.tagline())) {
                openLesson(l);
                showLessons = false;
            }
        }
        ImGui.end();
        if (!open.get()) showLessons = false;
    }

    private void guide(float[] ws) {
        ImGui.setNextWindowPos(ws[0] / 2 - 330, TOP_H + 40, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(660, ws[1] * 0.75f, ImGuiCond.Appearing);
        imgui.type.ImBoolean open = new imgui.type.ImBoolean(true);
        ImGui.begin("Parts Guide", open, ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoSavedSettings);
        for (Catalog.PaletteGroup g : Catalog.PALETTE) {
            for (PartKind k : g.kinds()) {
                Catalog.PartInfo info = Catalog.info(k);
                if (ImGui.collapsingHeader(info.name() + "##g" + k)) {
                    ImGui.textWrapped(esc(info.summary()));
                    if (has(info.analogy())) ImGui.textColored(0.55f, 0.85f, 1f, 1f, esc("Think of it as: " + info.analogy()));
                    if (has(info.formula())) ImGui.textColored(1f, 0.82f, 0.4f, 1f, esc(info.formula()));
                    for (String tip : info.tips() == null ? List.<String>of() : info.tips()) ImGui.textWrapped(esc("• " + tip));
                }
            }
        }
        ImGui.end();
        if (!open.get()) showGuide = false;
    }
}
