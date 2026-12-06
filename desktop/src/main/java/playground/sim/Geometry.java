package playground.sim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

public final class Geometry {
    private static final AtomicLong ID_COUNTER = new AtomicLong();

    private Geometry() {
    }

    public static String newId(String kind) {
        return kind + "-" + Long.toString(System.currentTimeMillis(), 36) + "-" + Long.toString(ID_COUNTER.getAndIncrement(), 36);
    }

    /** Rotate (dx, dy) by quarter turns clockwise. */
    public static double[] rotate(double dx, double dy, int rot) {
        return switch (Math.floorMod(rot, 4)) {
            case 1 -> new double[]{-dy, dx};
            case 2 -> new double[]{-dx, -dy};
            case 3 -> new double[]{dy, -dx};
            default -> new double[]{dx, dy};
        };
    }

    /** Rotates a part 90° clockwise about its centre where possible, so it stays where it is on the board. */
    public static void rotatePart(Part p) {
        if (p.kind.isTransistor()) {
            p.rot = (p.rot + 1) % 4;
            return;
        }
        if (p.kind == PartKind.GROUND) return;
        int sx = p.a.x() + p.b.x(), sy = p.a.y() + p.b.y();
        // Turning about the exact centre only lands on the grid when its coordinates share parity; otherwise pivot on pin a.
        if (((sx ^ sy) & 1) != 0) {
            sx = 2 * p.a.x();
            sy = 2 * p.a.y();
        }
        p.a = turnAbout(p.a, sx, sy);
        p.b = turnAbout(p.b, sx, sy);
    }

    private static Pt turnAbout(Pt q, int sx, int sy) {
        return new Pt((sx - 2 * q.y() + sy) / 2, (sy + 2 * q.x() - sx) / 2);
    }

    /** Transform a point in the transistor's local frame (base pin at origin) to grid space. */
    public static double[] transistorLocal(Part p, double dx, double dy) {
        double[] r = rotate(p.flag("mirror") ? -dx : dx, dy, p.rot);
        return new double[]{p.a.x() + r[0], p.a.y() + r[1]};
    }

    private static Pt transistorPin(Part p, int dx, int dy) {
        double[] r = transistorLocal(p, dx, dy);
        return new Pt((int) Math.round(r[0]), (int) Math.round(r[1]));
    }

    /** Terminal positions: [a, b] for two-terminal parts, [base, collector, emitter] for transistors. */
    public static List<Pt> terminals(Part p) {
        if (p.kind == PartKind.GROUND) return List.of(p.a);
        if (p.kind.isTransistor()) return List.of(p.a, transistorPin(p, 2, -2), transistorPin(p, 2, 2));
        return List.of(p.a, p.b);
    }

    /** True when q lies strictly inside the segment a-b. */
    public static boolean onSegmentInterior(Pt q, Pt a, Pt b) {
        if (q.equals(a) || q.equals(b)) return false;
        long cross = (long) (b.x() - a.x()) * (q.y() - a.y()) - (long) (b.y() - a.y()) * (q.x() - a.x());
        if (cross != 0) return false;
        long dot = (long) (q.x() - a.x()) * (b.x() - a.x()) + (long) (q.y() - a.y()) * (b.y() - a.y());
        long len2 = (long) (b.x() - a.x()) * (b.x() - a.x()) + (long) (b.y() - a.y()) * (b.y() - a.y());
        return dot > 0 && dot < len2;
    }

    private static boolean onSegment(Pt q, Pt a, Pt b) {
        return q.equals(a) || q.equals(b) || onSegmentInterior(q, a, b);
    }

    /** Split wires wherever another part's terminal lands in the middle of them, so dropping a part onto a wire connects it. */
    public static List<Part> normalizeWires(List<Part> parts) {
        List<Pt> pins = new ArrayList<>();
        for (Part p : parts) pins.addAll(terminals(p));
        List<Part> out = new ArrayList<>();
        for (Part p : parts) {
            if (p.kind != PartKind.WIRE) {
                out.add(p);
                continue;
            }
            Map<String, Pt> inside = new LinkedHashMap<>();
            for (Pt q : pins) if (onSegmentInterior(q, p.a, p.b)) inside.put(q.key(), q);
            if (inside.isEmpty()) {
                out.add(p);
                continue;
            }
            List<Pt> chain = new ArrayList<>();
            chain.add(p.a);
            inside.values().stream()
                    .sorted(Comparator.comparingDouble(q -> Math.hypot(q.x() - p.a.x(), q.y() - p.a.y())))
                    .forEach(chain::add);
            chain.add(p.b);
            for (int i = 0; i < chain.size() - 1; i++) {
                Part seg = p.withId(i == 0 ? p.id : newId("wire"));
                seg.a = chain.get(i);
                seg.b = chain.get(i + 1);
                out.add(seg);
            }
        }
        return out;
    }

    /** Insert a freshly placed two-terminal part in series by removing any wire piece that would short its pins. */
    public static List<Part> place(List<Part> parts, Part placed) {
        List<Part> all = new ArrayList<>(parts);
        all.add(placed);
        List<Part> next = normalizeWires(all);
        if (placed.kind == PartKind.WIRE || placed.kind == PartKind.GROUND || placed.kind.isTransistor()) return next;
        // Only wire pieces under the part that chain from one pin to the other short it; anything else stays connected.
        List<Part> under = new ArrayList<>();
        for (Part q : next) if (q.kind == PartKind.WIRE && onSegment(q.a, placed.a, placed.b) && onSegment(q.b, placed.a, placed.b)) under.add(q);
        java.util.Set<Pt> reached = new java.util.HashSet<>(List.of(placed.a));
        for (boolean grew = true; grew; ) {
            grew = false;
            for (Part q : under) {
                if (reached.contains(q.a) != reached.contains(q.b)) {
                    reached.add(q.a);
                    reached.add(q.b);
                    grew = true;
                }
            }
        }
        if (reached.contains(placed.b)) next.removeAll(under);
        return next;
    }
}
