package ru.spark108.core.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import ru.spark108.core.Spark108Core;
import ru.spark108.core.selection.SelectionPreview;
import ru.spark108.core.selection.SelectionShape;

@EventBusSubscriber(modid = Spark108Core.MOD_ID, value = Dist.CLIENT)
public final class SelectionPreviewRenderer {
    private static final double EDGE_OFFSET = 0.002;
    private static final double MARKER_OFFSET = 0.004;
    private static final float FILL_ALPHA = 0.25F;
    private static final int[][] FACES = {{0, 2, 3, 1}, {4, 5, 7, 6}, {0, 1, 5, 4},
            {2, 6, 7, 3}, {0, 4, 6, 2}, {1, 3, 7, 5}};
    private static final int[] OUTSIDE = {0, 1, 2, 0, 2, 3};
    private static final int[] INSIDE = {0, 2, 1, 0, 3, 2};

    private static final RenderType FILL = fillType("spark108core_selection", RenderStateShard.CULL);
    private static final RenderType FILL_BOTH_SIDES = fillType("spark108core_selection_inside", RenderStateShard.NO_CULL);
    private static final RenderType LINES = RenderType.create("spark108core_selection_lines",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                    .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.of(2.0)))
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private static SelectionPreviewRenderer active;

    private final ResourceLocation dimension;
    private final AABB area;
    private final SelectionShapeMesh mesh;
    private final List<Box> boxes = new ArrayList<>();

    private static RenderType fillType(String name, RenderStateShard.CullStateShard culling) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES, 1536,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(culling)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    private static boolean hasWorldEditCui() {
        ModList mods = ModList.get();
        return mods.isLoaded("worldeditcui") || mods.isLoaded("worldedit_cui")
                || mods.isLoaded("worldedit-cui") || mods.isLoaded("wecui");
    }

    public static void setSelectionPreview(SelectionPreview preview) {
        active = preview == null || (preview.worldEdit && hasWorldEditCui())
                ? null : new SelectionPreviewRenderer(preview);
    }

    private SelectionPreviewRenderer(SelectionPreview preview) {
        dimension = preview.dimension;
        int[] bounds = preview.bounds;
        area = bounds == null ? null : new AABB(bounds[0], bounds[1], bounds[2],
                bounds[3] + 1.0, bounds[4] + 1.0, bounds[5] + 1.0).inflate(EDGE_OFFSET);
        mesh = area != null && preview.shape != null ? SelectionShapeMesh.create(preview.shape, bounds) : null;
        if (area != null && mesh == null) {
            boxes.add(new Box(area, 0.20F, 0.85F, 1.0F));
        }

        boolean split = preview.first != null && preview.first.equals(preview.second);
        if (preview.first != null) {
            addMarker(preview.first, split ? 0.5 : 0, 1, true);
        }
        if (preview.second != null) {
            addMarker(preview.second, 0, split ? 0.5 : 1, false);
        }
        addVertices(preview.shape, preview.first);
    }

    private void addVertices(SelectionShape shape, BlockPos first) {
        if (shape == null || (shape.type != SelectionShape.Type.POLYGON && shape.type != SelectionShape.Type.CONVEX)) {
            return;
        }
        double[] points = shape.coordinates;
        for (int i = 0; i < points.length; i += 3) {
            BlockPos point = BlockPos.containing(points[i], points[i + 1], points[i + 2]);
            if (first != null && point.getX() == first.getX() && point.getZ() == first.getZ()
                    && (shape.type == SelectionShape.Type.POLYGON || point.getY() == first.getY())) {
                continue;
            }
            addMarker(point, 0, 1, false);
        }
    }

    private void addMarker(BlockPos point, double bottom, double top, boolean first) {
        AABB block = new AABB(point.getX(), point.getY() + bottom, point.getZ(),
                point.getX() + 1.0, point.getY() + top, point.getZ() + 1.0).inflate(MARKER_OFFSET);
        boxes.add(new Box(block, first ? 0.08F : 1.0F, first ? 1.0F : 0.08F, 0.08F));
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || active == null
                || !Spark108Core.isSelectionPreviewEnabled()) {
            return;
        }
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || !game.level.dimension().location().equals(active.dimension)) {
            return;
        }

        // AFTER_LEVEL fires after LevelRenderer has restored the model-view stack.
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        try {
            poses.mulPose(event.getModelViewMatrix());
            active.draw(poses, event.getCamera().getPosition(), game.renderBuffers().bufferSource());
        } finally {
            poses.popPose();
        }
    }

    private void draw(PoseStack poses, Vec3 eye, MultiBufferSource.BufferSource buffers) {
        if (mesh != null) {
            RenderType type = area.contains(eye) ? FILL_BOTH_SIDES : FILL;
            VertexConsumer fill = buffers.getBuffer(type);
            for (int i = 0; i < mesh.triangles.length; i += 3) {
                vertex(fill, poses.last(), mesh.triangles, i, eye).setColor(0.20F, 0.85F, 1.0F, FILL_ALPHA);
            }
            buffers.endBatch(type);
        }
        if (!boxes.isEmpty()) {
            VertexConsumer fill = buffers.getBuffer(FILL);
            for (Box box : boxes) {
                box.fill(poses.last(), fill, eye);
            }
            buffers.endBatch(FILL);
        }
        VertexConsumer lines = buffers.getBuffer(LINES);
        if (mesh != null) {
            drawEdges(lines, poses.last(), mesh.edges, eye);
        }
        for (Box box : boxes) {
            LevelRenderer.renderLineBox(poses, lines, box.bounds.move(-eye.x, -eye.y, -eye.z),
                    box.red, box.green, box.blue, 1.0F);
        }
        buffers.endBatch(LINES);
    }

    private static void drawEdges(VertexConsumer lines, PoseStack.Pose pose, double[] edges, Vec3 eye) {
        for (int i = 0; i < edges.length; i += 6) {
            double dx = edges[i + 3] - edges[i];
            double dy = edges[i + 4] - edges[i + 1];
            double dz = edges[i + 5] - edges[i + 2];
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length == 0) {
                continue;
            }
            // The vanilla line shader uses the same unit direction at both ends.
            for (int end = i; end <= i + 3; end += 3) {
                vertex(lines, pose, edges, end, eye).setColor(0.20F, 0.85F, 1.0F, 1.0F)
                        .setNormal(pose, (float) (dx / length), (float) (dy / length), (float) (dz / length));
            }
        }
    }

    private static VertexConsumer vertex(VertexConsumer buffer, PoseStack.Pose pose, double[] p, int i, Vec3 eye) {
        return buffer.addVertex(pose, (float) (p[i] - eye.x), (float) (p[i + 1] - eye.y), (float) (p[i + 2] - eye.z));
    }

    private record Box(AABB bounds, float red, float green, float blue) {
        void fill(PoseStack.Pose pose, VertexConsumer buffer, Vec3 eye) {
            int[] order = bounds.contains(eye) ? INSIDE : OUTSIDE;
            for (int[] face : FACES) {
                for (int corner : order) {
                    int vertex = face[corner];
                    buffer.addVertex(pose,
                            (float) (((vertex & 1) == 0 ? bounds.minX : bounds.maxX) - eye.x),
                            (float) (((vertex & 2) == 0 ? bounds.minY : bounds.maxY) - eye.y),
                            (float) (((vertex & 4) == 0 ? bounds.minZ : bounds.maxZ) - eye.z))
                            .setColor(red, green, blue, FILL_ALPHA);
                }
            }
        }
    }
}
