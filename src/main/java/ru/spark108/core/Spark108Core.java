package ru.spark108.core;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import ru.spark108.core.client.SelectionPreviewRenderer;
import ru.spark108.core.selection.SelectionManager;
import ru.spark108.core.selection.SelectionPreview;

@Mod(Spark108Core.MOD_ID)
public final class Spark108Core {
    public static final String MOD_ID = "spark108core";
    private static final String SELECTION_PREVIEW_ENABLED = "selectionPreviewEnabled";
    private static volatile boolean selectionPreviewEnabled;
    private static final SelectionManager SELECTIONS = new SelectionManager();

    public Spark108Core(IEventBus modBus) {
        ConfigManager.initialize(FMLPaths.CONFIGDIR.get());
        ConfigurationSection settings = new ConfigurationSection("core").add(SELECTION_PREVIEW_ENABLED, true);
        settings.addChangeListener(Spark108Core::applySettings);
        ConfigManager.register(settings);
        applySettings(settings);

        modBus.addListener(Spark108Core::registerPayloads);
        NeoForge.EVENT_BUS.register(SELECTIONS);
        NeoForge.EVENT_BUS.addListener(Spark108Core::registerCommands);
    }

    public static SelectionManager getSelectionManager() {
        return SELECTIONS;
    }

    public static boolean isSelectionPreviewEnabled() {
        return selectionPreviewEnabled;
    }

    private static void applySettings(ConfigurationSection settings) {
        selectionPreviewEnabled = settings.get(SELECTION_PREVIEW_ENABLED, Boolean.class);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        ConfigPacket.register(event);
        event.registrar("1").optional().playToClient(SelectionPreview.TYPE, SelectionPreview.STREAM_CODEC,
                (preview, context) -> SelectionPreviewRenderer.setSelectionPreview(preview));
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        ConfigCommand.register(event.getDispatcher());
    }
}
