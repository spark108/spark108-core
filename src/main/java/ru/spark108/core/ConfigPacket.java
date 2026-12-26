package ru.spark108.core;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetworkManager;

public final class ConfigPacket implements IMessage {
    private static final String CHANNEL = "spark108cmgr";
    private static final Set<NetworkManager> CLIENTS = ConcurrentHashMap.newKeySet();
    private static SimpleNetworkWrapper network;
    private String text;

    public ConfigPacket() {
    }

    private ConfigPacket(String text) {
        this.text = text;
    }

    static void register() {
        network = NetworkRegistry.INSTANCE.newSimpleChannel(CHANNEL);
        Handler handler = new Handler();
        network.registerMessage(handler, ConfigPacket.class, 0, Side.CLIENT);
        network.registerMessage(handler, ConfigPacket.class, 0, Side.SERVER);
        FMLCommonHandler.instance().bus().register(handler);
    }

    static boolean open(EntityPlayerMP player) {
        NetworkManager connection = player.playerNetServerHandler.netManager;
        if (!connection.isLocalChannel() && !CLIENTS.contains(connection)) {
            return false;
        }
        network.sendTo(new ConfigPacket(ConfigEditor.catalog(ConfigPacket::modName)), player);
        return true;
    }

    private static String modName(String id) {
        Map<String, ModContainer> mods = Loader.instance().getIndexedModList();
        ModContainer mod = mods.getOrDefault(id, mods.get("spark108" + id));
        return mod == null ? id : mod.getName();
    }

    public static void send(String text) {
        network.sendToServer(new ConfigPacket(text));
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        text = buffer.toString(StandardCharsets.UTF_8);
        buffer.skipBytes(buffer.readableBytes());
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        buffer.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    public static final class Handler implements IMessageHandler<ConfigPacket, ConfigPacket> {
        @Override
        public ConfigPacket onMessage(ConfigPacket packet, MessageContext context) {
            if (context.side.isServer()) {
                EntityPlayerMP player = context.getServerHandler().playerEntity;
                boolean allowed = player.canCommandSenderUseCommand(ConfigCommand.LEVEL, "cmgr");
                return new ConfigPacket(ConfigEditor.handle(allowed, packet.text));
            }
            Spark108Core.proxy.receiveConfig(ConfigEditor.decode(packet.text));
            return null;
        }

        @SubscribeEvent
        public void onChannelRegistration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
            if (event.side.isServer() && event.registrations.contains(CHANNEL)) {
                if ("REGISTER".equals(event.operation)) {
                    CLIENTS.add(event.manager);
                } else if ("UNREGISTER".equals(event.operation)) {
                    CLIENTS.remove(event.manager);
                }
            }
        }

        @SubscribeEvent
        public void onDisconnect(FMLNetworkEvent.ServerDisconnectionFromClientEvent event) {
            CLIENTS.remove(event.manager);
        }
    }
}
