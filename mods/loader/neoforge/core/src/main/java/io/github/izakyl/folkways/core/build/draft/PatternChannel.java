package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class PatternChannel {

    private PatternChannel() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToClient(TemplateLibraryPacket.TYPE, TemplateLibraryPacket.STREAM_CODEC,
                PatternChannel::handlePieces)
            .playToClient(PatternLibraryPacket.TYPE, PatternLibraryPacket.STREAM_CODEC,
                PatternChannel::handleLibrary);
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PatternPackets.offerTo(player);
        }
    }

    public static void tick(ServerTickEvent.Post event) {
        PatternPackets.tick(event.getServer());
    }

    static boolean sendTemplates(ServerPlayer player, Map<ResourceLocation, CompoundTag> files) {
        if (!player.connection.hasChannel(TemplateLibraryPacket.TYPE)) {
            return false;
        }
        PacketDistributor.sendToPlayer(player, new TemplateLibraryPacket(files));
        return true;
    }

    static void sendPatterns(ServerPlayer player) {
        if (player.connection.hasChannel(PatternLibraryPacket.TYPE)) {
            PacketDistributor.sendToPlayer(player, new PatternLibraryPacket(Patterns.sources()));
        }
    }

    private static void handlePieces(TemplateLibraryPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> Templates.acceptFromServer(packet.files()));
    }

    private static void handleLibrary(PatternLibraryPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> Patterns.acceptFromServer(packet.sources()));
    }
}
