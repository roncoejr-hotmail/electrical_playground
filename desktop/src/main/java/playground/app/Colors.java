package playground.app;

/** Neon palette helpers; all outputs are linear RGB for the HDR pipeline. */
public final class Colors {
    private Colors() {
    }

    static float lerp(double a, double b, double t) {
        return (float) (a + (b - a) * t);
    }

    static double clamp(double x, double lo, double hi) {
        return Math.max(lo, Math.min(hi, x));
    }

    /** HSL (degrees, 0..1, 0..1) to linear RGB. */
    public static float[] hsl(double h, double s, double l) {
        double c = (1 - Math.abs(2 * l - 1)) * s;
        double hp = ((h % 360) + 360) % 360 / 60;
        double x = c * (1 - Math.abs(hp % 2 - 1));
        double[] rgb = hp < 1 ? new double[]{c, x, 0} : hp < 2 ? new double[]{x, c, 0} : hp < 3 ? new double[]{0, c, x}
                : hp < 4 ? new double[]{0, x, c} : hp < 5 ? new double[]{x, 0, c} : new double[]{c, 0, x};
        double m = l - c / 2;
        return new float[]{lin(rgb[0] + m), lin(rgb[1] + m), lin(rgb[2] + m)};
    }

    public static float lin(double srgb) {
        return (float) Math.pow(clamp(srgb, 0, 1), 2.2);
    }

    /** Same scale as the web workbench: 0 V steel blue → gold at +vmax; magenta for negative. */
    public static float[] volt(double v, double vmax) {
        if (!Double.isFinite(v)) return hsl(215, 0.2, 0.4);
        double t = clamp(v / Math.max(vmax, 1e-3), -1, 1);
        if (t >= 0) return hsl(lerp(210, 45, t), lerp(0.35, 1, t), lerp(0.48, 0.62, t));
        return hsl(lerp(210, 300, -t), lerp(0.35, 0.9, -t), lerp(0.48, 0.64, -t));
    }

    public static float[] heat(double heat) {
        double t = clamp(heat, 0, 1);
        return hsl(lerp(210, 10, t), lerp(0.6, 1, t), lerp(0.85, 0.58, t));
    }

    /** Current-dot speed in grid units/s: logarithmic so both µA and A are visible. */
    public static double flowSpeed(double i) {
        double a = Math.abs(i);
        if (a < 1e-7) return 0;
        return Math.signum(i) * Math.min(11, 1.9 * Math.log10(1 + a / 1e-5));
    }

    public static int abgr(float r, float g, float b, float a) {
        return ((int) (clamp(a, 0, 1) * 255) << 24) | ((int) (clamp(b, 0, 1) * 255) << 16) | ((int) (clamp(g, 0, 1) * 255) << 8)
                | (int) (clamp(r, 0, 1) * 255);
    }
}
