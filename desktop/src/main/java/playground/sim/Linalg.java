package playground.sim;

final class Linalg {
    private Linalg() {
    }

    /** Solve A x = b in place using Gaussian elimination with partial pivoting. A is row-major n×n. */
    static double[] solve(double[] A, double[] b, int n) {
        for (int col = 0; col < n; col++) {
            int pivot = col;
            double best = Math.abs(A[col * n + col]);
            for (int r = col + 1; r < n; r++) {
                double v = Math.abs(A[r * n + col]);
                if (v > best) {
                    best = v;
                    pivot = r;
                }
            }
            if (best < 1e-300) continue;
            if (pivot != col) {
                for (int c = 0; c < n; c++) {
                    double t = A[col * n + c];
                    A[col * n + c] = A[pivot * n + c];
                    A[pivot * n + c] = t;
                }
                double t = b[col];
                b[col] = b[pivot];
                b[pivot] = t;
            }
            double d = A[col * n + col];
            for (int r = col + 1; r < n; r++) {
                double f = A[r * n + col] / d;
                if (f == 0) continue;
                for (int c = col; c < n; c++) A[r * n + c] -= f * A[col * n + c];
                b[r] -= f * b[col];
            }
        }
        double[] x = new double[n];
        for (int r = n - 1; r >= 0; r--) {
            double s = b[r];
            for (int c = r + 1; c < n; c++) s -= A[r * n + c] * x[c];
            double d = A[r * n + r];
            x[r] = Math.abs(d) < 1e-300 ? 0 : s / d;
        }
        return x;
    }
}
