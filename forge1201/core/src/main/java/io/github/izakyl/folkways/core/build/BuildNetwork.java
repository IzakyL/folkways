package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.district.DistrictPackets;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraftforge.eventbus.api.IEventBus;

public final class BuildNetwork {
    private BuildNetwork() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(BuildPackets::registerPayloads);
        bus.addListener(DistrictPackets::register);
    }

    static CompoundTag readCompressed(InputStream input, NbtAccounter limit) throws IOException {
        try (var bytes = new DataInputStream(new GZIPInputStream(input))) {
            return NbtIo.read(bytes, limit);
        }
    }
}
