package dev.afterglow.flight;

import java.util.function.IntToDoubleFunction;

/** Pure, bounded prediction in discrete server ticks. */
final class ApproachWindow {
    private ApproachWindow() {}

    static double altitude(double x, double y, double z, double radius, boolean sphere) {
        if (sphere) return Math.max(0, Math.sqrt(x * x + y * y + z * z) - radius);
        double dx = Math.max(0, Math.abs(x) - radius);
        double dy = Math.max(0, Math.abs(y) - radius);
        double dz = Math.max(0, Math.abs(z) - radius);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // DeepSpaceInstance tests the propagated point but projects the position from the
    // PREVIOUS step. A single tick's difference can move the target dozens of chunks.
    static int lastOutsideTick(int scale, double threshold, IntToDoubleFunction altitude) {
        return lastOutsideTick(scale, threshold, 60, altitude);
    }

    static int lastOutsideTick(int scale, double threshold, int horizon, IntToDoubleFunction altitude) {
        if (scale < 1 || scale > 60 || !Double.isFinite(threshold) || threshold <= 0) return -1;
        int end = scale == 1 ? Math.min(320, horizon) : Math.min(60, 240 / scale);
        double initial = altitude.applyAsDouble(0);
        if (!Double.isFinite(initial) || initial < threshold) return -1;
        int lo = 0;
        while (lo < end) {
            int hi = Math.min(end, lo + (lo < 60 ? 5 : 20));
            double h = altitude.applyAsDouble(hi);
            if (!Double.isFinite(h)) return -1;
            if (h < threshold) {
                while (hi - lo > 1) {
                    int mid = (lo + hi) >>> 1;
                    double atMid = altitude.applyAsDouble(mid);
                    if (!Double.isFinite(atMid)) return -1;
                    if (atMid < threshold) hi = mid;
                    else lo = mid;
                }
                return lo;
            }
            lo = hi;
        }
        return -1;
    }
}
