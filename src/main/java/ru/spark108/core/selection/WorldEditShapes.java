package ru.spark108.core.selection;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import static ru.spark108.core.selection.SelectionShape.Type.*;

/** Reads the common NeoForge and Bukkit WorldEdit geometry without loading either API on the client. */
final class WorldEditShapes {
    private WorldEditShapes() {
    }

    static void read(Object selector, Class<?> selectorType, SelectionPreview preview)
            throws ReflectiveOperationException {
        Object region = selectorType.getMethod("getIncompleteRegion").invoke(selector);
        switch (region.getClass().getSimpleName()) {
            case "CuboidRegion":
                WorldEditPoints.read(selector, preview);
                return;
            case "Polygonal2DRegion":
                preview.shape = polygon(region);
                break;
            case "ConvexPolyhedralRegion":
                preview.shape = convex(region);
                break;
            case "EllipsoidRegion":
                if (preview.bounds != null) {
                    preview.shape = curved(region, ELLIPSOID);
                }
                break;
            case "CylinderRegion":
                if (preview.bounds != null) {
                    preview.shape = curved(region, CYLINDER);
                }
                break;
            default:
                return;
        }
        if (preview.shape != null) {
            Method primary = selectorType.getMethod("getPrimaryPosition");
            try {
                preview.first = WorldEditPoints.coordinates(primary.getReturnType(), primary.invoke(selector));
            } catch (InvocationTargetException e) {
                if (!e.getCause().getClass().getName().equals("com.sk89q.worldedit.IncompleteRegionException")) {
                    throw e;
                }
            }
        }
    }

    private static SelectionShape polygon(Object region) throws ReflectiveOperationException {
        Collection<?> points = (Collection<?>) call(region, "getPoints");
        if (points.isEmpty()) {
            return null;
        }
        double[] vertices = new double[points.size() * 3];
        int y = ((Number) call(region, "getMinimumY")).intValue();
        int i = 0;
        for (Object point : points) {
            vertices[i++] = axis(point, "x");
            vertices[i++] = y;
            vertices[i++] = axis(point, "z");
        }
        return new SelectionShape(POLYGON, vertices, new int[0]);
    }

    private static SelectionShape convex(Object region) throws ReflectiveOperationException {
        Collection<?> points = (Collection<?>) call(region, "getVertices");
        if (points.isEmpty()) {
            return null;
        }
        double[] vertices = new double[points.size() * 3];
        Map<Object, Integer> indices = new HashMap<>();
        int vertex = 0;
        for (Object point : points) {
            // Region vertices are BlockVector3, but Triangle.getVertex returns Vector3.
            indices.put(call(point, "toVector3"), vertex);
            int i = 3 * vertex++;
            vertices[i] = axis(point, "x");
            vertices[i + 1] = axis(point, "y");
            vertices[i + 2] = axis(point, "z");
        }
        Collection<?> triangles = (Collection<?>) call(region, "getTriangles");
        int[] faces = new int[3 * triangles.size()];
        int i = 0;
        for (Object triangle : triangles) {
            Method getVertex = triangle.getClass().getMethod("getVertex", int.class);
            for (int corner = 0; corner < 3; corner++) {
                faces[i++] = indices.get(getVertex.invoke(triangle, corner));
            }
        }
        return new SelectionShape(CONVEX, vertices, faces);
    }

    private static SelectionShape curved(Object region, SelectionShape.Type type) throws ReflectiveOperationException {
        Object center = call(region, "getCenter");
        Object radius = call(region, "getRadius");
        return new SelectionShape(type, new double[] {axis(center, "x") + 0.5D, axis(center, "y") + 0.5D,
                axis(center, "z") + 0.5D, axis(radius, "x") + 0.5D,
                type == ELLIPSOID ? axis(radius, "y") + 0.5D : 0.0D, axis(radius, "z") + 0.5D}, new int[0]);
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static double axis(Object vector, String method) throws ReflectiveOperationException {
        return ((Number) call(vector, method)).doubleValue();
    }
}
