package com.spectrix.spectrix.detection;

import com.spectrix.spectrix.dto.CameraDtos;
import java.util.ArrayList;
import java.util.List;

/**
 * Polygon zone supporting both normalized {@code [0..1]} floats
 * (resolution-independent) and absolute pixel coordinates.
 */
public record Zone(String name, List<double[]> points) {

    public static Zone fromDefinition(CameraDtos.ZoneDefinition def) {
        if (def.polygon() != null && def.polygon().size() >= 3) {
            List<double[]> pts = new ArrayList<>();
            for (List<Double> p : def.polygon()) {
                if (p == null || p.size() < 2) {
                    throw new IllegalArgumentException(
                            "Polygon vertices in zone '" + def.name() + "' must have [x, y].");
                }
                pts.add(new double[] {p.get(0), p.get(1)});
            }
            return new Zone(def.name(), pts);
        }
        if (def.bbox() != null && def.bbox().size() == 4) {
            double x1 = def.bbox().get(0);
            double y1 = def.bbox().get(1);
            double x2 = def.bbox().get(2);
            double y2 = def.bbox().get(3);
            if (x2 <= x1 || y2 <= y1) {
                throw new IllegalArgumentException(
                        "Zone '" + def.name() + "' bbox must satisfy x2 > x1 and y2 > y1.");
            }
            return new Zone(
                    def.name(),
                    List.of(
                            new double[] {x1, y1},
                            new double[] {x2, y1},
                            new double[] {x2, y2},
                            new double[] {x1, y2}));
        }
        throw new IllegalArgumentException(
                "Zone '" + def.name() + "' must define either 'polygon' (3+ points) or 'bbox' [x1,y1,x2,y2].");
    }

    public boolean isNormalized() {
        for (double[] p : points) {
            if (p[0] < 0.0 || p[0] > 1.0 || p[1] < 0.0 || p[1] > 1.0) {
                return false;
            }
        }
        return true;
    }

    public List<double[]> toPixelPoints(int frameWidth, int frameHeight) {
        if (!isNormalized()) {
            return points;
        }
        List<double[]> scaled = new ArrayList<>(points.size());
        for (double[] p : points) {
            scaled.add(new double[] {p[0] * frameWidth, p[1] * frameHeight});
        }
        return scaled;
    }

    /** Pure-Java ray-casting point-in-polygon check. */
    public boolean containsPoint(double px, double py, int frameWidth, int frameHeight) {
        List<double[]> poly = toPixelPoints(frameWidth, frameHeight);
        boolean inside = false;
        int n = poly.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = poly.get(i)[0];
            double yi = poly.get(i)[1];
            double xj = poly.get(j)[0];
            double yj = poly.get(j)[1];
            boolean intersects =
                    ((yi > py) != (yj > py))
                            && (px < (xj - xi) * (py - yi) / ((yj - yi) + 1e-12) + xi);
            if (intersects) {
                inside = !inside;
            }
        }
        return inside;
    }
}
