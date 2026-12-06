package playground.sim;

public enum PartKind {
    WIRE, BATTERY, AC, GROUND, RESISTOR, CAPACITOR, INDUCTOR, LAMP, SWITCH, DIODE, LED, NPN, PNP;

    public boolean isTransistor() {
        return this == NPN || this == PNP;
    }

    public boolean isNonlinear() {
        return this == DIODE || this == LED || isTransistor();
    }
}
