package playground.sim;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SI-prefix formatting and parsing, e.g. 0.0045 A -> "4.5 mA". */
public final class Si {
    private static final double[] SCALES = {1e6, 1e3, 1, 1e-3, 1e-6, 1e-9, 1e-12};
    private static final String[] PREFIXES = {"M", "k", "", "m", "µ", "n", "p"};
    private static final Pattern PATTERN = Pattern.compile("^(-?\\d*\\.?\\d+(?:[eE][-+]?\\d+)?)\\s*([pnuµmkKM]?)[A-Za-zΩ]*$");
    private static final Map<String, Double> MULT = Map.of("p", 1e-12, "n", 1e-9, "u", 1e-6, "µ", 1e-6, "m", 1e-3, "", 1.0,
            "k", 1e3, "K", 1e3, "M", 1e6);

    private Si() {
    }

    public static String fmt(double value, String unit) {
        return fmt(value, unit, 3);
    }

    public static String fmt(double value, String unit, int digits) {
        if (!Double.isFinite(value)) return "— " + unit;
        double abs = Math.abs(value);
        if (abs < 1e-12) return "0 " + unit;
        int k = SCALES.length - 1;
        for (int i = 0; i < SCALES.length; i++) {
            if (abs >= SCALES[i] * 0.9995) {
                k = i;
                break;
            }
        }
        BigDecimal scaled = new BigDecimal(value / SCALES[k]).round(new MathContext(digits));
        return scaled.stripTrailingZeros().toPlainString() + " " + PREFIXES[k] + unit;
    }

    /** Parse "4.7k", "100u", "2.2 µF", "1e+3" into a number, or null. */
    public static Double parse(String text) {
        Matcher m = PATTERN.matcher(text.trim());
        if (!m.find()) return null;
        double v = Double.parseDouble(m.group(1)) * MULT.get(m.group(2));
        return Double.isFinite(v) ? v : null;
    }
}
