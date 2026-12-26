package io.github.izakyl.folkways.core.resident.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.Encoder;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.util.ValueIOSerializable;

/** Keep the shared attachment fields at the root of the attachment's NBT. */
public interface ResidentData extends ValueIOSerializable {
    CompoundTag serializeNBT(HolderLookup.Provider provider);

    void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag);

    @Override
    default void serialize(ValueOutput output) {
        output.store(AttachmentCodec.WRITE, this);
    }

    @Override
    default void deserialize(ValueInput input) {
        deserializeNBT(input.lookup(), input.read(AttachmentCodec.READ).orElseThrow());
    }

    static boolean inWorld(Entity entity) {
        return entity.isAddedToLevel();
    }
}

// ValueOutput only exposes the holder's registry context through its codec operations.
final class AttachmentCodec implements Encoder<ResidentData> {
    static final MapCodec<CompoundTag> READ = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);
    static final MapCodec<ResidentData> WRITE = MapCodec.assumeMapUnsafe(
        Codec.of(new AttachmentCodec(), Decoder.error("Read resident data into the existing attachment")));

    @Override
    public <T> DataResult<T> encode(ResidentData value, DynamicOps<T> ops, T prefix) {
        if (ops instanceof RegistryOps<?> registries
                && registries.lookupProvider instanceof RegistryOps.HolderLookupAdapter adapter) {
            return CompoundTag.CODEC.encode(value.serializeNBT(adapter.lookupProvider), ops, prefix);
        }
        return DataResult.error(() -> "Resident attachment requires registry-aware output");
    }
}
