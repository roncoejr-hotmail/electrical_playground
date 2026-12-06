package playground.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Guided lessons: a starter circuit plus goals checked live against the simulation. */
public final class Lessons {
    /** What a goal can inspect. {@code mem} persists while the lesson is open. */
    public record GoalCtx(List<Part> parts, Map<String, Reading> readings, String selectedId, Set<String> burned,
                          Map<String, Object> mem) {
        public Part part(String id) {
            for (Part p : parts) if (p.id.equals(id)) return p;
            return null;
        }

        public Reading r(String id) {
            return readings.get(id);
        }

        public List<Map.Entry<Part, Reading>> ofKind(PartKind kind) {
            List<Map.Entry<Part, Reading>> out = new ArrayList<>();
            for (Part p : parts) {
                Reading r = readings.get(p.id);
                if (p.kind == kind && r != null) out.add(Map.entry(p, r));
            }
            return out;
        }

        double amps(String id) {
            Reading r = r(id);
            return r == null ? 0 : Math.abs(r.current());
        }

        double vab(String id) {
            Reading r = r(id);
            return r == null ? Double.NaN : r.vab();
        }

        Object prop(String id, String key) {
            Part p = part(id);
            return p == null ? null : p.props.get(key);
        }

        boolean on(String id, String key) {
            return Boolean.TRUE.equals(prop(id, key));
        }

        double num(String id, String key) {
            Part p = part(id);
            return p == null ? Double.NaN : p.num(key, Double.NaN);
        }
    }

    public record Goal(String id, String text, Predicate<GoalCtx> check) {
    }

    public record Lesson(String id, String title, String tagline, List<String> intro, Supplier<List<Part>> build,
                         List<Goal> goals, String takeaway) {
        public List<Part> buildCircuit() {
            return Geometry.normalizeWires(build.get());
        }
    }

    private static int seq = 0;

    private Lessons() {
    }

    private static Part mk(PartKind kind, int x1, int y1, int x2, int y2, String id, Object... kv) {
        Map<String, Object> props = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) props.put((String) kv[i], kv[i + 1]);
        return Part.of(kind, id != null ? id : kind.name().toLowerCase() + "-l" + seq++, new Pt(x1, y1), new Pt(x2, y2), props);
    }

    private static Part w(int x1, int y1, int x2, int y2) {
        return mk(PartKind.WIRE, x1, y1, x2, y2, null);
    }

    private static Part transistor(PartKind kind, int x, int y, String id, Object... kv) {
        return mk(kind, x, y, x, y, id, kv);
    }

    private static boolean near(double v, double target, double tol) {
        return Double.isFinite(v) && Math.abs(Math.abs(v) - target) <= tol;
    }

    /** Battery on the left side of a rectangle spanning y0..y1 at x0. */
    private static List<Part> batteryLoop(int x0, int y0, int y1, double volts) {
        int mid = (y0 + y1) / 2;
        return List.of(w(x0, y1, x0, mid + 2), mk(PartKind.BATTERY, x0, mid + 2, x0, mid - 2, "bat", "voltage", volts),
                w(x0, mid - 2, x0, y0));
    }

    private static List<Part> circuit(List<Part> base, Part... more) {
        List<Part> out = new ArrayList<>(base);
        out.addAll(List.of(more));
        return out;
    }

    public static final List<Lesson> ALL = List.of(
            new Lesson("loop", "Close the Loop", "Batteries, switches & bulbs", List.of(
                    "Electricity only flows around a complete loop. The battery pushes charge out of its + terminal, through the circuit, and back into its − terminal.",
                    "Watch the flowing sparks: they show current. Wire colors show voltage — brighter and warmer means higher voltage."),
                    () -> circuit(batteryLoop(8, 6, 14, 3), w(8, 6, 10, 6),
                            mk(PartKind.SWITCH, 10, 6, 14, 6, "sw", "closed", false), w(14, 6, 20, 6), w(20, 6, 20, 8),
                            mk(PartKind.LAMP, 20, 8, 20, 12, "lamp", "ratedVoltage", 6.0), w(20, 12, 20, 14), w(20, 14, 8, 14)),
                    List.of(new Goal("close", "Click the switch to complete the loop.", c -> c.on("sw", "closed") && c.amps("lamp") > 1e-3),
                            new Goal("bright", "Select the battery and raise its voltage until the bulb shines at 90%+ brightness.",
                                    c -> c.r("lamp") != null && c.r("lamp").brightness() >= 0.9),
                            new Goal("open", "Open the switch again. Notice the current stops everywhere at once.", c -> !c.on("sw", "closed"))),
                    "A circuit must be a closed loop. A switch simply opens or closes that loop."),
            new Lesson("ohm", "Ohm's Law", "V = I × R", List.of(
                    "A resistor limits current. Ohm's law ties it all together: current (I) = voltage (V) ÷ resistance (R).",
                    "Select the resistor to see the live math. Use its slider, or type an exact value."),
                    () -> circuit(batteryLoop(8, 6, 14, 9), w(8, 6, 12, 6),
                            mk(PartKind.RESISTOR, 12, 6, 16, 6, "r1", "resistance", 1000.0), w(16, 6, 20, 6), w(20, 6, 20, 14), w(20, 14, 8, 14)),
                    List.of(new Goal("half", "Make exactly 4.5 mA flow (hint: double the resistance).", c -> near(c.amps("r1"), 4.5e-3, 0.15e-3)),
                            new Goal("twenty", "Now set the battery to 5 V and make 20 mA flow. What resistance did you need?",
                                    c -> near(c.num("bat", "voltage"), 5, 0.05) && near(c.amps("r1"), 20e-3, 0.6e-3)),
                            new Goal("series", "Add a second resistor in the loop (drop it on a wire). Both carry the same current!", c -> {
                                var rs = c.ofKind(PartKind.RESISTOR);
                                if (rs.size() < 2) return false;
                                double lo = Double.MAX_VALUE, hi = 0;
                                for (var e : rs) {
                                    double i = Math.abs(e.getValue().current());
                                    lo = Math.min(lo, i);
                                    hi = Math.max(hi, i);
                                }
                                return lo > 1e-4 && hi - lo < lo * 0.02;
                            })),
                    "Double the resistance → half the current. Double the voltage → double the current."),
            new Lesson("led", "LEDs Need Protection", "Current-limiting resistors", List.of(
                    "LEDs are diodes that glow. Unlike bulbs they have almost no resistance once they turn on, so the current can run away and destroy them.",
                    "A resistor in series keeps the current safe. For most LEDs, 10–20 mA is perfect and above ~30 mA is trouble."),
                    () -> circuit(batteryLoop(8, 6, 14, 9), w(8, 6, 12, 6),
                            mk(PartKind.RESISTOR, 12, 6, 16, 6, "r1", "resistance", 10000.0), w(16, 6, 20, 6),
                            mk(PartKind.LED, 20, 6, 20, 10, "led", "color", "red"), w(20, 10, 20, 14), w(20, 14, 8, 14)),
                    List.of(new Goal("bright", "The LED is dim. Lower the resistance to make it glow brightly.",
                                    c -> c.r("led") != null && c.r("led").brightness() >= 0.5),
                            new Goal("burn", "Go too far: burn out the LED! (It's fine — we have plenty.)", c -> c.burned().contains("led")),
                            new Goal("safe", "Hit \"Repair\" and pick a resistor that gives a safe 10–25 mA.",
                                    c -> c.part("led") != null && !c.part("led").broken && c.amps("led") >= 10e-3 && c.amps("led") <= 25e-3)),
                    "Resistor = (Vsupply − V_LED) ÷ I. For 9 V and a red LED at 15 mA: (9 − 1.8) ÷ 0.015 ≈ 480 Ω."),
            new Lesson("parallel", "Series vs Parallel", "Sharing voltage or sharing current", List.of(
                    "These two bulbs are in series: one after the other. They share the battery's voltage, so each only gets half and glows dimly.",
                    "In parallel, each bulb gets its own path straight across the battery and the full voltage."),
                    () -> circuit(batteryLoop(8, 6, 14, 6), w(8, 6, 10, 6),
                            mk(PartKind.LAMP, 10, 6, 14, 6, "lamp1", "ratedVoltage", 6.0), mk(PartKind.LAMP, 14, 6, 18, 6, "lamp2", "ratedVoltage", 6.0),
                            w(18, 6, 20, 6), w(20, 6, 20, 14), w(20, 14, 8, 14)),
                    List.of(new Goal("parallel", "Rewire the bulbs so both shine at 80%+ brightness.", c -> brightLamps(c, 2)),
                            new Goal("three", "Add a third bulb in parallel. Each stays bright, but the battery works harder.", c -> brightLamps(c, 3))),
                    "Series parts share voltage and carry the same current. Parallel parts share voltage equally and split the current."),
            new Lesson("divider", "Voltage Divider", "Making any voltage you want", List.of(
                    "Two resistors in series split the battery voltage in proportion to their resistance. The point between them sits at an in-between voltage.",
                    "Vout = Vin × R2 ÷ (R1 + R2). Hover the junction to read its voltage."),
                    () -> circuit(batteryLoop(8, 6, 14, 9), w(8, 6, 20, 6),
                            mk(PartKind.RESISTOR, 20, 6, 20, 10, "r1", "resistance", 10000.0),
                            mk(PartKind.RESISTOR, 20, 10, 20, 14, "r2", "resistance", 10000.0), w(20, 14, 8, 14)),
                    List.of(new Goal("three", "Make the voltage across the bottom resistor (R2) 3.0 V.", c -> near(c.vab("r2"), 3, 0.1)),
                            new Goal("six", "Now make it 6.0 V.", c -> near(c.vab("r2"), 6, 0.1)),
                            new Goal("efficient", "Keep 6 V but draw less than 0.1 mA from the battery (same ratio, bigger resistors).",
                                    c -> near(c.vab("r2"), 6, 0.1) && c.amps("r2") < 1e-4)),
                    "Only the ratio of the resistors sets the output voltage; their size sets how much current is wasted."),
            new Lesson("capacitor", "Capacitors Store Charge", "Charging, holding, discharging", List.of(
                    "A capacitor fills up with charge like a tiny rechargeable tank. Through a resistor it charges gradually — the time constant τ = R × C sets the pace.",
                    "Here τ = 1 kΩ × 1000 µF = 1 second. Then you can use the stored energy to flash an LED."),
                    () -> circuit(batteryLoop(6, 6, 14, 9), w(6, 6, 8, 6),
                            mk(PartKind.SWITCH, 8, 6, 12, 6, "swc", "closed", false), mk(PartKind.RESISTOR, 12, 6, 16, 6, "rc", "resistance", 1000.0),
                            w(16, 6, 18, 6), w(18, 6, 18, 8), mk(PartKind.CAPACITOR, 18, 8, 18, 12, "cap", "capacitance", 1000e-6, "rating", 16.0),
                            w(18, 12, 18, 14), w(18, 14, 6, 14), w(18, 6, 22, 6), mk(PartKind.SWITCH, 22, 6, 26, 6, "swd", "closed", false),
                            w(26, 6, 28, 6), mk(PartKind.LED, 28, 6, 28, 10, "led", "color", "green"),
                            mk(PartKind.RESISTOR, 28, 10, 28, 14, "rd", "resistance", 220.0), w(28, 14, 18, 14)),
                    List.of(new Goal("charge", "Close the left switch and watch the capacitor charge above 8 V.", c -> Math.abs(c.vab("cap")) > 8),
                            new Goal("hold", "Open the left switch. The capacitor holds its charge!",
                                    c -> !c.on("swc", "closed") && Math.abs(c.vab("cap")) > 7),
                            new Goal("flash", "Close the right switch to light the LED with stored energy.",
                                    c -> !c.on("swc", "closed") && c.on("swd", "closed") && c.amps("led") > 2e-3)),
                    "Capacitors charge and discharge exponentially: about 63% of the way in one time constant, ~99% in five."),
            new Lesson("diode", "Diodes: One-Way Streets", "Forward bias, reverse bias, rectifying AC", List.of(
                    "A diode only lets current flow from its anode (triangle) to its cathode (bar). Forward-biased it drops about 0.7 V; reversed, it blocks almost completely."),
                    () -> circuit(batteryLoop(8, 6, 14, 6), w(8, 6, 12, 6), mk(PartKind.DIODE, 12, 6, 16, 6, "d1"), w(16, 6, 20, 6),
                            w(20, 6, 20, 8), mk(PartKind.LAMP, 20, 8, 20, 12, "lamp", "ratedVoltage", 6.0), w(20, 12, 20, 14), w(20, 14, 8, 14)),
                    List.of(new Goal("inspect", "Select the diode and find its forward voltage drop (~0.7 V).", c -> "d1".equals(c.selectedId())),
                            new Goal("flip", "Flip the diode around (Flip button or F key). The bulb goes dark.",
                                    c -> c.amps("d1") < 1e-6 && Math.abs(c.vab("d1")) > 1),
                            new Goal("ac", "Replace the battery with an AC Generator. The diode only passes half of each wave.", c -> {
                                if (c.ofKind(PartKind.AC).isEmpty() || c.ofKind(PartKind.DIODE).isEmpty()) return false;
                                Reading d = c.ofKind(PartKind.DIODE).getFirst().getValue();
                                if (d.current() > 1e-3) c.mem().put("fwd", true);
                                if (Math.abs(d.current()) < 1e-6 && Math.abs(d.vab()) > 1) c.mem().put("rev", true);
                                return c.mem().containsKey("fwd") && c.mem().containsKey("rev");
                            })),
                    "Diodes steer current. Turning AC into DC (rectification) is their most famous job."),
            new Lesson("transistor", "The Transistor Switch", "A small current controls a big one", List.of(
                    "A transistor is a valve controlled by electricity. A trickle of current into the base allows β times as much current to flow from collector to emitter.",
                    "Here a switch feeds the base through a 10 kΩ resistor, and the transistor drives an LED."),
                    () -> new ArrayList<>(List.of(w(4, 16, 4, 12), mk(PartKind.BATTERY, 4, 12, 4, 8, "bat", "voltage", 9.0), w(4, 8, 4, 4),
                            w(4, 4, 18, 4), mk(PartKind.SWITCH, 8, 4, 8, 8, "sw", "closed", false),
                            mk(PartKind.RESISTOR, 8, 8, 8, 12, "rb", "resistance", 10000.0), w(8, 12, 8, 14), w(8, 14, 16, 14),
                            mk(PartKind.RESISTOR, 18, 4, 18, 8, "rl", "resistance", 470.0), mk(PartKind.LED, 18, 8, 18, 12, "led", "color", "blue"),
                            transistor(PartKind.NPN, 16, 14, "q1"), w(18, 16, 18, 18), w(18, 18, 4, 18), w(4, 18, 4, 16))),
                    List.of(new Goal("on", "Close the switch: a tiny base current turns the LED on.", c -> c.amps("led") > 5e-3),
                            new Goal("gain", "Select the transistor and compare base current to collector current.",
                                    c -> "q1".equals(c.selectedId()) && c.amps("led") > 1e-3),
                            new Goal("dim", "Starve the base: raise the base resistor until the LED current is between 2 and 8 mA.",
                                    c -> c.amps("led") >= 2e-3 && c.amps("led") <= 8e-3)),
                    "Saturated, a transistor acts like a closed switch. With less base current it amplifies: Ic ≈ β × Ib."),
            new Lesson("blinker", "Grand Finale: The Blinker", "Two transistors + two capacitors = oscillator", List.of(
                    "This classic astable multivibrator uses two transistors that keep switching each other off through capacitors. The LEDs take turns flashing — forever.",
                    "Each half-cycle lasts about 0.7 × R × C, where R is a base resistor and C a capacitor."),
                    () -> new ArrayList<>(List.of(w(4, 24, 4, 15), mk(PartKind.BATTERY, 4, 15, 4, 11, "bat", "voltage", 9.0), w(4, 11, 4, 2),
                            w(4, 2, 28, 2), w(4, 24, 24, 24),
                            mk(PartKind.RESISTOR, 8, 2, 8, 6, "rb1", "resistance", 47000.0), w(8, 6, 8, 18), w(8, 18, 10, 18),
                            mk(PartKind.RESISTOR, 28, 2, 28, 6, "rb2", "resistance", 51000.0), w(28, 6, 28, 18), w(28, 18, 26, 18),
                            mk(PartKind.RESISTOR, 12, 2, 12, 6, "rc1", "resistance", 470.0), mk(PartKind.LED, 12, 6, 12, 10, "led1", "color", "red"),
                            w(12, 10, 12, 16),
                            mk(PartKind.RESISTOR, 24, 2, 24, 6, "rc2", "resistance", 470.0), mk(PartKind.LED, 24, 6, 24, 10, "led2", "color", "blue"),
                            w(24, 10, 24, 16),
                            transistor(PartKind.NPN, 10, 18, "q1"), transistor(PartKind.NPN, 26, 18, "q2", "mirror", true),
                            w(12, 20, 12, 24), w(24, 20, 24, 24),
                            mk(PartKind.CAPACITOR, 12, 12, 16, 12, "c1", "capacitance", 10e-6), w(16, 12, 22, 18), w(22, 18, 26, 18),
                            mk(PartKind.CAPACITOR, 24, 12, 20, 12, "c2", "capacitance", 10e-6), w(20, 12, 14, 18), w(14, 18, 10, 18))),
                    List.of(new Goal("blink", "Watch both LEDs take turns lighting up.", c -> {
                                if (c.amps("led1") > 5e-3 && c.amps("led2") < 1e-3) c.mem().put("a", true);
                                if (c.amps("led2") > 5e-3 && c.amps("led1") < 1e-3) c.mem().put("b", true);
                                return c.mem().containsKey("a") && c.mem().containsKey("b");
                            }),
                            new Goal("faster", "Make it blink faster: shrink both capacitors to 4.7 µF or less.", c -> {
                                var caps = c.ofKind(PartKind.CAPACITOR);
                                return caps.size() >= 2 && caps.stream().allMatch(e -> e.getKey().num("capacitance", 1) <= 4.8e-6);
                            }),
                            new Goal("slower", "Make it blink slowly: raise both base resistors above 100 kΩ.",
                                    c -> c.num("rb1", "resistance") > 1e5 && c.num("rb2", "resistance") > 1e5)),
                    "Feedback + delay = oscillation. The same idea makes clocks tick inside every computer."));

    /** Bright lamps that each see (nearly) the full battery voltage, i.e. are wired in parallel across it. */
    private static boolean brightLamps(GoalCtx c, int count) {
        var lamps = c.ofKind(PartKind.LAMP);
        var bats = c.ofKind(PartKind.BATTERY);
        if (lamps.size() < count || bats.isEmpty()) return false;
        double vbat = Math.abs(bats.getFirst().getValue().vab());
        return lamps.stream().allMatch(e -> e.getValue().brightness() >= 0.8 && Math.abs(e.getValue().vab()) >= 0.9 * vbat);
    }

    public static Lesson byId(String id) {
        for (Lesson l : ALL) if (l.id().equals(id)) return l;
        return null;
    }
}
