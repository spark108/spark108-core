package ru.spark108.core.client;

import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.DoubleStream;
import ru.spark108.core.selection.SelectionShape;

final class SelectionShapeMesh {
    private static final int CIRCLE_STEPS = 32;

    final double[] triangles;
    final double[] edges;

    private SelectionShapeMesh(Builder builder) {
        triangles = builder.triangles.build().toArray();
        edges = builder.edges.build().toArray();
    }

    static SelectionShapeMesh create(SelectionShape shape, int[] bounds) {
        Builder builder = new Builder();
        if (bounds != null) {
            double[] values = shape.coordinates;
            switch (shape.type) {
                case POLYGON:
                    polygon(builder, values, bounds[1], bounds[4] + 1.0D);
                    break;
                case CYLINDER:
                    cylinder(builder, values, bounds[1], bounds[4] + 1.0D);
                    break;
                case ELLIPSOID:
                    ellipsoid(builder, values);
                    break;
                case CONVEX:
                    convex(builder, values, shape.faces);
                    break;
                default:
                    break;
            }
        }
        return new SelectionShapeMesh(builder);
    }

    private static void polygon(Builder mesh, double[] points, double bottom, double top) {
        int size = points.length / 3;
        if (size < 3) {
            return;
        }
        double winding = 0;
        for (int i = 0; i < size; i++) {
            int j = 3 * ((i + 1) % size);
            int k = 3 * i;
            winding += points[k] * points[j + 2] - points[j] * points[k + 2];
        }
        double[][] lower = new double[size][];
        double[][] upper = new double[size][];
        for (int i = 0; i < size; i++) {
            int offset = 3 * (winding < 0 ? size - 1 - i : i);
            double x = points[offset] + 0.5D;
            double z = points[offset + 2] + 0.5D;
            lower[i] = new double[] {x, bottom, z};
            upper[i] = new double[] {x, top, z};
        }
        walls(mesh, lower, upper, 1);
        polygonCaps(mesh, lower, bottom, top);
    }

    private static void polygonCaps(Builder mesh, double[][] ring, double bottom, double top) {
        // Resolve intersections before pairing edges. A triangle fan would fill concavities.
        Path2D.Double path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        path.moveTo(ring[0][0], ring[0][2]);
        for (int i = 1; i < ring.length; i++) {
            path.lineTo(ring[i][0], ring[i][2]);
        }
        path.closePath();

        List<Edge> edges = new ArrayList<>();
        TreeSet<Double> levels = new TreeSet<>();
        double[] xy = new double[6];
        double startX = 0, startZ = 0, lastX = 0, lastZ = 0;
        for (PathIterator it = new Area(path).getPathIterator(null); !it.isDone(); it.next()) {
            int type = it.currentSegment(xy);
            if (type == PathIterator.SEG_MOVETO) {
                startX = lastX = xy[0];
                startZ = lastZ = xy[1];
                continue;
            }
            double x = type == PathIterator.SEG_CLOSE ? startX : xy[0];
            double z = type == PathIterator.SEG_CLOSE ? startZ : xy[1];
            if (lastZ != z) {
                edges.add(lastZ < z ? new Edge(lastX, lastZ, x, z) : new Edge(x, z, lastX, lastZ));
                levels.add(lastZ);
                levels.add(z);
            }
            lastX = x;
            lastZ = z;
        }

        // Between consecutive vertex heights each pair of edges bounds a trapezoid.
        edges.sort(Comparator.comparingDouble(Edge::z0));
        List<Edge> active = new ArrayList<>();
        int next = 0;
        for (double z0 : levels) {
            Double z1 = levels.higher(z0);
            if (z1 == null) {
                break;
            }
            active.removeIf(edge -> edge.z1 <= z0);
            while (next < edges.size() && edges.get(next).z0 <= z0) {
                active.add(edges.get(next++));
            }
            active.sort(Comparator.comparingDouble(edge -> edge.xAt((z0 + z1) * 0.5)));
            for (int i = 1; i < active.size(); i += 2) {
                Edge left = active.get(i - 1);
                Edge right = active.get(i);
                cap(mesh, left, right, z0, z1, bottom);
                cap(mesh, right, left, z0, z1, top);
            }
        }
    }

    private record Edge(double x0, double z0, double x1, double z1) {
        double xAt(double z) {
            return z == z1 ? x1 : x0 + (x1 - x0) * ((z - z0) / (z1 - z0));
        }
    }

    private static void cap(Builder mesh, Edge a, Edge b, double z0, double z1, double y) {
        double[] p = {a.xAt(z0), y, z0};
        double[] q = {b.xAt(z0), y, z0};
        double[] r = {b.xAt(z1), y, z1};
        double[] s = {a.xAt(z1), y, z1};
        if (p[0] != q[0]) {
            mesh.triangle(p, q, r);
        }
        if (s[0] != r[0]) {
            mesh.triangle(p, r, s);
        }
    }

    private static void cylinder(Builder mesh, double[] values, double bottom, double top) {
        double[][] lower = new double[CIRCLE_STEPS][];
        double[][] upper = new double[CIRCLE_STEPS][];
        double[] base = {values[0], bottom, values[2]};
        double[] cap = {values[0], top, values[2]};
        for (int i = 0; i < CIRCLE_STEPS; i++) {
            double angle = 2 * Math.PI * i / CIRCLE_STEPS;
            double x = values[0] + values[3] * Math.cos(angle);
            double z = values[2] + values[5] * Math.sin(angle);
            lower[i] = new double[] {x, bottom, z};
            upper[i] = new double[] {x, top, z};
        }
        walls(mesh, lower, upper, 4);
        for (int i = 0; i < CIRCLE_STEPS; i++) {
            int next = (i + 1) % CIRCLE_STEPS;
            mesh.triangle(base, lower[i], lower[next]);
            mesh.triangle(cap, upper[next], upper[i]);
        }
    }

    private static void walls(Builder mesh, double[][] lower, double[][] upper, int verticalStep) {
        for (int i = 0; i < lower.length; i++) {
            int next = (i + 1) % lower.length;
            mesh.triangle(lower[i], upper[i], upper[next]);
            mesh.triangle(lower[i], upper[next], lower[next]);
            mesh.edge(lower[i], lower[next]);
            mesh.edge(upper[i], upper[next]);
            if (i % verticalStep == 0) {
                mesh.edge(lower[i], upper[i]);
            }
        }
    }

    private static void ellipsoid(Builder mesh, double[] values) {
        int latitudes = CIRCLE_STEPS / 2;
        double[][] lower = ellipsoidRing(values, -Math.PI / 2);
        for (int row = 1; row <= latitudes; row++) {
            double[][] upper = ellipsoidRing(values, -Math.PI / 2 + Math.PI * row / latitudes);
            for (int i = 0; i < CIRCLE_STEPS; i++) {
                int next = (i + 1) % CIRCLE_STEPS;
                mesh.triangle(lower[i], upper[i], upper[next]);
                mesh.triangle(lower[i], upper[next], lower[next]);
                if (row % 4 == 0 && row != latitudes) {
                    mesh.edge(upper[i], upper[next]);
                }
                if (i % 4 == 0) {
                    mesh.edge(lower[i], upper[i]);
                }
            }
            lower = upper;
        }
    }

    private static double[][] ellipsoidRing(double[] values, double latitude) {
        double[][] ring = new double[CIRCLE_STEPS][];
        double y = values[1] + values[4] * Math.sin(latitude);
        double fraction = Math.cos(latitude);
        for (int i = 0; i < CIRCLE_STEPS; i++) {
            double angle = 2 * Math.PI * i / CIRCLE_STEPS;
            ring[i] = new double[] {values[0] + values[3] * fraction * Math.cos(angle), y,
                    values[2] + values[5] * fraction * Math.sin(angle)};
        }
        return ring;
    }

    private static void convex(Builder mesh, double[] values, int[] faces) {
        double[][] points = new double[values.length / 3][];
        double[] center = new double[3];
        for (int i = 0; i < points.length; i++) {
            double[] point = {values[3 * i] + 0.5D, values[3 * i + 1] + 0.5D, values[3 * i + 2] + 0.5D};
            points[i] = point;
            for (int axis = 0; axis < center.length; axis++) {
                center[axis] += point[axis] / points.length;
            }
        }
        Set<Long> edges = new HashSet<>();
        for (int i = 0; i < faces.length; i += 3) {
            int a = faces[i];
            int b = faces[i + 1];
            int c = faces[i + 2];
            if (pointsInward(points[a], points[b], points[c], center)) {
                mesh.triangle(points[a], points[c], points[b]);
            } else {
                mesh.triangle(points[a], points[b], points[c]);
            }
            addEdge(mesh, edges, points, a, b);
            addEdge(mesh, edges, points, b, c);
            addEdge(mesh, edges, points, c, a);
        }
    }

    private static boolean pointsInward(double[] a, double[] b, double[] c, double[] center) {
        double abX = b[0] - a[0];
        double abY = b[1] - a[1];
        double abZ = b[2] - a[2];
        double acX = c[0] - a[0];
        double acY = c[1] - a[1];
        double acZ = c[2] - a[2];
        return (abY * acZ - abZ * acY) * (center[0] - a[0])
                + (abZ * acX - abX * acZ) * (center[1] - a[1])
                + (abX * acY - abY * acX) * (center[2] - a[2]) > 0;
    }

    private static void addEdge(Builder mesh, Set<Long> edges, double[][] points, int a, int b) {
        long key = ((long) Math.min(a, b) << 32) | Math.max(a, b);
        if (edges.add(key)) {
            mesh.edge(points[a], points[b]);
        }
    }

    private static final class Builder {
        final DoubleStream.Builder triangles = DoubleStream.builder();
        final DoubleStream.Builder edges = DoubleStream.builder();

        void triangle(double[] a, double[] b, double[] c) {
            vertex(triangles, a);
            vertex(triangles, b);
            vertex(triangles, c);
        }

        void edge(double[] a, double[] b) {
            vertex(edges, a);
            vertex(edges, b);
        }

        private static void vertex(DoubleStream.Builder output, double[] point) {
            output.add(point[0]).add(point[1]).add(point[2]);
        }
    }
}
