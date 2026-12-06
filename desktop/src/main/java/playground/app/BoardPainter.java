package playground.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import playground.gfx.GlowBatch;
import playground.sim.Catalog;
import playground.sim.Geometry;
import playground.sim.Part;
import playground.sim.PartKind;
import playground.sim.Pt;
import playground.sim.Reading;
import playground.sim.Simulator;

/** Turns the circuit and its live readings into neon capsules, electrons, sparks, smoke, light and heat. */
public final class BoardPainter {
    public record Label(float x, float y, String text, int color) {
    }

    private static final float STROKE = 0.065f;
    private static final float[] BODY = {Colors.lin(0.84), Colors.lin(0.90), Colors.lin(1.0)};
    private static final float[] BROKEN = {Colors.lin(0.36), Colors.lin(0.38), Colors.lin(0.44)};
    private static final float[] SEL = {0.05f, 0.75f, 1.0f};

    private final GlowBatch fill;
    private final GlowBatch glow;
    private final GlowBatch heat;
    private final Map<String, Double> phases = new HashMap<>();
    private final List<Particle> particles = new ArrayList<>();
    private final Random rnd = new Random(7);
    public final List<Label> labels = new ArrayList<>();
    public float flash;

    private static final class Particle {
        float x, y, vx, vy, life, max, size;
        float[] color;
        boolean smoke;
    }

    /** Local frame: origin, x axis (ux,uy), y axis (nx,ny). */
    private float ox, oy, ux, uy, nx, ny;

    public BoardPainter(GlowBatch fill, GlowBatch glow, GlowBatch heat) {
        this.fill = fill;
        this.glow = glow;
        this.heat = heat;
    }

    private void frameTwo(Part p) {
        ox = p.a.x();
        oy = p.a.y();
        float dx = p.b.x() - ox, dy = p.b.y() - oy;
        float len = (float) Math.max(Math.hypot(dx, dy), 1e-6);
        ux = dx / len;
        uy = dy / len;
        nx = -uy;
        ny = ux;
    }

    private void frameBjt(Part p) {
        ox = p.a.x();
        oy = p.a.y();
        double[] x = Geometry.rotate(p.flag("mirror") ? -1 : 1, 0, p.rot);
        double[] y = Geometry.rotate(0, 1, p.rot);
        ux = (float) x[0];
        uy = (float) x[1];
        nx = (float) y[0];
        ny = (float) y[1];
    }

    private float wx(float x, float y) {
        return ox + ux * x + nx * y;
    }

    private float wy(float x, float y) {
        return oy + uy * x + ny * y;
    }

    private void line(GlowBatch b, float x0, float y0, float x1, float y1, float r, float[] c, float gain, float glowW, float halo) {
        b.seg(wx(x0, y0), wy(x0, y0), wx(x1, y1), wy(x1, y1), r, c[0] * gain, c[1] * gain, c[2] * gain, 1, glowW, halo);
    }

    private void stroke(float x0, float y0, float x1, float y1, float[] c, float gain) {
        line(glow, x0, y0, x1, y1, STROKE, c, gain, 0.12f, 0.35f);
    }

    private void poly(float[] xy, float[] c, float gain) {
        for (int i = 0; i + 3 < xy.length; i += 2) stroke(xy[i], xy[i + 1], xy[i + 2], xy[i + 3], c, gain);
    }

    private void circle(float cx, float cy, float r, float[] c, float gain) {
        int n = 28;
        for (int i = 0; i < n; i++) {
            double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
            line(glow, cx + r * (float) Math.cos(a0), cy + r * (float) Math.sin(a0), cx + r * (float) Math.cos(a1), cy + r * (float) Math.sin(a1),
                    STROKE, c, gain * 0.85f, 0.08f, 0.12f);
        }
    }

    private void disk(GlowBatch b, float x, float y, float r, float[] c, float a, float glowW, float halo) {
        b.dot(wx(x, y), wy(x, y), r, c[0], c[1], c[2], a, glowW, halo);
    }

    public void draw(List<Part> parts, Simulator sim, String selectedId, String hoverId, double vmax, float time, float dt,
                     boolean running, Part ghost) {
        labels.clear();
        flash = Math.max(0, flash - dt * 3);
        for (Part p : parts) {
            Reading r = sim.reading(p.id);
            drawPart(p, r, sim, vmax, time, dt, false);
            if (p.id.equals(selectedId) || p.id.equals(hoverId)) highlight(p, p.id.equals(selectedId) ? 1f : 0.4f);
            if (running) electrons(p, r, dt);
        }
        if (ghost != null) drawPart(ghost, null, sim, vmax, time, dt, true);
        // Every pin gets a small node dot colored by its voltage.
        Map<String, Integer> pinCount = new HashMap<>();
        for (Part p : parts) for (Pt t : Geometry.terminals(p)) pinCount.merge(t.key(), 1, Integer::sum);
        for (Part p : parts) {
            for (Pt t : Geometry.terminals(p)) {
                if (pinCount.get(t.key()) < (p.kind == PartKind.WIRE ? 3 : 1)) continue;
                float[] c = Colors.volt(sim.nodeVoltage(t), vmax);
                glow.dot(t.x(), t.y(), pinCount.get(t.key()) >= 3 ? 0.14f : 0.09f, c[0] * 1.6f, c[1] * 1.6f, c[2] * 1.6f, 1, 0.15f, 0.5f);
            }
        }
        updateParticles(dt);
    }

    private void highlight(Part p, float k) {
        List<Pt> t = Geometry.terminals(p);
        if (p.kind.isTransistor()) {
            frameBjt(p);
            disk(glow, 1.5f, 0, 1.6f, SEL, 0.12f * k, 0.5f, 0.6f * k);
        } else if (t.size() == 2) {
            glow.seg(t.get(0).x(), t.get(0).y(), t.get(1).x(), t.get(1).y(), 0.55f, SEL[0], SEL[1], SEL[2], 0.08f * k, 0.35f, 0.7f * k);
        } else {
            glow.dot(t.get(0).x(), t.get(0).y(), 0.7f, SEL[0], SEL[1], SEL[2], 0.08f * k, 0.35f, 0.7f * k);
        }
    }

    private void drawPart(Part p, Reading r, Simulator sim, double vmax, float time, float dt, boolean ghost) {
        boolean broken = p.broken;
        float g = ghost ? 0.45f : 1f;
        float[] body = broken ? BROKEN : BODY;
        double heatLvl = r == null ? 0 : r.heat();
        if (p.kind == PartKind.GROUND) {
            ox = p.a.x();
            oy = p.a.y();
            ux = 1;
            uy = 0;
            nx = 0;
            ny = 1;
            float[] c = Colors.volt(0, vmax);
            stroke(0, 0, 0, 0.6f, c, 1.3f * g);
            stroke(-0.6f, 0.6f, 0.6f, 0.6f, body, 1.1f * g);
            stroke(-0.38f, 0.85f, 0.38f, 0.85f, body, g);
            stroke(-0.16f, 1.1f, 0.16f, 1.1f, body, 0.9f * g);
            return;
        }
        if (p.kind.isTransistor()) {
            drawBjt(p, r, vmax, g, body);
            return;
        }
        frameTwo(p);
        float len = (float) Math.hypot(p.b.x() - p.a.x(), p.b.y() - p.a.y());
        float cx = len / 2;
        double va = r == null ? Double.NaN : r.terminalV()[0];
        double vb = r == null ? Double.NaN : r.terminalV()[1];
        float[] ca = ghost ? BODY : Colors.volt(va, vmax);
        float[] cb = ghost ? BODY : Colors.volt(vb, vmax);
        if (p.kind == PartKind.WIRE) {
            line(glow, 0, 0, len, 0, 0.075f, ca, 1.25f * g, 0.22f, 0.55f);
            return;
        }
        float half = switch (p.kind) {
            case RESISTOR, INDUCTOR -> 1.0f;
            case CAPACITOR -> 0.25f;
            case BATTERY -> 0.3f;
            case AC -> 0.8f;
            case LAMP -> 0.7f;
            case SWITCH -> 0.8f;
            default -> 0.45f;
        };
        line(glow, 0, 0, cx - half, 0, 0.07f, ca, 1.2f * g, 0.2f, 0.5f);
        line(glow, cx + half, 0, len, 0, 0.07f, cb, 1.2f * g, 0.2f, 0.5f);
        String label = Catalog.label(p);
        if (label != null && !ghost) labels.add(new Label(wx(cx, -1.05f), wy(cx, -1.05f), label, 0xFFE8D8C8));
        switch (p.kind) {
            case RESISTOR -> {
                float[] pts = new float[16];
                pts[0] = cx - 1;
                for (int i = 0; i < 6; i++) {
                    pts[2 + i * 2] = cx - 1 + (i + 0.5f) * 2 / 6f;
                    pts[3 + i * 2] = i % 2 == 1 ? 0.35f : -0.35f;
                }
                pts[14] = cx + 1;
                float[] c = broken ? BROKEN : Colors.heat(heatLvl);
                poly(pts, c, (1.1f + (float) heatLvl * 2.5f) * g);
                if (heatLvl > 0.25 && !broken) {
                    disk(glow, cx, 0, 0.4f, new float[]{1f, 0.25f, 0.05f}, (float) Math.min(0.5, heatLvl * 0.4), 0.9f, (float) heatLvl);
                    disk(heat, cx, -0.6f, 0.6f, new float[]{(float) heatLvl, 0, 0}, 1, 1.4f, 1);
                }
                if (broken) crack(cx);
            }
            case CAPACITOR -> {
                double v = r == null ? 0 : r.vab();
                float charge = (float) Math.min(1, Math.abs(v) / 9);
                if (charge > 0.02 && !broken) {
                    line(glow, cx, -0.6f, cx, 0.6f, 0.22f, new float[]{0.15f, 0.65f, 1f}, charge * 1.6f, 0.5f, charge * 0.8f);
                }
                line(glow, cx - 0.25f, -0.7f, cx - 0.25f, 0.7f, 0.09f, body, 1.2f * g, 0.15f, 0.4f);
                line(glow, cx + 0.25f, -0.7f, cx + 0.25f, 0.7f, 0.09f, body, 1.2f * g, 0.15f, 0.4f);
                if (broken) {
                    circle(cx, 0, 0.5f, new float[]{1f, 0.25f, 0.15f}, 0.8f);
                    smoke(cx, 0, dt);
                }
            }
            case INDUCTOR -> {
                float k = (float) Math.min(1, Math.abs(r == null ? 0 : r.current()) / 0.05);
                float[] c = k > 0.05 ? new float[]{Colors.lerp(body[0], 0.45f, k), Colors.lerp(body[1], 0.25f, k), 1f} : body;
                for (int coil = 0; coil < 4; coil++) {
                    float c0 = cx - 1 + coil * 0.5f;
                    for (int i = 0; i < 8; i++) {
                        double a0 = Math.PI - i * Math.PI / 8, a1 = Math.PI - (i + 1) * Math.PI / 8;
                        stroke(c0 + 0.25f + 0.25f * (float) Math.cos(a0), -0.25f * (float) Math.sin(a0),
                                c0 + 0.25f + 0.25f * (float) Math.cos(a1), -0.25f * (float) Math.sin(a1), c, (1.1f + k * 2) * g);
                    }
                }
            }
            case BATTERY -> {
                line(glow, cx - 0.3f, -0.4f, cx - 0.3f, 0.4f, 0.13f, body, 1.1f * g, 0.15f, 0.3f);
                line(glow, cx + 0.3f, -0.8f, cx + 0.3f, 0.8f, 0.065f, body, 1.2f * g, 0.15f, 0.3f);
                float[] plus = {1f, 0.62f, 0.12f};
                stroke(cx + 0.55f, -0.7f, cx + 0.95f, -0.7f, plus, 1.3f * g);
                stroke(cx + 0.75f, -0.9f, cx + 0.75f, -0.5f, plus, 1.3f * g);
                stroke(cx - 0.95f, -0.7f, cx - 0.55f, -0.7f, new float[]{0.2f, 0.55f, 1f}, 1.3f * g);
                if (r != null && Math.abs(r.current()) > playground.sim.Simulator.SHORT_CIRCUIT_AMPS) {
                    sparks(wx(cx, 0), wy(cx, 0), 3, 5f);
                    disk(heat, cx, -0.5f, 0.8f, new float[]{1, 0, 0}, 1, 1.5f, 1);
                }
            }
            case AC -> {
                disk(fill, cx, 0, 0.8f, new float[]{0.004f, 0.008f, 0.025f}, 1, 0, 0);
                circle(cx, 0, 0.8f, body, 1.1f * g);
                float[] pts = new float[34];
                for (int i = 0; i <= 16; i++) {
                    pts[i * 2] = cx - 0.5f + i / 16f;
                    pts[i * 2 + 1] = -0.4f * (float) Math.sin(i / 16.0 * 2 * Math.PI + time * 2);
                }
                poly(pts, new float[]{0.1f, 0.65f, 1f}, 1.6f * g);
            }
            case LAMP -> {
                float b = broken || r == null ? 0 : (float) Math.min(1.5, r.brightness());
                float[] warm = {1f, 0.72f, 0.25f};
                disk(fill, cx, 0, 0.7f, new float[]{0.004f, 0.008f, 0.025f}, 1, 0, 0);
                if (b > 0.02) {
                    disk(glow, cx, 0, 0.66f, warm, Math.min(0.9f, b * 0.8f), 0, 0);
                    disk(glow, cx, 0, 0.3f, warm, 1, 0.8f + 1.5f * b, 1.6f * b);
                    disk(glow, cx, 0, 0.1f, warm, 0.18f * b, 6f, 0.5f * b);
                    disk(heat, cx, -0.8f, 0.6f, new float[]{b * 0.6f, 0, 0}, 1, 1.2f, 1);
                }
                circle(cx, 0, 0.7f, body, 1.1f * g);
                float[] fil = b > 0.3 ? new float[]{3f * b, 2.6f * b, 1.6f * b} : body;
                float[] pts = new float[18];
                for (int i = 0; i <= 8; i++) {
                    pts[i * 2] = cx - 0.5f + i / 8f;
                    pts[i * 2 + 1] = broken && i == 4 ? 0.3f : -0.3f * (float) Math.sin(i / 8.0 * 2 * Math.PI);
                }
                poly(pts, fil, 1.1f * g);
                if (broken) smoke(cx, 0, dt);
            }
            case SWITCH -> {
                boolean closed = p.flag("closed");
                disk(glow, cx - 0.8f, 0, 0.16f, body, 1, 0.1f, 0.4f);
                disk(glow, cx + 0.8f, 0, 0.16f, body, 1, 0.1f, 0.4f);
                float[] c = closed ? new float[]{0.08f, 1f, 0.4f} : new float[]{1f, 0.3f, 0.38f};
                line(glow, cx - 0.8f, 0, closed ? cx + 0.8f : cx + 0.6f, closed ? 0 : -0.75f, 0.08f, c, 1.4f * g, 0.25f, 0.5f);
            }
            case DIODE, LED -> {
                boolean led = p.kind == PartKind.LED;
                Catalog.LedColor lc = Catalog.ledColor(p.props.get("color"));
                float[] c = broken ? BROKEN : led ? new float[]{lc.r(), lc.g(), lc.b()} : body;
                float b = broken || r == null ? 0 : (float) Math.min(1.5, r.brightness());
                if (led && b > 0.02) {
                    disk(glow, cx, 0, 0.35f, c, 1, 0.5f + 1.2f * b, 2.2f * b);
                    disk(glow, cx, 0, 0.1f, c, 0.22f * b, 5f, 0.6f * b);
                }
                float fillK = led ? Math.max(0.2f, Math.min(1, b)) * (b > 0.02 ? 3f : 0.4f) : 0;
                for (int i = 0; i < 4 && led; i++) {
                    float x = cx - 0.4f + i * 0.2f;
                    float h = 0.45f * (1 - (i * 0.2f) / 0.9f);
                    line(glow, x, -h, x, h, 0.08f, c, fillK, 0, 0);
                }
                poly(new float[]{cx - 0.45f, -0.45f, cx - 0.45f, 0.45f, cx + 0.45f, 0, cx - 0.45f, -0.45f}, c, 1.3f * g);
                line(glow, cx + 0.45f, -0.5f, cx + 0.45f, 0.5f, 0.075f, c, 1.3f * g, 0.12f, 0.4f);
                if (led) {
                    stroke(cx - 0.05f, -0.6f, cx + 0.25f, -1f, c, g);
                    stroke(cx + 0.25f, -0.55f, cx + 0.55f, -0.95f, c, g);
                }
                if (broken) {
                    float[] red = {1f, 0.25f, 0.15f};
                    stroke(cx - 0.3f, -0.3f, cx + 0.3f, 0.3f, red, 1.2f);
                    stroke(cx + 0.3f, -0.3f, cx - 0.3f, 0.3f, red, 1.2f);
                    smoke(cx, 0, dt);
                }
            }
            default -> {
            }
        }
    }

    private void crack(float cx) {
        float[] red = {1f, 0.3f, 0.15f};
        poly(new float[]{cx - 0.2f, -0.5f, cx + 0.1f, -0.15f, cx - 0.15f, 0.05f, cx + 0.2f, 0.45f}, red, 1.2f);
    }

    private void drawBjt(Part p, Reading r, double vmax, float g, float[] body) {
        frameBjt(p);
        float[] cb = Colors.volt(r == null ? Double.NaN : r.terminalV()[0], vmax);
        float[] cc = Colors.volt(r == null ? Double.NaN : r.terminalV()[1], vmax);
        float[] ce = Colors.volt(r == null ? Double.NaN : r.terminalV()[2], vmax);
        boolean on = r != null && Math.abs(r.current()) > 1e-3 && !p.broken;
        disk(fill, 1.5f, 0, 1.35f, new float[]{0.004f, 0.008f, 0.025f}, 0.9f, 0, 0);
        if (on) disk(glow, 1.5f, 0, 1.2f, new float[]{0.1f, 0.6f, 1f}, 0.06f, 0.6f, 0.25f);
        circle(1.5f, 0, 1.35f, body, 1.05f * g);
        line(glow, 0, 0, 1.2f, 0, 0.07f, cb, 1.2f * g, 0.2f, 0.5f);
        line(glow, 1.2f, -0.75f, 1.2f, 0.75f, 0.1f, body, 1.2f * g, 0.15f, 0.4f);
        poly(new float[]{2, -2, 2, -0.9f, 1.2f, -0.3f}, cc, 1.25f * g);
        poly(new float[]{1.2f, 0.3f, 2, 0.9f, 2, 2}, ce, 1.25f * g);
        boolean npn = p.kind == PartKind.NPN;
        float ax = npn ? 1.85f : 1.45f, ay = npn ? 0.8f : 0.5f, dir = npn ? 1 : -1;
        poly(new float[]{ax - 0.3f * dir, ay - 0.05f * dir, ax, ay, ax - 0.12f * dir, ay - 0.3f * dir}, body, 1.3f * g);
        labels.add(new Label(wx(2.9f, 0), wy(2.9f, 0), npn ? "NPN" : "PNP", 0xFFE8D8C8));
        if (p.broken) smoke(1.5f, 0, 0.016f);
    }

    private void electrons(Part p, Reading r, float dt) {
        if (r == null || p.broken || p.kind == PartKind.GROUND) return;
        if (p.kind.isTransistor()) {
            frameBjt(p);
            flow(p.id + ":0", new float[]{0, 0, 1.2f, 0}, r.currents()[0], dt);
            flow(p.id + ":1", new float[]{2, -2, 2, -0.9f, 1.2f, -0.3f, 1.2f, 0}, r.currents()[1], dt);
            flow(p.id + ":2", new float[]{1.2f, 0, 1.2f, 0.3f, 2, 0.9f, 2, 2}, -r.currents()[2], dt);
            return;
        }
        frameTwo(p);
        float len = (float) Math.hypot(p.b.x() - p.a.x(), p.b.y() - p.a.y());
        flow(p.id, new float[]{0, 0, len, 0}, r.current(), dt);
    }

    private void flow(String key, float[] path, double current, float dt) {
        double speed = Colors.flowSpeed(current);
        double phase = phases.getOrDefault(key, rnd.nextDouble()) + speed * dt;
        final double spacing = 1.0;
        phase = ((phase % spacing) + spacing) % spacing;
        phases.put(key, phase);
        if (speed == 0) return;
        float k = (float) Math.min(1, 0.25 + Math.log10(1 + Math.abs(current) / 1e-4) / 3);
        float[] c = {1.5f * k, 1.15f * k, 0.45f * k};
        double s = phase;
        double acc = 0;
        for (int i = 0; i + 3 < path.length; i += 2) {
            float x0 = path[i], y0 = path[i + 1], x1 = path[i + 2], y1 = path[i + 3];
            double seg = Math.hypot(x1 - x0, y1 - y0);
            while (s < acc + seg) {
                float t = (float) ((s - acc) / seg);
                float lx = x0 + (x1 - x0) * t, ly = y0 + (y1 - y0) * t;
                glow.dot(wx(lx, ly), wy(lx, ly), 0.05f, c[0], c[1], c[2], 1, 0.1f, 0.35f);
                s += spacing;
            }
            acc += seg;
        }
    }

    /** Sparks plus smoke and a screen flash when a part burns out. */
    public void burst(Part p, float[] color) {
        float x, y;
        if (p.kind.isTransistor()) {
            frameBjt(p);
            x = wx(1.5f, 0);
            y = wy(1.5f, 0);
        } else {
            x = (p.a.x() + p.b.x()) / 2f;
            y = (p.a.y() + p.b.y()) / 2f;
        }
        for (int i = 0; i < 90; i++) {
            Particle q = spark(x, y, 9f);
            if (color != null && i % 2 == 0) q.color = new float[]{color[0] * 5, color[1] * 5, color[2] * 5};
        }
        for (int i = 0; i < 24; i++) puff(x, y, 1.2f);
        flash = Math.min(0.6f, flash + 0.35f);
    }

    private void sparks(float x, float y, int n, float speed) {
        for (int i = 0; i < n; i++) spark(x, y, speed);
    }

    private Particle spark(float x, float y, float speed) {
        Particle q = new Particle();
        double a = rnd.nextDouble() * Math.PI * 2;
        double v = speed * (0.3 + rnd.nextDouble());
        q.x = x;
        q.y = y;
        q.vx = (float) (Math.cos(a) * v);
        q.vy = (float) (Math.sin(a) * v) - 2;
        q.max = q.life = 0.3f + rnd.nextFloat() * 0.6f;
        q.size = 0.04f + rnd.nextFloat() * 0.04f;
        q.color = new float[]{6f, 4.2f, 1.6f};
        particles.add(q);
        return q;
    }

    private void smoke(float lx, float ly, float dt) {
        if (rnd.nextFloat() < dt * 6) puff(wx(lx, ly), wy(lx, ly), 0.35f);
    }

    private void puff(float x, float y, float speed) {
        Particle q = new Particle();
        q.smoke = true;
        q.x = x + (rnd.nextFloat() - 0.5f) * 0.4f;
        q.y = y;
        q.vx = (rnd.nextFloat() - 0.5f) * speed;
        q.vy = -0.6f - rnd.nextFloat() * speed;
        q.max = q.life = 1.6f + rnd.nextFloat() * 1.4f;
        q.size = 0.2f + rnd.nextFloat() * 0.2f;
        float grey = 0.05f + rnd.nextFloat() * 0.04f;
        q.color = new float[]{grey, grey, grey * 1.1f};
        particles.add(q);
    }

    private void updateParticles(float dt) {
        for (Iterator<Particle> it = particles.iterator(); it.hasNext(); ) {
            Particle q = it.next();
            q.life -= dt;
            if (q.life <= 0) {
                it.remove();
                continue;
            }
            float t = q.life / q.max;
            if (q.smoke) {
                q.vx *= 1 - dt * 0.8f;
                q.x += q.vx * dt + (float) Math.sin(q.life * 3 + q.size * 50) * dt * 0.2f;
                q.y += q.vy * dt;
                float s = q.size * (1 + (1 - t) * 3);
                fill.dot(q.x, q.y, 0, q.color[0], q.color[1], q.color[2], 0.55f * t, s, 1);
            } else {
                q.vy += 14 * dt;
                q.vx *= 1 - dt * 1.5f;
                float px = q.x, py = q.y;
                q.x += q.vx * dt;
                q.y += q.vy * dt;
                glow.seg(px, py, q.x, q.y, q.size * t, q.color[0] * t, q.color[1] * t, q.color[2] * t, 1, 0.12f, 0.8f);
            }
        }
    }
}
