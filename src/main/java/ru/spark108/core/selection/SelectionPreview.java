package ru.spark108.core.selection;

import java.util.Arrays;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ru.spark108.core.Spark108Core;

public final class SelectionPreview implements CustomPacketPayload {
    public static final Type<SelectionPreview> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Spark108Core.MOD_ID, "selection_preview"));
    public static final StreamCodec<FriendlyByteBuf, SelectionPreview> STREAM_CODEC =
            CustomPacketPayload.codec(SelectionPreview::write, SelectionPreview::new);

    private static final int WORLD_EDIT = 1;
    private static final int BOUNDS = 2;
    private static final int FIRST = 4;
    private static final int SECOND = 8;
    private static final int SHAPE = 16;

    public final ResourceLocation dimension;
    public final boolean worldEdit;
    public int[] bounds;
    public BlockPos first;
    public BlockPos second;
    public SelectionShape shape;

    SelectionPreview(ResourceLocation dimension, boolean worldEdit) {
        this.dimension = dimension;
        this.worldEdit = worldEdit;
    }

    private SelectionPreview(FriendlyByteBuf buffer) {
        dimension = buffer.readResourceLocation();
        int flags = buffer.readUnsignedByte();
        worldEdit = (flags & WORLD_EDIT) != 0;
        if ((flags & BOUNDS) != 0) {
            bounds = new int[6];
            for (int i = 0; i < bounds.length; i++) {
                bounds[i] = buffer.readInt();
            }
        }
        if ((flags & FIRST) != 0) {
            first = buffer.readBlockPos();
        }
        if ((flags & SECOND) != 0) {
            second = buffer.readBlockPos();
        }
        if ((flags & SHAPE) != 0) {
            shape = SelectionShape.read(buffer);
        }
    }

    private void write(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(dimension);
        buffer.writeByte((worldEdit ? WORLD_EDIT : 0) | (bounds != null ? BOUNDS : 0)
                | (first != null ? FIRST : 0) | (second != null ? SECOND : 0) | (shape != null ? SHAPE : 0));
        if (bounds != null) {
            for (int coordinate : bounds) {
                buffer.writeInt(coordinate);
            }
        }
        if (first != null) {
            buffer.writeBlockPos(first);
        }
        if (second != null) {
            buffer.writeBlockPos(second);
        }
        if (shape != null) {
            shape.write(buffer);
        }
    }

    @Override
    public Type<SelectionPreview> type() {
        return TYPE;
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
        return other != null && dimension.equals(other.dimension) && worldEdit == other.worldEdit
                && Arrays.equals(bounds, other.bounds)
                && Objects.equals(first, other.first) && Objects.equals(second, other.second)
                && (shape == null ? other.shape == null : shape.matches(other.shape));
    }
}
