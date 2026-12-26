package ru.spark108.core.selection;

import net.minecraft.core.BlockPos;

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

    Selection(BlockPos first, BlockPos second, BlockMask mask) {
        this(first, second, mask, false);
    }

    Selection(BlockPos first, BlockPos second, BlockMask mask, boolean cylinder) {
        minX = Math.min(first.getX(), second.getX());
        minY = Math.min(first.getY(), second.getY());
        minZ = Math.min(first.getZ(), second.getZ());
        maxX = Math.max(first.getX(), second.getX());
        maxY = Math.max(first.getY(), second.getY());
        maxZ = Math.max(first.getZ(), second.getZ());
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
