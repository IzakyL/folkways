package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.client.ClientCards;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import io.github.izakyl.folkways.core.forge.net.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
public final class CardNetwork {
    private CardNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToServer(CardWatch.TYPE, CardWatch.STREAM_CODEC, (packet, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    CardSync.watch(player, packet);
                }
            }))
            .playToServer(CardPress.TYPE, CardPress.STREAM_CODEC, (packet, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    PacketDistributor.sendToPlayer(player, CardPackets.press(player, packet));
                }
            }))
            .playToClient(CardStatus.TYPE, CardStatus.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> ClientCards.accept(packet)))
            .playToClient(CardReply.TYPE, CardReply.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> ClientCards.accept(packet)))
            .playToClient(CardOpen.TYPE, CardOpen.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> ClientCards.accept(packet)));
    }
}
