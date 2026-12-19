package ru.spark108.core.selection;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import java.util.Objects;
import net.minecraft.util.ChunkCoordinates;
import ru.spark108.core.Spark108Core;

public final class SelectionPreview implements IMessage {
    public int dimension;
    public boolean worldEdit;
    public int[] bounds;
    public ChunkCoordinates first;
    public ChunkCoordinates second;
    public SelectionShape shape;

    public SelectionPreview() {
    }

    SelectionPreview(int dimension, boolean worldEdit) {
        this.dimension = dimension;
        this.worldEdit = worldEdit;
    }

    void setBounds(Selection selection) {
        if (selection != null) {
            bounds = new int[] {selection.minX, selection.minY, selection.minZ,
                    selection.maxX, selection.maxY, selection.maxZ};
        }
    }

    boolean isEmpty() {
        return bounds == null && first == null && second == null && shape == null;
    }

    boolean matches(SelectionPreview other) {
        return other != null && dimension == other.dimension && worldEdit == other.worldEdit
                && Arrays.equals(bounds, other.bounds)
                && Objects.equals(first, other.first) && Objects.equals(second, other.second)
                && (shape == null ? other.shape == null : shape.matches(other.shape));
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        dimension = buffer.readInt();
        worldEdit = buffer.readBoolean();
        if (buffer.readBoolean()) {
            bounds = new int[6];
            for (int index = 0; index < bounds.length; index++) {
                bounds[index] = buffer.readInt();
            }
        } else {
            bounds = null;
        }
        // Earlier versions send only the bounds. Keep decoding those packets.
        int points = buffer.isReadable() ? buffer.readUnsignedByte() : 0;
        first = (points & 1) != 0 ? readPoint(buffer) : null;
        second = (points & 2) != 0 ? readPoint(buffer) : null;
        shape = (points & 4) != 0 ? SelectionShape.read(buffer) : null;
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeInt(dimension);
        buffer.writeBoolean(worldEdit);
        buffer.writeBoolean(bounds != null);
        if (bounds != null) {
            for (int coordinate : bounds) {
                buffer.writeInt(coordinate);
            }
        }
        if (first != null || second != null || shape != null) {
            buffer.writeByte((first == null ? 0 : 1) | (second == null ? 0 : 2) | (shape == null ? 0 : 4));
            if (first != null) {
                writePoint(buffer, first);
            }
            if (second != null) {
                writePoint(buffer, second);
            }
            if (shape != null) {
                shape.write(buffer);
            }
        }
    }

    private static ChunkCoordinates readPoint(ByteBuf buffer) {
        return new ChunkCoordinates(buffer.readInt(), buffer.readInt(), buffer.readInt());
    }

    private static void writePoint(ByteBuf buffer, ChunkCoordinates point) {
        buffer.writeInt(point.posX).writeInt(point.posY).writeInt(point.posZ);
    }

    public static final class Handler implements IMessageHandler<SelectionPreview, IMessage> {
        @Override
        public IMessage onMessage(SelectionPreview message, MessageContext context) {
            Spark108Core.proxy.setSelectionPreview(message);
            return null;
        }
    }
}
