package ru.spark108.core.selection;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.neoforge.NeoForgeAdapter;
import com.sk89q.worldedit.neoforge.NeoForgeWorldEdit;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.CylinderRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.regions.RegionSelector;
import com.sk89q.worldedit.world.World;
import net.minecraft.server.level.ServerPlayer;

final class WorldEditSelection {
    private WorldEditSelection() {
    }

    static Selection get(ServerPlayer player) {
        NeoForgeWorldEdit worldEdit = NeoForgeWorldEdit.inst;
        return get(worldEdit.getSession(player), worldEdit.getWorld(player.serverLevel()));
    }

    static SelectionPreview preview(ServerPlayer player) throws ReflectiveOperationException {
        NeoForgeWorldEdit worldEdit = NeoForgeWorldEdit.inst;
        LocalSession session = worldEdit.getSession(player);
        World world = worldEdit.getWorld(player.serverLevel());
        SelectionPreview preview = new SelectionPreview(player.level().dimension().location(), true);
        // Asking for the selector in another world clears WorldEdit's current selection.
        if (world.equals(session.getSelectionWorld())) {
            preview.setBounds(get(session, world));
            WorldEditShapes.read(session.getRegionSelector(world), RegionSelector.class, preview);
        }
        return preview;
    }

    private static Selection get(LocalSession session, World world) {
        try {
            Region region = session.getSelection(world);
            Selection.BlockMask mask = region instanceof CuboidRegion ? null
                    : (x, y, z) -> region.contains(BlockVector3.at(x, y, z));
            return new Selection(NeoForgeAdapter.toBlockPos(region.getMinimumPoint()),
                    NeoForgeAdapter.toBlockPos(region.getMaximumPoint()), mask, region instanceof CylinderRegion);
        } catch (IncompleteRegionException e) {
            return null;
        }
    }
}
