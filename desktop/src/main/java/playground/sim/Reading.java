package playground.sim;

/**
 * Solved electrical state of one part.
 *
 * @param currents   current flowing into the part at each terminal (A)
 * @param terminalV  voltage at each terminal
 * @param vab        V(a) - V(b) for two-terminal parts; V(c) - V(e) for transistors
 * @param current    current through the part from a to b; collector current for transistors
 * @param power      power absorbed (negative when supplying)
 * @param heat       thermal stress; the part burns out at 1
 * @param brightness light output of lamps and LEDs (1 = full)
 */
public record Reading(double[] currents, double[] terminalV, double vab, double current, double power, double heat,
                      double brightness) {
}
