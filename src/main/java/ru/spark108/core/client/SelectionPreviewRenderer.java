package ru.spark108.core.client;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChunkCoordinates;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import org.lwjgl.opengl.GL11;
import ru.spark108.core.Spark108Core;
import ru.spark108.core.selection.SelectionPreview;
import ru.spark108.core.selection.SelectionShape;

public final class SelectionPreviewRenderer {
    private static final double EDGE_OFFSET = 0.002D;
    private static final double MARKER_OFFSET = 0.004D;
    private static final float FILL_ALPHA = 0.25F;
    private static final int[][] FACES = {{0, 2, 3, 1}, {4, 5, 7, 6}, {0, 1, 5, 4},
            {2, 6, 7, 3}, {0, 4, 6, 2}, {1, 3, 7, 5}};

    private final boolean hasCui = isCuiAvailable();
    private volatile SelectionPreview preview;
    private SelectionPreview meshPreview;
    private SelectionShapeMesh mesh;

    private static boolean isCuiAvailable() {
        if (Loader.isModLoaded("worldedit-cui") || Loader.isModLoaded("worldeditcui") || Loader.isModLoaded("wecui")) {
            return true;
        }
        try {
            Class.forName("com.mumfrey.worldeditcui.LiteModWorldEditCUI", false,
                    SelectionPreviewRenderer.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    void setPreview(SelectionPreview preview) {
        this.preview = preview;
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        preview = null;
    }

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        SelectionPreview current = preview;
        Minecraft game = Minecraft.getMinecraft();
        Entity camera = game.renderViewEntity;
        if (!Spark108Core.isSelectionPreviewEnabled() || current == null || camera == null
                || game.theWorld == null || game.theWorld.provider.dimensionId != current.dimension) {
            return;
        }

        float partial = event.partialTicks;
        double x = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * partial;
        double y = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partial;
        double z = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * partial;
        draw(current, x, y, z);
    }

    private void draw(SelectionPreview current, double x, double y, double z) {
        int[] bounds = current.worldEdit && hasCui ? null : current.bounds;
        if (meshPreview != current) {
            meshPreview = current;
            mesh = current.shape != null && bounds != null ? SelectionShapeMesh.create(current.shape, bounds) : null;
        }
        if (bounds == null && current.shape == null && current.first == null && current.second == null) {
            return;
        }
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_POLYGON_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glFrontFace(GL11.GL_CCW);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            GL11.glLineWidth(2.0F);

            if (bounds != null) {
                AxisAlignedBB area = AxisAlignedBB.getBoundingBox(bounds[0] - x - EDGE_OFFSET,
                        bounds[1] - y - EDGE_OFFSET, bounds[2] - z - EDGE_OFFSET,
                        bounds[3] + 1.0D - x + EDGE_OFFSET, bounds[4] + 1.0D - y + EDGE_OFFSET,
                        bounds[5] + 1.0D - z + EDGE_OFFSET);
                GL11.glColor4f(0.20F, 0.85F, 1.0F, FILL_ALPHA);
                if (mesh == null) {
                    fill(area);
                } else {
                    if (containsOrigin(area)) {
                        GL11.glDisable(GL11.GL_CULL_FACE);
                    }
                    GL11.glCullFace(GL11.GL_BACK);
                    SelectionShapeMesh.draw(mesh.triangles, GL11.GL_TRIANGLES, x, y, z);
                    GL11.glEnable(GL11.GL_CULL_FACE);
                }
                GL11.glColor4f(0.20F, 0.85F, 1.0F, 1.0F);
                if (mesh == null) {
                    RenderGlobal.drawOutlinedBoundingBox(area, -1);
                } else {
                    SelectionShapeMesh.draw(mesh.edges, GL11.GL_LINES, x, y, z);
                }
            }

            if (current.first != null && current.first.equals(current.second)) {
                drawMarker(current.first, x, y, z, 0.5D, 1.0D, true);
                drawMarker(current.second, x, y, z, 0.0D, 0.5D, false);
            } else {
                drawMarker(current.first, x, y, z, 0.0D, 1.0D, true);
                drawMarker(current.second, x, y, z, 0.0D, 1.0D, false);
            }
            drawVertices(current, x, y, z);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void drawVertices(SelectionPreview preview, double x, double y, double z) {
        SelectionShape shape = preview.shape;
        if (shape == null || (shape.type != SelectionShape.Type.POLYGON && shape.type != SelectionShape.Type.CONVEX)) {
            return;
        }
        for (int i = 0; i < shape.coordinates.length; i += 3) {
            int pointX = (int) Math.floor(shape.coordinates[i]);
            int pointY = (int) Math.floor(shape.coordinates[i + 1]);
            int pointZ = (int) Math.floor(shape.coordinates[i + 2]);
            ChunkCoordinates first = preview.first;
            if (first != null && pointX == first.posX && pointZ == first.posZ
                    && (shape.type == SelectionShape.Type.POLYGON || pointY == first.posY)) {
                continue;
            }
            drawMarker(pointX, pointY, pointZ, x, y, z, 0.0D, 1.0D, false);
        }
    }

    private static void drawMarker(ChunkCoordinates point, double x, double y, double z,
                                   double bottom, double top, boolean first) {
        if (point == null) {
            return;
        }
        drawMarker(point.posX, point.posY, point.posZ, x, y, z, bottom, top, first);
    }

    private static void drawMarker(int pointX, int pointY, int pointZ, double x, double y, double z,
                                   double bottom, double top, boolean first) {
        AxisAlignedBB block = AxisAlignedBB.getBoundingBox(pointX - x - MARKER_OFFSET,
                pointY - y + bottom - MARKER_OFFSET, pointZ - z - MARKER_OFFSET,
                pointX + 1.0D - x + MARKER_OFFSET, pointY - y + top + MARKER_OFFSET,
                pointZ + 1.0D - z + MARKER_OFFSET);
        float red = first ? 0.08F : 1.0F;
        float green = first ? 1.0F : 0.08F;
        GL11.glColor4f(red, green, 0.08F, FILL_ALPHA);
        fill(block);
        GL11.glColor4f(red, green, 0.08F, 1.0F);
        RenderGlobal.drawOutlinedBoundingBox(block, -1);
    }

    private static void fill(AxisAlignedBB box) {
        GL11.glCullFace(containsOrigin(box) ? GL11.GL_FRONT : GL11.GL_BACK);
        GL11.glBegin(GL11.GL_QUADS);
        for (int[] face : FACES) {
            for (int vertex : face) {
                GL11.glVertex3d((vertex & 1) == 0 ? box.minX : box.maxX,
                        (vertex & 2) == 0 ? box.minY : box.maxY,
                        (vertex & 4) == 0 ? box.minZ : box.maxZ);
            }
        }
        GL11.glEnd();
    }

    private static boolean containsOrigin(AxisAlignedBB box) {
        return box.minX < 0 && box.maxX > 0 && box.minY < 0 && box.maxY > 0 && box.minZ < 0 && box.maxZ > 0;
    }
}
