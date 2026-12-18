package ru.spark108.core;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

@Mod(modid = Spark108Core.MOD_ID, name = "Spark108-Core", version = "@VERSION@",
        acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*")
public final class Spark108Core {
    public static final String MOD_ID = "spark108core";

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        ConfigManager.initialize(event.getModConfigurationDirectory().toPath());
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new ConfigCommand());
    }
}
