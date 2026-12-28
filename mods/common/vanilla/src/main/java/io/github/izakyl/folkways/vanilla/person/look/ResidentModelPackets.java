package io.github.izakyl.folkways.vanilla.person.look;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import java.util.Arrays;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ResidentModelPackets {
    private ResidentModelPackets() {
    }

    public static void register(PlayChannel channel) {
        channel.toServer(LookPoolEdits.TYPE, LookPoolEdits.CODEC, (packet, player) -> LookPoolEdits.accept(player, packet));
        channel.toClient(ModelLibraryPacket.TYPE, ModelLibraryPacket.STREAM_CODEC,
            packet -> ClientResidentModels.handleLibrary(packet));
        channel.toClient(ModelAssetPacket.TYPE, ModelAssetPacket.STREAM_CODEC,
            packet -> ClientResidentModels.handleAsset(packet));
        channel.toServer(RequestModelAssetsPacket.TYPE, RequestModelAssetsPacket.STREAM_CODEC,
            ResidentModelPackets::handleRequest);
    }

    public static void offerTo(ServerPlayer player) {
        offerTo(player, ModelLibraryPacket.of(ResidentModels.current()));
    }

    public static void offerToEveryone(MinecraftServer server, ModelLibrary library) {
        ModelLibraryPacket offer = ModelLibraryPacket.of(library);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            offerTo(player, offer);
        }
    }

    private static void offerTo(ServerPlayer player, ModelLibraryPacket offer) {
        if (Packets.hasChannel(player, ModelLibraryPacket.TYPE)) {
            Packets.sendToPlayer(player, offer);
        }
    }

    private static void handleRequest(RequestModelAssetsPacket packet, ServerPlayer player) {
        ModelLibrary library = ResidentModels.current();
        if (!library.fingerprint().equals(packet.fingerprint())) {
            return;
        }
        for (Map.Entry<String, byte[]> asset : library.assets().entrySet()) {
            sendAsset(player, library.fingerprint(), asset.getKey(), asset.getValue());
        }
    }

    private static void sendAsset(ServerPlayer player, String fingerprint, String path, byte[] bytes) {
        if (!Packets.hasChannel(player, ModelAssetPacket.TYPE)) {
            return;
        }
        int count = Math.max(1, (bytes.length + ModelAssetPacket.CHUNK_BYTES - 1) / ModelAssetPacket.CHUNK_BYTES);
        for (int index = 0; index < count; index++) {
            int from = index * ModelAssetPacket.CHUNK_BYTES;
            int to = Math.min(bytes.length, from + ModelAssetPacket.CHUNK_BYTES);
            Packets.sendToPlayer(player,
                new ModelAssetPacket(fingerprint, path, index, count, Arrays.copyOfRange(bytes, from, to)));
        }
    }
}
