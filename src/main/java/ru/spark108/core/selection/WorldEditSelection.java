package ru.spark108.core.selection;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.Vector;
import com.sk89q.worldedit.forge.ForgeWorldEdit;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.CylinderRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.regions.RegionSelector;
import com.sk89q.worldedit.world.World;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChunkCoordinates;

final class WorldEditSelection {
    private WorldEditSelection() {
    }

    static Selection get(EntityPlayerMP player) {
        ForgeWorldEdit worldEdit = ForgeWorldEdit.inst;
        return get(worldEdit.getSession(player), worldEdit.getWorld(player.worldObj));
    }

    static SelectionPreview preview(EntityPlayerMP player) throws ReflectiveOperationException {
        ForgeWorldEdit worldEdit = ForgeWorldEdit.inst;
        LocalSession session = worldEdit.getSession(player);
        World world = worldEdit.getWorld(player.worldObj);
        SelectionPreview preview = new SelectionPreview(player.worldObj.provider.dimensionId, true);
        if (world.equals(session.getSelectionWorld())) {
            preview.setBounds(get(session, world));
            WorldEditShapes.read(session.getRegionSelector(), RegionSelector.class, preview);
        }
        return preview;
    }

    private static Selection get(LocalSession session, World world) {
        try {
            Region region = session.getSelection(world);
            Selection.BlockMask mask = region instanceof CuboidRegion ? null
                    : (x, y, z) -> region.contains(new Vector(x, y, z));
            return new Selection(coordinates(region.getMinimumPoint()), coordinates(region.getMaximumPoint()), mask,
                    region instanceof CylinderRegion);
        } catch (IncompleteRegionException e) {
            return null;
        }
    }

    private static ChunkCoordinates coordinates(Vector point) {
        return new ChunkCoordinates(point.getBlockX(), point.getBlockY(), point.getBlockZ());
    }
}
