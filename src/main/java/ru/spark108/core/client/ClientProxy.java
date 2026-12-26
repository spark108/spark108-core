package ru.spark108.core.client;

import cpw.mods.fml.common.FMLCommonHandler;
import net.minecraftforge.common.MinecraftForge;
import ru.spark108.core.CommonProxy;
import ru.spark108.core.ConfigEditor;
import ru.spark108.core.selection.SelectionPreview;

public final class ClientProxy extends CommonProxy {
    private final SelectionPreviewRenderer renderer = new SelectionPreviewRenderer();

    @Override
    public void registerClientEvents() {
        MinecraftForge.EVENT_BUS.register(renderer);
        FMLCommonHandler.instance().bus().register(renderer);
    }

    @Override
    public void setSelectionPreview(SelectionPreview preview) {
        renderer.setPreview(preview);
    }

    @Override
    public void receiveConfig(ConfigEditor.Response response) {
        ConfigScreen.receive(response);
    }
}
