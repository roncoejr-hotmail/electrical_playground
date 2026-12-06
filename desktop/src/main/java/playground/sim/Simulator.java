package playground.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Transient circuit simulator: modified nodal analysis with Newton-Raphson for diodes/LEDs/BJTs,
 * backward-Euler capacitors and inductors, battery internal resistance, heating and burnout.
 */
public final class Simulator {
    static final double VT = 0.025852;
    static final double GMIN = 1e-12;
    static final double WIRE_R = 1e-3;
    static final double SWITCH_ON_R = 0.01;
    static final double OPEN_G = 1e-10;
    static final double SOURCE_R = 0.2;
    static final double DIODE_IS = 1e-14;
    static final double BJT_IS = 1e-14;
    static final double BETA_R = 1;
    static final double THERMAL_TAU = 0.25;
    static final int MAX_ITER = 25;
    static final int MAX_SUBSTEP_DEPTH = 2;
    static final int SUBSTEPS = 4;
    public static final double SHORT_CIRCUIT_AMPS = 3;

    private static final class DevState {
        double vprev, iprev, vd, vbe, vbc, heat;
    }

    public double time = 0;
    public boolean converged = true;
    private Map<String, Reading> readings = new HashMap<>();
    private List<Part> parts = List.of();
    private Map<String, Integer> nodeOf = new HashMap<>();
    private final Map<String, int[]> partNodes = new HashMap<>();
    private int n = 0;
    private double[] v = new double[1];
    private final Map<String, DevState> state = new HashMap<>();
    private final List<Integer> ties = new ArrayList<>();
    private Set<String> broken = new HashSet<>();
    private boolean limited = false;
    private double[] A = new double[0];
    private double[] z = new double[0];

    public Map<String, Reading> readings() {
        return readings;
    }

    public Reading reading(String id) {
        return readings.get(id);
    }

    public void setCircuit(List<Part> newParts) {
        double[] oldV = v;
        Map<String, Integer> oldNodeOf = nodeOf;
        Set<String> wasBroken = broken;
        parts = List.copyOf(newParts);
        nodeOf = new HashMap<>();
        partNodes.clear();
        broken = new HashSet<>();
        for (Part p : parts) if (p.broken) broken.add(p.id);

        for (Part p : parts) if (p.kind == PartKind.GROUND) nodeOf.put(p.a.key(), 0);
        int next = 1;
        for (Part p : parts) {
            List<Pt> ts = Geometry.terminals(p);
            int[] nodes = new int[ts.size()];
            for (int i = 0; i < nodes.length; i++) {
                Integer idx = nodeOf.get(ts.get(i).key());
                if (idx == null) {
                    idx = next++;
                    nodeOf.put(ts.get(i).key(), idx);
                }
                nodes[i] = idx;
            }
            partNodes.put(p.id, nodes);
        }
        n = next;

        // Each island not connected to ground gets its own reference node.
        int[] parent = new int[next];
        for (int i = 0; i < next; i++) parent[i] = i;
        for (Part p : parts) {
            int[] nodes = partNodes.get(p.id);
            for (int i = 1; i < nodes.length; i++) parent[find(parent, nodes[i])] = find(parent, nodes[0]);
        }
        Map<Integer, Integer> preferred = new HashMap<>();
        for (Part p : parts) {
            if (p.kind == PartKind.BATTERY || p.kind == PartKind.AC) {
                int neg = partNodes.get(p.id)[0];
                preferred.putIfAbsent(find(parent, neg), neg);
            }
        }
        Set<Integer> seen = new HashSet<>();
        seen.add(find(parent, 0));
        ties.clear();
        for (int i = 1; i < next; i++) {
            int r = find(parent, i);
            if (seen.add(r)) ties.add(preferred.getOrDefault(r, i));
        }

        v = new double[next];
        for (Map.Entry<String, Integer> e : nodeOf.entrySet()) {
            Integer old = oldNodeOf.get(e.getKey());
            if (e.getValue() != 0 && old != null && old < oldV.length) v[e.getValue()] = oldV[old];
        }

        Set<String> ids = new HashSet<>();
        for (Part p : parts) ids.add(p.id);
        state.keySet().retainAll(ids);
        for (Part p : parts) {
            DevState st = state.get(p.id);
            if (st == null || (!p.broken && (wasBroken.contains(p.id) || st.heat >= 1))) state.put(p.id, new DevState());
        }

        int m = Math.max(next - 1, 0);
        A = new double[m * m];
        z = new double[m];
        computeReadings(0);
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    public void reset() {
        time = 0;
        java.util.Arrays.fill(v, 0);
        for (Part p : parts) {
            DevState st = new DevState();
            DevState old = state.get(p.id);
            if (old != null) st.heat = old.heat;
            state.put(p.id, st);
        }
        computeReadings(0);
    }

    /** Voltage of the node at grid point p, or NaN when nothing connects there. */
    public double nodeVoltage(Pt p) {
        Integer idx = nodeOf.get(p.key());
        return idx == null ? Double.NaN : v[idx];
    }

    /** Advance by dt seconds. Returns ids of parts that burned out during this step. */
    public List<String> step(double dt) {
        return advance(dt, 0);
    }

    private List<String> advance(double dt, int depth) {
        int m = n - 1;
        if (m <= 0) {
            time += dt;
            return List.of();
        }
        boolean nonlinear = false;
        for (Part p : parts) if (!broken.contains(p.id) && p.kind.isNonlinear()) nonlinear = true;
        int maxIter = nonlinear ? MAX_ITER : 1;
        double[] vStart = v.clone();
        converged = false;
        for (int iter = 0; iter < maxIter; iter++) {
            java.util.Arrays.fill(A, 0);
            java.util.Arrays.fill(z, 0);
            limited = false;
            for (Part p : parts) stamp(p, dt);
            for (int i = 0; i < m; i++) A[i * m + i] += GMIN;
            for (int t : ties) A[(t - 1) * m + (t - 1)] += 1;
            double[] x = Linalg.solve(A, z, m);
            double delta = 0;
            for (int i = 0; i < m; i++) {
                delta = Math.max(delta, Math.abs(x[i] - v[i + 1]));
                v[i + 1] = x[i];
            }
            if (!nonlinear || (iter > 0 && delta < 1e-7 && !limited)) {
                converged = true;
                break;
            }
        }
        if (!converged && depth < MAX_SUBSTEP_DEPTH) {
            // Retry with smaller timesteps rather than trusting (and heating parts with) a failed solve.
            System.arraycopy(vStart, 0, v, 0, v.length);
            List<String> burned = new ArrayList<>();
            for (int k = 0; k < SUBSTEPS; k++) burned.addAll(advance(dt / SUBSTEPS, depth + 1));
            return burned;
        }
        for (int i = 1; i < n; i++) if (!Double.isFinite(v[i])) v[i] = 0;

        time += dt;
        for (Part p : parts) {
            DevState st = state.get(p.id);
            int[] nd = partNodes.get(p.id);
            if (p.kind == PartKind.CAPACITOR && !broken.contains(p.id)) {
                double vnew = v[nd[0]] - v[nd[1]];
                st.iprev = (p.num("capacitance", 1e-4) / dt) * (vnew - st.vprev);
                st.vprev = vnew;
            }
            if (p.kind == PartKind.INDUCTOR) {
                double L = p.num("inductance", 1);
                st.iprev = broken.contains(p.id) ? 0 : st.iprev + (dt / L) * (v[nd[0]] - v[nd[1]]);
            }
        }
        // Don't accumulate heat from an unconverged solution.
        return computeReadings(converged ? dt : 0);
    }

    private static double[] safeExp(double x) {
        if (x > 80) {
            double e = Math.exp(80);
            return new double[]{e * (1 + x - 80), e};
        }
        double e = Math.exp(x);
        return new double[]{e, e};
    }

    /** SPICE-style junction voltage limiting for Newton-Raphson stability. */
    private static double pnjlim(double vnew, double vold, double vt, double vcrit) {
        if (vnew > vcrit && Math.abs(vnew - vold) > 2 * vt) {
            if (vold > 0) {
                double arg = 1 + (vnew - vold) / vt;
                return arg > 0 ? vold + vt * Math.log(arg) : vcrit;
            }
            return vt * Math.log(vnew / vt);
        }
        return vnew;
    }

    /** [Is, n·Vt] for a diode or LED. */
    private static double[] diodeParams(Part p) {
        if (p.kind == PartKind.LED) {
            double nvt = 2 * VT;
            double vf = Catalog.ledColor(p.props.get("color")).vf();
            return new double[]{0.01 / Math.exp(vf / nvt), nvt};
        }
        return new double[]{DIODE_IS, VT};
    }

    private double sourceVoltage(Part p, double t) {
        if (p.kind == PartKind.BATTERY) return p.num("voltage", 9);
        return p.num("amplitude", 9) * Math.sin(2 * Math.PI * p.num("frequency", 1) * t);
    }

    private void stamp(Part p, double dt) {
        int[] nodes = partNodes.get(p.id);
        int a = nodes[0];
        int b = nodes.length > 1 ? nodes[1] : 0;
        DevState st = state.get(p.id);
        if (broken.contains(p.id)) {
            if (nodes.length == 2) stampG(a, b, OPEN_G);
            return;
        }
        switch (p.kind) {
            case GROUND -> {
            }
            case WIRE -> stampG(a, b, 1 / WIRE_R);
            case RESISTOR -> stampG(a, b, 1 / Math.max(p.num("resistance", 1000), 1e-6));
            case LAMP -> {
                double vr = p.num("ratedVoltage", 6);
                stampG(a, b, Catalog.LAMP_POWER / (vr * vr));
            }
            case SWITCH -> stampG(a, b, p.flag("closed") ? 1 / SWITCH_ON_R : OPEN_G);
            case BATTERY, AC -> {
                double g = 1 / SOURCE_R;
                stampG(a, b, g);
                stampI(a, b, sourceVoltage(p, time + dt) * g);
            }
            case CAPACITOR -> {
                double g = dt > 0 ? p.num("capacitance", 1e-4) / dt : OPEN_G;
                stampG(a, b, g);
                stampI(a, b, -g * st.vprev);
            }
            case INDUCTOR -> {
                stampG(a, b, dt / p.num("inductance", 1));
                stampI(a, b, st.iprev);
            }
            case DIODE, LED -> {
                double[] dp = diodeParams(p);
                double is = dp[0], nvt = dp[1];
                double vraw = v[a] - v[b];
                double vcrit = nvt * Math.log(nvt / (Math.sqrt(2) * is));
                double vd = pnjlim(vraw, st.vd, nvt, vcrit);
                if (vd != vraw) limited = true;
                st.vd = vd;
                double[] e = safeExp(vd / nvt);
                double id = is * (e[0] - 1);
                double g = (is * e[1]) / nvt + GMIN;
                double ilin = id + g * (vraw - vd) + GMIN * vd;
                stampNL(new int[]{a, b}, new double[]{ilin, -ilin}, new double[][]{{g, -g}, {-g, g}});
            }
            case NPN, PNP -> {
                int nb = nodes[0], nc = nodes[1], ne = nodes[2];
                double pol = p.kind == PartKind.NPN ? 1 : -1;
                double betaF = p.num("beta", 100);
                double vbeRaw = pol * (v[nb] - v[ne]);
                double vbcRaw = pol * (v[nb] - v[nc]);
                double vcrit = VT * Math.log(VT / (Math.sqrt(2) * BJT_IS));
                double vbe = pnjlim(vbeRaw, st.vbe, VT, vcrit);
                double vbc = pnjlim(vbcRaw, st.vbc, VT, vcrit);
                if (vbe != vbeRaw || vbc != vbcRaw) limited = true;
                st.vbe = vbe;
                st.vbc = vbc;
                double[] eF = safeExp(vbe / VT);
                double[] eR = safeExp(vbc / VT);
                double gF = (BJT_IS * eF[1]) / VT + GMIN;
                double gR = (BJT_IS * eR[1]) / VT + GMIN;
                double iF = BJT_IS * (eF[0] - 1) + gF * (vbeRaw - vbe);
                double iR = BJT_IS * (eR[0] - 1) + gR * (vbcRaw - vbc);
                double ic = iF - iR * (1 + 1 / BETA_R);
                double ib = iF / betaF + iR / BETA_R;
                double[] dIc = {gF, -gR * (1 + 1 / BETA_R)};
                double[] dIb = {gF / betaF, gR / BETA_R};
                double[] dIe = {-(dIc[0] + dIb[0]), -(dIc[1] + dIb[1])};
                stampNL(new int[]{nb, nc, ne}, new double[]{pol * ib, pol * ic, -pol * (ib + ic)},
                        new double[][]{row(dIb), row(dIc), row(dIe)});
            }
        }
    }

    private static double[] row(double[] d) {
        return new double[]{d[0] + d[1], -d[1], -d[0]};
    }

    private void stampG(int a, int b, double g) {
        int m = n - 1;
        if (a > 0) A[(a - 1) * m + (a - 1)] += g;
        if (b > 0) A[(b - 1) * m + (b - 1)] += g;
        if (a > 0 && b > 0) {
            A[(a - 1) * m + (b - 1)] -= g;
            A[(b - 1) * m + (a - 1)] -= g;
        }
    }

    /** Constant current i flowing through the device from a to b. */
    private void stampI(int a, int b, double i) {
        if (a > 0) z[a - 1] -= i;
        if (b > 0) z[b - 1] += i;
    }

    /** Linearized nonlinear device: I[k] = current into terminal k, J[k][j] = dI[k]/dV[j]. */
    private void stampNL(int[] nodes, double[] I, double[][] J) {
        int m = n - 1;
        for (int k = 0; k < nodes.length; k++) {
            int nk = nodes[k];
            if (nk == 0) continue;
            double rhs = -I[k];
            for (int j = 0; j < nodes.length; j++) {
                int nj = nodes[j];
                rhs += J[k][j] * v[nj];
                if (nj > 0) A[(nk - 1) * m + (nj - 1)] += J[k][j];
            }
            z[nk - 1] += rhs;
        }
    }

    private double[] terminalCurrents(Part p) {
        int[] nodes = partNodes.get(p.id);
        if (broken.contains(p.id)) return new double[nodes.length];
        int a = nodes[0];
        int b = nodes.length > 1 ? nodes[1] : 0;
        DevState st = state.get(p.id);
        double vab = v[a] - v[b];
        double i = switch (p.kind) {
            case GROUND -> 0;
            case WIRE -> vab / WIRE_R;
            case RESISTOR -> vab / Math.max(p.num("resistance", 1000), 1e-6);
            case LAMP -> {
                double vr = p.num("ratedVoltage", 6);
                yield vab * Catalog.LAMP_POWER / (vr * vr);
            }
            case SWITCH -> p.flag("closed") ? vab / SWITCH_ON_R : vab * OPEN_G;
            case BATTERY, AC -> (vab + sourceVoltage(p, time)) / SOURCE_R;
            case CAPACITOR, INDUCTOR -> st.iprev;
            case DIODE, LED -> {
                double[] dp = diodeParams(p);
                yield dp[0] * (safeExp(vab / dp[1])[0] - 1);
            }
            case NPN, PNP -> Double.NaN;
        };
        if (p.kind == PartKind.GROUND) return new double[]{0};
        if (!p.kind.isTransistor()) return new double[]{i, -i};
        int nb = nodes[0], nc = nodes[1], ne = nodes[2];
        double pol = p.kind == PartKind.NPN ? 1 : -1;
        double betaF = p.num("beta", 100);
        double iF = BJT_IS * (safeExp(pol * (v[nb] - v[ne]) / VT)[0] - 1);
        double iR = BJT_IS * (safeExp(pol * (v[nb] - v[nc]) / VT)[0] - 1);
        double ic = iF - iR * (1 + 1 / BETA_R);
        double ib = iF / betaF + iR / BETA_R;
        return new double[]{pol * ib, pol * ic, -pol * (ib + ic)};
    }

    private List<String> computeReadings(double dt) {
        List<String> burned = new ArrayList<>();
        Map<String, Reading> out = new HashMap<>();
        for (Part p : parts) {
            int[] nodes = partNodes.get(p.id);
            DevState st = state.get(p.id);
            double[] tv = new double[nodes.length];
            for (int k = 0; k < nodes.length; k++) tv[k] = v[nodes[k]];
            double[] currents = terminalCurrents(p);
            double power = 0;
            for (int k = 0; k < nodes.length; k++) power += tv[k] * currents[k];
            boolean bjt = p.kind.isTransistor();
            double vab = bjt ? tv[1] - tv[2] : nodes.length > 1 ? tv[0] - tv[1] : 0;
            double current = bjt ? currents[1] : currents[0];
            double stress = 0;
            double brightness = 0;
            switch (p.kind) {
                case RESISTOR -> stress = power / (2 * p.num("rating", 0.25));
                case LAMP -> {
                    brightness = Math.max(power, 0) / Catalog.LAMP_POWER;
                    stress = power / (3 * Catalog.LAMP_POWER);
                }
                case LED -> {
                    brightness = Math.max(current, 0) / 0.02;
                    stress = current / (Catalog.LED_MAX_CURRENT * 1.33);
                }
                case DIODE -> stress = Math.abs(current);
                case CAPACITOR -> stress = Math.abs(vab) / (1.2 * p.num("rating", 16));
                case NPN, PNP -> stress = power;
                default -> {
                }
            }
            if (dt > 0 && !broken.contains(p.id)) {
                st.heat += (stress - st.heat) * Math.min(1, dt / THERMAL_TAU);
                if (st.heat < 0) st.heat = 0;
                boolean burns = p.kind == PartKind.CAPACITOR ? stress >= 1 : st.heat >= 1;
                if (burns) {
                    burned.add(p.id);
                    broken.add(p.id);
                }
            }
            out.put(p.id, new Reading(currents, tv, vab, current, power, st.heat, brightness));
        }
        readings = out;
        return burned;
    }
}
