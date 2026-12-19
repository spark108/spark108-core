package ru.spark108.core.selection;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChunkCoordinates;

final class BukkitWorldEditSelection {
    private final Class<?> bukkit;
    private final Object plugin;

    private BukkitWorldEditSelection(Class<?> bukkit, Object plugin) {
        this.bukkit = bukkit;
        this.plugin = plugin;
    }

    static BukkitWorldEditSelection find() throws ReflectiveOperationException {
        Class<?> bukkit;
        try {
            bukkit = Class.forName("org.bukkit.Bukkit");
        } catch (ClassNotFoundException e) {
            return null;
        }
        if (bukkit.getMethod("getServer").invoke(null) == null) {
            return null;
        }

        Method pluginManager = bukkit.getMethod("getPluginManager");
        Method getPlugin = pluginManager.getReturnType().getMethod("getPlugin", String.class);
        Object plugin = getPlugin.invoke(pluginManager.invoke(null), "WorldEdit");
        return plugin != null && Boolean.TRUE.equals(getPlugin.getReturnType().getMethod("isEnabled").invoke(plugin))
                ? new BukkitWorldEditSelection(bukkit, plugin) : null;
    }

    Selection get(EntityPlayerMP player) throws ReflectiveOperationException {
        return read(player, null);
    }

    SelectionPreview preview(EntityPlayerMP player) throws ReflectiveOperationException {
        SelectionPreview preview = new SelectionPreview(player.worldObj.provider.dimensionId, true);
        read(player, preview);
        return preview;
    }

    private Selection read(EntityPlayerMP player, SelectionPreview preview) throws ReflectiveOperationException {
        Method getPlayer = bukkit.getMethod("getPlayer", UUID.class);
        Object bukkitPlayer = getPlayer.invoke(null, player.getUniqueID());
        if (bukkitPlayer == null) {
            return null;
        }

        // The plugin can load a different WorldEdit version in its own class loader.
        ClassLoader loader = plugin.getClass().getClassLoader();
        Method getSession = plugin.getClass().getMethod("getSession", getPlayer.getReturnType());
        Object session = getSession.invoke(plugin, bukkitPlayer);
        Class<?> sessionType = getSession.getReturnType();
        Method getSelectionWorld = sessionType.getMethod("getSelectionWorld");
        Method getSelection = sessionType.getMethod("getSelection", getSelectionWorld.getReturnType());

        Method getWorld = getPlayer.getReturnType().getMethod("getWorld");
        Class<?> bukkitWorld = Class.forName("com.sk89q.worldedit.bukkit.BukkitWorld", false, loader);
        Object currentWorld = bukkitWorld.getConstructor(getWorld.getReturnType()).newInstance(getWorld.invoke(bukkitPlayer));
        if (preview != null && !currentWorld.equals(getSelectionWorld.invoke(session))) {
            return null;
        }
        Object region = null;
        try {
            region = getSelection.invoke(session, currentWorld);
        } catch (InvocationTargetException e) {
            Class<?> incomplete = Class.forName("com.sk89q.worldedit.IncompleteRegionException", false, loader);
            if (!incomplete.isInstance(e.getCause())) {
                throw e;
            }
        }
        Selection selection = region == null ? null : toSelection(region, getSelection.getReturnType(), loader);
        if (preview != null) {
            preview.setBounds(selection);
            Method getSelector = sessionType.getMethod("getRegionSelector");
            WorldEditShapes.read(getSelector.invoke(session), getSelector.getReturnType(), preview);
        }
        return selection;
    }

    boolean execute(EntityPlayerMP player, String command) throws ReflectiveOperationException {
        Method getPlayer = bukkit.getMethod("getPlayer", UUID.class);
        Object bukkitPlayer = getPlayer.invoke(null, player.getUniqueID());
        return bukkitPlayer != null && Boolean.TRUE.equals(getPlayer.getReturnType()
                .getMethod("performCommand", String.class).invoke(bukkitPlayer, command));
    }

    private Selection toSelection(Object region, Class<?> regionType, ClassLoader loader)
            throws ReflectiveOperationException {
        Method getMin = regionType.getMethod("getMinimumPoint");
        Class<?> vector = getMin.getReturnType();
        ChunkCoordinates min = WorldEditPoints.coordinates(vector, getMin.invoke(region));
        ChunkCoordinates max = WorldEditPoints.coordinates(vector, regionType.getMethod("getMaximumPoint").invoke(region));
        Class<?> cuboid = Class.forName("com.sk89q.worldedit.regions.CuboidRegion", false, loader);
        Selection.BlockMask mask = null;
        if (!cuboid.isInstance(region)) {
            Method contains = regionType.getMethod("contains", vector);
            Constructor<?> point = vector.getConstructor(int.class, int.class, int.class);
            mask = (x, y, z) -> {
                try {
                    return Boolean.TRUE.equals(contains.invoke(region, point.newInstance(x, y, z)));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Could not read WorldEdit region geometry", e);
                }
            };
        }
        Class<?> cylinder = Class.forName("com.sk89q.worldedit.regions.CylinderRegion", false, loader);
        return new Selection(min, max, mask, cylinder.isInstance(region));
    }
}
