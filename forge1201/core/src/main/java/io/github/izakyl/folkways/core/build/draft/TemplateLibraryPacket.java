package io.github.izakyl.folkways.core.build.draft;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record TemplateLibraryPacket(Map<ResourceLocation, CompoundTag> files) {

    // Blueprints ride along with the pieces, so a library holds a few hundred and a file runs to a few megabytes.
    static final int MOST_PIECES = 256;
    static final long MOST_BYTES = 8L << 20;

    public TemplateLibraryPacket {
        files = Map.copyOf(files);
    }

    void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(Math.min(files.size(), MOST_PIECES));
        int written = 0;
        for (Map.Entry<ResourceLocation, CompoundTag> entry : files.entrySet()) {
            if (written++ >= MOST_PIECES) {
                return;
            }
            buffer.writeResourceLocation(entry.getKey());
            buffer.writeNbt(entry.getValue());
        }
    }

    static TemplateLibraryPacket decode(FriendlyByteBuf buffer) {
        int count = Math.min(buffer.readVarInt(), MOST_PIECES);
        Map<ResourceLocation, CompoundTag> files = new LinkedHashMap<>();
        for (int index = 0; index < count; index++) {
            ResourceLocation id = buffer.readResourceLocation();
            CompoundTag tag = (CompoundTag) buffer.readNbt(new NbtAccounter(MOST_BYTES));
            if (tag != null) {
                files.put(id, tag);
            }
        }
        return new TemplateLibraryPacket(files);
    }

    static CompoundTag readCompressed(InputStream input) throws IOException {
        try (var bytes = new DataInputStream(new GZIPInputStream(input))) {
            return NbtIo.read(bytes, new NbtAccounter(MOST_BYTES));
        }
    }
}
