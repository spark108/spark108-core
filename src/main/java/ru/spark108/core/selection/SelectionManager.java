package ru.spark108.core.selection;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import ru.spark108.core.Spark108Core;

/** Manages server-side player selections for use on the server thread. */
public final class SelectionManager {
    public static final String CHANNEL = "spark108select";
    private static final int PREVIEW_INTERVAL = 5;

    private final SimpleNetworkWrapper network;
    private final Map<UUID, Corners> nativeSelections = new HashMap<>();
    private final Map<UUID, SelectionPreview> sentPreviews = new HashMap<>();
    private final Set<NetworkManager> previewClients = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public SelectionManager(SimpleNetworkWrapper network) {
        this.network = network;
    }

    /** Returns the completed selection in the current world, or null until both points are set. */
    public Selection getSelection(EntityPlayerMP player) {
        try {
            boolean forge = Loader.isModLoaded("worldedit");
            BukkitWorldEditSelection plugin = forge ? null : BukkitWorldEditSelection.find();
            if (forge) {
                return WorldEditSelection.get(player);
            }
            if (plugin != null) {
                return plugin.get(player);
            }
            Corners corners = nativeCorners(player);
            return corners == null ? null : corners.selection();
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("Could not read the WorldEdit selection", e);
        }
    }

    public boolean hasWorldEdit() {
        try {
            return Loader.isModLoaded("worldedit") || BukkitWorldEditSelection.find() != null;
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("Could not detect the WorldEdit plugin", e);
        }
    }

    /** Sets a point at the player's feet, or returns null when the operation was forwarded to WorldEdit. */
    public ChunkCoordinates setPosition(EntityPlayerMP player, boolean first, String... worldEditArguments) {
        if (dispatchWorldEdit(player, first ? "/pos1" : "/pos2", worldEditArguments)) {
            return null;
        }
        if (worldEditArguments.length != 0) {
            throw new IllegalArgumentException("Built-in selection positions use the player's current location");
        }

        UUID playerId = player.getUniqueID();
        int dimension = player.worldObj.provider.dimensionId;
        Corners corners = nativeSelections.get(playerId);
        if (corners == null || corners.dimension != dimension) {
            corners = new Corners(dimension);
            nativeSelections.put(playerId, corners);
        }
        ChunkCoordinates point = new ChunkCoordinates(MathHelper.floor_double(player.posX),
                MathHelper.floor_double(player.boundingBox.minY), MathHelper.floor_double(player.posZ));
        if (first) {
            corners.first = point;
        } else {
            corners.second = point;
        }
        return new ChunkCoordinates(point);
    }

    /** Clears the selection. Returns true when the built-in selection handled the operation. */
    public boolean clearSelection(EntityPlayerMP player) {
        if (dispatchWorldEdit(player, "/desel")) {
            return false;
        }
        nativeSelections.remove(player.getUniqueID());
        return true;
    }

    private boolean dispatchWorldEdit(EntityPlayerMP player, String alias, String... arguments) {
        String command = arguments.length == 0 ? alias : alias + " " + String.join(" ", arguments);
        try {
            if (Loader.isModLoaded("worldedit")) {
                MinecraftServer.getServer().getCommandManager().executeCommand(player, "/" + command);
                return true;
            }
            BukkitWorldEditSelection plugin = BukkitWorldEditSelection.find();
            if (plugin == null) {
                return false;
            }
            if (!plugin.execute(player, command)) {
                throw new IllegalStateException("The WorldEdit plugin did not handle " + alias);
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("Could not execute the WorldEdit selection command", e);
        }
    }

    private SelectionPreview preview(EntityPlayerMP player, boolean forge, BukkitWorldEditSelection plugin)
            throws ReflectiveOperationException {
        if (forge) {
            return WorldEditSelection.preview(player);
        }
        if (plugin != null) {
            return plugin.preview(player);
        }
        Corners corners = nativeCorners(player);
        SelectionPreview preview = new SelectionPreview(player.worldObj.provider.dimensionId, false);
        if (corners != null) {
            preview.first = corners.first;
            preview.second = corners.second;
            preview.setBounds(corners.selection());
        }
        return preview;
    }

    private Corners nativeCorners(EntityPlayerMP player) {
        Corners corners = nativeSelections.get(player.getUniqueID());
        return corners != null && corners.dimension == player.worldObj.provider.dimensionId ? corners : null;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        MinecraftServer server = MinecraftServer.getServer();
        if (event.phase != TickEvent.Phase.END || server == null || server.getConfigurationManager() == null
                || server.getTickCounter() % PREVIEW_INTERVAL != 0 || previewClients.isEmpty()) {
            return;
        }

        boolean enabled = Spark108Core.isSelectionPreviewEnabled();
        boolean forge = enabled && Loader.isModLoaded("worldedit");
        BukkitWorldEditSelection plugin;
        try {
            plugin = enabled && !forge ? BukkitWorldEditSelection.find() : null;
        } catch (ReflectiveOperationException | LinkageError e) {
            return;
        }
        for (Object onlinePlayer : server.getConfigurationManager().playerEntityList) {
            EntityPlayerMP player = (EntityPlayerMP) onlinePlayer;
            if (!previewClients.contains(player.playerNetServerHandler.netManager)) {
                continue;
            }
            SelectionPreview current = null;
            if (enabled) {
                try {
                    current = preview(player, forge, plugin);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Preview polling must not spam logs for an incompatible or reloading plugin.
                }
            }
            if (current == null) {
                current = new SelectionPreview(player.worldObj.provider.dimensionId, forge || plugin != null);
            }
            sendPreview(player, current);
        }
    }

    private void sendPreview(EntityPlayerMP player, SelectionPreview preview) {
        UUID id = player.getUniqueID();
        SelectionPreview previous = sentPreviews.get(id);
        if ((previous == null && preview.isEmpty()) || preview.matches(previous)) {
            return;
        }
        network.sendTo(preview, player);
        if (preview.isEmpty()) {
            sentPreviews.remove(id);
        } else {
            sentPreviews.put(id, preview);
        }
    }

    @SubscribeEvent
    public void onChannelRegistration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (!event.side.isServer() || !event.registrations.contains(CHANNEL)) {
            return;
        }
        if ("REGISTER".equals(event.operation)) {
            previewClients.add(event.manager);
        } else if ("UNREGISTER".equals(event.operation)) {
            previewClients.remove(event.manager);
        }
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ServerDisconnectionFromClientEvent event) {
        previewClients.remove(event.manager);
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        nativeSelections.remove(event.player.getUniqueID());
        sentPreviews.remove(event.player.getUniqueID());
    }

    private static final class Corners {
        final int dimension;
        ChunkCoordinates first;
        ChunkCoordinates second;

        Corners(int dimension) {
            this.dimension = dimension;
        }

        Selection selection() {
            return first != null && second != null ? new Selection(first, second, null) : null;
        }
    }
}
