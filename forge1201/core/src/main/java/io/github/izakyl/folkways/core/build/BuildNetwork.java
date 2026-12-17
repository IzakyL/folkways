package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.district.DistrictPackets;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class BuildNetwork {
    private static final SimpleChannel DISTRICTS = NetworkRegistry.newSimpleChannel(
        new ResourceLocation(FolkwaysCoreMod.ID, "districts"), () -> "1", "1"::equals, "1"::equals);

    private BuildNetwork() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(BuildPackets::registerPayloads);
        DistrictPackets.register(DISTRICTS);
    }

    public static void sendToServer(CustomPacketPayload packet) {
        io.github.izakyl.folkways.core.forge.net.PacketDistributor.sendToServer(packet);
    }

    public static void sendToServer(DistrictPackets.Ask ask) {
        DistrictPackets.send(ask, DISTRICTS::sendToServer);
    }

    public static void sendToPlayer(ServerPlayer player, DistrictPackets.Answer answer) {
        DistrictPackets.send(answer, packet -> DISTRICTS.send(PacketDistributor.PLAYER.with(() -> player), packet));
    }

    static CompoundTag readCompressed(InputStream input, NbtAccounter limit) throws IOException {
        try (var bytes = new DataInputStream(new GZIPInputStream(input))) {
            return NbtIo.read(bytes, limit);
        }
    }
}
