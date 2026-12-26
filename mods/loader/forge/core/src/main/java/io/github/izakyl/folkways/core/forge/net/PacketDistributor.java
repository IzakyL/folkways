package io.github.izakyl.folkways.core.forge.net;

import net.minecraft.server.level.ServerPlayer;

public final class PacketDistributor {
    private PacketDistributor() {
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        var target = net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player);
        ForgePayloads.send(ForgePayloads.HANDLERS.clientbound, payload,
            part -> ForgePayloads.channel.send(target, new ForgePayloads.Clientbound(part)));
    }

    public static void sendToServer(CustomPacketPayload payload) {
        ForgePayloads.send(ForgePayloads.HANDLERS.serverbound, payload,
            part -> ForgePayloads.channel.sendToServer(new ForgePayloads.Serverbound(part)));
    }
}
