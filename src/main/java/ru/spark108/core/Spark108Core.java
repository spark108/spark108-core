package ru.spark108.core;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import ru.spark108.core.selection.SelectionManager;
import ru.spark108.core.selection.SelectionPreview;

@Mod(modid = Spark108Core.MOD_ID, name = "Spark108-Core", version = "@VERSION@",
        acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*", dependencies = "after:worldedit")
public final class Spark108Core {
    public static final String MOD_ID = "spark108core";
    private static final String SELECTION_PREVIEW_ENABLED = "selectionPreviewEnabled";
    private static volatile boolean selectionPreviewEnabled;
    private static SelectionManager selections;

    @SidedProxy(clientSide = "ru.spark108.core.client.ClientProxy", serverSide = "ru.spark108.core.CommonProxy")
    public static CommonProxy proxy;

    public static SelectionManager getSelectionManager() {
        return selections;
    }

    public static boolean isSelectionPreviewEnabled() {
        return selectionPreviewEnabled;
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        ConfigManager.initialize(event.getModConfigurationDirectory().toPath());
        ConfigurationSection settings = new ConfigurationSection("core").add(SELECTION_PREVIEW_ENABLED, true);
        settings.addChangeListener(Spark108Core::applySettings);
        ConfigManager.register(settings);
        applySettings(settings);
        ConfigPacket.register();

        SimpleNetworkWrapper network = NetworkRegistry.INSTANCE.newSimpleChannel(SelectionManager.CHANNEL);
        network.registerMessage(SelectionPreview.Handler.class, SelectionPreview.class, 0, Side.CLIENT);
        selections = new SelectionManager(network);
    }

    private static void applySettings(ConfigurationSection settings) {
        selectionPreviewEnabled = settings.get(SELECTION_PREVIEW_ENABLED, Boolean.class);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance().bus().register(selections);
        proxy.registerClientEvents();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new ConfigCommand());
    }
}
