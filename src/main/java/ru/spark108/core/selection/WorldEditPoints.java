package ru.spark108.core.selection;

import java.lang.reflect.Field;
import net.minecraft.util.ChunkCoordinates;

final class WorldEditPoints {
    // The cuboid retains its coordinates after //desel. Only the selector tracks which points are set.
    private static final ClassValue<Field[]> POSITIONS = new ClassValue<Field[]>() {
        @Override
        protected Field[] computeValue(Class<?> type) {
            for (Class<?> owner = type; owner != null; owner = owner.getSuperclass()) {
                Field[] fields = fields(owner, "position1", "position2");
                if (fields == null) {
                    fields = fields(owner, "pos1", "pos2");
                }
                if (fields != null) {
                    return fields;
                }
            }
            return new Field[0];
        }
    };

    private WorldEditPoints() {
    }

    static void read(Object selector, SelectionPreview preview) throws ReflectiveOperationException {
        Field[] fields = POSITIONS.get(selector.getClass());
        if (fields.length == 2) {
            preview.first = coordinates(fields[0].getType(), fields[0].get(selector));
            preview.second = coordinates(fields[1].getType(), fields[1].get(selector));
        }
    }

    static ChunkCoordinates coordinates(Class<?> vector, Object point) throws ReflectiveOperationException {
        return point == null ? null : new ChunkCoordinates((Integer) vector.getMethod("getBlockX").invoke(point),
                (Integer) vector.getMethod("getBlockY").invoke(point), (Integer) vector.getMethod("getBlockZ").invoke(point));
    }

    private static Field[] fields(Class<?> owner, String first, String second) {
        try {
            Field firstPosition = owner.getDeclaredField(first);
            Field secondPosition = owner.getDeclaredField(second);
            firstPosition.setAccessible(true);
            secondPosition.setAccessible(true);
            return new Field[] {firstPosition, secondPosition};
        } catch (NoSuchFieldException e) {
            return null;
        }
    }
}
