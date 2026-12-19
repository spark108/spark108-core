package ru.spark108.core.selection;

import net.minecraft.util.ChunkCoordinates;

/** A selection in the player's current world, with inclusive block coordinates. */
public final class Selection {
    public final int minX;
    public final int minY;
    public final int minZ;
    public final int maxX;
    public final int maxY;
    public final int maxZ;
    private final BlockMask mask;
    private final boolean cylinder;

    Selection(ChunkCoordinates first, ChunkCoordinates second, BlockMask mask) {
        this(first, second, mask, false);
    }

    Selection(ChunkCoordinates first, ChunkCoordinates second, BlockMask mask, boolean cylinder) {
        minX = Math.min(first.posX, second.posX);
        minY = Math.min(first.posY, second.posY);
        minZ = Math.min(first.posZ, second.posZ);
        maxX = Math.max(first.posX, second.posX);
        maxY = Math.max(first.posY, second.posY);
        maxZ = Math.max(first.posZ, second.posZ);
        this.mask = mask;
        this.cylinder = cylinder;
    }

    public boolean isCuboid() {
        return mask == null;
    }

    public boolean isCylinder() {
        return cylinder;
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ
                && (mask == null || mask.contains(x, y, z));
    }

    interface BlockMask {
        boolean contains(int x, int y, int z);
    }
}
