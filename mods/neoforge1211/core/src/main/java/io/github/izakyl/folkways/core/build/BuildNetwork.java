package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.Packets;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class BuildNetwork {

    private BuildNetwork() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToServer(EditBlueprintPacket.TYPE, EditBlueprintPacket.STREAM_CODEC,
                Packets.asPlayer(BuildPackets::handleEdit))
            .playToServer(CaptureBlueprintPacket.TYPE, CaptureBlueprintPacket.STREAM_CODEC,
                Packets.asPlayer(BuildPackets::handleCapture))
            .playToServer(BlueprintChunkPacket.TYPE, BlueprintChunkPacket.STREAM_CODEC,
                Packets.asPlayer(BuildPackets::handleChunk))
            .playToServer(UploadBlueprintPacket.TYPE, UploadBlueprintPacket.STREAM_CODEC,
                Packets.asPlayer(BuildPackets::handleUpload))
            .playToServer(PlaceBlueprintPacket.TYPE, PlaceBlueprintPacket.STREAM_CODEC,
                Packets.asPlayer(BuildPackets::handlePlace))
            .playToServer(CommissionPacket.TYPE, CommissionPacket.STREAM_CODEC,
                Packets.asPlayer(BuildPackets::handleCommission));
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        BlueprintUploads.forget(event.getEntity().getUUID());
    }
}
