package ru.spark108.core;

import java.nio.charset.StandardCharsets;
import net.minecraft.commands.Commands;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import ru.spark108.core.client.ConfigScreen;

public record ConfigPacket(String text) implements CustomPacketPayload {
    private static final Type<ConfigPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Spark108Core.MOD_ID, "config_editor"));
    private static final StreamCodec<FriendlyByteBuf, ConfigPacket> CODEC = CustomPacketPayload.codec(
            (packet, buffer) -> buffer.writeBytes(packet.text.getBytes(StandardCharsets.UTF_8)),
            buffer -> new ConfigPacket(buffer.readCharSequence(buffer.readableBytes(), StandardCharsets.UTF_8).toString()));

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playBidirectional(TYPE, CODEC, (packet, context) -> {
            if (context.flow().isServerbound()) {
                boolean allowed = context.player().hasPermissions(Commands.LEVEL_GAMEMASTERS);
                context.reply(new ConfigPacket(ConfigEditor.handle(allowed, packet.text)));
            } else {
                ConfigScreen.receive(ConfigEditor.decode(packet.text));
            }
        });
    }

    static boolean open(ServerPlayer player) {
        if (!player.connection.hasChannel(TYPE)) {
            return false;
        }
        PacketDistributor.sendToPlayer(player, new ConfigPacket(ConfigEditor.catalog(ConfigPacket::modName)));
        return true;
    }

    private static String modName(String id) {
        ModList mods = ModList.get();
        for (String candidate : new String[]{id, "spark108" + id, "spark108_" + id}) {
            var container = mods.getModContainerById(candidate);
            if (container.isPresent()) {
                return container.get().getModInfo().getDisplayName();
            }
        }
        return id;
    }

    public static void send(String text) {
        PacketDistributor.sendToServer(new ConfigPacket(text));
    }

    @Override
    public Type<ConfigPacket> type() {
        return TYPE;
    }
}
