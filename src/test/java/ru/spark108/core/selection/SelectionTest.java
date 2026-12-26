package ru.spark108.core.selection;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class SelectionTest {
    @Test
    void masksAndBoundsAreBothApplied() {
        Selection region = new Selection(new BlockPos(4, 17, 4), new BlockPos(-4, -12, -4),
                (x, y, z) -> x * x + z * z <= 16, true);
        assertTrue(region.isCylinder());
        assertFalse(region.isCuboid());
        assertTrue(region.contains(-4, -12, 0));
        assertTrue(region.contains(0, 17, 4));
        assertFalse(region.contains(4, 10, 4));
        assertFalse(region.contains(0, 18, 0));
    }

    @Test
    void customDimensionAndPartialOrFullPreviewsRoundTrip() {
        var world = ResourceLocation.parse("skyblockbuilder:example_main");
        var preview = new SelectionPreview(world, true);
        assertTrue(roundTrip(preview).isEmpty());
        preview.first = new BlockPos(-123, -64, 250);
        assertTrue(roundTrip(preview).matches(preview));
        preview.second = new BlockPos(17, 307, -800);
        preview.setBounds(new Selection(preview.first, preview.second, null));
        preview.shape = new SelectionShape(SelectionShape.Type.CYLINDER,
                new double[]{0, 0, 0, 3.5, 5, 3.5}, new int[0]);
        assertTrue(roundTrip(preview).matches(preview));
        assertFalse(roundTrip(preview).matches(new SelectionPreview(ResourceLocation.parse("minecraft:overworld"), true)));
    }

    private static SelectionPreview roundTrip(SelectionPreview preview) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            SelectionPreview.STREAM_CODEC.encode(buffer, preview);
            SelectionPreview decoded = SelectionPreview.STREAM_CODEC.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            return decoded;
        } finally {
            buffer.release();
        }
    }
}
