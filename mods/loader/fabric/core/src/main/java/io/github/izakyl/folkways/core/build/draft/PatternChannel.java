package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class PatternChannel {
    private PatternChannel() {
    }

    public static void install() {
        PlayChannel.listen(channel -> {
            channel.toClient(TemplateSlice.TYPE, TemplateSlice.STREAM_CODEC, slice -> Client.accept(slice));
            channel.toClient(PatternLibraryPacket.TYPE, PatternLibraryPacket.STREAM_CODEC,
                packet -> Patterns.acceptFromServer(packet.sources()));
        });
        if (ModBootstrap.client()) {
            Client.install();
        }
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) ->
            PatternPackets.offerTo(connection.player));
        ServerTickEvents.END_SERVER_TICK.register(PatternPackets::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> PatternPackets.clear());
    }

    static boolean sendTemplates(ServerPlayer player, Map<ResourceLocation, CompoundTag> files) {
        if (!Packets.hasChannel(player, TemplateSlice.TYPE)) {
            return false;
        }
        TemplateSlice.send(files, slice -> Packets.sendToPlayer(player, slice));
        return true;
    }

    static void sendPatterns(ServerPlayer player) {
        if (Packets.hasChannel(player, PatternLibraryPacket.TYPE)) {
            Packets.sendToPlayer(player, new PatternLibraryPacket(Patterns.sources()));
        }
    }

    private static final class Client {
        private static TemplateSlice.Receiver receiver = new TemplateSlice.Receiver();

        static void install() {
            ClientPlayConnectionEvents.DISCONNECT.register((connection, client) ->
                receiver = new TemplateSlice.Receiver());
        }

        static void accept(TemplateSlice slice) {
            receiver.accept(slice).ifPresent(Templates::acceptFromServer);
        }
    }
}
