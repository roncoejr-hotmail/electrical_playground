package playground.sim;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A component on the board. For transistors {@code a} is the base pin; for ground it is the only pin.
 * Props hold numbers (Double), booleans (Boolean) or strings (String).
 */
public final class Part {
    public final String id;
    public final PartKind kind;
    public Pt a;
    public Pt b;
    /** Quarter turns clockwise (transistors only). */
    public int rot;
    public final Map<String, Object> props;
    public boolean broken;

    public Part(String id, PartKind kind, Pt a, Pt b, int rot, Map<String, Object> props, boolean broken) {
        this.id = id;
        this.kind = kind;
        this.a = a;
        this.b = b;
        this.rot = rot;
        this.props = new LinkedHashMap<>(props);
        this.broken = broken;
    }

    public static Part of(PartKind kind, String id, Pt a, Pt b, Map<String, Object> props) {
        Map<String, Object> all = new LinkedHashMap<>(Catalog.info(kind).defaults());
        all.putAll(props);
        return new Part(id, kind, a, b, 0, all, false);
    }

    public Part copy() {
        return new Part(id, kind, a, b, rot, props, broken);
    }

    public Part withId(String newId) {
        return new Part(newId, kind, a, b, rot, props, broken);
    }

    public double num(String key, double fallback) {
        Object v = props.get(key);
        double n = switch (v) {
            case Number x -> x.doubleValue();
            case String s -> {
                try {
                    yield Double.parseDouble(s);
                } catch (NumberFormatException e) {
                    yield Double.NaN;
                }
            }
            case null, default -> Double.NaN;
        };
        return Double.isFinite(n) ? n : fallback;
    }

    public boolean flag(String key) {
        return Boolean.TRUE.equals(props.get(key));
    }

    public String str(String key, String fallback) {
        Object v = props.get(key);
        return v == null ? fallback : v.toString();
    }
}
