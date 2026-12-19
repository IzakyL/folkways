package io.github.izakyl.folkways.core.forge.net;

import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.NetworkEvent;

public record IPayloadContext(NetworkEvent.Context context) {
    public Player player() {
        return context.getSender();
    }

    public PacketFlow flow() {
        return context.getDirection().getReceptionSide().isServer() ? PacketFlow.SERVERBOUND : PacketFlow.CLIENTBOUND;
    }

    public void reply(CustomPacketPayload payload) {
        if (flow() == PacketFlow.CLIENTBOUND) {
            PacketDistributor.sendToServer(payload);
        } else {
            PacketDistributor.sendToPlayer(context.getSender(), payload);
        }
    }

    public void enqueueWork(Runnable action) {
        context.enqueueWork(action);
    }
}
