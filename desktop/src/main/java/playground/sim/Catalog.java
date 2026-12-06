package playground.sim;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Component metadata: defaults, editable properties and teaching copy. */
public final class Catalog {
    public enum PropType { RANGE, SELECT, TOGGLE }

    public record Option(String value, String label) {
    }

    public record PropSpec(String key, String label, PropType type, double min, double max, double step, boolean log,
                           String unit, List<Option> options) {
        static PropSpec range(String key, String label, double min, double max, double step, String unit) {
            return new PropSpec(key, label, PropType.RANGE, min, max, step, false, unit, List.of());
        }

        static PropSpec logRange(String key, String label, double min, double max, String unit) {
            return new PropSpec(key, label, PropType.RANGE, min, max, 0, true, unit, List.of());
        }

        static PropSpec select(String key, String label, List<Option> options) {
            return new PropSpec(key, label, PropType.SELECT, 0, 0, 0, false, "", options);
        }

        static PropSpec toggle(String key, String label) {
            return new PropSpec(key, label, PropType.TOGGLE, 0, 0, 0, false, "", List.of());
        }
    }

    public record PartInfo(PartKind kind, String name, String category, boolean clickToPlace, Map<String, Object> defaults,
                           List<PropSpec> props, String summary, String analogy, String formula, List<String> tips) {
    }

    /** LED colour with its forward voltage and display colour (linear-ish RGB, 0..1). */
    public record LedColor(String value, String label, double vf, float r, float g, float b) {
    }

    public static final List<LedColor> LED_COLORS = List.of(
            new LedColor("red", "Red", 1.8, 1f, 0.23f, 0.31f),
            new LedColor("orange", "Orange", 2.0, 1f, 0.54f, 0.12f),
            new LedColor("yellow", "Yellow", 2.1, 1f, 0.89f, 0.23f),
            new LedColor("green", "Green", 2.2, 0.23f, 1f, 0.48f),
            new LedColor("blue", "Blue", 3.0, 0.23f, 0.55f, 1f),
            new LedColor("white", "White", 3.1, 0.96f, 0.97f, 1f));

    public static final double LAMP_POWER = 0.5;
    public static final double LED_MAX_CURRENT = 0.03;

    public record PaletteGroup(String category, List<PartKind> kinds) {
    }

    public static final List<PaletteGroup> PALETTE = List.of(
            new PaletteGroup("Power", List.of(PartKind.BATTERY, PartKind.AC, PartKind.GROUND)),
            new PaletteGroup("Wiring", List.of(PartKind.WIRE, PartKind.SWITCH)),
            new PaletteGroup("Passive", List.of(PartKind.RESISTOR, PartKind.CAPACITOR, PartKind.INDUCTOR, PartKind.LAMP)),
            new PaletteGroup("Semiconductors", List.of(PartKind.DIODE, PartKind.LED, PartKind.NPN, PartKind.PNP)));

    private static final Map<PartKind, PartInfo> INFO = new EnumMap<>(PartKind.class);

    private Catalog() {
    }

    public static PartInfo info(PartKind kind) {
        return INFO.get(kind);
    }

    public static LedColor ledColor(Object value) {
        for (LedColor c : LED_COLORS) if (c.value().equals(value)) return c;
        return LED_COLORS.getFirst();
    }

    private static Map<String, Object> defaults(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static void add(PartKind kind, String name, String category, boolean click, Map<String, Object> defaults,
                            List<PropSpec> props, String summary, String analogy, String formula, String... tips) {
        INFO.put(kind, new PartInfo(kind, name, category, click, defaults, props, summary, analogy, formula, List.of(tips)));
    }

    static {
        add(PartKind.BATTERY, "Battery", "Power", false, defaults("voltage", 9.0),
                List.of(PropSpec.range("voltage", "Voltage", 0, 24, 0.1, "V")),
                "A battery pushes charge around a circuit. Its voltage is the \"pressure\" difference between the + terminal (long plate) and the − terminal (short plate).",
                "Like a water pump that lifts water up a hill so it can flow back down through the circuit.",
                "P = V × I (power delivered)",
                "Current only flows when there is a complete loop from + back to −.",
                "Connecting + straight to − is a short circuit: huge current, hot battery!");
        add(PartKind.AC, "AC Generator", "Power", false, defaults("amplitude", 9.0, "frequency", 1.0),
                List.of(PropSpec.range("amplitude", "Peak voltage", 0, 24, 0.1, "V"),
                        PropSpec.logRange("frequency", "Frequency", 0.1, 50, "Hz")),
                "An alternating-current source whose voltage swings smoothly between +peak and −peak, reversing the direction of current many times per second.",
                "A pump that keeps reversing direction, sloshing water back and forth.",
                "V(t) = Vpeak × sin(2π f t)",
                "Wall outlets are AC (50–60 Hz). Here it is slowed down so you can watch it.",
                "Pair it with a diode to see rectification: only half the wave gets through.");
        add(PartKind.GROUND, "Ground", "Power", true, defaults(), List.of(),
                "Ground is the 0 V reference point. Every voltage in the circuit is measured relative to it. It does not supply or absorb current by itself.",
                "Sea level — we measure every height relative to it.", null,
                "If you skip ground, the simulator picks a battery − terminal as 0 V for you.");
        add(PartKind.WIRE, "Wire", "Wiring", false, defaults(), List.of(),
                "A wire connects points so they share the same voltage. Its color shows that voltage; moving sparks show current.",
                "A wide, frictionless pipe.", null,
                "Drop a part's pin onto the middle of a wire to connect it.", "Wires that just cross do not connect.");
        add(PartKind.SWITCH, "Switch", "Wiring", false, defaults("closed", false),
                List.of(PropSpec.toggle("closed", "Closed")),
                "A switch opens or closes a gap in the circuit. Closed = current can flow, open = the loop is broken.",
                "A valve in the pipe.", null, "Click a switch on the board to flip it.");
        add(PartKind.RESISTOR, "Resistor", "Passive", false, defaults("resistance", 1000.0, "rating", "0.25"),
                List.of(PropSpec.logRange("resistance", "Resistance", 1, 1e6, "Ω"),
                        PropSpec.select("rating", "Power rating", List.of(new Option("0.125", "1/8 W"), new Option("0.25", "1/4 W"),
                                new Option("0.5", "1/2 W"), new Option("1", "1 W"), new Option("5", "5 W")))),
                "A resistor limits how much current flows. The bigger the resistance (measured in ohms, Ω), the smaller the current for the same voltage.",
                "A narrow section of pipe that restricts the flow.",
                "Ohm's law: V = I × R     Power: P = I² × R",
                "Resistors turn electrical energy into heat. Too much power and they burn!",
                "In series resistances add: R = R1 + R2. In parallel: 1/R = 1/R1 + 1/R2.");
        add(PartKind.CAPACITOR, "Capacitor", "Passive", false, defaults("capacitance", 100e-6, "rating", 16.0),
                List.of(PropSpec.logRange("capacitance", "Capacitance", 1e-9, 0.01, "F"),
                        PropSpec.range("rating", "Voltage rating", 5, 50, 1, "V")),
                "A capacitor stores energy as electric charge on two plates separated by an insulator. It charges up gradually through a resistor and can release that energy later.",
                "A rubber membrane stretched across a pipe: water pushes it until the pressure balances.",
                "Q = C × V     Energy = ½ C V²     Time constant τ = R × C",
                "After one time constant (τ = R×C) a capacitor reaches ~63% of the supply voltage.",
                "Exceed its voltage rating and it pops!");
        add(PartKind.INDUCTOR, "Inductor", "Passive", false, defaults("inductance", 1.0),
                List.of(PropSpec.logRange("inductance", "Inductance", 0.001, 10, "H")),
                "An inductor is a coil of wire that stores energy in a magnetic field. It resists changes in current: current ramps up slowly and does not want to stop.",
                "A heavy water wheel — hard to get spinning, hard to stop.",
                "V = L × dI/dt     Energy = ½ L I²     τ = L / R",
                "Open a switch on a current-carrying inductor and it fights back with a voltage spike.");
        add(PartKind.LAMP, "Light Bulb", "Passive", false, defaults("ratedVoltage", 6.0),
                List.of(PropSpec.range("ratedVoltage", "Rated voltage", 1.5, 24, 0.5, "V")),
                "An incandescent bulb is a thin filament that glows when current heats it. It is rated for a voltage; at that voltage it uses 0.5 W and shines at full brightness.",
                "A water wheel that spins faster the more flow passes through.",
                "R = V²rated / P     Brightness ∝ power",
                "Too much voltage and the filament melts.");
        add(PartKind.DIODE, "Diode", "Semiconductors", false, defaults(), List.of(),
                "A diode lets current flow in only one direction — from anode (triangle side) to cathode (bar side). Forward-biased it drops about 0.7 V; reversed it blocks.",
                "A one-way check valve.",
                "I = Is × (e^(V / Vt) − 1)",
                "Use diodes to protect circuits from batteries inserted backwards.",
                "Four diodes make a bridge rectifier that turns AC into DC.");
        add(PartKind.LED, "LED", "Semiconductors", false, defaults("color", "red"),
                List.of(PropSpec.select("color", "Color",
                        LED_COLORS.stream().map(c -> new Option(c.value(), c.label() + " (" + c.vf() + " V)")).toList())),
                "A Light-Emitting Diode glows when current flows from anode to cathode. Each color needs a different forward voltage. LEDs need a resistor to limit current or they burn out.",
                "A one-way valve that sparkles when water flows through it.",
                "R = (Vsupply − Vf) / I     (aim for 10–20 mA)",
                "More than ~30 mA will destroy a typical LED.", "Blue and white LEDs need about 3 V to light at all.");
        add(PartKind.NPN, "NPN Transistor", "Semiconductors", true, defaults("beta", 100.0, "mirror", false),
                List.of(PropSpec.range("beta", "Gain (β)", 10, 500, 1, ""), PropSpec.toggle("mirror", "Mirror")),
                "A transistor is an electrically controlled valve. A small current into the Base lets a much bigger current flow from Collector to Emitter (arrow points out).",
                "A small hand on a lever that controls a big floodgate.",
                "Ic ≈ β × Ib   (until it saturates)",
                "Base needs about 0.7 V above the emitter to turn on.", "Always use a base resistor to limit base current.",
                "Fully on = saturation (acts like a closed switch). Off = cutoff.");
        add(PartKind.PNP, "PNP Transistor", "Semiconductors", true, defaults("beta", 100.0, "mirror", false),
                List.of(PropSpec.range("beta", "Gain (β)", 10, 500, 1, ""), PropSpec.toggle("mirror", "Mirror")),
                "The mirror image of an NPN. Pulling current out of the Base lets current flow from Emitter (arrow points in) to Collector. Usually placed on the + side of a load.",
                "A floodgate that opens when you pull its lever down.",
                "Ic ≈ β × Ib",
                "Turn it on by pulling the base about 0.7 V below the emitter.");
    }

    /** Short value label shown next to a part on the board. */
    public static String label(Part p) {
        return switch (p.kind) {
            case BATTERY -> Si.fmt(p.num("voltage", 9), "V");
            case AC -> Si.fmt(p.num("amplitude", 9), "V") + " " + Si.fmt(p.num("frequency", 1), "Hz");
            case RESISTOR -> Si.fmt(p.num("resistance", 1000), "Ω");
            case CAPACITOR -> Si.fmt(p.num("capacitance", 1e-4), "F");
            case INDUCTOR -> Si.fmt(p.num("inductance", 1), "H");
            case LAMP -> Si.fmt(p.num("ratedVoltage", 6), "V") + " bulb";
            case NPN -> "NPN";
            case PNP -> "PNP";
            default -> null;
        };
    }
}
