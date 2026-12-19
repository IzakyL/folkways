package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import io.github.izakyl.folkways.core.forge.net.PacketDistributor;
import io.github.izakyl.folkways.core.forge.net.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
public final class UnitPackets {
    private static final Map<ServerPlayer, Long> REQUESTS = new WeakHashMap<>();

    private UnitPackets() {
    }

    static void send(UnitRequest request) {
        PacketDistributor.sendToServer(request);
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToServer(UnitRequest.TYPE, UnitRequest.STREAM_CODEC, (packet, context) -> context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    long last = REQUESTS.getOrDefault(player, -1L);
                    if (packet.request() <= last) {
                        PacketDistributor.sendToPlayer(player, new UnitReply(packet.request(), packet.colony(),
                            Vehicles.Result.refused("stale"), Optional.empty()));
                    } else {
                        REQUESTS.put(player, packet.request());
                        PacketDistributor.sendToPlayer(player, UnitOrders.handle(player, packet));
                    }
                }
            }))
            .playToClient(UnitReply.TYPE, UnitReply.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> ClientUnits.accept(packet)))
            .playToClient(FocusMark.TYPE, FocusMark.STREAM_CODEC,
                (packet, context) -> context.enqueueWork(() -> ClientUnits.accept(packet)));
    }
}
