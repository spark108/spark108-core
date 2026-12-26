package ru.spark108.core.selection;

import io.netty.buffer.ByteBuf;
import java.util.Arrays;

public final class SelectionShape {
    public enum Type { POLYGON, ELLIPSOID, CYLINDER, CONVEX }

    public final Type type;
    public final double[] coordinates;
    public final int[] faces;

    SelectionShape(Type type, double[] coordinates, int[] faces) {
        this.type = type;
        this.coordinates = coordinates;
        this.faces = faces;
    }

    boolean matches(SelectionShape other) {
        return other != null && type == other.type
                && Arrays.equals(coordinates, other.coordinates) && Arrays.equals(faces, other.faces);
    }

    static SelectionShape read(ByteBuf buffer) {
        Type[] types = Type.values();
        int ordinal = buffer.readUnsignedByte();
        if (ordinal >= types.length) {
            throw new IllegalArgumentException("Invalid selection shape");
        }
        Type type = types[ordinal];
        int length = buffer.readInt();
        if (length < 0 || length > (buffer.readableBytes() - Integer.BYTES) / Double.BYTES || length % 3 != 0) {
            throw new IllegalArgumentException("Invalid selection coordinates");
        }
        double[] coordinates = new double[length];
        for (int i = 0; i < length; i++) {
            coordinates[i] = buffer.readDouble();
            if (!Double.isFinite(coordinates[i])) {
                throw new IllegalArgumentException("Invalid selection coordinate");
            }
        }
        int count = buffer.readInt();
        if (count < 0 || count > buffer.readableBytes() / Integer.BYTES || count % 3 != 0) {
            throw new IllegalArgumentException("Invalid selection faces");
        }
        int[] faces = new int[count];
        for (int i = 0; i < count; i++) {
            int vertex = buffer.readInt();
            if (vertex < 0 || vertex >= coordinates.length / 3) {
                throw new IllegalArgumentException("Invalid selection vertex");
            }
            faces[i] = vertex;
        }
        if ((type == Type.ELLIPSOID || type == Type.CYLINDER) && length != 6) {
            throw new IllegalArgumentException("Invalid selection dimensions");
        }
        return new SelectionShape(type, coordinates, faces);
    }

    void write(ByteBuf buffer) {
        buffer.writeByte(type.ordinal()).writeInt(coordinates.length);
        for (double coordinate : coordinates) {
            buffer.writeDouble(coordinate);
        }
        buffer.writeInt(faces.length);
        for (int vertex : faces) {
            buffer.writeInt(vertex);
        }
    }
}
