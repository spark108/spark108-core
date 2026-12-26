package ru.spark108.core.selection;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.spark108.core.Spark108Core;

/** Manages server-side player selections for use on the server thread. */
public final class SelectionManager {
    private static final int PREVIEW_INTERVAL = 5;

    private final Map<UUID, Corners> nativeSelections = new HashMap<>();
    private final Map<UUID, SelectionPreview> sentPreviews = new HashMap<>();

    /** Returns the completed selection in the current world, or null until both points are set. */
    public Selection getSelection(ServerPlayer player) {
        try {
            if (ModList.get().isLoaded("worldedit")) {
                return WorldEditSelection.get(player);
            }
            BukkitWorldEditSelection plugin = BukkitWorldEditSelection.find();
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
            return ModList.get().isLoaded("worldedit") || BukkitWorldEditSelection.find() != null;
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("Could not detect the WorldEdit plugin", e);
        }
    }

    /** Sets a point at the player's feet, or returns null when the operation was forwarded to WorldEdit. */
    public BlockPos setPosition(ServerPlayer player, boolean first, String... worldEditArguments) {
        if (dispatchWorldEdit(player, first ? "/pos1" : "/pos2", worldEditArguments)) {
            return null;
        }
        if (worldEditArguments.length != 0) {
            throw new IllegalArgumentException("Built-in selection positions use the player's current location");
        }

        Corners corners = nativeCorners(player);
        if (corners == null) {
            corners = new Corners(player.level().dimension().location());
            nativeSelections.put(player.getUUID(), corners);
        }
        BlockPos point = player.blockPosition().immutable();
        if (first) {
            corners.first = point;
        } else {
            corners.second = point;
        }
        return point;
    }

    /** Clears the selection. Returns true when the built-in selection handled the operation. */
    public boolean clearSelection(ServerPlayer player) {
        if (dispatchWorldEdit(player, "/desel")) {
            return false;
        }
        nativeSelections.remove(player.getUUID());
        return true;
    }

    private boolean dispatchWorldEdit(ServerPlayer player, String alias, String... arguments) {
        String command = arguments.length == 0 ? alias : alias + " " + String.join(" ", arguments);
        try {
            if (ModList.get().isLoaded("worldedit")) {
                // performPrefixedCommand strips one slash. The second belongs to WorldEdit's command name.
                player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "/" + command);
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

    private SelectionPreview preview(ServerPlayer player, boolean worldEdit, BukkitWorldEditSelection plugin)
            throws ReflectiveOperationException {
        if (worldEdit) {
            return WorldEditSelection.preview(player);
        }
        if (plugin != null) {
            return plugin.preview(player);
        }
        Corners corners = nativeCorners(player);
        SelectionPreview preview = new SelectionPreview(player.level().dimension().location(), false);
        if (corners != null) {
            preview.first = corners.first;
            preview.second = corners.second;
            preview.setBounds(corners.selection());
        }
        return preview;
    }

    private Corners nativeCorners(ServerPlayer player) {
        Corners corners = nativeSelections.get(player.getUUID());
        return corners != null && corners.dimension.equals(player.level().dimension().location()) ? corners : null;
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % PREVIEW_INTERVAL != 0 || server.getPlayerList().getPlayerCount() == 0) {
            return;
        }

        boolean enabled = Spark108Core.isSelectionPreviewEnabled();
        if (!enabled && sentPreviews.isEmpty()) {
            return;
        }
        boolean worldEdit = enabled && ModList.get().isLoaded("worldedit");
        BukkitWorldEditSelection plugin;
        try {
            plugin = enabled && !worldEdit ? BukkitWorldEditSelection.find() : null;
        } catch (ReflectiveOperationException | LinkageError e) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.connection.hasChannel(SelectionPreview.TYPE)) {
                sentPreviews.remove(player.getUUID());
                continue;
            }
            SelectionPreview current = null;
            if (enabled) {
                try {
                    current = preview(player, worldEdit, plugin);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Preview polling must not spam logs for an incompatible or reloading plugin.
                }
            }
            if (current == null) {
                current = new SelectionPreview(player.level().dimension().location(), worldEdit || plugin != null);
            }
            sendPreview(player, current);
        }
    }

    private void sendPreview(ServerPlayer player, SelectionPreview preview) {
        UUID id = player.getUUID();
        SelectionPreview previous = sentPreviews.get(id);
        if ((previous == null && preview.isEmpty()) || preview.matches(previous)) {
            return;
        }
        PacketDistributor.sendToPlayer(player, preview);
        if (preview.isEmpty()) {
            sentPreviews.remove(id);
        } else {
            sentPreviews.put(id, preview);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            nativeSelections.remove(player.getUUID());
            sentPreviews.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        nativeSelections.clear();
        sentPreviews.clear();
    }

    private static final class Corners {
        final ResourceLocation dimension;
        BlockPos first;
        BlockPos second;

        Corners(ResourceLocation dimension) {
            this.dimension = dimension;
        }

        Selection selection() {
            return first != null && second != null ? new Selection(first, second, null) : null;
        }
    }
}
