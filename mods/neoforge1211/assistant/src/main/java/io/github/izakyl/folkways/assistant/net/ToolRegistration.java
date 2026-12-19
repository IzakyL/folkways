package io.github.izakyl.folkways.assistant.net;

import io.github.izakyl.folkways.assistant.AssistantMod;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = AssistantMod.ID, bus = EventBusSubscriber.Bus.MOD)
public final class ToolRegistration {
    private ToolRegistration() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(FolkwaysCoreMod.NETWORK_VERSION + "-calibration-marks");
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent logout) -> {
            if (logout.getEntity() instanceof ServerPlayer player) {
                ToolNetwork.disconnect(player);
            }
        });
        registrar.playToClient(ClientRead.TYPE, ClientRead.CODEC,
                (request, context) -> context.enqueueWork(() -> ToolNetwork.receive(request)));
        registrar.playToServer(ClientReadReply.TYPE, ClientReadReply.CODEC, (reply, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                context.enqueueWork(() -> ToolNetwork.receive(player, reply));
            }
        });
        registrar.playToServer(ToolRequest.TYPE, ToolRequest.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                context.enqueueWork(() -> ToolNetwork.handle(player, request));
            }
        });
        registrar.playToServer(ActionRequest.TYPE, ActionRequest.CODEC, (request, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                context.enqueueWork(() -> ToolNetwork.action(player, request));
            }
        });
        registrar.playToClient(CalibrationMark.TYPE, CalibrationMark.CODEC,
                (mark, context) -> context.enqueueWork(() -> ToolNetwork.receive(mark)));
        registrar.playToClient(ToolResponse.TYPE, ToolResponse.CODEC,
                (response, context) -> context.enqueueWork(() -> ToolNetwork.receive(response)));
    }
}
