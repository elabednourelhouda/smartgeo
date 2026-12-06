package ma.smartgeo.demo;

import java.util.ArrayList;
import java.util.List;

/**
 * Demo data only: builds a realistic day of GPS points.
 * "stay" = a few points around a place (every 5 min), "drive" = one point every 30 s along the real road.
 * Each point: {minutes from now, latitude, longitude, speed in m/s}.
 */
final class DemoDay {

    // Small GPS wobble when standing still (≈ 5–10 m), always the same so the demo is stable
    private static final double[][] WOBBLE = {{0, 0}, {0.00006, -0.00004}, {-0.00005, 0.00005}, {0.00003, 0.00007}, {-0.00004, -0.00006}};

    private final List<double[]> points = new ArrayList<>();

    List<double[]> points() {
        return points;
    }

    DemoDay stay(double[] place, double fromMin, double toMin) {
        int i = 0;
        for (double t = fromMin; t < toMin; t += 5) {
            double[] w = WOBBLE[i++ % WOBBLE.length];
            points.add(new double[]{t, place[0] + w[0], place[1] + w[1], 0});
        }
        points.add(new double[]{toMin, place[0], place[1], 0});
        return this;
    }

    /**
     * Drives from → to between 2 moments. share < 1 = still on the way (stops at that part of the road).
     * The point at fromMin is not added (it belongs to the previous stay); the end point is added only if lastPoint.
     */
    DemoDay drive(double[] from, double[] to, double fromMin, double toMin, double share, boolean lastPoint) {
        List<double[]> road = DemoRoads.between(from, to);
        double[] cumulative = new double[road.size()];
        for (int i = 1; i < road.size(); i++) {
            cumulative[i] = cumulative[i - 1] + meters(road.get(i - 1), road.get(i));
        }
        double length = cumulative[road.size() - 1] * share;
        double minutes = toMin - fromMin;
        int steps = Math.max(2, (int) Math.round(minutes * 2));   // one point every ~30 s
        float speed = (float) (length / (minutes * 60));
        int last = lastPoint ? steps : steps - 1;
        for (int k = 1; k <= last; k++) {
            double[] p = pointAt(road, cumulative, length * k / steps);
            points.add(new double[]{fromMin + minutes * k / steps, p[0], p[1], speed});
        }
        return this;
    }

    private static double[] pointAt(List<double[]> road, double[] cumulative, double distance) {
        int i = 0;
        while (i < road.size() - 2 && cumulative[i + 1] < distance) i++;
        double segment = cumulative[i + 1] - cumulative[i];
        double f = segment > 0 ? Math.min(1, (distance - cumulative[i]) / segment) : 0;
        double[] a = road.get(i);
        double[] b = road.get(i + 1);
        return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f};
    }

    private static double meters(double[] a, double[] b) {
        double r = 6_371_000;
        double dLat = Math.toRadians(b[0] - a[0]);
        double dLng = Math.toRadians(b[1] - a[1]);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(a[0])) * Math.cos(Math.toRadians(b[0])) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * r * Math.asin(Math.sqrt(h));
    }
}
