package playground.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SimulatorTest {
    private static int n = 0;

    private static Part mk(PartKind kind, int x1, int y1, int x2, int y2, String id, Object... kv) {
        Map<String, Object> props = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) props.put((String) kv[i], kv[i + 1]);
        return Part.of(kind, id != null ? id : kind.name() + n++, new Pt(x1, y1), new Pt(x2, y2), props);
    }

    /** Battery (a=-, b=+) on the left, top parts from (0,0) to (8,0), then wire back down. */
    private static List<Part> loop(double volts, Part... top) {
        List<Part> parts = new ArrayList<>();
        parts.add(mk(PartKind.BATTERY, 0, 4, 0, 0, "bat", "voltage", volts));
        parts.addAll(List.of(top));
        parts.add(mk(PartKind.WIRE, 8, 0, 8, 4, null));
        parts.add(mk(PartKind.WIRE, 8, 4, 0, 4, null));
        return parts;
    }

    private record Run(Simulator sim, List<String> burned) {
    }

    private static Run run(List<Part> parts, double seconds, double dt) {
        Simulator sim = new Simulator();
        sim.setCircuit(parts);
        List<String> burned = new ArrayList<>();
        for (double t = 0; t < seconds; t += dt) burned.addAll(sim.step(dt));
        return new Run(sim, burned);
    }

    private static Run run(List<Part> parts, double seconds) {
        return run(parts, seconds, 1e-3);
    }

    @Test
    void obeysOhmsLaw() {
        Simulator sim = run(loop(9, mk(PartKind.RESISTOR, 0, 0, 8, 0, "r", "resistance", 1000.0)), 0.01).sim;
        assertEquals(9 / 1000.2, sim.reading("r").current(), 1e-6);
    }

    @Test
    void dividesVoltage() {
        Simulator sim = run(loop(9, mk(PartKind.RESISTOR, 0, 0, 4, 0, "r1", "resistance", 2000.0),
                mk(PartKind.RESISTOR, 4, 0, 8, 0, "r2", "resistance", 1000.0)), 0.01).sim;
        assertEquals(3, Math.abs(sim.reading("r2").vab()), 0.01);
    }

    @Test
    void diodeForwardAndReverse() {
        double vd = run(loop(5, mk(PartKind.DIODE, 0, 0, 4, 0, "d"), mk(PartKind.RESISTOR, 4, 0, 8, 0, null, "resistance", 1000.0)), 0.01)
                .sim.reading("d").vab();
        assertTrue(vd > 0.6 && vd < 0.8, "vd=" + vd);
        double ir = run(loop(5, mk(PartKind.DIODE, 4, 0, 0, 0, "d"), mk(PartKind.RESISTOR, 4, 0, 8, 0, null, "resistance", 1000.0)), 0.01)
                .sim.reading("d").current();
        assertTrue(Math.abs(ir) < 1e-9);
    }

    @Test
    void ledForwardVoltageByColor() {
        for (var c : List.of(Map.entry("red", 1.8), Map.entry("blue", 3.0))) {
            Reading r = run(loop(9, mk(PartKind.RESISTOR, 0, 0, 4, 0, null, "resistance", 470.0),
                    mk(PartKind.LED, 4, 0, 8, 0, "led", "color", c.getKey())), 0.01).sim.reading("led");
            assertEquals(c.getValue(), r.vab(), 0.15);
            assertTrue(r.brightness() > 0.5);
        }
    }

    @Test
    void burnsUnprotectedLed() {
        assertTrue(run(loop(9, mk(PartKind.LED, 0, 0, 8, 0, "led")), 1).burned.contains("led"));
    }

    @Test
    void chargesCapacitorWithTimeConstantRC() {
        double vc = run(loop(10, mk(PartKind.RESISTOR, 0, 0, 4, 0, null, "resistance", 1000.0),
                mk(PartKind.CAPACITOR, 4, 0, 8, 0, "c", "capacitance", 1e-3, "rating", 50.0)), 1).sim.reading("c").vab();
        assertTrue(Math.abs(vc) > 6.1 && Math.abs(vc) < 6.5, "vc=" + vc);
    }

    @Test
    void rampsInductorCurrent() {
        double il = run(loop(10, mk(PartKind.RESISTOR, 0, 0, 4, 0, null, "resistance", 100.0),
                mk(PartKind.INDUCTOR, 4, 0, 8, 0, "l", "inductance", 1.0)), 0.01, 1e-4).sim.reading("l").current();
        assertTrue(il > 0.06 && il < 0.065, "il=" + il);
    }

    @Test
    void npnSwitchesLed() {
        List<Part> parts = Lessons.byId("transistor").buildCircuit();
        assertTrue(Math.abs(run(parts, 0.05).sim.reading("led").current()) < 1e-6);
        for (Part p : parts) if (p.id.equals("sw")) p.props.put("closed", true);
        Simulator sim = run(parts, 0.05).sim;
        assertTrue(sim.reading("q1").current() > 5e-3);
        assertTrue(sim.reading("q1").currents()[0] < 1e-3);
        assertTrue(sim.converged);
    }

    @Test
    void blinkerOscillatesWithoutBurning() {
        Simulator sim = new Simulator();
        sim.setCircuit(Lessons.byId("blinker").buildCircuit());
        List<String> burned = new ArrayList<>();
        int flips = 0;
        String last = "";
        for (int i = 0; i < 8000; i++) {
            burned.addAll(sim.step(5e-4));
            double a = sim.reading("led1").current(), b = sim.reading("led2").current();
            String s = a > 5e-3 && b < 1e-3 ? "A" : b > 5e-3 && a < 1e-3 ? "B" : last;
            if (!s.equals(last) && !last.isEmpty()) flips++;
            last = s;
        }
        assertEquals(List.of(), burned);
        assertTrue(flips >= 4, "flips=" + flips);
    }

    @Test
    void groundedNodeIsZero() {
        List<Part> parts = loop(9, mk(PartKind.RESISTOR, 0, 0, 4, 0, "r1", "resistance", 1000.0),
                mk(PartKind.RESISTOR, 4, 0, 8, 0, "r2", "resistance", 1000.0));
        Simulator sim = run(parts, 0.01).sim;
        parts.add(mk(PartKind.GROUND, 4, 0, 4, 0, null));
        sim.setCircuit(parts);
        assertEquals(0, sim.nodeVoltage(new Pt(4, 0)));
    }

    @Test
    void repairedCapacitorStartsDischarged() {
        Part cap = mk(PartKind.CAPACITOR, 0, 0, 8, 0, "c", "capacitance", 1e-6, "rating", 16.0);
        Run r = run(loop(24, cap), 0.01);
        assertTrue(r.burned.contains("c"));
        Part fixed = cap.copy();
        fixed.broken = false;
        r.sim.setCircuit(List.of(fixed, mk(PartKind.WIRE, 8, 0, 8, 4, null), mk(PartKind.WIRE, 8, 4, 0, 4, null),
                mk(PartKind.RESISTOR, 0, 4, 0, 0, null, "resistance", 1000.0)));
        List<String> after = new ArrayList<>();
        for (int i = 0; i < 10; i++) after.addAll(r.sim.step(1e-3));
        assertEquals(List.of(), after);
    }

    @Test
    void placingOnWireInsertsInSeries() {
        List<Part> parts = loop(9, mk(PartKind.RESISTOR, 0, 0, 4, 0, "r1", "resistance", 1000.0), mk(PartKind.WIRE, 4, 0, 8, 0, null));
        List<Part> next = Geometry.place(parts, mk(PartKind.RESISTOR, 5, 0, 7, 0, "r2", "resistance", 1000.0));
        Simulator sim = run(next, 0.01).sim;
        assertEquals(sim.reading("r1").current(), sim.reading("r2").current(), 1e-6);
        assertTrue(sim.reading("r2").current() > 4e-3);
    }

    @Test
    void everyLessonBuildsAndConverges() {
        for (var lesson : Lessons.ALL) assertTrue(run(lesson.buildCircuit(), 0.05).sim.converged, lesson.id());
    }

    @Test
    void parsesAndFormatsSi() {
        assertEquals(4700, Si.parse("4.7k"));
        assertEquals(1000, Si.parse("1e+3"));
        assertEquals(2.2e-6, Si.parse("2.2 µF"), 1e-18);
        assertEquals("4.5 mA", Si.fmt(0.0045, "A"));
        assertEquals("1 kΩ", Si.fmt(1000, "Ω"));
        assertEquals(4700, Si.parse("4.7kΩ"));
        assertEquals(null, Si.parse("4,7k"));
    }

    @Test
    void placingAcrossTwoWireSegmentsInsertsInSeries() {
        List<Part> parts = loop(9, mk(PartKind.WIRE, 0, 0, 4, 0, null), mk(PartKind.WIRE, 4, 0, 8, 0, null));
        List<Part> next = Geometry.place(parts, mk(PartKind.RESISTOR, 2, 0, 6, 0, "r", "resistance", 1000.0));
        assertTrue(run(next, 0.01).sim.reading("r").current() > 8e-3);
    }

    @Test
    void placingWithOnePinOnAWireKeepsTheWire() {
        List<Part> parts = loop(9, mk(PartKind.RESISTOR, 0, 0, 4, 0, "r1", "resistance", 1000.0), mk(PartKind.WIRE, 4, 0, 8, 0, null));
        List<Part> next = Geometry.place(parts, mk(PartKind.RESISTOR, 6, 0, 10, 0, "r2", "resistance", 1000.0));
        assertTrue(run(next, 0.01).sim.reading("r1").current() > 8e-3);
    }

    @Test
    void overdrivenSeriesBulbsDoNotPassParallelLesson() {
        var lesson = Lessons.byId("parallel");
        List<Part> parts = lesson.buildCircuit();
        for (Part p : parts) if (p.id.equals("bat")) p.props.put("voltage", 12.0);
        Simulator sim = run(parts, 0.05).sim;
        var ctx = new Lessons.GoalCtx(parts, sim.readings(), null, java.util.Set.of(), new HashMap<>());
        assertTrue(!lesson.goals().getFirst().check().test(ctx));
    }

    @Test
    void rotatingAPartKeepsItCentredInPlace() {
        Part r = new Part(Geometry.newId("resistor"), PartKind.RESISTOR, new Pt(2, 2), new Pt(6, 2), 0, new HashMap<>(), false);
        Geometry.rotatePart(r);
        assertEquals(new Pt(4, 0), r.a);
        assertEquals(new Pt(4, 4), r.b);
        for (int i = 0; i < 3; i++) Geometry.rotatePart(r);
        assertEquals(new Pt(2, 2), r.a);
        assertEquals(new Pt(6, 2), r.b);
    }

    @Test
    void fourTurnsRestoreAnOddLengthWire() {
        Part w = new Part(Geometry.newId("wire"), PartKind.WIRE, new Pt(0, 0), new Pt(3, 0), 0, new HashMap<>(), false);
        for (int i = 0; i < 4; i++) Geometry.rotatePart(w);
        assertEquals(new Pt(0, 0), w.a);
        assertEquals(new Pt(3, 0), w.b);
    }
}
